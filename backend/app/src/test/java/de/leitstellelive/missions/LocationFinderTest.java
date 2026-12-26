package de.leitstellelive.missions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.leitstellelive.geo.PlaceService;
import de.leitstellelive.geo.PlaceService.Address;
import de.leitstellelive.geo.PlayArea;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.RoutingClient;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LocationFinderTest {

    private static final LatLon STATION = new LatLon(50, 11);
    /** Rund 1,1 km und 4,5 km nördlich der Wache. */
    private static final LatLon NEAR = new LatLon(50.01, 11);
    private static final LatLon FAR = new LatLon(50.04, 11);

    private final PlayArea germany = mock(PlayArea.class);
    private final PlaceService places = mock(PlaceService.class);
    private final RoutingClient routing = mock(RoutingClient.class);
    private final LocationFinder finder = new LocationFinder(germany, places, routing);

    @BeforeEach
    void everywhereIsReachable() {
        when(germany.contains(any())).thenReturn(true);
        when(routing.matrix(any(), any())).thenReturn(List.of(mock(RoutingClient.TravelTime.class)));
    }

    @Test
    void prefersPlacesInsideTheRadius() {
        when(places.addressNear(any(), anyDouble())).thenReturn(address(FAR), address(FAR), address(NEAR));
        assertThat(finder.find(STATION, 3000, "ADDRESS")).get()
                .extracting(LocationFinder.Location::position).isEqualTo(NEAR);
    }

    @Test
    void takesAPlaceOutsideIfThereIsNoOther() {
        when(places.addressNear(any(), anyDouble())).thenReturn(address(FAR));
        assertThat(finder.find(STATION, 3000, "ADDRESS")).get()
                .extracting(LocationFinder.Location::position).isEqualTo(FAR);
    }

    /** Am Wasser reicht der Grundradius weiter, der Zuschlag aus Erweiterungen kommt nur einmal dazu. */
    @Test
    void addsTheExtraRadiusOnlyOnceOnTerrain() {
        finder.find(STATION, 4000, 50_000, "WATER");
        verify(places).terrainNear("WATER", STATION, PlaceService.terrainReach(4000) + 50_000, 40);
    }

    private static Optional<Address> address(LatLon position) {
        return Optional.of(new Address("Am Markt", "3", "95512", "Neudrossenfeld", position));
    }
}
