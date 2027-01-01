package de.leitstellelive.clinics;

import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.alliances.TreasuryService;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.clinics.ClinicPlan.Step;
import de.leitstellelive.clinics.ClinicService.Case;
import de.leitstellelive.clinics.ClinicService.Origin;
import de.leitstellelive.clinics.ClinicService.State;
import de.leitstellelive.content.Age;
import de.leitstellelive.content.Catalog.Station;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.missions.MissionService;
import de.leitstellelive.rewards.BoosterService;
import de.leitstellelive.routing.Route;
import de.leitstellelive.routing.RoutingClient;
import de.leitstellelive.vehicles.Journeys;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.LongConsumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Was im Klinikbetrieb mit der Zeit geschieht: Patienten kommen von selbst, werden verlegt und entlassen, und die Klinik rechnet ab. */
@Component
@ConditionalOnWebApplication
public class ClinicOperations {

    private static final Logger log = LoggerFactory.getLogger(ClinicOperations.class);
    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");
    private static final int BATCH = 300;
    private static final Duration SETTLE = Duration.ofHours(1);
    /** So stark zählt der neueste Fall für den Ruf. */
    private static final double WEIGHT = 0.04;
    /** Ab dieser Auslastung nimmt die Klinik nur noch Notfälle auf. */
    static final double FULL = 0.9;
    private static final int MAX_CANDIDATES = 3;
    /** Der Besitzer oder jemand aus dem Verbund hat seit {@code :since} gespielt. */
    private static final String PLAYED = """
            CASE WHEN b.alliance_id IS NULL
                THEN EXISTS (SELECT 1 FROM users u WHERE u.id = b.user_id AND u.session_owner_id IS NULL AND u.practice_json IS NULL AND u.last_seen > :since)
                ELSE EXISTS (SELECT 1 FROM alliance_members m JOIN users u ON u.id = m.user_id WHERE m.alliance_id = b.alliance_id AND u.last_seen > :since) END""";

    private final JdbcClient db;
    private final Json json;
    private final Catalog catalog;
    private final GameSettings settings;
    private final BuildingService buildings;
    private final Memberships memberships;
    private final RoutingClient routing;
    private final Journeys journeys;
    private final ClinicService clinics;
    private final ClinicCases cases;
    private final TreasuryService treasury;
    private final BoosterService boosters;
    private final MissionService missions;
    private final TransactionTemplate tx;
    private final ClinicDesk desk;
    private final ClinicGroups groups;

    ClinicOperations(JdbcClient db, Json json, Catalog catalog, GameSettings settings, BuildingService buildings, Memberships memberships, RoutingClient routing, Journeys journeys,
                     ClinicService clinics, ClinicCases cases, TreasuryService treasury, BoosterService boosters, MissionService missions, TransactionTemplate tx, ClinicDesk desk, ClinicGroups groups) {
        this.groups = groups;
        this.desk = desk;
        this.db = db;
        this.json = json;
        this.catalog = catalog;
        this.settings = settings;
        this.buildings = buildings;
        this.memberships = memberships;
        this.routing = routing;
        this.journeys = journeys;
        this.clinics = clinics;
        this.cases = cases;
        this.treasury = treasury;
        this.boosters = boosters;
        this.missions = missions;
        this.tx = tx;
    }

    @Scheduled(fixedDelayString = "${app.clinics-pause:5000}")
    public synchronized void run() {
        each("SELECT DISTINCT building_id FROM clinic_cases WHERE state = 'STAY' AND ends_at <= now() LIMIT :limit", this::discharge);
        each("SELECT id FROM clinic_trips WHERE NOT arrived AND arrive_at <= now() ORDER BY arrive_at LIMIT :limit", this::arrive);
        each("SELECT id FROM clinic_trips WHERE arrived AND back_at <= now() LIMIT :limit", this::home);
        each("SELECT building_id FROM clinics WHERE settle_at <= now() ORDER BY settle_at LIMIT :limit", this::settle);
        if (settings.getBoolean(ClinicService.FEATURE)) {
            each("SELECT id FROM clinic_cases WHERE state = 'STAY' AND transfer_due <= now() ORDER BY severity, transfer_due LIMIT :limit", this::transfer);
            if (settings.getDouble("clinic.walkInsPerHour") > 0) {
                walkIns();
            }
        }
    }

