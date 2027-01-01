package de.leitstellelive.missions;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog.PersonGroup;
import de.leitstellelive.content.Catalog.Reinforcement;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.missions.LocationFinder.Location;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.missions.MissionRepository.State;
import de.leitstellelive.missions.RequirementRule.Unit;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.geo.PlayArea;
import de.leitstellelive.routing.LatLon;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Globale Großschadenslagen: Alle Spieler arbeiten unabhängig vom Verbund am selben Einsatz. Das Team startet sie über
 * {@link Deployments}, auf Wunsch beginnt auch von selbst eine, sobald genug Spieler aktiv sind.
 */
@Service
public class GlobalMissions {

    public static final int MAX_SCALE = 50;
    /** Größer wird eine Lage nicht von selbst, das Team darf mehr. */
    private static final int MAX_AUTO_SCALE = 20;
    private static final int MAX_PERSONS = 100;
    /** Schlüssel der Sperre, unter der die Zahl laufender Lagen geprüft wird. */
    private static final long LOCK = 7_346_201;
    /** Rahmen um Deutschland für ausgeloste Orte. */
    private static final double SOUTH = 47.2;
    private static final double NORTH = 55.1;
    private static final double WEST = 5.8;
    private static final double EAST = 15.1;
    private static final int SPOTS = 6;
    private static final int TRIES = 400;
    /** Zu so vielen vorherigen Lagen bleibt mindestens dieser Abstand in Metern. */
    private static final int RECENT = 3;
    private static final double APART = 150_000;
    /** Umkreis in Metern, in dem bei einem ausgelosten Punkt ein passender Ort gesucht wird. */
    private static final double SPOT_RADIUS = 10_000;
    /** So weit neben seinem Punkt kann ein seltener Ort liegen. */
    private static final double MOST_ASIDE = 25_000;
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Logger LOG = LoggerFactory.getLogger(GlobalMissions.class);

    private final JdbcClient db;
    private final MissionService service;
    private final MissionRepository missions;
    private final VehicleRepository vehicles;
    private final BuildingService buildings;
    private final RequirementRules rules;
    private final LocationFinder locations;
    private final PlayArea area;
    private final Catalog catalog;
    private final GameSettings settings;
    private final Json json;
    private final TransactionTemplate tx;

    GlobalMissions(JdbcClient db, MissionService service, MissionRepository missions, VehicleRepository vehicles,
                   BuildingService buildings, RequirementRules rules, LocationFinder locations, PlayArea area, Catalog catalog,
                   GameSettings settings, Json json, TransactionTemplate tx) {
        this.db = db;
        this.service = service;
        this.missions = missions;
        this.vehicles = vehicles;
        this.buildings = buildings;
        this.rules = rules;
        this.locations = locations;
        this.area = area;
        this.catalog = catalog;
        this.settings = settings;
        this.json = json;
        this.tx = tx;
    }

    /** Vorlage mit den Anforderungen, der Vergütung und den Patienten mal {@code factor}, ohne Gefangene. */
    static MissionTemplate scaled(MissionTemplate t, int factor) {
        if (factor == 1) {
            return t;
        }
        PersonGroup p = t.patients();
        PersonGroup patients = new PersonGroup(Math.min(MAX_PERSONS, p.min() * factor), Math.min(MAX_PERSONS, p.max() * factor),
                p.probability(), p.role(), p.departments(), p.doctorProbability(), p.transportProbability(),
                p.treatmentSeconds());
        return t.resized(scaled(parse(t.requirementsJson()), factor).toString(), t.credits() * factor,
                t.escalations(), t.reinforcements().stream()
                        .map(r -> new Reinforcement(r.probability(), r.text(), scaled(r.requirements(), factor),
                                r.credits() * factor)).toList(), patients, PersonGroup.NONE);
    }

