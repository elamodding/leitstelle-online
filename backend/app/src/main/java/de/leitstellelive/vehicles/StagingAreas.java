package de.leitstellelive.vehicles;

import de.leitstellelive.core.Sql;
import de.leitstellelive.routing.LatLon;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.IntStream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Bereitstellungsräume: eigene der Spieler und globale, die das Team für Großschadenslagen einrichtet. */
@Repository
public class StagingAreas {

    /**
     * @param userId   Ersteller, {@code null} beim globalen Raum für alle
     * @param opensAt  ab dann nimmt er Fahrzeuge auf
     * @param startsAt Beginn der nächsten geplanten globalen Lage, für die er da ist, sonst {@code null}
     * @param calls für diese geplanten Lagen ist schon zum Sammeln aufgerufen, die nächste zuerst
     * @param missionIds laufende globale Lagen, für die er da ist
     * @param keep     ein globaler, der auch ohne Lage stehen bleibt
     * @param coversId an dieser leeren eigenen Wache steht er, damit dort jemand bereit ist, siehe {@code StationCover}
     */
    public record Area(long id, Long userId, String name, String address, double lat, double lon, Instant opensAt, Instant startsAt,
                       List<Call> calls, List<Long> missionIds, boolean keep, Long coversId) {

        public boolean global() {
            return userId == null;
        }

        public boolean open() {
            return !opensAt.isAfter(Sql.now());
        }

        /** Bis zu ihrem Beginn werben alle Räume für ihre globale Lage, auch noch nicht offene. */
        public boolean shown() {
            return open() || startsAt != null;
        }

        public LatLon position() {
            return new LatLon(lat, lon);
        }
    }

    private static final String SELECT = """
            SELECT s.id, s.user_id, s.name, s.address, ST_Y(s.geom::geometry) AS lat, ST_X(s.geom::geometry) AS lon, s.opens_at, s.keep, s.covers_id,
                   (SELECT min(d.run_at) FROM staging_links l JOIN deployments d ON d.id = l.deployment_id
                    WHERE l.staging_id = s.id AND l.mission_id IS NULL) AS run_at,
                   ARRAY(SELECT d.id FROM staging_links l JOIN deployments d ON d.id = l.deployment_id
                    WHERE l.staging_id = s.id AND l.mission_id IS NULL AND l.announced_at IS NOT NULL ORDER BY d.run_at, d.id) AS calls,
                   ARRAY(SELECT floor(extract(epoch FROM d.run_at) * 1000)::bigint FROM staging_links l JOIN deployments d ON d.id = l.deployment_id
                    WHERE l.staging_id = s.id AND l.mission_id IS NULL AND l.announced_at IS NOT NULL ORDER BY d.run_at, d.id) AS call_starts,
                   ARRAY(SELECT l.mission_id FROM staging_links l WHERE l.staging_id = s.id AND l.mission_id IS NOT NULL ORDER BY l.id) AS missions
            FROM staging_areas s
            """;

    /** Eine geplante Lage, für die sich schon alle sammeln. */
    public record Call(long id, Instant startsAt) {
    }

    private static List<Call> calls(Long[] ids, Long[] starts) {
        return IntStream.range(0, ids.length).mapToObj(i -> new Call(ids[i], Instant.ofEpochMilli(starts[i]))).toList();
    }

    private final JdbcClient db;

    StagingAreas(JdbcClient db) {
        this.db = db;
    }

    public Optional<Area> find(long id) {
        return db.sql(SELECT + "WHERE s.id = :id").param("id", id).query(StagingAreas::map).optional();
    }

    public LatLon position(long id) {
        return find(id).orElseThrow().position();
    }

    /** Eigene Räume und globale, die offen sind oder für die schon eine Lage geplant ist. */
    public List<Area> visibleTo(long userId) {
        return db.sql(SELECT + "WHERE s.user_id = :user OR s.user_id IS NULL ORDER BY s.id").param("user", userId)
                .query(StagingAreas::map).list().stream().filter(a -> !a.global() || a.shown()).toList();
    }

    /** Alle globalen, auch die noch nicht offenen. */
    public List<Area> globals() {
        return db.sql(SELECT + "WHERE s.user_id IS NULL ORDER BY s.id").query(StagingAreas::map).list();
    }

