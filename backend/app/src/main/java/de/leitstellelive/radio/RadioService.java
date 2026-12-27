package de.leitstellelive.radio;

import static de.leitstellelive.core.Sql.ts;

import de.leitstellelive.core.GameEvents.RadioMessageCreated;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.Sql;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** Funkmeldungen der Fahrzeuge. */
@Service
public class RadioService {

    /**
     * Funkrufname und Besitzer braucht der Verbundsfunk, denn fremde Fahrzeuge kennt der Client nicht.
     *
     * @param control hier spricht das Leitstellengebäude mit dem Fahrzeug
     * @param request was ein Sprechwunsch ankündigt, {@code null} beim Wunsch nach einem Transportziel
     */
    public record RadioMessage(long id, long vehicleId, Long missionId, int status, String text, Instant createdAt,
                               boolean handled, long userId, String callsign, Request request, boolean control) {
    }

    /** Lagemeldungen: die erste nach der Ankunft und eine spätere zum Stand der Arbeiten. */
    public enum Request { SITUATION, PROGRESS }

    private static final String SELECT =
            "SELECT r.id, r.vehicle_id, r.mission_id, r.status, r.text, r.created_at, r.handled, r.user_id, v.callsign, r.request, r.control "
                    + "FROM radio_messages r JOIN vehicles v ON v.id = r.vehicle_id ";

    private final JdbcClient db;
    private final ApplicationEventPublisher events;
    private final RadioLines lines;

    public RadioService(JdbcClient db, ApplicationEventPublisher events, RadioLines lines) {
        this.db = db;
        this.events = events;
        this.lines = lines;
    }

    /** Einer der hinterlegten Funksprüche oder eine neue Fassung davon. */
    public String line(String key) {
        return lines.pick(key);
    }

    /** {@code {name}} darin wird durch {@code value} ersetzt. */
    public String line(String key, String name, String value) {
        return line(key).replace("{" + name + "}", value);
    }

    public void send(long userId, long vehicleId, Long missionId, int status, String text) {
        send(userId, vehicleId, missionId, status, text, null, false);
    }

    /** Sprechwunsch, hinter dem eine Lagemeldung steckt. */
    public void announce(long userId, long vehicleId, long missionId, String text, Request request) {
        send(userId, vehicleId, missionId, 5, text, request, false);
    }

    /** Ein Satz aus dem Gespräch zwischen Fahrzeug und Leitstellengebäude. */
    public void talk(long userId, long vehicleId, Long missionId, String text, boolean control) {
        send(userId, vehicleId, missionId, 4, text, null, control);
    }

    private void send(long userId, long vehicleId, Long missionId, int status, String text, Request request,
                      boolean control) {
        long id = db.sql("INSERT INTO radio_messages (user_id, vehicle_id, mission_id, status, text, created_at, request, control) "
                        + "VALUES (:user, :vehicle, :mission, :status, :text, :now, :request, :control) RETURNING id")
                .param("user", userId).param("vehicle", vehicleId).param("mission", missionId)
                .param("status", status).param("text", text).param("now", ts(Sql.now()))
                .param("request", request == null ? null : request.name()).param("control", control)
                .query(Long.class).single();
        events.publishEvent(new RadioMessageCreated(userId, id));
    }

    public Optional<RadioMessage> find(long id) {
        return db.sql(SELECT + "WHERE r.id = :id").param("id", id).query(RadioService::map).optional();
    }

    /** Die neuesten Meldungen und alle offenen Sprechwünsche. */
    public List<RadioMessage> latest(long userId) {
        return db.sql(SELECT + """
                        WHERE NOT r.handled AND r.id IN (
                            (SELECT id FROM radio_messages WHERE user_id = :user AND NOT handled
                             ORDER BY id DESC LIMIT 50)
                            UNION (SELECT id FROM radio_messages
                                   WHERE user_id = :user AND status = 5 AND NOT handled))
                        ORDER BY r.id DESC""").param("user", userId)
                .query(RadioService::map).list();
    }

