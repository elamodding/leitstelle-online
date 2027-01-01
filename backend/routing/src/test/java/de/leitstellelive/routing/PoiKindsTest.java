package de.leitstellelive.routing;

import static org.assertj.core.api.Assertions.assertThat;

import com.graphhopper.reader.ReaderNode;
import org.junit.jupiter.api.Test;

class PoiKindsTest {

    private static String of(String... tags) {
        ReaderNode node = new ReaderNode(1, 51, 11);
        for (int i = 0; i < tags.length; i += 2) {
            node.setTag(tags[i], tags[i + 1]);
        }
        PoiKinds.Poi poi = PoiKinds.of(node);
        return poi == null ? null : poi.kind() + " " + poi.name();
    }

    @Test
    void realStationsKeepTheirNames() {
        assertThat(of("amenity", "fire_station", "name", "Feuerwache Nord")).isEqualTo("FIRE_STATION Feuerwache Nord");
        assertThat(of("amenity", "police", "name", "Polizeirevier Mitte")).isEqualTo("POLICE_STATION Polizeirevier Mitte");
        assertThat(of("emergency", "ambulance_station", "name", "Rettungswache West")).isEqualTo("RESCUE_STATION Rettungswache West");
        assertThat(of("emergency", "water_rescue", "name", "Wasserrettung am See")).isEqualTo("WATER_RESCUE Wasserrettung am See");
        assertThat(of("emergency", "mountain_rescue")).isEqualTo("MOUNTAIN_RESCUE ");
    }

    @Test
    void localThwSitesAreRecognisedByTagOrName() {
        assertThat(of("amenity", "emergency_service", "name", "THW Ortsverband Musterstadt")).isEqualTo("THW_SITE THW Ortsverband Musterstadt");
        assertThat(of("office", "government", "operator", "Technisches Hilfswerk")).startsWith("THW_SITE");
        assertThat(of("emergency_service", "technical")).startsWith("THW_SITE");
        assertThat(of("office", "government", "name", "Bauamt")).doesNotStartWith("THW_SITE");
    }

    @Test
    void chemicalParksAndBigRiversAreTheirOwnPlaces() {
        assertThat(of("landuse", "industrial", "name", "Chemiepark Musterstadt")).isEqualTo("CHEMPARK Chemiepark Musterstadt");
        assertThat(of("landuse", "industrial", "name", "Chempark Muster")).isEqualTo("CHEMPARK Chempark Muster");
        assertThat(of("landuse", "industrial", "industrial", "refinery", "name", "Muster Öl GmbH")).as("ohne Betriebsnamen").isEqualTo("CHEMPARK ");
        assertThat(of("man_made", "works", "name", "Raffinerie Muster")).isEqualTo("CHEMPARK ");
        assertThat(of("man_made", "works", "name", "Zuckerraffinerie Muster")).doesNotStartWith("CHEMPARK");
        assertThat(of("landuse", "industrial", "industrial", "chemical", "name", "Muster AG Industriepark")).isEqualTo("CHEMPARK ");
        assertThat(of("waterway", "river", "name", "Isar")).isNull();
        assertThat(of("landuse", "industrial", "name", "Gewerbepark Süd")).isEqualTo("INDUSTRY ");
        assertThat(of("waterway", "river", "name", "Elbe")).isEqualTo("RIVER Elbe");
        assertThat(of("waterway", "canal", "name", "Musterkanal", "CEMT", "Vb")).isEqualTo("RIVER Musterkanal");
        assertThat(of("waterway", "river", "name", "Musterbach")).isNull();
        assertThat(of("waterway", "stream", "name", "Elbe")).isNull();
    }

