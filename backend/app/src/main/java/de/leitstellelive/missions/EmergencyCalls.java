package de.leitstellelive.missions;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog.CallScript;
import de.leitstellelive.content.Catalog.Escalation;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.MissionUpdated;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.missions.MissionRepository.State;
import de.leitstellelive.missions.PersonRepository.Kind;
import de.leitstellelive.radio.RadioService;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongUnaryOperator;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Notrufabfrage: Der Einsatz geht als Anruf ein, der Spieler stellt Fragen und wählt daraus ein Stichwort. Bis das
 * erste Fahrzeug eintrifft, sieht er nur seine eigene Einstufung samt deren Anforderungen. Ob sie stimmt, verrät der
 * Server vorher nicht.
 */
@Service
public class EmergencyCalls {

    /** Ablauf der Abfrage. Nach CONFIRMED verhält sich der Einsatz wie jeder andere. */
    public enum CallState { RINGING, CLASSIFIED, CONFIRMED }

    public enum Question { LOCATION, WHAT, COUNT, INJURIES, CALLER }

    /** Auswahlmöglichkeit mit den Werten, die der Einsatz bei dieser Einstufung hätte. */
    record Option(String key, String keyword, String org, JsonNode requirements, long credits, int durationSeconds) {
    }

    /**
     * Beim Anlegen des Einsatzes festgeschrieben, Änderungen an den Vorlagen wirken nicht mehr.
     *
     * @param truth      Schlüssel der richtigen Vorlage
     * @param asked      bereits gestellte Fragen in ihrer Reihenfolge
     * @param chosen     Einstufung des Spielers, sonst {@code null}
     * @param escalation beginnt erst mit der Einstufung zu laufen
     */
    record Call(String truth, String opening, Map<Question, String> answers, List<Question> asked,
                List<Option> options, Option chosen, Escalation escalation) {
    }

    static final int MAX_OPTIONS = 6;
    private static final int MIN_OPTIONS = 3;

    private final MissionRepository missions;
    private final PersonRepository persons;
    private final VehicleRepository vehicles;
    private final RadioService radio;
    private final GameSettings settings;
    private final JobService jobs;
    private final Json json;
    private final ApplicationEventPublisher events;

    EmergencyCalls(MissionRepository missions, PersonRepository persons, VehicleRepository vehicles,
                   RadioService radio, GameSettings settings, JobService jobs, Json json,
                   ApplicationEventPublisher events) {
        this.missions = missions;
        this.persons = persons;
        this.vehicles = vehicles;
        this.radio = radio;
        this.settings = settings;
        this.jobs = jobs;
        this.json = json;
        this.events = events;
    }

    /**
     * Stellt die Auswahl zusammen: das richtige Stichwort, dann leicht zu verwechselnde, dann andere derselben
     * Organisation, dann beliebige.
     *
     * @param candidates Vorlagen, die der Spieler bekommen könnte. Andere verrieten sich als falsch
     * @return leer, wenn die Vorlage kein Meldebild hat oder es zu wenig Auswahl gibt
     */
    static List<MissionTemplate> options(MissionTemplate template, List<MissionTemplate> candidates) {
        if (template.call() == null) {
            return List.of();
        }
        List<MissionTemplate> others = new ArrayList<>(candidates);
        Collections.shuffle(others);
        others.sort(java.util.Comparator.comparingInt(t -> template.call().similar().contains(t.key()) ? 0
                : t.org().equals(template.org()) ? 1 : 2));
        List<MissionTemplate> result = new ArrayList<>(List.of(template));
        for (MissionTemplate other : others) {
            if (result.size() < MAX_OPTIONS && result.stream().noneMatch(t -> t.keyword().equals(other.keyword()))) {
                result.add(other);
            }
        }
        Collections.shuffle(result);
        return result.size() < MIN_OPTIONS ? List.of() : result;
    }

    /** Macht aus einem gerade angelegten Einsatz einen Notruf. Die Personen müssen schon feststehen. */
    void open(long missionId, MissionTemplate template, List<MissionTemplate> options, String address,
              Escalation escalation, LongUnaryOperator reward) {
        CallScript script = template.call();
        long injured = persons.ofMission(missionId).stream().filter(p -> p.kind() == Kind.PATIENT).count();
        Map<Question, String> answers = new EnumMap<>(Question.class);
        answers.put(Question.LOCATION, settings.text("texts.call.location", "ort", address));
        answers.put(Question.WHAT, script.what());
        answers.put(Question.COUNT, injured == 0 ? script.count() : script.count() + " "
                + settings.text("texts.call.injured", "anzahl", injured == 1 ? "eine Person" : injured + " Personen"));
        answers.put(Question.INJURIES, injured == 0 ? settings.text("texts.call.nobody")
                : script.injuries() == null ? settings.text("texts.call.unknown") : script.injuries());
        answers.put(Question.CALLER, script.caller());
        missions.setCall(missionId, CallState.RINGING, new Call(template.key(), script.opening(), answers, List.of(),
                options.stream().map(t -> new Option(t.key(), t.keyword(), t.org(),
                        json.read(t.requirementsJson(), JsonNode.class), reward.applyAsLong(t.credits()),
                        t.durationSeconds())).toList(), null, escalation), null);
    }

