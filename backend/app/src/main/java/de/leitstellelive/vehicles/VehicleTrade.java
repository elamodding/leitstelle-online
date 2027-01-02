package de.leitstellelive.vehicles;

import de.leitstellelive.alliances.Memberships.Membership;
import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.OwnListChanged;
import de.leitstellelive.core.GameEvents.StateReset;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.BankService;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.staff.PersonnelService;
import de.leitstellelive.users.InboxService;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.LongStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Mitglieder eines Verbunds verkaufen oder verleihen einander Fahrzeuge.
 *
 * <p>Zweitkonten sollen darüber kein Geld weiterreichen: Der Preis liegt in einer engen Spanne unter dem heutigen Kaufpreis und nie über dem,
 * was der Verkäufer selbst bezahlt hat. Beide müssen schon eine Weile im Verbund sein, je Woche geht nur eine begrenzte Zahl, und wer einen
 * Kredit abzahlt, handelt nicht. Verleihen kostet nichts und endet von selbst.
 */
@Service
public class VehicleTrade {

    public enum Kind { SALE, LOAN }

    /** @param buyerId nur dieses Mitglied, {@code null} für alle im Verbund */
    public record Offer(long id, long vehicleId, long typeId, String callsign, boolean airHorn, long sellerId, String seller, Long buyerId, String buyer, Kind kind, long price,
                        int days, Instant endsAt) {
    }

    /** @param recalled der Verleih ist beendet, das Fahrzeug kommt zurück, sobald es auf der Wache steht */
    public record Loan(long vehicleId, long typeId, String callsign, long ownerId, String owner, long homeId, long borrowerId, String borrower, Instant endsAt,
                       boolean recalled) {
    }

    public record Market(List<Offer> offers, List<Loan> loans) {
    }

    /** @param reason warum sich das Fahrzeug nicht verkaufen lässt, sonst {@code null} */
    public record Range(long min, long max, String reason) {
    }

    private record Row(long id, long vehicleId, long sellerId, long allianceId, Long buyerId, Kind kind, long price, int days) {
    }

    private record LoanRow(long vehicleId, long ownerId, long homeId, long borrowerId) {
    }

    private static final Logger log = LoggerFactory.getLogger(VehicleTrade.class);
    private static final Duration OFFER_TIME = Duration.ofDays(3);
    private static final int MAX_OFFERS = 20;

    private final JdbcClient db;
    private final VehicleRepository vehicles;
    private final VehicleService vehicleService;
    private final BuildingService buildings;
    private final EquipmentService equipment;
    private final PersonnelService personnel;
    private final Memberships memberships;
    private final Resale resale;
    private final BankService bank;
    private final EconomyService economy;
    private final InboxService inbox;
    private final Catalog catalog;
    private final GameSettings settings;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transactions;

    VehicleTrade(JdbcClient db, VehicleRepository vehicles, VehicleService vehicleService, BuildingService buildings, EquipmentService equipment, PersonnelService personnel,
                 Memberships memberships, Resale resale, BankService bank, EconomyService economy, InboxService inbox, Catalog catalog, GameSettings settings,
                 ApplicationEventPublisher events, TransactionTemplate transactions) {
        this.db = db;
        this.vehicles = vehicles;
        this.vehicleService = vehicleService;
        this.buildings = buildings;
        this.equipment = equipment;
        this.personnel = personnel;
        this.memberships = memberships;
        this.resale = resale;
        this.bank = bank;
        this.economy = economy;
        this.inbox = inbox;
        this.catalog = catalog;
        this.settings = settings;
        this.events = events;
        this.transactions = transactions;
    }

