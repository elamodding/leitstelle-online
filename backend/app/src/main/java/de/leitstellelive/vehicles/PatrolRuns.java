package de.leitstellelive.vehicles;

import com.fasterxml.jackson.core.type.TypeReference;
import de.leitstellelive.core.Json;
import de.leitstellelive.routing.LatLon;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Gespeicherte Strecken und Fahrzeuge, die gerade Streife fahren. Eine laufende Fahrt endet mit jeder neuen Bewegung des Fahrzeugs. */
@Repository
public class PatrolRuns {

    public record PatrolRoute(long id, String name, List<LatLon> points) {
    }

    /** @param name Name der Strecke, auch wenn sie inzwischen gelöscht ist */
    public record Run(long vehicleId, Long routeId, String name) {
    }

    public record Patrols(List<PatrolRoute> routes, List<Run> running) {
    }

    private static final TypeReference<List<LatLon>> POINTS = new TypeReference<>() {
    };

    private final JdbcClient db;
    private final Json json;

    PatrolRuns(JdbcClient db, Json json) {
        this.db = db;
        this.json = json;
    }

    public Patrols ofUser(long userId) {
        return new Patrols(routes(userId), db.sql("SELECT p.vehicle_id, p.route_id, p.name FROM patrol_runs p JOIN vehicles v ON v.id = p.vehicle_id WHERE v.user_id = :user ORDER BY p.vehicle_id")
                .param("user", userId).query((rs, i) -> new Run(rs.getLong(1), (Long) rs.getObject(2), rs.getString(3))).list());
    }

    private List<PatrolRoute> routes(long userId) {
        return db.sql("SELECT id, name, points_json FROM patrol_routes WHERE user_id = :user ORDER BY lower(name), id").param("user", userId)
                .query((rs, i) -> new PatrolRoute(rs.getLong(1), rs.getString(2), json.read(rs.getString(3), POINTS))).list();
    }

    public Optional<PatrolRoute> route(long userId, long id) {
        return routes(userId).stream().filter(r -> r.id == id).findFirst();
    }

    /** @param id 0 für eine neue Strecke */
    public void save(long userId, long id, String name, List<LatLon> points) {
        (id == 0 ? db.sql("INSERT INTO patrol_routes (user_id, name, points_json) VALUES (:user, :name, :points::jsonb)")
                : db.sql("UPDATE patrol_routes SET name = :name, points_json = :points::jsonb WHERE id = :id AND user_id = :user").param("id", id))
                .param("user", userId).param("name", name).param("points", json.write(points)).update();
    }

    public void delete(long userId, long id) {
        db.sql("DELETE FROM patrol_routes WHERE id = :id AND user_id = :user").param("id", id).param("user", userId).update();
    }

    public void begin(long vehicleId, long routeId, String name) {
        db.sql("INSERT INTO patrol_runs (vehicle_id, route_id, name) VALUES (:vehicle, :route, :name)")
                .param("vehicle", vehicleId).param("route", routeId).param("name", name).update();
    }

    public Optional<Run> find(long vehicleId) {
        return db.sql("SELECT vehicle_id, route_id, name FROM patrol_runs WHERE vehicle_id = :id").param("id", vehicleId)
                .query((rs, i) -> new Run(rs.getLong(1), (Long) rs.getObject(2), rs.getString(3))).optional();
    }
}
