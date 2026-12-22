package de.leitstellelive.radio;

import static de.leitstellelive.core.Sql.ts;

import de.leitstellelive.core.GameEvents.RadioMessageCreated;
import de.leitstellelive.core.Sql;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** Funkmeldungen der Fahrzeuge. */
@Service
public class RadioService {

    public record RadioMessage(long id, long vehicleId, Long missionId, int status, String text, Instant createdAt) {
    }

    private static final String SELECT =
            "SELECT id, vehicle_id, mission_id, status, text, created_at FROM radio_messages ";

    private final JdbcClient db;
    private final ApplicationEventPublisher events;

    public RadioService(JdbcClient db, ApplicationEventPublisher events) {
        this.db = db;
        this.events = events;
    }

    public void send(long userId, long vehicleId, Long missionId, int status, String text) {
        long id = db.sql("INSERT INTO radio_messages (user_id, vehicle_id, mission_id, status, text, created_at) "
                        + "VALUES (:user, :vehicle, :mission, :status, :text, :now) RETURNING id")
                .param("user", userId).param("vehicle", vehicleId).param("mission", missionId)
                .param("status", status).param("text", text).param("now", ts(Sql.now()))
                .query(Long.class).single();
        events.publishEvent(new RadioMessageCreated(userId, id));
    }

    public Optional<RadioMessage> find(long id) {
        return db.sql(SELECT + "WHERE id = :id").param("id", id).query(RadioService::map).optional();
    }

    public List<RadioMessage> latest(long userId) {
        return db.sql(SELECT + "WHERE user_id = :user ORDER BY id DESC LIMIT 50").param("user", userId)
                .query(RadioService::map).list();
    }

    @Scheduled(fixedDelay = 3_600_000, initialDelay = 60_000)
    void deleteOld() {
        db.sql("DELETE FROM radio_messages WHERE created_at < :limit")
                .param("limit", ts(Instant.now().minus(Duration.ofDays(1)))).update();
    }

    private static RadioMessage map(ResultSet rs, int row) throws SQLException {
        return new RadioMessage(rs.getLong(1), rs.getLong(2), Sql.nullableLong(rs, "mission_id"), rs.getInt(4),
                rs.getString(5), Sql.instant(rs, "created_at"));
    }
}
