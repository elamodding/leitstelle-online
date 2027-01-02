package de.leitstellelive.missions;

import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import de.leitstellelive.content.Catalog.VehicleType;
import java.util.Objects;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Age;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog.PersonGroup;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.PersonRepository.Kind;
import de.leitstellelive.missions.PersonRepository.Person;
import de.leitstellelive.missions.PersonRepository.State;
import de.leitstellelive.missions.RequirementRule.Status;
import de.leitstellelive.radio.RadioService;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Comparator;
import de.leitstellelive.users.UserService;
import de.leitstellelive.missions.MissionRepository.Mission;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

/** Patienten und Gefangene an der Einsatzstelle: Entstehung, Versorgung und ihr Bedarf an Fahrzeugen. */
@Component
class PersonCare {

    static final String TREATED_JOB = "person.treated";
    static final String WORSEN_JOB = "person.worsen";
    static final String DOCTOR = "NEF";
    static final String PATIENT_ROLE = Catalog.AMBULANCE;
    private static final String INTENSIVE_ROLE = "ITW";
    /** Sie verlegen Patienten, die schon in Behandlung sind. */
    private static final Set<String> TRANSFERS = Set.of("KTW", "ITW");
    /** Bei ihnen kann ein Patient zugleich festgenommen sein. */
    private static final Set<String> POLICE_ORGS = Set.of("police", "federal-police", "customs");
    private static final Set<String> NO_CHILDREN = Set.of("police", "federal-police", "customs", "bundeswehr", "eod");
    private static final Set<String> WORKPLACES = Set.of("INDUSTRY", "CHEMPARK", "CONSTRUCTION", "WAREHOUSE", "WORKSHOP", "OFFICE", "GARAGE", "QUARRY", "RECYCLING", "HARBOUR", "SUBSTATION",
            "WATERWORKS", "TOWNHALL", "BARRACKS", "TRAINING_AREA", "MILITARY_AIRFIELD", "NURSING_HOME", "UNIVERSITY", "TUNNEL");
    private static final int MAX_WORSENED = 2;
    static final List<String> SEVERITIES = List.of("rot", "gelb", "grün");
    static final String PRISONER_ROLE = "FUSTW";

    private final PersonRepository persons;
    private final MissionRepository missions;
    private final VehicleRepository vehicles;
    private final BuildingService buildings;
    private final Catalog catalog;
    private final GameSettings settings;
    private final RadioService radio;
    private final PatientConditions conditions;
    private final PatientDetails details;
    private final UserService users;
    private final JobService jobs;
    private final Json json;
    private final ApplicationEventPublisher events;
    private final Rendezvous rendezvous;

    PersonCare(PersonRepository persons, MissionRepository missions, VehicleRepository vehicles, BuildingService buildings, Catalog catalog,
               GameSettings settings, RadioService radio, PatientConditions conditions, PatientDetails details, UserService users,
               JobService jobs, Json json,
               ApplicationEventPublisher events, Rendezvous rendezvous) {
        this.rendezvous = rendezvous;
        this.persons = persons;
        this.missions = missions;
        this.vehicles = vehicles;
        this.buildings = buildings;
        this.catalog = catalog;
        this.settings = settings;
        this.radio = radio;
        this.conditions = conditions;
        this.details = details;
        this.users = users;
        this.jobs = jobs;
        this.json = json;
        this.events = events;
    }

    /** Hat der Spieler einen Wagen für liegende Patienten und ein Haus mit Betten? */
    boolean canTransport(long userId) {
        return fleetRoles(userId, v -> true).contains("KTW") && buildings.usableBy(userId).stream().anyMatch(b -> b.beds() > 0);
    }

    /** Funktionen und Ausbildungen der einsatzfähigen Fahrzeuge und ob es Zellen gibt. */
    record Ability(Set<String> roles, Map<String, Integer> trainings, boolean cells) {
    }

