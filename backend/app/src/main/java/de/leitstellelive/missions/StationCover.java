package de.leitstellelive.missions;

import static java.util.stream.Collectors.groupingBy;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.StagingChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.vehicles.StagingAreas;
import de.leitstellelive.vehicles.StagingAreas.Area;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Wachbesetzung: Sind alle Fahrzeuge einer Wache im Einsatz, stellt sich eines aus der Nachbarschaft dort bereit und rückt von dort
 * aus. Dahinter steckt ein eigener Bereitstellungsraum an der leeren Wache. Kommt das erste eigene Fahrzeug zurück, fährt es heim.
 */
@Service
public class StationCover implements JobHandler {

    /**
     * Eine leere Wache und womit sie sich besetzen lässt.
     *
     * @param since   seit das letzte Fahrzeug ausgerückt ist
     * @param seconds ungefähre Fahrzeit dorthin
     */
    public record Gap(long buildingId, String station, Instant since, long vehicleId, String callsign, String type, long fromId, String from, long seconds) {
    }

    private record Fit(Vehicle vehicle, VehicleType type, Building station, double meters) {
    }

    private static final String JOB = "staging.cover";
    private static final Duration WATCH = Duration.ofSeconds(30);
    /** Bis dahin ist das Fahrzeug unterwegs, auch wenn der Routing-Dienst sich Zeit lässt. */
    private static final Duration FIRST_WATCH = Duration.ofMinutes(2);
    /** So viele Wachen versuchen Disponenten nacheinander, wenn eine nicht zu erreichen ist. */
    private static final int TRIES = 3;
    /** Straßen sind länger als die Luftlinie. */
    private static final double DETOUR = 1.35;
    /** Mit Blaulicht im Schnitt, in Metern je Sekunde. */
    private static final double PACE = 15;
    private static final int NAME = 60;

    private final JdbcClient db;
    private final StagingAreas areas;
    private final StagingService staging;
    private final VehicleRepository vehicles;
    private final BuildingService buildings;
    private final Json json;
    private final Catalog catalog;
    private final GameSettings settings;
    private final JobService jobs;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    StationCover(JdbcClient db, StagingAreas areas, StagingService staging, VehicleRepository vehicles, BuildingService buildings, Json json,
                 Catalog catalog, GameSettings settings, JobService jobs, ApplicationEventPublisher events, TransactionTemplate tx) {
        this.db = db;
        this.areas = areas;
        this.staging = staging;
        this.vehicles = vehicles;
        this.buildings = buildings;
        this.json = json;
        this.catalog = catalog;
        this.settings = settings;
        this.jobs = jobs;
        this.events = events;
        this.tx = tx;
    }

    /** Leere Wachen mit dem nächsten passenden Fahrzeug, die am längsten leere zuerst. Jedes Fahrzeug kommt nur einmal vor. */
    public List<Gap> gaps(long userId) {
        return gaps(userId, null, 0);
    }

    /**
     * @param within  nur diese Wachen, sowohl leere als auch aushelfende, {@code null} für alle
     * @param reserve so viele freie Fahrzeuge bleiben auf der aushelfenden Wache zurück
     */
    private List<Gap> gaps(long userId, Set<Long> within, int reserve) {
        if (!settings.getBoolean("feature.stationCover")) {
            return List.of();
        }
        Map<Long, Instant> left = left(userId);
        if (left.isEmpty()) {
            return List.of();
        }
        Map<Long, Building> own = buildings.ofUser(userId).stream().filter(b -> within == null || within.contains(b.id()))
                .collect(Collectors.toMap(Building::id, Function.identity()));
        Map<Long, List<Vehicle>> fleet = vehicles.ofUser(userId).stream().filter(v -> own.containsKey(v.buildingId()) && !v.reserve() && !catalog.typeOf(v).isAirborne())
                .collect(groupingBy(Vehicle::buildingId));
        Set<Long> covered = areas.covered(userId);
        Instant latest = Sql.now().minus(Duration.ofMinutes(settings.getLong("cover.minMinutes")));
        Set<Long> taken = new HashSet<>();
        Map<String, Map<String, Long>> wanted = new HashMap<>();
        List<Gap> result = new ArrayList<>();
        left.entrySet().stream().filter(e -> fleet.containsKey(e.getKey()) && !covered.contains(e.getKey()) && !e.getValue().isAfter(latest))
                .filter(e -> fleet.get(e.getKey()).stream().noneMatch(StationCover::near))
                .sorted(Map.Entry.comparingByValue()).forEach(e -> {
                    Building empty = own.get(e.getKey());
                    role(fleet.get(empty.id()), wanted).flatMap(role -> nearest(empty, role, own, fleet, taken, reserve)).ifPresent(fit -> {
                        taken.add(fit.vehicle.id());
                        result.add(new Gap(empty.id(), empty.name(), e.getValue(), fit.vehicle.id(), fit.vehicle.callsign(), fit.type.shortName(),
                                fit.station.id(), fit.station.name(), Math.round(fit.meters * DETOUR / PACE)));
                    });
                });
        return result;
    }

