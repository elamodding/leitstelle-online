package de.leitstellelive.missions;

import de.leitstellelive.content.Catalog.Procedure;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.missions.Phase.Kind;
import de.leitstellelive.missions.RequirementRule.Unit;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Besondere Abläufe: An der Bahn wird erst die Strecke gesperrt, Vermisste werden erst gesucht, und eine Bombe lässt sich
 * erst nach der Evakuierung entschärfen. Alles ist auch ohne die zuständige Organisation zu schaffen, dann dauert es länger.
 */
@Component
class Phases {

    /** @param phases Stand danach @param finished gerade abgeschlossene Abschnitte */
    record Progress(List<Phase> phases, List<Kind> finished) {

        boolean open() {
            return phases.stream().anyMatch(p -> !p.isDone());
        }

        /** Dann ist der laufende Abschnitt zu Ende, {@code null}, wenn keiner läuft. */
        Instant next() {
            return phases.stream().map(Phase::endsAt).filter(java.util.Objects::nonNull).findFirst().orElse(null);
        }
    }

    /** Ein Abschnitt dauert nie kürzer. */
    private static final long MIN_MS = 10_000;
    private static final long MAX_SEARCH_MS = 20 * 60_000;
    private static final double MAX_SEARCH_SPEED = 4;

    private final GameSettings settings;

    Phases(GameSettings settings) {
        this.settings = settings;
    }

    /** Abschnitte eines neuen Einsatzes, leer ohne besonderen Ablauf. */
    List<Phase> plan(Procedure procedure, int durationSeconds) {
        if (procedure == null || !settings.getBoolean("feature.procedures")) {
            return List.of();
        }
        long duration = 1000L * durationSeconds;
        return switch (procedure) {
            case CLOSURE -> settings.getLong("procedure.closureSeconds") == 0 ? List.of()
                    : List.of(Phase.of(Kind.CLOSURE, 1000 * settings.getLong("procedure.closureSeconds")));
            case SEARCH -> share("procedure.searchShare") == 0 ? List.of()
                    : List.of(Phase.of(Kind.SEARCH, Math.min(MAX_SEARCH_MS, part(duration, share("procedure.searchShare")))));
            case BOMB -> List.of(Phase.of(Kind.SECURE, part(duration, share("procedure.secureShare"))),
                    Phase.of(Kind.EVACUATE, part(duration, share("procedure.evacuateShare"))),
                    Phase.of(Kind.DEFUSE, part(duration, share("procedure.defuseShare"))));
            case CHASE -> settings.getLong("procedure.chaseSeconds") == 0 ? List.of()
                    : List.of(Phase.of(Kind.CHASE, 1000 * settings.getLong("procedure.chaseSeconds")));
            case GUARD -> List.of();
        };
    }

    /** So viel Arbeit bleibt nach den Abschnitten übrig. Die Zeit von Sperrung und Verfolgung kommt dazu, die übrigen sind Teil der Dauer. */
    long workAfter(List<Phase> phases, int durationSeconds) {
        long spent = phases.stream().filter(p -> p.kind() != Kind.CLOSURE && p.kind() != Kind.CHASE).mapToLong(Phase::totalMs).sum();
        return Math.max(MIN_MS / 2, 1000L * durationSeconds - spent);
    }

    private double share(String key) {
        return settings.getDouble(key);
    }

    private static long part(long duration, double share) {
        return Math.max(MIN_MS, Math.round(duration * share));
    }

    /**
     * @param fulfilled alle Anforderungen sind vor Ort erfüllt, vorher beginnt keine Entschärfung
     * @param pace      Arbeitstempo mit allen Boostern
     */
    Progress advance(List<Phase> phases, List<Unit> units, boolean fulfilled, double pace, Instant now) {
        List<Phase> result = new ArrayList<>(phases);
        List<Kind> finished = new ArrayList<>();
        for (int i = 0; i < result.size(); i++) {
            Phase phase = result.get(i);
            if (phase.isDone()) {
                continue;
            }
            if (phase.endsAt() != null && !phase.endsAt().isAfter(now)) {
                result.set(i, phase.done());
                finished.add(phase.kind());
                continue;
            }
            double speed = pace * speed(phase.kind(), units, fulfilled);
            if (speed <= 0) {
                result.set(i, phase.endsAt() == null ? phase : phase.paused(now));
            } else if (phase.endsAt() == null || Math.abs(speed - phase.speed()) > 0.001) {
                result.set(i, phase.running(now, speed));
            }
            break;
        }
        return new Progress(result, finished);
    }

    private double speed(Kind kind, List<Unit> units, boolean fulfilled) {
        if (units.isEmpty()) {
            return 0;
        }
        return switch (kind) {
            case CLOSURE -> {
                double slowest = settings.getLong("procedure.closureSeconds");
                double own = Math.max(1, settings.getLong("procedure.closureRailSeconds"));
                double police = Math.max(1, settings.getLong("procedure.closurePoliceSeconds"));
                yield units.stream().anyMatch(u -> u.type().org().equals("federal-police") || u.type().hasRole("NFM"))
                        ? Math.max(1, slowest / own)
                        : units.stream().anyMatch(u -> u.type().org().equals("police")) ? Math.max(1, slowest / police) : 1;
            }
            case SEARCH -> Math.min(MAX_SEARCH_SPEED, 0.75 + 0.25 * sum(units, "search") + 0.02 * crew(units));
            case SECURE -> Math.min(3, 0.5 + 0.5 * units.stream()
                    .filter(u -> u.type().org().equals("police") || u.type().org().equals("federal-police")).count());
            case EVACUATE -> Math.min(3, 0.75 + sum(units, "evac") / 60.0 + crew(units) / 60.0);
            case CHASE, DEFUSE -> fulfilled ? 1 : 0;
        };
    }

    private static long sum(List<Unit> units, String key) {
        return units.stream().mapToLong(u -> u.type().capabilities().path(key).asLong()).sum();
    }

    private static long crew(List<Unit> units) {
        return units.stream().mapToLong(Unit::crew).sum();
    }
}
