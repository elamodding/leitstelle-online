package de.leitstellelive.quests;

import static de.leitstellelive.quests.QuestPlan.gift;
import static de.leitstellelive.quests.QuestPlan.quest;
import static de.leitstellelive.quests.QuestPlan.with;

import de.leitstellelive.quests.QuestPlan.Bonus;
import de.leitstellelive.quests.QuestPlan.Metric;
import de.leitstellelive.quests.QuestPlan.Quest;
import de.leitstellelive.quests.QuestPlan.Track;
import de.leitstellelive.rewards.BoosterService.Kind;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Feiertage und Jahreszeiten mit eigener Gestaltung und eigenen Missionen. Überschneiden sich zwei, gilt der weiter oben.
 * Der Winter steht deshalb zuletzt: Er macht für jeden Feiertag Platz.
 */
public enum Holiday {
    NEW_YEAR("Silvester", false, plan(1231, 102, big(quest(Metric.MISSIONS, "fire", 10, 15_000)))),
    CHRISTMAS("Weihnachten", false, plan(1223, 1226, big(quest(Metric.MISSIONS, "ems", 10, 15_000)))),
    EPIPHANY("Heilige Drei Könige", false, plan(106, 106, small(quest(Metric.CALLS, 5, 7_500)))),
    NICHOLAS("Nikolaus", false, plan(1205, 1206, small(quest(Metric.PERSONS, 5, 7_500)))),
    EMERGENCY_DAY("Tag des Notrufs", false, quiet(plan(211, 211, small(quest(Metric.CALLS, 5, 10_000))))),
    VALENTINE("Valentinstag", false, plan(214, 214, small(quest(Metric.HELPED, 2, 10_000)))),
    EASTER("Ostern", true, plan(-2, 1, big(quest(Metric.PERSONS, 15, 15_000)))),
    MAY("Maifeiertag", false, plan(430, 501, small(quest(Metric.MISSIONS, "police", 4, 7_500)))),
    FATHERS_DAY("Vatertag", true, plan(39, 39, small(quest(Metric.PERSONS, 5, 7_500)))),
    PENTECOST("Pfingsten", true, plan(48, 50, big(quest(Metric.PERSONS, 15, 15_000)))),
    UNITY("Tag der Deutschen Einheit", false, plan(1003, 1003, small(quest(Metric.MISSIONS, "thw", 3, 7_500)))),
    HALLOWEEN("Halloween", false, plan(1029, 1031, big(quest(Metric.MISSIONS, "police", 10, 15_000)))),
    MARTIN("St. Martin", false, plan(1110, 1111, small(quest(Metric.MISSIONS, "fire", 4, 7_500)))),
    CARNIVAL("Karneval", true, plan(-52, -47, big(quest(Metric.MISSIONS, "ems", 10, 15_000)))),
    WINTER("Winter", false, new HolidayPlan(true, 1101, 201, true, true, 0, 0, new Track(1, new Bonus(0, false, List.of()), List.of())));

    /** Vorgabe: So viel Prozent der neuen Einsätze gehören zum Feiertag. */
    private static final int MISSION_PERCENT = 25;

    /** Vom ersten bis zum letzten Tag, beide zählen mit. */
    public record Run(LocalDate start, LocalDate end) {
        boolean contains(LocalDate day) {
            return !day.isBefore(start) && !day.isAfter(end);
        }
    }

    private final String label;
    private final boolean movable;
    private final HolidayPlan plan;

    /** @param movable richtet sich nach Ostern */
    Holiday(String label, boolean movable, HolidayPlan plan) {
        this.label = label;
        this.movable = movable;
        this.plan = plan;
    }

    /** Zugleich die Saison der Einsatzvorlagen, die an diesem Feiertag entstehen. */
    public String label() {
        return label;
    }

    /** Hat die Saison eigene Einsätze an ihrem Feiertag? Der Winter ist ab Werk nur Gestaltung. */
    public static boolean isHoliday(String season) {
        return all().anyMatch(h -> h.plan.missionPercent() > 0 && h.label.equalsIgnoreCase(season));
    }

    public boolean isMovable() {
        return movable;
    }

    /** Auslieferungszustand. */
    public HolidayPlan standard() {
        return plan;
    }

    private static HolidayPlan plan(int from, int to, Track quests) {
        return new HolidayPlan(true, from, to, true, true, 30, MISSION_PERCENT, quests);
    }

    /** Ohne Fallendes, wo Konfetti nicht zum Anlass passt. */
    private static HolidayPlan quiet(HolidayPlan plan) {
        return new HolidayPlan(plan.enabled(), plan.from(), plan.to(), plan.decoration(), false, plan.catchSeconds(), plan.missionPercent(), plan.quests());
    }

    /** Für mehrere Tage. */
    private static Track big(Quest special) {
        return new Track(5, new Bonus(40_000, true, List.of(gift(Kind.CREDITS, 120))), List.of(
                quest(Metric.CATCH, 10, 5_000), with(quest(Metric.CATCH, 40, 15_000), Kind.SPEED, 60),
                with(quest(Metric.CATCH, 100, 30_000), Kind.CREDITS, 120), quest(Metric.MISSIONS, 20, 15_000), special));
    }

    /** Für einen oder zwei Tage. */
    private static Track small(Quest special) {
        return new Track(4, new Bonus(15_000, true, List.of()), List.of(
                quest(Metric.CATCH, 5, 4_000), with(quest(Metric.CATCH, 25, 12_500), Kind.SPEED, 60), quest(Metric.MISSIONS, 8, 7_500), special));
    }

    Run in(int year, HolidayPlan plan) {
        if (movable) {
            LocalDate easter = easter(year);
            return new Run(easter.plusDays(plan.from()), easter.plusDays(plan.to()));
        }
        return new Run(date(year, plan.from()), date(plan.to() < plan.from() ? year + 1 : year, plan.to()));
    }

    /** Läuft an diesem Tag, sonst {@code null}. */
    Run at(LocalDate day, HolidayPlan plan) {
        return IntStream.rangeClosed(day.getYear() - 1, day.getYear() + 1).mapToObj(y -> in(y, plan)).filter(r -> r.contains(day))
                .findFirst().orElse(null);
    }

    /** Der Durchlauf, zu dem ein Stand mit diesem Beginn gehört, auch wenn das Team den Zeitraum seitdem etwas verschoben hat. */
    Run near(LocalDate start, HolidayPlan plan) {
        return IntStream.rangeClosed(start.getYear() - 1, start.getYear() + 1).mapToObj(y -> in(y, plan))
                .min(Comparator.comparingLong(r -> Math.abs(r.start.toEpochDay() - start.toEpochDay()))).orElseThrow();
    }

    /** @param day Monat und Tag wie 1231. Den 29. Februar gibt es sonst als 28. */
    private static LocalDate date(int year, int day) {
        YearMonth month = YearMonth.of(year, day / 100);
        return month.atDay(Math.min(day % 100, month.lengthOfMonth()));
    }

    /** Ostersonntag nach der gregorianischen Osterformel. */
    static LocalDate easter(int year) {
        int a = year % 19;
        int b = year / 100;
        int c = year % 100;
        int h = (19 * a + b - b / 4 - (b - (b + 8) / 25 + 1) / 3 + 15) % 30;
        int l = (32 + 2 * (b % 4) + 2 * (c / 4) - h - c % 4) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        int n = h + l - 7 * m + 114;
        return LocalDate.of(year, n / 31, n % 31 + 1);
    }

    static Stream<Holiday> all() {
        return Stream.of(values());
    }
}