    /** Solange die Transaktion läuft, kann niemand den Raum auflösen. */
    public Optional<Area> hold(long id) {
        db.sql("SELECT id FROM staging_areas WHERE id = :id FOR KEY SHARE").param("id", id).query(Long.class).optional();
        return find(id);
    }

    /** Wartet, bis niemand mehr Fahrzeuge dorthin schickt, und hält neue auf. */
    public Optional<Area> lock(long id) {
        db.sql("SELECT id FROM staging_areas WHERE id = :id FOR UPDATE").param("id", id).query(Long.class).optional();
        return find(id);
    }

    public int countOf(long userId) {
        return db.sql("SELECT count(*) FROM staging_areas WHERE user_id = :user AND covers_id IS NULL").param("user", userId).query(Integer.class).single();
    }

    /** @param userId {@code null} für einen globalen */
    public long insert(Long userId, String name, String address, LatLon position, Instant opensAt, boolean keep) {
        return db.sql("INSERT INTO staging_areas (user_id, name, address, geom, opens_at, keep) VALUES (:user, :name, "
                        + ":address, ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography, :opens, :keep) RETURNING id")
                .param("user", userId, Types.BIGINT).param("name", name).param("keep", keep)
                .param("address", address).param("lat", position.lat()).param("lon", position.lon()).param("opens", Sql.ts(opensAt))
                .query(Long.class).single();
    }

    /** Raum an einer leeren Wache. Er zählt nicht zu den selbst eingerichteten. */
    public long insertCover(long userId, String name, String address, LatLon position, long buildingId) {
        long id = insert(userId, name, address, position, Sql.now(), false);
        db.sql("UPDATE staging_areas SET covers_id = :building WHERE id = :id").param("building", buildingId).param("id", id).update();
        return id;
    }

    /** Eigene Wachen, die gerade ein anderes Fahrzeug besetzt. */
    public Set<Long> covered(long userId) {
        return Set.copyOf(db.sql("SELECT covers_id FROM staging_areas WHERE user_id = :user AND covers_id IS NOT NULL").param("user", userId).query(Long.class).list());
    }

    /** Räume an leeren Wachen. Wer dort steht, rückt wie von der eigenen Wache zu jedem Einsatz aus. */
    public Set<Long> covers(long userId) {
        return Set.copyOf(db.sql("SELECT id FROM staging_areas WHERE user_id = :user AND covers_id IS NOT NULL").param("user", userId).query(Long.class).list());
    }

    public void rename(long id, String name) {
        db.sql("UPDATE staging_areas SET name = :name WHERE id = :id").param("name", name).param("id", id).update();
    }

    public void setKeep(long id, boolean keep) {
        db.sql("UPDATE staging_areas SET keep = :keep WHERE id = :id").param("keep", keep).param("id", id).update();
    }

    /** Öffnet früher als geplant, nie später. @return ob sich etwas geändert hat */
    public boolean openBy(long id, Instant opensAt) {
        return db.sql("UPDATE staging_areas SET opens_at = :at WHERE id = :id AND opens_at > :at").param("at", Sql.ts(opensAt)).param("id", id).update() == 1;
    }

    public void delete(long id) {
        db.sql("DELETE FROM staging_areas WHERE id = :id").param("id", id).update();
    }

    /** Der Raum ist für diese geplante oder laufende Lage da. Genau eine von beiden ist angegeben. */
    public void link(long id, Long deploymentId, Long missionId) {
        db.sql("INSERT INTO staging_links (staging_id, deployment_id, mission_id) VALUES (:id, :deployment, :mission)").param("id", id)
                .param("deployment", deploymentId, Types.BIGINT).param("mission", missionId, Types.BIGINT).update();
    }

    /** Ruft für diese geplante Lage zum Sammeln auf. @return ihr Raum, leer, wenn sie abgesagt ist, schon läuft oder schon aufgerufen hat */
    public Optional<Long> announce(long deploymentId) {
        return db.sql("UPDATE staging_links SET announced_at = now() WHERE deployment_id = :id AND mission_id IS NULL AND announced_at IS NULL "
                        + "AND EXISTS (SELECT 1 FROM deployments d WHERE d.id = :id AND d.state = 'PLANNED') RETURNING staging_id")
                .param("id", deploymentId).query(Long.class).optional();
    }

