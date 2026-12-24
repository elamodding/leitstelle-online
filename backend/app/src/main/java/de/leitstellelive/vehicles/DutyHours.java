package de.leitstellelive.vehicles;

import com.fasterxml.jackson.annotation.JsonFormat;
import de.leitstellelive.core.ApiException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Dienstzeit eines Fahrzeugs in deutscher Ortszeit. Liegt das Ende vor dem Beginn, geht der Dienst über Mitternacht.
 *
 * @param days Tage, an denen der Dienst beginnt, 1 = Montag bis 7 = Sonntag
 */
public record DutyHours(@JsonFormat(pattern = "HH:mm") LocalTime from, @JsonFormat(pattern = "HH:mm") LocalTime to,
                        List<Integer> days) {

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");

    /** Für Eingaben von Spielern und Team. */
    public static DutyHours checked(LocalTime from, LocalTime to, Collection<Integer> days) {
        if (from == null || to == null || days == null || days.isEmpty()
                || days.stream().anyMatch(d -> d == null || d < 1 || d > 7)) {
            throw ApiException.badRequest("Bitte gib Beginn, Ende und mindestens einen Wochentag an.");
        }
        LocalTime start = from.truncatedTo(ChronoUnit.MINUTES);
        LocalTime end = to.truncatedTo(ChronoUnit.MINUTES);
        if (start.equals(end)) {
            throw ApiException.badRequest("Beginn und Ende der Dienstzeit dürfen nicht gleich sein.");
        }
        return new DutyHours(start, end, days.stream().distinct().sorted().toList());
    }

    public boolean contains(Instant now) {
        LocalDate today = now.atZone(ZONE).toLocalDate();
        return Stream.of(today.minusDays(1), today).filter(this::starts)
                .anyMatch(day -> !now.isBefore(begin(day)) && now.isBefore(end(day)));
    }

    /** Nächster Beginn oder nächstes Ende. */
    public Instant nextChange(Instant now) {
        LocalDate today = now.atZone(ZONE).toLocalDate();
        return IntStream.rangeClosed(-1, 8).mapToObj(today::plusDays).filter(this::starts)
                .flatMap(day -> Stream.of(begin(day), end(day))).filter(t -> t.isAfter(now))
                .min(Comparator.naturalOrder()).orElseThrow();
    }

    private boolean starts(LocalDate day) {
        return days.contains(day.getDayOfWeek().getValue());
    }

    private Instant begin(LocalDate day) {
        return ZonedDateTime.of(day, from, ZONE).toInstant();
    }

    private Instant end(LocalDate day) {
        return ZonedDateTime.of(to.isAfter(from) ? day : day.plusDays(1), to, ZONE).toInstant();
    }
}
