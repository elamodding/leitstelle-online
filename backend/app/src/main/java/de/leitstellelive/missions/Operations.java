package de.leitstellelive.missions;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog.PersonGroup;
import de.leitstellelive.content.Organization;
import de.leitstellelive.content.WeatherService;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.MissionUpdated;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.LocationFinder.Location;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.missions.MissionRepository.State;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.vehicles.VehicleRepository;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Einsätze, die der Spieler selbst ansetzt: Kontrollstellen, die ab und zu etwas finden, und Übungen. */
@Component
public class Operations implements JobHandler {

    static final String CHECKPOINT = "CHECKPOINT";
    static final String EXERCISE = "EXERCISE";
    /** Probelauf eines selbst gebauten Einsatzes, wie ein Testeinsatz des Teams ohne Vergütung. */
    static final String TRIAL = "TEST";
    private static final String FIND_JOB = "checkpoint.find";
    private static final int FIND_STEP_SECONDS = 60;
    private static final double RADIUS = 6000;
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final int MIN_MINUTES = 30;
    private static final int MAX_EXERCISE_SECONDS = 1800;
    /** Orte, an denen man jemanden anhält. */
    private static final List<String> ROADSIDE = List.of("ROAD", "MOTORWAY", "REST_AREA", "PARKING", "BORDER");

    /** Wer eine Kontrollstelle einrichtet und welche Fahrzeuge mithelfen. */
    enum Guard {
        POLICE("police", "FUSTW", "Verkehrskontrolle", "Die Landespolizei hält an dieser Stelle Fahrzeuge an und prüft Papiere, Ladung und Fahrtüchtigkeit."),
        FEDERAL("federal-police", "BPOL", "Kontrollstelle der Bundespolizei", "Die Bundespolizei kontrolliert Reisende und Fahrzeuge im Grenzraum."),
        CUSTOMS("customs", "ZOLL", "Kontrollstelle des Zolls", "Der Zoll zieht Fahrzeuge aus dem Verkehr und sieht nach unversteuerter Ware."),
        FREIGHT("police", "BALM", "Güterverkehrskontrolle", "Lkw werden herausgewinkt: Lenkzeiten, Gewicht und Ladungssicherung stehen auf dem Prüfstand.");

        final String org;
        private final String role;
        private final String keyword;
        private final String description;

        Guard(String org, String role, String keyword, String description) {
            this.org = org;
            this.role = role;
            this.keyword = keyword;
            this.description = description;
        }
    }

    private final JdbcClient db;
    private final BuildingService buildings;
    private final Catalog catalog;
    private final GameSettings settings;
    private final Json json;
    private final MissionService service;
    private final MissionRepository missions;
    private final MissionGenerator generator;
    private final LocationFinder locations;
    private final JobService jobs;
    private final TransactionTemplate tx;
    private final VehicleRepository vehicles;
    private final WeatherService weather;
    private final ApplicationEventPublisher events;

    Operations(JdbcClient db, BuildingService buildings, Catalog catalog, GameSettings settings, Json json, MissionService service,
               MissionRepository missions, MissionGenerator generator, LocationFinder locations, JobService jobs, TransactionTemplate tx,
               VehicleRepository vehicles, WeatherService weather, ApplicationEventPublisher events) {
        this.vehicles = vehicles;
        this.weather = weather;
        this.db = db;
        this.buildings = buildings;
        this.catalog = catalog;
        this.settings = settings;
        this.json = json;
        this.service = service;
        this.missions = missions;
        this.generator = generator;
        this.locations = locations;
        this.jobs = jobs;
        this.tx = tx;
        this.events = events;
    }

    /**
     * @param vehicles so viele Fahrzeuge braucht die Stelle, mehr verkürzen sie nicht
     * @return Nummer des Einsatzes, dorthin alarmiert der Spieler wie gewohnt
     */
    public long checkpoint(long userId, long buildingId, Guard guard, int vehicles, int minutes) {
        requireFeature("feature.checkpoints");
        int longest = (int) settings.getLong("checkpoint.maxMinutes");
        if (minutes < MIN_MINUTES || minutes > longest) {
            throw ApiException.badRequest("Eine Kontrollstelle steht zwischen " + MIN_MINUTES + " und " + longest + " Minuten.");
        }
        if (Organization.of(guard.org).optional() && !settings.getBoolean(Organization.SETTING + guard.org)) {
            throw ApiException.conflict("Diese Organisation ist zurzeit abgeschaltet.");
        }
        Building station = station(userId, buildingId);
        if (this.vehicles.ofUser(userId).stream().noneMatch(v -> catalog.vehicleType(v.typeId()).hasRole(guard.role))) {
            throw ApiException.conflict("Dafür hast du kein passendes Fahrzeug.");
        }
        // Schon vor der Ortssuche, sonst ließe sie sich beliebig oft auslösen.
        requireFreeCheckpoint(userId);
        Location place = place(station, List.of("ROAD", "REST_AREA", "MOTORWAY"));
        ArrayNode needs = JsonNodeFactory.instance.arrayNode();
        needs.addObject().put("type", "vehicle").put("role", guard.role).put("count", vehicles);
        long credits = Math.round(minutes * vehicles * settings.getDouble("checkpoint.creditsPerMinute"));
        MissionTemplate template = new MissionTemplate(0, "checkpoint", guard.keyword, guard.description, guard.org, json.write(needs),
                minutes * 60, credits, JsonNodeFactory.instance.objectNode(), List.of("ROAD"), 0, List.of(), List.of(), PersonGroup.NONE, PersonGroup.NONE, null);
        return tx.execute(status -> {
            hold(userId);
            requireFreeCheckpoint(userId);
            long id = service.create(userId, template, place.position(), place.address());
            missions.markSpecial(id, CHECKPOINT, 0);
            jobs.schedule(FIND_JOB, id, Sql.now().plusSeconds(FIND_STEP_SECONDS));
            return id;
        });
    }

