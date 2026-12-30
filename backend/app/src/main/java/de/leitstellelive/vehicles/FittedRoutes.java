package de.leitstellelive.vehicles;

import de.leitstellelive.routing.Route;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Kürzt Strecken, wenn in einem Spielstand sehr viele Fahrzeuge unterwegs sind. Das Ergebnis hängt nur an der Version des Fahrzeugs und
 * bleibt im Speicher, damit nicht jeder Abruf alle Strecken neu berechnet.
 */
@Component
public class FittedRoutes {

    /** So viele Stützpunkte hat ein Spielstand zusammen für die eigenen Fahrzeuge und noch einmal so viele für die der anderen. */
    private static final int POINTS = 60_000;
    /** Darunter käme ein Fahrzeug sichtbar von der Straße ab. */
    private static final int FEWEST = 40;
    /** Längere Strecken gibt es nur in kleinen Spielständen, dort lohnt sich das Merken nicht. */
    private static final int KEPT_POINTS = 500;
    /** So viele Stützpunkte bleiben im Speicher, bei 64 Byte je Punkt zusammen höchstens ein Sechzehntel davon. */
    private static final long MOST_POINTS = Runtime.getRuntime().maxMemory() / 16 / 64;

    private record Key(long vehicle, int points) {
    }

    private record Fitted(long version, Route route) {
    }

    private final Map<Key, Fitted> routes = new LinkedHashMap<>(16, 0.75f, true);
    private long kept;

    /** Stützpunkte je Fahrzeug, wenn {@code moving} zugleich unterwegs sind. In Stufen, damit gemerkte Strecken länger passen. */
    public static int pointsEach(int moving) {
        int share = POINTS / Math.max(1, moving);
        int points = FEWEST;
        while (points * 5 / 4 <= share) {
            points = points * 5 / 4;
        }
        return points;
    }

    public Vehicle fit(Vehicle vehicle, int points) {
        Route route = vehicle.route();
        if (route == null || route.points().length <= points) {
            return vehicle;
        }
        if (points > KEPT_POINTS) {
            return vehicle.withRoute(route.simplified(points));
        }
        Key key = new Key(vehicle.id(), points);
        Fitted known = known(key);
        if (known == null || known.version != vehicle.version()) {
            known = new Fitted(vehicle.version(), route.simplified(points));
            keep(key, known);
        }
        return vehicle.withRoute(known.route);
    }

    private synchronized Fitted known(Key key) {
        return routes.get(key);
    }

    private synchronized void keep(Key key, Fitted fitted) {
        Fitted old = routes.put(key, fitted);
        kept += fitted.route.points().length - (old == null ? 0 : old.route.points().length);
        for (var eldest = routes.entrySet().iterator(); kept > MOST_POINTS && eldest.hasNext(); eldest.remove()) {
            kept -= eldest.next().getValue().route.points().length;
        }
    }
}