    /** Legt neue Kliniken an und räumt Altes weg. */
    @Scheduled(fixedDelay = 60_000, initialDelay = 5_000)
    public void tidy() {
        List<Long> types = catalog.buildingTypes().stream().filter(t -> t.capacity().beds() > 0).map(Catalog.BuildingType::id).toList();
        if (!types.isEmpty()) {
            db.sql("INSERT INTO clinics (building_id) SELECT b.id FROM buildings b WHERE b.type_id IN (:types) "
                    + "AND NOT EXISTS (SELECT 1 FROM clinics c WHERE c.building_id = b.id) ON CONFLICT DO NOTHING").param("types", types).update();
        }
        double daily = settings.getDouble("announce.closuresPerDay");
        if (daily > 0 && desk.enabled()) {
            // Läuft einmal in der Minute. Betroffen sind nur Spieler, die da sind und ausweichen können.
            attempt(db.sql("SELECT c.building_id FROM clinics c JOIN buildings b ON b.id = c.building_id WHERE random() < :chance AND (c.closed_until IS NULL OR c.closed_until <= now()) "
                            + "AND " + PLAYED + " LIMIT :limit")
                    .param("chance", daily / 1440).param("since", Sql.ts(Sql.now().minus(Duration.ofHours(settings.getLong("clinic.activeHours"))))).param("limit", BATCH).query(Long.class).list(), this::trouble);
        }
        db.sql("DELETE FROM clinic_cases WHERE state = 'LEFT' AND ends_at < now() - make_interval(days => CAST(:days AS int))")
                .param("days", settings.getLong("clinic.keepDays")).update();
        db.sql("DELETE FROM clinic_days WHERE day < now() - interval '60 days'").update();
        groups.tidy();
        // Das Ziel wurde unterwegs abgerissen: Der Patient bleibt, wo er war.
        each("SELECT id FROM clinic_cases c WHERE state = 'TRANSFER' AND NOT EXISTS (SELECT 1 FROM clinic_trips t WHERE t.case_id = c.id) LIMIT :limit", this::stranded);
    }

    /** Die Klinik meldet sich von selbst ab, wenn in der Nähe eine andere des Besitzers weiter annimmt. */
    public void trouble(long buildingId) {
        Building clinic = buildings.find(buildingId).filter(b -> !b.unfinished() && b.beds() > 0).orElse(null);
        if (clinic == null) {
            return;
        }
        List<Building> near = neighbours(clinic).filter(b -> b.beds() > 0 && distance(clinic, b) <= settings.getLong("clinic.transferKm") * 1000.0).toList();
        if (near.size() > desk.closures(near.stream().map(Building::id).toList()).size()) {
            tx.executeWithoutResult(t -> buildings.lock(buildingId).ifPresent(b -> desk.close(b, new ClinicDesk.Closure(
                    Sql.now().plus(Duration.ofMinutes(settings.getLong("announce.closureMinutes"))), ClinicDesk.REASONS.get(ThreadLocalRandom.current().nextInt(ClinicDesk.REASONS.size()))))));
        }
    }

    private void each(String sql, LongConsumer action) {
        attempt(db.sql(sql).param("limit", BATCH).query(Long.class).list(), action);
    }

    private static void attempt(List<Long> ids, LongConsumer action) {
        ids.forEach(id -> {
            try {
                action.accept(id);
            } catch (RuntimeException e) {
                log.warn("Klinikbetrieb: {} nicht erledigt", id, e);
            }
        });
    }

    // Entlassung und Abrechnung

    private void discharge(long buildingId) {
        tx.executeWithoutResult(t -> {
            Building clinic = buildings.lock(buildingId).orElse(null);
            if (clinic == null) {
                return;
            }
            List<Case> leaving = db.sql("SELECT * FROM clinic_cases WHERE building_id = :id AND state = 'STAY' AND ends_at <= now() ORDER BY id FOR UPDATE")
                    .param("id", buildingId).query(clinics::map).list();
            leaving.forEach(c -> discharge(clinic, c));
            if (!leaving.isEmpty()) {
                clinics.changed(clinic, false);
            }
        });
    }

