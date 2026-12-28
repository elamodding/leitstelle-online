package de.leitstellelive.staff;

import de.leitstellelive.vehicles.DoctorPickup;
import de.leitstellelive.content.Catalog.TrainingNeed;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.staff.PersonnelRepository.Member;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Besatzungen der Freiwilligen Feuerwehren. Eine feste Einteilung gibt es nicht: Bei jedem Alarm kommt ein zufälliger
 * Teil der Leute zur Wache und verteilt sich auf die alarmierten Fahrzeuge. Zurück auf der Wache gehören sie wieder zu
 * keinem Fahrzeug, dort zeigt es nur, wie viele höchstens mitfahren könnten.
 */
@Component
public class VolunteerCrews {

    private final JdbcClient db;
    private final PersonnelRepository personnel;
    private final VehicleRepository vehicles;
    private final Catalog catalog;
    private final GameSettings settings;
    private final StandbyLeaders standby;

    VolunteerCrews(JdbcClient db, PersonnelRepository personnel, VehicleRepository vehicles, Catalog catalog,
                   GameSettings settings, StandbyLeaders standby) {
        this.db = db;
        this.personnel = personnel;
        this.vehicles = vehicles;
        this.catalog = catalog;
        this.settings = settings;
        this.standby = standby;
    }

    boolean isVolunteer(long buildingId) {
        return !volunteers(List.of(buildingId)).isEmpty();
    }

    /** Die Freiwilligen Feuerwehren unter diesen Gebäuden. */
    public Set<Long> volunteers(Collection<Long> buildingIds) {
        return buildingIds.isEmpty() ? Set.of() : Set.copyOf(
                db.sql("SELECT id FROM buildings WHERE volunteer AND id IN (:ids)").param("ids", buildingIds)
                        .query(Long.class).list());
    }

    /** So viele Atemschutzgeräteträger müssen mindestens mitfahren, neben den Pflichtausbildungen muss dafür Platz sein. */
    private int breathing(VehicleType type) {
        int others = type.requiredTrainings().stream().filter(n -> !n.key().equals(Catalog.BREATHING_APPARATUS)).mapToInt(TrainingNeed::count).sum();
        return type.org().equals("fire") ? (int) Math.min(settings.getLong("volunteer.minBreathing"), Math.max(0, type.maxCrew() - others)) : 0;
    }

    /** Pflichtausbildungen, auch die für verladene Ausrüstung, samt Mindestzahl an AGT. */
    private List<TrainingNeed> needs(Vehicle vehicle) {
        VehicleType type = type(vehicle);
        boolean pickup = fetchesDoctor(vehicle);
        List<TrainingNeed> result = new ArrayList<>(catalog.trainingNeeds(vehicle.typeId(), vehicle.drone(), vehicle.equipment()).stream()
                .map(n -> pickup && n.key().equals(DoctorPickup.DOCTOR) ? new TrainingNeed(DoctorPickup.PARAMEDIC, 1) : n).toList());
        if (breathing(type) > 0) {
            result.add(new TrainingNeed(Catalog.BREATHING_APPARATUS, breathing(type)));
        }
        return result;
    }

    /** Ist der Notarzt der Wache im Lehrgang oder mit einem anderen Fahrzeug unterwegs, kann dieses einen abholen. */
    public Vehicle withoutAbsentDoctor(Vehicle vehicle) {
        if (!vehicle.atStation() || !vehicle.doctorPickup() || vehicle.trainings().getOrDefault(DoctorPickup.DOCTOR, 0) == 0
                || !isVolunteer(vehicle.buildingId())
                || present(vehicle.buildingId(), List.of()).stream().anyMatch(m -> m.trainings().contains(DoctorPickup.DOCTOR))) {
            return vehicle;
        }
        Map<String, Integer> trainings = new HashMap<>(vehicle.trainings());
        trainings.remove(DoctorPickup.DOCTOR);
        return vehicle.withCrew(Math.min(vehicle.crew(), type(vehicle).maxCrew() - 1), trainings);
    }

    /** Die Wache hat keinen Notarzt, das Fahrzeug nimmt unterwegs einen auf. */
    private boolean fetchesDoctor(Vehicle vehicle) {
        return vehicle.doctorPickup() && DoctorPickup.suits(type(vehicle))
                && (vehicle.doctorDue() != null || vehicle.trainings().getOrDefault(DoctorPickup.DOCTOR, 0) == 0);
    }

    /** Plätze für die Leute der Wache. Einer bleibt frei, wenn unterwegs ein Notarzt zusteigt. */
    private int seats(Vehicle vehicle) {
        return type(vehicle).maxCrew() - (fetchesDoctor(vehicle) ? 1 : 0);
    }

    /** Reicht diese Besatzung zum Ausrücken? */
    public boolean canLeave(VehicleType type, int crew, Map<String, Integer> trainings) {
        return type.canRespond(crew, trainings)
                && trainings.getOrDefault(Catalog.BREATHING_APPARATUS, 0) >= breathing(type);
    }