    /** Verbundsfunk: die neuesten Meldungen der anderen Mitglieder, dazu ihre offenen Sprechwünsche, wenn der Spieler sie beantworten darf. */
    public List<RadioMessage> latestOfComrades(long userId) {
        return db.sql(SELECT + """
                        WHERE r.id IN (
                            SELECT x.id FROM alliance_members me
                                JOIN alliance_members o ON o.alliance_id = me.alliance_id AND o.user_id <> me.user_id
                                CROSS JOIN LATERAL (SELECT id FROM radio_messages
                                    WHERE user_id = o.user_id AND NOT handled ORDER BY id DESC LIMIT 50) x
                            WHERE me.user_id = :user ORDER BY x.id DESC LIMIT 50)
                            OR r.id IN (SELECT q.id FROM alliance_members me JOIN alliance_ranks k ON k.id = me.rank_id
                                JOIN alliance_members o ON o.alliance_id = me.alliance_id AND o.user_id <> me.user_id
                                JOIN radio_messages q ON q.user_id = o.user_id AND q.status = 5 AND NOT q.handled
                            WHERE me.user_id = :user AND (k.kind = 'LEADER' OR 'RADIO' = ANY (k.rights)) ORDER BY q.id DESC LIMIT 100)
                        ORDER BY r.id DESC""").param("user", userId)
                .query(RadioService::map).list();
    }

    /** Mitglieder im Verbund des Spielers, die den Verbundsfunk eingeschaltet haben. */
    public List<Long> comradeListeners(long userId) {
        return db.sql("SELECT o.user_id FROM alliance_members me JOIN alliance_members o "
                        + "ON o.alliance_id = me.alliance_id AND o.user_id <> me.user_id "
                        + "JOIN users u ON u.id = o.user_id WHERE me.user_id = :user "
                        + "AND coalesce((u.settings_json->>'allianceRadio')::boolean, true)")
                .param("user", userId).query(Long.class).list();
    }

    /** Sprechwunsch erledigt. Die Meldung verschwindet aus dem Funk. */
    public void markHandled(long vehicleId) {
        db.sql("UPDATE radio_messages SET handled = true WHERE vehicle_id = :vehicle AND status = 5 AND NOT handled "
                        + "RETURNING user_id, id").param("vehicle", vehicleId)
                .query((rs, i) -> new RadioMessageCreated(rs.getLong(1), rs.getLong(2))).list()
                .forEach(events::publishEvent);
    }

    /** Nimmt eine angekündigte Lagemeldung entgegen. @return leer, wenn sie schon erledigt ist oder es sie nicht gibt */
    public Optional<RadioMessage> takeRequest(long userId, long messageId) {
        boolean open = db.sql("UPDATE radio_messages SET handled = true WHERE id = :id AND user_id = :user "
                        + "AND request IS NOT NULL AND NOT handled").param("id", messageId).param("user", userId)
                .update() == 1;
        if (open) {
            events.publishEvent(new RadioMessageCreated(userId, messageId));
        }
        return open ? find(messageId) : Optional.empty();
    }

    /** Zeitpunkte der bisherigen Lagemeldungen dieses Spielers aus dem Einsatz, die neueste zuerst. */
    public List<RadioMessage> requests(long userId, long missionId) {
        return db.sql(SELECT + "WHERE r.mission_id = :mission AND r.user_id = :user AND r.request IS NOT NULL "
                        + "ORDER BY r.id DESC").param("mission", missionId).param("user", userId)
                .query(RadioService::map).list();
    }

    /** Verlässt das Fahrzeug die Einsatzstelle oder wird sein Patient transportbereit, verfällt die Lagemeldung. */
    @EventListener
    void dropOutdatedRequests(VehicleChanged event) {
        db.sql("UPDATE radio_messages r SET handled = true FROM vehicles v WHERE r.vehicle_id = :vehicle "
                        + "AND r.status = 5 AND NOT r.handled AND r.request IS NOT NULL AND v.id = r.vehicle_id "
                        + "AND (v.status <> 4 OR v.current_mission_id IS DISTINCT FROM r.mission_id) "
                        + "RETURNING r.user_id, r.id").param("vehicle", event.vehicleId())
                .query((rs, i) -> new RadioMessageCreated(rs.getLong(1), rs.getLong(2))).list()
                .forEach(events::publishEvent);
    }

    @Scheduled(fixedDelay = 3_600_000, initialDelay = 60_000)
    void deleteOld() {
        db.sql("DELETE FROM radio_messages WHERE created_at < :limit AND (status <> 5 OR handled)")
                .param("limit", ts(Instant.now().minus(Duration.ofDays(1)))).update();
    }

    private static RadioMessage map(ResultSet rs, int row) throws SQLException {
        return new RadioMessage(rs.getLong(1), rs.getLong(2), Sql.nullableLong(rs, "mission_id"), rs.getInt(4),
                rs.getString(5), Sql.instant(rs, "created_at"), rs.getBoolean("handled"),
                rs.getLong("user_id"), rs.getString("callsign"),
                rs.getString("request") == null ? null : Request.valueOf(rs.getString("request")), rs.getBoolean("control"));
    }
}
