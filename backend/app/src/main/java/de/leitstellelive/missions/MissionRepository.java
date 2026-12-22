package de.leitstellelive.missions;

import static de.leitstellelive.core.Sql.ts;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.routing.LatLon;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class MissionRepository {

    enum State { OPEN, DONE, EXPIRED }

    record Mission(long id, long userId, String org, String keyword, String previousKeyword, String description,
                   JsonNode requirements, long credits, int durationSeconds, LatLon position, String address,
                   State state, long workRemainingMs, Instant workEndsAt, Instant createdAt, long version) {
    }

    private static final String SELECT = """
            SELECT id, user_id, org, keyword, previous_keyword, description, requirements_json, credits,
                   duration_seconds, ST_Y(geom::geometry) AS lat, ST_X(geom::geometry) AS lon, address, state,
                   work_remaining_ms, work_ends_at, created_at, version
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

    List<Mission> openOfUser(long userId) {
        return db.sql(SELECT + "WHERE user_id = :user AND state = 'OPEN' ORDER BY id").param("user", userId)
                .query(this::map).list();
    }

    long countOpen(long userId) {
        return db.sql("SELECT count(*) FROM missions WHERE user_id = :user AND state = 'OPEN'").param("user", userId)
                .query(Long.class).single();
    }

    long insert(long userId, MissionTemplate template, long credits, LatLon position, String address, Instant now) {
        return db.sql("""
                        INSERT INTO missions (user_id, template_id, org, keyword, description, requirements_json, credits,
                            duration_seconds, geom, address, work_remaining_ms, created_at)
                        VALUES (:user, :template, :org, :keyword, :description, :requirements::jsonb, :credits,
                            :duration, ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography, :address,
                            :duration * 1000, :now) RETURNING id""")
                .param("user", userId).param("template", template.id()).param("org", template.org())
                .param("keyword", template.keyword()).param("description", template.description())
                .param("requirements", template.requirementsJson()).param("credits", credits)
                .param("duration", template.durationSeconds()).param("lat", position.lat())
                .param("lon", position.lon()).param("address", address).param("now", ts(now))
                .query(Long.class).single();
    }

    /** Erhöht nur die Version, wenn sich zugeordnete Fahrzeuge geändert haben. */
    void touch(long id) {
        db.sql("UPDATE missions SET version = version + 1 WHERE id = :id").param("id", id).update();
    }

    void startWork(long id, Instant now, Instant endsAt) {
        db.sql("UPDATE missions SET work_ends_at = :ends, started_at = coalesce(started_at, :now), "
                        + "version = version + 1 WHERE id = :id")
                .param("ends", ts(endsAt)).param("now", ts(now)).param("id", id).update();
    }

    void pauseWork(long id, long remainingMs) {
        db.sql("UPDATE missions SET work_ends_at = NULL, work_remaining_ms = :remaining, version = version + 1 "
                        + "WHERE id = :id")
                .param("remaining", remainingMs).param("id", id).update();
    }

    void close(long id, State state, Instant now) {
        db.sql("UPDATE missions SET state = :state, finished_at = :now, version = version + 1 WHERE id = :id")
                .param("state", state.name()).param("now", ts(now)).param("id", id).update();
    }

    void assign(long missionId, long vehicleId, Instant alarmedAt, Instant arriveAt) {
        db.sql("""
                        INSERT INTO mission_vehicles VALUES (:mission, :vehicle, 'ENROUTE', :alarmed, :arrive)
                        ON CONFLICT (mission_id, vehicle_id) DO UPDATE
                        SET state = 'ENROUTE', alarmed_at = excluded.alarmed_at, arrive_at = excluded.arrive_at""")
                .param("mission", missionId).param("vehicle", vehicleId).param("alarmed", ts(alarmedAt))
                .param("arrive", ts(arriveAt)).update();
    }

    void setVehicleState(long missionId, long vehicleId, String state) {
        db.sql("UPDATE mission_vehicles SET state = :state WHERE mission_id = :mission AND vehicle_id = :vehicle")
                .param("state", state).param("mission", missionId).param("vehicle", vehicleId).update();
    }

    private Mission map(ResultSet rs, int row) throws SQLException {
        return new Mission(rs.getLong("id"), rs.getLong("user_id"), rs.getString("org"), rs.getString("keyword"),
                rs.getString("previous_keyword"), rs.getString("description"),
                json.read(rs.getString("requirements_json"), JsonNode.class), rs.getLong("credits"),
                rs.getInt("duration_seconds"), new LatLon(rs.getDouble("lat"), rs.getDouble("lon")),
                rs.getString("address"), State.valueOf(rs.getString("state")), rs.getLong("work_remaining_ms"),
                Sql.instant(rs, "work_ends_at"), Sql.instant(rs, "created_at"), rs.getLong("version"));
    }
}