    /**
     * Würfelt aus, wer von dieser Wache mitfährt. Die Wache und die gerade alarmierten Fahrzeuge müssen gesperrt sein.
     * Zuerst finden sich die nötigen Fachkräfte zusammen, dann die Mindestbesatzungen, dann der Rest. Fachkräfte der alarmierten
     * Fahrzeuge kommen immer. Wen ein Fahrzeug auf der Wache braucht, der kommt zuletzt und steigt anderswo nur ein, wenn sonst die
     * Mindestbesatzung fehlt. Beim THW gilt das für alle Fachgruppen, deren Fahrzeug nicht alarmiert ist. Der Führungsdienst fährt
     * auf seinem Führungsfahrzeug.
     *
     * @param everyone während eines Dienstes sind alle da
     * @return so viele fahren mit
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int draw(long buildingId, List<Vehicle> leaving, boolean everyone) {
        List<Member> pool = new ArrayList<>(present(buildingId, leaving.stream().map(Vehicle::id).toList()));
        Collections.shuffle(pool);
        Set<Long> going = leaving.stream().map(Vehicle::id).collect(Collectors.toSet());
        List<TrainingNeed> own = leaving.stream().flatMap(v -> needs(v).stream()).toList();
        List<TrainingNeed> home = vehicles.ofBuilding(buildingId).stream().filter(v -> v.atStation() && !going.contains(v.id()) && !v.outOfService() && v.refitUntil() == null)
                .flatMap(v -> needs(v).stream()).toList();
        Set<String> alarmed = Specialists.rare(own);
        Set<String> needed = Specialists.rare(home);
        // Unter gleich geeigneten Fachkräften kommt zuerst, wen kein Fahrzeug auf der Wache braucht.
        pool.sort(Specialists.leastWanted(needed));
        Set<Long> experts = Specialists.reserve(pool, own);
        Map<String, Member> onWatch = standby.onWatch(buildingId, Sql.now());
        Set<Long> watch = new HashSet<>();
        onWatch.forEach((training, member) -> (alarmed.contains(training) ? experts : watch).add(member.id()));
        boolean groups = leaving.stream().anyMatch(v -> type(v).org().equals("thw"));
        Set<Long> kept = Specialists.reserve(pool.stream().filter(m -> !experts.contains(m.id())).toList(), home);
        pool.stream().filter(m -> !experts.contains(m.id()) && (watch.contains(m.id()) || groups && m.trainings().stream().anyMatch(needed::contains)))
                .forEach(m -> kept.add(m.id()));
        // Der Führungsdienst bleibt am längsten auf der Wache.
        Comparator<Member> later = Comparator.comparingInt(m -> !kept.contains(m.id()) ? 0 : watch.contains(m.id()) ? 2 : 1);
        if (!everyone && !pool.isEmpty()) {
            int coming = ThreadLocalRandom.current().nextInt(sure(pool.size()), pool.size() + 1);
            pool.sort(Comparator.comparing((Member m) -> !experts.contains(m.id())).thenComparing(later));
            pool = new ArrayList<>(pool.subList(0, Math.max(coming, experts.size())));
        }
        Set<String> wanted = new HashSet<>(alarmed);
        wanted.addAll(needed);
        pool.sort(later.thenComparing(Specialists.leastWanted(wanted)));
        Map<Vehicle, List<Member>> crews = new LinkedHashMap<>();
        // Wer Fachkräfte braucht, sucht sie sich vor den übrigen Fahrzeugen aus.
        for (Vehicle vehicle : leaving.stream().sorted(Comparator.comparing((Vehicle v) -> Specialists.rare(needs(v)).isEmpty())).toList()) {
            List<Member> crew = new ArrayList<>();
            for (TrainingNeed need : needs(vehicle)) {
                long missing = need.count() - crew.stream().filter(m -> m.trainings().contains(need.key())).count();
                long open = Math.min(missing, seats(vehicle) - crew.size());
                int before = crew.size();
                Member leader = onWatch.get(need.key());
                board(pool, crew, Math.min(open, 1), m -> leader != null && m.id() == leader.id());
                board(pool, crew, open - (crew.size() - before), m -> m.trainings().contains(need.key()));
            }
            crews.put(vehicle, crew);
        }
        List<Member> rest = pool;
        // Erst jetzt steht fest, welche Fachkräfte übrig sind. Auch sie braucht vielleicht ein Fahrzeug auf der Wache.
        Set<Long> stay = Specialists.reserve(rest, home);
        rest.stream().filter(m -> watch.contains(m.id()) || groups && m.trainings().stream().anyMatch(needed::contains)).forEach(m -> stay.add(m.id()));
        rest.sort(Comparator.comparingInt(m -> !stay.contains(m.id()) ? 0 : watch.contains(m.id()) ? 2 : 1));
        crews.forEach((vehicle, crew) -> board(rest, crew, Math.min(type(vehicle).minCrew(), seats(vehicle)) - crew.size(), m -> true));
        crews.forEach((vehicle, crew) -> board(rest, crew, seats(vehicle) - crew.size(), m -> !stay.contains(m.id())));
        crews.forEach((vehicle, crew) -> {
            personnel.assign(personnel.ofVehicle(vehicle.id()).stream().map(Member::id).toList(), null);
            personnel.assign(crew.stream().map(Member::id).toList(), vehicle.id());
            vehicles.setCrew(vehicle.id(), crew.size(), PersonnelService.countTrainings(crew), vehicle.status());
        });
        return crews.values().stream().mapToInt(List::size).sum();
    }

    private static void board(List<Member> pool, List<Member> crew, long count, Predicate<Member> filter) {
        List<Member> chosen = pool.stream().filter(filter).limit(Math.max(0, count)).toList();
        crew.addAll(chosen);
        pool.removeAll(chosen);
    }

    /** Wer weder im Lehrgang noch mit einem anderen Fahrzeug unterwegs ist. */
    private List<Member> present(long buildingId, List<Long> leaving) {
        Set<Long> out = vehicles.ofBuilding(buildingId).stream()
                .filter(v -> !v.atStation() && !leaving.contains(v.id())).map(Vehicle::id).collect(Collectors.toSet());
        return personnel.ofBuilding(buildingId).stream()
                .filter(m -> !m.isAway() && (m.vehicleId() == null || !out.contains(m.vehicleId()))).toList();
    }

