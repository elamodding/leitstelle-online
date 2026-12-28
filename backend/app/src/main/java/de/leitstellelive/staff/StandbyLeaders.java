package de.leitstellelive.staff;

import de.leitstellelive.content.Catalog.TrainingNeed;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.staff.PersonnelRepository.Member;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Führungsdienst auf Wachen mit Ehrenamtlichen: Je Führungsausbildung, die ein Fahrzeug der Wache braucht, ist immer jemand
 * dort. Dieses Fahrzeug muss auf seine Führungskraft nicht warten. Wer dran ist, folgt aus der Uhrzeit, gespeichert wird nichts.
 */
@Component
public class StandbyLeaders {

    /** Ausbildungen für Führungsfahrzeuge wie ELW, MTW-TZ und FüKW. */
    private static final Set<String> LEADING = Set.of("zugfuehrer", "elw2-fuehrung", "thw-zugfuehrung", "fuehrung-kommunikation", "orgl", "seenot-einsatzleitung");
    /** Gewechselt wird morgens um sechs, bei kürzeren Diensten von dort an gezählt. */
    private static final long CHANGE_MS = Duration.ofHours(6).toMillis();
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    /**
     * @param training wofür, als Name der Ausbildung
     * @param name     wer gerade Dienst hat, {@code null} wenn alle Führungskräfte fehlen
     * @param next     wer danach dran ist, {@code null} bei nur einer Führungskraft
     * @param vehicles Funkrufnamen der Fahrzeuge, die dadurch schneller ausrücken
     */
    public record Watch(String training, String name, Instant until, String next, List<String> vehicles) {
    }

    private final JdbcClient db;
    private final PersonnelRepository personnel;
    private final VehicleRepository vehicles;
    private final Catalog catalog;
    private final GameSettings settings;

    StandbyLeaders(JdbcClient db, PersonnelRepository personnel, VehicleRepository vehicles, Catalog catalog, GameSettings settings) {
        this.db = db;
        this.personnel = personnel;
        this.vehicles = vehicles;
        this.catalog = catalog;
        this.settings = settings;
    }

    /** Ausbildung und wer dafür gerade auf der Wache ist. Ist jemand unterwegs oder im Lehrgang, springt der Nächste ein. */
    Map<String, Member> onWatch(long buildingId, Instant now) {
        return shiftMs() == 0 ? Map.of() : onWatch(buildingId, vehicles.ofBuilding(buildingId), () -> personnel.ofBuilding(buildingId), now);
    }

    private Map<String, Member> onWatch(long buildingId, List<Vehicle> fleet, Supplier<List<Member>> people, Instant now) {
        long shift = shiftMs();
        Set<String> wanted = fleet.stream().flatMap(v -> leading(v).stream()).collect(Collectors.toCollection(java.util.TreeSet::new));
        if (wanted.isEmpty()) {
            return Map.of();
        }
        List<Member> staff = people.get();
        Set<Long> out = fleet.stream().filter(v -> !v.atStation()).map(Vehicle::id).collect(Collectors.toSet());
        Map<String, List<Member>> ready = new LinkedHashMap<>();
        wanted.forEach(training -> ready.put(training, turn(staff, training, buildingId, now, shift).stream()
                .filter(m -> !m.isAway() && (m.vehicleId() == null || !out.contains(m.vehicleId()))).toList()));
        Map<String, Member> result = new LinkedHashMap<>();
        // Wer mehrere Ausbildungen hat, übernimmt möglichst nur einen Dienst. Die knappste wird deshalb zuerst vergeben.
        ready.entrySet().stream().sorted(Comparator.comparingInt(e -> e.getValue().size())).forEach(e -> e.getValue().stream()
                .min(Comparator.comparing(result::containsValue)).ifPresent(m -> result.put(e.getKey(), m)));
        return result;
    }

    /** Alle mit dieser Ausbildung, wer gerade an der Reihe ist zuerst. */
    private static List<Member> turn(List<Member> staff, String training, long buildingId, Instant now, long shift) {
        List<Member> leaders = staff.stream().filter(m -> m.trainings().contains(training)).sorted(Comparator.comparingLong(Member::id)).toList();
        if (leaders.size() < 2) {
            return leaders;
        }
        int first = Math.floorMod(turns(now, shift) + buildingId, leaders.size());
        List<Member> result = new ArrayList<>(leaders.subList(first, leaders.size()));
        result.addAll(leaders.subList(0, first));
        return result;
    }

