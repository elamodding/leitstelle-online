package de.leitstellelive.missions;

import com.fasterxml.jackson.annotation.JsonIgnore;
import java.time.Duration;
import java.time.Instant;

/**
 * Abschnitt vor der eigentlichen Arbeit. {@code remainingMs} gilt wie bei der Arbeit für Tempo 1.
 *
 * @param speed  Tempo, solange der Abschnitt läuft
 * @param endsAt Ende bei diesem Tempo, {@code null}, solange er ruht
 */
record Phase(Kind kind, long totalMs, long remainingMs, double speed, Instant endsAt) {

    enum Kind {
        /** Bahnstrecke sperren lassen. */
        CLOSURE("Die Strecke ist gesperrt. Jetzt kann die Arbeit am Gleis beginnen."),
        SEARCH("Die Suche ist beendet, die gesuchte Stelle ist gefunden."),
        /** Einen flüchtenden Wagen verfolgen. */
        CHASE("Der Wagen ist gestoppt."),
        /** Sperrkreis einrichten. */
        SECURE("Der Sperrkreis steht. Die Evakuierung läuft an."),
        EVACUATE("Die Evakuierung ist abgeschlossen. Der Sprengmeister kann beginnen."),
        DEFUSE("Die Bombe ist entschärft. Alle dürfen zurück.");

        private final String report;

        Kind(String report) {
            this.report = report;
        }

        String report() {
            return report;
        }
    }

    static Phase of(Kind kind, long millis) {
        return new Phase(kind, millis, millis, 1, null);
    }

    @JsonIgnore
    boolean isDone() {
        return remainingMs <= 0 && endsAt == null;
    }

    long remainingAt(Instant now) {
        return endsAt == null ? remainingMs : Math.max(0, Math.round(Duration.between(now, endsAt).toMillis() * speed));
    }

    Phase done() {
        return new Phase(kind, totalMs, 0, 1, null);
    }

    Phase paused(Instant now) {
        return new Phase(kind, totalMs, Math.max(1, remainingAt(now)), 1, null);
    }

    Phase running(Instant now, double pace) {
        long rest = remainingAt(now);
        return new Phase(kind, totalMs, rest, pace, now.plusMillis(Math.max(1, Math.round(rest / pace))));
    }
}