    private static JsonNode parse(String text) {
        try {
            return MAPPER.readTree(text);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static JsonNode scaled(JsonNode requirements, int factor) {
        JsonNode result = requirements;
        for (int i = 1; i < factor; i++) {
            result = MissionDevelopment.merge(result, requirements);
        }
        return result;
    }

    /** Spieler mit Fahrzeugen, die gerade im Spiel sind. */
    private List<Long> active() {
        return db.sql("SELECT u.id FROM users u WHERE NOT u.social AND u.last_seen >= :since AND EXISTS (SELECT 1 FROM vehicles v "
                        + "WHERE v.user_id = u.id) ORDER BY u.id")
                .param("since", Sql.ts(Sql.now().minusSeconds(60 * settings.getLong("missions.activeMinutes"))))
                .query(Long.class).list();
    }

    /** Umfang, der zur Zahl der gerade aktiven Spieler passt. */
    public int suggestedScale() {
        return scaleFor(active().size());
    }

    private int scaleFor(int players) {
        double steps = Math.ceil(players / settings.getDouble("global.playersPerStep"));
        return (int) Math.max(1, Math.min(MAX_AUTO_SCALE, steps));
    }

    /** @throws ApiException wenn globale Lagen aus sind oder schon genug laufen */
    void requireFree() {
        requireEnabled();
        if (isFull()) {
            throw ApiException.conflict("Es läuft schon eine globale Großschadenslage.");
        }
    }

    void requireEnabled() {
        if (!settings.getBoolean("feature.globalMissions")) {
            throw ApiException.conflict("Globale Großschadenslagen sind abgeschaltet.");
        }
    }

    boolean isFull() {
        return missions.countOpenGlobals() >= settings.getLong("global.max");
    }

    /** Legt die Lage an, nachdem unter einer Sperre feststeht, dass noch eine Platz hat. */
    @Transactional(propagation = Propagation.MANDATORY)
    public long create(long userId, int scale, MissionTemplate template, Location location) {
        db.sql("SELECT pg_advisory_xact_lock(:key)").param("key", LOCK).query((rs, i) -> 0).single();
        requireFree();
        db.sql("INSERT INTO global_missions_state (last_started) VALUES (:now) "
                + "ON CONFLICT (only_row) DO UPDATE SET last_started = excluded.last_started").param("now", Sql.ts(Sql.now())).update();
        return service.createGlobal(userId, scale, template, location.position(), location.address());
    }

    @Scheduled(fixedDelay = 300_000, initialDelay = 180_000)
    void tick() {
        try {
            autoStart().ifPresent(id -> LOG.info("Globale Großschadenslage {} gestartet", id));
        } catch (ApiException e) {
            LOG.debug("Keine globale Großschadenslage: {}", e.getMessage());
        } catch (RuntimeException e) {
            LOG.warn("Globale Großschadenslage nicht gestartet", e);
        }
    }

    /**
     * Startet eine Lage, wenn genug Zeit vergangen ist und genug Spieler aktiv sind. Sie liegt irgendwo in Deutschland
     * oder auf Wunsch nahe der Wache eines aktiven Spielers und verlangt nur, was die Fahrzeuge der aktiven Spieler
     * zusammen hergeben.
     */
    Optional<Long> autoStart() {
        Instant due = Sql.now().minusSeconds(3600 * settings.getLong("global.intervalHours"));
        if (!settings.getBoolean("global.auto") || missions.lastGlobal().filter(due::isBefore).isPresent()) {
            return Optional.empty();
        }
        if (planned()) {
            return Optional.empty();
        }
        requireFree();
        List<Long> players = active();
        Long starter = successor(db, 0).orElse(null);
        if (players.size() < settings.getLong("global.minPlayers") || starter == null) {
            return Optional.empty();
        }
        List<Unit> units = service.dependable(vehicles.ofActive(
                Sql.now().minusSeconds(60 * settings.getLong("missions.activeMinutes"))));
        List<MissionTemplate> templates = new ArrayList<>(catalog.majorTemplates());
        Collections.shuffle(templates);
        List<LatLon> spots = settings.getBoolean("global.everywhere") ? spots(players) : List.of();
        for (int scale = scaleFor(players.size()); scale > 0; scale--) {
            for (MissionTemplate template : templates) {
                if (!rules.covers(json.read(scaled(template, scale).requirementsJson(), JsonNode.class), units)
                        || !rules.covers(PersonCare.careNeeds(template), units)) {
                    continue;
                }
                Location location = (template.site() != null ? bound(players, template) : somewhere(spots, template).or(() -> near(players, template))).orElse(null);
                if (location != null) {
                    int chosen = scale;
                    return Optional.ofNullable(tx.execute(status -> create(starter, chosen, template, location)));
                }
            }
        }
        return Optional.empty();
    }

    /** Hat das Team bald selbst eine Lage geplant? Eine automatische würde sie womöglich verhindern. */
    private boolean planned() {
        return db.sql("SELECT EXISTS (SELECT 1 FROM deployments WHERE state = 'PLANNED' "
                        + "AND request_json ->> 'audience' = 'GLOBAL' AND run_at <= :until)")
                .param("until", Sql.ts(Sql.now().plusSeconds(3600 * settings.getLong("global.expireHours"))))
                .query(Boolean.class).single();
    }

    /**
     * Zufällige Punkte, gleichmäßig über die Landesfläche verteilt. Wo die Spieler wohnen, spielt keine Rolle, sonst läge
     * fast jede Lage dort, wo die meisten sind. Zu den letzten Lagen bleibt Abstand.
     */
    List<LatLon> spots(List<Long> players) {
        List<LatLon> recent = db.sql("SELECT ST_Y(geom::geometry) AS lat, ST_X(geom::geometry) AS lon FROM missions WHERE global "
                + "ORDER BY id DESC LIMIT " + RECENT).query((rs, i) -> new LatLon(rs.getDouble("lat"), rs.getDouble("lon"))).list();
        long km = settings.getLong("global.maxRoadKm");
        // Mit einer Höchstentfernung muss wenigstens eine Wache nahe genug liegen. Der Ort selbst liegt etwas neben dem Punkt.
        double reach = Math.max(km * 1000 / 2.0, km * 1000 - MOST_ASIDE);
        List<LatLon> stations = km == 0 ? List.of() : players.stream().flatMap(id -> buildings.ofUser(id).stream())
                .filter(b -> b.slots() > 0).map(Building::position).toList();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        List<LatLon> result = new ArrayList<>();
        for (int i = 0; i < TRIES && result.size() < SPOTS; i++) {
            LatLon p = new LatLon(random.nextDouble(SOUTH, NORTH), random.nextDouble(WEST, EAST));
            // Von der zweiten Hälfte der Versuche an zählt der Abstand nicht mehr, sonst fände sich in kleinen Gebieten nichts.
            boolean fresh = i > TRIES / 2 || recent.stream().allMatch(r -> LocationFinder.distance(r, p) >= APART);
            if (fresh && area.contains(p) && (km == 0 || stations.stream().anyMatch(s -> LocationFinder.distance(s, p) <= reach))) {
                result.add(p);
            }
        }
        return result;
    }

    /** Ein passender Ort bei einem der ausgelosten Punkte. Liegt einer im Watt oder im Wald, kommt der nächste dran. */
    private Optional<Location> somewhere(List<LatLon> spots, MissionTemplate template) {
        return spots.stream().map(p -> locations.find(p, SPOT_RADIUS, 0, template.locationTypes(), true)).flatMap(Optional::stream).findFirst();
    }

    /** Der feste Ort der Vorlage, solange wenigstens eine Wache nahe genug liegt. */
    private Optional<Location> bound(List<Long> players, MissionTemplate template) {
        long km = settings.getLong("global.maxRoadKm");
        LatLon center = new LatLon(template.site().lat(), template.site().lon());
        boolean reachable = km == 0 || players.stream().flatMap(id -> buildings.ofUser(id).stream())
                .anyMatch(b -> b.slots() > 0 && LocationFinder.distance(b.position(), center) <= km * 1000 / 2.0);
        return reachable ? locations.at(template.site(), template.locationTypes()) : Optional.empty();
    }

    private Optional<Location> near(List<Long> players, MissionTemplate template) {
        List<Building> stations = buildings.ofUser(players.get(ThreadLocalRandom.current().nextInt(players.size()))).stream()
                .filter(b -> b.slots() > 0).toList();
        if (stations.isEmpty()) {
            return Optional.empty();
        }
        return locations.find(stations.get(ThreadLocalRandom.current().nextInt(stations.size())).position(),
                settings.getDouble("missions.radiusMeters"), 0, template.locationTypes(), true);
    }

    /** In wessen Namen eine Lage läuft: der dienstälteste Inhaber, sonst jemand aus der Administration, außer {@code id}. */
    private static Optional<Long> successor(JdbcClient db, long id) {
        return db.sql("SELECT id FROM users WHERE role IN ('OWNER', 'DEPUTY_OWNER', 'HEAD_ADMIN', 'ADMIN') AND id <> :id "
                + "ORDER BY role = 'OWNER' DESC, id LIMIT 1").param("id", id).query(Long.class).optional();
    }

    /**
     * Vor dem Löschen eines Kontos: Seine Fahrzeuge verlassen die laufenden Lagen, und von ihm gestartete gehen an ein
     * anderes Teammitglied über.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void leave(long userId) {
        Instant now = Sql.now();
        for (long id : missions.globalsWith(userId)) {
            Mission mission = missions.lock(id).orElseThrow();
            if (mission.state() == State.OPEN) {
                service.release(id, now, v -> v.userId() == userId);
                service.evaluate(id, now);
            }
        }
        successor(db, userId).ifPresent(heir -> {
            db.sql("UPDATE mission_persons SET user_id = :heir WHERE mission_id IN "
                    + "(SELECT id FROM missions WHERE global AND user_id = :id)").param("heir", heir).param("id", userId).update();
            db.sql("UPDATE missions SET user_id = :heir, version = version + 1 WHERE global AND user_id = :id")
                    .param("heir", heir).param("id", userId).update();
        });
    }
}
