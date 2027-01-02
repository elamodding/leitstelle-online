package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.blueprints.BlueprintService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Echte Wachen übernehmen: Liste lesen, Ausbauten ableiten, nach und nach bauen. */
class BlueprintTest extends IntegrationTest {

    private static final String LIST = """
            Freiwillige Feuerwehr Musterstadt, Hauptwache
            Florian Musterstadt 1/11-1 - ELW 1 - VW T6
            Florian Musterstadt 1/46-1 - HLF 20/16 - MAN TGM
            2x LF 20 KatS
            Florian Musterstadt 1/33-1 - DLA(K) 23/12
            Florian Musterstadt 1/65-1 - WLF
            AB-Atemschutz
            RC Phantasie
            Impressum und Datenschutz
            """;

    @Autowired
    BlueprintService blueprints;
    private Client player;

    @BeforeEach
    void start() {
        player = player();
    }

    private static JsonNode ok(Response response) {
        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
        return response.body();
    }

    private JsonNode read(String text) {
        return ok(player.post("/api/v1/blueprints/read", Map.of("text", text)));
    }

    private static Map<String, Object> item(String key, int count) {
        return Map.of("key", key, "count", count);
    }

    private Map<String, Object> plan(Object... items) {
        return Map.of("type", "feuerwache", "volunteer", true, "items", List.of(items), "lat", BERLIN.lat(), "lon", BERLIN.lon());
    }

    private void money(long credits) {
        db.sql("UPDATE users SET credits = :credits WHERE id = :id").param("credits", credits).param("id", player.id).update();
    }

    private long begin(long keep, Map<String, Object> plan) {
        return ok(player.post("/api/v1/blueprints", Map.of("name", "Hauptwache", "keep", keep, "plan", plan))).get("id").asLong();
    }

    /** Spult alle Bauarbeiten vor und lässt den Plan mehrmals weitergehen. */
    private void work(int rounds) {
        for (int i = 0; i < rounds; i++) {
            db.sql("UPDATE jobs SET run_at = now() WHERE type = 'building.construction'").update();
            eventually().until(() -> db.sql("SELECT count(*) FROM constructions c JOIN buildings b ON b.id = c.building_id WHERE b.user_id = :id").param("id", player.id).query(Long.class).single() == 0);
            db.sql("UPDATE blueprints SET next_at = now()").update();
            blueprints.advance();
        }
    }

    private long count(String key) {
        return db.sql("SELECT count(*) FROM vehicles v JOIN vehicle_types t ON t.id = v.type_id WHERE v.user_id = :id AND t.key = :key").param("id", player.id).param("key", key)
                .query(Long.class).single();
    }

    @Test
    void aStationCanBePlannedEvenWhenAllPlansAreTaken() {
        money(10_000_000);
        long max = db.sql("SELECT value_json::text::bigint FROM game_settings WHERE key = 'blueprints.max'").query(Long.class).single();
        settings.set("blueprints.max", 1);
        try {
            begin(0, plan(item("tlf-3000", 1)));
            Map<String, Object> second = Map.of("type", "feuerwache", "volunteer", true, "lat", BERLIN.lat() + 0.02, "lon", BERLIN.lon(), "items", List.of(
                    Map.of("key", "ktlf", "count", 2, "marks", List.of(Map.of("reserve", false), Map.of("reserve", true)))));
            Map<String, Object> start = Map.of("name", "Zweite Wache", "keep", 5000, "plan", second);
            assertThat(player.post("/api/v1/blueprints", start).status()).isEqualTo(409);
            long before = credits(player);
            JsonNode site = ok(player.post("/api/v1/blueprints/sites", Map.of("start", start))).get(0);
            assertThat(credits(player)).isEqualTo(before);
            assertThat(site.get("name").asText()).isEqualTo("Zweite Wache");
            JsonNode wish = site.get("wish");
            assertThat(wish.get("keep").asLong()).isEqualTo(5000);
            assertThat(wish.get("plan").get("items").get(0).get("marks").get(1).get("reserve").asBoolean()).isTrue();
            assertThat(wish.get("plan").has("lat")).isFalse();
            // Geändert tritt sie an die Stelle der alten, auch wenn die Karte schon voll ist.
            settings.set("sites.max", 1);
            assertThat(player.post("/api/v1/blueprints/sites", Map.of("start", start)).status()).isEqualTo(409);
            assertThat(ok(player.post("/api/v1/blueprints/sites", Map.of("start", start, "replaces", site.get("id").asLong())))).hasSize(1);
            // Mit freiem Platz lässt sich genau das bauen, was vorgemerkt ist.
            settings.set("blueprints.max", 2);
            Map<String, Object> built = new java.util.HashMap<>(mapper.convertValue(wish.get("plan"), Map.class));
            built.put("lat", site.get("lat").asDouble());
            built.put("lon", site.get("lon").asDouble());
            ok(player.post("/api/v1/blueprints", Map.of("name", "Zweite Wache", "keep", 0, "plan", built)));
            assertThat(player.post("/api/v1/blueprints/sites", Map.of("start", Map.of("name", "X", "keep", 0, "plan",
                    Map.of("type", "feuerwache", "volunteer", true, "items", List.of(item("gibtsnicht", 1)), "lat", 52.5, "lon", 13.4)))).status()).isEqualTo(400);
        } finally {
            settings.set("blueprints.max", max);
            settings.set("sites.max", 100);
        }
    }

    @Test
    void readsAListAndFindsTheStation() {
        JsonNode reading = read(LIST);
        assertThat(reading.get("type").asText()).isEqualTo("feuerwache");
        assertThat(reading.get("staffing").asText()).isEqualTo("VOLUNTEER");
        assertThat(reading.get("name").asText()).contains("Musterstadt");
        assertThat(reading.get("lines").findValuesAsText("key")).containsExactly("elw-1", "hlf-20", "lf-20-kats", "dlk-23", "wlf", "ab-atemschutz");
        assertThat(reading.get("lines").get(2).get("count").asInt()).isEqualTo(2);
        // Die unbekannte Zeile bleibt sichtbar, damit der Spieler sie selbst zuordnet.
        assertThat(reading.get("lines").get(6).get("text").asText()).isEqualTo("RC Phantasie");
        assertThat(reading.get("lines")).hasSize(7);
    }

    @Test
    void readsAWholePageWithoutItsMenu() {
        JsonNode reading = read("""
                Fahrzeuge
                Berufsfeuerwehr
                Neueste RTW
                Wache: FF Musterdorf
                Organisation\tFeuerwehr: Freiwillige Feuerwehr (FF)
                Wachenart\tFreiwillige Feuerwehr (FF)
                Fahrzeuge/Einsatzmittel\tFlorian Musterdorf 11/18-01 - MZF
                Florian Musterdorf 11/44-01 - LF 16
                Florian Musterdorf 11/23-01 - TLF 16/25 (a.D.)
                Adresse
                Dorfstraße 4
                04741 Musterdorf
                Kontakt/Bewerbungsadresse
                Neueste Fotos: HLF 20
                """);
        assertThat(reading.get("name").asText()).isEqualTo("FF Musterdorf");
        assertThat(reading.get("type").asText()).isEqualTo("feuerwache");
        assertThat(reading.get("staffing").asText()).isEqualTo("VOLUNTEER");
        assertThat(reading.get("address").asText()).isEqualTo("Dorfstraße 4, 04741 Musterdorf");
        assertThat(reading.get("lines")).hasSize(3);
        assertThat(reading.get("lines").findValuesAsText("key")).containsExactly("mzf", "lf-16");
    }

    /** Ein großer Ortsverband mit zwei Zügen und zwei Fachzügen, wie ihn die Ortsverbände selbst auflisten. */
    @Test
    void readsALargeTechnicalReliefStation() {
        JsonNode reading = read("""
                OV Stab:
                Heros Musterstadt 86/21 - PKW OV
                Heros Musterstadt 86/25 - MTW OV
                Anh OV
                Gabelstapler
                1.Technischer Zug
                Zugtrupp:
                Heros Musterstadt 21/10 - MTW-TZ
                Bergungsgruppe (ASH):
                Heros Musterstadt 22/51 - GKW I
                Anh Wechselbrücke ASH
                FGr Notversorgung/Notinstandsetzung:
                Heros Musterstadt 24/55 - MzGW
                Geländestapler (ehem. Radlader des OV)
                NEA 50kVA
                FGr Räumen (Typ A):
                Heros Musterstadt 42/62 - LKW-K
                Heros Musterstadt 42/71 - BrmG Kettenbagger
                Anh DLE
                Anh Tieflader
                2.Technischer Zug
                Zugtrupp:
                Heros Musterstadt 26/10 - MTW-TZ
                Bergungsgruppe (EGS):
                Heros Musterstadt 27/51 - GKW I
                Anh Wechselbrücke EGS
                FGr Infrastruktur:
                Heros Musterstadt 31/26 - MLW V
                Heros Musterstadt 31/34 - MLW IV
                FGr Bergungstauchen
                Heros Musterstadt 73/56 - GW-Taucher
                Heros Musterstadt 73/81 - Boot RuS
                Heros Musterstadt 73/85 - SchlB
                Fachzug Führung/Kommunikation:
                Zugtrupp Fachzug Führung/Kommunikation:
                Heros Musterstadt 16/11 - FüKW
                Fachgruppe Führungsunterstützung
                Heros Musterstadt 17/12 - FüKomKW
                Anh FühLa
                Fachgruppe Kommunikation Typ A:
                Heros Musterstadt 18/13 - FmKW
                Fachzug Logistik
                Zugtrupp Fachzug Logistik:
                Heros Musterstadt 61/10 - MTW ZTr. FZ Log
                FGr Logistik-Materialwirtschaft:
                Heros Musterstadt 63/35 - MLW V
                Heros Musterstadt 63/63 - LKW-Lkr
                Anh Wechselbrücke Werkstatt
                Gabelstapler
                FGr Logistik-Verpflegung:
                Heros Musterstadt 64/26 - MLW V
                Heros Musterstadt 64/43 - LKW Lbw
                Anh FKH
                Örtliche Gefahrenabwehr:
                Heros Musterstadt 71/57 - BelMog/BrmG klein
                NEA 300kVA
                Verkehrsleitanhänger
                AB Mulde
                AB Hochwasserschutzwand
                AB Transport
                AB EGS Rst. Musterstadt
                """);
        assertThat(reading.get("type").asText()).isEqualTo("thw-ortsverband");
        List<String> keys = reading.get("lines").findValuesAsText("key");
        // Jede Zeile außer den Überschriften ist erkannt.
        assertThat(reading.get("lines")).hasSize(keys.size());
        assertThat(keys).startsWith("pkw-ov", "mtw-ov", "thw-anh-ov", "thw-anh-stapler", "mtw-tz", "gkw", "thw-anh-ash", "mzgw", "thw-anh-stapler", "thw-anh-nea-50", "lkw-k9",
                "thw-anh-kettenbagger", "thw-anh-dle", "thw-anh-tieflader");
        assertThat(keys).contains("thw-anh-wb-egs", "thw-anh-rus", "thw-anh-schlb", "mtw-ztr-log", "thw-anh-12-mw", "thw-anh-fkh", "belmog", "thw-anh-nea-300", "thw-anh-vla");
        assertThat(keys).contains("tauchkraftwagen", "fuekw-thw", "fuekomkw", "fmkw", "mlw-4", "mlw-5", "thw-ab-mulde", "thw-ab-egs", "thw-ab-hochwasser");
    }