    private void discharge(Building clinic, Case c) {
        long credits = credits(clinic, c);
        db.sql("UPDATE clinic_cases SET state = 'LEFT', transfer_due = NULL, credits = :credits WHERE id = :id").param("credits", credits).param("id", c.id()).update();
        // Der erste Betrag startet die Uhr für die nächste Abrechnung. Wer nur auf die Fahrt in die Reha gewartet hat, bewertet die Klinik nicht.
        boolean rated = c.origin() != Origin.REHAB || c.suitable();
        db.sql("UPDATE clinics SET rating = rating * (1 - :weight) + :score * :weight, pending = pending + :credits, pending_count = pending_count + :paid, "
                        + "settle_at = CASE WHEN :credits > 0 THEN coalesce(settle_at, :settle) ELSE settle_at END WHERE building_id = :id")
                .param("weight", rated ? WEIGHT : 0.0).param("score", score(c)).param("credits", credits).param("paid", credits > 0 ? 1 : 0)
                .param("settle", Sql.ts(Sql.now().plus(SETTLE))).param("id", clinic.id()).update();
        clinics.count(clinic.id(), "discharged", 1);
        clinics.count(clinic.id(), "waited", c.waited());
        clinics.count(clinic.id(), "credits", credits);
        clinics.count(clinic.id(), "operations", c.steps().stream().filter(s -> s.station() == Station.THEATRE).count());
        clinics.count(clinic.id(), "births", c.steps().stream().anyMatch(s -> s.text().startsWith("Geburt") || s.text().equals("Kaiserschnitt")) ? 1 : 0);
        if (c.paid() && c.origin() != Origin.REHAB && (c.age() == null || c.age() >= Age.ADULT) && settings.getBoolean(ClinicService.FEATURE)) {
            cases.rehab(c.condition(), c.diagnosis()).filter(r -> ThreadLocalRandom.current().nextInt(100) < settings.getLong("clinic.rehabPercent"))
                    .ifPresent(r -> rehab(clinic, c, r));
        }
    }

    /** Anschlussreha: im eigenen Haus oder in einer anderen Klinik, in die ein Krankenwagen fährt. Ohne freien Platz geht der Patient nach Hause. */
    private void rehab(Building clinic, Case c, ClinicCases.Rehab rehab) {
        Duration time = Duration.ofMinutes(settings.getLong("clinic.rehabMinutes"));
        if (clinics.rehabPlaces(clinic) > 0) {
            clinics.enter(clinic, null, c.name(), rehab.name(), rehab.condition(), 3, ClinicCases.REHABILITATION, c.age(), Origin.REHAB, time);
            return;
        }
        List<Building> partners = groups.partners(clinic);
        if (!lenders(clinic, partners).isEmpty() && !targets(clinic, partners, ClinicCases.REHABILITATION, b -> clinics.rehabPlaces(b) > 0).isEmpty()) {
            clinics.awaitRehab(clinic, c.name(), rehab, 3, c.age(), time);
        }
    }

    /** Für Patienten aus Einsätzen ist die Vergütung schon mit der Übergabe geflossen. */
    private long credits(Building clinic, Case c) {
        if (c.origin() == Origin.REHAB && !c.suitable()) {
            // Die Reha hat nie begonnen.
            return 0;
        }
        double transferred = c.transferred() ? settings.getLong("clinic.transferCredits") : 0;
        if (c.origin() == Origin.RESCUE) {
            // Nach einem Testeinsatz oder einer Übung gibt es auch dafür nichts.
            return c.paid() ? missions.reward(Math.round(transferred)) : 0;
        }
        double severity = switch (c.severity()) {
            case 1 -> 2;
            case 2 -> 1.5;
            default -> 1;
        };
        double department = c.suitable() ? 1 + clinic.bonuses().getOrDefault(c.department(), 0) / 100.0 : settings.getDouble("economy.wrongDepartmentFactor");
        double basic = c.origin() == Origin.REHAB ? settings.getLong("clinic.rehabCredits") : settings.getLong("clinic.walkInCredits") * severity;
        return missions.reward(Math.round(basic * department * (1 + clinics.equipment(clinic).income() / 100.0) + transferred));
    }

