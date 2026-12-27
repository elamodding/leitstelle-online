package de.leitstellelive.geo;

import de.leitstellelive.core.GameSettings;
import de.leitstellelive.routing.LatLon;
import org.springframework.stereotype.Component;

/** Bespielbares Gebiet: Deutschland, begrenzt durch die im Admin-Bereich eingestellten Kartengrenzen. */
@Component
public class PlayArea {

    /** Rund 3 km in Breitengraden. */
    private static final double BORDER_TOLERANCE = 0.027;

    private final GermanyArea germany;
    private final GameSettings settings;

    PlayArea(GermanyArea germany, GameSettings settings) {
        this.germany = germany;
        this.settings = settings;
    }

    /** Häfen, Inseln, Ufer und Berge an der Grenze: Die vereinfachte Landesgrenze schneidet dort bis zu einigen Kilometern ab. */
    public boolean isNear(LatLon p) {
        for (int i = 0; i < 16; i++) {
            double angle = i * Math.PI / 4;
            double reach = i < 8 ? BORDER_TOLERANCE / 3 : BORDER_TOLERANCE;
            if (contains(new LatLon(p.lat() + reach * Math.cos(angle), p.lon() + reach * 1.6 * Math.sin(angle)))) {
                return true;
            }
        }
        return contains(p);
    }

    public boolean contains(LatLon p) {
        return p.lat() >= settings.getDouble("map.south") && p.lat() <= settings.getDouble("map.north")
                && p.lon() >= settings.getDouble("map.west") && p.lon() <= settings.getDouble("map.east")
                && germany.contains(p);
    }
}
