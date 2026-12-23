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

    /** Ufer und Berge an der Grenze: Die vereinfachte Landesgrenze schneidet dort bis zu einigen Kilometern ab. */
    public boolean isNear(LatLon p) {
        for (int i = 0; i < 8; i++) {
            double angle = i * Math.PI / 4;
            if (contains(new LatLon(p.lat() + BORDER_TOLERANCE * Math.cos(angle),
                    p.lon() + BORDER_TOLERANCE * 1.6 * Math.sin(angle)))) {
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