    /** Wie zufrieden ein Patient geht, 0 bis 100. */
    static double score(Case c) {
        double waiting = Math.min(40, c.waited() / 60.0 * 4);
        double substitute = c.steps().stream().anyMatch(Step::substituted) ? 15 : 0;
        return Math.max(0, 100 - waiting - substitute - (c.suitable() ? 0 : 40));
    }

    private void settle(long buildingId) {
        tx.executeWithoutResult(t -> {
            record Due(long credits, int patients) {
            }
            // Erst das Gebäude, wie überall. Sonst wartet das Auflösen eines Verbands auf uns und wir auf das Auflösen.
            Building clinic = buildings.lock(buildingId).orElse(null);
            if (clinic == null) {
                return;
            }
            Due due = db.sql("SELECT pending, pending_count FROM clinics WHERE building_id = :id AND settle_at <= now() FOR UPDATE").param("id", buildingId)
                    .query((rs, i) -> new Due(rs.getLong(1), rs.getInt(2))).optional().orElse(null);
            if (due == null) {
                return;
            }
            db.sql("UPDATE clinics SET pending = 0, pending_count = 0, settle_at = NULL WHERE building_id = :id").param("id", buildingId).update();
            if (due.credits > 0) {
                String reason = "Klinikbetrieb: " + clinic.name() + ", " + due.patients + (due.patients == 1 ? " Patient" : " Patienten");
                if (clinic.allianceId() != null) {
                    treasury.earn(clinic.allianceId(), due.credits, reason, buildingId);
                } else {
                    treasury.income(boosters.boosted(Map.of(clinic.userId(), due.credits)), reason, "clinic", buildingId);
                }
            }
        });
    }

    // Patienten, die von selbst kommen

    private void walkIns() {
        // Nur solange jemand spielt. Danach geht es weiter, als wäre nichts gewesen, es sammelt sich nichts an.
        db.sql("""
                        SELECT c.building_id FROM clinics c JOIN buildings b ON b.id = c.building_id
                        WHERE c.next_arrival <= now() AND\s""" + PLAYED + " ORDER BY c.next_arrival LIMIT :limit")
                .param("since", Sql.ts(Sql.now().minus(Duration.ofHours(settings.getLong("clinic.activeHours"))))).param("limit", BATCH).query(Long.class).list().forEach(id -> {
                    try {
                        tx.executeWithoutResult(t -> walkIn(id));
                    } catch (RuntimeException e) {
                        log.warn("Klinik {} konnte niemanden aufnehmen", id, e);
                    }
                });
    }

    private void walkIn(long buildingId) {
        Building clinic = buildings.lock(buildingId).orElse(null);
        if (clinic == null) {
            return;
        }
        Instant now = Sql.now();
        double rating = db.sql("SELECT rating FROM clinics WHERE building_id = :id").param("id", buildingId).query(Double.class).single();
        double hourly = clinic.beds() == 0 ? 0 : perHour(clinic, rating, now.atZone(BERLIN).getHour());
        // Zufällig verteilt, im Mittel stimmt die Zahl je Stunde.
        long pause = hourly <= 0 ? 600 : Math.round(Math.min(6 * 3600, 3600 / hourly * (0.5 + ThreadLocalRandom.current().nextDouble())));
        db.sql("UPDATE clinics SET next_arrival = :next WHERE building_id = :id").param("next", Sql.ts(now.plusSeconds(Math.max(10, pause)))).param("id", buildingId).update();
        if (hourly <= 0 || clinic.unfinished() || isFull(clinic) || walkInsIn(buildingId) >= maxWalkIns(clinic)) {
            return;
        }
        ClinicCases.WalkIn w = cases.draw(clinic.departments());
        String department = w.departments().stream().filter(clinic.departments()::contains).findFirst().orElse(w.departments().get(0));
        Duration time = Duration.ofSeconds(settings.getLong("clinic.walkInMinutes") * 60 * (w.severity() == 1 ? 3 : w.severity() == 2 ? 2 : 1) / 2);
        int age = Age.draw(department, false, w.minAge(), w.maxAge());
        clinics.enter(clinic, null, age < Age.ADULT ? settings.randomChildName() : settings.randomName(), w.name(), null, w.severity(), department, age, Origin.WALK_IN, time);
    }

