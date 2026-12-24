package de.leitstellelive.vehicles;

import com.fasterxml.jackson.annotation.JsonFormat;
import de.leitstellelive.core.ApiException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Dienstzeiten eines Fahrzeugs in deutscher Ortszeit, für jeden Wochentag eine eigene.
 *
 * @param days nach Wochentagen geordnet, fehlende Tage sind dienstfrei
 */
public record DutyHours(List<Day> days) {

    /**
     * Liegt das Ende nicht nach dem Beginn, geht der Dienst über Mitternacht, bei gleichen Zeiten 24 Stunden lang.
     *
     * @param day Tag, an dem der Dienst beginnt, 1 = Montag bis 7 = Sonntag
     */
    public record Day(int day, @JsonFormat(pattern = "HH:mm") LocalTime from, @JsonFormat(pattern = "HH:mm") LocalTime to) {

        private Instant begin(LocalDate date) {
            return ZonedDateTime.of(date, from, ZONE).toInstant();
        }

        private Instant end(LocalDate date) {
            return ZonedDateTime.of(to.isAfter(from) ? date : date.plusDays(1), to, ZONE).toInstant();
        }
    }

    private record Shift(Instant begin, Instant end) {
    }

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    /**
     * Für Eingaben von Spielern und Team.
     *
     * @return {@code null} ohne Angabe, dann rund um die Uhr
     */
    public static DutyHours checked(List<Day> days) {
        if (days == null) {
            return null;
        }
        if (days.isEmpty() || days.stream().anyMatch(d -> d == null || d.day < 1 || d.day > 7 || d.from == null || d.to == null)) {
            throw ApiException.badRequest("Bitte gib für mindestens einen Wochentag Beginn und Ende an.");
        }
        if (days.stream().map(Day::day).distinct().count() < days.size()) {
            throw ApiException.badRequest("Jeder Wochentag kann nur eine Dienstzeit haben.");
        }
        return new DutyHours(days.stream().map(d -> new Day(d.day, d.from.truncatedTo(ChronoUnit.MINUTES), d.to.truncatedTo(ChronoUnit.MINUTES)))
                .sorted(Comparator.comparingInt(Day::day)).toList());
    }

    public boolean contains(Instant now) {
        return shifts(now, 0).anyMatch(s -> !now.isBefore(s.begin) && now.isBefore(s.end));
    }

    /** Nächster Beginn oder nächstes Ende eines Dienstes. */
    public Instant nextChange(Instant now) {
        return shifts(now, 8).flatMap(s -> Stream.of(s.begin, s.end)).filter(t -> t.isAfter(now))
                .min(Comparator.naturalOrder()).orElseThrow();
    }

    /** Dienste, die gestern oder später beginnen, bis {@code ahead} Tage nach heute. */
    private Stream<Shift> shifts(Instant now, int ahead) {
        LocalDate today = now.atZone(ZONE).toLocalDate();
        return IntStream.rangeClosed(-1, ahead).mapToObj(today::plusDays).flatMap(date -> days.stream()
                .filter(d -> d.day == date.getDayOfWeek().getValue()).map(d -> new Shift(d.begin(date), d.end(date))));
    }
}
