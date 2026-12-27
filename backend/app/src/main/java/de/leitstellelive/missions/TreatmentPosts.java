package de.leitstellelive.missions;

import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog.PersonGroup;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.missions.PersonRepository.Kind;
import de.leitstellelive.missions.PersonRepository.Person;
import de.leitstellelive.missions.PersonRepository.State;
import de.leitstellelive.radio.RadioService;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Mobiler Behandlungsplatz: Ein GW-San baut ihn an der Einsatzstelle auf. Dort versorgt seine Besatzung Patienten, und andere
 * Fahrzeuge übergeben ihre wie in einem Krankenhaus. Mit der Abfahrt des Fahrzeugs ist er wieder weg.
 */
@Service
public class TreatmentPosts implements JobHandler {

    static final String CLEAR_JOB = "treatment.clear";
    private static final String TRANSFER = "Krankentransport vom Behandlungsplatz";

    private final MissionRepository missions;
    private final MissionService service;
    private final PersonRepository persons;
    private final PersonCare care;
    private final VehicleRepository vehicles;
    private final Catalog catalog;
    private final RadioService radio;
    private final GameSettings settings;
    private final JobService jobs;
    private final ApplicationEventPublisher events;

    TreatmentPosts(MissionRepository missions, MissionService service, PersonRepository persons, PersonCare care, VehicleRepository vehicles, Catalog catalog,
                   RadioService radio, GameSettings settings, JobService jobs, ApplicationEventPublisher events) {
        this.missions = missions;
        this.service = service;
        this.persons = persons;
        this.care = care;
        this.vehicles = vehicles;
        this.catalog = catalog;
        this.radio = radio;
        this.settings = settings;
        this.jobs = jobs;
        this.events = events;
    }

    @Transactional
    public void build(long userId, long vehicleId) {
        change(userId, vehicleId, (mission, vehicle) -> {
            int places = catalog.vehicleType(vehicle.typeId()).treatmentPlaces();
            if (places == 0) {
                throw ApiException.badRequest("Dieses Fahrzeug kann keinen Behandlungsplatz aufbauen.");
            }
            if (!settings.getBoolean("feature.treatmentPosts")) {
                throw ApiException.conflict("Behandlungsplätze sind derzeit abgeschaltet.");
            }
            if (mission.keyword().equals(TRANSFER)) {
                throw ApiException.conflict("Diese Patienten müssen in eine Klinik, ein weiterer Behandlungsplatz hilft ihnen nicht.");
            }
            if (vehicle.postAt() != null) {
                throw ApiException.conflict("Dieses Fahrzeug hat hier schon einen Behandlungsplatz.");
            }
            long patients = persons.ofMission(mission.id()).stream().filter(p -> p.kind() == Kind.PATIENT).count();
            long needed = settings.getLong("treatment.minPatients");
            if (!mission.major() && !mission.global() && patients < needed) {
                throw ApiException.conflict("Ein Behandlungsplatz lohnt sich erst bei Großschadenslagen oder ab " + needed + " Patienten.");
            }
            Instant ready = Sql.now().plus(Duration.ofMinutes(settings.getLong("treatment.setupMinutes")));
            vehicles.setPost(vehicleId, ready);
            jobs.schedule(type(), vehicleId, ready);
            radio.send(userId, vehicleId, mission.id(), 4, "Wir bauen einen Behandlungsplatz für " + places + " Patienten auf");
        });
    }

    /** Wen die Besatzung hier gerade versorgt, der wartet dann auf ein anderes Fahrzeug. */
    @Transactional
    public void dismantle(long userId, long vehicleId) {
        change(userId, vehicleId, (mission, vehicle) -> {
            if (vehicle.postAt() == null) {
                throw ApiException.conflict("Hier steht kein Behandlungsplatz.");
            }
            Instant now = Sql.now();
            persons.allOfVehicle(vehicleId, State.TREATING).forEach(p -> persons.interrupt(p.id(),
                    Math.max(0, Duration.between(now, p.treatedUntil()).toMillis())));
            vehicles.setPost(vehicleId, null);
            radio.send(userId, vehicleId, mission.id(), 4, "Behandlungsplatz abgebaut");
        });
    }

    private void change(long userId, long vehicleId, BiConsumer<Mission, Vehicle> action) {
        Vehicle known = require(userId, vehicleId);
        Mission mission = missions.lock(known.missionId()).orElseThrow(TreatmentPosts::notThere);
        Vehicle vehicle = vehicles.lock(vehicleId).orElseThrow(TreatmentPosts::notThere);
        if (!known.missionId().equals(vehicle.missionId()) || vehicle.status() != 4) {
            throw notThere();
        }
        action.accept(mission, vehicle);
        service.evaluate(mission.id(), Sql.now());
        events.publishEvent(new VehicleChanged(userId, vehicleId));
    }