    /** Große Kliniken mit gutem Ruf sind gefragter, nachts ist es ruhiger. */
    double perHour(Building clinic, double rating, int hour) {
        double daytime = hour < 6 ? 0.3 : hour < 9 ? 0.8 : hour < 20 ? 1.2 : 0.7;
        return settings.getDouble("clinic.walkInsPerHour") * Math.min(4, Math.max(0.5, clinic.beds() / 10.0)) * (0.6 + 0.8 * rating / 100)
                * (1 + (clinics.equipment(clinic).walkIns() + groups.benefit(clinic).walkIns()) / 100.0) * daytime;
    }

    int walkInsIn(long buildingId) {
        return db.sql("SELECT count(*) FROM clinic_cases WHERE building_id = :id AND state = 'STAY' AND origin = 'WALK_IN'").param("id", buildingId).query(Integer.class).single();
    }

    int maxWalkIns(Building clinic) {
        return (int) Math.max(2, clinic.beds() * settings.getLong("clinic.walkInShare") / 100);
    }

    static boolean isFull(Building clinic) {
        return clinic.beds() > 0 && clinic.occupied() >= clinic.beds() * FULL;
    }

    // Verlegungen

    /** Sucht eine Klinik mit der fehlenden Fachabteilung und schickt den Patienten im eigenen Krankenwagen hin. */
    private void transfer(long caseId) {
        Case c = clinics.find(caseId).orElseThrow();
        Building from = buildings.find(c.buildingId()).orElseThrow();
        List<Building> partners = groups.partners(from);
        List<Building> lenders = lenders(from, partners);
        List<Building> targets = lenders.isEmpty() ? List.of() : targets(from, partners, c.department(), b -> hasRoom(b, c));
        if (targets.isEmpty() || Duration.between(Sql.now(), c.endsAt()).toSeconds() < 30) {
            stay(c);
            return;
        }
        Building lender = lenders.stream().filter(b -> busy(b.id()) < clinics.equipment(b).ambulances()).findFirst().orElse(null);
        if (lender == null) {
            db.sql("UPDATE clinic_cases SET transfer_due = :due WHERE id = :id").param("due", Sql.ts(Sql.now().plusSeconds(60))).param("id", caseId).update();
            return;
        }
        for (Building target : targets) {
            Route route = routing.route(from.position(), target.position()).map(journeys::ordinary).orElse(null);
            if (route != null) {
                if (!Boolean.TRUE.equals(tx.execute(t -> depart(c, from, target, route, lender)))) {
                    db.sql("UPDATE clinic_cases SET transfer_due = :due WHERE id = :id AND state = 'STAY'").param("due", Sql.ts(Sql.now().plusSeconds(60))).param("id", caseId).update();
                }
                return;
            }
        }
        stay(c);
    }

    /** Ohne Verlegung behandelt ihn die Klinik eben selbst. Wer nur auf die Reha gewartet hat, geht nach Hause. */
    private void stay(Case c) {
        boolean waiting = c.origin() == Origin.REHAB && !c.suitable();
        db.sql("UPDATE clinic_cases SET transfer_due = NULL, ends_at = CASE WHEN :waiting THEN now() ELSE ends_at END WHERE id = :id AND state = 'STAY'")
                .param("waiting", waiting).param("id", c.id()).update();
        if (waiting) {
            discharge(c.buildingId());
        }
    }

    private int busy(long buildingId) {
        return db.sql("SELECT count(*) FROM clinic_trips WHERE coalesce(lender_id, building_id) = :id").param("id", buildingId).query(Integer.class).single();
    }

    /** Kliniken, deren Krankenwagen für diese fahren: zuerst sie selbst, dann die übrigen Häuser ihrer Gruppe in der Nähe. */
    private List<Building> lenders(Building clinic, List<Building> partners) {
        double reach = settings.getLong("clinic.transferKm") * 1000.0;
        return Stream.concat(Stream.of(clinic), partners.stream().filter(b -> distance(clinic, b) <= reach).sorted(Comparator.comparingDouble(b -> distance(clinic, b))))
                .filter(b -> clinics.equipment(b).ambulances() > 0).toList();
    }

