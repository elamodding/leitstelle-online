package de.leitstellelive.geo;

import de.leitstellelive.routing.LatLon;
import java.util.List;

/** Auf der Karte gezeichnete Vielecke. */
public final class Polygons {

    private Polygons() {
    }

    public static boolean isValid(List<LatLon> polygon) {
        return polygon.size() >= 3 && polygon.size() <= 200;
    }

    /** Gerade-Ungerade-Regel, der letzte Punkt ist mit dem ersten verbunden. */
    public static boolean contains(List<LatLon> polygon, LatLon p) {
        boolean inside = false;
        for (int i = 0, j = polygon.size() - 1; i < polygon.size(); j = i++) {
            LatLon a = polygon.get(i);
            LatLon b = polygon.get(j);
            if (a.lat() > p.lat() != b.lat() > p.lat()
                    && p.lon() < (b.lon() - a.lon()) * (p.lat() - a.lat()) / (b.lat() - a.lat()) + a.lon()) {
                inside = !inside;
            }
        }
        return inside;
    }
}
