package de.leitstellelive.alliances;

import de.leitstellelive.alliances.Memberships.Membership;
import de.leitstellelive.alliances.Rank.Right;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.AllianceChanged;
import de.leitstellelive.core.GameEvents.TreasuryChanged;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.BankService;
import de.leitstellelive.economy.EconomyService;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Verbundskasse: Spenden, Abgabe auf Einnahmen, Ausgaben und Kontoauszug. */
@Service
public class TreasuryService {

    /**
     * Eine Zeile im Auszug. Die Abgabe eines Mitglieds steht je Tag in einer Zeile. Mit jeder Einnahme bekommt sie eine neue Nummer und
     * rückt nach oben.
     *
     * @param taxDay Tag der Abgabe, sonst leer
     */
    public record Entry(long id, String member, long amount, String reason, Instant createdAt, LocalDate taxDay) {
    }

    /** @param version Stand des Verbunds, zu dem dieser Betrag gehört */
    public record Balance(long version, long treasury) {
    }

    private record Tax(long allianceId, int percent) {
    }

    private record Due(long allianceId, long userId, long amount) {
    }

    private final JdbcClient db;
    private final Memberships memberships;
    private final EconomyService economy;
    private final BuildingService buildings;
    private final BankService bank;
    private final ApplicationEventPublisher events;

    TreasuryService(JdbcClient db, Memberships memberships, EconomyService economy, BuildingService buildings, BankService bank,
                    ApplicationEventPublisher events) {
        this.db = db;
        this.memberships = memberships;
        this.economy = economy;
        this.buildings = buildings;
        this.bank = bank;
        this.events = events;
    }

    /**
     * Schreibt Einnahmen aus Einsätzen und Transporten gut und führt die Abgabe an den Verbund ab. Konten und Kassen
     * werden immer in derselben Reihenfolge gesperrt, damit sich gleichzeitige Abschlüsse nicht blockieren.
     *
     * @param amounts Betrag je Spieler
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void income(Map<Long, Long> amounts, String reason, String refType, long refId) {
        List<Due> dues = new ArrayList<>();
        new TreeMap<>(amounts).forEach((userId, amount) -> {
            if (amount <= 0) {
                return;
            }
            economy.book(userId, amount, reason, refType, refId);
            Tax tax = db.sql("SELECT a.id, a.tax_percent FROM alliance_members m JOIN alliances a "
                            + "ON a.id = m.alliance_id WHERE m.user_id = :user").param("user", userId)
                    .query((rs, i) -> new Tax(rs.getLong(1), rs.getInt(2))).optional().orElse(null);
            long due = tax == null ? 0 : amount * tax.percent / 100;
            if (due > 0) {
                // Die Einnahme deckt sie immer. Ein Konto im Minus darf den Abschluss eines Einsatzes nicht verhindern.
                economy.takeBack(userId, due, "Verbundsabgabe (" + tax.percent + " %)", "alliance", tax.allianceId);
                dues.add(new Due(tax.allianceId, userId, due));
            }
        });
        dues.stream().sorted(Comparator.comparingLong(Due::allianceId))
                .forEach(d -> collect(d.allianceId, d.userId, d.amount));
    }

    @Transactional
    public void donate(long userId, long amount) {
        Membership member = memberships.hold(userId).orElseThrow(Memberships::noAlliance);
        bank.requireNoCredit(userId);
        economy.book(userId, -amount, "Spende an die Verbundskasse", "alliance", member.allianceId());
        buildings.requireFirstVehicleAffordable(userId);
        book(member.allianceId(), userId, amount, "Spende");
    }

    /** Bucht auf die Kasse. Reicht das Geld für eine Ausgabe nicht, wird die ganze Transaktion verworfen. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void book(long allianceId, long userId, long amount, String reason) {
        book(allianceId, userId, amount, reason, null);
    }

    /** @param buildingId Gebäude, für das die Kasse zahlt oder etwas zurückbekommt */
    @Transactional(propagation = Propagation.MANDATORY)
    public void book(long allianceId, long userId, long amount, String reason, Long buildingId) {
        change(allianceId, amount);
        db.sql("INSERT INTO alliance_transactions (alliance_id, user_id, amount, reason, building_id) "
                        + "VALUES (:alliance, :user, :amount, :reason, :building)").param("building", buildingId, Types.BIGINT)
                .param("alliance", allianceId).param("user", userId).param("amount", amount).param("reason", reason)
                .update();
    }