    /** Wachen, von denen gerade Fahrzeuge im Einsatz sind, mit dem Zeitpunkt der letzten Alarmierung. */
    private Map<Long, Instant> left(long userId) {
        Map<Long, Instant> result = new HashMap<>();
        // Mit einem Patienten an Bord gehört das Fahrzeug zu keinem Einsatz mehr, auf der Wache fehlt es trotzdem.
        db.sql("SELECT v.building_id, max(a.at) AS at FROM vehicles v CROSS JOIN LATERAL (SELECT max(m.alarmed_at) AS at FROM mission_vehicles m WHERE m.vehicle_id = v.id "
                        + "AND (v.current_mission_id IS NULL OR m.mission_id = v.current_mission_id)) a WHERE v.user_id = :user AND v.staging_id IS NULL "
                        + "AND (v.current_mission_id IS NOT NULL OR v.status IN (7, 8)) AND a.at IS NOT NULL GROUP BY v.building_id").param("user", userId)
                .query((RowCallbackHandler) rs -> result.put(rs.getLong(1), Sql.instant(rs, "at")));
        return result;
    }

    /** Steht bereit oder ist frei auf dem Heimweg. Dann ist die Wache nicht verlassen. */
    private static boolean near(Vehicle vehicle) {
        return vehicle.isAvailable() && vehicle.stagingId() == null;
    }

    private static boolean ready(Vehicle vehicle) {
        return vehicle.isAvailable() && vehicle.atStation() && vehicle.nextMissionIds().isEmpty() && vehicle.partnerId() == null && vehicle.crew() > 0;
    }

    /**
     * Was der Wache am meisten fehlt: die Aufgabe ihrer Fahrzeuge, die Einsätze ihrer Organisation am häufigsten verlangen.
     *
     * @param wanted schon gezählte Organisationen, das Zählen liest alle Einsatzvorlagen
     */
    private Optional<String> role(List<Vehicle> fleet, Map<String, Map<String, Long>> wanted) {
        String best = null;
        long most = 0;
        for (Vehicle vehicle : fleet) {
            VehicleType type = catalog.typeOf(vehicle);
            for (Map.Entry<String, Long> e : wanted.computeIfAbsent(type.org(), this::wanted).entrySet()) {
                if (e.getValue() > most && type.hasRole(e.getKey())) {
                    best = e.getKey();
                    most = e.getValue();
                }
            }
        }
        return Optional.ofNullable(best);
    }

    private Map<String, Long> wanted(String org) {
        return catalog.missionTemplates().stream().filter(t -> t.org().equals(org)).flatMap(t -> StreamSupport.stream(json.read(t.requirementsJson(), JsonNode.class).spliterator(), false))
                .filter(r -> r.path("type").asText().equals("vehicle")).map(r -> r.path("role").asText())
                .collect(groupingBy(Function.identity(), Collectors.counting()));
    }

    /** Eine Wache gibt nur etwas ab, wenn ihr danach selbst noch ein solches Fahrzeug bleibt. */
    private Optional<Fit> nearest(Building empty, String role, Map<Long, Building> own, Map<Long, List<Vehicle>> fleet, Set<Long> taken, int reserve) {
        double most = settings.getLong("cover.maxKm") * 1000.0;
        Set<Long> known = fleet.get(empty.id()).stream().map(Vehicle::typeId).collect(Collectors.toSet());
        return fleet.entrySet().stream().filter(e -> !e.getKey().equals(empty.id())).flatMap(e -> {
                    Building station = own.get(e.getKey());
                    double meters = LocationFinder.distance(station.position(), empty.position());
                    List<Vehicle> able = meters > most ? List.of() : e.getValue().stream()
                            .filter(v -> ready(v) && v.prealert() == null && !taken.contains(v.id()) && catalog.typeOf(v).hasRole(role)).toList();
                    return able.size() < 2 || e.getValue().stream().filter(v -> ready(v) && !taken.contains(v.id())).count() <= reserve ? Stream.<Fit>empty() : able.stream().map(v -> new Fit(v, catalog.typeOf(v), station, meters));
                })
                .min(Comparator.comparingDouble(Fit::meters).thenComparing(f -> !known.contains(f.type.id())).thenComparing(f -> f.vehicle.id()));
    }