    /** Stellt dem Anrufer eine Frage. Wiederholtes Fragen ändert nichts. */
    @Transactional
    public void ask(long userId, long missionId, Question question) {
        Mission mission = requireRinging(userId, missionId);
        Call call = mission.call();
        if (call.asked().contains(question)) {
            return;
        }
        List<Question> asked = new ArrayList<>(call.asked());
        asked.add(question);
        missions.setCall(missionId, CallState.RINGING, new Call(call.truth(), call.opening(), call.answers(), asked,
                call.options(), null, call.escalation()), null);
        missions.touch(missionId);
        events.publishEvent(new MissionUpdated(userId, missionId));
    }

    /** Legt das Stichwort fest. Danach lassen sich Fahrzeuge alarmieren. */
    @Transactional
    public void classify(long userId, long missionId, String key) {
        Mission mission = requireRinging(userId, missionId);
        Call call = mission.call();
        if (!call.asked().contains(Question.LOCATION)) {
            throw ApiException.conflict("Frag zuerst, wo Hilfe gebraucht wird.");
        }
        Option chosen = call.options().stream().filter(o -> o.key().equals(key)).findFirst()
                .orElseThrow(() -> ApiException.badRequest("Dieses Stichwort steht nicht zur Auswahl."));
        missions.setCall(missionId, CallState.CLASSIFIED, new Call(call.truth(), call.opening(), call.answers(),
                call.asked(), call.options(), chosen, call.escalation()), null);
        MissionDevelopment.scheduleEscalation(jobs, missionId, call.escalation(), Sql.now());
        missions.touch(missionId);
        events.publishEvent(new MissionUpdated(userId, missionId));
    }

    private Mission requireRinging(long userId, long missionId) {
        Mission mission = missions.lock(missionId).filter(m -> m.userId() == userId && !m.major())
                .orElseThrow(() -> ApiException.notFound("Einsatz nicht gefunden."));
        if (mission.state() != State.OPEN || mission.callState() != CallState.RINGING) {
            throw ApiException.conflict("Dieser Notruf ist schon bearbeitet.");
        }
        return mission;
    }

    /** Vor der Einstufung ist mit dem Einsatz noch nichts anzufangen. */
    static void requireClassified(Mission mission) {
        if (mission.callState() == CallState.RINGING) {
            throw ApiException.conflict("Nimm zuerst den Notruf an und lege das Stichwort fest.");
        }
    }

    /**
     * Klärt die Lage auf: bei der ersten Ankunft, wenn sie sich verschärft oder wenn das Team eingreift. Eine
     * richtige Einstufung bringt den Zuschlag. Der Einsatz muss gesperrt sein.
     *
     * @return der aktuelle Stand des Einsatzes
     */
    Mission reveal(Mission mission, Instant now) {
        long id = mission.id();
        if (!mission.isUnclear()) {
            return mission;
        }
        Call call = mission.call();
        if (call.chosen() == null) {
            missions.setCall(id, CallState.CONFIRMED, call, null);
            MissionDevelopment.scheduleEscalation(jobs, id, call.escalation(), now);
        } else if (call.chosen().key().equals(call.truth())) {
            missions.setCall(id, CallState.CONFIRMED, call, true);
            long bonus = "TEST".equals(mission.special()) ? 0
                    : Math.round(mission.credits() * settings.getDouble("calls.bonus"));
            missions.addBonus(id, bonus);
            missions.addReport(id, null, "Notruf richtig eingestuft." + (bonus == 0 ? "" : " Zuschlag: "
                    + String.format(java.util.Locale.GERMAN, "%,d", bonus) + " Credits."), now);
        } else {
            missions.setCall(id, CallState.CONFIRMED, call, false);
            missions.setPreviousKeyword(id, call.chosen().keyword());
            missions.addReport(id, null, "Lage anders als eingestuft: Statt „" + call.chosen().keyword() + "“ ist es „"
                    + mission.keyword() + "“.", now);
            vehicles.ofMission(id).stream().filter(Vehicle::atScene).findFirst().ifPresent(v ->
                    radio.send(v.userId(), v.id(), id, 4,
                            settings.text("texts.radio.callWrong", "lage", mission.keyword())));
        }
        return missions.find(id).orElseThrow();
    }

    /** Was der Spieler vom Anruf weiß. Nicht gestellte Fragen und die richtige Lösung fehlen. */
    static MissionView.CallView view(Mission mission) {
        Call call = mission.call();
        return new MissionView.CallView(mission.callState(), call.opening(),
                call.asked().stream().map(q -> new MissionView.Answer(q, call.answers().get(q))).toList(),
                mission.callState() == CallState.RINGING ? call.options().stream()
                        .map(o -> new MissionView.Choice(o.key(), o.keyword(), o.org())).toList() : List.of());
    }

    /** Vor der Frage nach dem Ort ist nur die ungefähre Handyortung bekannt, auf etwa einen Kilometer genau. */
    static LatLon knownPosition(Mission mission) {
        return knowsLocation(mission) ? mission.position()
                : new LatLon(Math.round(mission.position().lat() * 100) / 100.0,
                        Math.round(mission.position().lon() * 100) / 100.0);
    }

    static boolean knowsLocation(Mission mission) {
        return mission.callState() != CallState.RINGING || mission.call().asked().contains(Question.LOCATION);
    }
}
