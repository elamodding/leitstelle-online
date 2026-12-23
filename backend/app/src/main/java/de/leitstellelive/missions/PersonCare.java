package de.leitstellelive.missions;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog.PersonGroup;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.PersonRepository.Kind;
import de.leitstellelive.missions.PersonRepository.Person;
import de.leitstellelive.missions.PersonRepository.State;
import de.leitstellelive.missions.RequirementRule.Status;
import de.leitstellelive.radio.RadioService;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/** Patienten und Gefangene an der Einsatzstelle: Entstehung, Versorgung und ihr Bedarf an Fahrzeugen. */
@Component
class PersonCare {

    static final String TREATED_JOB = "person.treated";
    static final String DOCTOR = "NEF";
    private static final String PATIENT_ROLE = "RTW";
    private static final String PRISONER_ROLE = "FUSTW";

    private final PersonRepository persons;
    private final VehicleRepository vehicles;
    private final BuildingService buildings;
    private final Catalog catalog;
    private final GameSettings settings;
    private final RadioService radio;
    private final JobService jobs;
    private final Json json;
    private final ApplicationEventPublisher events;

    PersonCare(PersonRepository persons, VehicleRepository vehicles, BuildingService buildings, Catalog catalog,
               GameSettings settings, RadioService radio, JobService jobs, Json json,
               ApplicationEventPublisher events) {
        this.persons = persons;
        this.vehicles = vehicles;
        this.buildings = buildings;
        this.catalog = catalog;
        this.settings = settings;
        this.radio = radio;
        this.jobs = jobs;
        this.json = json;
        this.events = events;
    }

    /** Funktionen und Ausbildungen der einsatzfähigen Fahrzeuge und ob es Zellen gibt. */
    record Ability(Set<String> roles, Map<String, Integer> trainings, boolean cells) {
    }

    Ability ability(long userId) {
        return new Ability(fleetRoles(userId), trainings(userId), hasCells(buildings.usableBy(userId)));
    }

    /**
     * Ein Einsatz entsteht erst, wenn der Spieler jede verlangte Fahrzeugfunktion mindestens einmal und genug
     * ausgebildete Kräfte auf seinen Fahrzeugen hat und Personen versorgen kann, um die es darin zwingend geht.
     */
    boolean canHandle(Ability ability, MissionTemplate template) {
        Set<String> roles = ability.roles();
        for (JsonNode r : json.read(template.requirementsJson(), JsonNode.class)) {
            if ("vehicle".equals(r.path("type").asText()) && !roles.contains(r.path("role").asText())) {
                return false;
            }
            if ("training".equals(r.path("type").asText())
                    && ability.trainings().getOrDefault(r.path("key").asText(), 0) < r.path("count").asInt()) {
                return false;
            }
        }
        PersonGroup patients = template.patients();
        PersonGroup prisoners = template.prisoners();
        return (!patients.certain() || roles.contains(patients.roleOr(PATIENT_ROLE)))
                && (!prisoners.certain() || roles.contains(prisoners.roleOr(PRISONER_ROLE)) && ability.cells());
    }

    /**
     * Würfelt Personen aus. Verlangt wird nur, was der Spieler leisten kann: ohne RTW keine Patienten, ohne NEF
     * keine Notarztpflicht, ohne Krankenhaus kein Transport und ohne Zellen keine Gefangenen. Bei Großlagen zählen
     * statt des Fuhrparks eines Spielers nur die Verbundsgebäude.
     *
     * @param majorAlliance Verbund einer Großlage, sonst {@code null}
     */
    void create(long userId, Long majorAlliance, long missionId, MissionTemplate template) {
        Set<String> roles = majorAlliance == null ? fleetRoles(userId) : catalog.roles().stream()
                .map(Catalog.VehicleRole::key).collect(Collectors.toSet());
        List<Building> places = majorAlliance == null ? buildings.usableBy(userId)
                : buildings.ofAlliance(majorAlliance);
        List<Person> existing = persons.ofMission(missionId);
        PersonGroup patients = template.patients();
        String role = patients.roleOr(PATIENT_ROLE);
        if (roles.contains(role)) {
            boolean hospital = places.stream().anyMatch(b -> b.beds() > 0);
            ThreadLocalRandom random = ThreadLocalRandom.current();
            for (int i = count(patients) - count(existing, Kind.PATIENT); i > 0; i--) {
                String department = patients.departments().isEmpty() ? null
                        : patients.departments().get(random.nextInt(patients.departments().size()));
                persons.insert(userId, missionId, Kind.PATIENT, settings.randomName(), department,
                        roles.contains(DOCTOR) && random.nextDouble() < patients.doctorProbability(),
                        hospital && random.nextDouble() < patients.transportProbability(), role, treatment(patients));
            }
        }
        PersonGroup prisoners = template.prisoners();
        role = prisoners.roleOr(PRISONER_ROLE);
        if (roles.contains(role) && hasCells(places)) {
            for (int i = count(prisoners) - count(existing, Kind.PRISONER); i > 0; i--) {
                persons.insert(userId, missionId, Kind.PRISONER, settings.randomName(), null, false, true, role,
                        treatment(prisoners));
            }
        }
    }