    /** Offene Angebote im Verbund, soweit sie den Spieler etwas angehen, und seine Leihen in beide Richtungen. */
    public Market of(long userId) {
        List<Offer> offers = db.sql("""
                        SELECT o.id, o.vehicle_id, v.type_id, v.callsign, v.air_horn, o.seller_id, s.name AS seller, o.buyer_id, b.name AS buyer, o.kind, o.price, o.days, o.ends_at
                        FROM vehicle_offers o JOIN vehicles v ON v.id = o.vehicle_id AND v.user_id = o.seller_id JOIN users s ON s.id = o.seller_id
                            JOIN alliance_members m ON m.user_id = o.seller_id AND m.alliance_id = o.alliance_id
                            JOIN alliance_members me ON me.user_id = :user AND me.alliance_id = o.alliance_id
                            LEFT JOIN users b ON b.id = o.buyer_id
                        WHERE o.ends_at > now() AND (o.buyer_id IS NULL OR :user IN (o.buyer_id, o.seller_id)) ORDER BY o.id DESC""")
                .param("user", userId).query((rs, i) -> new Offer(rs.getLong("id"), rs.getLong("vehicle_id"), rs.getLong("type_id"), rs.getString("callsign"), rs.getBoolean("air_horn"),
                        rs.getLong("seller_id"), rs.getString("seller"), Sql.nullableLong(rs, "buyer_id"), rs.getString("buyer"), Kind.valueOf(rs.getString("kind")),
                        rs.getLong("price"), rs.getInt("days"), Sql.instant(rs, "ends_at"))).list();
        List<Loan> loans = db.sql("""
                        SELECT l.*, v.type_id, v.callsign, o.name AS owner, b.name AS borrower FROM vehicle_loans l JOIN vehicles v ON v.id = l.vehicle_id
                            JOIN users o ON o.id = l.owner_id JOIN users b ON b.id = l.borrower_id
                        WHERE :user IN (l.owner_id, l.borrower_id) ORDER BY l.ends_at""")
                .param("user", userId).query((rs, i) -> new Loan(rs.getLong("vehicle_id"), rs.getLong("type_id"), rs.getString("callsign"), rs.getLong("owner_id"),
                        rs.getString("owner"), rs.getLong("home_id"), rs.getLong("borrower_id"), rs.getString("borrower"), Sql.instant(rs, "ends_at"),
                        rs.getBoolean("recalled"))).list();
        return new Market(offers, loans);
    }

    /** In dieser Spanne darf der Preis liegen. */
    public Range range(long userId, long vehicleId) {
        Vehicle vehicle = own(userId, vehicleId);
        long today = vehicleService.priceToday(vehicle);
        // Geschenktes und Rabattiertes bringt auch hier nie mehr ein, als es gekostet hat.
        long max = Math.min(today * settings.getLong("trade.maxPercent") / 100, resale.offer(userId, "vehicle", vehicleId, today).paid());
        long min = Math.min(today * settings.getLong("trade.minPercent") / 100, max);
        return new Range(min, max, max == 0 ? "Geschenkte Fahrzeuge kannst du verleihen, aber nicht verkaufen." : null);
    }

    @Transactional
    public void offer(long userId, long vehicleId, Kind kind, Long buyerId, long price, int days) {
        requireActive();
        Membership member = memberships.hold(userId).orElseThrow(Memberships::noAlliance);
        requireSettled(userId, "Du bist");
        if (buyerId != null) {
            if (buyerId == userId || memberships.of(buyerId).filter(m -> m.allianceId() == member.allianceId()).isEmpty()) {
                throw ApiException.badRequest("Dieses Mitglied gibt es in deinem Verbund nicht.");
            }
        }
        Vehicle known = own(userId, vehicleId);
        buildings.lock(known.buildingId());
        Vehicle vehicle = vehicles.lock(vehicleId).filter(v -> v.userId() == userId).orElseThrow(VehicleTrade::gone);
        vehicleService.requireNotLent(vehicleId);
        if (kind == Kind.SALE) {
            bank.requireNoCredit(userId);
            Range range = range(userId, vehicleId);
            if (range.reason != null) {
                throw ApiException.conflict(range.reason);
            }
            if (price < range.min || price > range.max) {
                throw ApiException.badRequest("Der Preis muss zwischen %,d und %,d Credits liegen.".formatted(range.min, range.max));
            }
        } else if (days < 1 || days > settings.getLong("trade.loanDays")) {
            throw ApiException.badRequest("Verleihen geht für 1 bis " + settings.getLong("trade.loanDays") + " Tage.");
        }
        if (db.sql("SELECT count(*) FROM vehicle_offers WHERE seller_id = :user AND vehicle_id <> :vehicle AND ends_at > now()").param("user", userId).param("vehicle", vehicleId)
                .query(Long.class).single() >= MAX_OFFERS) {
            throw ApiException.conflict("Mehr als " + MAX_OFFERS + " Angebote gleichzeitig gehen nicht.");
        }
        db.sql("DELETE FROM vehicle_offers WHERE vehicle_id = :id").param("id", vehicleId).update();
        db.sql("INSERT INTO vehicle_offers (vehicle_id, seller_id, alliance_id, buyer_id, kind, price, days, ends_at) VALUES (:vehicle, :seller, :alliance, :buyer, :kind, :price, :days, :ends)")
                .param("vehicle", vehicleId).param("seller", userId).param("alliance", member.allianceId()).param("buyer", buyerId, java.sql.Types.BIGINT)
                .param("kind", kind.name()).param("price", kind == Kind.SALE ? price : 0).param("days", kind == Kind.LOAN ? days : 0)
                .param("ends", Sql.ts(Sql.now().plus(OFFER_TIME))).update();
        if (buyerId != null) {
            inbox.send(buyerId, "Angebot aus deinem Verbund", "%s möchte dir „%s“ %s. Du findest das Angebot unter „Verbund“ → „Fahrzeugmarkt“.".formatted(name(userId), vehicle.callsign(),
                    kind == Kind.SALE ? "für %,d Credits verkaufen".formatted(price) : "für " + (days == 1 ? "einen Tag" : days + " Tage") + " leihen"));
        }
        changed(member.allianceId());
    }

