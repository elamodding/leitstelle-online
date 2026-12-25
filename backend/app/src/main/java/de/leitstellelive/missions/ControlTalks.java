package de.leitstellelive.missions;

import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.core.GameEvents.MissionUpdated;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.radio.RadioService;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lagemeldungen an das eigene Leitstellengebäude: Der Spieler liest das ganze Gespräch im Funk mit, vom Anruf über die
 * Wiederholung bis zum „Ende“. Tun muss er dafür nichts. Den übrigen Teil der Sprechwünsche nimmt er weiter selbst an.
 */
@Service
public class ControlTalks implements JobHandler {

    static final String JOB = "radio.talk";

    /** Ein Satz des Gesprächs. @param control spricht die Leitstelle? */
    private record Line(String key, boolean control) {
    }

    private static final List<Line> LINES = List.of(new Line("texts.talk.call", false), new Line("texts.talk.answer", true),
            new Line("texts.talk.report", false), new Line("texts.talk.repeat", true), new Line("texts.talk.confirm", false));
    /** Mit diesem Satz ist die Meldung angekommen. */
    private static final int REPORTED = 2;

    private record Talk(long userId, long vehicleId, Long missionId, int step, String report, String callsign) {
    }

    private final JdbcClient db;
    private final BuildingService buildings;
    private final MissionRepository missions;
    private final RadioService radio;
    private final GameSettings settings;
    private final JobService jobs;
    private final ApplicationEventPublisher events;

    ControlTalks(JdbcClient db, BuildingService buildings, MissionRepository missions, RadioService radio, GameSettings settings,
                 JobService jobs, ApplicationEventPublisher events) {
        this.db = db;
        this.buildings = buildings;
        this.missions = missions;
        this.radio = radio;
        this.settings = settings;
        this.jobs = jobs;
        this.events = events;
    }

    /** Hat der Spieler ein fertiges Leitstellengebäude, das Sprechwünsche annimmt? */
    boolean staffed(long userId) {
        return settings.getBoolean("feature.dispatchCenter") && settings.getDouble("radio.controlShare") > 0
                && buildings.ofUser(userId).stream().anyMatch(b -> b.control() != null && !b.unfinished());
    }

    /** Entscheidet je Sprechwunsch, ob ihn die Leitstelle annimmt. */
    boolean takes(long userId) {
        return ThreadLocalRandom.current().nextDouble() < settings.getDouble("radio.controlShare") && staffed(userId);
    }

    /** So viele Lagemeldungen aus diesem Einsatz gingen schon an die Leitstelle. */
    int count(long userId, long missionId) {
        return db.sql("SELECT count(*) FROM radio_messages WHERE user_id = :user AND mission_id = :mission AND control")
                .param("user", userId).param("mission", missionId).query(Integer.class).single() / 2;
    }

    boolean running(long missionId) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM radio_talks WHERE mission_id = :id)").param("id", missionId).query(Boolean.class).single();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void begin(long userId, long vehicleId, long missionId, String report) {
        long id = db.sql("INSERT INTO radio_talks (user_id, vehicle_id, mission_id, report) VALUES (:user, :vehicle, :mission, :report) RETURNING id")
                .param("user", userId).param("vehicle", vehicleId).param("mission", missionId).param("report", report)
                .query(Long.class).single();
        jobs.schedule(JOB, id, Sql.now());
    }

    @Override
    public String type() {
        return JOB;
    }

    @Override
    @Transactional
    public Instant run(long id) {
        // Reihenfolge der Sperren wie überall: erst der Einsatz.
        db.sql("SELECT mission_id FROM radio_talks WHERE id = :id AND mission_id IS NOT NULL").param("id", id).query(Long.class).optional()
                .ifPresent(missions::lock);
        Talk talk = db.sql("SELECT t.user_id, t.vehicle_id, t.mission_id, t.step, t.report, v.callsign FROM radio_talks t "
                        + "JOIN vehicles v ON v.id = t.vehicle_id WHERE t.id = :id FOR UPDATE OF t").param("id", id)
                .query((rs, i) -> new Talk(rs.getLong(1), rs.getLong(2), Sql.nullableLong(rs, "mission_id"), rs.getInt(4),
                        rs.getString(5), rs.getString(6))).optional().orElse(null);
        if (talk == null) {
            return null;
        }
        Line line = LINES.get(talk.step);
        String text = settings.text(line.key).replace("{rufname}", talk.callsign).replace("{lage}", talk.report);
        radio.talk(talk.userId, talk.vehicleId, talk.missionId, text, line.control);
        if (talk.step == REPORTED && talk.missionId != null) {
            missions.addReport(talk.missionId, null, talk.callsign + ": " + talk.report, Sql.now());
            missions.touch(talk.missionId);
            events.publishEvent(new MissionUpdated(talk.userId, talk.missionId));
        }
        if (talk.step + 1 == LINES.size()) {
            db.sql("DELETE FROM radio_talks WHERE id = :id").param("id", id).update();
            return null;
        }
        db.sql("UPDATE radio_talks SET step = step + 1 WHERE id = :id").param("id", id).update();
        // So lange, wie der Satz etwa zu sprechen ist.
        return Sql.now().plusMillis(2500 + 45L * text.length());
    }
}
