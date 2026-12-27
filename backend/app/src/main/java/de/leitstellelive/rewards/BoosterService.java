package de.leitstellelive.rewards;

import de.leitstellelive.alliances.AllianceProjects;
import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.AllianceProjectRaised;
import de.leitstellelive.core.GameEvents.MembershipChanged;
import de.leitstellelive.core.GameEvents.RewardsChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobService;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Booster im Bestand der Spieler und ihre Wirkung. Wer einen einsetzt, startet damit seine Laufzeit. Läuft schon ein
 * gleicher, beginnt der neue erst danach. Wirken der eigene und einer des Verbunds zugleich, zählt der stärkere.
 */
@Service
public class BoosterService {

    /** Herkunft eines Boosters, den der Verbund bezahlt hat. */
    public static final String TREASURY = "Verbundskasse";
    /** Mit diesem Job beginnt und endet die Wirkung auf Einsätze, die gerade abgearbeitet werden. */
    public static final String JOB = "mission.booster";
    /** Rechnet die laufenden Einsätze eines Spielers neu, wenn für ihn ab jetzt andere Booster gelten. */
    public static final String PACE_JOB = "mission.pace";
    /** Mit diesen Jobs wirkt ein Booster zu Beginn auch auf laufende Bauarbeiten und Werbeaktionen. */
    public static final String BUILD_JOB = "construction.booster";
    public static final String STAFF_JOB = "campaign.booster";
    /** Mit diesem Job werden zu Beginn auch Fahrzeuge schneller, die schon unterwegs sind. */
    public static final String TRIP_JOB = "vehicle.booster";
    /** Weiter im Voraus lassen sich gleiche Booster nicht aneinanderreihen. */
    private static final Duration MAX_AHEAD = Duration.ofDays(7);

    public enum Kind {
        /** Fahrten, die während der Laufzeit beginnen oder schon laufen */
        SPEED("Fahrgeschwindigkeit"),
        /** Abarbeitung von Einsätzen */
        WORK("Einsatzgeschwindigkeit"),
        /** Vergütung für Einsätze, Transporte und Versorgung */
        CREDITS("Credits"),
        /** Bauarbeiten, die während der Laufzeit beginnen oder schon laufen */
        BUILD("Baugeschwindigkeit"),
        /** Lehrgänge, die während der Laufzeit beginnen */
        TRAINING("Lehrgangsgeschwindigkeit"),
        /** Personalwerbung, die während der Laufzeit beginnt oder schon läuft: schneller fertig und mehr Leute */
        STAFF("Personalgewinnung");

        private final String label;

