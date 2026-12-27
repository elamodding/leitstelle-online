package de.leitstellelive.missions;

import de.leitstellelive.core.GameEvents.MissionBoardChanged;
import de.leitstellelive.core.GameEvents.MissionFinished;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.missions.MissionRepository.State;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.IntStream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Lagetafel langer Einsätze: Absicherungen, Großlagen und globale Lagen. Die Einsatzstelle hat Abschnitte, deren Bedarf
 * sich verschiebt. Je länger die Fahrzeuge richtig verteilt stehen, desto mehr Zuschlag gibt es am Ende. Ohne Zutun fehlt
 * nur der Zuschlag. Alle Änderungen brauchen den gesperrten Einsatz.
 */
@Component
class MissionBoards {

    static final String JOB = "mission.board";
    private static final int GUARD_SECTIONS = 4;
    private static final int PER_SECTION = 5;
    /** Kürzere Absicherungen sind vorbei, bevor sich auf der Tafel etwas tut. */
    static final Duration SHORTEST_GUARD = Duration.ofMinutes(20);
    /** So lange darf nach und nach etwas fehlen, ohne dass es den Zuschlag schmälert. */
    private static final Duration GRACE = Duration.ofMinutes(2);

    /**
     * @param needs    Bedarf je Abschnitt
     * @param rate     Anteil des Bedarfs, der seit {@code since} gedeckt ist
     * @param hot      Abschnitt, in dem zuletzt etwas passiert ist, sonst {@code null}
     * @param made     bisher gestellte Aufgaben
     */
    record Board(long missionId, BoardTheme theme, List<Integer> needs, long coveredMs, double rate, Instant since, Instant startedAt,
                 Instant nextShiftAt, Integer hot, int made) {

        /** Wie gut die Fahrzeuge bisher verteilt waren, von 0 bis 1. */
        double quality(Instant now) {
            double covered = coveredMs + rate * Math.max(0, Duration.between(since, now).toMillis());
            long counting = Math.max(Duration.ofMinutes(1).toMillis(), Duration.between(startedAt, now).minus(GRACE).toMillis());
            return Math.min(1, covered / counting);
        }
    }

    private final JdbcClient db;
    private final VehicleRepository vehicles;
    private final MissionRepository missions;
    private final GameSettings settings;
    private final JobService jobs;
    private final ApplicationEventPublisher events;

    MissionBoards(JdbcClient db, VehicleRepository vehicles, MissionRepository missions, GameSettings settings, JobService jobs, ApplicationEventPublisher events) {
        this.db = db;
        this.vehicles = vehicles;
        this.missions = missions;
        this.settings = settings;
        this.jobs = jobs;
        this.events = events;
    }

    Optional<Board> find(long missionId) {
        return db.sql("SELECT * FROM mission_boards WHERE mission_id = :id").param("id", missionId).query(MissionBoards::board).optional();
    }

    private static Board board(ResultSet rs, int row) throws SQLException {
        return new Board(rs.getLong("mission_id"), BoardTheme.valueOf(rs.getString("theme")), List.of((Integer[]) rs.getArray("needs").getArray()),
                rs.getLong("covered_ms"), rs.getDouble("rate"), rs.getTimestamp("since").toInstant(), rs.getTimestamp("started_at").toInstant(),
                rs.getTimestamp("next_shift_at").toInstant(), (Integer) rs.getObject("hot_section"), rs.getInt("tasks_made"));
    }

    /** Abschnitt je Fahrzeug, auch solcher, die inzwischen abgerückt sind. */
    Map<Long, Integer> places(long missionId) {
        Map<Long, Integer> result = new HashMap<>();
        db.sql("SELECT vehicle_id, section FROM mission_board_units WHERE mission_id = :id").param("id", missionId)
                .query(rs -> {
                    result.put(rs.getLong(1), rs.getInt(2));
                });
        return result;
    }

    List<Vehicle> present(long missionId) {
        return vehicles.ofMission(missionId).stream().filter(Vehicle::atScene).toList();
    }