    @Test
    void readsTheVehiclesThatPlayersReportedAsMissing() {
        JsonNode reading = read("""
                THW OV Chemnitz
                Anh OV
                Anh Wechselbrücke ASH
                Anh Tieflader
                Anh Wechselbrücke EGS
                Heros Chemnitz 73/81 - Boot RuS
                Anh FKH
                """);
        assertThat(reading.get("type").asText()).isEqualTo("thw-ortsverband");
        assertThat(reading.get("lines").findValuesAsText("key")).containsExactly("thw-anh-ov", "thw-anh-ash", "thw-anh-tieflader", "thw-anh-wb-egs", "thw-anh-rus", "thw-anh-fkh");
        assertThat(reading.get("lines")).hasSize(6);
    }

    /** So schreiben Ortsverbände ihre Anhänger, ohne die Bezeichnung aus dem Spiel. */
    @Test
    void readsTheTrailersOfReliefStationsInTheirOwnWords() {
        JsonNode reading = read("""
                THW OV Musterstadt
                Heros Musterstadt 42/71 - BrG Bagger
                Anh HAB (Hubarbeitsbühne)
                Anh SEA 85
                Anh ÖGA-Boot
                Anhänger Logistik 1,3 t
                Anhänger 1,8 t
                Anhänger BDF
                Anhänger Drucklufterzeuger
                Anhänger Plane/Spriegel
                Anhänger Lichtmast
                """);
        assertThat(reading.get("type").asText()).isEqualTo("thw-ortsverband");
        assertThat(reading.get("lines").findValuesAsText("key")).containsExactly("thw-anh-kettenbagger", "thw-anh-hab", "thw-anh-nea-50", "thw-anh-rus", "thw-anh-ov",
                "thw-anh-ov", "thw-anh-wb-egs", "thw-anh-dle", "thw-anh-ov", "thw-anh-lima");
        assertThat(reading.get("lines")).hasSize(10);
        assertThat(reading.get("lines").findValuesAsText("sure")).containsOnly("true");
        JsonNode draft = ok(player.post("/api/v1/blueprints/draft", Map.of("type", "thw-ortsverband", "volunteer", false, "lat", BERLIN.lat(), "lon", BERLIN.lon(), "items",
                List.of(item("thw-anh-kettenbagger", 1), item("thw-anh-hab", 1), item("thw-anh-nea-50", 1), item("thw-anh-rus", 1), item("thw-anh-ov", 5), item("thw-anh-wb-egs", 1),
                        item("thw-anh-dle", 2), item("thw-anh-lima", 1), item("mzgw", 2), item("gkw", 1), item("lkw-k9", 1), item("mtw-ov", 1), item("mlw-5", 4)))));
        assertThat(draft.get("dropped")).as("%s", draft.get("dropped")).isEmpty();
    }

    /** Listen echter Feuerwehren, die Spieler als unbekannt gemeldet haben. */
    @Test
    void readsTheFireVehiclesThatPlayersReportedAsMissing() {
        Map<String, String> expected = new java.util.LinkedHashMap<>();
        expected.put("Florian Dresden 01/59-01 - UHF", "uhf");
        expected.put("Florian Dresden 02/67-06 - AB-Pumpen", "ab-pumpen");
        expected.put("Florian Dresden 02/68-03 - AB-Universal 1 / Umweltschutz", "ab-universal");
        expected.put("Florian Dresden 02/68-04 - AB-Universal 2 / Umweltschutz", "ab-universal");
        expected.put("Florian Dresden 02/68-05 - AB-Ölwehr/Löschwasserrückhaltung", "ab-oelwehr");
        expected.put("Florian Dresden 02/68-06 - AB-Ölsperre", "ab-oelsperre");
        expected.put("Florian Dresden 02/68-07 - AB-Schaummittel", "ab-schaummittel");
        expected.put("FwA-S-Boote 2 - Schlauchboote", "anh-rtb-1");
        expected.put("FwA-MKS", "anh-mks");
        expected.put("Anhängeleiter (AL18)", "anh-al-18");
        expected.put("Florian Dresden 02/66-02 - WLF-Kran", "wlf-k");
        expected.put("WLF-K", "wlf-k");
        expected.put("WLF mit Kran", "wlf-k");
        expected.put("WLF", "wlf");
        expected.put("AB-Kran", "ab-kranzubehoer");
        expected.put("AB-Kranzubehör", "ab-kranzubehoer");
        expected.put("AL 16/4", "anh-al-18");
        expected.put("FwA Co2", "anh-co2");
        expected.put("FWA STA", "anh-schlauch");
        expected.put("FwA TSA", "anh-tsa");
        expected.put("FWA SWW500", "anh-sww-500");
        expected.put("FwA-SWW 500", "anh-sww-500");
        expected.put("Florian Marbach 11/48-01 - KTLF", "ktlf");
        expected.put("Florian Marbach 44/1 - TSF-L", "tsf-l");
        expected.put("Florian Marbach 44/2 - Tragkraftspritzenfahrzeug Logistik", "tsf-l");
        expected.put("Florian Flughafen 01/39-01 - RTF", "rettungstreppe");
        expected.put("FwA-Logistik Wassergefahren", "anh-wassergefahren");
        expected.put("FwA-Kippmulde", "anh-kippmulde");
        expected.put("AB-KatS 1", "ab-kats");
        expected.put("Florian BMW 01/48-01 - VLF", "vlf");
        expected.put("AB-STRAB", "ab-strab");
        expected.put("AB-Pritsche (Wasser-/Eisrettung)", "ab-wasserrettung");
        expected.put("FwA-Boot", "anh-mzb");
        expected.put("Florian Dresden 04/59-01 - GW-HRD", "gw-hoehenrettung");
        expected.put("Florian BMW 01/36-01 - LHRF", "hlf-20");
        expected.put("AB-Großventilator", "ab-luefter");
        expected.put("Florian Dresden 05/18-02 - GW-Brandschutzerziehung", "gw-brandschutzerziehung");
        expected.put("Florian Dresden 05/67-02 - AB-Sondereinsatz", "ab-notunterkunft");
        expected.put("Florian Leipzig 04/16-01 - ePKW bzw. FuDW", "kdow");
        expected.put("Florian Leipzig 65/74-01 - GW-EV (Einsatzversorgung)", "gw-verpflegung");
        expected.put("Florian Nossen 11/76-01 - Meldekrad", "krad-fw");
        expected.put("AB-Belüftung mit LUF 60 - Löschraupe", "ab-belueftung");
        expected.put("AB-Bau", "ab-bau");
        expected.put("AB-Ölwehr", "ab-oelwehr");
        expected.put("AB-Deichschutz", "ab-deichschutz");
        expected.put("AB-Zelt", "ab-zelt");
        expected.put("AB-Notunterkunft", "ab-notunterkunft");
        expected.put("AB-Büro", "ab-einsatzleitung");
        expected.put("AB-Atem-/Strahlenschutz", "ab-atem-strahlenschutz");
        expected.put("AB-Hochvolt", "ab-hochvolt");
        expected.put("AB-Atem- und Strahlenschutz", "ab-atem-strahlenschutz");
        expected.put("AB-Universal", "ab-universal");
        expected.put("AB-Kommunikation", "ab-kommunikation");
        expected.put("FwA Rüst", "anh-th");
        expected.put("FwA Ölsperre", "anh-oelsperre");
        expected.put("Florian Waldheim 11/36-01 - TLK 23/12", "dlk-23");
        expected.put("FwA Transport", "anh-transport");
        expected.put("FwA Jugendfeuerwehr", "anh-jugend");
        expected.put("2x Anh-MGV", "anh-luefter");
        JsonNode reading = ok(player.post("/api/v1/blueprints/read", Map.of("text", "Berufsfeuerwehr\n" + String.join("\n", expected.keySet()), "type", "feuerwache")));
        Map<String, String> found = new java.util.LinkedHashMap<>();
        reading.get("lines").forEach(l -> found.put(l.get("text").asText(), l.path("key").asText()));
        assertThat(found).isEqualTo(expected);
        assertThat(reading.get("lines").get(expected.size() - 1).get("count").asInt()).isEqualTo(2);
        JsonNode draft = ok(player.post("/api/v1/blueprints/draft", plan(item("uhf", 1), item("wlf", 2), item("ab-strab", 1), item("ab-pumpen", 1), item("ab-hochvolt", 1), item("ab-kommunikation", 1),
                item("lf-20", 1), item("anh-kippmulde", 1), item("anh-oelsperre", 1), item("anh-transport", 1), item("anh-jugend", 1))));
        assertThat(draft.get("dropped")).as("%s", draft.get("dropped")).isEmpty();
    }

