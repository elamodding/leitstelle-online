package de.leitstellelive.geo;

import de.leitstellelive.core.GameSettings;
import de.leitstellelive.routing.LatLon;
import org.springframework.stereotype.Component;

/** Bespielbares Gebiet: Deutschland, begrenzt durch die im Admin-Bereich eingestellten Kartengrenzen. */
@Component
public class PlayArea {

    /** Rund 3 km in Breitengraden. */
    private static final double BORDER_TOLERANCE = 0.027;
    /** An Land liegt die vereinfachte Grenze nur wenig daneben, und gleich dahinter beginnt das Nachbarland. Rund 300 Meter. */
    private static final double LAND_TOLERANCE = 0.0027;

    private final GermanyArea germany;
    private final GameSettings settings;

    PlayArea(GermanyArea germany, GameSettings settings) {
        this.germany = germany;
        this.settings = settings;
    }

    /** Ufer und Berge an der Grenze: Die vereinfachte Landesgrenze schneidet dort bis zu einigen Kilometern ab. */
    public boolean isNear(LatLon p) {
        return inLimits(p, BORDER_TOLERANCE) && within(p, BORDER_TOLERANCE);
    }

    /** Auch Häfen und Inseln, die der vereinfachten Küstenlinie fehlen. */
    public boolean contains(LatLon p) {
        return inLimits(p, 0) && within(p, atShore(p) ? BORDER_TOLERANCE : LAND_TOLERANCE);
    }

    private boolean inLimits(LatLon p, double slack) {
        return p.lat() >= settings.getDouble("map.south") - slack && p.lat() <= settings.getDouble("map.north") + slack
                && p.lon() >= settings.getDouble("map.west") - slack * 1.6 && p.lon() <= settings.getDouble("map.east") + slack * 1.6;
    }

    /** Hier liegt jenseits der Grenze Wasser und kein Nachbarland: Nord- und Ostsee ohne die Ränder zu den Nachbarn und der deutsche Teil des Bodensees. */
    private static boolean atShore(LatLon p) {
        boolean sea = p.lat() > 53.45 && p.lat() < 54.75 && p.lon() > 6.6 && p.lon() < 14.1 || p.lat() >= 54.75 && p.lon() < 8.5;
        boolean lake = p.lat() > 47.535 && p.lat() < 47.72 && p.lon() > 9.25 && p.lon() < 9.72;
        // Nördlich dieser Breite liegen Mainau, Reichenau und Radolfzell, die Schweizer Ufer liegen südlich davon.
        boolean lowerLake = p.lat() > 47.68 && p.lat() < 47.76 && p.lon() > 8.9 && p.lon() <= 9.25;
        return sea || lake || lowerLake;
    }

    private boolean within(LatLon p, double tolerance) {
        if (germany.contains(p)) {
            return true;
        }
        for (int i = 0; i < 16; i++) {
            double angle = i * Math.PI / 4;
            double reach = i < 8 ? tolerance / 3 : tolerance;
            if (germany.contains(new LatLon(p.lat() + reach * Math.cos(angle), p.lon() + reach * 1.6 * Math.sin(angle)))) {
                return true;
            }
        }
        return false;
    }
}
