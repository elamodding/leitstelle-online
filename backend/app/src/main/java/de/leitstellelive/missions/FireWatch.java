package de.leitstellelive.missions;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog.PersonGroup;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Nach einem größeren Brand bleibt auf Wunsch ein Löschfahrzeug als Brandwache vor Ort. Ohne sie steht später manchmal eine Nachschau an,
 * siehe {@link FireChecks}. Wie oft und wie lange, bestimmt das Team.
 */
@Component
class FireWatch {

    /** Ob an diesem Einsatz danach eine Brandwache bleibt. */
    enum Choice {
        /** Wie in den Einstellungen des Spielers. */
        DEFAULT, ON, OFF
    }

    static final String FEATURE = "feature.fireWatch";
    static final String CHECK_JOB = "fire.check";
    static final String FLARE_JOB = "fire.flare";
    private static final String PUMPER = "LF";

    private final JdbcClient db;
    private final Catalog catalog;
    private final GameSettings settings;
    private final JobService jobs;
    private final Json json;

    FireWatch(JdbcClient db, Catalog catalog, GameSettings settings, JobService jobs, Json json) {
        this.db = db;
        this.catalog = catalog;
        this.settings = settings;
        this.jobs = jobs;
        this.json = json;
    }

    /** Nur eigene größere Brände. Um Großlagen und Übungen kümmert sich danach niemand mehr. */
    boolean applies(Mission mission) {
        return settings.getBoolean(FEATURE) && !mission.major() && !mission.global() && !mission.unpaid() && !mission.isUnclear()
                && mission.durationSeconds() >= settings.getLong("watch.minSeconds") && Restocking.isFire(mission);
    }

    /** @return {@code null}, wenn es hier keine Brandwache gibt */
    Choice choice(Mission mission) {
        return !applies(mission) ? null : mission.fireWatch() == null ? Choice.DEFAULT : mission.fireWatch() ? Choice.ON : Choice.OFF;
    }

    /** Das kleinste eigene Löschfahrzeug vor Ort, auf das kein Folgeeinsatz wartet. Der Brand ist aus. */
    Optional<Vehicle> guard(Mission mission, Collection<Vehicle> there) {
        if (!applies(mission) || !(mission.fireWatch() == null ? wanted(mission.userId()) : mission.fireWatch())) {
            return Optional.empty();
        }
        return there.stream().filter(v -> v.userId() == mission.userId() && v.status() == 4 && v.nextMissionIds().isEmpty() && type(v).hasRole(PUMPER))
                .min(Comparator.comparingInt((Vehicle v) -> type(v).maxCrew()).thenComparing(Vehicle::id));
    }

    private VehicleType type(Vehicle vehicle) {
        return catalog.typeOf(vehicle);
    }

    private boolean wanted(long userId) {
        return db.sql("SELECT coalesce((settings_json ->> 'fireWatch')::boolean, false) FROM users WHERE id = :id").param("id", userId)
                .query(Boolean.class).optional().orElse(false);
    }

    /** Ohne Brandwache muss manchmal später noch jemand nachsehen. */
    void later(Mission mission, Instant now) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        if (applies(mission) && mission.begun() && random.nextDouble(100) < settings.getDouble("watch.checkPercent")) {
            long shortest = settings.getLong("watch.checkMinMinutes");
            long longest = Math.max(shortest, settings.getLong("watch.checkMaxMinutes"));
            jobs.scheduleUnique(CHECK_JOB, mission.id(), now.plusSeconds(random.nextLong(60 * shortest, 60 * longest + 1)));
        }
    }

    MissionTemplate watch() {
        long minutes = settings.getLong("watch.minutes");
        return template("fire-watch", "Brandwache", "Das Feuer ist aus. Ein Löschfahrzeug bleibt vor Ort und achtet darauf, dass nichts wieder aufflammt.",
                1, 60 * minutes, minutes * settings.getLong("watch.creditsPerMinute"));
    }

    MissionTemplate check() {
        return template("fire-check", "Nachschau", "Hier hat es vorhin gebrannt. Die Besatzung sucht mit der Wärmebildkamera nach versteckten Glutnestern.",
                1, settings.getLong("watch.checkSeconds"), settings.getLong("watch.checkCredits"));
    }

    /** @param vehicles so viele Löschfahrzeuge sind nötig */
    MissionTemplate flare(int vehicles) {
        return template("fire-flare", "Feuer flammt wieder auf", "Ein Glutnest hat sich unbemerkt ausgebreitet. An der alten Brandstelle brennt es erneut.",
                vehicles, settings.getLong("watch.flareSeconds"), settings.getLong("watch.flareCredits"));
    }

    private MissionTemplate template(String key, String keyword, String description, int vehicles, long seconds, long credits) {
        return new MissionTemplate(0, key, keyword, description, "fire", json.write(List.of(Map.of("type", "vehicle", "role", PUMPER, "count", vehicles))),
                (int) Math.max(1, seconds), credits, JsonNodeFactory.instance.objectNode(), List.of(), 0, List.of(), List.of(), PersonGroup.NONE, PersonGroup.NONE, null);
    }

    /** Die Besatzung hat Glutnester gefunden. Der Einsatz endet nicht, sondern wächst gleich. */
    void flareUp(long missionId, Instant now) {
        jobs.replaceUnique(FLARE_JOB, missionId, now);
    }
}