    @Test
    void readsWhatStandsBelowAHeadingForRollingContainers() {
        JsonNode reading = ok(player.post("/api/v1/blueprints/read", Map.of("text", """
                Florian Crottendorf 11/01 - ELW 1
                Florian Crottendorf 24/01 - TLF 20/40-SL
                Florian Crottendorf 40/01 - LF 8/6
                Florian Crottendorf 33/01 - DLA (K) 23/12
                Florian Crottendorf 64/01 - SW 1000
                Florian Crottendorf 70/01 - GW-L

                Rollcontainer:
                Atemschutz
                technische Hilfe
                Licht
                Tragkraftspritze
                Hochwasser
                u.a.
                """, "type", "feuerwache")));
        assertThat(reading.get("lines").findValuesAsText("key")).containsExactly("elw-1", "tlf-20-40-sl", "lf-8-6", "dlk-23", "sw-1000", "gw-l1",
                "rc-atemschutz", "rc-ruest", "rc-licht", "rc-tragkraftspritze", "rc-unwetter");
        assertThat(reading.get("lines")).hasSize(11);
        JsonNode draft = ok(player.post("/api/v1/blueprints/draft", plan(item("gw-l1", 1), item("rc-atemschutz", 1), item("rc-ruest", 1), item("rc-licht", 1),
                item("rc-tragkraftspritze", 1), item("rc-unwetter", 1))));
        assertThat(draft.get("dropped")).as("%s", draft.get("dropped")).isEmpty();
        // In einer Zeile, mit Anzahl, und danach geht es mit normalen Fahrzeugen weiter.
        JsonNode other = ok(player.post("/api/v1/blueprints/read", Map.of("type", "feuerwache", "text", """
                Rollcontainer: 2x Licht, Schlauch, Gefahrgut usw.
                MTW
                Abrollbehälter:
                Atemschutz
                AB-Bau
                Rüst
                Rollcontainer
                RC Öl
                Licht
                LF 10
                """)));
        assertThat(other.get("lines").findValuesAsText("key")).containsExactly("rc-licht", "rc-schlauch", "rc-gefahrgut", "mtf", "ab-atemschutz", "ab-bau", "ab-ruest", "rc-oel", "rc-licht", "lf-10");
        assertThat(other.get("lines").get(0).get("count").asInt()).isEqualTo(2);
        // „FwA: Boot“ gibt es nur als „FwA“, und Kommas in der Klammer trennen nichts.
        JsonNode boat = ok(player.post("/api/v1/blueprints/read", Map.of("type", "feuerwache", "text", "FwA: Boot (Mo, Mi, 8-16 Uhr), Schaum, Phantasie\nDrehleiter")));
        assertThat(boat.get("lines")).hasSize(4);
        assertThat(boat.get("lines").findValuesAsText("key")).containsExactly("anh-mzb", "anh-sonderloeschmittel", "dlk-23");
        assertThat(boat.get("lines").get(2).get("text").asText()).isEqualTo("Anh Phantasie");
        // Ein Menü der Homepage ist keine Fahrzeugliste.
        JsonNode menu = ok(player.post("/api/v1/blueprints/read", Map.of("type", "feuerwache", "text", "LF 10\nAnhänger\nÖlsperre\nMannschaft\nJugendfeuerwehr\nKontakt\nStand: 12.03.2024")));
        assertThat(menu.get("lines").findValuesAsText("key")).containsExactly("lf-10", "anh-oelsperre");
        assertThat(menu.get("lines")).hasSize(2);
    }

    @Test
    void readsDutyHoursReserveAndJumpCrews() {
        JsonNode lines = ok(player.post("/api/v1/blueprints/read", Map.of("type", "feuerwache", "text", """
                Florian Dresden 03/82-02 - NEF (24 h)
                Florian Dresden 03/83-02 - RTW (24 h)
                Florian Dresden 03/83-20 - RTW-Neonat
                (Springerbesatzung von BF-RTW)
                Florian Dresden 03/83-21 (-22, -23) - RTW-MANV (Springerbesatzung von HLF 10)
                Florian Dresden 03/82-01 - NEF (Reserve, Rotation mit 82-02)
                Florian Dresden 03/83-01 - RTW (Reserve, Rotation mit 83-02 und -03)
                Rettung 1/85-1 - KTW (Mo-Fr 7-19 Uhr, Sa 08:00 - 14:30 Uhr)
                Rettung 1/83-4 - RTW (12 h)
                Rettung 1/83-5 - RTW 19:00-07:00
                KTW werktags 6 bis 16 Uhr
                """))).get("lines");
        assertThat(lines.findValuesAsText("key")).startsWith("nef", "rtw").contains("ktw");
        assertThat(lines).hasSize(10);
        assertThat(lines.get(0).hasNonNull("duty")).isFalse();
        assertThat(lines.get(0).get("reserve").asBoolean()).isFalse();
        assertThat(lines.get(2).get("note").asText()).startsWith("Springerbesatzung von BF-RTW");
        assertThat(lines.get(3).get("key").asText()).isEqualTo("rtw");
        assertThat(lines.get(3).get("note").asText()).startsWith("Springerbesatzung von HLF 10");
        assertThat(lines.get(4).get("key").asText()).isEqualTo("nef");
        assertThat(lines.get(4).get("reserve").asBoolean()).isTrue();
        assertThat(lines.get(5).get("reserve").asBoolean()).isTrue();
        assertThat(times(lines.get(6))).isEqualTo("1 07:00-19:00, 2 07:00-19:00, 3 07:00-19:00, 4 07:00-19:00, 5 07:00-19:00, 6 08:00-14:30");
        assertThat(times(lines.get(7))).startsWith("1 07:00-19:00").endsWith("7 07:00-19:00");
        assertThat(lines.get(7).get("note").asText()).contains("ohne Uhrzeit");
        assertThat(times(lines.get(8))).startsWith("1 19:00-07:00").endsWith("7 19:00-07:00");
        assertThat(times(lines.get(9))).startsWith("1 06:00-16:00").endsWith("5 06:00-16:00");
    }

    @Test
    void dutyIsNotMistakenForNumbersOrOtherVehicles() {
        JsonNode lines = ok(player.post("/api/v1/blueprints/read", Map.of("type", "feuerwache", "text", """
                RTW 1 - 24 h
                Rettung 1/83-1 - RTW - 24 h
                Florian SO 1/83-1 RTW (24 h)
                Florian 1/83-1 (RTW, Mo-Fr 7-19 Uhr)
                Florian 1/46-2 (HLF 20, Reserve)
                KTW Mo-Do 7-16, Fr 7-13 Uhr
                KTW Mo-Fr 7-12 Uhr und 13-17 Uhr
                KTW 7-19 Uhr Mo-Fr, 8-14 Uhr Sa
                RTW Mo-Fr 7-19 Uhr, Sa+So 24 h
                RTW Mo-Fr 24 h, Sa/So 8-20 Uhr
                RTW Sa/So 24 h
                HLF 20
                (DLK 23/12)
                """))).get("lines");
        assertThat(lines).hasSize(13);
        for (int i : List.of(0, 1, 2)) {
            assertThat(lines.get(i).hasNonNull("duty")).as(lines.get(i).get("text").asText()).isFalse();
        }
        assertThat(lines.get(3).get("key").asText()).isEqualTo("rtw");
        assertThat(times(lines.get(3))).startsWith("1 07:00-19:00").endsWith("5 07:00-19:00");
        assertThat(lines.get(4).get("key").asText()).isEqualTo("hlf-20");
        assertThat(lines.get(4).get("reserve").asBoolean()).isTrue();
        assertThat(times(lines.get(5))).startsWith("1 07:00-16:00").endsWith("4 07:00-16:00, 5 07:00-13:00");
        assertThat(times(lines.get(6))).startsWith("1 07:00-17:00").endsWith("5 07:00-17:00");
        assertThat(lines.get(6).get("note").asText()).contains("mehrere Zeiten");
        assertThat(times(lines.get(7))).startsWith("1 07:00-19:00").endsWith("5 07:00-19:00, 6 08:00-14:00");
        assertThat(times(lines.get(8))).startsWith("1 07:00-19:00").endsWith("5 07:00-19:00, 6 07:00-07:00, 7 07:00-07:00");
        assertThat(times(lines.get(9))).startsWith("1 07:00-07:00").endsWith("5 07:00-07:00, 6 08:00-20:00, 7 08:00-20:00");
        assertThat(times(lines.get(10))).isEqualTo("6 07:00-07:00, 7 07:00-07:00");
        assertThat(lines.get(12).get("key").asText()).startsWith("dlk");
    }

