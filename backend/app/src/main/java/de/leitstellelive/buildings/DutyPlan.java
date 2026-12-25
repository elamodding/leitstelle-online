package de.leitstellelive.buildings;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Dienste einer Freiwilligen Feuerwehr: ein oder zwei je Woche, werktags abends oder am Samstagvormittag. Wer dann
 * alarmiert, trifft Leute auf der Wache an. Die Termine folgen aus einer geheimen Zahl je Wache, niemand kann sie
 * beeinflussen. Der Besitzer sieht die der nächsten Tage.
 */
public final class DutyPlan {

    public record Duty(Instant from, Instant to) {
        boolean contains(Instant time) {
            return !time.isBefore(from) && time.isBefore(to);
        }
    }

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final LocalDate EPOCH = LocalDate.of(2024, 1, 1);
    /** Montag bis Samstag. */
    private static final int DAYS = 6;
    private static final double SECOND_DUTY = 0.4;

    private DutyPlan() {
    }

    public static boolean onDuty(long seed, Instant now) {
        return week(seed, monday(now)).stream().anyMatch(d -> d.contains(now));
    }

    /** Nächster Beginn oder nächstes Ende eines Dienstes. */
    static Instant nextChange(long seed, Instant now) {
        LocalDate monday = monday(now);
        List<Duty> duties = new ArrayList<>(week(seed, monday));
        duties.addAll(week(seed, monday.plusWeeks(1)));
        return duties.stream().flatMap(d -> java.util.stream.Stream.of(d.from, d.to)).filter(t -> t.isAfter(now))
                .min(Comparator.naturalOrder()).orElseThrow();
    }

    /** Laufende und kommende Dienste dieser und der nächsten beiden Wochen, der früheste zuerst. */
    static List<Duty> upcoming(long seed, Instant now) {
        LocalDate monday = monday(now);
        return java.util.stream.IntStream.range(0, 3).boxed().flatMap(i -> week(seed, monday.plusWeeks(i)).stream())
                .filter(d -> d.to.isAfter(now)).sorted(Comparator.comparing(Duty::from)).toList();
    }

    private static LocalDate monday(Instant now) {
        return now.atZone(ZONE).toLocalDate().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    static List<Duty> week(long seed, LocalDate monday) {
        SplittableRandom random = new SplittableRandom(31 * seed + ChronoUnit.WEEKS.between(EPOCH, monday));
        int first = random.nextInt(DAYS);
        List<Duty> duties = new ArrayList<>();
        duties.add(duty(monday.plusDays(first), random));
        if (random.nextDouble() < SECOND_DUTY) {
            duties.add(duty(monday.plusDays((first + 2 + random.nextInt(DAYS - 3)) % DAYS), random));
        }
        return duties;
    }

    private static Duty duty(LocalDate day, SplittableRandom random) {
        LocalTime earliest = day.getDayOfWeek() == DayOfWeek.SATURDAY ? LocalTime.of(9, 0) : LocalTime.of(18, 30);
        Instant from = day.atTime(earliest.plusMinutes(15L * random.nextInt(5))).atZone(ZONE).toInstant();
        return new Duty(from, from.plus(Duration.ofMinutes(120 + 15L * random.nextInt(5))));
    }
}
