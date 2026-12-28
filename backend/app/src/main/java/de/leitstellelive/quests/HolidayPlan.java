package de.leitstellelive.quests;

import de.leitstellelive.quests.QuestPlan.Track;

/**
 * Was an einem Feiertag geschieht. Das Team ändert alles davon im Admin-Panel.
 *
 * @param from         erster Tag als Monat und Tag (1231), bei beweglichen Feiertagen als Abstand zum Ostersonntag in Tagen
 * @param to           letzter Tag, genauso. Liegt er im Jahr vor {@code from}, geht es über Neujahr
 * @param decoration   Deko oben im Spiel
 * @param falling      Flocken, Konfetti, Feuerwerk und Ähnliches über der Seite
 * @param catchSeconds im Schnitt taucht alle so viele Sekunden eine Figur zum Anklicken auf, 0 = nie
 * @param missionPercent so viel Prozent der neuen Einsätze sind Vorlagen, deren Saison so heißt wie der Feiertag, 0 = keine
 * @param quests       Missionen, nur solange der Feiertag läuft
 */
public record HolidayPlan(boolean enabled, int from, int to, boolean decoration, boolean falling, int catchSeconds,
                          int missionPercent, Track quests) {
}