    /**
     * Gleicht die Versorgung mit den Fahrzeugen vor Ort ab: Ein Fahrzeug kümmert sich um genau eine Person, ein
     * Notarzt um alle. Aufruf unter der Sperre des Einsatzes, immer wenn sich die Fahrzeuge vor Ort ändern.
     */
    void update(long missionId, Instant now) {
        List<Person> list = persons.atScene(missionId);
        if (list.isEmpty()) {
            return;
        }
        List<Vehicle> present = vehicles.ofMission(missionId).stream().filter(Vehicle::atScene).toList();
        Set<Long> presentIds = present.stream().map(Vehicle::id).collect(Collectors.toSet());
        boolean doctor = present.stream().anyMatch(v -> hasRole(v, DOCTOR));
        Set<Long> occupied = new HashSet<>();
        List<Person> waiting = new ArrayList<>();
        for (Person p : list) {
            if (p.state() == State.WAITING) {
                waiting.add(p);
            } else if (!presentIds.contains(p.vehicleId()) || p.waitsForDoctor() && !doctor) {
                if (p.state() == State.READY) {
                    radio.markHandled(p.vehicleId());
                }
                long remaining = p.treatedUntil() == null ? 0
                        : Math.max(0, Duration.between(now, p.treatedUntil()).toMillis());
                persons.interrupt(p.id(), remaining);
                waiting.add(persons.find(p.id()).orElseThrow());
            } else {
                occupied.add(p.vehicleId());
            }
        }
        for (Person p : waiting) {
            if (p.waitsForDoctor() && !doctor) {
                continue;
            }
            present.stream().filter(v -> hasRole(v, p.role()) && !occupied.contains(v.id())).findFirst()
                    .ifPresent(v -> {
                        Instant until = now.plusMillis(p.remainingMs());
                        persons.treat(p.id(), v.id(), until);
                        jobs.schedule(TREATED_JOB, p.id(), until);
                        occupied.add(v.id());
                    });
        }
    }

    /** Beim Abbruch des Einsatzes übernehmen andere die Personen vor Ort. */
    void dismissAll(long missionId) {
        persons.atScene(missionId).forEach(p -> {
            if (p.state() == State.READY) {
                radio.markHandled(p.vehicleId());
            }
            persons.leaveVehicle(p.id(), State.DONE);
        });
    }

    /**
     * Nach dem Austritt aus dem Verbund fehlen dem Besitzer womöglich Betten oder Zellen. Personen, die er nirgends
     * mehr hinbringen kann, werden dann vor Ort entlassen, sonst ließe sich der Einsatz nie abschließen.
     */
    void dropImpossibleTransports(long userId, long missionId) {
        List<Building> places = buildings.usableBy(userId);
        for (Person p : persons.atScene(missionId)) {
            boolean possible = p.kind() == Kind.PATIENT ? places.stream().anyMatch(b -> b.beds() > 0)
                    : hasCells(places);
            if (!p.needsTransport() || possible) {
                continue;
            }
            persons.cancelTransport(p.id());
            if (p.state() == State.READY) {
                radio.markHandled(p.vehicleId());
                persons.leaveVehicle(p.id(), State.DONE);
                Vehicle vehicle = vehicles.find(p.vehicleId()).orElseThrow();
                vehicles.update(vehicle, 4, vehicle.missionId(), vehicle.position(), null, null, null);
                events.publishEvent(new VehicleChanged(vehicle.userId(), vehicle.id()));
            }
        }
    }

    boolean anyAtScene(long missionId) {
        return !persons.atScene(missionId).isEmpty();
    }