    @Test
    void everyServiceHasItsOwnKind() {
        assertThat(of("emergency", "air_rescue_service", "name", "Christoph 99")).isEqualTo("AIR_RESCUE Christoph 99");
        assertThat(of("emergency", "ambulance_station", "name", "Luftrettungszentrum Musterstadt")).startsWith("AIR_RESCUE");
        assertThat(of("aeroway", "helipad", "name", "Luftrettungsstation Nord")).startsWith("AIR_RESCUE");
        assertThat(of("emergency", "ambulance_station", "name", "Notarztstandort Süd")).startsWith("DOCTOR_STATION");
        assertThat(of("emergency", "ambulance_station", "name", "Rettungswache mit Notarzt")).startsWith("RESCUE_STATION");
        assertThat(of("emergency", "ambulance_station", "name", "Rettungswache", "operator", "DRK Kreisverband Muster")).startsWith("RESCUE_STATION");
        assertThat(of("emergency", "water_rescue", "operator", "DGzRS")).startsWith("SEA_RESCUE");
        assertThat(of("emergency", "water_rescue", "name", "DLRG Seewache")).startsWith("WATER_RESCUE");
        assertThat(of("office", "association", "name", "DRK Wasserwacht")).startsWith("WATER_RESCUE");
        assertThat(of("building", "yes", "name", "Bergwacht Musterberg")).startsWith("MOUNTAIN_RESCUE");
        assertThat(of("office", "ngo", "name", "Deutsches Rotes Kreuz Ortsverein Muster")).startsWith("AID_SITE");
        assertThat(of("amenity", "emergency_service", "name", "Schnelleinsatzgruppe SEG", "operator", "Malteser")).startsWith("AID_SITE");
        assertThat(of("office", "government", "name", "Integrierte Leitstelle Muster")).startsWith("CONTROL_CENTRE");
        assertThat(of("building", "yes", "name", "Feuerwehrtechnische Zentrale")).startsWith("FIRE_TECH");
        assertThat(of("amenity", "police", "name", "Bundespolizeirevier Hauptbahnhof")).startsWith("FEDERAL_POLICE");
        assertThat(of("amenity", "police", "name", "Bundespolizei-Fliegerstaffel")).startsWith("POLICE_AIR");
        assertThat(of("amenity", "police", "name", "Wasserschutzpolizei Hafen")).startsWith("WATER_POLICE");
        assertThat(of("amenity", "police", "name", "3. Bereitschaftspolizeiabteilung", "operator", "Bereitschaftspolizei")).startsWith("RIOT_POLICE");
        assertThat(of("office", "government", "name", "Zollamt Musterhafen")).startsWith("CUSTOMS");
        assertThat(of("office", "government", "government", "customs")).startsWith("CUSTOMS");
        assertThat(of("office", "government", "name", "Kampfmittelbeseitigungsdienst")).isEqualTo("EOD_SITE ");
        assertThat(of("office", "government", "name", "Bundesamt für Logistik und Mobilität")).startsWith("ROAD_CHECK");
        assertThat(of("office", "religion", "name", "Notfallseelsorge Musterland")).startsWith("CRISIS_CARE");
        assertThat(of("shop", "car_repair", "name", "Abschleppdienst Muster")).as("Betriebe bleiben ohne Namen").isEqualTo("TOWING ");
    }

    @Test
    void namesAloneDoNotMakeAStation() {
        assertThat(of("highway", "residential", "name", "Am Zollamt")).isNull();
        assertThat(of("highway", "bus_stop", "name", "Bundespolizei")).startsWith("BUS_STOP");
        assertThat(of("amenity", "restaurant", "name", "Altes Zollamt")).startsWith("RESTAURANT");
        assertThat(of("building", "yes", "name", "Altes Zollamt")).isNull();
        assertThat(of("tourism", "museum", "name", "Museum der Seenotretter")).startsWith("MUSEUM");
        assertThat(of("amenity", "kindergarten", "name", "Kita", "operator", "DRK Kreisverband Muster")).startsWith("KINDERGARTEN");
        assertThat(of("building", "apartments", "operator", "DRK Kreisverband Muster")).isNull();
        assertThat(of("amenity", "fire_station", "name", "Feuerwehrtechnisches Zentrum")).as("Einsatzort bleibt Einsatzort").startsWith("FIRE_STATION");
        assertThat(of("amenity", "fire_station", "emergency", "ambulance_station", "name", "Feuerwache 1 mit Notarzt")).startsWith("FIRE_STATION");
        assertThat(of("amenity", "hospital", "emergency", "air_rescue_service")).startsWith("HOSPITAL_SITE");
        assertThat(of("barrier", "border_control", "building", "yes", "name", "Zollamt Autobahn")).isEqualTo("BORDER ");
        assertThat(of("office", "company", "name", "Muster Kampfmittelräumung GmbH")).as("Betrieb").isEqualTo("OFFICE ");
        assertThat(of("aeroway", "helipad", "name", "Rettungshubschrauber", "operator", "Bundeswehr")).isNull();
        assertThat(of("amenity", "police", "name", "Polizeirevier Fliegerstraße")).startsWith("POLICE_STATION");
        assertThat(of("office", "association", "name", "Pflegedienst", "operator", "DRK Kreisverband Muster")).doesNotStartWith("AID_SITE");
        assertThat(of("office", "government", "name", "Integrierte Verkehrsleitstelle")).doesNotStartWith("CONTROL_CENTRE");
        assertThat(of("amenity", "community_centre", "building", "yes", "name", "Bürgerhaus Zollamt")).startsWith("VENUE");
        assertThat(of("building", "yes", "name", "Praxis Christoph 1")).isNull();
        assertThat(of("shop", "vacant", "name", "Abschleppdienst Muster")).isNull();
        assertThat(of("amenity", "police", "name", "Polizeiinspektion")).startsWith("POLICE_STATION");
        assertThat(of("military", "barracks", "name", "Musterkaserne")).as("ohne Namen").isEqualTo("BARRACKS ");
    }
}
