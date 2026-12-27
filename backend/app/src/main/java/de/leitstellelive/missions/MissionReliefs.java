package de.leitstellelive.missions;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.MissionFinished;
import de.leitstellelive.core.GameEvents.OwnListChanged;
import de.leitstellelive.core.GameEvents.VehicleArrived;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.missions.MissionRepository.State;
import de.leitstellelive.missions.MissionService.AlarmResult;
import de.leitstellelive.missions.MissionService.Busy;
import de.leitstellelive.users.InboxService;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Ablösung im laufenden Einsatz: Zur gewählten Zeit fahren die neuen Fahrzeuge los. Erst wenn sie da sind, rücken die alten ein,
 * der Einsatz läuft also ohne Lücke weiter.
 */
@Service
public class MissionReliefs implements JobHandler {

    private static final String JOB = "relief.start";
    /** So oft wird nachgesehen, ob die Ablösung noch unterwegs ist. */
    private static final int CHECK_SECONDS = 120;
    private static final int MOST_VEHICLES = 50;
    private static final int MOST_PER_MISSION = 3;
    static final int LATEST_MINUTES = 600;
    /** Erst nach diesem Anteil der Dauer zählt ein Wechsel als Ablösung, für die es Credits gibt. */
    private static final double EARLIEST_SHARE = 0.25;

    /** @param coming schon losgeschickt */
    public record View(long id, long missionId, Instant dueAt, List<Long> leaving, List<Long> arriving, boolean coming) {
    }

    private record Relief(long id, long missionId, long userId, Instant dueAt, List<Long> leaving, List<Long> arriving, String state) {
    }

    private final JdbcClient db;
    private final MissionService service;
    private final MissionRepository missions;
    private final VehicleRepository vehicles;
    private final RequirementRules rules;
    private final GameSettings settings;
    private final JobService jobs;
    private final InboxService inbox;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    MissionReliefs(JdbcClient db, MissionService service, MissionRepository missions, VehicleRepository vehicles, RequirementRules rules, GameSettings settings,
                   JobService jobs, InboxService inbox, ApplicationEventPublisher events, TransactionTemplate tx) {
        this.db = db;
        this.service = service;
        this.missions = missions;
        this.vehicles = vehicles;
        this.rules = rules;
        this.settings = settings;
        this.jobs = jobs;
        this.inbox = inbox;
        this.events = events;
        this.tx = tx;
    }

    public List<View> of(long userId) {
        return list("user_id = :id AND state <> 'DONE' AND EXISTS (SELECT 1 FROM missions m WHERE m.id = mission_id AND m.state = 'OPEN') ORDER BY due_at, id", userId).stream()
                .map(r -> new View(r.id, r.missionId, r.dueAt, r.leaving, r.arriving, r.state.equals("COMING"))).toList();
    }

