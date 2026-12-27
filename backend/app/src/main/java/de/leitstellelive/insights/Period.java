package de.leitstellelive.insights;

import de.leitstellelive.core.Sql;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Zeitraum einer Auswertung und seine Einteilung für die Diagramme, nach deutscher Zeit. */
public record Period(Instant since, Instant until, Bucket bucket) {

    enum Bucket { HOUR, DAY, WEEK, MONTH }

    static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("H", Locale.GERMAN);
    private static final DateTimeFormatter HOUR_LONG = DateTimeFormatter.ofPattern("EE d. MMM, H 'Uhr'", Locale.GERMAN);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d.M.", Locale.GERMAN);
    private static final DateTimeFormatter DAY_LONG = DateTimeFormatter.ofPattern("EEEE, d. MMMM yyyy", Locale.GERMAN);
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMM yy", Locale.GERMAN);
    private static final DateTimeFormatter MONTH_LONG = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.GERMAN);

    public static Period last(int days) {
        Instant now = Sql.now();
        return new Period(now.minus(Duration.ofDays(days)), now, days <= 2 ? Bucket.HOUR : days <= 92 ? Bucket.DAY : days <= 400 ? Bucket.WEEK : Bucket.MONTH);
    }

    Period before() {
        return new Period(since.minus(Duration.between(since, until)), since, bucket);
    }

    long days() {
        return Math.max(1, Duration.between(since, until).toDays());
    }

    /** Einteilung für {@code date_trunc}. */
    String unit() {
        return bucket.name().toLowerCase(Locale.ROOT);
    }

    /** Beginn aller Abschnitte, so wie {@code date_trunc} sie liefert. */
    List<LocalDateTime> starts() {
        LocalDateTime at = LocalDateTime.ofInstant(since, ZONE);
        at = switch (bucket) {
            case HOUR -> at.truncatedTo(ChronoUnit.HOURS);
            case DAY -> at.truncatedTo(ChronoUnit.DAYS);
            case WEEK -> at.truncatedTo(ChronoUnit.DAYS).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            case MONTH -> at.truncatedTo(ChronoUnit.DAYS).withDayOfMonth(1);
        };
        LocalDateTime end = LocalDateTime.ofInstant(until, ZONE);
        List<LocalDateTime> starts = new ArrayList<>();
        while (at.isBefore(end)) {
            starts.add(at);
            at = switch (bucket) {
                case HOUR -> at.plusHours(1);
                case DAY -> at.plusDays(1);
                case WEEK -> at.plusWeeks(1);
                case MONTH -> at.plusMonths(1);
            };
        }
        return starts;
    }

    String shortName(LocalDateTime start) {
        return (switch (bucket) {
            case HOUR -> HOUR;
            case DAY, WEEK -> DAY;
            case MONTH -> MONTH;
        }).format(start);
    }

    String longName(LocalDateTime start) {
        return switch (bucket) {
            case HOUR -> HOUR_LONG.format(start);
            case DAY -> DAY_LONG.format(start);
            case WEEK -> "Woche ab " + DAY_LONG.format(start);
            case MONTH -> MONTH_LONG.format(start);
        };
    }
}
