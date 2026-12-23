package de.leitstellelive.missions;

import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.MissionUpdated;
import de.leitstellelive.core.GameEvents.VehicleArrived;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.missions.MissionRepository.State;
import de.leitstellelive.radio.RadioService.RadioMessage;
import de.leitstellelive.radio.RadioService.Request;
import de.leitstellelive.radio.RadioService;
import de.leitstellelive.users.UserService;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lagemeldungen von der Einsatzstelle: Wer das eingestellt hat, bekommt zu jedem Einsatz bis zu zwei Sprechwünsche.
 * Erst wenn der Spieler antwortet, entsteht der Text, er passt also immer zum aktuellen Stand. Das Fahrzeug selbst
 * bleibt in Status 4, damit Abarbeitung, Rückalarm und Transporte davon unberührt sind.
 */
@Service
public class SituationReports {

    static final String JOB = "mission.situation";
    private static final int FIRST_MIN_SECONDS = 8;
    private static final int FIRST_MAX_SECONDS = 20;
    /** So lange nach der ersten Meldung kommt frühestens die zweite. */
    private static final int PAUSE_SECONDS = 45;
    private static final int MAX_REPORTS = 2;

    private final MissionService service;
    private final MissionRepository missions;
    private final PersonRepository persons;
    private final VehicleRepository vehicles;
    private final RequirementRules rules;
    private final ReportTexts texts;
    private final Catalog catalog;
    private final GameSettings settings;
    private final RadioService radio;
    private final UserService users;
    private final JobService jobs;
    private final ApplicationEventPublisher events;

    SituationReports(MissionService service, MissionRepository missions, PersonRepository persons,
                     VehicleRepository vehicles, RequirementRules rules, ReportTexts texts, Catalog catalog,
                     GameSettings settings, RadioService radio, UserService users, JobService jobs,
                     ApplicationEventPublisher events) {
        this.service = service;
        this.missions = missions;
        this.persons = persons;
        this.vehicles = vehicles;
        this.rules = rules;
        this.texts = texts;
        this.catalog = catalog;
        this.settings = settings;
        this.radio = radio;
        this.users = users;
        this.jobs = jobs;
        this.events = events;
    }

    /** Läuft in der Transaktion der Ankunft. */
    @EventListener
    void arrived(VehicleArrived event) {
        if (users.wantsSituationReports(event.userId())) {
            // Ein Rest aus dem vorigen Einsatz des Fahrzeugs soll die neue Meldung nicht aufhalten.
            jobs.cancelUnique(JOB, event.vehicleId());
            jobs.scheduleUnique(JOB, event.vehicleId(), Instant.now().plusSeconds(
                    ThreadLocalRandom.current().nextLong(FIRST_MIN_SECONDS, FIRST_MAX_SECONDS + 1)));
        }
    }

    /** @return wann dieses Fahrzeug an die nächste Meldung denken soll, sonst {@code null} */
    @Transactional
    public Instant announce(long vehicleId) {
        Vehicle vehicle = vehicles.find(vehicleId).orElse(null);
        if (vehicle == null || vehicle.status() != 4 || vehicle.missionId() == null
                || !users.wantsSituationReports(vehicle.userId())) {
            return null;
        }
        Mission mission = missions.lock(vehicle.missionId()).orElse(null);
        if (mission == null || mission.state() != State.OPEN) {
            return null;
        }
        Instant now = Sql.now();
        List<RadioMessage> earlier = radio.requests(vehicle.userId(), mission.id());
        if (!earlier.isEmpty()) {
            RadioMessage last = earlier.get(0);
            if (earlier.size() >= MAX_REPORTS || !last.handled()
                    || last.createdAt().isAfter(now.minusSeconds(PAUSE_SECONDS))) {
                return null;
            }
        }
        Vehicle speaker = speaker(vehicle.userId(), mission.id()).orElse(null);
        if (speaker == null) {
            return null;
        }
        boolean first = earlier.isEmpty();
        radio.announce(vehicle.userId(), speaker.id(), mission.id(), settings.text("texts.radio.request"),
                first ? Request.SITUATION : Request.PROGRESS);
        return first ? next(mission, now) : null;
    }

    /** Die zweite Meldung kommt etwa zur Hälfte der übrigen Arbeit. */
    private static Instant next(Mission mission, Instant now) {
        long rest = mission.workEndsAt() == null ? mission.workRemainingMs()
                : Duration.between(now, mission.workEndsAt()).toMillis();
        return now.plusMillis(Math.max((PAUSE_SECONDS + 5) * 1000L, rest / 2));
    }

    /** Wer führt, funkt: ein Führungsfahrzeug, sonst das Fahrzeug mit der größten Besatzung. */
    private Optional<Vehicle> speaker(long userId, long missionId) {
        return vehicles.ofMission(missionId).stream().filter(v -> v.userId() == userId && v.status() == 4)
                .max(Comparator.<Vehicle>comparingInt(v -> "command".equals(type(v).icon()) ? 1 : 0)
                        .thenComparingInt(Vehicle::crew).thenComparing(Vehicle::id, Comparator.reverseOrder()));
    }

    private VehicleType type(Vehicle vehicle) {
        return catalog.vehicleType(vehicle.typeId());
    }

    /** „Kommen“: Der Spieler hört sich die Meldung an. Sie steht danach im Funk und im Einsatzverlauf. */
    @Transactional
    public void answer(long userId, long messageId) {
        Long missionId = radio.find(messageId).filter(m -> m.userId() == userId && m.request() != null)
                .orElseThrow(() -> ApiException.notFound("Funkmeldung nicht gefunden.")).missionId();
        // Reihenfolge der Sperren wie überall: erst der Einsatz.
        Mission mission = missionId == null ? null : missions.lock(missionId).orElse(null);
        RadioMessage request = radio.takeRequest(userId, messageId)
                .orElseThrow(() -> ApiException.conflict("Dieser Sprechwunsch ist bereits erledigt."));
        if (mission == null || mission.state() != State.OPEN) {
            return;
        }
        String text = describe(mission, request);
        radio.send(userId, request.vehicleId(), mission.id(), 4, text);
        missions.addReport(mission.id(), null, request.callsign() + ": " + text, Sql.now());
        missions.touch(mission.id());
        events.publishEvent(new MissionUpdated(mission.userId(), mission.id()));
    }

    private String describe(Mission mission, RadioMessage request) {
        List<Vehicle> here = vehicles.ofMission(mission.id()).stream().filter(Vehicle::atScene).toList();
        List<String> missing = rules.evaluate(mission.requirements(), service.units(here)).stream()
                .filter(s -> s.missing() > 0).map(s -> s.missing() + " " + s.label()).toList();
        long waiting = persons.atScene(mission.id()).size();
        return texts.compose(mission.org(), mission.keyword(), mission.address(),
                request.request() == Request.PROGRESS, waiting, missing);
    }

    @Component
    static class SituationHandler implements JobHandler {

        private final SituationReports reports;

        SituationHandler(SituationReports reports) {
            this.reports = reports;
        }

        @Override
        public String type() {
            return JOB;
        }

        @Override
        public Instant run(long vehicleId) {
            return reports.announce(vehicleId);
        }
    }
}
