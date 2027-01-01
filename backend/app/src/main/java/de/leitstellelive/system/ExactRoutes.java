package de.leitstellelive.system;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.routing.Route;
import de.leitstellelive.vehicles.VehicleRepository.Way;
import de.leitstellelive.vehicles.VehicleRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Genaue Strecken für alles, was im Bild ist. Sind sehr viele Fahrzeuge unterwegs, enthält der Spielstand nur grobe, die Kurven abschneiden.
 * Jedes Fahrzeug bekommt das Stück genau, auf dem es gerade fährt, und rechtzeitig das nächste.
 */
@Component
public class ExactRoutes {

    private static final int MAX_VEHICLES = 50;
    /** Ganze Strecken haben bis zu 2.000 Stützpunkte. */
    private static final int MAX_WHOLE = 5;
    /** So weit reicht das genaue Stück voraus. Der Browser fragt eine Minute vor seinem Ende wieder. */
    private static final Duration AHEAD = Duration.ofMinutes(5);
    /** Anhänger fahren noch auf dem Stück, das hinter dem Zugfahrzeug liegt. */
    private static final Duration BEHIND = Duration.ofSeconds(30);

    /**
     * @param meters so weit darf eine Strecke neben der Straße liegen, weil man es beim Zoom des Browsers nicht sieht
     * @param whole  die ganze Strecke statt nur des Stücks, auf dem das Fahrzeug gerade fährt. Für die Linie des ausgewählten
     */
    public record Ask(List<Long> ids, Double meters, Boolean whole) {

        public Ask {
            ids = ids == null ? List.of() : ids;
            meters = meters == null ? 0 : meters;
            whole = whole != null && whole;
        }

        private List<Long> allowed() {
            int most = whole ? MAX_WHOLE : MAX_VEHICLES;
            if (ids.size() > most) {
                throw ApiException.badRequest("Höchstens " + most + " Fahrzeuge auf einmal.");
            }
            return ids;
        }
    }

    /**
     * Strecke eines Fahrzeugs, gültig für diese Version.
     *
     * @param exactMs so viele Millisekunden fährt es noch auf dem genauen Stück, leer bis zum Ziel
     */
    public record Exact(long id, long version, Route route, Long exactMs) {
    }

    private final VehicleRepository vehicles;
    private final AllianceMap map;

    ExactRoutes(VehicleRepository vehicles, AllianceMap map) {
        this.vehicles = vehicles;
        this.map = map;
    }

    /** Nur Fahrzeuge, die dieser Spieler auf der Karte sieht. Andere und stehende fehlen. */
    public List<Exact> of(long userId, Ask ask) {
        return exact(vehicles.ways(userId, ask.allowed(), map.active()), ask);
    }

    /** Für das Team, ohne Rücksicht darauf, wem die Fahrzeuge gehören. */
    public List<Exact> ofAll(Ask ask) {
        return exact(vehicles.ways(ask.allowed()), ask);
    }

    private static List<Exact> exact(List<Way> ways, Ask ask) {
        Instant now = Instant.now();
        return ways.stream().map(way -> {
            long elapsed = way.departAt() == null ? 0 : Duration.between(way.departAt(), now).toMillis();
            long until = Math.max(0, elapsed) + AHEAD.toMillis();
            Route route = way.route();
            return ask.whole ? new Exact(way.id(), way.version(), route.near(0, route.timeMs(), ask.meters), null)
                    : new Exact(way.id(), way.version(), route.near(elapsed - BEHIND.toMillis(), until, ask.meters), until >= route.timeMs() ? null : until - elapsed);
        }).toList();
    }
}