    /** Schickt ein eigenes Fahrzeug an eine leere Wache. Fragt den Routing-Dienst und läuft deshalb außerhalb der Transaktion. */
    public Area send(long userId, long buildingId, long vehicleId) {
        if (!settings.getBoolean("feature.stationCover")) {
            throw ApiException.conflict("Die Wachbesetzung ist zurzeit abgeschaltet.");
        }
        Building station = buildings.find(buildingId).filter(b -> Objects.equals(b.userId(), userId)).orElseThrow(() -> ApiException.notFound("Diese Wache gibt es nicht."));
        Vehicle vehicle = vehicles.find(vehicleId).filter(v -> v.userId() == userId).orElseThrow(() -> ApiException.notFound("Dieses Fahrzeug gibt es nicht."));
        if (vehicle.buildingId() == buildingId) {
            throw ApiException.badRequest("Dieses Fahrzeug gehört schon zu dieser Wache.");
        }
        Building from = buildings.find(vehicle.buildingId()).orElseThrow();
        if (vehicle.heldBack() || catalog.typeOf(vehicle).isAirborne() || LocationFinder.distance(from.position(), station.position()) > settings.getLong("cover.maxKm") * 1000.0) {
            throw ApiException.conflict("Dieses Fahrzeug kann dort nicht aushelfen.");
        }
        long id = Objects.requireNonNull(tx.execute(status -> {
            buildings.lock(buildingId);
            if (areas.covered(userId).contains(buildingId)) {
                throw ApiException.conflict("Dorthin ist schon ein Fahrzeug unterwegs.");
            }
            if (isBack(buildingId)) {
                throw ApiException.conflict("Auf dieser Wache steht schon wieder ein eigenes Fahrzeug bereit.");
            }
            Instant left = left(userId).get(buildingId);
            if (left == null || left.isAfter(Sql.now().minus(Duration.ofMinutes(settings.getLong("cover.minMinutes"))))) {
                throw ApiException.conflict("Diese Wache ist nicht leer.");
            }
            String name = "Wachbesetzung " + station.name();
            long area = areas.insertCover(userId, name.substring(0, Math.min(NAME, name.length())), station.name(), station.position(), buildingId);
            // Schon jetzt, damit der Raum auch nach einem Neustart mitten im Ausrücken nicht ewig stehen bleibt.
            jobs.scheduleUnique(JOB, area, Sql.now().plus(FIRST_WATCH));
            events.publishEvent(new StagingChanged(userId, area));
            return area;
        }));
        boolean sent = false;
        try {
            sent = !staging.send(userId, id, Set.of(vehicleId), true).sent().isEmpty();
        } finally {
            if (!sent) {
                staging.dissolve(userId, id);
            }
        }
        if (!sent) {
            throw ApiException.conflict("Dieses Fahrzeug kann gerade nicht ausrücken.");
        }
        return areas.find(id).orElseThrow(StagingService::missing);
    }

    /** Disponenten besetzen höchstens eine Wache je Durchgang. */
    void fill(long userId, Set<Long> stations, int reserve) {
        ApiException failed = null;
        for (Gap gap : gaps(userId, stations, reserve).stream().limit(TRIES).toList()) {
            try {
                send(userId, gap.buildingId(), gap.vehicleId());
                return;
            } catch (ApiException e) {
                failed = e;
            }
        }
        if (failed != null) {
            throw failed;
        }
    }

    private boolean isBack(long buildingId) {
        return vehicles.ofBuilding(buildingId).stream().anyMatch(v -> v.status() == 2 && near(v) && !v.reserve() && !catalog.typeOf(v).isAirborne());
    }

    @Override
    public String type() {
        return JOB;
    }

    /** Endet, sobald ein eigenes Fahrzeug zurück ist, das aushelfende woanders gebraucht wird oder es die Wache nicht mehr gibt. */
    @Override
    public Instant run(long id) {
        Area area = areas.find(id).orElse(null);
        if (area == null) {
            return null;
        }
        if (area.coversId() != null && !isBack(area.coversId()) && !vehicles.ofStaging(id).isEmpty() && settings.getBoolean("feature.stationCover")) {
            return Sql.now().plus(WATCH);
        }
        staging.dissolve(area.userId(), id);
        return null;
    }
}