    @Transactional
    public void withdraw(long userId, long offerId) {
        Long alliance = db.sql("DELETE FROM vehicle_offers WHERE id = :id AND (seller_id = :user OR buyer_id = :user) RETURNING alliance_id").param("id", offerId).param("user", userId)
                .query(Long.class).optional().orElseThrow(VehicleTrade::closed);
        changed(alliance);
    }

    /** Nimmt ein Angebot an. Das Fahrzeug steht danach auf der gewählten Wache, Besatzung und Ausrüstung bleiben beim bisherigen Besitzer. */
    @Transactional
    public void accept(long userId, long offerId, long buildingId, long price) {
        requireActive();
        Membership member = memberships.hold(userId).orElseThrow(Memberships::noAlliance);
        requireSettled(userId, "Du bist");
        Row peek = row(offerId);
        Vehicle known = vehicles.find(peek.vehicleId).orElseThrow(VehicleTrade::closed);
        // Wie überall erst die Wachen, dann die Konten, und immer aufsteigend. Sonst blockieren sich zwei gegenläufige Geschäfte.
        LongStream.of(known.buildingId(), buildingId).sorted().distinct().forEach(buildings::lock);
        LongStream.of(userId, peek.sellerId).sorted().forEach(id -> db.sql("SELECT id FROM users WHERE id = :id FOR UPDATE").param("id", id).query(Long.class).single());
        Vehicle vehicle = vehicles.lock(peek.vehicleId).orElseThrow(VehicleTrade::closed);
        Row offer = row(offerId);
        if (offer.allianceId != member.allianceId() || offer.sellerId == userId || offer.buyerId != null && offer.buyerId != userId || vehicle.userId() != offer.sellerId
                || vehicle.buildingId() != known.buildingId() || memberships.of(offer.sellerId).filter(m -> m.allianceId() == offer.allianceId).isEmpty()) {
            throw closed();
        }
        if (offer.price != price) {
            throw ApiException.conflict("Das Angebot hat sich geändert. Bitte sieh es dir noch einmal an.");
        }
        requireHome(vehicle);
        String buyer = name(userId);
        if (offer.kind == Kind.SALE) {
            bank.requireNoCredit(userId);
            bank.requireNoCredit(offer.sellerId);
            requireWeek(userId, "Du hast");
            requireWeek(offer.sellerId, name(offer.sellerId) + " hat");
            Range range = range(offer.sellerId, vehicle.id());
            if (price < range.min || price > range.max) {
                throw ApiException.conflict("Der Preis passt nicht mehr zum heutigen Kaufpreis. %s muss das Fahrzeug neu anbieten.".formatted(name(offer.sellerId)));
            }
            move(vehicle, userId, buildingId, true);
            economy.book(userId, -price, "Fahrzeug von " + name(offer.sellerId) + ": " + vehicle.callsign(), "vehicle", vehicle.id());
            economy.book(offer.sellerId, price, "Fahrzeug an " + buyer + ": " + vehicle.callsign(), "trade", vehicle.id());
            // Kein Kauf ab Werk: Beim Abriss der neuen Wache wird der Preis nicht erstattet, der Verkäufer hat ihn ja schon.
            db.sql("UPDATE vehicles SET bought_in = NULL, bought_at = now() WHERE id = :id").param("id", vehicle.id()).update();
            buildings.requireFirstVehicleAffordable(offer.sellerId);
            inbox.send(offer.sellerId, "Fahrzeug verkauft", "%s hat „%s“ für %,d Credits gekauft.".formatted(buyer, vehicle.callsign(), price));
        } else {
            long max = settings.getLong("trade.loans");
            if (loans("borrower_id", userId) >= max || loans("owner_id", offer.sellerId) >= max) {
                throw ApiException.conflict("Mehr als " + max + " Fahrzeuge gleichzeitig zu leihen oder zu verleihen geht nicht.");
            }
            db.sql("INSERT INTO vehicle_loans (vehicle_id, owner_id, home_id, borrower_id, ends_at) VALUES (:vehicle, :owner, :home, :borrower, :ends)")
                    .param("vehicle", vehicle.id()).param("owner", offer.sellerId).param("home", vehicle.buildingId()).param("borrower", userId)
                    .param("ends", Sql.ts(Sql.now().plus(Duration.ofDays(offer.days)))).update();
            move(vehicle, userId, buildingId, true);
            inbox.send(offer.sellerId, "Fahrzeug verliehen", "%s hat „%s“ für %s geliehen. Danach kommt es von selbst zurück, sein Stellplatz bleibt frei.".formatted(buyer, vehicle.callsign(),
                    offer.days == 1 ? "einen Tag" : offer.days + " Tage"));
        }
        db.sql("DELETE FROM vehicle_offers WHERE id = :id").param("id", offerId).update();
        changed(member.allianceId());
    }

