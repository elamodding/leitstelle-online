package de.leitstellelive.missions;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.core.GameEvents.BuildingChanged;
import de.leitstellelive.core.GameEvents.SettingsChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.vehicles.VehicleRepository;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Erzeugt Einsätze. Pro aktivem Spieler gibt es genau einen geplanten Job. Er endet, wenn der Spieler
 * inaktiv wird oder pausiert, und wird bei Aktivität neu angelegt.
 */
@Component
public class MissionGenerator implements JobHandler {

    static final String JOB = "mission.generate";
    private static final long FIRST_MISSION_SECONDS = 15;

    private record Player(int speed, Instant lastSeen) {
    }

    private final JdbcClient db;
    private final BuildingService buildings;
    private final VehicleRepository vehicles;
    private final MissionRepository missions;
    private final MissionService missionService;
    private final LocationFinder locations;
    private final Catalog catalog;
    private final GameSettings settings;
    private final JobService jobs;

    MissionGenerator(JdbcClient db, BuildingService buildings, VehicleRepository vehicles, MissionRepository missions,
                     MissionService missionService, LocationFinder locations, Catalog catalog, GameSettings settings,
                     JobService jobs) {
        this.db = db;
        this.buildings = buildings;
        this.vehicles = vehicles;
        this.missions = missions;
        this.missionService = missionService;
        this.locations = locations;
        this.catalog = catalog;
        this.settings = settings;
        this.jobs = jobs;
    }

    /** Stellt sicher, dass für einen aktiven Spieler Einsätze entstehen. */
    public void ensureRunning(long userId) {
        jobs.scheduleUnique(JOB, userId, earliest(userId));
    }

    @EventListener
    void onBuilding(BuildingChanged event) {
        ensureRunning(event.userId());
    }

    @EventListener
    void onSettings(SettingsChanged event) {
        ensureRunning(event.userId());
        jobs.pullForward(JOB, event.userId(), earliest(event.userId()));
    }

    /**
     * Kurz nach jetzt, aber nie vor Ablauf des regulären Abstands seit dem letzten Lauf. Sonst ließe sich die
     * Einsatzrate durch Pausieren und Tempowechsel erhöhen.
     */
    private Instant earliest(long userId) {
        Instant soon = Sql.now().plusSeconds(FIRST_MISSION_SECONDS);
        return db.sql("SELECT game_speed, last_generated_at FROM users WHERE id = :id AND last_generated_at IS NOT NULL")
                .param("id", userId)
                .query((rs, i) -> Sql.instant(rs, "last_generated_at").plusMillis(Math.round(
                        1000 * settings.getDouble("missions.intervalSeconds") / Math.max(1, rs.getInt(1)))))
                .optional().filter(regular -> regular.isAfter(soon)).orElse(soon);
    }

    /** Höchstzahl gleichzeitiger eigener Einsätze. */
    public long maxMissions(int buildingCount) {
        return buildingCount == 0 ? 0
                : settings.getLong("missions.maxBase") + settings.getLong("missions.maxPerBuilding") * buildingCount;
    }

    @Override
    public String type() {
        return JOB;
    }

    @Override
    public Instant run(long userId) {
        Player player = db.sql("SELECT game_speed, last_seen FROM users WHERE id = :id").param("id", userId)
                .query((rs, i) -> new Player(rs.getInt(1), Sql.instant(rs, "last_seen"))).optional().orElse(null);
        Instant activeSince = Sql.now().minusSeconds(60 * settings.getLong("missions.activeMinutes"));
        List<Building> own = buildings.ofUser(userId);
        if (player == null || player.speed == 0 || player.lastSeen.isBefore(activeSince) || own.isEmpty()) {
            return null;
        }
        if (missions.countOpen(userId) < maxMissions(own.size())) {
            generate(userId, own);
        }
        db.sql("UPDATE users SET last_generated_at = :now WHERE id = :id")
                .param("now", Sql.ts(Sql.now())).param("id", userId).update();
        double seconds = settings.getDouble("missions.intervalSeconds") / player.speed
                * ThreadLocalRandom.current().nextDouble(0.7, 1.3);
        return Sql.now().plusMillis(Math.max(1000, Math.round(seconds * 1000)));
    }

    private void generate(long userId, List<Building> own) {
        Map<String, Integer> counts = new HashMap<>();
        own.forEach(b -> counts.merge(catalog.buildingType(b.typeId()).key(), 1, Integer::sum));
        MissionTemplate template = pick(counts, vehicles.ofUser(userId).size());
        if (template == null) {
            return;
        }
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Building station = own.get(random.nextInt(own.size()));
        String locationType = template.locationTypes().get(random.nextInt(template.locationTypes().size()));
        locations.find(station.position(), settings.getDouble("missions.radiusMeters"), locationType)
                .ifPresent(l -> missionService.create(userId, template, l.position(), l.address()));
    }

    private MissionTemplate pick(Map<String, Integer> buildingCounts, int vehicleCount) {
        List<MissionTemplate> unlocked = catalog.missionTemplates().stream()
                .filter(t -> isUnlocked(t.unlock(), buildingCounts, vehicleCount)).toList();
        int total = unlocked.stream().mapToInt(MissionTemplate::weight).sum();
        if (total <= 0) {
            return null;
        }
        int ticket = ThreadLocalRandom.current().nextInt(total);
        for (MissionTemplate template : unlocked) {
            ticket -= template.weight();
            if (ticket < 0) {
                return template;
            }
        }
        return null;
    }

    static boolean isUnlocked(JsonNode unlock, Map<String, Integer> buildingCounts, int vehicleCount) {
        if (vehicleCount < unlock.path("vehicles").asInt(0)) {
            return false;
        }
        var required = unlock.path("buildings").fields();
        while (required.hasNext()) {
            var entry = required.next();
            if (buildingCounts.getOrDefault(entry.getKey(), 0) < entry.getValue().asInt()) {
                return false;
            }
        }
        return true;
    }
}