    /** Plant eine Ablösung für eigene Fahrzeuge in einem Einsatz, an dem der Spieler beteiligt ist. */
    @Transactional
    public void plan(long userId, long missionId, Set<Long> leaving, Set<Long> arriving, int minutes) {
        if (!settings.getBoolean("feature.missionPlans")) {
            throw ApiException.conflict("Die Einsatzplanung ist derzeit abgeschaltet.");
        }
        if (minutes < 0 || minutes > LATEST_MINUTES) {
            throw ApiException.badRequest("Eine Ablösung geht höchstens " + LATEST_MINUTES / 60 + " Stunden im Voraus.");
        }
        if (leaving.isEmpty() || arriving.isEmpty() || leaving.size() > MOST_VEHICLES || arriving.size() > MOST_VEHICLES) {
            throw ApiException.badRequest("Wähle, wer abgelöst wird und wer dafür kommt, je höchstens " + MOST_VEHICLES + " Fahrzeuge.");
        }
        if (!Collections.disjoint(leaving, arriving)) {
            throw ApiException.badRequest("Ein Fahrzeug kann nicht sich selbst ablösen.");
        }
        service.lockOpen(userId, missionId);
        List<Vehicle> old = vehicles.findAll(leaving);
        if (old.size() != leaving.size() || old.stream().anyMatch(v -> v.userId() != userId || !Objects.equals(v.missionId(), missionId))) {
            throw ApiException.conflict("Ablösen lassen sich nur eigene Fahrzeuge, die zu diesem Einsatz gehören.");
        }
        List<Vehicle> fresh = vehicles.findAll(arriving);
        if (fresh.size() != arriving.size() || fresh.stream().anyMatch(v -> v.userId() != userId)) {
            throw ApiException.notFound("Mindestens ein Fahrzeug wurde nicht gefunden.");
        }
        if (fresh.stream().anyMatch(v -> Objects.equals(v.missionId(), missionId))) {
            throw ApiException.conflict("Zur Ablösung können nur Fahrzeuge kommen, die noch nicht dabei sind.");
        }
        List<Relief> known = list("mission_id = :id AND state <> 'DONE'", missionId).stream().filter(r -> r.userId == userId).toList();
        if (known.size() >= MOST_PER_MISSION) {
            throw ApiException.conflict("Mehr als " + MOST_PER_MISSION + " Ablösungen zugleich gehen in einem Einsatz nicht.");
        }
        if (known.stream().flatMap(r -> Stream.concat(r.leaving.stream(), r.arriving.stream())).anyMatch(id -> leaving.contains(id) || arriving.contains(id))) {
            throw ApiException.conflict("Eines dieser Fahrzeuge ist schon für eine andere Ablösung in diesem Einsatz eingeteilt.");
        }
        add(userId, missionId, leaving, arriving, Sql.now().plus(Duration.ofMinutes(minutes)));
    }

    /** Ohne Prüfung. Der Einsatz muss gesperrt sein. */
    void add(long userId, long missionId, Set<Long> leaving, Set<Long> arriving, Instant dueAt) {
        long id = db.sql("INSERT INTO mission_reliefs (mission_id, user_id, due_at, leaving, coming) VALUES (:mission, :user, :due, :leaving, :coming) RETURNING id")
                .param("mission", missionId).param("user", userId).param("due", Sql.ts(dueAt)).param("leaving", leaving.toArray(Long[]::new))
                .param("coming", arriving.toArray(Long[]::new)).query(Long.class).single();
        jobs.scheduleUnique(JOB, id, dueAt);
        changed(userId);
    }

    /** Streicht eine Ablösung. Fahrzeuge, die schon unterwegs sind, bleiben beim Einsatz. */
    @Transactional
    public void cancel(long userId, long id) {
        if (db.sql("DELETE FROM mission_reliefs WHERE id = :id AND user_id = :user AND state <> 'DONE'").param("id", id).param("user", userId).update() == 0) {
            throw ApiException.notFound("Diese Ablösung gibt es nicht mehr.");
        }
        jobs.cancelUnique(JOB, id);
        changed(userId);
    }

    private void changed(long userId) {
        events.publishEvent(new OwnListChanged(userId, MissionPlans.LIST));
    }

    private List<Relief> list(String where, long id) {
        return db.sql("SELECT id, mission_id, user_id, due_at, leaving, coming, state FROM mission_reliefs WHERE " + where).param("id", id)
                .query((rs, i) -> new Relief(rs.getLong("id"), rs.getLong("mission_id"), rs.getLong("user_id"), Sql.instant(rs, "due_at"),
                        MissionPlans.ids(rs, "leaving"), MissionPlans.ids(rs, "coming"), rs.getString("state"))).list();
    }

    @Override
    public String type() {
        return JOB;
    }

    /** Schickt die Ablösung los und sieht danach regelmäßig nach, ob sie alle da sind. */
    @Override
    public Instant run(long id) {
        Relief relief = list("id = :id AND state <> 'DONE'", id).stream().findFirst().orElse(null);
        if (relief == null) {
            return null;
        }
        Mission mission = missions.find(relief.missionId).orElse(null);
        if (mission == null || mission.state() != State.OPEN) {
            drop(relief, null);
            return null;
        }
        if (relief.state.equals("PLANNED")) {
            Start start = start(relief, mission);
            if (start != Start.GONE) {
                return start == Start.LATER ? Sql.now().plusSeconds(MissionPlans.RETRY_SECONDS) : null;
            }
        }
        return Boolean.TRUE.equals(tx.execute(status -> {
            missions.lock(relief.missionId);
            return settle(id, Sql.now(), true);
        })) ? null : Sql.now().plusSeconds(CHECK_SECONDS);
    }

