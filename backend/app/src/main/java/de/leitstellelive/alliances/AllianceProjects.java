package de.leitstellelive.alliances;

import de.leitstellelive.alliances.Rank.Right;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.AllianceFundsChanged;
import de.leitstellelive.core.GameEvents.AllianceProjectRaised;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.users.InboxService;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Verbandsprojekte: Die Kasse zahlt nach und nach auf die nächste Stufe ein. Ist sie bezahlt, sind alle Mitglieder in
 * diesem Bereich dauerhaft etwas schneller. Das wirkt zusätzlich zu Boostern.
 */
@Service
public class AllianceProjects {

    /** Die Namen sind dieselben wie bei den Boostern. */
    public enum Kind {
        TRAINING("Gemeinsame Ausbildung", "Lehrgänge", "gehen Lehrgänge"),
        BUILD("Bauhof des Verbunds", "Bauarbeiten", "gehen Bauarbeiten"),
        STAFF("Nachwuchsarbeit", "Personalwerbung", "geht die Personalwerbung"),
        WORK("Gemeinsame Übungen", "die Arbeit an Einsätzen", "geht die Arbeit an Einsätzen");

        private final String label;
        private final String effect;
        private final String verb;

        Kind(String label, String effect, String verb) {
            this.label = label;
            this.effect = effect;
            this.verb = verb;
        }

        public String label() {
            return label;
        }
    }

    /**
     * @param stage   fertige Stufen
     * @param percent so viel schneller geht es jetzt
     * @param paid    für die nächste Stufe schon eingezahlt
     * @param price   was die nächste Stufe kostet, {@code null} wenn alle fertig sind
     */
    public record Project(Kind kind, String label, String effect, int stage, double percent, long paid, Long price) {
    }

    private record Row(int stage, long paid) {
    }

    private static final String FEATURE = "feature.allianceFunds";

    private final JdbcClient db;
    private final GameSettings settings;
    private final Memberships memberships;
    private final TreasuryService treasury;
    private final InboxService inbox;
    private final ApplicationEventPublisher events;

    AllianceProjects(JdbcClient db, GameSettings settings, Memberships memberships, TreasuryService treasury, InboxService inbox,
                     ApplicationEventPublisher events) {
        this.db = db;
        this.settings = settings;
        this.memberships = memberships;
        this.treasury = treasury;
        this.inbox = inbox;
        this.events = events;
    }

    /** So viel schneller ist der Spieler durch das Projekt seines Verbunds, 1 ohne Wirkung. */
    public double factor(long userId, Kind kind) {
        return !settings.getBoolean(FEATURE) ? 1 : factor(db.sql("SELECT p.stage FROM alliance_projects p JOIN alliance_members m "
                        + "ON m.alliance_id = p.alliance_id WHERE m.user_id = :user AND p.kind = :kind")
                .param("user", userId).param("kind", kind.name()).query(Integer.class).optional().orElse(0));
    }

    /** Dasselbe für Gebäude, die dem Verbund gehören. */
    public double allianceFactor(long allianceId, Kind kind) {
        return !settings.getBoolean(FEATURE) ? 1 : factor(row(allianceId, kind).stage);
    }

    /** Alle Projekte mit Wirkung auf den Spieler. */
    public Map<Kind, Double> factors(long userId) {
        Map<Kind, Double> result = new EnumMap<>(Kind.class);
        if (settings.getBoolean(FEATURE)) {
            db.sql("SELECT p.kind, p.stage FROM alliance_projects p JOIN alliance_members m ON m.alliance_id = p.alliance_id "
                    + "WHERE m.user_id = :user AND p.stage > 0").param("user", userId)
                    .query(rs -> { result.put(Kind.valueOf(rs.getString(1)), factor(rs.getInt(2))); });
        }
        return result;
    }

    private double factor(int stage) {
        return 1 + percent(stage) / 100;
    }

    private double percent(int stage) {
        return Math.min(stage, settings.getLong("alliance.projectStages")) * settings.getDouble("alliance.projectPercent");
    }

    /** Jede Stufe kostet so viel mehr, wie sie hoch ist: 1-, 3-, 6-, 10-, 15-mal den Grundpreis. */
    static long price(long base, int stage) {
        return base * stage * (stage + 1) / 2;
    }

    public List<Project> of(long allianceId) {
        List<Project> result = new ArrayList<>();
        for (Kind kind : Kind.values()) {
            Row row = row(allianceId, kind);
            result.add(new Project(kind, kind.label, kind.effect, row.stage, percent(row.stage), row.paid,
                    row.stage >= settings.getLong("alliance.projectStages") ? null : price(settings.getLong("alliance.projectPrice"), row.stage + 1)));
        }
        return result;
    }

