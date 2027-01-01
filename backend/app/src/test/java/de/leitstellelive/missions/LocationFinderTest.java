package de.leitstellelive.missions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.leitstellelive.content.Catalog.Site;
import de.leitstellelive.geo.PlaceService;
import de.leitstellelive.geo.PlaceService.Address;
import de.leitstellelive.geo.PlayArea;
import de.leitstellelive.geo.Poi;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.RoutingClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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

    @Test
    void takesARealPlaceWithItsNameAndAddress() {
        when(routing.snap(any())).thenReturn(Optional.of(new RoutingClient.SnappedPoint(NEAR.lat(), NEAR.lon(), "Am Markt", 20)));
        when(places.poisNear(eq("SCHOOL"), any(), anyDouble(), anyInt())).thenReturn(List.of(new PlaceService.Terrain("Bergschule", NEAR)));
        when(places.addressNear(any(), anyDouble())).thenReturn(address(NEAR));
        assertThat(finder.find(STATION, 3000, 0, List.of("SCHOOL"), false)).get().extracting(LocationFinder.Location::address).asString()
                .startsWith("Bergschule, Am Markt 3");
    }

    /** Ohne Schule in der Nähe entsteht der Einsatz nicht im Wohnhaus, sondern gar nicht. Solange die Ortsdaten fehlen, schon. */
    @Test
    void withoutASchoolThereIsNoFireInASchool() {
        when(places.addressNear(any(), anyDouble())).thenReturn(address(NEAR));
        when(places.hasPois()).thenReturn(true);
        assertThat(finder.find(STATION, 3000, 0, List.of("SCHOOL"), false)).isEmpty();
        assertThat(finder.find(STATION, 3000, 0, List.of("SCHOOL"), true)).isPresent();
        assertThat(finder.find(STATION, 3000, 0, List.of("DYKE", "WATER"), true)).as("am Ufer oder gar nicht").isEmpty();
        when(places.hasPois()).thenReturn(false);
        assertThat(finder.find(STATION, 3000, 0, List.of("SCHOOL"), false)).isPresent();
    }

    @Test
    void aBoundMissionStaysInItsAreaAndNamesIt() {
        Site site = new Site("Chemiepark Muster", STATION.lat(), STATION.lon(), 2);
        when(routing.snap(any())).thenReturn(Optional.of(new RoutingClient.SnappedPoint(NEAR.lat(), NEAR.lon(), "Werkstraße", 20)));
        assertThat(finder.at(site, List.of("CHEMPARK"))).as("ohne Ortsdaten eine Straße im Gebiet").get()
                .satisfies(l -> assertThat(l.position()).isEqualTo(NEAR)).satisfies(l -> assertThat(l.address()).startsWith("Chemiepark Muster, "));
        when(places.poisNear(eq("CHEMPARK"), any(), anyDouble(), anyInt())).thenReturn(List.of(new PlaceService.Terrain("Chemiepark Muster", NEAR)));
        assertThat(finder.at(site, List.of("CHEMPARK"))).get().extracting(LocationFinder.Location::address).asString().containsOnlyOnce("Chemiepark Muster");
        when(places.poisNear(eq("CHEMPARK"), any(), anyDouble(), anyInt())).thenReturn(List.of());
        when(routing.snap(any())).thenReturn(Optional.of(new RoutingClient.SnappedPoint(FAR.lat(), FAR.lon(), "Landstraße", 20)));
        assertThat(finder.at(site, List.of("CHEMPARK"))).as("außerhalb des Gebiets").isEmpty();
    }

    /** Bei der unteren Elbe liegt die Mitte weit vom Ufer. */
    @Test
    void aBroadRiverMayBeFurtherFromTheRoad() {
        when(routing.snap(any())).thenReturn(Optional.of(new RoutingClient.SnappedPoint(NEAR.lat(), NEAR.lon(), "Deichstraße", 1200)));
        when(places.poisNear(any(), any(), anyDouble(), anyInt())).thenReturn(List.of(new PlaceService.Terrain("Elbe", NEAR)));
        when(places.hasPois()).thenReturn(true);
        assertThat(finder.find(STATION, 3000, 0, List.of("RIVER"), false)).isPresent();
        assertThat(finder.find(STATION, 3000, 0, List.of("CHEMPARK"), false)).isEmpty();
    }

    /** Spiel, Einlesen der Karte, Schema und Adminbereich müssen dieselben Arten kennen. */
    @Test
    void everyPartKnowsTheSameKinds() throws Exception {
        Path root = Path.of("").toAbsolutePath();
        while (!Files.exists(root.resolve("seed/schema"))) {
            root = root.getParent();
        }
        String scan = Files.readString(root.resolve("backend/routing/src/main/java/de/leitstellelive/routing/PoiKinds.java"));
        String schema = Files.readString(root.resolve("seed/schema/mission-templates.schema.json"));
        String frontend = Files.readString(root.resolve("frontend/src/lib/places.ts"));
        for (Poi kind : Poi.values()) {
            assertThat(scan).contains('"' + kind.name() + '"');
            assertThat(schema).contains('"' + kind.name() + '"');
            assertThat(frontend).contains("{ key: '" + kind.name() + "', name: '" + kind.label() + "' }");
        }
        String importer = Files.readString(root.resolve("backend/app/src/main/java/de/leitstellelive/geo/GeodataImporter.java"));
        Matcher version = Pattern.compile("VERSION = \"([^\"]+)\"").matcher(importer);
        assertThat(version.find()).isTrue();
        assertThat(Files.readString(root.resolve("installer/install.sh"))).as("der Installer liest nach").contains("'" + version.group(1) + "'");
    }

    private static Optional<Address> address(LatLon position) {
        return Optional.of(new Address("Am Markt", "3", "95512", "Neudrossenfeld", position));
    }
}
