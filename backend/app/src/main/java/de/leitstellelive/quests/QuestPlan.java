package de.leitstellelive.quests;

import de.leitstellelive.rewards.BoosterService.Gift;
import de.leitstellelive.rewards.BoosterService.Kind;
import de.leitstellelive.rewards.BoosterService.Scope;
import java.util.List;

/** Woraus die Missionen gezogen werden. Das Team ändert alles davon im Admin-Panel. */
public record QuestPlan(Track daily, Track weekly, Track monthly) {

    /** Was gezählt wird. */
    public enum Metric {
        /** Einsätze mit eigener Beteiligung, wahlweise nur einer Organisation. */
        MISSIONS,
        /** Fahrzeuge, die an einer Einsatzstelle eintreffen, wahlweise nur einer Organisation. */
        ARRIVALS,
        /** Credits aus Einsätzen. */
        EARNED,
        /** Einsätze mit mindestens vier eigenen Fahrzeugen. */
        BIG,
        /** Personen in abgeschlossenen Einsätzen. */
        PERSONS,
        /** Notrufe, bei denen die eigene Einstufung stimmte. */
        CALLS,
        /** Fremde Einsätze, bei denen man geholfen hat. */
        HELPED,
        /** Eigene Einsätze, die man für den Verbund freigegeben hat. */
        SHARED,
        /** Großlagen des Verbunds und für alle Spieler. */
        MAJORS,
        /** Tage mit mindestens einem Einsatz. */
        DAYS,
        /** Leute aus Personalwerbung. */
        RECRUITED,
        /** Leute mit bestandenem Lehrgang. */
        TRAINED,
        /** Gekaufte Fahrzeuge. */
        VEHICLES,
        /** Fertige Bauarbeiten: Gebäude, Stellplätze und Erweiterungen. */
        BUILT,
        /** Abgeholte tägliche Missionen. */
        DAILIES,
        /** Abgeholte wöchentliche Missionen. */
        WEEKLIES,
        /** Angeklickte Figuren, nur an Feiertagen. */
        CATCH
    }

    /** @param title eigener Text, {@code null} beschreibt das Ziel automatisch. {@code org} grenzt Einsätze oder Fahrzeuge ein */
    public record Quest(String title, Metric metric, String org, long target, long credits, List<Gift> boosters) {
    }

    /** Zusätzlich, wenn alle Missionen eines Zeitraums abgeholt sind. {@code random}: dazu ein zufälliger Booster. */
    public record Bonus(long credits, boolean random, List<Gift> boosters) {
    }

    /** @param count so viele davon bekommt jeder Spieler */
    public record Track(int count, Bonus bonus, List<Quest> quests) {
    }