    private Row row(long allianceId, Kind kind) {
        return db.sql("SELECT stage, paid FROM alliance_projects WHERE alliance_id = :id AND kind = :kind").param("id", allianceId)
                .param("kind", kind.name()).query((rs, i) -> new Row(rs.getInt(1), rs.getLong(2))).optional().orElse(new Row(0, 0));
    }

    /**
     * Zahlt aus der Kasse ein, höchstens bis zur nächsten Stufe.
     *
     * @param stage Stufe, auf die der Spieler einzahlen wollte. Ist sie inzwischen fertig, geht das Geld nicht in die nächste
     */
    @Transactional
    public void pay(long userId, Kind kind, int stage, long amount) {
        if (!settings.getBoolean(FEATURE)) {
            throw ApiException.conflict("Verbandsprojekte sind zurzeit abgeschaltet.");
        }
        long allianceId = memberships.require(userId, Right.FINANCE).allianceId();
        memberships.lockAlliance(allianceId);
        if (memberships.holdWith(userId, Right.FINANCE).allianceId() != allianceId) {
            throw ApiException.conflict("Du hast den Verbund gewechselt.");
        }
        Row row = row(allianceId, kind);
        if (row.stage >= settings.getLong("alliance.projectStages")) {
            throw ApiException.conflict("Dieses Projekt ist schon ganz fertig.");
        }
        if (stage != row.stage + 1) {
            throw ApiException.conflict("Diese Stufe ist gerade fertig geworden. Bitte sieh dir den neuen Stand an.");
        }
        long price = price(settings.getLong("alliance.projectPrice"), stage);
        // Senkt das Team den Preis, kann schon genug eingezahlt sein.
        long paying = Math.max(0, Math.min(amount, price - row.paid));
        boolean done = row.paid + paying >= price;
        store(allianceId, kind, done ? stage : row.stage, done ? 0 : row.paid + paying);
        if (row.paid > price) {
            treasury.bookBack(allianceId, row.paid - price, "Projekt „" + kind.label + "“, zu viel eingezahlt");
        }
        if (paying > 0) {
            treasury.book(allianceId, userId, -paying, "Projekt „" + kind.label + "“, Stufe " + stage);
        }
        if (done) {
            memberships.memberIds(allianceId).forEach(id -> inbox.send(id, "Verbandsprojekt: " + kind.label,
                    "Stufe " + stage + " ist fertig. Ab jetzt " + kind.verb + " bei allen Mitgliedern dauerhaft um "
                            + number(percent(stage)) + " % schneller."));
            events.publishEvent(new AllianceProjectRaised(allianceId, kind.name()));
        }
        events.publishEvent(new AllianceFundsChanged(allianceId));
    }

    private static String number(double value) {
        return value == Math.rint(value) ? Long.toString((long) value) : Double.toString(value).replace('.', ',');
    }

    private void store(long allianceId, Kind kind, int stage, long paid) {
        db.sql("INSERT INTO alliance_projects (alliance_id, kind, stage, paid) VALUES (:id, :kind, :stage, :paid) "
                        + "ON CONFLICT (alliance_id, kind) DO UPDATE SET stage = excluded.stage, paid = excluded.paid")
                .param("id", allianceId).param("kind", kind.name()).param("stage", stage).param("paid", paid).update();
    }

    /** Setzt die Stufe durch das Team. Was auf die nächste Stufe eingezahlt war, passt danach nicht mehr und geht zurück in die Kasse. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void setStage(long allianceId, Kind kind, int stage) {
        memberships.lockAlliance(allianceId);
        long paid = row(allianceId, kind).paid;
        store(allianceId, kind, stage, 0);
        if (paid > 0) {
            treasury.bookBack(allianceId, paid, "Projekt „" + kind.label + "“, Einzahlung zurück");
        }
        events.publishEvent(new AllianceProjectRaised(allianceId, kind.name()));
        events.publishEvent(new AllianceFundsChanged(allianceId));
    }

    /** Ein Verbund geht in einem anderen auf: Je Projekt gilt die höhere Stufe. Beide sind gesperrt. */
    void merge(long target, long source) {
        for (Kind kind : Kind.values()) {
            Row own = row(target, kind);
            Row other = row(source, kind);
            if (other.stage > own.stage) {
                store(target, kind, other.stage, own.paid);
                events.publishEvent(new AllianceProjectRaised(target, kind.name()));
            }
        }
    }

    /** @return was auf unfertige Stufen eingezahlt war, es gehört wieder in die Kasse */
    long close(long allianceId) {
        return db.sql("WITH open AS (SELECT kind, paid FROM alliance_projects WHERE alliance_id = :id FOR UPDATE), "
                        + "emptied AS (UPDATE alliance_projects p SET paid = 0 FROM open o WHERE p.alliance_id = :id AND p.kind = o.kind) "
                        + "SELECT coalesce(sum(paid), 0) FROM open")
                .param("id", allianceId).query(Long.class).single();
    }
}