    /** Von {@code people} Leuten kommen mindestens so viele. */
    private int sure(int people) {
        return people == 0 ? 0 : Math.max(1, (int) Math.floor(people * settings.getDouble("volunteer.available") + 1e-9));
    }

    /** Auf der Wache: höchstens so viele Leute mit diesen Ausbildungen könnten mitfahren. */
    Vehicle potential(Vehicle vehicle) {
        List<Member> members = personnel.ofBuilding(vehicle.buildingId()).stream().filter(m -> !m.isAway()).toList();
        Map<String, Integer> trainings = PersonnelService.countTrainings(members);
        int crew = Math.min(seats(vehicle.withCrew(0, trainings)), members.size());
        trainings.replaceAll((key, count) -> Math.min(count, crew));
        return vehicle.withCrew(crew, trainings);
    }

    /**
     * Womit ein Spieler rechnen kann. Fahrzeuge Freiwilliger auf der Wache teilen sich die Leute, die sicher kommen, mit
     * durchschnittlich vielen Ausbildungen. Für wen niemand übrig bleibt, der fehlt in der Liste. Unterwegs steht die
     * Besatzung fest.
     */
    public List<Vehicle> dependable(List<Vehicle> ready) {
        Set<Long> volunteers = volunteers(ready.stream().map(Vehicle::buildingId).distinct().toList());
        List<Vehicle> result = new ArrayList<>();
        Map<Long, List<Vehicle>> waiting = new TreeMap<>();
        for (Vehicle vehicle : ready) {
            if (vehicle.atStation() && volunteers.contains(vehicle.buildingId())) {
                waiting.computeIfAbsent(vehicle.buildingId(), k -> new ArrayList<>()).add(vehicle);
            } else {
                result.add(vehicle);
            }
        }
        waiting.forEach((building, list) -> result.addAll(share(present(building, List.of()), list)));
        return result;
    }

    private List<Vehicle> share(List<Member> members, List<Vehicle> list) {
        Map<String, Integer> trained = PersonnelService.countTrainings(members);
        Map<String, Integer> experts = new HashMap<>();
        // Fachkräfte kommen immer, siehe draw. Atemschutzgeräteträger so zahlreich wie alle anderen.
        trained.forEach((key, count) -> experts.put(key, key.equals(Catalog.BREATHING_APPARATUS)
                ? sure(members.size()) * count / members.size() : count));
        int people = sure(members.size());
        Map<Vehicle, Integer> crews = new LinkedHashMap<>();
        Map<Vehicle, Map<String, Integer>> trainings = new HashMap<>();
        for (Vehicle vehicle : list) {
            int crew = Math.min(people, Math.min(type(vehicle).minCrew(), seats(vehicle)));
            if (crew == 0) {
                break;
            }
            crews.put(vehicle, crew);
            people -= crew;
        }
        for (Vehicle vehicle : crews.keySet().stream().sorted(Comparator.comparing((Vehicle v) -> Specialists.rare(needs(v)).isEmpty())).toList()) {
            int crew = crews.get(vehicle);
            Map<String, Integer> own = new HashMap<>();
            for (TrainingNeed need : needs(vehicle)) {
                int count = Math.min(crew, Math.min(need.count(), experts.getOrDefault(need.key(), 0)));
                experts.merge(need.key(), -count, Integer::sum);
                own.put(need.key(), count);
            }
            trainings.put(vehicle, own);
        }
        List<Vehicle> result = new ArrayList<>();
        for (Map.Entry<Vehicle, Integer> entry : crews.entrySet()) {
            int more = Math.min(people, seats(entry.getKey()) - entry.getValue());
            people -= more;
            int crew = entry.getValue() + more;
            Map<String, Integer> own = trainings.get(entry.getKey());
            trained.forEach((key, count) -> own.merge(key, crew * count / members.size(), Math::max));
            result.add(entry.getKey().withCrew(crew, own));
        }
        return result;
    }

    private VehicleType type(Vehicle vehicle) {
        return catalog.vehicleType(vehicle.typeId(), vehicle.drone());
    }
}