        Kind(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    public enum Scope { PLAYER, ALLIANCE }

    /** Was verschenkt wird. */
    public record Gift(Kind kind, Scope scope, double factor, int minutes) {
        public String label() {
            return (scope == Scope.ALLIANCE ? "Verbandsbooster " : "Booster ") + kind.label() + " x"
                    + (factor == Math.rint(factor) ? Long.toString((long) factor) : Double.toString(factor).replace('.', ','))
                    + ", " + minutes + " Minuten";
        }
    }

    /**
     * @param owner    wer ihn bekommen hat
     * @param source   woher er kommt, z. B. „Tägliche Belohnung“
     * @param startsAt {@code null}, solange er nicht eingesetzt ist
     */
    public record Booster(long id, long userId, String owner, Kind kind, Scope scope, double factor, int minutes,
                          String source, Instant createdAt, Long allianceId, Instant startsAt, Instant endsAt) {
        public Gift gift() {
            return new Gift(kind, scope, factor, minutes);
        }
    }

    private static final String SELECT = "SELECT b.*, u.name AS owner FROM boosters b JOIN users u ON u.id = b.user_id ";
    private static final String REACHES = "(b.scope = 'PLAYER' AND b.user_id = :user OR b.scope = 'ALLIANCE' AND b.alliance_id = "
            + "(SELECT m.alliance_id FROM alliance_members m WHERE m.user_id = :user))";

    private final JdbcClient db;
    private final GameSettings settings;
    private final Memberships memberships;
    private final AllianceProjects projects;
    private final JobService jobs;
    private final ApplicationEventPublisher events;

    BoosterService(JdbcClient db, GameSettings settings, Memberships memberships, AllianceProjects projects, JobService jobs,
                   ApplicationEventPublisher events) {
        this.db = db;
        this.settings = settings;
        this.memberships = memberships;
        this.projects = projects;
        this.jobs = jobs;
        this.events = events;
    }

    public boolean enabled() {
        return settings.getBoolean("feature.boosters");
    }

    Map<AllianceProjects.Kind, Double> lasting(long userId) {
        return projects.factors(userId);
    }

    /** Das Verbandsprojekt für denselben Bereich, falls es eins gibt. */
    private static Optional<AllianceProjects.Kind> project(Kind kind) {
        return Arrays.stream(AllianceProjects.Kind.values()).filter(k -> k.name().equals(kind.name())).findFirst();
    }

    /** So viel schneller oder mehr gilt für den Spieler gerade, 1 ohne Booster und ohne Verbandsprojekt. */
    public double factor(long userId, Kind kind) {
        double lasting = project(kind).map(k -> projects.factor(userId, k)).orElse(1.0);
        return !enabled() ? lasting : lasting * db.sql("SELECT coalesce(max(b.factor), 1) FROM boosters b WHERE b.kind = :kind "
                        + "AND b.starts_at <= :now AND b.ends_at > :now AND " + REACHES)
                .param("kind", kind.name()).param("now", Sql.ts(Sql.now())).param("user", userId)
                .query(Double.class).single();
    }

    /** Wie {@link #factor}, aber nur aus Verbandsboostern, für Gebäude des Verbunds. */
    public double allianceFactor(long allianceId, Kind kind) {
        double lasting = project(kind).map(k -> projects.allianceFactor(allianceId, k)).orElse(1.0);
        return !enabled() ? lasting : lasting * db.sql("SELECT coalesce(max(factor), 1) FROM boosters WHERE kind = :kind AND scope = 'ALLIANCE' "
                        + "AND alliance_id = :alliance AND starts_at <= :now AND ends_at > :now")
                .param("kind", kind.name()).param("now", Sql.ts(Sql.now())).param("alliance", allianceId)
                .query(Double.class).single();
    }

    /** Vergütung mit den Credits-Boostern der Empfänger. */
    public Map<Long, Long> boosted(Map<Long, Long> credits) {
        Map<Long, Long> result = new TreeMap<>();
        credits.forEach((userId, amount) -> result.put(userId,
                amount <= 0 ? amount : Math.round(amount * factor(userId, Kind.CREDITS))));
        return result;
    }

    /** Noch nicht eingesetzte Booster, der älteste zuerst. */
    public List<Booster> stock(long userId) {
        return db.sql(SELECT + "WHERE b.user_id = :user AND b.starts_at IS NULL ORDER BY b.id LIMIT 200")
                .param("user", userId).query(this::map).list();
    }

    /** Laufende und schon eingereihte Booster, die für den Spieler gelten. */
    public List<Booster> active(long userId) {
        return db.sql(SELECT + "WHERE b.ends_at > :now AND " + REACHES + " ORDER BY b.starts_at, b.id")
                .param("now", Sql.ts(Sql.now())).param("user", userId).query(this::map).list();
    }

    /** Alle laufenden und eingereihten Booster (Admin-Bereich). */
    public List<Booster> allActive() {
        return db.sql(SELECT + "WHERE b.ends_at > :now ORDER BY b.ends_at LIMIT 300").param("now", Sql.ts(Sql.now()))
                .query(this::map).list();
    }

    public Optional<Booster> find(long id) {
        return db.sql(SELECT + "WHERE b.id = :id").param("id", id).query(this::map).optional();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void give(long userId, Gift gift, String source) {
        insert(gift, source, "SELECT id FROM users WHERE id = :target", userId, 1);
        events.publishEvent(new RewardsChanged(userId));
    }

    /**
     * Verteilt durch das Team. Die Empfänger sagt der Aufrufer Bescheid.
     *
     * @param allianceId nur dessen Mitglieder
     * @param userId     nur dieser Spieler, ohne beide bekommen ihn alle
     * @return Zahl der Empfänger
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int distribute(Long allianceId, Long userId, Gift gift, int count, String source) {
        String receivers = userId != null ? "SELECT id FROM users WHERE id = :target"
                : allianceId != null ? "SELECT user_id FROM alliance_members WHERE alliance_id = :target"
                : "SELECT id FROM users WHERE session_owner_id IS NULL AND CAST(:target AS bigint) IS NULL";
        return insert(gift, source, receivers, userId != null ? userId : allianceId, count) / count;
    }

    private int insert(Gift gift, String source, String receivers, Long target, int count) {
        return db.sql("INSERT INTO boosters (user_id, kind, scope, factor, minutes, source) SELECT r.id, :kind, :scope, :factor, "
                        + ":minutes, :source FROM (" + receivers + ") r(id), generate_series(1, :count)")
                .param("kind", gift.kind.name()).param("scope", gift.scope.name()).param("factor", gift.factor)
                .param("minutes", gift.minutes).param("source", source).param("target", target, Types.BIGINT)
                .param("count", count).update();
    }

    /** Zufälliger Booster. Einen für den Verbund bekommt nur, wer einem angehört. */
    public Gift random(long userId) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        boolean alliance = memberships.of(userId).isPresent()
                && random.nextDouble() < settings.getDouble("booster.allianceShare");
        return new Gift(Kind.values()[random.nextInt(Kind.values().length)], alliance ? Scope.ALLIANCE : Scope.PLAYER,
                settings.getDouble("booster.factor"), (int) settings.getLong("booster.minutes"));
    }

    @Transactional
    public Booster use(long userId, long id) {
        if (!enabled()) {
            throw ApiException.conflict("Booster sind zurzeit abgeschaltet.");
        }
        Booster known = find(id).filter(b -> b.userId == userId)
                .orElseThrow(() -> ApiException.notFound("Diesen Booster gibt es nicht."));
        Long allianceId = known.scope == Scope.ALLIANCE ? (Long) memberships.require(userId).allianceId() : null;
        // Zwei gleiche dürfen nicht nebeneinander starten.
        if (allianceId != null) {
            memberships.lockAlliance(allianceId);
            if (memberships.hold(userId).filter(m -> m.allianceId() == allianceId).isEmpty()) {
                throw ApiException.conflict("Du gehörst diesem Verbund nicht mehr an.");
            }
        } else {
            db.sql("SELECT pg_advisory_xact_lock(7802, CAST(:id AS int))").param("id", userId).query(rs -> { });
        }
        return launch(known, allianceId);
    }

    /** Startet einen Booster, den der Verbund aus seiner Kasse bezahlt. Der Verbund ist gesperrt. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Booster startForAlliance(long allianceId, long userId, Gift gift, String source) {
        if (!enabled()) {
            throw ApiException.conflict("Booster sind zurzeit abgeschaltet.");
        }
        long id = db.sql("INSERT INTO boosters (user_id, kind, scope, factor, minutes, source) VALUES (:user, :kind, 'ALLIANCE', :factor, :minutes, :source) RETURNING id")
                .param("user", userId).param("kind", gift.kind.name()).param("factor", gift.factor).param("minutes", gift.minutes).param("source", source)
                .query(Long.class).single();
        return launch(find(id).orElseThrow(), allianceId);
    }

    private Booster launch(Booster known, Long allianceId) {
        long id = known.id;
        Instant now = Sql.now();
        List<Booster> same = active(known.userId).stream().filter(b -> b.kind == known.kind).toList();
        if (allianceId == null && same.stream().anyMatch(b -> b.scope == Scope.ALLIANCE && b.factor >= known.factor
                && !b.startsAt.isAfter(now))) {
            throw ApiException.conflict("Dein Verbund hat gerade schon einen gleichen Booster laufen. Heb dir deinen für später auf.");
        }
        Instant start = same.stream().filter(b -> b.scope == known.scope).map(Booster::endsAt)
                .max(Instant::compareTo).orElse(now);
        if (start.isAfter(now.plus(MAX_AHEAD))) {
            throw ApiException.conflict("Davon sind schon genug eingereiht.");
        }
        Instant end = start.plus(Duration.ofMinutes(known.minutes));
        if (db.sql("UPDATE boosters SET alliance_id = :alliance, starts_at = :start, ends_at = :end "
                        + "WHERE id = :id AND starts_at IS NULL").param("alliance", allianceId, Types.BIGINT)
                .param("start", Sql.ts(start)).param("end", Sql.ts(end)).param("id", id).update() == 0) {
            throw ApiException.conflict("Diesen Booster hast du schon eingesetzt.");
        }
        if (known.kind == Kind.WORK) {
            jobs.schedule(JOB, id, start);
            jobs.schedule(JOB, id, end);
        } else if (known.kind == Kind.BUILD) {
            jobs.schedule(BUILD_JOB, id, start);
        } else if (known.kind == Kind.STAFF) {
            jobs.schedule(STAFF_JOB, id, start);
        } else if (known.kind == Kind.SPEED) {
            jobs.schedule(TRIP_JOB, id, start);
        }
        Booster started = find(id).orElseThrow();
        changed(started);
        return started;
    }

    /**
     * Nimmt einen Booster aus dem Bestand oder beendet ihn sofort.
     *
     * @return sein Stand davor
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Booster withdraw(long id) {
        // Erst sperren: Der Spieler könnte ihn im selben Moment einsetzen.
        db.sql("SELECT id FROM boosters WHERE id = :id FOR UPDATE").param("id", id).query(Long.class).optional();
        Booster booster = find(id).orElseThrow(() -> ApiException.notFound("Diesen Booster gibt es nicht mehr."));
        List<Long> before = reached(booster);
        if (booster.startsAt == null) {
            db.sql("DELETE FROM boosters WHERE id = :id").param("id", booster.id).update();
        } else {
            Instant now = Sql.now();
            // Ein nur eingereihter bleibt ohne Laufzeit übrig.
            db.sql("UPDATE boosters SET starts_at = least(starts_at, :now), ends_at = :now WHERE id = :id AND ends_at > :now")
                    .param("now", Sql.ts(now)).param("id", booster.id).update();
            if (booster.kind == Kind.WORK) {
                before.forEach(user -> jobs.schedule(PACE_JOB, user, now));
            }
        }
        before.forEach(user -> events.publishEvent(new RewardsChanged(user)));
        return booster;
    }

    /** Beendet die eingesetzten Booster eines Kontos, das gleich gelöscht wird. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void endAll(long userId) {
        // Was die Verbundskasse bezahlt hat, gilt für die anderen weiter.
        db.sql("UPDATE boosters b SET user_id = o.user_id FROM (SELECT DISTINCT ON (alliance_id) alliance_id, user_id FROM alliance_members "
                        + "WHERE user_id <> :user ORDER BY alliance_id, leader DESC, joined_at) o "
                        + "WHERE b.user_id = :user AND b.scope = 'ALLIANCE' AND b.source = :source AND b.ends_at > :now AND o.alliance_id = b.alliance_id")
                .param("user", userId).param("source", TREASURY).param("now", Sql.ts(Sql.now())).update();
        db.sql("SELECT id FROM boosters WHERE user_id = :user AND ends_at > :now ORDER BY id").param("user", userId)
                .param("now", Sql.ts(Sql.now())).query(Long.class).list().forEach(this::withdraw);
    }

    /** Mit dem Verbund wechseln auch die Verbandsbooster, die für den Spieler gelten. */
    @EventListener
    void on(MembershipChanged event) {
        jobs.schedule(PACE_JOB, event.userId(), Sql.now());
        // Wer schon so schnell fährt, wird dabei übersprungen.
        db.sql("SELECT id FROM boosters WHERE kind = 'SPEED' AND scope = 'ALLIANCE' AND starts_at <= :now AND ends_at > :now "
                        + "AND alliance_id = (SELECT alliance_id FROM alliance_members WHERE user_id = :user)")
                .param("now", Sql.ts(Sql.now())).param("user", event.userId()).query(Long.class).list()
                .forEach(id -> jobs.schedule(TRIP_JOB, id, Sql.now()));
    }

    /** Das Tempo laufender Einsätze ändert sich sofort, alles andere bei dem, was danach beginnt. */
    @EventListener
    void on(AllianceProjectRaised event) {
        memberships.memberIds(event.allianceId()).forEach(user -> {
            if (event.kind().equals(Kind.WORK.name())) {
                jobs.schedule(PACE_JOB, user, Sql.now());
            }
            events.publishEvent(new RewardsChanged(user));
        });
    }

    private void changed(Booster booster) {
        reached(booster).forEach(id -> events.publishEvent(new RewardsChanged(id)));
    }

    /** Für wen er gilt. */
    public List<Long> reached(Booster booster) {
        List<Long> result = new ArrayList<>(booster.allianceId == null ? List.of() : memberships.memberIds(booster.allianceId));
        if (!result.contains(booster.userId)) {
            result.add(booster.userId);
        }
        return result;
    }

    /** Der Booster, falls er jetzt wirkt. Er kann inzwischen beendet sein. */
    public Optional<Booster> running(long id) {
        Instant now = Sql.now();
        return !enabled() ? Optional.empty() : find(id).filter(b -> b.startsAt != null && !b.startsAt.isAfter(now) && b.endsAt.isAfter(now));
    }

    private Booster map(ResultSet rs, int row) throws SQLException {
        return new Booster(rs.getLong("id"), rs.getLong("user_id"), rs.getString("owner"), Kind.valueOf(rs.getString("kind")),
                Scope.valueOf(rs.getString("scope")), rs.getDouble("factor"), rs.getInt("minutes"), rs.getString("source"),
                Sql.instant(rs, "created_at"), Sql.nullableLong(rs, "alliance_id"), Sql.instant(rs, "starts_at"),
                Sql.instant(rs, "ends_at"));
    }
}
