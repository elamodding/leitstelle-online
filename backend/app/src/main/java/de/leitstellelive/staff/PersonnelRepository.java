package de.leitstellelive.staff;

import com.fasterxml.jackson.core.type.TypeReference;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Personal der Wachen. Geändert wird immer unter der Sperre des Gebäudes. */
@Repository
public class PersonnelRepository {

    /**
     * @param vehicleId fest zugeteiltes Fahrzeug, bleibt auch während eines Lehrgangs bestehen
     * @param course    Schlüssel der Ausbildung, die die Person gerade macht
     * @param tripVehicleId Fahrzeug, das sie zur Schule bringt und wieder heim
     * @param age      {@code null} wie {@code rank}, wenn die Laufbahn abgeschaltet ist
     * @param missions so viele Einsätze hat sie mitgemacht
     */
    public record Member(long id, long userId, long buildingId, String name, Long vehicleId, List<String> trainings,
                         String course, Instant courseEndsAt, Long tripVehicleId, Long courseId, Integer age, String rank, int missions) {
        boolean inCourse() {
            return course != null;
        }

        /** Vom Aufbruch zur Schule bis zur Rückkehr fehlt sie auf der Wache. */
        boolean isAway() {
            return course != null || tripVehicleId != null;
        }
    }

    private static final String SELECT = """
            SELECT p.id, p.user_id, p.building_id, p.name, p.vehicle_id, p.trainings_json, t.key AS course,
                   c.ends_at, p.trip_vehicle_id, p.course_id, p.start_age, p.hired_at, p.missions, b.volunteer, bt.org
            FROM personnel p JOIN buildings b ON b.id = p.building_id JOIN building_types bt ON bt.id = b.type_id
                LEFT JOIN courses c ON c.id = p.course_id LEFT JOIN trainings t ON t.id = c.training_id
            """;
    private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {
    };

    private final JdbcClient db;
    private final Json json;
    private final Careers careers;

    PersonnelRepository(JdbcClient db, Json json, Careers careers) {
        this.careers = careers;
        this.db = db;
        this.json = json;
    }

    List<Member> ofUser(long userId) {
        return db.sql(SELECT + "WHERE p.user_id = :id ORDER BY p.id").param("id", userId).query(this::map).list();
    }

    List<Member> ofBuilding(long buildingId) {
        return db.sql(SELECT + "WHERE p.building_id = :id ORDER BY p.id").param("id", buildingId)
                .query(this::map).list();
    }

    List<Member> ofBuildings(Collection<Long> buildingIds) {
        return buildingIds.isEmpty() ? List.of()
                : db.sql(SELECT + "WHERE p.building_id IN (:ids) ORDER BY p.id").param("ids", buildingIds).query(this::map).list();
    }

    List<Member> ofVehicle(long vehicleId) {
        return db.sql(SELECT + "WHERE p.vehicle_id = :id ORDER BY p.id").param("id", vehicleId)
                .query(this::map).list();
    }

    List<Member> ofCourse(long courseId) {
        return db.sql(SELECT + "WHERE p.course_id = :id ORDER BY p.id").param("id", courseId)
                .query(this::map).list();
    }

    List<Member> findAll(Collection<Long> ids) {
        return ids.isEmpty() ? List.of()
                : db.sql(SELECT + "WHERE p.id IN (:ids) ORDER BY p.id").param("ids", ids).query(this::map).list();
    }

    void insert(long userId, long buildingId, Long vehicleId, String name, List<String> trainings) {
        db.sql("INSERT INTO personnel (user_id, building_id, vehicle_id, name, trainings_json) "
                        + "VALUES (:user, :building, :vehicle, :name, :trainings::jsonb)")
                .param("user", userId).param("building", buildingId).param("vehicle", vehicleId).param("name", name)
                .param("trainings", json.write(trainings)).update();
    }

    void assign(Collection<Long> ids, Long vehicleId) {
        if (!ids.isEmpty()) {
            db.sql("UPDATE personnel SET vehicle_id = :vehicle WHERE id IN (:ids)")
                    .param("vehicle", vehicleId).param("ids", ids).update();
        }
    }

    void move(long vehicleId, long buildingId) {
        db.sql("UPDATE personnel SET building_id = :building WHERE vehicle_id = :vehicle")
                .param("building", buildingId).param("vehicle", vehicleId).update();
    }

    void delete(Collection<Long> ids) {
        db.sql("DELETE FROM personnel WHERE id IN (:ids)").param("ids", ids).update();
    }

    void enrol(Collection<Long> ids, long courseId) {
        db.sql("UPDATE personnel SET course_id = :course WHERE id IN (:ids)")
                .param("course", courseId).param("ids", ids).update();
    }

    void board(Collection<Long> ids, long vehicleId) {
        db.sql("UPDATE personnel SET trip_vehicle_id = :vehicle WHERE id IN (:ids)")
                .param("vehicle", vehicleId).param("ids", ids).update();
    }

    /** Alle steigen aus. @return wer mitgefahren ist */
    List<Member> alight(long vehicleId) {
        List<Member> aboard = db.sql(SELECT + "WHERE p.trip_vehicle_id = :id ORDER BY p.id").param("id", vehicleId)
                .query(this::map).list();
        db.sql("UPDATE personnel SET trip_vehicle_id = NULL WHERE trip_vehicle_id = :id").param("id", vehicleId).update();
        return aboard;
    }

    void leaveCourse(Collection<Long> ids) {
        db.sql("UPDATE personnel SET course_id = NULL WHERE id IN (:ids)").param("ids", ids).update();
    }

    void graduate(long courseId, String training) {
        db.sql("UPDATE personnel SET trainings_json = trainings_json || to_jsonb(:training::text), course_id = NULL "
                        + "WHERE course_id = :course")
                .param("training", training).param("course", courseId).update();
    }

    void addTraining(Collection<Long> ids, String training) {
        db.sql("UPDATE personnel SET trainings_json = trainings_json || to_jsonb(:training::text) WHERE id IN (:ids)")
                .param("training", training).param("ids", ids).update();
    }

    private Member map(ResultSet rs, int row) throws SQLException {
        boolean career = careers.active();
        int missions = rs.getInt("missions");
        return new Member(rs.getLong("id"), rs.getLong("user_id"), rs.getLong("building_id"), rs.getString("name"),
                Sql.nullableLong(rs, "vehicle_id"), json.read(rs.getString("trainings_json"), STRINGS),
                rs.getString("course"), Sql.instant(rs, "ends_at"), Sql.nullableLong(rs, "trip_vehicle_id"), Sql.nullableLong(rs, "course_id"),
                career ? careers.age(rs.getInt("start_age"), Sql.instant(rs, "hired_at")) : null, career ? careers.rank(rs.getString("org"), rs.getBoolean("volunteer"), missions) : null, missions);
    }
}