    /** Beendet einen Verleih vorzeitig, das dürfen beide Seiten. Ist das Fahrzeug unterwegs, kommt es danach zurück. */
    @Transactional
    public void end(long userId, long vehicleId) {
        if (recall("vehicle_id = :id AND :user IN (owner_id, borrower_id)", Map.of("id", vehicleId, "user", userId)) == 0) {
            throw ApiException.notFound("Dieses Fahrzeug ist nicht verliehen.");
        }
        bringBack(vehicleId);
    }

    /** Holt Fahrzeuge zurück, deren Leihzeit um ist oder deren Besitzer und Entleiher nicht mehr im selben Verbund sind. */
    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT1M")
    public void returnDue() {
        db.sql("DELETE FROM vehicle_offers WHERE ends_at < now()").update();
        transactions.executeWithoutResult(t -> recall("""
                NOT recalled AND (ends_at <= now() OR NOT EXISTS (SELECT 1 FROM alliance_members a JOIN alliance_members b ON b.alliance_id = a.alliance_id
                    WHERE a.user_id = vehicle_loans.owner_id AND b.user_id = vehicle_loans.borrower_id))""", Map.of()));
        db.sql("SELECT vehicle_id FROM vehicle_loans WHERE recalled ORDER BY vehicle_id").query(Long.class).list().forEach(id -> {
            try {
                transactions.executeWithoutResult(t -> bringBack(id));
            } catch (RuntimeException e) {
                log.warn("Verliehenes Fahrzeug {} kommt noch nicht zurück", id, e);
            }
        });
    }

    /** Zurückgeforderte Fahrzeuge nehmen keine neuen Einsätze mehr an, siehe {@link VehicleRepository}. Vorgemerkte entfallen. */
    private int recall(String condition, Map<String, ?> params) {
        List<Long> ids = db.sql("UPDATE vehicle_loans SET recalled = true WHERE " + condition + " RETURNING vehicle_id").params(params).query(Long.class).list();
        ids.forEach(id -> {
            db.sql("DELETE FROM vehicle_queue WHERE vehicle_id = :id").param("id", id).update();
            vehicles.find(id).ifPresent(v -> events.publishEvent(new VehicleChanged(v.userId(), id)));
        });
        return ids.size();
    }