    @Test
    void aHeadingIsNotMistakenForAVehicle() {
        assertThat(marked("""
                Reservefahrzeug (RTW)
                MTW
                Reserve:
                HLF 10
                Abrollbehälter:
                Rüst
                Außer Dienst:
                LF 8/6
                Anhänger:
                Boot
                Fahrzeuge außer Dienst:
                TSF
                Fahrzeuge:
                Rettung 1/83-1 (RTW, bei Bedarf)
                Fahrzeuge in Reserve:
                KTW
                """)).containsExactly("rtw R", "mtf", "hlf-10 R", "ab-ruest", "anh-mzb", "rtw", "ktw R");
        // Zwei Listen mit eigener Überschrift zählen beide, die Reserve der ersten endet dort.
        assertThat(marked("Fahrzeugliste\nFuhrpark:\nHLF 20\nReserve:\nLF 10\nFuhrpark:\nRTW")).containsExactly("hlf-20", "lf-10 R", "rtw");
        assertThat(marked("Fuhrpark: HLF 20\nRTW\nFuhrpark: LF 10\nMTW")).containsExactly("hlf-20", "rtw", "lf-10", "mtf");
        // Ohne Doppelpunkt gehört „außer Dienst“ nicht zu allem darunter, und ein Menü verdoppelt nichts.
        assertThat(marked("HLF 20\naußer Dienst\nLF 10\nRTW")).contains("hlf-20", "lf-10", "rtw");
        assertThat(marked("Fuhrpark\nHLF 20\nLF 10\nTermin 12-05-2026\nFuhrpark\nHLF 20\nLF 10\nKontakt")).containsExactly("hlf-20", "lf-10");
        assertThat(marked("RTW\nAußer Dienst:\nLF 10 (24 h)\nHLF 20")).containsExactly("rtw");
    }

    /** Erkannte Schlüssel, mit R für Reserve und S für Springerfahrzeuge. */
    private List<String> marked(String text) {
        List<String> found = new java.util.ArrayList<>();
        ok(player.post("/api/v1/blueprints/read", Map.of("type", "feuerwache", "text", text))).get("lines")
                .forEach(l -> found.add(l.path("key").asText() + (l.get("reserve").asBoolean() ? " R" : "") + (l.path("note").asText("").startsWith("Springer") ? " S" : "")));
        return found;
    }

    /** Was unter „Bergwacht:“ steht, gehört zur Erweiterung der Rettungswache, auch wenn dort nur die Marke steht. */
    @Test
    void readsWhatBelongsToTheMountainRescue() {
        JsonNode reading = read("""
                Rettungsdienst:
                Rotkreuz Altenberg 83-01 - RTW (24 h)
                Rotkreuz Altenberg 83-02 - RTW (06-14 Uhr) (14-22 Uhr)
                Rotkreuz Altenberg 85-01 - KTW (Mo.-Fr. 7-15:30 Uhr)

                Bergwacht:
                VW Transporter
                Land Rover
                Schneemobil
                Quad
                """);
        assertThat(reading.get("type").asText()).isEqualTo("rettungswache");
        assertThat(reading.get("name").asText()).isEqualTo("Rettungswache");
        assertThat(reading.get("lines").findValuesAsText("key")).containsExactly("rtw", "rtw", "ktw", "bergrettungsfahrzeug", "bergrettungsfahrzeug", "schneemobil", "gelaende-quad");
        assertThat(reading.get("lines").findValues("sure")).allMatch(JsonNode::asBoolean);
        assertThat(reading.get("lines").get(0).get("callsigns").get(0).asText()).isEqualTo("Rotkreuz Altenberg 83-01");
        assertThat(times(reading.get("lines").get(1))).startsWith("1 06:00-22:00");

        assertThat(read("Bergwacht:\nVW Transporter\nQuad").get("type").asText()).as("nur Bergwacht").isEqualTo("bergrettungswache");
        assertThat(read("DRK Bergwacht Altenberg\nLand Rover\nBergrettungsfahrzeug\nQuad").get("type").asText()).isEqualTo("bergrettungswache");
        assertThat(read("Rettungswache und Bergwacht Altenberg\nRTW\nBergwacht: 2x Quad, Toyota Hilux, Motorschlitten, Suchhunde\nKTW").get("lines").findValuesAsText("key"))
                .containsExactly("rtw", "gelaende-quad", "bergrettungsfahrzeug", "schneemobil", "berg-hundefahrzeug", "ktw");
        JsonNode mixed = read("Rettungswache Nord\nVW Transporter\nBergwacht:\nAnhänger Quad\nGerätewagen\nRettungsdienst:\nVW Transporter\nRTW").get("lines");
        assertThat(mixed.findValuesAsText("text")).as("nur unter der Überschrift").containsExactly("Anhänger Quad", "Gerätewagen", "RTW");
        assertThat(mixed.get(0).path("key").isNull() || mixed.get(0).path("key").isMissingNode()).isTrue();
        assertThat(mixed.get(1).get("key").asText()).isEqualTo("berg-geraetewagen");
    }

    /** Der RTW des DRK macht aus einer Feuerwache keine Rettungswache, und „Bergwacht“ am Zeilenanfang ist nicht immer eine Überschrift. */
    @Test
    void keepsFireStationsAndReadsTheMountainSectionCarefully() {
        for (String list : List.of("LF 10\nTLF 3000\nRTW DRK\nKTW DRK", "HLF 20\nRTW (DRK)\nKTW (DRK)\nNEF (DRK)", "LF 10\nMTW\nRTW DRK\nKTW DRK",
                "Wache Musterstadt\nLF 10\nMTF\nRotkreuz Musterstadt 83-01 - RTW\nRotkreuz Musterstadt 85-01 - KTW")) {
            assertThat(read(list).get("type").asText()).as(list).isEqualTo("feuerwache");
        }
        assertThat(read("Bergwacht Musterstadt\nQuad\nBergrettung Land Rover (Baujahr: 2015)\nBergwacht - VW Bus (Kennzeichen: ABC)").get("lines").findValuesAsText("text"))
                .as("keine Überschriften").contains("Quad", "Bergrettung Land Rover (Baujahr: 2015)").doesNotContain("ABC)", "2015)");
        for (String car : List.of("MTW", "MZF", "KdoW")) {
            JsonNode reading = read("Rotkreuz Altenberg 83-01 - RTW\nBergwacht:\n" + car + "\nTelefon 03501 123");
            assertThat(reading.get("type").asText()).as(car).isEqualTo("rettungswache");
            assertThat(reading.get("lines").findValuesAsText("key")).as(car).containsExactly("rtw", "bergrettungsfahrzeug");
        }
    }

    /** So stehen die Wagen zweier Leipziger Rettungswachen in der Liste. */
    @Test
    void aRescueStationKnowsCommandTriageAndWishCars() {
        JsonNode reading = ok(player().post("/api/v1/blueprints/read", Map.of("text", """
                Rettungswache Muster-West
                Sama Leipzig 20/10-01 - KdoW
                Sama Leipzig 20/89-01 - Sichtereinsatzfahrzeug
                Sama Leipzig 41/89-01 - Wünschewagen
                Rotkreuz Leipzig 40/89-01 - Sichterfahrzeug
                Rotkreuz Leipzig 40/10-01 - KdoW OrgL
                Rotkreuz Leipzig 40/83-01 - RTW
                """)));
        assertThat(reading.get("type").asText()).isEqualTo("rettungswache");
        assertThat(reading.get("lines").findValuesAsText("key")).containsExactly("kdow-rd", "sef", "wuenschewagen", "sef", "kdow-orgl", "rtw");
        assertThat(ok(player().post("/api/v1/blueprints/read", Map.of("type", "feuerwache", "text", "Florian Muster 1/10-1 - KdoW"))).get("lines").findValuesAsText("key"))
                .as("auf der Feuerwache bleibt es der KdoW der Feuerwehr").containsExactly("kdow");
    }

    /** „KdoW“ und „Sichter“ sind nur dann das ganze Fahrzeug, wenn nichts Genaueres dabeisteht. */
    @Test
    void aMoreExactWordBeatsTheGeneralCommandCar() {
        JsonNode reading = ok(player().post("/api/v1/blueprints/read", Map.of("type", "rettungswache", "text", """
                LNA KdoW
                Kommandowagen LNA
                Kommandowagen OrgL
                NEF (KdoW)
                KdoW NEF
                MZF KdoW
                NEF Sichter
                Kommandowagen
                Sichter
                """)));
        assertThat(reading.get("lines").findValuesAsText("key"))
                .containsExactly("kdow-lna", "kdow-lna", "kdow-orgl", "nef", "nef", "mzf-seg", "nef", "kdow-rd", "sef");
        assertThat(ok(player().post("/api/v1/blueprints/read", Map.of("text", "Kommandowagen\nRTW\nNEF\nKTW"))).get("type").asText())
                .as("ohne Namen bleibt es wie bisher die Feuerwache").isEqualTo("feuerwache");
    }

    /** Auch eine Rettungswache hat ein MZF, mit eigenen Zeiten am Samstag. */
    @Test
    void readsTheMultiPurposeVehicleOfARescueStation() {
        JsonNode reading = read("""
                DRK
                Rotkreuz Freital 83-01 - RTW (24 h)
                Rotkreuz Freital 83-04 - MZF (Mo.-Fr. 6-17 Uhr, Sa. 7-22 Uhr)
                """);
        assertThat(reading.get("type").asText()).isEqualTo("rettungswache");
        JsonNode line = reading.get("lines").get(1);
        assertThat(line.get("key").asText()).isEqualTo("mzf-seg");
        assertThat(line.get("sure").asBoolean()).isTrue();
        assertThat(line.get("callsigns").get(0).asText()).isEqualTo("Rotkreuz Freital 83-04");
        assertThat(times(line)).isEqualTo("1 06:00-17:00, 2 06:00-17:00, 3 06:00-17:00, 4 06:00-17:00, 5 06:00-17:00, 6 07:00-22:00");
    }