    /** Übt einen Einsatz, den der eigene Fuhrpark schafft. Er bringt keine Credits, dafür Erfahrung. */
    public long exercise(long userId, long buildingId, String templateKey) {
        requireFeature("feature.exercises");
        Building station = station(userId, buildingId);
        MissionTemplate real = generator.possible(userId).stream().filter(t -> t.key().equals(templateKey)).findFirst()
                .orElseThrow(() -> ApiException.badRequest("Üben kannst du nur, was dein Fuhrpark schafft."));
        // Schon vor der Ortssuche, sonst ließe sie sich beliebig oft auslösen.
        requireFreeExercise(userId);
        Location place = place(station, real.locationTypes());
        MissionTemplate template = new MissionTemplate(0, real.key(), "Übung: " + real.keyword(),
                "Angenommene Lage: " + real.description(), real.org(), real.requirementsJson(), Math.min(MAX_EXERCISE_SECONDS, real.durationSeconds()), 0,
                real.unlock(), real.locationTypes(), 0, List.of(), List.of(), PersonGroup.NONE, PersonGroup.NONE, null);
        return tx.execute(status -> {
            hold(userId);
            requireFreeExercise(userId);
            long id = service.create(userId, template, place.position(), place.address());
            missions.markSpecial(id, EXERCISE, 0);
            return id;
        });
    }

    /**
     * Probelauf eines selbst gebauten Einsatzes mit allem, was dazugehört, nur ohne Credits.
     *
     * @param asCall geht als Notruf ein, wenn es ein Meldebild gibt
     */
    long trial(long userId, long buildingId, MissionTemplate template, boolean asCall) {
        Building station = station(userId, buildingId);
        // Schon vor der Ortssuche, sonst ließe sie sich beliebig oft auslösen.
        requireFreeTrial(userId);
        Location place = place(station, template.locationTypes());
        List<MissionTemplate> options = asCall ? EmergencyCalls.options(template, catalog.missionTemplates()) : List.of();
        return tx.execute(status -> {
            hold(userId);
            requireFreeTrial(userId);
            long id = service.create(userId, template, place.position(), place.address(), options);
            missions.markSpecial(id, TRIAL, 0);
            return id;
        });
    }

    private void requireFreeCheckpoint(long userId) {
        requireBelow("SELECT count(*) FROM missions WHERE user_id = :user AND special = 'CHECKPOINT' AND state = 'OPEN'", userId,
                settings.getLong("checkpoint.maxOpen"), "Mehr Kontrollstellen zugleich gehen nicht. Beende zuerst eine.");
    }

    private void requireFreeExercise(long userId) {
        requireBelow("SELECT count(*) FROM missions WHERE user_id = :user AND special = 'EXERCISE' AND state <> 'EXPIRED' AND created_at >= :since",
                userId, settings.getLong("exercise.perDay"), "Für heute sind genug Übungen angesetzt. Morgen geht es weiter.");
    }

    private void requireFreeTrial(long userId) {
        requireBelow("SELECT count(*) FROM missions WHERE user_id = :user AND special = 'TEST' AND created_at >= :since", userId,
                settings.getLong("ownMissions.testsPerDay"), "Für heute sind genug Probeläufe gestartet. Morgen geht es weiter.");
    }

    long trialsLeft(long userId) {
        return Math.max(0, settings.getLong("ownMissions.testsPerDay") - db.sql("SELECT count(*) FROM missions WHERE user_id = :user AND special = 'TEST' AND created_at >= :since")
                .param("user", userId).param("since", today()).query(Long.class).single());
    }