    private boolean isLong(Mission mission) {
        return (mission.major() || mission.guard() && mission.durationSeconds() >= SHORTEST_GUARD.toSeconds()) && !mission.unpaid() && !mission.isUnclear() && mission.state() == State.OPEN;
    }

    /** Legt die Tafel mit dem ersten Fahrzeug vor Ort an und rechnet nach, wenn Fahrzeuge kommen oder gehen. */
    void refresh(Mission mission, Instant now) {
        if (!isLong(mission)) {
            return;
        }
        Board board = find(mission.id()).orElse(null);
        int count = present(mission.id()).size();
        if (board == null) {
            if (count == 0 || !settings.getBoolean("feature.missionBoards")) {
                return;
            }
            BoardTheme theme = BoardTheme.of(mission);
            int sections = mission.major() ? theme.sections().size() : GUARD_SECTIONS;
            Instant next = now.plus(pause());
            db.sql("INSERT INTO mission_boards (mission_id, theme, needs, since, started_at, next_shift_at) VALUES (:id, :theme, :needs, :now, :now, :next)")
                    .param("id", mission.id()).param("theme", theme.name()).param("needs", spread(count, sections, null).toArray(Integer[]::new))
                    .param("now", Sql.ts(now)).param("next", Sql.ts(next)).update();
            jobs.scheduleUnique(JOB, mission.id(), next);
            changed(mission.id());
            return;
        }
        List<Integer> needs = board.needs;
        if (needs.stream().mapToInt(Integer::intValue).sum() > Math.max(1, count)) {
            needs = shrink(needs, Math.max(1, count));
        } else {
            needs = grow(needs, total(count, needs.size()));
        }
        if (settle(board, needs, now)) {
            changed(mission.id());
        }
    }

    /** Schreibt die bisher gedeckte Zeit fest und rechnet ab jetzt mit dem neuen Stand. @return hat sich etwas geändert? */
    boolean settle(Board board, List<Integer> needs, Instant now) {
        Map<Long, Integer> places = places(board.missionId);
        int[] there = new int[needs.size()];
        for (Vehicle vehicle : present(board.missionId)) {
            Integer section = places.get(vehicle.id());
            if (section != null && section < there.length) {
                there[section]++;
            }
        }
        int needed = needs.stream().mapToInt(Integer::intValue).sum();
        int covered = 0;
        for (int i = 0; i < there.length; i++) {
            covered += Math.min(there[i], needs.get(i));
        }
        double rate = needed == 0 ? 1 : (double) covered / needed;
        if (rate == board.rate && needs.equals(board.needs)) {
            return false;
        }
        db.sql("UPDATE mission_boards SET needs = :needs, covered_ms = covered_ms + round(rate * :passed)::bigint, rate = :rate, since = :now WHERE mission_id = :id")
                .param("needs", needs.toArray(Integer[]::new)).param("passed", Math.max(0, Duration.between(board.since, now).toMillis())).param("rate", rate)
                .param("now", Sql.ts(now)).param("id", board.missionId).update();
        return true;
    }

    /** Verteilt den Bedarf neu. {@code hot} bekommt am meisten. Ein Teil der Fahrzeuge bleibt immer als Reserve frei. */
    private static List<Integer> spread(int vehicles, int sections, Integer hot) {
        int total = total(vehicles, sections);
        List<Integer> needs = new ArrayList<>(Collections.nCopies(sections, 0));
        for (int i = 0; i < total; i++) {
            int section = hot != null && i <= total / 3 && needs.get(hot) < PER_SECTION ? hot : ThreadLocalRandom.current().nextInt(sections);
            while (needs.get(section) >= PER_SECTION) {
                section = (section + 1) % sections;
            }
            needs.set(section, needs.get(section) + 1);
        }
        return List.copyOf(needs);
    }

    private static int total(int vehicles, int sections) {
        return Math.max(1, Math.min(sections * PER_SECTION, vehicles * 4 / 5));
    }

