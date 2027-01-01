package de.leitstellelive.missions;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog.Escalation;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog.Reinforcement;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.missions.MissionRepository.State;
import de.leitstellelive.radio.RadioService;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleRepository;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lageentwicklung: Eskalation und Nachforderungen. Ob beides eintritt, wird beim Entstehen des Einsatzes
 * ausgewürfelt und gespeichert, der Zeitpunkt ist ein geplanter Job.
 */
@Service
public class MissionDevelopment {

    static final String ESCALATE_JOB = "mission.escalate";
    static final String REINFORCE_JOB = "mission.reinforce";
    /** Ruht die Abarbeitung gerade, wird die Nachforderung nach dieser Zeit erneut geprüft. */
    private static final int RETRY_SECONDS = 30;
    private static final double MIN_WORK_AFTER_ESCALATION = 0.3;

    private final MissionService service;
    private final MissionRepository missions;
    private final Memberships memberships;
    private final VehicleRepository vehicles;
    private final BuildingService buildings;
    private final RequirementRules rules;
    private final PersonCare care;
    private final EmergencyCalls calls;
    private final Catalog catalog;
    private final GameSettings settings;
    private final RadioService radio;
    private final Json json;
    private final JobService jobs;

    MissionDevelopment(MissionService service, Memberships memberships, MissionRepository missions, VehicleRepository vehicles,
                       BuildingService buildings, RequirementRules rules, PersonCare care, EmergencyCalls calls, Catalog catalog,
                       GameSettings settings, RadioService radio, Json json, JobService jobs) {
        this.service = service;
        this.memberships = memberships;
        this.missions = missions;
        this.vehicles = vehicles;
        this.buildings = buildings;
        this.rules = rules;
        this.care = care;
        this.calls = calls;
        this.catalog = catalog;
        this.settings = settings;
        this.radio = radio;
        this.json = json;
        this.jobs = jobs;
    }

    static Escalation rollEscalation(MissionTemplate template) {
        return roll(template.escalations(), Escalation::probability, ThreadLocalRandom.current().nextDouble());
    }

    static void scheduleEscalation(JobService jobs, long missionId, Escalation escalation, Instant now) {
        if (escalation != null) {
            jobs.schedule(ESCALATE_JOB, missionId, now.plusMillis(Math.round(
                    1000 * escalation.afterSeconds() * ThreadLocalRandom.current().nextDouble(0.7, 1.3))));
        }
    }

    static Reinforcement rollReinforcement(MissionTemplate template) {
        return roll(template.reinforcements(), Reinforcement::probability, ThreadLocalRandom.current().nextDouble());
    }

    /** @return höchstens ein Eintrag, {@code null} für den Rest der Wahrscheinlichkeit */
    static <T> T roll(List<T> entries, ToDoubleFunction<T> probability, double ticket) {
        for (T entry : entries) {
            ticket -= probability.applyAsDouble(entry);
            if (ticket < 0) {
                return entry;
            }
        }
        return null;
    }

    /** Wandelt den Einsatz um, falls die Lage bis dahin nicht unter Kontrolle ist. */
    @Transactional
    public void escalate(long missionId) {
        // Wie beim Anlegen: Ein Austritt wartet, bis die neuen Patienten feststehen.
        missions.find(missionId).filter(m -> !m.major()).ifPresent(m -> memberships.hold(m.userId()));
        Mission mission = missions.lock(missionId).orElse(null);
        if (mission == null || mission.state() != State.OPEN || mission.escalatesTo() == null) {
            return;
        }
        MissionTemplate target = catalog.missionTemplate(mission.escalatesTo())
                .map(t -> GlobalMissions.scaled(t, mission.scale()))
                .filter(t -> isUnlocked(mission, t)
                        && canFulfil(mission, json.read(t.requirementsJson(), JsonNode.class))).orElse(null);
        // Was sich beim Eintreffen zeigt, gilt auch, wenn das erste Fahrzeug für die gemeldete Lage schon genügt hätte.
        boolean worsened = Surprises.Surprise.WORSENED.name().equals(mission.surprise());
        if (target == null || mission.workEndsAt() != null && !worsened || MissionService.isWorkDone(mission)) {
            missions.cancelEscalation(missionId);
            return;
        }
        Instant now = Sql.now();
        Mission current = mission;
        if (mission.workEndsAt() != null) {
            missions.pauseWork(missionId, mission.remainingAt(now));
            current = missions.find(missionId).orElseThrow();
        }
        if (worsened) {
            missions.addReport(missionId, null, "Die Lage ist schlimmer als gemeldet.", now);
        }
        develop(current, target, rollEscalation(target), now);
    }