    /**
     * Vor dem Löschen eines Kontos geht alles Verliehene zurück. Jedes in einer eigenen Transaktion: So bleibt die Rückforderung bestehen,
     * auch wenn die Löschung noch warten muss, und ihre Sperren enden vor denen der Löschung.
     */
    public void settle(long userId) {
        TransactionTemplate own = new TransactionTemplate(Objects.requireNonNull(transactions.getTransactionManager()));
        own.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        own.executeWithoutResult(t -> recall(":user IN (owner_id, borrower_id)", Map.of("user", userId)));
        String mine = "SELECT vehicle_id FROM vehicle_loans WHERE :id IN (owner_id, borrower_id) ORDER BY vehicle_id";
        db.sql(mine).param("id", userId).query(Long.class).list().forEach(id -> own.executeWithoutResult(t -> bringBack(id)));
        if (!db.sql(mine).param("id", userId).query(Long.class).list().isEmpty()) {
            throw ApiException.conflict("Ein verliehenes Fahrzeug ist noch unterwegs und kommt jetzt zurück. Versuche es in ein paar Minuten noch einmal.");
        }
    }

    /** @return {@code false}, wenn es noch unterwegs ist */
    private boolean bringBack(long vehicleId) {
        LoanRow loan = db.sql("SELECT vehicle_id, owner_id, home_id, borrower_id FROM vehicle_loans WHERE vehicle_id = :id").param("id", vehicleId).query(LoanRow.class).optional()
                .orElse(null);
        if (loan == null) {
            return true;
        }
        Vehicle known = vehicles.find(vehicleId).orElseThrow();
        LongStream.of(known.buildingId(), loan.homeId).sorted().distinct().forEach(buildings::lock);
        Vehicle vehicle = vehicles.lock(vehicleId).orElseThrow();
        if (vehicle.stagingId() != null) {
            vehicles.setStaging(vehicleId, null);
            if (vehicle.missionId() == null && (vehicle.status() == 1 || vehicle.status() == 2)) {
                vehicleService.release(vehicles.find(vehicleId).orElseThrow(), Sql.now());
            }
            notifyBoth(loan);
            return false;
        }
        if (!vehicle.atStation() || vehicle.buildingId() != known.buildingId() || vehicles.countsElsewhere(vehicleId)) {
            notifyBoth(loan);
            return false;
        }
        db.sql("DELETE FROM vehicle_loans WHERE vehicle_id = :id").param("id", vehicleId).update();
        move(vehicle, loan.ownerId, loan.homeId, false);
        inbox.send(loan.ownerId, "Fahrzeug zurück", "„%s“ steht wieder auf %s.".formatted(vehicle.callsign(), buildings.find(loan.homeId).orElseThrow().name()));
        notifyBoth(loan);
        return true;
    }

    /** Beide Gebäude und das Fahrzeug sind gesperrt. */
    private void move(Vehicle vehicle, long toUser, long toBuilding, boolean check) {
        Building target = buildings.find(toBuilding).filter(b -> b.userId() == toUser && b.allianceId() == null)
                .orElseThrow(() -> ApiException.notFound("Wache nicht gefunden."));
        VehicleType type = catalog.vehicleType(vehicle.typeId());
        if (check) {
            equipment.requireOffered(target, type.key(), type.allowedBuildings(), type.shortName());
        }
        db.sql("UPDATE personnel SET vehicle_id = NULL WHERE vehicle_id = :id").param("id", vehicle.id()).update();
        db.sql("UPDATE equipment SET vehicle_id = NULL WHERE vehicle_id = :id").param("id", vehicle.id()).update();
        db.sql("UPDATE vehicles SET partner_id = NULL, version = version + 1 WHERE partner_id = :id").param("id", vehicle.id()).update();
        db.sql("DELETE FROM notes WHERE vehicle_id = :id").param("id", vehicle.id()).update();
        // Niemand springt für das Fahrzeug eines anderen ein.
        db.sql("UPDATE restocks SET stand_in = NULL WHERE vehicle_id = :id OR stand_in = :id").param("id", vehicle.id()).update();
        db.sql("""
                        UPDATE vehicles v SET user_id = :user, building_id = b.id, geom = b.geom, partner_id = NULL, standby = false, reserve = false, duty_json = NULL, out_of_service = false,
                            doctor_pickup = false, unavailable_until = NULL, prealert_until = NULL, crew = 0, crew_trainings_json = '{}', version = v.version + 1
                        FROM buildings b WHERE b.id = :building AND v.id = :id""")
                .param("user", toUser).param("building", toBuilding).param("id", vehicle.id()).update();
        if (check) {
            equipment.requireVehicleRoom(buildings.find(toBuilding).orElseThrow());
        }
        equipment.coupleAgain(vehicle.buildingId());
        personnel.crewWaiting(vehicle.buildingId());
        equipment.coupleWaiting(toBuilding, vehicles.find(vehicle.id()).orElseThrow());
        personnel.crewNew(vehicle.id());
        // Fahrzeug, Wachen und Personal ändern sich auf beiden Seiten.
        events.publishEvent(new StateReset(vehicle.userId()));
        events.publishEvent(new StateReset(toUser));
        events.publishEvent(new VehicleChanged(toUser, vehicle.id()));
    }

