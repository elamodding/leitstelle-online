package de.leitstellelive.mail;

import java.time.LocalDate;
import java.time.Month;

/** Zeitraum, in dem Bestätigungen und Newsletter weihnachtlich aussehen. Das Spiel selbst richtet sich nach {@code HolidayCalendar}. */
public final class Season {

    private Season() {
    }

    /** Vom 1. Dezember bis zum zweiten Feiertag, dazu {@code extraDays} Tage, auch über Neujahr hinaus. */
    public static boolean christmas(LocalDate day, long extraDays) {
        int year = day.getMonth() == Month.DECEMBER ? day.getYear() : day.getYear() - 1;
        return !day.isBefore(LocalDate.of(year, Month.DECEMBER, 1))
                && !day.isAfter(LocalDate.of(year, Month.DECEMBER, 26).plusDays(extraDays));
    }
}
