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
            RC Pumpe Phantasie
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
    void readsAListAndFindsTheStation() {
        JsonNode reading = read(LIST);
        assertThat(reading.get("type").asText()).isEqualTo("feuerwache");
        assertThat(reading.get("staffing").asText()).isEqualTo("VOLUNTEER");
        assertThat(reading.get("name").asText()).contains("Musterstadt");
        assertThat(reading.get("lines").findValuesAsText("key")).containsExactly("elw-1", "hlf-20", "lf-20-kats", "dlk-23", "wlf", "ab-atemschutz");
        assertThat(reading.get("lines").get(2).get("count").asInt()).isEqualTo(2);
        // Die unbekannte Zeile bleibt sichtbar, damit der Spieler sie selbst zuordnet.
        assertThat(reading.get("lines").get(6).get("text").asText()).isEqualTo("RC Pumpe Phantasie");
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
        assertThat(keys).startsWith("pkw-ov", "mtw-ov", "thw-anh-ov", "stapler-logvg", "mtw-tz", "gkw", "thw-anh-ash", "mzgw", "stapler-logvg", "thw-anh-nea-50", "lkw-k9",
                "thw-kettenbagger", "thw-anh-dle", "thw-anh-tieflader");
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

    /** Die neuen Fachgruppen passen mit allem, was dazugehört, in einen Ortsverband. */
    @Test
    void theNewReliefUnitsFitTogether() {
        JsonNode draft = ok(player.post("/api/v1/blueprints/draft", Map.of("type", "thw-ortsverband", "volunteer", false, "lat", BERLIN.lat(), "lon", BERLIN.lon(), "items",
                List.of(item("gkw", 2), item("pkw-ov", 1), item("mtw-ov", 1), item("thw-anh-ov", 1), item("thw-anh-ash", 1), item("lkw-k9", 1), item("thw-kettenbagger", 1), item("thw-anh-tieflader", 1),
                        item("tauchkraftwagen", 1), item("thw-anh-rus", 1), item("thw-anh-schlb", 1), item("mtw-ztr-log", 1), item("belmog", 1), item("thw-anh-nea-300", 1),
                        item("thw-anh-vla", 1), item("thw-anh-wb-egs", 1), item("mlw-5", 3), item("thw-anh-fkh", 1)))));
        assertThat(draft.get("dropped")).as("%s", draft.get("dropped")).isEmpty();
        assertThat(draft.get("extensions").toString()).contains("fachgruppe-bergungstauchen", "zugtrupp-logistik", "oertliche-gefahrenabwehr", "abstuetzsystem-holz");
    }

    @Test
    void tellsOrganisationsApart() {
        assertThat(read("THW Ortsverband Beispiel\nGKW\nMzGW\nMTW OV\nLKW Ladekran").get("type").asText()).isEqualTo("thw-ortsverband");
        assertThat(read("Rettungswache Nord\nRTW\nRTW\nNEF").get("type").asText()).isEqualTo("rettungswache");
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
        JsonNode draft = ok(player.post("/api/v1/blueprints/draft", plan(item("lf-20", 90), item("rtw", 1), item("turboloescher", 1))));
        assertThat(draft.get("dropped").findValuesAsText("key")).contains("lf-20", "rtw", "turboloescher");
        assertThat(draft.get("dropped").toString()).contains("Werkfeuerwehr");
        assertThat(player.post("/api/v1/blueprints/draft", plan(item("lf-20", 60), item("tsf", 60))).status()).isEqualTo(400);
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