    private static final String RESCUE = """
            Florian Dresden 02/83-02 - RTW (24 h)
            Florian Dresden 02/85-01 - KTW (24 h)

            Florian Dresden 02/85-02 - KTW (Langstrecke)

            Florian Dresden 02/83-20 - RTW-Infektion (Springerbesatzung von RTW oder KTW)
            Florian Dresden 02/83-21 - RTW-MANV (Springerbesatzung von HLF 10)

            Florian Dresden 09/83-01 - RTW-Ausbildung (tageweise auf FuRW 3 bzw. 5 im Dienst)

            Florian Dresden 02/83-01 - RTW (Reserve, Rotation mit 83-02)
            Florian Dresden 02/85-01 - KTW (Reserve, Rotation mit 85-02 und 85-03)
            Florian Dresden 02/85-02 - KTW (Reserve, Rotation mit 85-01 und 85-03)

            Florian Dresden 06/83-01 - RTW (Reserve)
            Florian Dresden 06/83-02 - RTW (Reserve)
            """;
    private static final String FIRE = """
            Florian Dresden 02/10-01 - KdoW C-Dienst
            Florian Dresden 02/14-01 - ELW U-Dienst
            Florian Dresden 02/18-01 - MZF
            Florian Dresden 02/33-01 - DLA(K) 23/12
            Florian Dresden 02/40-01 - HLF 10
            Florian Dresden 02/49-01 - HLF 20
            Florian Dresden 02/59-01 - GW-Tier
            Florian Dresden 02/65-01 - WLF
            Florian Dresden 02/65-02 - WLF
            Florian Dresden 02/65-04 - WLF
            Florian Dresden 02/66-02 - WLF-Kran

            Florian Dresden 07/12-01 - ELW 2

            Florian Dresden 02/67-01 - AB-Schlauch
            Florian Dresden 02/67-02 - AB-Mulde
            Florian Dresden 02/67-03 - AB-Pritsche/Kultur
            Florian Dresden 02/67-06 - AB-Pumpen
            Florian Dresden 02/68-01 - AB-Atemschutz
            Florian Dresden 02/68-02 - AB-Umweltschutz
            Florian Dresden 02/68-03 - AB-Universal 1 / Umweltschutz
            Florian Dresden 02/68-04 - AB-Universal 2 / Umweltschutz
            Florian Dresden 02/68-05 - AB-Ölwehr/Löschwasserrückhaltung
            Florian Dresden 02/68-06 - AB-Ölsperre
            Florian Dresden 02/68-07 - AB-Schaummittel
            Florian Dresden 02/68-08 - AB-Dekon Feuerwehr
            Florian Dresden 02/68-09 - AB-Dekon Zivil

            FwA-R-Boot 2 - Rettungsboot
            FwA-S-Boote 2 - Schlauchboote
            FwA-MKS
            FwA-Kippmulde

            AB-KatS 1
            AB-Mulde 1
            AB-Mulde 2
            AB-Mulde 4
            AB-Mulde 5

            Reserve:

            Florian Dresden 06/10-01 - KdoW
            Florian Dresden 06/14-02 - ELW U-Dienst
            Florian Dresden 06/24-01 - TLF 24/50
            Florian Dresden 06/33-01 - DLA(K) 23/12
            Florian Dresden 06/40-01 - HLF 10
            Florian Dresden 06/40-02 - HLF 10
            Florian Dresden 06/49-01 - HLF 20
            Florian Dresden 06/49-03 - HLF 20/20
            Florian Dresden 06/59-01 - GW-Tier
            """;

    /** Eine große Berufsfeuerwehr mit Rettungsdienst: Alles wird erkannt, die Reserve steht unter einer Überschrift, und alles passt hinein. */
    @Test
    void aLargeProfessionalStationFitsWithItsReserve() {
        for (String text : List.of(RESCUE + "\n" + FIRE, FIRE + "\n" + RESCUE)) {
            JsonNode reading = read(text);
            assertThat(reading.get("type").asText()).isEqualTo("feuerwache");
            assertThat(reading.get("staffing").asText()).isEqualTo("PROFESSIONAL");
            JsonNode lines = reading.get("lines");
            List<String> unknown = new java.util.ArrayList<>();
            Map<String, Boolean> reserve = new java.util.LinkedHashMap<>();
            lines.forEach(l -> {
                if (!l.hasNonNull("key")) {
                    unknown.add(l.get("text").asText());
                }
                reserve.put(l.get("text").asText(), l.get("reserve").asBoolean());
            });
            assertThat(unknown).isEmpty();
            assertThat(lines).hasSize(54);
            assertThat(lines.findValuesAsText("key")).contains("ab-dekon-zivil", "ab-dekon-p", "ab-kats", "anh-kippmulde", "anh-mks");
            reserve.forEach((line, is) -> assertThat(is).as(line).isEqualTo(line.contains("Reserve") || line.contains(" 06/")));
            lines.forEach(l -> assertThat(l.hasNonNull("duty")).as(l.get("text").asText()).isFalse());
            Map<String, Integer> counts = new java.util.LinkedHashMap<>();
            lines.forEach(l -> counts.merge(l.get("key").asText(), l.get("count").asInt(), Integer::sum));
            Map<String, Object> plan = Map.of("type", "feuerwache", "volunteer", false,
                    "items", counts.entrySet().stream().map(e -> item(e.getKey(), e.getValue())).toList());
            JsonNode draft = ok(player.post("/api/v1/blueprints/draft", plan));
            assertThat(draft.get("dropped")).as("%s", draft.get("dropped")).isEmpty();
            assertThat(draft.get("extensions").toString()).contains("\"gebaeudekomplex\"", "\"gebaeudekomplex-2\"");
        }
    }

    @Test
    void headingsSayHowTheVehiclesBelowAreStaffed() {
        assertThat(marked("""
                HLF 20
                Reservefahrzeuge der BF:
                LF 10
                Drehleiter
                Rettungsdienst:
                RTW
                Reserve: HLF 10, KTW
                MTW
                Ersatzfahrzeuge
                TLF 3000
                RTW (24 h)
                KTW
                Springerfahrzeuge:
                GW-Tier
                Außer Dienst:
                LF 8/6
                TSF
                Einsatzfahrzeuge
                NEF
                Reserve HLF 20
                RTW
                """)).containsExactly("hlf-20", "lf-10 R", "dlk-23 R", "rtw", "hlf-10 R", "ktw R", "mtf", "tlf-3000 R", "rtw", "ktw", "gw-tier S", "nef", "hlf-20 R", "rtw");
    }

    private static String times(JsonNode line) {
        List<String> days = new java.util.ArrayList<>();
        line.get("duty").get("days").forEach(d -> days.add(d.get("day").asInt() + " " + d.get("from").asText() + "-" + d.get("to").asText()));
        return String.join(", ", days);
    }

    @Test
    void vehiclesOfThePlanGetTheirDutyHoursAndReserve() {
        money(50_000_000);
        Map<String, Object> day = Map.of("days", List.of(Map.of("day", 1, "from", "07:00", "to", "19:00")), "reserve", false);
        assertThat(player.post("/api/v1/blueprints", Map.of("name", "Hauptwache", "keep", 0, "plan",
                plan(Map.of("key", "lf-20", "count", 1, "marks", List.of(Map.of("days", List.of(), "reserve", false)))))).status()).isEqualTo(400);
        begin(0, plan(Map.of("key", "lf-20", "count", 3, "marks", List.of(Map.of("reserve", true), day))));
        work(8);
        assertThat(count("lf-20")).isEqualTo(3);
        List<String> state = db.sql("SELECT reserve || ' ' || coalesce(duty_json -> 'days' -> 0 ->> 'from', 'immer') FROM vehicles WHERE user_id = :id ORDER BY id").param("id", player.id)
                .query(String.class).list();
        // Die Reserve wird zuletzt gekauft.
        assertThat(state).containsExactly("false 07:00", "false immer", "true immer");
    }

    private static Map<String, Object> mark(String callsign, boolean reserve) {
        return Map.of("callsign", callsign, "reserve", reserve);
    }

    private List<String> callsigns() {
        return db.sql("SELECT callsign FROM vehicles WHERE user_id = :id ORDER BY id").param("id", player.id).query(String.class).list();
    }

    @Test
    void theListNamesTheVehicles() {
        JsonNode lines = read("""
                Freiwillige Feuerwehr Musterstadt
                Florian Musterstadt 1/46-1 - HLF 20/16 - MAN TGM
                2x LF 20 KatS
                Florian Musterstadt 1/33-1 - DLA(K) 23/12 (Reserve, Rotation mit 33-02)
                """).get("lines");
        assertThat(lines.findValues("callsigns").stream().map(JsonNode::toString)).containsExactly("[\"Florian Musterstadt 1/46-1\"]", "[]", "[\"Florian Musterstadt 1/33-1\"]");
    }

    @Test
    void vehiclesOfThePlanGetTheirCallsigns() {
        money(50_000_000);
        // Die Reserve kommt zuletzt und behält dabei ihren Namen. Ohne Angabe vergibt das Spiel einen.
        begin(0, plan(Map.of("key", "lf-20", "count", 4, "marks", List.of(mark("Florian Musterstadt 1/44-9", true), mark(" Florian Musterstadt 1/44-1 ", false), mark("  ", false)))));
        work(8);
        assertThat(callsigns()).hasSize(4).startsWith("Florian Musterstadt 1/44-1").endsWith("Florian Musterstadt 1/44-9").doesNotContain("", "  ");
        assertThat(db.sql("SELECT callsign_own FROM vehicles WHERE user_id = :id ORDER BY id").param("id", player.id).query(Boolean.class).list()).containsExactly(true, false, false, true);
        assertThat(player.post("/api/v1/blueprints", Map.of("name", "X", "keep", 0, "plan", plan(Map.of("key", "lf-20", "count", 1, "marks", List.of(mark("x".repeat(61), false)))))).status()).isEqualTo(400);
        assertThat(player.post("/api/v1/blueprints", Map.of("name", "X", "keep", 0, "plan", plan(Map.of("key", "lf-20", "count", 1, "marks", List.of(mark("a\u0007b", false)))))).status()).isEqualTo(400);
    }