    /** Die geplante Lage hat begonnen. @return ihr Raum */
    public Optional<Long> attach(long deploymentId, long missionId) {
        return db.sql("UPDATE staging_links SET mission_id = :mission WHERE deployment_id = :id RETURNING staging_id").param("mission", missionId)
                .param("id", deploymentId).query(Long.class).optional();
    }

    public boolean isLinked(long id) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM staging_links WHERE staging_id = :id)").param("id", id).query(Boolean.class).single();
    }

    public Optional<Long> ofMission(long missionId) {
        return db.sql("SELECT staging_id FROM staging_links WHERE mission_id = :id").param("id", missionId).query(Long.class).optional();
    }

    public Optional<Long> ofDeployment(long deploymentId) {
        return db.sql("SELECT staging_id FROM staging_links WHERE deployment_id = :id").param("id", deploymentId).query(Long.class).optional();
    }

    /** @return der Raum, der für diese geplante Lage da war */
    public Optional<Long> unlinkDeployment(long deploymentId) {
        return db.sql("DELETE FROM staging_links WHERE deployment_id = :id RETURNING staging_id").param("id", deploymentId).query(Long.class).optional();
    }

    /** @return der Raum, der für diesen Einsatz da war */
    public Optional<Long> unlinkMission(long missionId) {
        return db.sql("DELETE FROM staging_links WHERE mission_id = :id RETURNING staging_id").param("id", missionId).query(Long.class).optional();
    }

    public void unlinkAll(long id) {
        db.sql("DELETE FROM staging_links WHERE staging_id = :id").param("id", id).update();
    }

    /** Titel der geplanten Lagen, für die er da ist, mit ihrem Beginn. */
    public List<Planned> planned(long id) {
        return db.sql("SELECT d.id, d.title, d.run_at FROM staging_links l JOIN deployments d ON d.id = l.deployment_id "
                        + "WHERE l.staging_id = :id AND l.mission_id IS NULL ORDER BY d.run_at").param("id", id)
                .query((rs, i) -> new Planned(rs.getLong(1), rs.getString(2), Sql.instant(rs, "run_at"))).list();
    }

    public record Planned(long id, String title, Instant startsAt) {
    }

    /**
     * Ein Fahrzeug, das zu einem Raum gehört, so wie es alle dort sehen.
     *
     * @param keyword  Stichwort des Einsatzes, zu dem es von dort ausgerückt ist
     * @param arriveAt Ankunft am Raum oder Einsatzort, solange es fährt
     */
    public record Guest(long id, long userId, String owner, long typeId, String callsign, int status, Long missionId, String keyword,
                        Instant arriveAt) {
    }

    /** Nach Spielern geordnet. Fremde Einsätze nennt die Liste nur bei globalen Lagen, die ohnehin jeder sieht. */
    public List<Guest> guests(long id) {
        return db.sql("""
                        SELECT v.id, v.user_id, u.name, v.type_id, v.callsign, v.status, m.id AS mission, m.keyword, v.arrive_at
                        FROM vehicles v JOIN users u ON u.id = v.user_id LEFT JOIN missions m ON m.id = v.current_mission_id AND m.global
                        WHERE v.staging_id = :id ORDER BY lower(u.name), u.id, v.callsign, v.id""").param("id", id)
                .query((rs, i) -> new Guest(rs.getLong("id"), rs.getLong("user_id"), rs.getString("name"), rs.getLong("type_id"),
                        rs.getString("callsign"), rs.getInt("status"), Sql.nullableLong(rs, "mission"), rs.getString("keyword"),
                        Sql.instant(rs, "arrive_at"))).list();
    }

    private static Area map(ResultSet rs, int row) throws SQLException {
        return new Area(rs.getLong("id"), Sql.nullableLong(rs, "user_id"), rs.getString("name"), rs.getString("address"),
                rs.getDouble("lat"), rs.getDouble("lon"), Sql.instant(rs, "opens_at"), Sql.instant(rs, "run_at"),
                calls((Long[]) rs.getArray("calls").getArray(), (Long[]) rs.getArray("call_starts").getArray()), List.of((Long[]) rs.getArray("missions").getArray()), rs.getBoolean("keep"), Sql.nullableLong(rs, "covers_id"));
    }
}
