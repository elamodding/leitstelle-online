package de.leitstellelive.missions;

import org.springframework.transaction.support.TransactionTemplate;
import de.leitstellelive.moderation.TextFilter;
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
import de.leitstellelive.missions.PersonRepository.Person;
import de.leitstellelive.radio.RadioService;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.speech.Speaker;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.LongUnaryOperator;
import java.util.stream.Stream;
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

    public enum Question {
        LOCATION, WHAT, COUNT, INJURIES, AGE, CONSCIOUSNESS, BREATHING, HISTORY, MEDICATION, CALLER, CALLBACK
    }

    /** Felder des Einsatzprotokolls, das der Spieler während des Gesprächs führt. */
    public enum Field { ADDRESS, CALLBACK, WHAT, COUNT, AGE, CONDITION, HISTORY, MEDICATION, NOTES }

    /** Auswahlmöglichkeit mit den Werten, die der Einsatz bei dieser Einstufung hätte. */
    record Option(String key, String keyword, String org, JsonNode requirements, long credits, int durationSeconds) {
    }

    /**
     * Ein Wortwechsel.
     *
     * @param topics worüber der Anrufer dabei Auskunft gibt, kann leer sein
     * @param said   eigene Worte des Spielers, {@code null} bei einer vorgegebenen Frage
     * @param reply  Antwort des Anrufers, {@code null} bei einer vorgegebenen Frage
     */
    record Turn(List<Question> topics, String said, String reply) {
    }

    /**
     * Beim Anlegen des Einsatzes festgeschrieben, Änderungen an den Vorlagen wirken nicht mehr.
     *
     * @param truth      Schlüssel der richtigen Vorlage
     * @param asked      bereits gestellte Fragen in ihrer Reihenfolge
     * @param chosen     Einstufung des Spielers, sonst {@code null}
     * @param escalation beginnt erst mit der Einstufung zu laufen
     * @param answered   der Spieler hat abgehoben, vorher klingelt es nur
     * @param protocol   Notizen des Spielers
     * @param talk       das Gespräch in seiner Reihenfolge
     */
    record Call(String truth, String opening, Map<Question, String> answers, List<Question> asked,
                List<Option> options, Option chosen, Escalation escalation, Boolean answered,
                Map<Field, String> protocol, List<Turn> talk) {
        /** Notrufe aus früheren Versionen kennen weder Klingeln noch Protokoll noch eigene Fragen. */
        Call {
            answered = answered == null || answered;
            protocol = protocol == null ? Map.of() : protocol;
            talk = talk == null ? asked.stream().map(q -> new Turn(List.of(q), null, null)).toList() : talk;
        }

        String reply(Turn turn) {
            return turn.reply() != null ? turn.reply() : answers.getOrDefault(turn.topics().get(0), "Das weiß ich nicht.");
        }

        Call pickedUp() {
            return new Call(truth, opening, answers, asked, options, chosen, escalation, true, protocol, talk);
        }

        Call with(Turn turn) {
            List<Question> nowAsked = new ArrayList<>(asked);
            turn.topics().stream().filter(q -> !asked.contains(q)).forEach(nowAsked::add);
            List<Turn> nowTalk = new ArrayList<>(talk);
            nowTalk.add(turn);
            return new Call(truth, opening, answers, nowAsked, options, chosen, escalation, answered, protocol, nowTalk);
        }

        Call with(Option nowChosen) {
            return new Call(truth, opening, answers, asked, options, nowChosen, escalation, answered, protocol, talk);
        }

        Call with(Map<Field, String> nowProtocol) {
            return new Call(truth, opening, answers, asked, options, chosen, escalation, answered, nowProtocol, talk);
        }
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
    private final PatientDetails details;
    private final TextFilter filter;
    private final CallerVoice voice;
    private final TransactionTemplate tx;
    private final ApplicationEventPublisher events;

    EmergencyCalls(MissionRepository missions, PersonRepository persons, VehicleRepository vehicles,
                   RadioService radio, GameSettings settings, JobService jobs, Json json,
                   PatientDetails details, TextFilter filter, CallerVoice voice, TransactionTemplate tx,
                   ApplicationEventPublisher events) {
        this.missions = missions;
        this.persons = persons;
        this.vehicles = vehicles;
        this.radio = radio;
        this.settings = settings;
        this.jobs = jobs;
        this.json = json;
        this.details = details;
        this.filter = filter;
        this.voice = voice;
        this.tx = tx;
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
        List<Person> patients = persons.ofMission(missionId).stream().filter(p -> p.kind() == Kind.PATIENT).toList();
        long injured = patients.size();
        Map<Question, String> answers = new EnumMap<>(Question.class);
        answers.put(Question.LOCATION, settings.text("texts.call.location", "ort", address));
        answers.put(Question.WHAT, script.what());
        answers.put(Question.COUNT, injured == 0 ? script.count() : script.count() + " "
                + settings.text("texts.call.injured", "anzahl", injured == 1 ? "eine Person" : injured + " Personen"));
        answers.put(Question.INJURIES, injured == 0 ? settings.text("texts.call.nobody")
                : script.injuries() == null ? settings.text("texts.call.unknown") : script.injuries());
        answers.put(Question.CALLER, script.caller());
        answers.put(Question.CALLBACK, settings.text("texts.call.callback", "name", nameFor(CallerProfile.of(script.caller(), script.opening())))
                .replace("{nummer}", callbackNumber()));
        if (injured == 0) {
            PatientDetails.QUESTIONS.forEach(q -> answers.put(q, settings.text("texts.call.nobody")));
        } else {
            // Bei mehreren beschreibt der Anrufer den, dem es am schlechtesten geht.
            Integer age = patients.stream().min(Comparator.comparing(Person::severity).thenComparing(Person::id)).map(Person::age).orElse(null);
            answers.putAll(details.answers(template.key(), injured, age));
        }
        missions.setCall(missionId, CallState.RINGING, new Call(template.key(), script.opening(), answers, List.of(),
                options.stream().map(t -> new Option(t.key(), t.keyword(), t.org(),
                        json.read(t.requirementsJson(), JsonNode.class), reward.applyAsLong(t.credits()),
                        t.durationSeconds())).toList(), null, escalation, false, Map.of(), List.of()), null);
    }

    private String nameFor(Speaker speaker) {
        return Stream.generate(settings::randomName).limit(30).filter(n -> CallerProfile.fits(speaker, n)).findFirst()
                .orElseGet(settings::randomName);
    }

    /** Wer am Apparat ist. Bleibt für einen Einsatz immer gleich. */
    static Speaker speaker(long missionId, Call call) {
        Speaker speaker = CallerProfile.of(call.answers().getOrDefault(Question.CALLER, ""), call.opening());
        speaker = speaker != null ? speaker : CallerProfile.byName(call.answers().getOrDefault(Question.CALLBACK, ""));
        return speaker != null ? speaker : missionId % 2 == 0 ? Speaker.FEMALE : Speaker.MALE;
    }

    /** @param text was der Anrufer sagt */
    public record Spoken(Speaker speaker, String text) {
    }

    /** Was der Anrufer zur Begrüßung ({@code line} 0) oder auf die so vielte Frage gesagt hat. */
    @Transactional(readOnly = true)
    public Spoken spoken(long userId, long missionId, int line) {
        Mission mission = missions.find(missionId).filter(m -> m.userId() == userId && m.call() != null && m.call().answered())
                .orElseThrow(() -> ApiException.notFound("Einsatz nicht gefunden."));
        Call call = mission.call();
        if (line < 0 || line > call.talk().size()) {
            throw ApiException.notFound("So weit ist das Gespräch noch nicht.");
        }
        return new Spoken(speaker(missionId, call), line == 0 ? call.opening() : call.reply(call.talk().get(line - 1)));
    }

    /** Aus dem Block, den die Bundesnetzagentur für erfundene Rufnummern freihält. */
    private static String callbackNumber() {
        return "0176 0406 90%02d".formatted(ThreadLocalRandom.current().nextInt(100));
    }

    /** Hebt ab. Erst jetzt schildert der Anrufer, worum es geht. */
    @Transactional
    public void answer(long userId, long missionId) {
        Mission mission = requireRinging(userId, missionId);
        if (!mission.call().answered()) {
            save(userId, missionId, CallState.RINGING, mission.call().pickedUp());
        }
    }

    /** Speichert das Protokoll. Bei freigegebenen Einsätzen liest es der Verbund mit. Es begleitet den Einsatz bis zu seinem Ende. */
    @Transactional
    public void document(long userId, long missionId, Map<Field, String> protocol) {
        Mission mission = missions.lock(missionId).filter(m -> m.userId() == userId && m.call() != null)
                .orElseThrow(() -> ApiException.notFound("Einsatz nicht gefunden."));
        if (mission.state() != State.OPEN || !mission.call().answered()) {
            throw ApiException.conflict("Zu diesem Notruf lässt sich gerade nichts dokumentieren.");
        }
        Map<Field, String> clean = new EnumMap<>(Field.class);
        protocol.forEach((field, text) -> {
            if (text != null && !text.isBlank()) {
                clean.put(field, filter.mask(text.strip()));
            }
        });
        if (!clean.equals(mission.call().protocol())) {
            missions.setProtocol(missionId, clean);
            missions.touch(missionId);
            events.publishEvent(new MissionUpdated(userId, missionId));
        }
    }

    private void save(long userId, long missionId, CallState state, Call call) {
        missions.setCall(missionId, state, call, null);
        missions.touch(missionId);
        events.publishEvent(new MissionUpdated(userId, missionId));
    }

    /** Stellt dem Anrufer eine Frage. Wiederholtes Fragen ändert nichts, nur ein freies Gespräch zählt dabei nicht. */
    @Transactional
    public void ask(long userId, long missionId, Question question) {
        Mission mission = requireConnected(userId, missionId);
        Call call = mission.call();
        if (call.talk().stream().anyMatch(t -> t.said() == null && t.topics().contains(question))) {
            return;
        }
        save(userId, missionId, CallState.RINGING, call.with(new Turn(List.of(question), null, null)));
    }

    /**
     * Sagt dem Anrufer etwas in eigenen Worten. Die Antwort kann von der KI kommen und einige Sekunden dauern, deshalb bleibt
     * so lange keine Transaktion offen.
     */
    public void say(long userId, long missionId, String text) {
        if (!settings.getBoolean("feature.callTalk")) {
            throw ApiException.conflict("Eigene Fragen an den Anrufer sind gerade abgeschaltet.");
        }
        Mission mission = tx.execute(status -> requireTalking(userId, missionId));
        Turn turn = voice.reply(mission.call(), mission.address(), text);
        tx.executeWithoutResult(status ->
                save(userId, missionId, CallState.RINGING, requireTalking(userId, missionId).call().with(turn)));
    }

    private Mission requireTalking(long userId, long missionId) {
        Mission mission = requireConnected(userId, missionId);
        if (mission.call().talk().stream().filter(t -> t.said() != null).count() >= settings.getLong("calls.maxTurns")) {
            throw ApiException.conflict("Der Anrufer hat alles gesagt, was er weiß. Lege jetzt das Stichwort fest.");
        }
        return mission;
    }

    /** Legt das Stichwort fest. Danach lassen sich Fahrzeuge alarmieren. */
    @Transactional
    public void classify(long userId, long missionId, String key) {
        Mission mission = requireConnected(userId, missionId);
        Call call = mission.call();
        if (!call.asked().contains(Question.LOCATION)) {
            throw ApiException.conflict("Frag zuerst, wo Hilfe gebraucht wird.");
        }
        Option chosen = call.options().stream().filter(o -> o.key().equals(key)).findFirst()
                .orElseThrow(() -> ApiException.badRequest("Dieses Stichwort steht nicht zur Auswahl."));
        MissionDevelopment.scheduleEscalation(jobs, missionId, call.escalation(), Sql.now());
        save(userId, missionId, CallState.CLASSIFIED, call.with(chosen));
    }

    /** Ein Disponent nimmt den Notruf an und stuft ihn richtig ein. Ein gewöhnlicher Einsatz bleibt, wie er ist. */
    @Transactional
    public void classifyCorrectly(long missionId) {
        missions.lock(missionId).filter(m -> m.state() == State.OPEN && m.callState() == CallState.RINGING).ifPresent(m -> {
            Call call = m.call();
            MissionDevelopment.scheduleEscalation(jobs, missionId, call.escalation(), Sql.now());
            save(m.userId(), missionId, CallState.CLASSIFIED, call.pickedUp().with(new Turn(List.of(Question.LOCATION), null, null))
                    .with(call.options().stream().filter(o -> o.key().equals(call.truth())).findFirst().orElseThrow()));
        });
    }

    private Mission requireRinging(long userId, long missionId) {
        Mission mission = missions.lock(missionId).filter(m -> m.userId() == userId && !m.major())
                .orElseThrow(() -> ApiException.notFound("Einsatz nicht gefunden."));
        if (mission.state() != State.OPEN || mission.callState() != CallState.RINGING) {
            throw ApiException.conflict("Dieser Notruf ist schon bearbeitet.");
        }
        return mission;
    }

    private Mission requireConnected(long userId, long missionId) {
        Mission mission = requireRinging(userId, missionId);
        if (!mission.call().answered()) {
            throw ApiException.conflict("Nimm zuerst den Anruf an.");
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
            long bonus = mission.unpaid() ? 0
                    : Math.round(mission.credits() * settings.getDouble("calls.bonus"));
            missions.addBonus(id, bonus);
            missions.addReport(id, null, "Notruf richtig eingestuft." + (bonus == 0 ? "" : " Zuschlag: "
                    + String.format(java.util.Locale.GERMAN, "%,d", bonus) + " Credits."), now);
        } else {
            missions.setCall(id, CallState.CONFIRMED, call, false);
            missions.setPreviousKeyword(id, call.chosen().keyword());
            missions.addReport(id, null, "Lage anders als eingestuft: Statt „" + call.chosen().keyword() + "“ ist es „"
                    + mission.keyword() + "“.", now);
            vehicles.atScene(id).stream().findFirst().ifPresent(v ->
                    radio.send(v.userId(), v.id(), id, 4,
                            radio.line("texts.radio.callWrong", "lage", mission.keyword())));
        }
        return missions.find(id).orElseThrow();
    }

    /** Was der Spieler vom Anruf weiß. Nicht gestellte Fragen und die richtige Lösung fehlen. */
    static MissionView.CallView view(Mission mission) {
        Call call = mission.call();
        return new MissionView.CallView(mission.callState(), call.answered(), opening(call),
                call.talk().stream().map(t -> new MissionView.Answer(t.topics(), t.said(), call.reply(t))).toList(),
                mission.callState() == CallState.RINGING && call.answered() ? call.options().stream()
                        .map(o -> new MissionView.Choice(o.key(), o.keyword(), o.org())).toList() : List.of(),
                call.answered() ? speaker(mission.id(), call) : null);
    }

    /** Solange es klingelt, ist noch nichts bekannt. */
    static String opening(Call call) {
        return call.answered() ? call.opening() : "";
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