    /** So viele Dienste sind bis dahin vergangen, nach deutscher Uhrzeit. */
    private static long turns(Instant at, long shift) {
        return (at.toEpochMilli() + offset(at) - CHANGE_MS) / shift;
    }

    private static long offset(Instant at) {
        return ZONE.getRules().getOffset(at).getTotalSeconds() * 1000L;
    }

    /**
     * Von diesen Fahrzeugen rücken je Wache so viele mit dem Führungsdienst aus, wie Führungskräfte dort sind.
     *
     * @param leaving Fahrzeuge nach Wache
     */
    public Set<Long> led(Map<Long, List<Vehicle>> leaving, Instant now) {
        List<Long> stations = shiftMs() == 0 ? List.of()
                : leaving.entrySet().stream().filter(e -> e.getValue().stream().anyMatch(v -> !leading(v).isEmpty())).map(Map.Entry::getKey).toList();
        if (stations.isEmpty()) {
            return Set.of();
        }
        Map<Long, List<Vehicle>> fleets = vehicles.ofBuildings(stations).stream().collect(Collectors.groupingBy(Vehicle::buildingId));
        Map<Long, List<Member>> staff = personnel.ofBuildings(stations).stream().collect(Collectors.groupingBy(Member::buildingId));
        Set<Long> result = new HashSet<>();
        stations.forEach(id -> result.addAll(led(leaving.get(id), onWatch(id, fleets.getOrDefault(id, List.of()), () -> staff.getOrDefault(id, List.of()), now))));
        return result;
    }

    private Set<Long> led(Collection<Vehicle> leaving, Map<String, Member> watch) {
        Set<Long> busy = new HashSet<>();
        Set<Long> result = new HashSet<>();
        for (Vehicle vehicle : leaving.stream().sorted(Comparator.comparingLong(Vehicle::id)).toList()) {
            leading(vehicle).stream().map(watch::get).filter(m -> m != null && !busy.contains(m.id())).findFirst().ifPresent(m -> {
                busy.add(m.id());
                result.add(vehicle.id());
            });
        }
        return result;
    }

    /** Was der Spieler auf der Seite seiner Wache sieht. */
    public List<Watch> overview(long userId, long buildingId) {
        db.sql("SELECT id FROM buildings WHERE id = :id AND user_id = :user AND volunteer").param("id", buildingId).param("user", userId).query(Long.class).optional()
                .orElseThrow(() -> ApiException.notFound("Diese Wache hat keinen Führungsdienst."));
        long shift = shiftMs();
        if (shift == 0) {
            return List.of();
        }
        Instant now = Sql.now();
        Instant until = Instant.ofEpochMilli((turns(now, shift) + 1) * shift + CHANGE_MS - offset(now));
        List<Vehicle> fleet = vehicles.ofBuilding(buildingId);
        List<Member> staff = personnel.ofBuilding(buildingId);
        Map<String, Member> watch = onWatch(buildingId, now);
        return fleet.stream().flatMap(v -> leading(v).stream()).distinct().sorted().map(training -> {
            Member member = watch.get(training);
            String next = turn(staff, training, buildingId, until, shift).stream().filter(m -> !m.isAway()).findFirst()
                    .filter(m -> member == null || m.id() != member.id()).map(Member::name).orElse(null);
            return new Watch(catalog.trainingName(training), member == null ? null : member.name(), until, next,
                    fleet.stream().filter(v -> leading(v).contains(training)).map(Vehicle::callsign).sorted().toList());
        }).toList();
    }

    private List<String> leading(Vehicle vehicle) {
        return catalog.vehicleType(vehicle.typeId(), vehicle.drone()).requiredTrainings().stream().map(TrainingNeed::key).filter(LEADING::contains).toList();
    }

    private long shiftMs() {
        return Duration.ofHours(settings.getLong("volunteer.watchHours")).toMillis();
    }
}
