package de.leitstellelive.alliances;

import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Verbandsevents in der Datenbank. Was darin geschieht, steuert {@code AllianceEvents} im Paket {@code missions}. */
@Component
public class AllianceEventStore {

    /**
     * @param radius  in Metern
     * @param endsAt  geplantes Ende, {@code endedAt} das wirkliche
     * @param starter {@code null}, wenn es das Konto nicht mehr gibt
     */
    public record Event(long id, long allianceId, String name, double lat, double lon, int radius, long cost, Instant startedAt, Instant endsAt,
                        Instant endedAt, Long starterId, String starter, boolean byTeam) {

        /** Für Spieler: Wer vom Team es gestartet hat, bleibt verborgen. */
        public Event forMembers() {
            return !byTeam ? this : new Event(id, allianceId, name, lat, lon, radius, cost, startedAt, endsAt, endedAt, null, null, true);
        }
    }

    /** @param credits Vergütung aller erledigten Einsätze */
    public record Counts(int missions, int open, int done, long credits) {
    }

    private static final String SELECT = "SELECT e.*, u.name AS starter FROM alliance_events e LEFT JOIN users u ON u.id = e.user_id ";

    private final JdbcClient db;
    private final GameSettings settings;

    AllianceEventStore(JdbcClient db, GameSettings settings) {
        this.db = db;
        this.settings = settings;
    }

    public Optional<Event> find(long id) {
        return db.sql(SELECT + "WHERE e.id = :id").param("id", id).query(this::map).optional();
    }

    /** Hält ein laufendes Event bis zum Ende der Transaktion fest. */
    public Optional<Event> lockRunning(long id) {
        return db.sql(SELECT + "WHERE e.id = :id AND e.ended_at IS NULL FOR UPDATE OF e").param("id", id).query(this::map).optional();
    }

    public Optional<Event> running(long allianceId) {
        return db.sql(SELECT + "WHERE e.alliance_id = :id AND e.ended_at IS NULL").param("id", allianceId).query(this::map).optional();
    }

    /** Die letzten beendeten, neueste zuerst. */
    public List<Event> past(long allianceId, int limit) {
        return db.sql(SELECT + "WHERE e.alliance_id = :id AND e.ended_at IS NOT NULL ORDER BY e.id DESC LIMIT :limit")
                .param("id", allianceId).param("limit", limit).query(this::map).list();
    }

    public Counts counts(long id) {
        return db.sql("SELECT e.archived_missions + m.n, m.open, e.archived_done + m.done, e.archived_credits + m.credits FROM alliance_events e, "
                        + "(SELECT count(*) AS n, count(*) FILTER (WHERE state = 'OPEN') AS open, count(*) FILTER (WHERE state = 'DONE') AS done, "
                        + "coalesce(sum(credits) FILTER (WHERE state = 'DONE'), 0) AS credits FROM missions WHERE alliance_event_id = :id) m WHERE e.id = :id")
                .param("id", id).query((rs, i) -> new Counts(rs.getInt(1), rs.getInt(2), rs.getInt(3), rs.getLong(4))).single();
    }

    /** Leer, wenn der Verbund sofort ein Event starten darf. Was das Team gestartet hat, zählt nicht. */
    public Optional<Instant> availableAt(long allianceId) {
        return db.sql("SELECT max(ended_at) AS last FROM alliance_events WHERE alliance_id = :id AND NOT by_team")
                .param("id", allianceId).query((rs, i) -> Optional.ofNullable(Sql.instant(rs, "last"))).single()
                .map(last -> last.plus(Duration.ofHours(settings.getLong("alliance.eventCooldownHours"))))
                .filter(next -> next.isAfter(Sql.now()));
    }

    public long insert(long allianceId, Long userId, boolean byTeam, String name, double lat, double lon, int radius, long cost, Instant start, Instant end) {
        return db.sql("INSERT INTO alliance_events (alliance_id, user_id, by_team, name, lat, lon, radius, cost, started_at, ends_at) "
                        + "VALUES (:alliance, :user, :team, :name, :lat, :lon, :radius, :cost, :start, :end) RETURNING id")
                .param("alliance", allianceId).param("user", userId, Types.BIGINT).param("team", byTeam).param("name", name).param("lat", lat)
                .param("lon", lon).param("radius", radius).param("cost", cost).param("start", Sql.ts(start)).param("end", Sql.ts(end))
                .query(Long.class).single();
    }

    /** @return ob es bis eben noch lief */
    public boolean end(long id, Instant now) {
        return db.sql("UPDATE alliance_events SET ended_at = :now WHERE id = :id AND ended_at IS NULL").param("now", Sql.ts(now)).param("id", id).update() > 0;
    }

    private Event map(ResultSet rs, int row) throws SQLException {
        return new Event(rs.getLong("id"), rs.getLong("alliance_id"), rs.getString("name"), rs.getDouble("lat"), rs.getDouble("lon"),
                rs.getInt("radius"), rs.getLong("cost"), Sql.instant(rs, "started_at"), Sql.instant(rs, "ends_at"), Sql.instant(rs, "ended_at"),
                Sql.nullableLong(rs, "user_id"), rs.getString("starter"), rs.getBoolean("by_team"));
    }
}
