package de.leitstellelive.graphics;

import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import de.leitstellelive.vehicles.Journeys;
import java.util.Optional;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.stereotype.Service;

/** Strecken, auf denen ein Spieler seinen Entwurf auf der Karte fahren lässt. Im Spiel selbst ist davon nichts zu sehen. */
@Service
class TestDrives {

    private static final double METERS_PER_DEGREE = 111_195;
    private static final int ATTEMPTS = 6;
    private static final long TURN_MS = 1500;

    private final Catalog catalog;
    private final Journeys journeys;

    TestDrives(Catalog catalog, Journeys journeys) {
        this.catalog = catalog;
        this.journeys = journeys;
    }

    /** Hin zu einem zufälligen Punkt in der Nähe und zurück. */
    Route around(long userId, LatLon start, String vehicle) {
        VehicleType type = catalog.vehicleTypes().stream().filter(t -> t.key().equals(vehicle)).findFirst()
                .orElseThrow(() -> ApiException.badRequest("Dieses Fahrzeug gibt es nicht."));
        if (!(start.lat() > 46 && start.lat() < 56 && start.lon() > 5 && start.lon() < 16)) {
            throw ApiException.badRequest("Die Probefahrt geht nur in Deutschland.");
        }
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (int i = 0; i < ATTEMPTS; i++) {
            double heading = random.nextDouble(2 * Math.PI);
            double meters = random.nextDouble(1500, 3000) * (type.isAirborne() ? 2 : 1);
            LatLon to = new LatLon(start.lat() + Math.cos(heading) * meters / METERS_PER_DEGREE,
                    start.lon() + Math.sin(heading) * meters / METERS_PER_DEGREE / Math.cos(Math.toRadians(start.lat())));
            Optional<Route> there = journeys.route(userId, type, start, to, true).filter(r -> r.timeMs() > 0 && r.points().length > 1);
            Optional<Route> back = there.flatMap(r -> journeys.route(userId, type, to, start, true));
            if (back.isPresent()) {
                return there.get().then(TURN_MS, back.get());
            }
        }
        throw ApiException.notFound("Hier gibt es keine Straße. Schiebe die Karte an eine andere Stelle.");
    }
}
