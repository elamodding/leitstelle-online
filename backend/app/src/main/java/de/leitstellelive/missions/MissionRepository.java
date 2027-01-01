package de.leitstellelive.missions;

import java.util.stream.Collectors;
import static de.leitstellelive.core.Sql.ts;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog.Escalation;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog.Reinforcement;
import de.leitstellelive.content.Extra;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.missions.EmergencyCalls.Call;
import de.leitstellelive.missions.EmergencyCalls.CallState;
import de.leitstellelive.missions.EmergencyCalls.Field;
import de.leitstellelive.routing.LatLon;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class MissionRepository {

    enum State { OPEN, DONE, EXPIRED }

    /**
     * @param userId     Besitzer, bei Großlagen wer sie gestartet hat
     * @param allianceId Verbund, für den der Einsatz freigegeben ist, sonst {@code null}
     * @param major      Großlage, sie gehört dem ganzen Verbund
     * @param global     Großlage für alle Spieler, dann ohne Verbund
     * @param scale      Umfang einer globalen Lage, die Werte der Vorlagen gelten mal so viel
     * @param expiresAt  festes Ende einer globalen Lage, sonst {@code null}
     * @param special    vom Team erzeugt: ADMIN, EVENT oder TEST, sonst {@code null}
     * @param begun      An der jetzigen Lage wurde mit allen nötigen Kräften gearbeitet. Eine Verschärfung setzt es zurück
     * @param workSpeed  Tempo der laufenden Abarbeitung, 2 = doppelt so schnell. {@code workRemainingMs} gilt für Tempo 1
     * @param creditsFactor Anteil der Vergütung, den es gibt. In {@code credits} ist er schon eingerechnet
     * @param dispatcher Disponent, der ihn übernommen hat, sonst {@code null}
     * @param aidUntil   Amtshilfe der Bundeswehr genehmigt ab, {@code null} ohne Antrag
     * @param phases     Abschnitte vor der Arbeit, meist leer
     * @param extras     Hilfe, die zusätzliche Credits bringt
     * @param surprise   was sich erst vor Ort zeigt, siehe {@link Surprises.Surprise}, sonst {@code null}
     * @param guard      Absicherung, die ihre Fahrzeuge nach der Uhr bindet
     * @param flight     Weg des flüchtenden Wagens, {@code null} ohne Verfolgung. Solange er fährt, ist {@code position} bei ihm
     * @param fireWatch  danach bleibt eine Brandwache, {@code null} nach der Einstellung des Spielers
     * @param flares     Nachschau, bei der das Feuer wieder aufflammt
     * @param callState  Stand der Notrufabfrage, {@code null} bei gewöhnlichen Einsätzen
     */
    record Mission(long id, long userId, String org, String keyword, String previousKeyword, String description,
                   JsonNode requirements, long credits, int durationSeconds, LatLon position, String address,
                   State state, long workRemainingMs, Instant workEndsAt, double workSpeed, Instant createdAt, long version,
                   String escalatesTo, Reinforcement reinforcement, String ownerName, Long allianceId,
                   boolean major, boolean global, int scale, Instant expiresAt, String special, CallState callState,
                   Call call, double creditsFactor, String dispatcher, Instant aidUntil, List<Phase> phases,
                   List<Extra> extras, String surprise, boolean guard, Flight flight, boolean begun, Boolean fireWatch, boolean flares) {

        /** Vor der eigentlichen Arbeit ist noch etwas zu tun, siehe {@link Phases}. */
        /** Testeinsätze und Übungen bringen keine Credits. */
        boolean unpaid() {
            return "TEST".equals(special) || "EXERCISE".equals(special);
        }

        boolean inPhases() {
            return phases.stream().anyMatch(p -> !p.isDone());
        }

        /** Restliche Arbeit bei Tempo 1. */
        long remainingAt(Instant now) {
            return workEndsAt == null ? workRemainingMs
                    : Math.max(0, Math.round(Duration.between(now, workEndsAt).toMillis() * workSpeed));
        }

        /** @param work Arbeit nach den Abschnitten bei Tempo 1 @return geschaffter Teil von Abschnitten und Arbeit, 0 bis 1 */
        double doneAt(Instant now, long work) {
            long total = work + phases.stream().mapToLong(Phase::totalMs).sum();
            long rest = Math.min(work, remainingAt(now)) + phases.stream().mapToLong(p -> Math.min(p.totalMs(), p.remainingAt(now))).sum();
            return Math.max(0, 1 - (double) rest / total);
        }

        /** Als Notruf eingegangen und noch von niemandem vor Ort geprüft. */
        /** Aus einem Verbandsevent, sonst ist ein Einsatz mit {@code major} eine Großlage. */
        boolean isAllianceEvent() {
            return "ALLIANCE_EVENT".equals(special);
        }

        boolean isUnclear() {
            return state == State.OPEN && (callState == CallState.RINGING || callState == CallState.CLASSIFIED);
        }

        /** Das Stichwort, wie es die Spieler gerade kennen. */
        String knownKeyword() {
            return !isUnclear() ? keyword : call.chosen() == null ? "Notruf" : call.chosen().keyword();
        }
    }

    /** Eintrag im Einsatzverlauf. Ohne {@code author} stammt er vom Spiel. */
    record Report(long id, String author, String text, Instant createdAt) {
    }

    private static final TypeReference<List<Phase>> PHASES = new TypeReference<>() {
    };
    private static final TypeReference<List<Extra>> EXTRAS = new TypeReference<>() {
    };
    private static final int REPORT_LIMIT = 30;

    private static final String SELECT = """
            SELECT id, user_id, org, keyword, previous_keyword, description, requirements_json, credits,
                   duration_seconds, ST_Y(geom::geometry) AS lat, ST_X(geom::geometry) AS lon, address, state,
                   work_remaining_ms, work_ends_at, work_speed, created_at, version, escalates_to, reinforcement_json,
                   (SELECT u.name FROM users u WHERE u.id = missions.user_id) AS owner_name, alliance_id, major, global, scale,
                   expires_at, special,
                   call_state, call_json, credits_factor, dispatcher, aid_until, phases_json, extras_json, surprise, guard, flight_json, begun, fire_watch, flares
            FROM missions
            """;

    private final JdbcClient db;
    private final Json json;

    MissionRepository(JdbcClient db, Json json) {
        this.db = db;
        this.json = json;
    }

    Optional<Mission> find(long id) {
        return db.sql(SELECT + "WHERE id = :id").param("id", id).query(this::map).optional();
    }

    /** Sperrt den Einsatz bis zum Ende der Transaktion. Reihenfolge der Sperren: immer erst Einsatz, dann Fahrzeug. */
    Optional<Mission> lock(long id) {
        return db.sql(SELECT + "WHERE id = :id FOR UPDATE").param("id", id).query(this::map).optional();
    }

    /** Eigene Einsätze, die des Verbunds und globale Großlagen. */
    List<Mission> openVisibleTo(long userId) {
        return db.sql(SELECT + "WHERE state = 'OPEN' AND (user_id = :user AND NOT major OR global OR alliance_id = "
                        + "(SELECT m.alliance_id FROM alliance_members m WHERE m.user_id = :user)) ORDER BY id")
                .param("user", userId).query(this::map).list();
    }

    long countOpenMajors(long allianceId) {
        return db.sql("SELECT count(*) FROM missions WHERE alliance_id = :id AND major AND special IS NULL AND NOT disguised "
                        + "AND state = 'OPEN'")
                .param("id", allianceId).query(Long.class).single();
    }

    long countOpenGlobals() {
        return db.sql("SELECT count(*) FROM missions WHERE global AND state = 'OPEN'").query(Long.class).single();
    }

    /** Eigene und Verbundseinsätze dieser Spieler, die gerade abgearbeitet werden, ohne globale Lagen. */
    public List<Long> inWork(Collection<Long> userIds) {
        return userIds.isEmpty() ? List.of() : db.sql("SELECT id FROM missions WHERE state = 'OPEN' AND NOT global "
                        + "AND (work_ends_at IS NOT NULL OR jsonb_path_exists(phases_json, '$[*] ? (@.endsAt != null)')) AND user_id IN (:users) ORDER BY id")
                .param("users", userIds).query(Long.class).list();
    }

    /** Eigene Einsätze, zu denen noch niemand alarmiert ist und um die sich kein Verbund kümmert. */
    private static final String UNATTENDED = """
            FROM missions m WHERE m.user_id = :user AND m.state = 'OPEN' AND NOT m.major
                AND m.alliance_id IS NULL AND m.special IS NULL AND m.dispatched_at IS NULL
                AND m.work_ends_at IS NULL AND m.work_remaining_ms > 0
                AND NOT EXISTS (SELECT 1 FROM vehicles v WHERE v.current_mission_id = m.id)
                AND NOT EXISTS (SELECT 1 FROM vehicle_queue q WHERE q.mission_id = m.id)
            """;

    private static final String LAST_ACTIVITY = "greatest(m.created_at, m.shared_changed_at, m.call_at, (SELECT max(greatest(v.alarmed_at, v.released_at)) "
            + "FROM mission_vehicles v WHERE v.mission_id = m.id))";

    /** Wer gerade mit dem Anrufer spricht, bekommt dafür etwas länger Zeit. */
    private static final String LEFT_ALONE = " AND " + LAST_ACTIVITY + " <= CAST(:before AS timestamptz) - CASE WHEN m.call_state = 'RINGING' "
            + "AND coalesce((m.call_json ->> 'answered')::boolean, false) THEN interval '5 minutes' ELSE interval '0' END";

    /** Offene Einsätze, die ein Disponent übernehmen darf. Erst die, an denen schon Fahrzeuge gebunden sind, dann der älteste. */
    List<Long> dispatchable(long userId) {
        return db.sql("""
                        SELECT m.id FROM missions m WHERE m.user_id = :user AND m.state = 'OPEN' AND NOT m.major
                            AND m.alliance_id IS NULL AND m.special IS NULL AND m.dispatched_at IS NULL
                        ORDER BY NOT EXISTS (SELECT 1 FROM vehicles v WHERE v.current_mission_id = m.id), m.id LIMIT 200""")
                .param("user", userId).query(Long.class).list();
    }

    /** Eigene Einsätze, die schon eine Weile liegen, ohne dass jemand unterwegs ist. Der älteste zuerst. */
    List<Long> leftAlone(long userId, Instant before) {
        return db.sql("SELECT m.id " + UNATTENDED + LEFT_ALONE + " ORDER BY m.id LIMIT 200").param("user", userId)
                .param("before", ts(before)).query(Long.class).list();
    }

    /** Liegt dieser Einsatz immer noch? Nach dem Sperren noch einmal fragen, der Spieler kann schneller gewesen sein. */
    boolean isLeftAlone(long userId, long id, Instant before) {
        return db.sql("SELECT EXISTS (SELECT 1 " + UNATTENDED + LEFT_ALONE + " AND m.id = :id)").param("user", userId)
                .param("before", ts(before)).param("id", id).query(Boolean.class).single();
    }

    void markDispatched(long id, String dispatcher, long centerId, Instant now, double factor) {
        db.sql("UPDATE missions SET dispatcher = :dispatcher, center_id = :center, dispatched_at = :now, credits_factor = :factor, "
                        + "credits = round(credits * :factor), bonus_credits = round(bonus_credits * :factor), version = version + 1 "
                        + "WHERE id = :id")
                .param("dispatcher", dispatcher).param("center", centerId).param("now", ts(now)).param("factor", factor).param("id", id).update();
    }

    /** Beginn der letzten globalen Lage, auch wenn sie schon beendet ist. */
    Optional<Instant> lastGlobal() {
        return Optional.ofNullable(db.sql("SELECT max(last_started) AS at FROM global_missions_state")
                .query((rs, i) -> new Instant[] {Sql.instant(rs, "at")}).single()[0]);
    }

    /** Offene globale Lagen, in denen Fahrzeuge dieses Spielers stehen oder für die sie vorgemerkt sind. */
    List<Long> globalsWith(long userId) {
        return db.sql("""
                        SELECT m.id FROM missions m WHERE m.global AND m.state = 'OPEN' AND EXISTS (
                            SELECT 1 FROM vehicles v WHERE v.user_id = :user AND (v.current_mission_id = m.id
                                OR EXISTS (SELECT 1 FROM vehicle_queue q WHERE q.vehicle_id = v.id AND q.mission_id = m.id)))
                        ORDER BY m.id""").param("user", userId).query(Long.class).list();
    }

    /** Namen der Spieler, deren Fahrzeuge an diesem Einsatz beteiligt sind. */
    Map<Long, String> helpers(Collection<Long> userIds) {
        return userIds.isEmpty() ? Map.of() : db.sql("SELECT id, name FROM users WHERE id IN (:ids)")
                .param("ids", userIds).query((rs, i) -> Map.entry(rs.getLong(1), rs.getString(2))).list().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    void setAlliance(long id, Long allianceId) {
        db.sql("UPDATE missions SET alliance_id = :alliance, shared_changed_at = :now, version = version + 1 WHERE id = :id")
                .param("alliance", allianceId, Types.BIGINT).param("now", ts(Sql.now())).param("id", id).update();
    }

    /** Wann zuletzt jemand etwas für den Einsatz getan hat: entstanden, mit dem Anrufer gesprochen, alarmiert, abgerückt, freigegeben oder zurückgezogen. */
    Instant lastActivity(long id) {
        return db.sql("SELECT " + LAST_ACTIVITY + " FROM missions m WHERE m.id = :id")
                .param("id", id).query((rs, i) -> rs.getTimestamp(1).toInstant()).single();
    }

    Optional<Instant> sharedChangedAt(long id) {
        return db.sql("SELECT shared_changed_at FROM missions WHERE id = :id AND shared_changed_at IS NOT NULL")
                .param("id", id).query((rs, i) -> rs.getTimestamp(1).toInstant()).optional();
    }

    /**
     * Offene Einsätze, die sich ändern, wenn diese Mitglieder den Verbund verlassen: freigegebene mit ihnen als
     * Besitzer oder Helfer und eigene, deren Personen auf einen Transport warten.
     */
    List<Long> affectedByLeaving(long allianceId, Collection<Long> users, boolean dissolved) {
        return db.sql("""
                        SELECT m.id FROM missions m WHERE m.state = 'OPEN' AND (
                            m.alliance_id = :alliance AND (:dissolved OR m.user_id IN (:users) OR EXISTS (
                                SELECT 1 FROM vehicles v WHERE v.user_id IN (:users) AND (v.current_mission_id = m.id
                                    OR EXISTS (SELECT 1 FROM vehicle_queue q WHERE q.vehicle_id = v.id AND q.mission_id = m.id))))
                            OR m.user_id IN (:users) AND NOT m.major AND EXISTS (
                                SELECT 1 FROM mission_persons p WHERE p.mission_id = m.id
                                    AND (p.needs_transport AND p.state IN ('WAITING', 'TREATING', 'READY') OR p.state = 'ADMITTED' AND p.post_id IS NOT NULL)))
                        ORDER BY m.id""")
                .param("alliance", allianceId).param("users", users).param("dissolved", dissolved)
                .query(Long.class).list();
    }

    /** Löst beendete Einsätze vom Verbund, bevor er gelöscht wird. */
    void detachClosed(long allianceId) {
        db.sql("SELECT id FROM missions WHERE alliance_id = :id AND state <> 'OPEN' ORDER BY id FOR UPDATE")
                .param("id", allianceId).query(Long.class).list();
        db.sql("UPDATE missions SET alliance_id = NULL WHERE alliance_id = :id AND state <> 'OPEN'")
                .param("id", allianceId).update();
    }

    /**
     * Diese Einsätze belegen einen Platz. Extras vom Team, Kontrollen, Übungen und laufende Absicherungen kommen obendrauf.
     * Das Frontend rechnet genauso ({@code takesPlace} in {@code lib/mission.ts}).
     */
    static final String COUNTED = "NOT major AND special IS NULL AND NOT (guard AND work_ends_at IS NOT NULL)";

    long countOpen(long userId) {
        return db.sql("SELECT count(*) FROM missions WHERE user_id = :user AND state = 'OPEN' AND " + COUNTED)
                .param("user", userId).query(Long.class).single();
    }

    long insert(long userId, MissionTemplate template, long credits, LatLon position, String address, Instant now,
                Escalation escalation, Reinforcement reinforcement, MajorScope major) {
        return db.sql("""
                        INSERT INTO missions (user_id, template_id, org, keyword, description, requirements_json, credits,
                            duration_seconds, geom, address, work_remaining_ms, created_at,
                            escalates_to, reinforcement_json, alliance_id, major, global, scale, expires_at)
                        VALUES (:user, :template, :org, :keyword, :description, :requirements::jsonb, :credits,
                            :duration, ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography, :address,
                            :duration * 1000, :now, :escalates, :reinforcement::jsonb, :alliance, :major, :global, :scale, :expires)
                        RETURNING id""")
                .param("alliance", major == null ? null : major.allianceId(), Types.BIGINT)
                .param("major", major != null).param("global", major != null && major.global())
                .param("scale", major == null ? 1 : major.scale())
                .param("expires", major == null || major.expiresAt() == null ? null : ts(major.expiresAt()),
                        Types.TIMESTAMP_WITH_TIMEZONE)
                .param("escalates", escalation == null ? null : escalation.template())
                .param("reinforcement", reinforcement == null ? null : json.write(reinforcement))
                .param("user", userId).param("template", template.id() == 0 ? null : template.id(), Types.BIGINT)
                .param("org", template.org())
                .param("keyword", template.keyword()).param("description", template.description())
                .param("requirements", template.requirementsJson()).param("credits", credits)
                .param("duration", template.durationSeconds()).param("lat", position.lat())
                .param("lon", position.lon()).param("address", address).param("now", ts(now))
                .query(Long.class).single();
    }

    /** Abschnitte vor der Arbeit und wie viel danach noch zu tun ist. */
    void plan(long id, List<Phase> phases, long workMs) {
        db.sql("UPDATE missions SET phases_json = :phases::jsonb, work_remaining_ms = :work WHERE id = :id")
                .param("phases", json.write(phases)).param("work", workMs).param("id", id).update();
    }

    void setPhases(long id, List<Phase> phases) {
        // Eine Entschärfung läuft nur mit allen Kräften, sie zählt darum wie die eigentliche Arbeit.
        boolean begun = phases.stream().anyMatch(p -> p.kind() == Phase.Kind.DEFUSE && (p.endsAt() != null || p.remainingMs() < p.totalMs()));
        db.sql("UPDATE missions SET phases_json = :phases::jsonb, begun = begun OR :begun, started_at = coalesce(started_at, :now), version = version + 1 WHERE id = :id")
                .param("begun", begun).param("phases", json.write(phases)).param("now", ts(Sql.now())).param("id", id).update();
    }

    /** Eine lange Absicherung. */
    void bind(long id, int durationSeconds, long credits) {
        // Nach einer Verschärfung ist ein Teil der Arbeit schon getan, und Abschläge gelten weiter.
        db.sql("UPDATE missions SET guard = true, work_remaining_ms = round(work_remaining_ms::numeric * :duration / duration_seconds), duration_seconds = :duration, "
                        + "credits = CASE WHEN special IN ('TEST', 'EXERCISE') THEN 0 ELSE round(:credits * credits_factor) + bonus_credits END WHERE id = :id")
                .param("duration", durationSeconds).param("credits", credits).param("id", id).update();
    }

    /** Fluchtweg, nach dem Halt samt neuer Einsatzstelle. */
    void setFlight(long id, Flight flight) {
        db.sql("UPDATE missions SET flight_json = :flight::jsonb, version = version + 1 WHERE id = :id").param("flight", json.write(flight)).param("id", id).update();
        if (flight.over()) {
            LatLon at = flight.positionAt(flight.arriveAt());
            db.sql("UPDATE missions SET geom = ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography WHERE id = :id")
                    .param("lat", at.lat()).param("lon", at.lon()).param("id", id).update();
        }
    }

    void setAddress(long id, String address) {
        db.sql("UPDATE missions SET address = :address, version = version + 1 WHERE id = :id").param("address", address).param("id", id).update();
    }

    void setFireWatch(long id, boolean on) {
        db.sql("UPDATE missions SET fire_watch = :on, version = version + 1 WHERE id = :id").param("on", on).param("id", id).update();
    }

    void setFlares(long id, boolean flares) {
        db.sql("UPDATE missions SET flares = :flares WHERE id = :id").param("flares", flares).param("id", id).update();
    }

    /** Der Einsatz zählt für dieselbe Wache wie ein früherer. */
    void followStation(long id, long earlier) {
        db.sql("UPDATE missions SET building_id = (SELECT e.building_id FROM missions e WHERE e.id = :earlier) WHERE id = :id")
                .param("earlier", earlier).param("id", id).update();
    }

    void setExtras(long id, Collection<Extra> extras) {
        db.sql("UPDATE missions SET extras_json = :extras::jsonb WHERE id = :id").param("extras", json.write(extras)).param("id", id).update();
    }

    void setAid(long id, Instant until) {
        db.sql("UPDATE missions SET aid_until = :until, version = version + 1 WHERE id = :id").param("until", ts(until)).param("id", id).update();
    }

    /** {@code null} streicht die Überraschung. */
    void setSurprise(long id, String surprise) {
        db.sql("UPDATE missions SET surprise = :surprise WHERE id = :id").param("surprise", surprise, Types.VARCHAR).param("id", id).update();
    }

    /** Die Lage ist harmloser als gemeldet. */
    void ease(long id, String keyword, String description, String requirements, double credits, int durationSeconds) {
        db.sql("""
                        UPDATE missions SET previous_keyword = CASE WHEN keyword = :keyword THEN previous_keyword ELSE keyword END,
                            keyword = :keyword, description = :description, requirements_json = :requirements::jsonb,
                            credits = round(credits * :credits), bonus_credits = round(bonus_credits * :credits),
                            credits_factor = credits_factor * :credits, duration_seconds = :duration,
                            work_remaining_ms = 1000 * :duration, phases_json = NULL, escalates_to = NULL,
                            reinforcement_json = NULL, surprise = NULL, version = version + 1
                        WHERE id = :id""")
                .param("keyword", keyword).param("description", description).param("requirements", requirements)
                .param("credits", credits).param("duration", durationSeconds).param("id", id).update();
    }

    void setStation(long id, long buildingId) {
        db.sql("UPDATE missions SET building_id = :building WHERE id = :id").param("building", buildingId)
                .param("id", id).update();
    }

    /** Erhöht nur die Version, wenn sich zugeordnete Fahrzeuge geändert haben. */
    void touch(long id) {
        db.sql("UPDATE missions SET version = version + 1 WHERE id = :id").param("id", id).update();
    }

    void startWork(long id, Instant now, long remainingMs, double speed, Instant endsAt) {
        db.sql("UPDATE missions SET work_ends_at = :ends, work_remaining_ms = :remaining, work_speed = :speed, begun = true, "
                        + "started_at = coalesce(started_at, :now), version = version + 1 WHERE id = :id")
                .param("remaining", remainingMs).param("speed", speed).param("ends", ts(endsAt)).param("now", ts(now)).param("id", id).update();
    }

    void pauseWork(long id, long remainingMs) {
        db.sql("UPDATE missions SET work_ends_at = NULL, work_remaining_ms = :remaining, version = version + 1 "
                        + "WHERE id = :id")
                .param("remaining", remainingMs).param("id", id).update();
    }

    /** Arbeit erledigt, aber es warten noch Personen auf den Abtransport. */
    void finishWork(long id) {
        db.sql("UPDATE missions SET work_ends_at = NULL, work_remaining_ms = 0, version = version + 1 WHERE id = :id")
                .param("id", id).update();
    }

    void setRequirements(long id, String requirements) {
        db.sql("UPDATE missions SET requirements_json = :requirements::jsonb, version = version + 1 WHERE id = :id")
                .param("requirements", requirements).param("id", id).update();
    }

    /** Der Einsatz folgt aus einem, für den es nur einen Teil der Vergütung gab. */
    void reduceCredits(long id, double factor) {
        db.sql("UPDATE missions SET credits_factor = :factor, credits = round(credits * :factor) WHERE id = :id")
                .param("factor", factor).param("id", id).update();
    }

    /** Kennzeichnet einen vom Team erzeugten Einsatz und erhöht seine Vergütung. Testeinsätze bringen keine. */
    void markSpecial(long id, String special, long bonus) {
        db.sql("UPDATE missions SET special = :special, bonus_credits = :bonus, "
                        + "credits = CASE WHEN :special IN ('TEST', 'EXERCISE') THEN 0 ELSE credits + :bonus END WHERE id = :id")
                .param("special", special, Types.VARCHAR).param("bonus", bonus).param("id", id).update();
    }

    /** Vom Team erzeugt, ohne dass Spieler es sehen. Nur der Leitstand kennt den Unterschied. */
    void disguise(long id, long bonus) {
        markSpecial(id, null, bonus);
        db.sql("UPDATE missions SET disguised = true WHERE id = :id").param("id", id).update();
    }

    boolean isDisguised(long id) {
        return db.sql("SELECT disguised FROM missions WHERE id = :id").param("id", id).query(Boolean.class).optional().orElse(false);
    }

    /** Kennzeichnet einen Einsatz eines Verbandsevents und erhöht seine Vergütung. */
    void markEvent(long id, long eventId, long bonus) {
        markSpecial(id, "ALLIANCE_EVENT", bonus);
        db.sql("UPDATE missions SET alliance_event_id = :event WHERE id = :id").param("event", eventId).param("id", id).update();
    }

    /** Offene Einsätze eines Verbandsevents, aufsteigend. */
    List<Long> openOfEvent(long eventId) {
        return db.sql("SELECT id FROM missions WHERE alliance_event_id = :id AND state = 'OPEN' ORDER BY id").param("id", eventId).query(Long.class).list();
    }

    /** Vorlagen der letzten Einsätze eines Verbandsevents. */
    List<Long> recentTemplates(long eventId, int limit) {
        return db.sql("SELECT template_id FROM missions WHERE alliance_event_id = :id AND template_id IS NOT NULL ORDER BY id DESC LIMIT :limit")
                .param("id", eventId).param("limit", limit).query(Long.class).list();
    }

    /** @param correct Ergebnis der Einstufung, vorher {@code null} */
    void setProtocol(long id, Map<Field, String> protocol) {
        db.sql("UPDATE missions SET call_json = jsonb_set(call_json, '{protocol}', :protocol::jsonb) WHERE id = :id")
                .param("protocol", json.write(protocol)).param("id", id).update();
    }

    void setCall(long id, CallState state, Call call, Boolean correct) {
        db.sql("UPDATE missions SET call_state = :state, call_json = :call::jsonb, call_correct = :correct, "
                        + "call_at = :now WHERE id = :id").param("now", ts(Sql.now()))
                .param("state", state.name()).param("call", json.write(call))
                .param("correct", correct, Types.BOOLEAN).param("id", id).update();
    }

    /** Fester Zuschlag, er bleibt auch bei einer Eskalation erhalten. */
    void addBonus(long id, long bonus) {
        db.sql("UPDATE missions SET bonus_credits = bonus_credits + :bonus, credits = credits + :bonus WHERE id = :id")
                .param("bonus", bonus).param("id", id).update();
    }

    void setPreviousKeyword(long id, String keyword) {
        db.sql("UPDATE missions SET previous_keyword = :keyword WHERE id = :id").param("keyword", keyword)
                .param("id", id).update();
    }

    /** Für die Hilfsfrist zählt nur die erste Ankunft. */
    void markArrival(long id, Instant at) {
        db.sql("UPDATE missions SET first_arrival_at = :at WHERE id = :id AND first_arrival_at IS NULL")
                .param("at", ts(at)).param("id", id).update();
    }

    void delete(long id) {
        db.sql("DELETE FROM missions WHERE id = :id").param("id", id).update();
    }

    void setEscalation(long id, String template) {
        db.sql("UPDATE missions SET escalates_to = :template WHERE id = :id").param("template", template).param("id", id).update();
    }

    void cancelEscalation(long id) {
        db.sql("UPDATE missions SET escalates_to = NULL WHERE id = :id").param("id", id).update();
    }

    void escalate(long id, MissionTemplate target, long credits, long remainingMs, Escalation next,
                  Reinforcement reinforcement) {
        db.sql("""
                        UPDATE missions SET previous_keyword = keyword, template_id = :template, org = :org,
                            keyword = :keyword, description = :description, requirements_json = :requirements::jsonb,
                            credits = CASE WHEN special IN ('TEST', 'EXERCISE') THEN 0 ELSE round(:credits * credits_factor) + bonus_credits END,
                            duration_seconds = :duration, work_remaining_ms = :remaining,
                            escalates_to = :next, reinforcement_json = :reinforcement::jsonb, guard = false, begun = false,
                            version = version + 1
                        WHERE id = :id""")
                .param("template", target.id() == 0 ? null : target.id(), Types.BIGINT).param("org", target.org()).param("keyword", target.keyword())
                .param("description", target.description()).param("requirements", target.requirementsJson())
                .param("credits", credits).param("duration", target.durationSeconds())
                .param("remaining", remainingMs).param("next", next == null ? null : next.template())
                .param("reinforcement", reinforcement == null ? null : json.write(reinforcement))
                .param("id", id).update();
    }

    void cancelReinforcement(long id) {
        db.sql("UPDATE missions SET reinforcement_json = NULL WHERE id = :id").param("id", id).update();
    }

    void reinforce(long id, String requirements, long extraCredits) {
        db.sql("UPDATE missions SET requirements_json = :requirements::jsonb, "
                        + "credits = CASE WHEN special IN ('TEST', 'EXERCISE') THEN 0 ELSE credits + round(:credits * credits_factor) END, "
                        + "reinforcement_json = NULL, version = version + 1 WHERE id = :id")
                .param("requirements", requirements).param("credits", extraCredits).param("id", id).update();
    }

    void addReport(long missionId, Long userId, String text, Instant now) {
        db.sql("INSERT INTO mission_reports (mission_id, user_id, text, created_at) "
                        + "VALUES (:mission, :user, :text, :now)")
                .param("mission", missionId).param("user", userId).param("text", text).param("now", ts(now)).update();
    }

    /** Neueste zuerst. */
    List<Report> reports(long missionId) {
        return db.sql("SELECT r.id, u.name, r.text, r.created_at FROM mission_reports r "
                        + "LEFT JOIN users u ON u.id = r.user_id WHERE r.mission_id = :mission "
                        + "ORDER BY r.id DESC LIMIT :limit")
                .param("mission", missionId).param("limit", REPORT_LIMIT)
                .query((rs, i) -> new Report(rs.getLong(1), rs.getString(2), rs.getString(3),
                        Sql.instant(rs, "created_at"))).list();
    }

    void close(long id, State state, Instant now) {
        db.sql("UPDATE missions SET state = :state, finished_at = :now, version = version + 1 WHERE id = :id")
                .param("state", state.name()).param("now", ts(now)).param("id", id).update();
    }

    void assign(long missionId, long vehicleId, Instant alarmedAt, Instant arriveAt) {
        db.sql("""
                        INSERT INTO mission_vehicles (mission_id, vehicle_id, user_id, building_id, state, alarmed_at, arrive_at)
                        SELECT :mission, id, user_id, building_id, 'ENROUTE', :alarmed, :arrive FROM vehicles WHERE id = :vehicle
                        ON CONFLICT (mission_id, vehicle_id) DO UPDATE
                        SET state = 'ENROUTE', released_at = NULL, departed_at = NULL, on_site_at = NULL, user_id = excluded.user_id, building_id = excluded.building_id, alarmed_at = excluded.alarmed_at, arrive_at = excluded.arrive_at""")
                .param("mission", missionId).param("vehicle", vehicleId).param("alarmed", ts(alarmedAt))
                .param("arrive", ts(arriveAt)).update();
    }

    /** Das Fahrzeug kommt früher an als gedacht. */
    void expect(long missionId, long vehicleId, Instant arriveAt) {
        db.sql("UPDATE mission_vehicles SET arrive_at = :arrive WHERE mission_id = :mission AND vehicle_id = :vehicle AND state = 'ENROUTE'")
                .param("arrive", ts(arriveAt)).param("mission", missionId).param("vehicle", vehicleId).update();
    }

    /** Alle jemals zugeordneten Fahrzeuge, das zuerst eingetroffene vorn. */
    List<Long> arrivalOrder(long missionId) {
        return db.sql("SELECT vehicle_id FROM mission_vehicles WHERE mission_id = :id ORDER BY arrive_at, vehicle_id")
                .param("id", missionId).query(Long.class).list();
    }

    /** Steht jetzt an der Einsatzstelle. Ausrücken und Ankunft bleiben für den Einsatzbericht stehen. */
    /** Merkt sich das erste Ausrücken, bevor eine Verfolgung die Fahrt neu beginnt. */
    void departed(long missionId, long vehicleId, Instant departedAt) {
        db.sql("UPDATE mission_vehicles SET departed_at = :departed WHERE mission_id = :mission AND vehicle_id = :vehicle AND (departed_at IS NULL OR departed_at < alarmed_at)")
                .param("departed", ts(departedAt)).param("mission", missionId).param("vehicle", vehicleId).update();
    }

    void arrived(long missionId, long vehicleId, Instant departedAt, Instant arrivedAt) {
        db.sql("UPDATE mission_vehicles SET state = 'ON_SITE', released_at = NULL, departed_at = CASE WHEN departed_at >= alarmed_at THEN departed_at ELSE :departed END, on_site_at = :arrived WHERE mission_id = :mission AND vehicle_id = :vehicle")
                .param("departed", ts(departedAt)).param("arrived", ts(arrivedAt)).param("mission", missionId).param("vehicle", vehicleId).update();
    }

    void setVehicleState(long missionId, long vehicleId, String state) {
        db.sql("UPDATE mission_vehicles SET state = :state, "
                        + "released_at = CASE WHEN :state = 'RELEASED' THEN coalesce(released_at, :now) END "
                        + "WHERE mission_id = :mission AND vehicle_id = :vehicle")
                .param("now", ts(Sql.now())).param("state", state).param("mission", missionId).param("vehicle", vehicleId).update();
    }

    /** Das Fahrzeug verlässt die Einsatzstelle mit einer Person. Seine Aufgabe dort bleibt erfüllt. */
    void markTransported(long missionId, long vehicleId) {
        db.sql("UPDATE mission_vehicles SET state = 'RELEASED', released_at = :now, transported = true "
                        + "WHERE mission_id = :mission AND vehicle_id = :vehicle")
                .param("now", ts(Sql.now())).param("mission", missionId).param("vehicle", vehicleId).update();
    }

    private <T> List<T> list(String text, TypeReference<List<T>> type) {
        return text == null ? List.of() : json.read(text, type);
    }

    private Mission map(ResultSet rs, int row) throws SQLException {
        Flight flight = json.read(rs.getString("flight_json"), Flight.class);
        return new Mission(rs.getLong("id"), rs.getLong("user_id"), rs.getString("org"), rs.getString("keyword"),
                rs.getString("previous_keyword"), rs.getString("description"),
                json.read(rs.getString("requirements_json"), JsonNode.class), rs.getLong("credits"),
                rs.getInt("duration_seconds"), flight != null && !flight.over() ? flight.positionAt(Sql.now())
                : new LatLon(rs.getDouble("lat"), rs.getDouble("lon")),
                rs.getString("address"), State.valueOf(rs.getString("state")), rs.getLong("work_remaining_ms"),
                Sql.instant(rs, "work_ends_at"), rs.getDouble("work_speed"), Sql.instant(rs, "created_at"), rs.getLong("version"),
                rs.getString("escalates_to"), json.read(rs.getString("reinforcement_json"), Reinforcement.class),
                rs.getString("owner_name"), Sql.nullableLong(rs, "alliance_id"), rs.getBoolean("major"),
                rs.getBoolean("global"), rs.getInt("scale"), Sql.instant(rs, "expires_at"), rs.getString("special"),
                rs.getString("call_state") == null ? null : CallState.valueOf(rs.getString("call_state")),
                json.read(rs.getString("call_json"), Call.class), rs.getDouble("credits_factor"), rs.getString("dispatcher"),
                Sql.instant(rs, "aid_until"), list(rs.getString("phases_json"), PHASES), list(rs.getString("extras_json"), EXTRAS),
                rs.getString("surprise"), rs.getBoolean("guard"), flight, rs.getBoolean("begun"),
                rs.getObject("fire_watch", Boolean.class), rs.getBoolean("flares"));
    }
}