    /** Sofortige Eskalation durch das Team, auch während der Abarbeitung. Danach folgt keine weitere von selbst. */
    @Transactional
    public void force(long missionId, String key) {
        turn(missionId, mission -> Stream.concat(catalog.missionTemplates().stream(), catalog.majorTemplates().stream())
                .filter(t -> t.key().equals(key)).findFirst()
                .map(t -> GlobalMissions.scaled(t, mission.scale())).orElseThrow(() -> ApiException.badRequest("Diese Vorlage gibt es nicht.")));
    }

    /**
     * Aus einer Nachschau wird ein neuer Brand mit voller Arbeit.
     *
     * @param small falls der Spieler {@code target} nicht schafft
     */
    @Transactional
    public void flareUp(long missionId, MissionTemplate target, MissionTemplate small) {
        missions.find(missionId).ifPresent(m -> memberships.hold(m.userId()));
        Mission mission = missions.lock(missionId).filter(m -> m.state() == State.OPEN && m.flares()).orElse(null);
        if (mission == null) {
            return;
        }
        missions.setFlares(missionId, false);
        missions.pauseWork(missionId, 1000L * mission.durationSeconds());
        mission = missions.find(missionId).orElseThrow();
        develop(mission, canFulfil(mission, json.read(target.requirementsJson(), JsonNode.class)) ? target : small, null, Sql.now());
    }

    private void turn(long missionId, Function<Mission, MissionTemplate> choose) {
        missions.find(missionId).filter(m -> !m.major()).ifPresent(m -> memberships.hold(m.userId()));
        Mission mission = missions.lock(missionId).filter(m -> m.state() == State.OPEN)
                .orElseThrow(() -> ApiException.notFound("Einsatz nicht gefunden."));
        MissionTemplate target = choose.apply(mission);
        Instant now = Sql.now();
        if (mission.workEndsAt() != null) {
            missions.pauseWork(missionId, mission.remainingAt(now));
            mission = missions.find(missionId).orElseThrow();
        }
        develop(mission, target, null, now);
    }

    private void develop(Mission before, MissionTemplate target, Escalation next, Instant now) {
        // Weitere Anrufer klären auch eine falsche Einstufung auf.
        Mission mission = calls.reveal(before, now);
        long missionId = mission.id();
        // Bereits geleistete Arbeit zählt anteilig weiter. Ein Mindestrest bleibt, sonst gäbe es die höhere
        // Belohnung für wenige Sekunden Arbeit.
        double open = Math.max(MIN_WORK_AFTER_ESCALATION,
                mission.workRemainingMs() / (1000.0 * mission.durationSeconds()));
        long remaining = Math.round(1000 * target.durationSeconds() * open);
        missions.escalate(missionId, target, service.reward(target.credits()), remaining,
                next, rollReinforcement(target));
        if (mission.phases().isEmpty()) {
            service.prepare(missionId, target);
        }
        care.create(mission.userId(), MajorScope.of(mission), missionId, target);
        // Der Zeitpunkt einer alten Nachforderung gilt nicht für die neue Lage.
        jobs.cancelUnique(REINFORCE_JOB, missionId);
        scheduleEscalation(jobs, missionId, next, now);
        missions.addReport(missionId, null,
                "Lage verschärft: aus „" + mission.keyword() + "“ wird „" + target.keyword() + "“.", now);
        onSite(missionId).stream().findFirst().ifPresent(v ->
                radio.send(v.userId(), v.id(), missionId, 4,
                        radio.line("texts.radio.escalated", "lage", target.keyword())));
        service.evaluate(missionId, now);
    }