    /** Die nächsten Kliniken desselben Besitzers und seines Verbunds mit Fachabteilung und freiem Platz, Häuser derselben Gruppe zuerst. */
    private List<Building> targets(Building from, List<Building> group, String department, Predicate<Building> free) {
        double reach = settings.getLong("clinic.transferKm") * 1000.0;
        Set<Long> partners = group.stream().map(Building::id).collect(Collectors.toSet());
        List<Building> found = neighbours(from).filter(b -> b.departments().contains(department) && distance(from, b) <= reach && free.test(b))
                .sorted(Comparator.comparing((Building b) -> !partners.contains(b.id())).thenComparingDouble(b -> distance(from, b))).toList();
        Set<Long> closed = desk.closures(found.stream().map(Building::id).toList()).keySet();
        return found.stream().filter(b -> !closed.contains(b.id())).limit(MAX_CANDIDATES).toList();
    }

    /** Alle anderen fertigen Gebäude desselben Besitzers und seines Verbunds. */
    private Stream<Building> neighbours(Building from) {
        Stream<Building> own = from.allianceId() == null ? buildings.ofUser(from.userId()).stream() : Stream.empty();
        Long alliance = from.allianceId() != null ? from.allianceId() : memberships.of(from.userId()).map(Memberships.Membership::allianceId).orElse(null);
        return Stream.concat(own, alliance == null ? Stream.empty() : buildings.ofAlliance(alliance).stream()).filter(b -> b.id() != from.id() && !b.unfinished());
    }

    private boolean hasRoom(Building target, Case c) {
        if (c.origin() == Origin.REHAB) {
            return clinics.rehabPlaces(target) > 0;
        }
        return target.beds() > 0 && (c.person() == null ? !isFull(target) && walkInsIn(target.id()) < maxWalkIns(target) : target.occupied() < target.beds());
    }

    /** @param lender die Klinik, deren Krankenwagen fährt */
    private boolean depart(Case known, Building from, Building to, Route route, Building lender) {
        for (long id : Stream.of(from.id(), to.id(), lender.id()).distinct().sorted().toList()) {
            if (buildings.lock(id).isEmpty()) {
                return false;
            }
        }
        Building target = buildings.find(to.id()).orElseThrow();
        Case c = clinics.find(known.id()).filter(x -> x.state() == State.STAY && x.buildingId() == from.id()).orElse(null);
        if (busy(lender.id()) >= clinics.equipment(buildings.find(lender.id()).orElseThrow()).ambulances()
                || lender.id() != from.id() && groups.partners(from).stream().noneMatch(b -> b.id() == lender.id())) {
            return false;
        }
        if (c == null || !hasRoom(target, c) || !target.position().equals(to.position()) || !buildings.find(from.id()).orElseThrow().position().equals(from.position())) {
            return false;
        }
        // Ein Patient aus einem Einsatz belegt ab jetzt das Bett am Ziel.
        if (c.person() != null && db.sql("UPDATE mission_persons SET building_id = :target WHERE id = :id AND state = 'ADMITTED' AND building_id = :from")
                .param("target", to.id()).param("id", c.person()).param("from", from.id()).update() == 0) {
            return false;
        }
        Instant now = Sql.now();
        Instant arrive = now.plusMillis(route.timeMs());
        db.sql("UPDATE clinic_cases SET state = 'TRANSFER', transfer_due = NULL, ends_at = :arrive WHERE id = :id").param("arrive", Sql.ts(arrive.plusSeconds(30))).param("id", c.id()).update();
        db.sql("INSERT INTO clinic_trips (building_id, target_id, case_id, route_json, depart_at, arrive_at, back_at, lender_id) "
                        + "VALUES (:from, :to, :case, :route, :depart, :arrive, :back, :lender)").param("lender", lender.id())
                .param("from", from.id()).param("to", to.id()).param("case", c.id()).param("route", json.write(route)).param("depart", Sql.ts(now))
                .param("arrive", Sql.ts(arrive)).param("back", Sql.ts(arrive.plusMillis(route.timeMs()).plus(HANDOVER))).update();
        clinics.count(from.id(), "transfers_out", 1);
        clinics.replan(from, now);
        clinics.changed(from, true);
        clinics.changed(target, true);
        if (c.person() != null) {
            buildings.changed(from);
            buildings.changed(target);
        }
        return true;
    }