    /** @param counts zählt dieses Fahrzeug mit? */
    Ability ability(long userId, Predicate<Vehicle> counts) {
        Set<String> roles = fleetRoles(userId, counts);
        List<Building> places = buildings.usableBy(userId);
        // Ein ITH ohne Landeplatz brächte niemanden ins Krankenhaus, und ohne ITW löst ihn auch keiner ab.
        if (roles.contains(INTENSIVE_ROLE) && places.stream().anyMatch(b -> b.beds() > 0) && places.stream().noneMatch(buildings::canLand)
                && staffed(userId, counts).stream().noneMatch(v -> hasRole(v, INTENSIVE_ROLE) && !type(v).isAirborne())) {
            roles.remove(INTENSIVE_ROLE);
        }
        return new Ability(roles, trainings(userId, counts), hasCells(places));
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

    /** Fahrzeuge, ohne die sich Patienten dieser Vorlage womöglich nicht versorgen lassen, als Anforderungen. */
    static JsonNode careNeeds(MissionTemplate template) {
        ArrayNode needs = JsonNodeFactory.instance.arrayNode();
        PersonGroup patients = template.patients();
        if (patients.max() > 0) {
            needs.addObject().put("type", "vehicle").put("role", patients.roleOr(PATIENT_ROLE)).put("count", 1);
            if (patients.doctorProbability() > 0) {
                needs.addObject().put("type", "vehicle").put("role", DOCTOR).put("count", 1);
            }
        }
        return needs;
    }

    /**
     * Würfelt Personen aus. Verlangt wird nur, was der Spieler leisten kann: ohne RTW keine Patienten, ohne NEF
     * keine Notarztpflicht, ohne Krankenhaus kein Transport und ohne Zellen keine Gefangenen. Bei Großlagen zählen
     * statt des Fuhrparks eines Spielers nur die Verbundsgebäude. Bei globalen Lagen hat nicht jeder Helfer ein
     * Krankenhaus oder Zellen, deshalb werden Patienten vor Ort versorgt und Gefangene gibt es keine.
     *
     * @param major Großlage, sonst {@code null}
     */
    void create(long userId, MajorScope major, long missionId, MissionTemplate template) {
        Set<String> roles = major == null ? fleetRoles(userId, v -> true) : catalog.roles().stream()
                .map(Catalog.VehicleRole::key).collect(Collectors.toSet());
        List<Building> places = major == null ? buildings.usableBy(userId)
                : major.global() ? List.of() : buildings.ofAlliance(major.allianceId());
        List<Person> existing = persons.ofMission(missionId);
        double tempo = users.workTempo();
        PersonGroup patients = template.patients();
        String role = patients.roleOr(PATIENT_ROLE);
        if (roles.contains(role)) {
            boolean hospital = places.stream().anyMatch(b -> b.beds() > 0);
            // Wer absichert, bleibt dort und versorgt vor Ort.
            boolean guard = template.procedure() == Catalog.Procedure.GUARD;
            ThreadLocalRandom random = ThreadLocalRandom.current();
            boolean childrenHere = mayInvolveChildren(template);
            // Nur das eigene Krankenhaus zählt: Gäste in der Kinderklinik eines anderen soll niemand deswegen haben müssen.
            boolean childrensWard = places.stream().anyMatch(b -> (major != null || b.userId() == userId && b.allianceId() == null) && b.departments().contains(Age.PAEDIATRICS));
            for (int i = count(patients) - count(existing, Kind.PATIENT); i > 0; i--) {
                boolean further = i > 1;
                Integer age = age(template, further, patients.departments());
                boolean child = age != null ? age < Age.ADULT : further && childrenHere && (childrensWard || conditions.affectChildren(patients.departments()))
                        && random.nextDouble() * 100 < settings.getLong("patients.childShare");
                addPatient(userId, missionId, template.key(), describe(template), patients.departments(), child, age, childrensWard,
                        roles.contains(DOCTOR) && random.nextDouble() < patients.doctorProbability(),
                        hospital && !guard && random.nextDouble() < patients.transportProbability(), role, treatment(patients, tempo), further);
            }
        }
        if (POLICE_ORGS.contains(template.org()) && template.prisoners().max() > 0) {
            persons.detain(missionId, settings.getDouble("transport.detainedShare") / 100);
        }
        PersonGroup prisoners = template.prisoners();
        role = prisoners.roleOr(PRISONER_ROLE);
        if (roles.contains(role) && hasCells(places)) {
            for (int i = count(prisoners) - count(existing, Kind.PRISONER); i > 0; i--) {
                persons.insert(userId, missionId, Kind.PRISONER, settings.randomName(), null, false, true, role,
                        treatment(prisoners, tempo), null, 3, null);
            }
        }
    }

    /** Alter nach dem Meldebild, {@code null} = es passt jedes. Wo nur Kinder behandelt werden, ist niemand erwachsen. */
    private Integer age(MissionTemplate template, boolean further, List<String> departments) {
        boolean onlyChildren = !departments.isEmpty() && departments.stream().allMatch(Age::forChildren);
        return details.ages(template.key(), further).filter(a -> !onlyChildren || a.minAge() < Age.ADULT)
                .map(a -> ThreadLocalRandom.current().nextInt(a.minAge(), (onlyChildren ? Math.min(a.maxAge(), Age.ADULT - 1) : a.maxAge()) + 1)).orElse(null);
    }

    /**
     * Krankheitsbild und Fachabteilung gehören zusammen. Wer einen Notarzt braucht, ist mindestens gelb eingestuft. Bei
     * Krankentransporten ist die Diagnose längst gestellt.
     *
     * @param age           {@code null} = richtet sich nach Krankheitsbild und Fachabteilung
     * @param childrensWard Kinder kommen in die Pädiatrie, auch wenn die Vorlage eine andere Fachabteilung nennt
     */
    void addPatient(long userId, long missionId, String template, String text, List<String> departments, boolean child, Integer age, boolean childrensWard,
                    boolean doctor, boolean transport, String role, long treatmentMs, boolean further) {
        boolean toWard = child && childrensWard && !departments.contains(Age.YOUTH_PSYCHIATRY);
        List<String> drawn = toWard && !departments.contains(Age.PAEDIATRICS) && !conditions.affectChildren(departments) ? List.of(Age.PAEDIATRICS) : departments;
        PatientConditions.Condition condition = TRANSFERS.contains(role) ? null : conditions.draw(template, text, drawn, further, child, age);
        int severity = condition == null ? 3 : doctor ? Math.min(2, condition.severity()) : condition.severity();
        String department = toWard ? Age.PAEDIATRICS : department(departments, condition, age);
        int years = age != null ? age : Age.draw(department, child, condition == null ? null : condition.minAge(), condition == null ? null : condition.maxAge());
        persons.insert(userId, missionId, Kind.PATIENT, years < Age.ADULT ? settings.randomChildName() : settings.randomName(), department,
                doctor, transport, role, treatmentMs, condition == null ? null : condition.key(), severity, years);
    }

    /** Eine Fachabteilung, die das Krankheitsbild behandelt. Erwachsene kommen nicht zu den Kindern. */
    private static String department(List<String> departments, PatientConditions.Condition condition, Integer age) {
        List<String> open = departments.stream().filter(d -> age == null || age < Age.ADULT || !Age.forChildren(d)).toList();
        List<String> treating = condition == null ? open : open.stream().filter(condition.departments()::contains).toList();
        List<String> choice = treating.isEmpty() ? open : treating;
        return choice.isEmpty() ? null : choice.get(ThreadLocalRandom.current().nextInt(choice.size()));
    }

    /** Auf Baustellen, in Kasernen und bei Polizeilagen sind keine Kinder unter den Verletzten, außer die Vorlage nennt die Kinderklinik. */
    static boolean mayInvolveChildren(MissionTemplate template) {
        return !NO_CHILDREN.contains(template.org()) && (template.locationTypes().isEmpty() || !WORKPLACES.containsAll(template.locationTypes()));
    }

    private static String describe(MissionTemplate template) {
        return template.keyword() + ' ' + template.description() + ' '
                + (template.call() == null || template.call().injuries() == null ? "" : template.call().injuries());
    }

    /**
     * Gleicht die Versorgung mit den Fahrzeugen vor Ort ab: Ein Fahrzeug kümmert sich um eine Person, Großraumfahrzeuge
     * um mehrere, ein Notarzt um alle. Aufruf unter der Sperre des Einsatzes, immer wenn sich die Fahrzeuge vor Ort ändern.
     */
    void update(long missionId, Instant now) {
        List<Vehicle> present = vehicles.atScene(missionId);
        clearLostPosts(missionId, present);
        List<Person> list = persons.atScene(missionId);
        if (list.isEmpty()) {
            return;
        }
        Set<Long> presentIds = present.stream().map(Vehicle::id).collect(Collectors.toSet());
        boolean doctor = present.stream().anyMatch(v -> hasRole(v, DOCTOR));
        if (triage(missionId, list, present)) {
            list = persons.atScene(missionId);
        }
        if (doctor && list.stream().anyMatch(Person::rendezvous)) {
            persons.cancelRendezvous(missionId);
            list = persons.atScene(missionId);
        }
        // Je Spieler, wie viele Notärzte noch kommen. Jeder reicht für ein Rendezvous.
        Map<Long, Integer> coming = new HashMap<>();
        boolean abandoned = false;
        Map<Long, Integer> occupied = persons.atPosts(missionId);
        Set<Long> grounded = grounded(present, list.get(0));
        List<Person> waiting = new ArrayList<>();
        List<Person> stuck = new ArrayList<>();
        for (Person p : list) {
            if (p.state() == State.WAITING) {
                waiting.add(p);
            } else if (p.rendezvous() && !doctor && presentIds.contains(p.vehicleId()) && !doctorComing(p, coming)) {
                abandonRendezvous(p, now);
                abandoned = true;
            } else if (!presentIds.contains(p.vehicleId()) || p.waitsForDoctor() && !doctor) {
                if (p.state() == State.READY) {
                    radio.markHandled(p.vehicleId());
                }
                long remaining = p.treatedUntil() == null ? 0
                        : Math.max(0, Duration.between(now, p.treatedUntil()).toMillis());
                persons.interrupt(p.id(), remaining);
                waiting.add(persons.find(p.id()).orElseThrow());
            } else {
                occupied.merge(p.vehicleId(), 1, Integer::sum);
                if (p.state() == State.READY && p.needsTransport() && grounded.contains(p.vehicleId())) {
                    stuck.add(p);
                }
            }
        }
        if (abandoned) {
            // Die Fahrzeuge sind wieder frei und stehen gleich anderen zur Verfügung.
            update(missionId, now);
            return;
        }
        // Schwere Fälle zuerst, außer der Spieler zieht jemanden vor.
        Comparator<Person> order = Comparator.comparing((Person p) -> !p.urgent()).thenComparing(Person::severity).thenComparing(Person::id);
        waiting.sort(order);
        for (Person p : waiting) {
            if (p.waitsForDoctor() && !doctor) {
                continue;
            }
            // Mit Sprechwunsch wartet ein Fahrzeug schon auf sein Ziel und nimmt niemanden mehr auf.
            present.stream().filter(v -> v.status() == 4 && hasRole(v, p.role())
                            && occupied.getOrDefault(v.id(), 0) < type(v).persons())
                    // Ein Hubschrauber, der nirgends landen kann, nimmt jemanden für die Klinik nur mit, wenn sonst niemand da ist.
                    .min(Comparator.comparing((Vehicle v) -> p.needsTransport() && grounded.contains(v.id())))
                    .ifPresent(v -> {
                        treat(p, v, now.plusMillis(p.remainingMs()));
                        occupied.merge(v.id(), 1, Integer::sum);
                    });
        }
        // Erst wenn alle Wartenden versorgt sind, übernehmen freie RTW die Patienten der Hubschrauber, die nirgends landen können.
        stuck.sort(order);
        for (Person p : stuck) {
            present.stream().filter(v -> !grounded.contains(v.id()) && v.status() == 4 && hasRole(v, p.role())
                    && occupied.getOrDefault(v.id(), 0) < type(v).persons()).findFirst().ifPresent(v -> {
                        handOver(p, now);
                        treat(p, v, now);
                        occupied.merge(v.id(), 1, Integer::sum);
                    });
        }
        persons.atScene(missionId).stream().filter(p -> p.state() == State.WAITING && p.assessed() && p.condition() != null
                && p.remainingMs() > 0 && p.worsensAt() == null && p.worsened() < MAX_WORSENED).forEach(p -> {
            Instant at = now.plus(Duration.ofMinutes(settings.getLong("patients.worsenMinutes") * p.severity()));
            persons.worsensAt(p.id(), at);
            jobs.schedule(WORSEN_JOB, p.id(), at);
        });
        requestDestinations(missionId, present, now);
    }

    /** Hubschrauber, die mit Patienten kein Krankenhaus anfliegen können, weil überall der Landeplatz fehlt. */
    private Set<Long> grounded(List<Vehicle> present, Person person) {
        return present.stream().filter(v -> type(v).isAirborne() && hasRole(v, PATIENT_ROLE)
                && places(v.userId(), person).stream().noneMatch(buildings::canLand)).map(Vehicle::id).collect(Collectors.toSet());
    }

    /** Eigene und Verbundsgebäude, bei freigegebenen Einsätzen auch die des Spielers, dem der Einsatz gehört. */
    List<Building> places(long userId, Person person) {
        return missions.find(person.missionId()).map(m -> places(userId, m)).orElseGet(() -> buildings.usableBy(userId));
    }

    List<Building> places(long userId, Mission mission) {
        List<Building> result = new ArrayList<>(buildings.usableBy(userId));
        if (mission.userId() != userId && !mission.major()) {
            result.addAll(buildings.ofUser(mission.userId()));
        }
        return result;
    }

    void treat(Person person, Vehicle vehicle, Instant until) {
        persons.treat(person.id(), vehicle.id(), until);
        jobs.schedule(TREATED_JOB, person.id(), until);
    }

    private boolean doctorComing(Person person, Map<Long, Integer> left) {
        long owner = vehicles.find(person.vehicleId()).orElseThrow().userId();
        left.computeIfAbsent(owner, id -> rendezvous.coming(person.missionId(), id).size());
        return left.merge(owner, -1, Integer::sum) >= 0;
    }

    /** Der Notarzt kommt nicht mehr. Ohne ihn fährt niemand los, ein neuer muss zur Einsatzstelle oder zu einem neuen Treffpunkt. */
    private void abandonRendezvous(Person person, Instant now) {
        Vehicle carrier = vehicles.find(person.vehicleId()).orElseThrow();
        long left = person.treatedUntil() == null ? 0 : Duration.between(now, person.treatedUntil()).toMillis();
        persons.interrupt(person.id(), Math.max(0, left));
        radio.markHandled(carrier.id());
        if (carrier.status() == 5) {
            vehicles.update(carrier, 4, carrier.missionId(), carrier.positionAt(now), null, null, null);
            events.publishEvent(new VehicleChanged(carrier.userId(), carrier.id()));
        }
        radio.send(carrier.userId(), carrier.id(), person.missionId(), 4, "Das Rendezvous fällt aus, der Notarzt ist nicht mehr unterwegs. Wir brauchen einen neuen");
    }

    /** Ein RTW ist da: Der wartende Hubschrauber gibt ihm den Patienten und ist wieder frei. */
    private void handOver(Person person, Instant now) {
        Vehicle helicopter = vehicles.find(person.vehicleId()).orElseThrow();
        persons.interrupt(person.id(), 0);
        if (!persons.allOfVehicle(helicopter.id(), State.READY).isEmpty()) {
            // Der nächste Patient an Bord wartet weiter, der Sprechwunsch bleibt bestehen.
            return;
        }
        radio.markHandled(helicopter.id());
        if (helicopter.status() == 5) {
            vehicles.update(helicopter, 4, helicopter.missionId(), helicopter.positionAt(now), null, null, null);
            radio.send(helicopter.userId(), helicopter.id(), person.missionId(), 4, "Patient an den RTW übergeben, wieder frei an der Einsatzstelle");
            events.publishEvent(new VehicleChanged(helicopter.userId(), helicopter.id()));
        }
    }

    /** Ist ein Behandlungsplatz abgebaut oder abgefahren, müssen die Patienten von dort in eine Klinik. */
    private void clearLostPosts(long missionId, List<Vehicle> present) {
        List<Person> lying = persons.onPosts(missionId);
        if (lying.isEmpty()) {
            return;
        }
        Set<Long> posts = present.stream().filter(Vehicle::post).map(Vehicle::id).collect(Collectors.toSet());
        lying.stream().filter(p -> !posts.contains(p.postId())).forEach(p -> persons.strand(p.id()));
    }

    /**
     * Der Einsatz endet. Wen ein Behandlungsplatz gerade versorgt, der bleibt dort liegen, bis {@link TreatmentPosts} ihn mit
     * den übrigen in eine Klinik bringen lässt.
     */
    void keepOnPosts(long missionId, Instant now) {
        Set<Long> posts = vehicles.atScene(missionId).stream().filter(Vehicle::post).map(Vehicle::id).collect(Collectors.toSet());
        Instant until = now.plus(Duration.ofMinutes(settings.getLong("treatment.bedMinutes")));
        persons.atScene(missionId).stream().filter(p -> p.state() == State.TREATING && posts.contains(p.vehicleId())).forEach(p -> {
            persons.toPost(p.id(), p.vehicleId(), until);
            jobs.schedule(TransportService.LEAVE_JOB, p.id(), until);
        });
    }

    /** Lässt die Patienten auf den Behandlungsplätzen eines beendeten Einsatzes nach dessen Transaktion abholen. */
    void clearPosts(long missionId, Instant now) {
        if (!persons.onPosts(missionId).isEmpty()) {
            jobs.schedule(TreatmentPosts.CLEAR_JOB, missionId, now);
        }
    }

    /** Die erste Besatzung, die sich um Patienten kümmern kann, verschafft sich einen Überblick. */
    private boolean triage(long missionId, List<Person> list, List<Vehicle> present) {
        List<Person> open = list.stream().filter(p -> p.state() == State.WAITING && !p.assessed()).toList();
        List<Person> prisoners = open.stream().filter(p -> p.kind() == Kind.PRISONER).toList();
        List<Person> fresh = open.stream().filter(p -> p.kind() == Kind.PATIENT).toList();
        boolean police = present.stream().anyMatch(v -> v.status() == 4 && prisoners.stream().anyMatch(p -> hasRole(v, p.role())));
        if (police) {
            persons.assess(missionId, Kind.PRISONER);
        }
        if (fresh.isEmpty()) {
            return police;
        }
        Vehicle first = present.stream().filter(v -> v.status() == 4 && (type(v).org().equals("ems")
                || fresh.stream().anyMatch(p -> hasRole(v, p.role())))).findFirst().orElse(null);
        if (first == null) {
            return police;
        }
        persons.assess(missionId, Kind.PATIENT);
        List<Person> patients = fresh.stream().filter(p -> p.condition() != null).toList();
        if (patients.size() > 1) {
            StringBuilder text = new StringBuilder("Sichtung abgeschlossen:");
            String separator = " ";
            for (int i = 1; i <= 3; i++) {
                int severity = i;
                long count = patients.stream().filter(p -> p.severity() == severity).count();
                if (count > 0) {
                    text.append(separator).append(count).append(' ').append(SEVERITIES.get(i - 1));
                    separator = ", ";
                }
            }
            radio.send(first.userId(), first.id(), missionId, 4, text.toString());
        }
        return true;
    }

    /** Sprechwunsch, sobald ein Fahrzeug alle seine Personen versorgt hat und jemand davon transportiert werden muss. */
    private void requestDestinations(long missionId, List<Vehicle> present, Instant now) {
        Map<Long, List<Person>> aboard = persons.atScene(missionId).stream().filter(p -> p.vehicleId() != null)
                .collect(Collectors.groupingBy(Person::vehicleId));
        for (Vehicle vehicle : present) {
            List<Person> own = aboard.getOrDefault(vehicle.id(), List.of());
            if (vehicle.status() != 4 || own.isEmpty() || own.stream().anyMatch(p -> p.state() != State.READY)) {
                continue;
            }
            vehicles.update(vehicle, 5, vehicle.missionId(), vehicle.positionAt(now), null, null, null);
            if (leavesAlone(vehicle, own)) {
                // Die Route entsteht außerhalb dieser Transaktion.
                jobs.schedule(TransportService.DEPART_JOB, vehicle.id(), now);
            } else {
                askForDestination(vehicle, missionId, own);
            }
            events.publishEvent(new VehicleChanged(vehicle.userId(), vehicle.id()));
        }
    }

    /** Mit angemeldetem Ziel oder nur mit Leichtverletzten, wenn der Spieler das so eingestellt hat. */
    boolean leavesAlone(Vehicle vehicle, List<Person> aboard) {
        return aboard.stream().anyMatch(p -> p.targetId() != null)
                || aboard.stream().allMatch(p -> p.kind() == Kind.PATIENT && p.severity() == 3)
                && users.distributesLightlyInjured(vehicle.userId());
    }

    void askForDestination(Vehicle vehicle, long missionId, List<Person> aboard) {
        radio.send(vehicle.userId(), vehicle.id(), missionId, 5, "Sprechwunsch: Ziel für "
                + (aboard.get(0).kind() == Kind.PATIENT ? "Patiententransport" : "Gefangenentransport")
                + (aboard.size() == 1 ? "" : ", " + aboard.size() + " Personen"));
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
        if (places.stream().noneMatch(b -> b.beds() > 0)) {
            // Mit den fremden Fahrzeugen verschwinden auch deren Behandlungsplätze.
            persons.onPosts(missionId).forEach(p -> persons.setState(p.id(), State.DONE));
        }
        for (Person p : persons.atScene(missionId)) {
            boolean possible = p.kind() == Kind.PATIENT ? places.stream().anyMatch(b -> b.beds() > 0)
                    : hasCells(places);
            if (!p.needsTransport() || possible) {
                continue;
            }
            persons.cancelTransport(p.id());
            if (p.state() == State.READY) {
                persons.leaveVehicle(p.id(), State.DONE);
                Vehicle vehicle = vehicles.find(p.vehicleId()).orElseThrow();
                if (vehicle.status() != 5 || persons.ofVehicle(vehicle.id(), State.READY).isPresent()) {
                    continue;
                }
                radio.markHandled(vehicle.id());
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

    /** Fahrzeugfunktionen, die für alle Personen des Einsatzes nötig waren, auch für schon versorgte. */
    static Map<String, Integer> allNeeds(List<Person> all) {
        Map<String, Integer> result = needs(all);
        if (all.stream().anyMatch(Person::needsDoctor)) {
            result.put(DOCTOR, 1);
        }
        return result;
    }

    /** Wie viel dieses Bedarfs die Fahrzeuge decken. Großraumfahrzeuge zählen für so viele Personen, wie sie aufnehmen. */
    static long covered(Map<String, Integer> needs, List<VehicleType> types) {
        return needs.entrySet().stream().mapToLong(e -> Math.min(e.getValue(), types.stream()
                .filter(t -> t.hasRole(e.getKey())).mapToLong(t -> e.getKey().equals(DOCTOR) ? 1 : t.persons()).sum())).sum();
    }

    /** Fahrzeug, das sich um höchstens {@code persons} der Personen vor Ort kümmern kann. */
    record Carrier(VehicleType type, int persons) {
    }

    /**
     * Mit Sprechwunsch nimmt ein Fahrzeug niemanden mehr auf, dann zählt nur noch, wer schon darin ist.
     *
     * @param lying übergebene Patienten auf dem Behandlungsplatz dieses Fahrzeugs
     */
    static Carrier carrier(Vehicle vehicle, VehicleType type, List<Person> atScene, int lying) {
        return new Carrier(type, vehicle.status() != 5 ? Math.max(0, type.persons() - lying)
                : (int) atScene.stream().filter(p -> Objects.equals(p.vehicleId(), vehicle.id())).count());
    }

    /**
     * Erhöht den Bedarf, wenn für die Personen vor Ort mehr Fahrzeuge fehlen als für die Vorlage. Fahrzeuge, die
     * schon jemanden abtransportiert haben, erfüllen zwar die Vorlage, helfen den übrigen Personen aber nicht.
     * Großraumfahrzeuge zählen dabei für so viele Personen, wie sie aufnehmen.
     *
     * @param template Zahl der Anforderungen aus der Vorlage. Dahinter steht nur, was allein die Personen brauchen
     * @param statuses Auswertung der mit {@link #withNeeds} ergänzten Anforderungen
     * @param here     Fahrzeuge, die sich um Personen kümmern können
     */
    static List<Status> addNeeds(int template, JsonNode requirements, List<Status> statuses, Map<String, Integer> needs,
                                 List<Carrier> here, Catalog catalog) {
        List<Status> result = new ArrayList<>(statuses);
        needs.forEach((role, count) -> {
            int i = indexOf(requirements, role);
            Status s = result.get(i);
            long places = here.stream().filter(u -> u.type().hasRole(role))
                    .mapToLong(u -> role.equals(DOCTOR) ? 1 : u.persons()).sum();
            long missing = Math.max(0, count - places);
            if (i >= template ? missing != s.missing() : missing > s.missing()) {
                result.set(i, new Status(s.type(), s.key(), s.category(), catalog.role(role).labelFor(missing == 0 ? count : missing),
                        s.present() + missing, s.present()));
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

    private Set<String> fleetRoles(long userId, Predicate<Vehicle> counts) {
        Set<String> roles = new HashSet<>();
        staffed(userId, counts).forEach(v -> type(v).capabilities().path("roles")
                .forEach(r -> roles.add(r.asText())));
        return roles;
    }

    private Map<String, Integer> trainings(long userId, Predicate<Vehicle> counts) {
        Map<String, Integer> result = new HashMap<>();
        staffed(userId, counts).forEach(v -> v.trainings().forEach((key, count) -> result.merge(key, count, Integer::sum)));
        return result;
    }

    /** Fahrzeuge ohne Besatzung oder außer Dienst (Status 6, auch bald nach der Rückkehr) können nichts beitragen. */
    private List<Vehicle> staffed(long userId, Predicate<Vehicle> counts) {
        return vehicles.ofUser(userId).stream().filter(v -> v.status() != 6 && !v.offDuty()).filter(counts).toList();
    }

    private static boolean hasCells(List<Building> places) {
        return places.stream().mapToInt(Building::cells).anyMatch(n -> n > 0);
    }

    boolean hasRole(Vehicle vehicle, String role) {
        return type(vehicle).hasRole(role);
    }

    private Catalog.VehicleType type(Vehicle v) {
        return catalog.equipped(v, v.equipment(), v.crew(), v.trainings());
    }

    private static int count(PersonGroup group) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return group.max() == 0 || random.nextDouble() >= group.probability() ? 0
                : random.nextInt(group.min(), group.max() + 1);
    }

    private static int count(List<Person> list, Kind kind) {
        return (int) list.stream().filter(p -> p.kind() == kind).count();
    }

    /** Das Tempo steht mit dem Einsatz fest, ein späterer Wechsel gilt erst für neue. */
    private static long treatment(PersonGroup group, double tempo) {
        return Math.round(1000 * group.treatmentSeconds() * ThreadLocalRandom.current().nextDouble(0.7, 1.3) / tempo);
    }
}