    /** Beendet eine eigene Kontrollstelle, eine Übung oder einen Probelauf. Für eine angefangene Kontrolle gibt es den Anteil der gestandenen Zeit. */
    @Transactional
    public void end(long userId, long missionId) {
        Mission mission = missions.lock(missionId).filter(m -> m.userId() == userId && m.state() == State.OPEN && isOwn(m))
                .orElseThrow(() -> ApiException.notFound("Diesen Einsatz gibt es nicht mehr."));
        Instant now = Sql.now();
        double share = Math.max(0, 1 - mission.remainingAt(now) / (1000.0 * mission.durationSeconds()));
        if (share == 0 || mission.unpaid()) {
            service.abort(mission, now);
            return;
        }
        db.sql("UPDATE missions SET credits = round(credits * :share) WHERE id = :id").param("share", share).param("id", missionId).update();
        service.complete(missions.lock(missionId).orElseThrow(), now);
    }

    /**
     * Beendet einen offenen Einsatz nach einem Update. Vergütet wird die geleistete Arbeit, Kontrollstellen wie beim Beenden
     * durch den Spieler nach der gestandenen Zeit.
     */
    @Transactional
    public void wrapUp(long missionId) {
        Mission mission = missions.lock(missionId).filter(m -> m.state() == State.OPEN).orElse(null);
        if (mission == null) {
            return;
        }
        if (isOwn(mission)) {
            end(mission.userId(), missionId);
        } else {
            service.wrapUp(mission, Sql.now());
        }
    }

    static boolean isOwn(Mission mission) {
        return CHECKPOINT.equals(mission.special()) || mission.unpaid();
    }

    @Override
    public String type() {
        return FIND_JOB;
    }

    /** Würfelt jede Minute, ob die Kontrolle etwas findet, solange genug Fahrzeuge dastehen. */
    @Override
    public Instant run(long missionId) {
        Mission mission = missions.find(missionId).filter(m -> m.state() == State.OPEN).orElse(null);
        if (mission == null) {
            return null;
        }
        double average = settings.getDouble("checkpoint.findMinutes");
        if (mission.workEndsAt() != null && average > 0 && ThreadLocalRandom.current().nextDouble() < 1 / average) {
            tx.executeWithoutResult(status -> find(mission.userId(), mission.org(), mission.position(), mission.address(), "Bei der Kontrolle aufgefallen.").ifPresent(found -> {
                missions.addReport(missionId, null, "Die Kontrolle hat etwas entdeckt.", Sql.now());
                missions.touch(missionId);
                events.publishEvent(new MissionUpdated(mission.userId(), missionId));
            }));
        }
        return Sql.now().plusSeconds(FIND_STEP_SECONDS);
    }

    /** Kleiner Einsatz dieser Organisation genau dort, sofern der Spieler einen schaffen kann und noch Platz in der Liste hat. */
    @Transactional
    public Optional<Long> find(long userId, String org, LatLon position, String address, String note) {
        List<Building> stations = generator.generating(userId);
        long room = generator.room(userId, stations);
        List<MissionTemplate> small = room <= 0 ? List.of() : generator.possible(userId).stream().filter(t -> t.org().equals(org) && t.procedure() == null
                && t.credits() <= settings.getLong("checkpoint.findMaxCredits") && t.locationTypes().stream().anyMatch(ROADSIDE::contains) && weather.suits(t, position, Sql.now())).toList();
        Building station = stations.stream().filter(b -> catalog.buildingType(b.typeId()).org().equals(org))
                .min(Comparator.comparingDouble(b -> LocationFinder.distance(b.position(), position))).orElse(null);
        if (small.isEmpty() || station == null) {
            return Optional.empty();
        }
        MissionTemplate template = small.get(ThreadLocalRandom.current().nextInt(small.size()));
        long id = service.createAt(station.id(), userId, template, position, address, List.of());
        missions.addReport(id, null, note, Sql.now());
        return Optional.of(id);
    }

    private Building station(long userId, long buildingId) {
        return buildings.usableBy(userId).stream().filter(b -> b.id() == buildingId && b.userId() == userId && b.slots() > 0).findFirst()
                .orElseThrow(() -> ApiException.notFound("Diese Wache gibt es nicht oder sie ist noch nicht fertig."));
    }

    private Location place(Building station, List<String> types) {
        return locations.find(station.position(), RADIUS, 0, types, true)
                .orElseThrow(() -> ApiException.conflict("In der Nähe dieser Wache fand sich kein geeigneter Ort. Versuch es noch einmal."));
    }

    private void requireFeature(String key) {
        if (!settings.getBoolean(key)) {
            throw ApiException.conflict("Diese Funktion ist zurzeit abgeschaltet.");
        }
    }

    private static Object today() {
        return Sql.ts(LocalDate.now(ZONE).atStartOfDay(ZONE).toInstant());
    }

    private void hold(long userId) {
        db.sql("SELECT id FROM users WHERE id = :user FOR UPDATE").param("user", userId).query(Long.class).single();
    }

    private void requireBelow(String count, long userId, long limit, String message) {
        var query = db.sql(count).param("user", userId);
        if (count.contains(":since")) {
            query = query.param("since", today());
        }
        if (query.query(Long.class).single() >= limit) {
            throw ApiException.conflict(message);
        }
    }
}