    /** Je Fahrzeugfunktion, wie viele davon die Personen vor Ort gleichzeitig brauchen. */
    static Map<String, Integer> needs(List<Person> atScene) {
        Map<String, Integer> result = new LinkedHashMap<>();
        atScene.forEach(p -> result.merge(p.role(), 1, Integer::sum));
        if (atScene.stream().anyMatch(Person::waitsForDoctor)) {
            result.put(DOCTOR, 1);
        }
        return result;
    }

    /** Ergänzt die Anforderungen der Vorlage um Fahrzeugfunktionen, die nur wegen der Personen nötig sind. */
    static JsonNode withNeeds(JsonNode requirements, Map<String, Integer> needs) {
        ArrayNode result = requirements.deepCopy();
        needs.forEach((role, count) -> {
            if (indexOf(result, role) < 0) {
                result.addObject().put("type", "vehicle").put("role", role).put("count", count);
            }
        });
        return result;
    }

    /** Anforderungen samt aller Fahrzeuge, die für die Personen des Einsatzes insgesamt nötig waren. */
    static JsonNode withAllNeeds(JsonNode requirements, List<Person> all) {
        Map<String, Integer> needs = needs(all);
        if (all.stream().anyMatch(Person::needsDoctor)) {
            needs.put(DOCTOR, 1);
        }
        ArrayNode result = requirements.deepCopy();
        needs.forEach((role, count) ->
                result.addObject().put("type", "vehicle").put("role", role).put("count", count));
        return result;
    }

    /**
     * Erhöht den Bedarf, wenn für die Personen vor Ort mehr Fahrzeuge fehlen als für die Vorlage. Fahrzeuge, die
     * schon jemanden abtransportiert haben, erfüllen zwar die Vorlage, helfen den übrigen Personen aber nicht.
     *
     * @param statuses Auswertung der mit {@link #withNeeds} ergänzten Anforderungen
     * @param here     Fahrzeuge, die sich um Personen kümmern können
     */
    static List<Status> addNeeds(JsonNode requirements, List<Status> statuses, Map<String, Integer> needs,
                                 List<RequirementRule.Unit> here, Catalog catalog) {
        List<Status> result = new ArrayList<>(statuses);
        needs.forEach((role, count) -> {
            int i = indexOf(requirements, role);
            Status s = result.get(i);
            long missing = Math.max(0, count - here.stream().filter(u -> u.type().hasRole(role)).count());
            if (missing > s.missing()) {
                result.set(i, new Status(s.category(), catalog.role(role).labelFor(missing), s.present() + missing,
                        s.present()));
            }
        });
        return result;
    }

    private static int indexOf(JsonNode requirements, String role) {
        for (int i = 0; i < requirements.size(); i++) {
            JsonNode r = requirements.get(i);
            if ("vehicle".equals(r.path("type").asText()) && role.equals(r.path("role").asText())) {
                return i;
            }
        }
        return -1;
    }

    private Set<String> fleetRoles(long userId) {
        Set<String> roles = new HashSet<>();
        staffed(userId).forEach(v -> catalog.vehicleType(v.typeId()).capabilities().path("roles")
                .forEach(r -> roles.add(r.asText())));
        return roles;
    }

    private Map<String, Integer> trainings(long userId) {
        Map<String, Integer> result = new HashMap<>();
        staffed(userId).forEach(v -> v.trainings().forEach((key, count) -> result.merge(key, count, Integer::sum)));
        return result;
    }

    /** Fahrzeuge ohne Besatzung oder außer Dienst (Status 6) können nichts beitragen. */
    private List<Vehicle> staffed(long userId) {
        return vehicles.ofUser(userId).stream().filter(v -> v.status() != 6).toList();
    }

    private static boolean hasCells(List<Building> places) {
        return places.stream().mapToInt(Building::cells).anyMatch(n -> n > 0);
    }

    private boolean hasRole(Vehicle vehicle, String role) {
        return catalog.vehicleType(vehicle.typeId()).hasRole(role);
    }

    private static int count(PersonGroup group) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return group.max() == 0 || random.nextDouble() >= group.probability() ? 0
                : random.nextInt(group.min(), group.max() + 1);
    }

    private static int count(List<Person> list, Kind kind) {
        return (int) list.stream().filter(p -> p.kind() == kind).count();
    }

    private static long treatment(PersonGroup group) {
        return Math.round(1000 * group.treatmentSeconds() * ThreadLocalRandom.current().nextDouble(0.7, 1.3));
    }
}