    private void requireHome(Vehicle vehicle) {
        if (!vehicle.atStation() || vehicle.stagingId() != null || vehicles.countsElsewhere(vehicle.id())) {
            throw ApiException.conflict("„" + vehicle.callsign() + "“ ist gerade unterwegs. Versuche es, wenn es wieder auf seiner Wache steht.");
        }
        if (vehicle.refitUntil() != null) {
            throw ApiException.conflict("„" + vehicle.callsign() + "“ wird gerade umgerüstet. Versuche es, wenn es fertig ist.");
        }
        if (vehicle.restocking()) {
            throw ApiException.conflict("An „" + vehicle.callsign() + "“ wird gerade gearbeitet. Versuche es, wenn es wieder einsatzbereit ist.");
        }
    }

    private void requireActive() {
        if (!settings.getBoolean("feature.vehicleTrade")) {
            throw ApiException.conflict("Der Fahrzeugmarkt ist derzeit abgeschaltet.");
        }
    }

    private void requireSettled(long userId, String who) {
        long days = settings.getLong("trade.minDays");
        if (!db.sql("SELECT joined_at <= now() - make_interval(days => CAST(:days AS int)) FROM alliance_members WHERE user_id = :user").param("days", days).param("user", userId)
                .query(Boolean.class).optional().orElse(false)) {
            throw ApiException.conflict(who + " noch keine " + days + " Tage in diesem Verbund. Erst danach geht das.");
        }
        if (db.sql("SELECT social OR practice_json IS NOT NULL FROM users WHERE id = :user").param("user", userId).query(Boolean.class).single()) {
            throw ApiException.conflict("Mit diesem Konto geht das gerade nicht.");
        }
    }

    private void requireWeek(long userId, String who) {
        long max = settings.getLong("trade.perWeek");
        long count = db.sql("SELECT count(*) FROM transactions WHERE user_id = :user AND created_at > now() - interval '7 days' AND (ref_type = 'trade' OR ref_type IN ('vehicle', 'equipment') AND reason LIKE 'Fahrzeug von %')")
                .param("user", userId).query(Long.class).single();
        if (count >= max) {
            throw ApiException.conflict(who + " in den letzten 7 Tagen schon " + max + " Fahrzeuge gehandelt. Mehr geht erst später wieder.");
        }
    }

    private long loans(String column, long userId) {
        return db.sql("SELECT count(*) FROM vehicle_loans WHERE " + column + " = :user").param("user", userId).query(Long.class).single();
    }

    private Row row(long offerId) {
        return db.sql("SELECT id, vehicle_id, seller_id, alliance_id, buyer_id, kind, price, days FROM vehicle_offers WHERE id = :id AND ends_at > now()").param("id", offerId).query(Row.class).optional()
                .orElseThrow(VehicleTrade::closed);
    }

    private Vehicle own(long userId, long vehicleId) {
        return vehicles.find(vehicleId).filter(v -> v.userId() == userId).orElseThrow(VehicleTrade::gone);
    }

    private String name(long userId) {
        return db.sql("SELECT name FROM users WHERE id = :id").param("id", userId).query(String.class).single();
    }

    private void changed(long allianceId) {
        memberships.memberIds(allianceId).forEach(id -> events.publishEvent(new OwnListChanged(id, "market")));
    }

    private void notifyBoth(LoanRow loan) {
        events.publishEvent(new OwnListChanged(loan.ownerId, "market"));
        events.publishEvent(new OwnListChanged(loan.borrowerId, "market"));
    }

    private static ApiException gone() {
        return ApiException.notFound("Fahrzeug nicht gefunden.");
    }

    private static ApiException closed() {
        return ApiException.conflict("Dieses Angebot gibt es nicht mehr.");
    }
}