    private enum Start { GONE, LATER, NOBODY }

    private Start start(Relief relief, Mission mission) {
        Set<Long> wanted = vehicles.findAll(relief.arriving).stream().filter(v -> v.userId() == relief.userId && !MissionPlans.belongs(v, relief.missionId))
                .map(Vehicle::id).collect(Collectors.toSet());
        List<Long> going = new ArrayList<>(vehicles.findAll(relief.arriving).stream().filter(v -> MissionPlans.belongs(v, relief.missionId)).map(Vehicle::id).toList());
        if (!wanted.isEmpty()) {
            try {
                AlarmResult result = service.alarm(relief.userId, relief.missionId, wanted, Busy.FOLLOW_UP, false);
                going.addAll(result.alarmed());
                going.addAll(result.queued());
            } catch (ApiException e) {
                if (e.status().is5xxServerError()) {
                    // Routing-Dienst gestört: Der Job versucht es später noch einmal.
                    throw e;
                }
            }
        }
        List<Vehicle> absent = vehicles.findAll(relief.arriving).stream().filter(v -> !going.contains(v.id())).toList();
        if (absent.stream().anyMatch(MissionPlans::isTransporting) && Sql.now().isBefore(relief.dueAt.plus(MissionPlans.PATIENCE))) {
            // Wer noch einen Patienten fährt, kommt gleich nach. Wer schon losfuhr, wartet dort.
            return Start.LATER;
        }
        if (going.isEmpty()) {
            drop(relief, "Bei „" + mission.keyword() + "“ (" + mission.address() + ") war keines der eingeteilten Fahrzeuge frei. Die bisherigen bleiben dort.");
            return Start.NOBODY;
        }
        if (going.size() < relief.arriving.size()) {
            inbox.send(relief.userId, "Ablösung unvollständig", "Bei „" + mission.keyword() + "“ (" + mission.address() + ") kommen nicht alle eingeteilten Fahrzeuge"
                    + (absent.isEmpty() ? "" : ". Es fehlen: " + absent.stream().map(Vehicle::callsign).sorted().collect(Collectors.joining(", "))) + ". Wer dort noch gebraucht wird, bleibt.");
        }
        db.sql("UPDATE mission_reliefs SET state = 'COMING', coming = :coming WHERE id = :id").param("coming", going.toArray(Long[]::new)).param("id", relief.id).update();
        changed(relief.userId);
        return Start.GONE;
    }

    private void drop(Relief relief, String why) {
        tx.executeWithoutResult(status -> {
            db.sql("DELETE FROM mission_reliefs WHERE id = :id").param("id", relief.id).update();
            if (why != null) {
                inbox.send(relief.userId, "Ablösung ausgefallen", why);
            }
            changed(relief.userId);
        });
    }

    /** Der Einsatz ist vorbei, seine Ablösungen auch. */
    @EventListener
    void onFinish(MissionFinished event) {
        list("mission_id = :id AND state <> 'DONE'", event.missionId()).forEach(r -> {
            db.sql("DELETE FROM mission_reliefs WHERE id = :id").param("id", r.id).update();
            jobs.cancelUnique(JOB, r.id);
            changed(r.userId);
        });
    }

    /** Läuft in der Transaktion der Ankunft, der Einsatz ist gesperrt und wird danach neu bewertet. */
    @EventListener
    void onArrival(VehicleArrived event) {
        list("mission_id = :id AND state = 'COMING'", event.missionId()).stream().filter(r -> r.arriving.contains(event.vehicleId()))
                .forEach(r -> settle(r.id, Sql.now(), false));
    }

