package de.leitstellelive.events;

import de.leitstellelive.geo.Polygons;
import de.leitstellelive.routing.LatLon;
import java.time.Instant;
import java.util.List;

/**
 * Zeitlich begrenztes Event.
 *
 * @param theme           Gestaltung der Topbar
 * @param creditsPercent  Zuschlag auf Einsatz-Credits
 * @param discountPercent Rabatt auf Gebäude, Erweiterungen und Fahrzeuge
 * @param ratePercent     so viel öfter entstehen Einsätze
 * @param templates       Vorlagen, die häufiger vorkommen, saisonale kommen nur so vor
 * @param templateFactor  um diesen Faktor häufiger
 * @param area            Vieleck, in dem Einsatzrate und Vorlagen gelten, {@code null} = überall
 * @param announced       steht schon vor dem Beginn auf der News-Website
 * @param goal            Einsätze bis zur Belohnung, 0 = keine
 */
public record GameEvent(long id, String name, String description, Theme theme, Instant startAt, Instant endAt,
                        int creditsPercent, int discountPercent, int ratePercent, List<String> templates,
                        int templateFactor, List<LatLon> area, int goal, long rewardCredits, boolean announced) {

    public enum Theme { NONE, WINTER, NEW_YEAR, CARNIVAL, EASTER, SUMMER, AUTUMN, HALLOWEEN, STORM }

    public boolean isRunning(Instant at) {
        return !startAt.isAfter(at) && endAt.isAfter(at);
    }

    /** Gelten Einsatzrate und Vorlagen für eine Wache an dieser Stelle? */
    public boolean covers(LatLon station) {
        return area == null || Polygons.contains(area, station);
    }
}