    @Test
    void callsignsArePlannedAheadAndFiltered() {
        List<String> words = settings.getStrings("moderation.words");
        settings.set("moderation.words", List.of("quatschwort"));
        try {
            Map<String, Object> bad = Map.of("name", "X", "keep", 0, "plan", plan(Map.of("key", "lf-20", "count", 1, "marks", List.of(mark("Florian Quatschwort 1", false)))));
            assertThat(player.post("/api/v1/blueprints", bad).body().toString()).contains("Florian Quatschwort 1");
            assertThat(player.post("/api/v1/blueprints/sites", Map.of("start", bad)).status()).isEqualTo(400);
            Map<String, Object> good = Map.of("name", "X", "keep", 0, "plan", plan(Map.of("key", "lf-20", "count", 1, "marks", List.of(mark("Florian Musterstadt 1", false)))));
            assertThat(ok(player.post("/api/v1/blueprints/sites", Map.of("start", good))).findValuesAsText("callsign")).containsExactly("Florian Musterstadt 1");
        } finally {
            settings.set("moderation.words", words);
        }
    }

    /** Beim THW gibt es jeden Namen nur einmal. Ein vergebener hält den Plan nicht auf. */
    @Test
    void aTakenReliefCallsignDoesNotStopThePlan() {
        money(50_000_000);
        String name = "Heros Musterstadt 22/" + player.id;
        Client other = player();
        db.sql("UPDATE users SET credits = 50000000 WHERE id = :id").param("id", other.id).update();
        Map<String, Object> wish = Map.of("type", "thw-ortsverband", "volunteer", false, "lat", BERLIN.lat(), "lon", BERLIN.lon(),
                "items", List.of(Map.of("key", "gkw", "count", 1, "marks", List.of(mark(name, false)))));
        assertThat(ok(player.post("/api/v1/blueprints/draft", wish)).get("taken")).isEmpty();
        ok(other.post("/api/v1/blueprints", Map.of("name", "Fremde Wache", "keep", 0, "plan", wish)));
        begin(0, wish);
        for (int i = 0; i < 8; i++) {
            db.sql("UPDATE jobs SET run_at = now() WHERE type = 'building.construction'").update();
            eventually().until(() -> db.sql("SELECT count(*) FROM constructions c JOIN buildings b ON b.id = c.building_id WHERE b.user_id IN (:id, :other)").param("id", player.id).param("other", other.id)
                    .query(Long.class).single() == 0);
            db.sql("UPDATE blueprints SET next_at = now() - make_interval(secs => CASE WHEN user_id = :other THEN 60 ELSE 0 END)").param("other", other.id).update();
            blueprints.advance();
        }
        assertThat(db.sql("SELECT callsign FROM vehicles WHERE user_id = :id").param("id", other.id).query(String.class).list()).containsExactly(name);
        assertThat(callsigns()).hasSize(1).doesNotContain(name);
        assertThat(db.sql("SELECT count(*) FROM blueprints WHERE user_id = :id").param("id", player.id).query(Long.class).single()).isZero();
        assertThat(ok(player.get("/api/v1/inbox")).toString()).contains("Funkrufnamen des THW").contains(name);
        assertThat(ok(player.post("/api/v1/blueprints/draft", wish)).get("taken").get(0).asText()).isEqualTo(name);
    }

    /** Die neuen Fachgruppen passen mit allem, was dazugehört, in einen Ortsverband. */
    @Test
    void theNewReliefUnitsFitTogether() {
        JsonNode draft = ok(player.post("/api/v1/blueprints/draft", Map.of("type", "thw-ortsverband", "volunteer", false, "lat", BERLIN.lat(), "lon", BERLIN.lon(), "items",
                List.of(item("gkw", 2), item("pkw-ov", 1), item("mtw-ov", 1), item("thw-anh-ov", 1), item("thw-anh-ash", 1), item("lkw-k9", 1), item("thw-anh-kettenbagger", 1), item("thw-anh-tieflader", 1),
                        item("tauchkraftwagen", 1), item("thw-anh-rus", 1), item("thw-anh-schlb", 1), item("mtw-ztr-log", 1), item("belmog", 1), item("thw-anh-nea-300", 1),
                        item("thw-anh-vla", 1), item("thw-anh-wb-egs", 1), item("mlw-5", 3), item("thw-anh-fkh", 1)))));
        assertThat(draft.get("dropped")).as("%s", draft.get("dropped")).isEmpty();
        assertThat(draft.get("extensions").toString()).contains("fachgruppe-bergungstauchen", "zugtrupp-logistik", "oertliche-gefahrenabwehr", "abstuetzsystem-holz");
    }

    /** Mehr Anhänger, als die Fachgruppen unterbringen, stehen auf eigenen Stellplätzen. */
    @Test
    void moreReliefTrailersGetTheirOwnPlaces() {
        JsonNode draft = ok(player.post("/api/v1/blueprints/draft", Map.of("type", "thw-ortsverband", "volunteer", false, "lat", BERLIN.lat(), "lon", BERLIN.lon(), "items",
                List.of(item("gkw", 1), item("mzgw", 1), item("thw-anh-nea-50", 4)))));
        assertThat(draft.get("dropped")).as("%s", draft.get("dropped")).isEmpty();
        assertThat(draft.get("extensions").toString()).contains("thw-anhaenger-stellplatz-1", "thw-anhaenger-stellplatz-2").doesNotContain("gebaeudekomplex");
    }

    /** Listen echter Ortsgruppen, die Spieler gemeldet haben. Von vielen Booten steht dort nur der Name. */
    @Test
    void readsWaterRescueStations() {
        JsonNode coast = read("""
                DLRG OV Musterstadt
                Pelikan Musterkreis 30-10-01 – Kommandowagen (KdoW)
                Pelikan Musterkreis 30-18-01 – Mannschaftstransportwagen (MTW)
                30-78-01 – „Seestern“
                30-78-02 – „Möwe“
                30-78-04 – Luftkissenrettungsboot „HovPod“
                30-78-07 – Schlauchboot
                30-78-09 – „Seehund“ a. D.
                """);
        assertThat(coast.get("type").asText()).isEqualTo("wasserrettungswache");
        JsonNode lines = coast.get("lines");
        assertThat(lines.findValuesAsText("key")).containsExactly("kdow-wasser", "mtw-wasser", "anh-mrb", "anh-mrb", "anh-luftkissenboot", "anh-rtb-1");
        assertThat(lines.get(6).has("key")).as("außer Dienst").isFalse();
        // Geraten ist nur das Boot, von dem bloß der Name dasteht.
        assertThat(lines.findValuesAsText("sure")).containsExactly("true", "true", "false", "false", "true", "true", "false");
        assertThat(lines.get(2).get("callsigns").toString()).contains("30-78-01");
        Map<String, String> expected = new java.util.LinkedHashMap<>();
        expected.put("Pelikan Musterkreis 80/19-1 – Mannschaftstransportwagen (MTW), VW T4", "mtw-wasser");
        expected.put("Pelikan Musterkreis 20-11-01 – Einsatzleitwagen (ELW)", "elw-wasser");
        expected.put("MTW", "mtw-wasser");
        expected.put("ELW 1", "elw-wasser");
        expected.put("KdoW", "kdow-wasser");
        expected.put("MTW-Strömungsrettung", "mtf-stroemung");
        expected.put("Pelikan 30/57-1 – Gerätewagen Wasserrettung", "gw-wasserrettung");
        expected.put("GW-Tauch", "gw-tauchen");
        expected.put("30-79-1 – Mehrzweckboot", "anh-mzb");
        expected.put("IRB 1", "anh-rtb-1");
        expected.put("Hovercraft", "anh-luftkissenboot");
        expected.put("Boot „Libelle“", "anh-mrb");
        expected.put("Kater Musterkreis 71/88-01", "anh-mrb");
        expected.forEach((row, key) -> assertThat(read("DLRG OV Musterstadt\n" + row).get("lines").findValuesAsText("key")).as(row).containsExactly(key));
        // Bei anderen Wachen heißt dieselbe Kennung etwas anderes.
        assertThat(read("Feuerwache Musterstadt\nHLF 20\n30-78-01").get("lines").findValuesAsText("key")).containsExactly("hlf-20");

        JsonNode draft = ok(player.post("/api/v1/blueprints/draft", Map.of("type", "wasserrettungswache", "volunteer", false, "lat", BERLIN.lat(), "lon", BERLIN.lon(), "items",
                List.of(item("kdow-wasser", 1), item("elw-wasser", 1), item("mtw-wasser", 2), item("anh-mrb", 5), item("anh-luftkissenboot", 1), item("anh-rtb-1", 1)))));
        assertThat(draft.get("dropped")).as("%s", draft.get("dropped")).isEmpty();
    }

    /** Hubschrauber und die Medizinische Task Force. „MTF“ allein bleibt ein Mannschaftstransportfahrzeug. */
    @Test
    void readsHelicoptersAndTheMedicalTaskForce() {
        JsonNode base = read("Luftrettungszentrum Musterstadt\nRTH Christoph 99\nITH Christoph Muster\nITH mit Winde\nRTH mit Winde\nIntensivtransporthubschrauber");
        assertThat(base.get("type").asText()).isEqualTo("luftrettungsstation");
        assertThat(base.get("name").asText()).isEqualTo("Luftrettungszentrum Musterstadt");
        assertThat(base.get("lines").findValuesAsText("key")).containsExactly("rth", "ith", "ith-winde", "rth-winde", "ith");
        JsonNode local = read("DRK Ortsverein Musterstadt\nMTW\nMTF\nMTW MTF\nMTW (MTF)\nMTF-MTW\nMannschaftstransportwagen Medizinische Task Force\nKTW Typ B MTF\nKdoW MTF\nKdoW");
        assertThat(local.get("type").asText()).isEqualTo("seg-standort");
        assertThat(local.get("lines").findValuesAsText("key")).containsExactly("mtw-seg", "mtw-seg", "mtf-mtw", "mtf-mtw", "mtf-mtw", "mtf-mtw", "mtf-ktw", "mtf-fuehrung", "kdow-seg");
        assertThat(read("DRK Ortsverein Musterstadt\nMTW/MTF").get("lines").findValuesAsText("key")).containsExactly("mtw-seg");
        // Der Betreiber des Hubschraubers in der Liste macht aus der Rettungswache keine Luftrettungsstation.
        assertThat(read("Rettungszentrum Musterstadt\nRTW\nNEF\nRTH Christoph 99 (DRF Luftrettung)").get("type").asText()).isEqualTo("rettungswache");
    }