    /**
     * Tauscht, sobald alle da sind, die noch kommen. Der Einsatz muss gesperrt sein.
     *
     * @param evaluate danach neu bewerten
     * @return ob die Ablösung erledigt ist
     */
    private boolean settle(long id, Instant now, boolean evaluate) {
        Relief relief = list("id = :id AND state = 'COMING' FOR UPDATE", id).stream().findFirst().orElse(null);
        Mission mission = relief == null ? null : missions.find(relief.missionId).filter(m -> m.state() == State.OPEN).orElse(null);
        if (mission == null) {
            return true;
        }
        List<Vehicle> fresh = vehicles.findAll(relief.arriving).stream()
                .filter(v -> Objects.equals(v.missionId(), relief.missionId) || v.nextMissionIds().contains(relief.missionId)).toList();
        if (fresh.stream().anyMatch(v -> !Objects.equals(v.missionId(), relief.missionId) || v.status() == 3)) {
            return false;
        }
        if (fresh.isEmpty()) {
            db.sql("DELETE FROM mission_reliefs WHERE id = :id").param("id", id).update();
            inbox.send(relief.userId, "Ablösung ausgefallen", "Bei „" + mission.keyword() + "“ (" + mission.address() + ") ist die Ablösung nicht angekommen. Die bisherigen Fahrzeuge bleiben dort.");
            changed(relief.userId);
            return true;
        }
        // Wer gerade einen Patienten übergibt, macht das noch fertig. Wer noch gebraucht wird, bleibt.
        List<Vehicle> old = vehicles.ofMission(relief.missionId).stream().filter(v -> v.userId() == relief.userId && relief.leaving.contains(v.id()) && v.status() != 5).toList();
        Set<Long> free = service.dispensable(mission, old);
        service.release(relief.missionId, now, v -> free.contains(v.id()));
        List<String> kept = old.stream().filter(v -> !free.contains(v.id())).map(Vehicle::callsign).sorted().toList();
        db.sql("UPDATE mission_reliefs SET state = 'DONE' WHERE id = :id").param("id", id).update();
        service.report(relief.missionId, "Ablösung vollzogen: " + fresh.stream().map(Vehicle::callsign).sorted().collect(Collectors.joining(", ")) + " übernehmen."
                + (kept.isEmpty() ? "" : " Weiter gebraucht: " + String.join(", ", kept) + "."));
        if (kept.isEmpty() && old.stream().anyMatch(Vehicle::atScene)) {
            reward(mission, relief, now);
        }
        changed(relief.userId);
        if (evaluate) {
            service.evaluate(relief.missionId, now);
        }
        return true;
    }

    /** Zuschlag für die erste Ablösung einer langen Absicherung, wenn danach nichts fehlt. */
    private void reward(Mission mission, Relief relief, Instant now) {
        double done = 1 - mission.remainingAt(now) / (1000.0 * mission.durationSeconds());
        if (!mission.guard() || mission.unpaid() || mission.durationSeconds() < 60 * MissionPlans.RELIEF_MINUTES || done < EARLIEST_SHARE
                || db.sql("SELECT count(*) FROM mission_reliefs WHERE mission_id = :id AND state = 'DONE'").param("id", mission.id()).query(Long.class).single() > 1) {
            return;
        }
        List<Vehicle> there = vehicles.ofMission(mission.id()).stream().filter(Vehicle::atScene).toList();
        List<Vehicle> others = there.stream().filter(v -> !relief.arriving.contains(v.id())).toList();
        // Nur wenn die Neuen wirklich gebraucht werden, sonst zählte auch der Tausch eines überzähligen Fahrzeugs.
        if (!rules.covers(mission.requirements(), service.units(there)) || rules.covers(mission.requirements(), service.units(others))) {
            return;
        }
        long bonus = Math.round(mission.credits() * settings.getLong("plans.reliefPercent") / 100.0);
        if (bonus > 0) {
            missions.addBonus(mission.id(), bonus);
            service.report(mission.id(), "Der Wechsel lief ohne Lücke. Dafür gibt es " + bonus + " Credits zusätzlich.");
        }
    }
}