    /** Mit jedem Fahrzeug, das dazukommt, gibt es mehr zu besetzen. */
    private static List<Integer> grow(List<Integer> needs, int total) {
        List<Integer> result = new ArrayList<>(needs);
        for (int sum = needs.stream().mapToInt(Integer::intValue).sum(); sum < total; sum++) {
            int smallest = Collections.min(result);
            List<Integer> open = IntStream.range(0, result.size()).filter(i -> result.get(i) == smallest).boxed().toList();
            int section = open.get(ThreadLocalRandom.current().nextInt(open.size()));
            result.set(section, smallest + 1);
        }
        return List.copyOf(result);
    }

    private static List<Integer> shrink(List<Integer> needs, int total) {
        List<Integer> result = new ArrayList<>(needs);
        while (result.stream().mapToInt(Integer::intValue).sum() > total) {
            int largest = result.indexOf(Collections.max(result));
            result.set(largest, result.get(largest) - 1);
        }
        return List.copyOf(result);
    }

    private Duration pause() {
        long minutes = Math.max(1, settings.getLong("board.shiftMinutes"));
        return Duration.ofSeconds(Math.round(minutes * 60 * ThreadLocalRandom.current().nextDouble(0.7, 1.3)));
    }

    /** Neue Lagemeldung: An einer anderen Stelle wird jetzt mehr gebraucht. @return wann die nächste kommt */
    Instant shift(Board board, Instant now) {
        int sections = board.needs.size();
        int hot = ThreadLocalRandom.current().nextInt(sections);
        if (board.hot != null && hot == board.hot) {
            hot = (hot + 1) % sections;
        }
        settle(board, spread(present(board.missionId).size(), sections, hot), now);
        Instant next = now.plus(pause());
        db.sql("UPDATE mission_boards SET hot_section = :hot, next_shift_at = :next WHERE mission_id = :id")
                .param("hot", hot).param("next", Sql.ts(next)).param("id", board.missionId).update();
        return next;
    }

    /** Zuschlag am Ende, solange die Lagetafel eingeschaltet ist. Die Fahrzeuge müssen dafür noch vor Ort sein. */
    long bonus(Mission mission, Instant now) {
        Board board = find(mission.id()).orElse(null);
        if (board == null || !settings.getBoolean("feature.missionBoards")) {
            return 0;
        }
        double quality = board.quality(now);
        long bonus = Math.round(mission.credits() * settings.getDouble("board.bonusPercent") / 100 * quality);
        if (bonus > 0) {
            missions.addReport(mission.id(), null, "Lagetafel: Die Abschnitte waren zu " + Math.round(quality * 100) + " % richtig besetzt. Das bringt "
                    + String.format(java.util.Locale.GERMAN, "%,d", bonus) + " Credits zusätzlich.", now);
        }
        return bonus;
    }

    void place(long missionId, Collection<Long> vehicleIds, Integer section) {
        db.sql("DELETE FROM mission_board_units WHERE mission_id = :id AND vehicle_id IN (:vehicles)").param("id", missionId).param("vehicles", vehicleIds).update();
        if (section != null) {
            vehicleIds.forEach(v -> db.sql("INSERT INTO mission_board_units (mission_id, vehicle_id, section) VALUES (:id, :vehicle, :section)")
                    .param("id", missionId).param("vehicle", v).param("section", section).update());
        }
    }

    void changed(long missionId) {
        events.publishEvent(new MissionBoardChanged(missionId));
    }

    /** Gelöste Aufgaben bleiben stehen, sie zählen für die Grenze je Tag. */
    @EventListener
    void onFinish(MissionFinished event) {
        db.sql("DELETE FROM mission_board_units WHERE mission_id = :id").param("id", event.missionId()).update();
        db.sql("DELETE FROM mission_tasks WHERE mission_id = :id AND state <> 'DONE'").param("id", event.missionId()).update();
        jobs.cancelUnique(JOB, event.missionId());
    }
}