    /** MTW, KdoW und ELW hat jede Organisation. Nur die Überschrift macht daraus eine Wasserrettungswache. */
    @Test
    void commonNamesDoNotTurnOtherStationsIntoWaterRescue() {
        Map<String, String> expected = new java.util.LinkedHashMap<>();
        expected.put("DRK Ortsverein Musterstadt\nELW 1\nMTW 1\nMTW 2\nKdoW\nGW-San\nKTW-B\nMTW Wasserwacht", "seg-standort");
        expected.put("Rettungszentrum (DRK, DLRG)\nRTW\nNEF\nKdoW\nMTW\nELW", "seg-standort");
        expected.put("Freiwillige Feuerwehr Musterstadt\nKdoW\nELW 1\nMTW\nBoot der DLRG\nLF 10", "feuerwache");
        expected.put("Malteser Musterstadt\nMTW\nMTW\nMZB", "seg-standort");
        expected.put("Ortsverband Musterstadt\nMTW\nPKW\nSchlauchboot", "feuerwache");
        expected.put("DLRG OV Musterstadt\nPelikan Musterkreis 80/19-1 – Mannschaftstransportwagen (MTW), VW T4", "wasserrettungswache");
        expected.put("BRK Wasserwacht Musterstadt\nMTW\nELW", "wasserrettungswache");
        expected.put("DLRG Wasserrettungswache Musterstadt\nKdoW\nMTW\nRTW", "wasserrettungswache");
        expected.put("Wasserrettungswache Musterstadt\nMTW\nELW\nKdoW\nGW-Wasserrettung\nMZB", "wasserrettungswache");
        expected.forEach((text, type) -> assertThat(read(text).get("type").asText()).as(text).isEqualTo(type));
    }

    /** Der lange Strich steht in Funkkennungen und in Uhrzeiten. */
    @Test
    void longDashesStayTimesAndYears() {
        JsonNode lines = read("DRK Rettungswache Musterstadt\nHauptstraße 5–7\nGegründet 1905–1910\nRTW 1/83-1\n(Mo–Fr 7–19 Uhr)\nNEF 1/82–1").get("lines");
        assertThat(lines.findValuesAsText("key")).containsExactly("rtw", "nef");
        assertThat(lines.get(0).get("duty").get("days")).isNotEmpty();
        assertThat(read("DLRG Musterstadt\n30–78–02: „Seestern“\nPelikan Musterstadt 30–79–01: Seehund\n30–78–05.\nMTW 30–19–01").get("lines").findValuesAsText("key"))
                .containsExactly("anh-mrb", "anh-mrb", "anh-mrb", "mtw-wasser");
    }

    /** Nicht alles, was nach Boot klingt, ist eines. */
    @Test
    void guessesOnlyRealBoats() {
        Map<String, List<String>> expected = new java.util.LinkedHashMap<>();
        expected.put("GW-Boot", List.of());
        expected.put("Zugfahrzeug Boot (VW Amarok)", List.of());
        expected.put("30-77-3 – Zugfahrzeug VW Amarok", List.of());
        expected.put("Anhänger für Boot", List.of());
        expected.put("Unser Boot liegt im Sommer am Steg und wird jeden Sonntag geputzt", List.of());
        expected.put("Pelikan Musterkreis 30-88-1", List.of());
        expected.put("30‑78‑01 – „Seestern“", List.of("anh-mrb"));
        expected.put("30–78–01 – „Seestern“", List.of("anh-mrb"));
        expected.put("Rettungsboot „Möwe“", List.of("anh-mrb"));
        expected.put("RTB 1 (Rettungsboot)", List.of("anh-rtb-1"));
        expected.forEach((row, keys) -> {
            JsonNode lines = ok(player.post("/api/v1/blueprints/read", Map.of("text", "DLRG OV Musterstadt\nGW-Tauch\n" + row, "type", "wasserrettungswache"))).get("lines");
            assertThat(lines.findValuesAsText("key")).as(row).containsExactlyElementsOf(java.util.stream.Stream.concat(java.util.stream.Stream.of("gw-tauchen"), keys.stream()).toList());
            if (keys.contains("anh-mrb")) {
                assertThat(lines.get(1).get("sure").asBoolean()).as(row).isFalse();
            }
        });
        // Mit dem Anhänger daneben bleibt ein Boot ohne genannten Typ geraten.
        JsonNode pair = read("DLRG OV Musterstadt\n30-78-01 – „Seestern“\nAnh-MRB").get("lines");
        assertThat(pair).hasSize(1);
        assertThat(pair.get(0).get("sure").asBoolean()).isFalse();
    }

    /** Fahrzeuge des Katastrophenschutzes auf einer Feuerwache. Boot und Anhänger sind ein Stück. */
    @Test
    void readsCivilProtectionAndBoats() {
        JsonNode station = read("""
                Feuerwache Musterstadt
                HLF 20
                Kater Musterstadt 33/74-01 - GW-Bt
                Kater Musterstadt 33/75-01 - GW-V
                Kater Musterstadt 71/58-01 - GW-WR
                Kater Musterstadt 71/88-01 - MRB
                Anh-MRB
                """);
        assertThat(station.get("type").asText()).isEqualTo("feuerwache");
        JsonNode lines = station.get("lines");
        assertThat(lines.findValuesAsText("key")).containsExactly("hlf-20", "gw-betreuung", "gw-verpflegung", "gw-wasserrettung", "anh-mrb");
        assertThat(lines.findValuesAsText("sure")).containsOnly("true");
        assertThat(lines.get(4).get("text").asText()).isEqualTo("Kater Musterstadt 71/88-01 - MRB + Anh-MRB");
        assertThat(lines.get(1).get("callsigns").toString()).contains("Kater Musterstadt 33/74-01");
        // Zwei Boote und ein Anhänger bleiben zwei Boote, ein Anhänger allein bleibt stehen.
        assertThat(read("Feuerwache Musterstadt\nMRB\nMRB\nAnhänger: MRB").get("lines").findValuesAsText("key")).containsExactly("anh-mrb", "anh-mrb");
        assertThat(read("Feuerwache Musterstadt\nLF 20\nAnh-MRB\nFwA-MZB").get("lines").findValuesAsText("key")).containsExactly("lf-20", "anh-mrb", "anh-mzb");
        assertThat(read("Feuerwache Musterstadt\nRTB 1\nFwA-RTB 2\nRTB 2\nMZB 1\nFwA-MZB 2").get("lines").findValuesAsText("key"))
                .containsExactly("anh-rtb-1", "anh-rtb-2", "anh-mzb", "anh-mzb");
        JsonNode two = read("Feuerwache Musterstadt\n2x MRB\n2x Bootsanhänger MRB").get("lines");
        assertThat(two).hasSize(1);
        assertThat(two.get(0).get("count").asInt()).isEqualTo(2);
        assertThat(read("Feuerwache Musterstadt\nMRB\nFwA-MZB").get("lines").findValuesAsText("key")).containsExactly("anh-mrb", "anh-mzb");
    }

    @Test
    void tellsOrganisationsApart() {
        assertThat(read("THW Ortsverband Beispiel\nGKW\nMzGW\nMTW OV\nLKW Ladekran").get("type").asText()).isEqualTo("thw-ortsverband");
        assertThat(read("Rettungswache Nord\nRTW\nRTW\nNEF").get("type").asText()).isEqualTo("rettungswache");
        // Den GW-San gibt es auch auf Feuerwachen, ohne weiteren Hinweis bleibt es beim Ortsverband.
        assertThat(read("Musterstadt\nGW-San\nRTW\nKTW\nMTW").get("type").asText()).isEqualTo("seg-standort");
        assertThat(read("Feuerwache Musterstadt\nHLF 20\nGW-San").get("lines").findValuesAsText("key")).containsExactly("hlf-20", "gw-san");
        assertThat(read("Polizeiinspektion Süd\n3x FuStW\nGefKw").get("type").asText()).isEqualTo("polizeirevier");
        assertThat(read("Werkfeuerwehr Chemiewerk\nHLF 20\nULF").get("staffing").asText()).isEqualTo("werkfeuerwehr");
        assertThat(read("Berufsfeuerwehr Wache 1\nHLF 20\nDLK").get("staffing").asText()).isEqualTo("PROFESSIONAL");
    }

    @Test
    void everyVehicleIsRecognisedByItsOwnName() {
        for (var station : catalog.buildingTypes()) {
            if (!station.active() || station.baseSlots() == 0 || !station.capacity().buildableBy(false)) {
                continue;
            }
            List<String> names = catalog.vehicleTypes().stream().filter(v -> v.active() && v.allowedBuildings().contains(station.key())).map(v -> v.shortName()).toList();
            for (int from = 0; from < names.size(); from += 60) {
                List<String> part = names.subList(from, Math.min(names.size(), from + 60));
                JsonNode lines = ok(player.post("/api/v1/blueprints/read", Map.of("text", String.join("\n", part), "type", station.key()))).get("lines");
                List<String> found = lines.findValuesAsText("key").stream().map(key -> catalog.vehicleTypes().stream().filter(v -> v.key().equals(key))
                        .map(v -> v.shortName()).findFirst().orElse(key)).toList();
                assertThat(found).as(station.key()).isEqualTo(part);
            }
        }
    }