    private Vehicle require(long userId, long vehicleId) {
        Vehicle vehicle = vehicles.find(vehicleId).filter(v -> v.userId() == userId)
                .orElseThrow(() -> ApiException.notFound("Fahrzeug nicht gefunden."));
        if (vehicle.missionId() == null || vehicle.status() != 4) {
            throw notThere();
        }
        return vehicle;
    }

    private static ApiException notThere() {
        return ApiException.conflict("Das geht nur, wenn das Fahrzeug an der Einsatzstelle steht.");
    }

    @Override
    public String type() {
        return "treatment.post";
    }

    /**
     * Der Einsatz ist zu Ende und die Fahrzeuge rücken ab. Wer noch auf einem Behandlungsplatz lag, wird nicht weiter behandelt und kommt
     * mit einem Krankentransport in die nächste Klinik. Um ihn kümmert sich, wem der Platz gehörte.
     */
    @Transactional
    public void clear(long missionId) {
        Mission ended = missions.lock(missionId).filter(m -> m.state() != MissionRepository.State.OPEN).orElse(null);
        if (ended == null) {
            return;
        }
        Map<Long, List<Person>> byPost = persons.onPosts(missionId).stream().collect(Collectors.groupingBy(Person::postId, TreeMap::new, Collectors.toList()));
        byPost.forEach((post, lying) -> {
            Vehicle vehicle = vehicles.find(post).orElseThrow();
            String count = lying.size() == 1 ? "Ein Patient wurde" : lying.size() + " Patienten wurden";
            if (ended.unpaid() || !care.canTransport(vehicle.userId())) {
                lying.forEach(p -> persons.setState(p.id(), State.DONE));
                radio.send(vehicle.userId(), post, null, 1, "Behandlungsplatz aufgelöst. " + count + " noch behandelt und von Kräften aus der Umgebung übernommen");
                return;
            }
            long id = service.create(vehicle.userId(), transfer(lying.size()), ended.position(), ended.address());
            missions.reduceCredits(id, ended.creditsFactor());
            lying.forEach(p -> {
                persons.strand(p.id());
                persons.moveTo(p.id(), id, vehicle.userId());
            });
            radio.send(vehicle.userId(), post, id, 1, "Behandlungsplatz aufgelöst. " + count + " noch behandelt, bitte KTW für den Transport in die Klinik schicken");
        });
    }

    private MissionTemplate transfer(int patients) {
        return new MissionTemplate(0, "behandlungsplatz-transport", TRANSFER,
                (patients == 1 ? "Ein Patient lag" : patients + " Patienten lagen") + " beim Ende des Einsatzes noch auf dem Behandlungsplatz. Die Behandlung dort ist eingestellt, "
                        + "jetzt geht es mit dem KTW in die nächste Klinik. Auch ein RTW kann fahren.",
                "ems", "[]", 60, settings.getLong("treatment.clearCredits"), null, List.of(), 1, List.of(), List.of(), PersonGroup.NONE, PersonGroup.NONE, null);
    }

    @Component
    static class ClearHandler implements JobHandler {

        private final TreatmentPosts posts;

        ClearHandler(TreatmentPosts posts) {
            this.posts = posts;
        }

        @Override
        public String type() {
            return CLEAR_JOB;
        }

        @Override
        public Instant run(long missionId) {
            posts.clear(missionId);
            return null;
        }
    }

    /** Der Platz steht: Ab jetzt nimmt er Patienten auf. */
    @Override
    @Transactional
    public Instant run(long vehicleId) {
        Vehicle known = vehicles.find(vehicleId).orElse(null);
        // Inzwischen abgebaut, abgefahren oder an anderer Stelle neu begonnen, dann gilt der spätere Job.
        if (known == null || known.missionId() == null || !known.post() || missions.lock(known.missionId()).isEmpty()) {
            return null;
        }
        Vehicle vehicle = vehicles.lock(vehicleId).orElseThrow();
        if (!vehicle.post() || !known.missionId().equals(vehicle.missionId())) {
            return null;
        }
        radio.send(vehicle.userId(), vehicleId, vehicle.missionId(), 4, "Behandlungsplatz steht, "
                + catalog.vehicleType(vehicle.typeId()).treatmentPlaces() + " Plätze frei");
        service.evaluate(vehicle.missionId(), Sql.now());
        events.publishEvent(new VehicleChanged(vehicle.userId(), vehicleId));
        return null;
    }
}