    /** So lange steht der Krankenwagen am Ziel, bevor er zurückfährt. */
    static final Duration HANDOVER = Duration.ofMinutes(1);

    private void arrive(long tripId) {
        tx.executeWithoutResult(t -> {
            record Trip(long from, long to, long caseId) {
            }
            Trip trip = db.sql("SELECT building_id, target_id, case_id FROM clinic_trips WHERE id = :id AND NOT arrived").param("id", tripId)
                    .query((rs, i) -> new Trip(rs.getLong(1), rs.getLong(2), rs.getLong(3))).optional().orElse(null);
            Building target = trip == null ? null : buildings.lock(trip.to).orElse(null);
            Case c = target == null ? null : clinics.find(trip.caseId).orElse(null);
            if (c == null) {
                return;
            }
            String from = buildings.find(trip.from).map(Building::name).orElse("andere Klinik");
            Instant now = Sql.now();
            // Was die erste Klinik noch vorhatte, übernimmt jetzt die Fachabteilung.
            long seconds = clinics.seconds(target, Duration.ofSeconds(c.steps().stream().mapToLong(Step::seconds).sum()));
            db.sql("UPDATE clinic_cases SET building_id = :to, state = 'STAY', transferred = true, suitable = :suitable, arrived_at = :now, ends_at = :now, waited = 0, steps_json = :steps WHERE id = :id")
                    .param("to", target.id()).param("suitable", ClinicService.isSuitable(target, c.department())).param("now", Sql.ts(now))
                    .param("steps", json.write(cases.afterTransfer(c.condition(), c.diagnosis(), from, seconds, clinics.equipment(target).present()))).param("id", c.id()).update();
            db.sql("UPDATE clinic_trips SET arrived = true WHERE id = :id").param("id", tripId).update();
            db.sql("INSERT INTO clinics (building_id) VALUES (:id) ON CONFLICT DO NOTHING").param("id", target.id()).update();
            clinics.count(target.id(), c.origin() == Origin.REHAB ? "rehab" : "transfers_in", 1);
            clinics.replan(target, now);
            clinics.changed(target, true);
        });
    }

    private void home(long tripId) {
        tx.executeWithoutResult(t -> db.sql("DELETE FROM clinic_trips WHERE id = :id RETURNING building_id").param("id", tripId).query(Long.class).optional()
                .flatMap(buildings::find).ifPresent(b -> clinics.changed(b, true)));
    }

    private void stranded(long caseId) {
        tx.executeWithoutResult(t -> clinics.find(caseId).flatMap(c -> buildings.lock(c.buildingId())).ifPresent(clinic -> {
            Case c = clinics.find(caseId).filter(x -> x.state() == State.TRANSFER).orElse(null);
            if (c != null) {
                db.sql("UPDATE clinic_cases SET state = 'STAY', ends_at = :ends WHERE id = :id").param("ends", Sql.ts(c.steps().get(c.steps().size() - 1).end())).param("id", caseId).update();
                clinics.replan(clinic, Sql.now());
                clinics.changed(clinic, true);
            }
        }));
    }

    private static double distance(Building a, Building b) {
        double x = (b.lon() - a.lon()) * Math.cos(Math.toRadians(a.lat()));
        return Math.hypot(x, b.lat() - a.lat()) * 111_320;
    }

    /** Fahrt für die Karte: zurück geht es auf demselben Weg. */
    static Route reversed(Route route) {
        int last = route.points().length - 1;
        List<double[]> points = new ArrayList<>(List.of(route.points()));
        Collections.reverse(points);
        long[] times = new long[last + 1];
        for (int i = 0; i <= last; i++) {
            times[i] = route.times()[last] - route.times()[last - i];
        }
        return new Route(route.distance(), route.timeMs(), points.toArray(double[][]::new), times);
    }
}