    /** Auslieferungszustand. */
    static final QuestPlan DEFAULT = new QuestPlan(
            new Track(3, new Bonus(5_000, false, List.of()), List.of(
                    quest(Metric.MISSIONS, 3, 2_000), quest(Metric.MISSIONS, 6, 3_500), quest(Metric.MISSIONS, 10, 5_000),
                    quest(Metric.MISSIONS, "fire", 3, 3_000), quest(Metric.MISSIONS, "ems", 3, 3_000), quest(Metric.MISSIONS, "police", 3, 3_000),
                    quest(Metric.MISSIONS, "thw", 2, 3_500), quest(Metric.MISSIONS, "water", 2, 3_500), quest(Metric.MISSIONS, "mountain", 2, 3_500),
                    quest(Metric.MISSIONS, "sea", 2, 3_500),
                    quest(Metric.MISSIONS, "bundeswehr", 2, 3_500), quest(Metric.MISSIONS, "federal-police", 2, 3_500), quest(Metric.MISSIONS, "customs", 2, 3_500),
                    quest(Metric.MISSIONS, "eod", 2, 3_500), quest(Metric.MISSIONS, "towing", 2, 3_500),
                    quest(Metric.ARRIVALS, 8, 2_000), quest(Metric.ARRIVALS, 15, 3_500), quest(Metric.ARRIVALS, "fire", 8, 3_000),
                    quest(Metric.ARRIVALS, "ems", 5, 3_000), quest(Metric.EARNED, 5_000, 2_500), quest(Metric.EARNED, 15_000, 4_500),
                    quest(Metric.BIG, 1, 3_500), quest(Metric.PERSONS, 3, 3_000), quest(Metric.CALLS, 3, 3_500),
                    quest(Metric.HELPED, 1, 4_500), quest(Metric.SHARED, 1, 3_000))),
            new Track(7, new Bonus(30_000, true, List.of()), List.of(
                    quest(Metric.MISSIONS, 25, 10_000), quest(Metric.MISSIONS, 50, 17_500),
                    quest(Metric.MISSIONS, "fire", 15, 12_500), quest(Metric.MISSIONS, "ems", 15, 12_500), quest(Metric.MISSIONS, "police", 15, 12_500),
                    quest(Metric.MISSIONS, "thw", 8, 15_000), quest(Metric.MISSIONS, "water", 8, 15_000), quest(Metric.MISSIONS, "mountain", 8, 15_000),
                    quest(Metric.MISSIONS, "sea", 8, 15_000),
                    quest(Metric.MISSIONS, "bundeswehr", 8, 15_000), quest(Metric.MISSIONS, "federal-police", 8, 15_000), quest(Metric.MISSIONS, "customs", 8, 15_000),
                    quest(Metric.MISSIONS, "eod", 8, 15_000), quest(Metric.MISSIONS, "towing", 8, 15_000),
                    quest(Metric.ARRIVALS, 60, 10_000), quest(Metric.ARRIVALS, 120, 17_500), quest(Metric.EARNED, 50_000, 12_500),
                    quest(Metric.EARNED, 120_000, 20_000), quest(Metric.BIG, 6, 15_000), quest(Metric.PERSONS, 20, 12_500),
                    quest(Metric.CALLS, 15, 15_000), quest(Metric.HELPED, 5, 17_500), quest(Metric.SHARED, 4, 12_500), quest(Metric.MAJORS, 1, 20_000),
                    quest(Metric.DAYS, 4, 12_500), quest(Metric.RECRUITED, 5, 10_000), quest(Metric.TRAINED, 4, 12_500),
                    quest(Metric.VEHICLES, 1, 10_000), quest(Metric.BUILT, 1, 10_000), quest(Metric.DAILIES, 10, 20_000))),
            new Track(10, new Bonus(150_000, false, List.of(gift(Kind.CREDITS, 240), gift(Kind.WORK, 240), gift(Kind.STAFF, 1440))), List.of(
                    quest(Metric.MISSIONS, 120, 40_000), quest(Metric.MISSIONS, 200, 60_000),
                    quest(Metric.MISSIONS, "fire", 60, 45_000), quest(Metric.MISSIONS, "ems", 60, 45_000), quest(Metric.MISSIONS, "police", 60, 45_000),
                    quest(Metric.MISSIONS, "thw", 30, 50_000), quest(Metric.MISSIONS, "water", 30, 50_000),
                    quest(Metric.MISSIONS, "mountain", 30, 50_000), quest(Metric.MISSIONS, "sea", 30, 50_000),
                    quest(Metric.MISSIONS, "bundeswehr", 30, 50_000), quest(Metric.MISSIONS, "federal-police", 30, 50_000), quest(Metric.MISSIONS, "customs", 30, 50_000),
                    quest(Metric.MISSIONS, "eod", 30, 50_000), quest(Metric.MISSIONS, "towing", 30, 50_000),
                    quest(Metric.ARRIVALS, 300, 40_000), quest(Metric.EARNED, 300_000, 50_000), quest(Metric.EARNED, 600_000, 75_000),
                    with(quest(Metric.BIG, 25, 50_000), Kind.SPEED, 120), quest(Metric.PERSONS, 80, 45_000), quest(Metric.CALLS, 60, 50_000),
                    with(quest(Metric.HELPED, 20, 60_000), Kind.CREDITS, 120), quest(Metric.SHARED, 15, 40_000),
                    with(quest(Metric.MAJORS, 4, 60_000), Kind.WORK, 120), with(quest(Metric.DAYS, 15, 50_000), Kind.CREDITS, 120),
                    with(quest(Metric.RECRUITED, 20, 30_000), Kind.STAFF, 720), with(quest(Metric.TRAINED, 15, 40_000), Kind.TRAINING, 720),
                    quest(Metric.VEHICLES, 4, 40_000), with(quest(Metric.BUILT, 4, 40_000), Kind.BUILD, 720),
                    with(quest(Metric.DAILIES, 40, 60_000), Kind.CREDITS, 240), quest(Metric.WEEKLIES, 15, 60_000))));

    Track track(QuestService.Period period) {
        return switch (period) {
            case DAY -> daily;
            case WEEK -> weekly;
            case MONTH -> monthly;
            case HOLIDAY -> throw new IllegalArgumentException("Feiertage haben eigene Missionen");
        };
    }

    static Quest quest(Metric metric, long target, long credits) {
        return quest(metric, null, target, credits);
    }

    static Quest quest(Metric metric, String org, long target, long credits) {
        return new Quest(null, metric, org, target, credits, List.of());
    }

    static Quest with(Quest quest, Kind kind, int minutes) {
        return new Quest(quest.title, quest.metric, quest.org, quest.target, quest.credits, List.of(gift(kind, minutes)));
    }

    static Gift gift(Kind kind, int minutes) {
        return new Gift(kind, Scope.PLAYER, 2, minutes);
    }
}
