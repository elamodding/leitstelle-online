package de.leitstellelive.geo;

import de.leitstellelive.core.GameSettings;
import de.leitstellelive.routing.LatLon;
import org.springframework.stereotype.Component;

/** Bespielbares Gebiet: Deutschland, begrenzt durch die im Admin-Bereich eingestellten Kartengrenzen. */
@Component
public class PlayArea {

    private final GermanyArea germany;
    private final GameSettings settings;

    PlayArea(GermanyArea germany, GameSettings settings) {
        this.germany = germany;
        this.settings = settings;
    }

    public boolean contains(LatLon p) {
        return p.lat() >= settings.getDouble("map.south") && p.lat() <= settings.getDouble("map.north")
                && p.lon() >= settings.getDouble("map.west") && p.lon() <= settings.getDouble("map.east")
                && germany.contains(p);
    }
}