    @Test
    void derivesExtensionsRoomAndPrice() {
        settings.set("construction.timeFactor", 1);
        JsonNode draft = ok(player.post("/api/v1/blueprints/draft", plan(item("lf-20", 4), item("wlf", 1), item("ab-atemschutz", 1), item("mtf-drohne", 1))));
        assertThat(draft.get("extensions").toString()).contains("drohneneinheit").contains("abroll-stellplatz-1");
        assertThat(draft.get("dropped")).isEmpty();
        int base = catalog.buildingTypes().stream().filter(t -> t.key().equals("feuerwache")).findFirst().orElseThrow().baseSlots();
        // Vier Löschfahrzeuge auf allgemeinen Stellplätzen, WLF, Behälter und Drohnenfahrzeug bringen ihre Plätze mit.
        assertThat(draft.get("level").asInt()).isEqualTo(Math.max(0, 4 - base));
        assertThat(draft.get("goods").asLong()).isPositive();
        assertThat(draft.get("minutes").asLong()).isPositive();
        assertThat(draft.get("trainings")).isNotEmpty();
    }

    @Test
    void explainsWhatDoesNotFit() {
        JsonNode draft = ok(player.post("/api/v1/blueprints/draft", plan(item("lf-20", 140), item("rtw", 1), item("turboloescher", 1))));
        assertThat(draft.get("dropped").findValuesAsText("key")).contains("lf-20", "rtw", "turboloescher");
        assertThat(draft.get("dropped").toString()).contains("Werkfeuerwehr");
        assertThat(player.post("/api/v1/blueprints/draft", plan(item("lf-20", 90), item("tsf", 90))).status()).isEqualTo(400);
        assertThat(player.post("/api/v1/blueprints/draft", plan(item("raumschiff", 1))).status()).isEqualTo(400);
    }

    @Test
    void buildsEverythingStepByStep() {
        money(50_000_000);
        long id = begin(0, plan(item("lf-20", 3), item("wlf", 1), item("ab-atemschutz", 1), item("dlk-23", 1)));
        assertThat(count("lf-20")).isZero();
        work(8);
        assertThat(count("lf-20")).isEqualTo(3);
        assertThat(count("wlf")).isEqualTo(1);
        assertThat(count("dlk-23")).isEqualTo(1);
        assertThat(value("SELECT count(*) FROM equipment WHERE building_id = :id", id, Long.class)).isEqualTo(1);
        assertThat(ok(player.get("/api/v1/blueprints"))).isEmpty();
        assertThat(value("SELECT count(*) FROM inbox_messages WHERE user_id = :id AND title = 'Wache fertig ausgebaut'", player.id, Long.class)).isEqualTo(1);
    }

    @Test
    void waitsForCreditsAndKeepsTheReserve() {
        money(50_000_000);
        long id = begin(0, plan(item("lf-20", 2)));
        JsonNode plan = ok(player.get("/api/v1/blueprints")).get(0);
        long planId = plan.get("id").asLong();
        assertThat(plan.get("buildingId").asLong()).isEqualTo(id);
        assertThat(plan.get("cost").asLong()).isPositive();
        ok(player.send("PUT", "/api/v1/blueprints/" + planId, Map.of("paused", false, "keep", 49_990_000), true));
        work(2);
        assertThat(count("lf-20")).isZero();
        assertThat(ok(player.get("/api/v1/blueprints")).get(0).get("note").asText()).contains("Es fehlen noch");
        ok(player.send("PUT", "/api/v1/blueprints/" + planId, Map.of("paused", true, "keep", 0), true));
        work(1);
        assertThat(count("lf-20")).isZero();
        ok(player.send("PUT", "/api/v1/blueprints/" + planId, Map.of("paused", false, "keep", 0), true));
        work(4);
        assertThat(count("lf-20")).isEqualTo(2);
    }

    @Test
    void stepsCanBeSkippedAndPlansCancelled() {
        money(50_000_000);
        // Bis der Schritt gestrichen ist, reicht das Geld nicht, sonst kauft der Zeitplaner manchmal schneller.
        begin(50_000_000, plan(item("lf-20", 1), item("dlk-23", 1)));
        long planId = ok(player.get("/api/v1/blueprints")).get(0).get("id").asLong();
        assertThat(player().send("DELETE", "/api/v1/blueprints/" + planId, null, true).status()).isEqualTo(404);
        ok(player.send("DELETE", "/api/v1/blueprints/" + planId + "/steps/dlk-23", null, true));
        ok(player.send("PUT", "/api/v1/blueprints/" + planId, Map.of("paused", false, "keep", 0), true));
        work(4);
        assertThat(count("lf-20")).isEqualTo(1);
        assertThat(count("dlk-23")).isZero();
        begin(50_000_000, plan(item("lf-20", 1)));
        planId = ok(player.get("/api/v1/blueprints")).get(0).get("id").asLong();
        assertThat(ok(player.send("DELETE", "/api/v1/blueprints/" + planId, null, true))).isEmpty();
        work(2);
        assertThat(count("lf-20")).isEqualTo(1);
    }

    @Test
    void driveAndTypeNumbersAreNoCounts() {
        JsonNode lines = read("""
                TLF 16/25 Unimog 4x4
                HLF 20 - MAN TGM 13.290 6x6
                WLF - MAN TGX 26
                LF 20 (x2)
                LF 10 x3
                """).get("lines");
        assertThat(lines.findValues("count").stream().map(JsonNode::asInt)).containsExactly(1, 1, 1, 2, 3);
    }

    @Test
    void hugeTextsAreReadQuickly() {
        long start = System.nanoTime();
        read("(ex".repeat(13_000));
        read("Wache: a" + " ".repeat(39_000) + "b\nFuhrpark");
        read("LF 20 x\n".repeat(4_900));
        assertThat(System.nanoTime() - start).isLessThan(5_000_000_000L);
    }

    @Test
    void skippingAnExtensionTakesEverythingWithItThatNeedsIt() {
        money(50_000_000);
        begin(0, plan(item("lf-20", 1), item("wlf", 1), item("ab-atemschutz", 1)));
        JsonNode plan = ok(player.get("/api/v1/blueprints")).get(0);
        assertThat(plan.get("items").findValuesAsText("key")).contains("ab-atemschutz");
        plan = ok(player.send("DELETE", "/api/v1/blueprints/" + plan.get("id").asLong() + "/steps/abroll-stellplatz-1", null, true)).get(0);
        assertThat(plan.get("items").findValuesAsText("key")).doesNotContain("ab-atemschutz").contains("lf-20");
        work(5);
        // Für das WLF fehlt jetzt der Platz. Das steht am Plan, bis der Spieler auch das weglässt.
        plan = ok(player.get("/api/v1/blueprints")).get(0);
        assertThat(plan.get("note").asText()).contains("Stellplätze");
        ok(player.send("DELETE", "/api/v1/blueprints/" + plan.get("id").asLong() + "/steps/wlf", null, true));
        work(1);
        assertThat(ok(player.get("/api/v1/blueprints"))).isEmpty();
        assertThat(count("lf-20")).isEqualTo(1);
    }

    @Test
    void aPlanWithoutAnyWayForwardSaysSo() {
        money(50_000_000);
        begin(0, plan(item("lf-20", 1)));
        db.sql("UPDATE blueprints SET content_json = jsonb_set(content_json, '{extensions}', '[\"gibt-es-nicht\"]') WHERE user_id = :id").param("id", player.id).update();
        work(4);
        assertThat(ok(player.get("/api/v1/blueprints")).get(0).get("note").asText()).contains("Lass es weg");
    }

    @Test
    void saysWhenTheBasicVehicleIsMissing() {
        assertThat(ok(player.post("/api/v1/blueprints/draft", plan(item("dlk-23", 1)))).get("notice").asText()).contains("Grundfahrzeug");
        assertThat(ok(player.post("/api/v1/blueprints/draft", plan(item("dlk-23", 1), item("lf-20", 1)))).path("notice").isTextual()).isFalse();
    }

    @Test
    void plansOfBannedPlayersRest() {
        money(50_000_000);
        begin(0, plan(item("lf-20", 1)));
        db.sql("UPDATE users SET banned_until = now() + interval '1 day' WHERE id = :id").param("id", player.id).update();
        work(3);
        assertThat(count("lf-20")).isZero();
    }

    /** Personal kommt nicht mit dem Bauplan, es wird wie bei jeder anderen Wache gewonnen. */
    @Test
    void theStationStartsWithTheUsualStaffOnly() {
        money(50_000_000);
        long planned = begin(0, plan(item("lf-20", 3), item("dlk-23", 1)));
        long usual = ok(player.post("/api/v1/buildings", Map.of("type", "feuerwache", "name", "Vergleich", "volunteer", true, "lat", BERLIN.lat() + 0.01, "lon", BERLIN.lon()))).get("id").asLong();
        work(6);
        String staff = "SELECT count(*) FROM personnel WHERE building_id = :id";
        assertThat(count("lf-20")).isEqualTo(3);
        assertThat(value(staff, usual, Long.class)).isPositive();
        assertThat(value(staff, planned, Long.class)).isEqualTo(value(staff, usual, Long.class));
    }

    @Test
    void theFeatureCanBeSwitchedOff() {
        settings.set("feature.blueprints", false);
        try {
            assertThat(player.post("/api/v1/blueprints/read", Map.of("text", LIST)).status()).isEqualTo(409);
        } finally {
            settings.set("feature.blueprints", true);
        }
    }
}
