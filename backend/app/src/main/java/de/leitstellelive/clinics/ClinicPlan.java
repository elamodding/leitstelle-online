package de.leitstellelive.clinics;

import de.leitstellelive.content.Catalog.Station;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Belegungsplan einer Klinik. Jeder Bereich hat eine feste Zahl von Plätzen, schwere Fälle kommen zuerst an die Reihe. Was schon begonnen
 * hat, bleibt. Alles Spätere wird bei jeder Aufnahme neu verteilt, deshalb überholt ein Notfall die geplanten Fälle.
 */
final class ClinicPlan {

    /** Muss ein anderer Bereich einspringen, dauert es ein Viertel länger. */
    private static final double SUBSTITUTE = 1.25;

    /**
     * @param room  Bereich, der die Aufgabe übernimmt. Er weicht nur ab, wenn die Klinik den richtigen nicht hat
     * @param start ab dann ist der Patient an der Reihe, {@code null} = noch nicht geplant
     */
    record Step(Station station, Station room, String text, long seconds, Instant start, Instant end) {

        static Step of(Station station, String text, long seconds) {
            return new Step(station, station, text, seconds, null, null);
        }

        boolean begun(Instant now) {
            return start != null && !start.isAfter(now);
        }

        boolean substituted() {
            return room != station;
        }
    }

    /** @param severity 1 = rot bis 3 = grün */
    record Patient(long id, int severity, Instant arrived, List<Step> steps) {
    }

    private record Stay(Instant from, Instant to) {
    }

    private ClinicPlan() {
    }

    /** @param maxWait länger wartet niemand auf einen Bereich, dann rückt er in einen Ausweichraum */
    static Map<Long, List<Step>> plan(List<Patient> patients, Map<Station, Integer> places, Duration maxWait, Instant now) {
        Map<Station, List<Stay>> taken = new EnumMap<>(Station.class);
        patients.stream().flatMap(p -> p.steps.stream()).filter(s -> s.begun(now) && s.end.isAfter(now)).forEach(s -> book(taken, s));
        Map<Long, List<Step>> result = new LinkedHashMap<>();
        patients.stream().sorted(Comparator.comparingInt(Patient::severity).thenComparing(Patient::arrived).thenComparingLong(Patient::id)).forEach(p -> {
            List<Step> steps = new ArrayList<>();
            Instant ready = p.arrived;
            for (Step step : p.steps) {
                Step next = step;
                if (!step.begun(now)) {
                    Station room = room(step.station, places);
                    long seconds = Math.max(1, Math.round(step.seconds * (room == step.station ? 1 : SUBSTITUTE)));
                    // Wer bis jetzt gewartet hat, kommt nicht nachträglich in der Vergangenheit dran.
                    Instant earliest = ready.isAfter(now) ? ready : now;
                    Instant latest = ready.plus(maxWait).isAfter(earliest) ? ready.plus(maxWait) : earliest;
                    Instant from = room == Station.WARD ? earliest : free(taken.getOrDefault(room, List.of()), places.getOrDefault(room, 0), earliest, seconds, latest);
                    next = new Step(step.station, room, step.text, step.seconds, from, from.plusSeconds(seconds));
                    book(taken, next);
                }
                steps.add(next);
                ready = next.end;
            }
            result.put(p.id, steps);
        });
        return result;
    }

    /** So viele Sekunden lagen zwischen den Schritten. */
    static long waited(Instant arrived, List<Step> steps) {
        long result = 0;
        Instant ready = arrived;
        for (Step step : steps) {
            result += Math.max(0, Duration.between(ready, step.start).toSeconds());
            ready = step.end;
        }
        return result;
    }

    /** Welcher Bereich die Aufgabe übernimmt. */
    static Station room(Station wanted, Map<Station, Integer> places) {
        Station room = wanted;
        while (room != Station.WARD && places.getOrDefault(room, 0) == 0) {
            room = switch (room) {
                case CATH, DELIVERY, ENDOSCOPY -> Station.THEATRE;
                case STROKE, DIALYSIS, BURN -> Station.INTENSIVE;
                case THEATRE, INTENSIVE -> Station.SHOCK;
                case SHOCK, IMAGING -> Station.EMERGENCY;
                default -> Station.WARD;
            };
        }
        return room;
    }

    private static void book(Map<Station, List<Stay>> taken, Step step) {
        taken.computeIfAbsent(step.room, k -> new ArrayList<>()).add(new Stay(step.start, step.end));
    }

    /** Der früheste Beginn, zu dem bis zum Ende immer ein Platz frei ist. Es gibt ihn immer, sobald einer der anderen fertig ist. */
    private static Instant free(List<Stay> stays, int places, Instant ready, long seconds, Instant latest) {
        return Stream.concat(Stream.of(ready), stays.stream().map(Stay::to).filter(t -> t.isAfter(ready))).filter(t -> !t.isAfter(latest)).sorted()
                .filter(t -> fits(stays, places, t, t.plusSeconds(seconds))).findFirst().orElse(latest);
    }

    private static boolean fits(List<Stay> stays, int places, Instant from, Instant to) {
        List<Stay> during = stays.stream().filter(s -> s.from.isBefore(to) && s.to.isAfter(from)).toList();
        // Am vollsten ist es immer genau dann, wenn jemand dazukommt.
        return during.size() < places || Stream.concat(Stream.of(from), during.stream().map(Stay::from).filter(t -> t.isAfter(from)))
                .allMatch(t -> during.stream().filter(s -> !s.from.isAfter(t) && s.to.isAfter(t)).count() < places);
    }
}