    /** Was ein Gebäude des Verbunds von selbst verdient. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void earn(long allianceId, long amount, String reason, long buildingId) {
        change(allianceId, amount);
        db.sql("INSERT INTO alliance_transactions (alliance_id, amount, reason, building_id) VALUES (:alliance, :amount, :reason, :building)")
                .param("alliance", allianceId).param("amount", amount).param("reason", reason).param("building", buildingId).update();
    }

    /** Buchung des Teams, sie erscheint mit Begründung im Kontoauszug des Verbunds. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void bookByTeam(long allianceId, long amount, String reason) {
        change(allianceId, amount);
        db.sql("INSERT INTO alliance_transactions (alliance_id, amount, reason) VALUES (:alliance, :amount, :reason)")
                .param("alliance", allianceId).param("amount", amount).param("reason", "Admin-Buchung: " + reason)
                .update();
    }

    /** Geld, das zurückgelegt war und nicht gebraucht wurde. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void bookBack(long allianceId, long amount, String reason) {
        change(allianceId, amount);
        db.sql("INSERT INTO alliance_transactions (alliance_id, amount, reason) VALUES (:alliance, :amount, :reason)")
                .param("alliance", allianceId).param("amount", amount).param("reason", reason).update();
    }

    private void collect(long allianceId, long userId, long amount) {
        if (!add(allianceId, amount)) {
            // Der Verbund wurde gerade aufgelöst.
            economy.book(userId, amount, "Verbundsabgabe zurück", "alliance", allianceId);
            return;
        }
        db.sql("""
                        INSERT INTO alliance_transactions (alliance_id, user_id, amount, reason, tax_day)
                        VALUES (:alliance, :user, :amount, 'Abgabe',
                            (now() AT TIME ZONE 'Europe/Berlin')::date)
                        ON CONFLICT (alliance_id, user_id, tax_day) DO UPDATE
                        SET amount = alliance_transactions.amount + excluded.amount, id = excluded.id, created_at = excluded.created_at""")
                .param("alliance", allianceId).param("user", userId).param("amount", amount).update();
    }

    private void change(long allianceId, long amount) {
        if (!add(allianceId, amount)) {
            throw ApiException.conflict("Dafür reicht die Verbundskasse nicht aus.");
        }
    }

    /** @return {@code false}, wenn das Geld nicht reicht oder es den Verbund nicht mehr gibt */
    private boolean add(long allianceId, long amount) {
        int changed = db.sql("UPDATE alliances SET treasury = treasury + :amount, version = version + 1 "
                        + "WHERE id = :id AND treasury + :amount >= 0")
                .param("amount", amount).param("id", allianceId).update();
        if (changed == 0) {
            return false;
        }
        events.publishEvent(new TreasuryChanged(allianceId));
        return true;
    }

    @Transactional
    public void setTax(long userId, int percent) {
        long allianceId = memberships.holdWith(userId, Right.FINANCE).allianceId();
        db.sql("UPDATE alliances SET tax_percent = :percent, version = version + 1 WHERE id = :id")
                .param("percent", percent).param("id", allianceId).update();
        events.publishEvent(new AllianceChanged(allianceId));
    }

    public Optional<Balance> balance(long allianceId) {
        return db.sql("SELECT version, treasury FROM alliances WHERE id = :id").param("id", allianceId)
                .query((rs, i) -> new Balance(rs.getLong(1), rs.getLong(2))).optional();
    }

    /** Auszug für alle Mitglieder, neueste Zeile zuerst. */
    public List<Entry> statement(long userId, long beforeId) {
        return statementOf(memberships.require(userId).allianceId(), beforeId);
    }

    List<Entry> statementOf(long allianceId, long beforeId) {
        return db.sql("SELECT t.id, u.name, t.amount, t.reason, t.created_at, t.tax_day FROM alliance_transactions t "
                        + "LEFT JOIN users u ON u.id = t.user_id WHERE t.alliance_id = :alliance AND t.id < :before "
                        + "ORDER BY t.id DESC LIMIT 50")
                .param("alliance", allianceId).param("before", beforeId)
                .query((rs, i) -> new Entry(rs.getLong(1), rs.getString(2), rs.getLong(3), rs.getString(4),
                        Sql.instant(rs, "created_at"), rs.getObject("tax_day", LocalDate.class))).list();
    }
}
