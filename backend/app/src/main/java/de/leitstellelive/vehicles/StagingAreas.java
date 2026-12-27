package de.leitstellelive.vehicles;

import de.leitstellelive.core.Sql;
import de.leitstellelive.routing.LatLon;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Bereitstellungsräume: eigene der Spieler und je einer für eine geplante globale Großschadenslage. */
@Repository
public class StagingAreas {

    /**
     * @param userId   Ersteller, {@code null} beim globalen Raum für alle
     * @param opensAt  ab dann nimmt er Fahrzeuge auf
     * @param startsAt Beginn der globalen Lage, sonst {@code null}
     */
    public record Area(long id, Long userId, String name, String address, double lat, double lon, Instant opensAt, Instant startsAt) {

        public boolean global() {
            return userId == null;
        }

        public boolean open() {
            return !opensAt.isAfter(Sql.now());
        }

        public LatLon position() {
            return new LatLon(lat, lon);
        }
    }

    private static final String SELECT = """
            SELECT s.id, s.user_id, s.name, s.address, ST_Y(s.geom::geometry) AS lat, ST_X(s.geom::geometry) AS lon, s.opens_at, d.run_at
            FROM staging_areas s LEFT JOIN deployments d ON d.id = s.deployment_id
            """;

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

    /** Eigene Räume und offene globale. */
    public List<Area> visibleTo(long userId) {
        return db.sql(SELECT + "WHERE s.user_id = :user OR s.user_id IS NULL AND s.opens_at <= now() ORDER BY s.id").param("user", userId)
                .query(StagingAreas::map).list();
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
        return db.sql("SELECT count(*) FROM staging_areas WHERE user_id = :user").param("user", userId).query(Integer.class).single();
    }

    /** Genau einer von beiden ist gesetzt: der Ersteller oder die geplante globale Lage. */
    public long insert(Long userId, Long deploymentId, String name, String address, LatLon position, Instant opensAt) {
        return db.sql("INSERT INTO staging_areas (user_id, deployment_id, name, address, geom, opens_at) VALUES (:user, :deployment, :name, "
                        + ":address, ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography, :opens) RETURNING id")
                .param("user", userId, Types.BIGINT).param("deployment", deploymentId, Types.BIGINT).param("name", name)
                .param("address", address).param("lat", position.lat()).param("lon", position.lon()).param("opens", Sql.ts(opensAt))
                .query(Long.class).single();
    }

    public void rename(long id, String name) {
        db.sql("UPDATE staging_areas SET name = :name WHERE id = :id").param("name", name).param("id", id).update();
    }

    public void delete(long id) {
        db.sql("DELETE FROM staging_areas WHERE id = :id").param("id", id).update();
    }

    /** Die geplante Lage hat begonnen. */
    public void attach(long deploymentId, long missionId) {
        db.sql("UPDATE staging_areas SET mission_id = :mission WHERE deployment_id = :id").param("mission", missionId).param("id", deploymentId).update();
    }

    public Optional<Long> ofDeployment(long deploymentId) {
        return db.sql("SELECT id FROM staging_areas WHERE deployment_id = :id").param("id", deploymentId).query(Long.class).optional();
    }

    public Optional<Long> ofMission(long missionId) {
        return db.sql("SELECT id FROM staging_areas WHERE mission_id = :id").param("id", missionId).query(Long.class).optional();
    }

    private static Area map(ResultSet rs, int row) throws SQLException {
        return new Area(rs.getLong("id"), Sql.nullableLong(rs, "user_id"), rs.getString("name"), rs.getString("address"),
                rs.getDouble("lat"), rs.getDouble("lon"), Sql.instant(rs, "opens_at"), Sql.instant(rs, "run_at"));
    }
}
