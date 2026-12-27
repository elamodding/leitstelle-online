package de.leitstellelive.missions;

import com.fasterxml.jackson.annotation.JsonIgnore;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import java.time.Duration;
import java.time.Instant;

/**
 * Weg eines flüchtenden Wagens.
 *
 * @param route gefahrener und noch geplanter Weg, nach dem Halt nur der gefahrene
 * @param over  der Wagen steht
 */
public record Flight(Route route, Instant departAt, Instant arriveAt, boolean over) {

    LatLon positionAt(Instant now) {
        return route.positionAt(departAt, now);
    }

    /** Der Wagen hält jetzt. */
    @JsonIgnore
    Flight stopped(Instant now) {
        long driven = Math.max(1, Math.min(route.timeMs(), Duration.between(departAt, now).toMillis()));
        return new Flight(route.first(driven), departAt, departAt.plusMillis(driven), true);
    }
}