    /** @return neuer Prüfzeitpunkt, wenn die Abarbeitung gerade ruht */
    @Transactional
    public Instant reinforce(long missionId) {
        Mission mission = missions.lock(missionId).orElse(null);
        Instant now = Sql.now();
        if (mission == null || mission.state() != State.OPEN || mission.reinforcement() == null
                || MissionService.isWorkDone(mission)) {
            return null;
        }
        if (mission.workEndsAt() == null) {
            return now.plusSeconds(RETRY_SECONDS);
        }
        if (!mission.workEndsAt().isAfter(now)) {
            return null;
        }
        if (mission.expiresAt() != null && !mission.expiresAt().isAfter(now)) {
            // Nach dem Ende der Frist hielte jede Pause die Lage endgültig an.
            missions.cancelReinforcement(missionId);
            return null;
        }
        Reinforcement extra = mission.reinforcement();
        JsonNode merged = merge(mission.requirements(), extra.requirements());
        if (!canFulfil(mission, merged) || onlySupply(extra.requirements()) && service.hasBreathingSupply(mission)) {
            missions.cancelReinforcement(missionId);
            return null;
        }
        missions.reinforce(missionId, json.write(merged), service.reward(extra.credits()));
        String wanted = rules.evaluate(extra.requirements(), List.of()).stream()
                .map(s -> s.required() + " " + s.label()).collect(Collectors.joining(", "));
        missions.addReport(missionId, null, extra.text() + " Nachgefordert: " + wanted + ".", now);
        onSite(missionId).stream().findFirst().ifPresent(v ->
                radio.send(v.userId(), v.id(), missionId, 4,
                        radio.line("texts.radio.reinforcement", "kräfte", wanted)));
        service.evaluate(missionId, now);
        return null;
    }

    /** Nur Atemschutz-Nachschub: Wer ihn gleich mitgeschickt hat, muss nichts nachliefern. */
    private static boolean onlySupply(JsonNode requirements) {
        return !requirements.isEmpty() && StreamSupport.stream(requirements.spliterator(), false).allMatch(r -> "GWA".equals(r.path("role").asText()));
    }

    /** Addiert gleichartige Anforderungen, neue Arten kommen hinzu. */
    static JsonNode merge(JsonNode requirements, JsonNode additions) {
        ArrayNode result = requirements.deepCopy();
        for (JsonNode addition : additions) {
            boolean found = false;
            for (JsonNode existing : result) {
                if (kind(existing).equals(kind(addition))) {
                    String field = amountField(existing);
                    ((ObjectNode) existing).put(field, existing.get(field).asLong() + addition.get(field).asLong());
                    found = true;
                    break;
                }
            }
            if (!found) {
                result.add(addition.deepCopy());
            }
        }
        return result;
    }

    private static JsonNode kind(JsonNode requirement) {
        ObjectNode copy = requirement.deepCopy();
        copy.remove(List.of("count", "amount"));
        return copy;
    }

    private static String amountField(JsonNode requirement) {
        return requirement.has("amount") ? "amount" : "count";
    }

    private List<Vehicle> onSite(long missionId) {
        return vehicles.atScene(missionId);
    }

    /** Bei Großlagen zählen die Fahrzeuge aller Mitglieder, bei globalen die aller aktiven Spieler, sonst nur die des Besitzers. */
    private List<Vehicle> fleet(Mission mission) {
        if (mission.global()) {
            return vehicles.ofActive(Sql.now().minusSeconds(60 * settings.getLong("missions.activeMinutes")));
        }
        return mission.major() ? vehicles.ofAlliance(mission.allianceId()) : vehicles.ofUser(mission.userId());
    }

    /** Was der Fuhrpark nicht hergibt, wird nicht verlangt. Sonst hinge ein lösbarer Einsatz plötzlich fest. */
    private boolean canFulfil(Mission mission, JsonNode requirements) {
        return rules.covers(requirements, service.dependable(fleet(mission).stream().filter(v -> !v.offDuty() || Objects.equals(v.missionId(), mission.id())).toList()));
    }

    private boolean isUnlocked(Mission mission, MissionTemplate template) {
        if (mission.global()) {
            return true;
        }
        List<StationProfile> usable = buildings.usableBy(mission.userId()).stream()
                .map(b -> StationProfile.of(b, catalog)).toList();
        return StationProfile.isUnlocked(template.unlock(), usable, (int) fleet(mission).stream()
                .filter(v -> catalog.vehicleType(v.typeId()).org().equals(template.org())).count());
    }

    @Component
    static class EscalateHandler implements JobHandler {

        private final MissionDevelopment development;

        EscalateHandler(MissionDevelopment development) {
            this.development = development;
        }

        @Override
        public String type() {
            return ESCALATE_JOB;
        }

        @Override
        public Instant run(long missionId) {
            development.escalate(missionId);
            return null;
        }
    }

    @Component
    static class ReinforceHandler implements JobHandler {

        private final MissionDevelopment development;

        ReinforceHandler(MissionDevelopment development) {
            this.development = development;
        }

        @Override
        public String type() {
            return REINFORCE_JOB;
        }

        @Override
        public Instant run(long missionId) {
            return development.reinforce(missionId);
        }
    }
}
