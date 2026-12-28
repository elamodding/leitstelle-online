package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.node.ObjectNode;
import de.leitstellelive.users.Role;
import de.leitstellelive.vehicles.VehicleService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Funkrufnamen nach den Regeln der Bundesländer. */
class CallsignTest extends AdminFixtures {

    @Autowired
    VehicleService vehicles;

    private void choose(Client player, String land) {
        ok(player.send("PUT", "/api/v1/me/settings", Map.of("callsignScheme", land), true));
    }

    private String nameOf(Client player, long station, String type) {
        return player.buy(station, type).body().get("callsign").asText();
    }

    private List<String> names(long building) {
        return db.sql("SELECT callsign FROM vehicles WHERE building_id = :id ORDER BY id").param("id", building).query(String.class).list();
    }

    @Test
    void everyStateHasItsOwnCodes() {
        Client player = rich();
        long fire = station(player);
        db.sql("UPDATE buildings SET level = 9 WHERE id = :id").param("id", fire).update();
        choose(player, "BY");
        assertThat(nameOf(player, fire, "hlf-20")).matches("Florian .+ 40/1");
        // Jede Kennzahl zählt für sich, ein zweites gleiches Fahrzeug bekommt die 2.
        assertThat(nameOf(player, fire, "lf-20")).matches("Florian .+ 41/1");
        assertThat(nameOf(player, fire, "hlf-20")).matches("Florian .+ 40/2");
        choose(player, "NI");
        assertThat(nameOf(player, fire, "hlf-20")).matches("Florian .+ 01-48-1");
        choose(player, "HE");
        assertThat(nameOf(player, fire, "tsf-w")).matches("Florian .+ 1-48-1");
        choose(player, "NW");
        assertThat(nameOf(player, fire, "hlf-20")).matches("Florian .+ 1 HLF20 1");
        long ems = building(player, "rettungswache", "Rettung");
        choose(player, "BY");
        assertThat(nameOf(player, ems, "rtw")).matches("Rettung .+ 71/1");
        choose(player, "SL");
        assertThat(nameOf(player, ems, "rtw")).matches("Rettung .+ 1-83-1");
    }

    @Test
    void anotherStationInTheSameTownCountsOnWithoutAStationNumber() {
        Client player = rich();
        long first = station(player);
        long second = station(player);
        db.sql("UPDATE buildings SET place = 'Musterstadt' WHERE id IN (:ids)").param("ids", List.of(first, second)).update();
        choose(player, "BY");
        assertThat(nameOf(player, first, "lf-20")).isEqualTo("Florian Musterstadt 41/1");
        assertThat(nameOf(player, second, "lf-20")).isEqualTo("Florian Musterstadt 41/2");
        choose(player, "BW");
        assertThat(nameOf(player, second, "lf-20")).isEqualTo("Florian Musterstadt 2/44-1");
    }

    @Test
    void renumberingKeepsOwnNames() {
        Client player = rich();
        long fire = station(player);
        db.sql("UPDATE buildings SET place = 'Musterstadt' WHERE id = :id").param("id", fire).update();
        choose(player, "BW");
        vehicle(player, fire);
        long mine = vehicle(player, fire);
        ok(player.send("PATCH", "/api/v1/vehicles/" + mine, Map.of("callsign", "Dicke Berta"), true));
        long thw = building(player, "thw-ortsverband", "THW");
        vehicle(player, thw, "gkw");
        String heros = names(thw).get(0);

        choose(player, "BY");
        assertThat(ok2(player.send("POST", "/api/v1/vehicles/callsigns", Map.of("all", false), true)).get("changed").asInt()).isEqualTo(1);
        assertThat(names(fire)).containsExactly("Florian Musterstadt 41/1", "Dicke Berta");
        assertThat(ok2(player.send("POST", "/api/v1/vehicles/callsigns", Map.of("all", true), true)).get("changed").asInt()).isEqualTo(1);
        assertThat(names(fire)).containsExactly("Florian Musterstadt 41/1", "Florian Musterstadt 41/2");
        assertThat(names(thw)).containsExactly(heros);
        assertThat(ok2(player.send("POST", "/api/v1/vehicles/callsigns", Map.of("all", true), true)).get("changed").asInt()).isZero();
    }

    private com.fasterxml.jackson.databind.JsonNode ok2(Response response) {
        ok(response);
        return response.body();
    }

    @Test
    void namesFromBeforeAreRenewedOnceAtTheStart() {
        Client player = rich();
        long fire = station(player);
        db.sql("UPDATE buildings SET place = 'Musterstadt' WHERE id = :id").param("id", fire).update();
        choose(player, "BY");
        long given = vehicle(player, fire);
        long own = vehicle(player, fire);
        db.sql("UPDATE vehicles SET callsign_own = NULL, callsign = 'Florian Musterstadt 7/44/1' WHERE id = :id").param("id", given).update();
        db.sql("UPDATE vehicles SET callsign_own = NULL, callsign = 'Florian Musterstadt Löschbär' WHERE id = :id").param("id", own).update();
        vehicles.run(null);
        assertThat(names(fire)).containsExactly("Florian Musterstadt 41/1", "Florian Musterstadt Löschbär");
        assertThat(db.sql("SELECT callsign_own FROM vehicles WHERE id = :id").param("id", own).query(Boolean.class).single()).isTrue();
    }

    /** So kommt der Schreitbagger aus V143, der als Anhänger keinen Namen hatte. */
    @Test
    void vehiclesWithoutANameGetOneAtTheStart() {
        Client player = rich();
        long fire = station(player);
        long id = vehicle(player, fire);
        String before = names(fire).get(0);
        db.sql("UPDATE vehicles SET callsign = '' WHERE id = :id").param("id", id).update();
        vehicles.run(null);
        assertThat(names(fire)).containsExactly(before);
    }

    @Test
    void theTeamChangesCodesAndRenewsAllNames() {
        Client editor = admin(Role.CONTENT_EDITOR);
        Client player = rich();
        long fire = station(player);
        db.sql("UPDATE buildings SET place = 'Musterstadt' WHERE id = :id").param("id", fire).update();
        choose(player, "HB");
        vehicle(player, fire);
        assertThat(names(fire)).containsExactly("Florian Musterstadt 01/44-01");

        var all = editor.get(ADMIN + "/callsigns").body();
        var scheme = java.util.stream.StreamSupport.stream(all.get("schemes").spliterator(), false).filter(s -> s.get("key").asText().equals("HB"))
                .findFirst().orElseThrow();
        assertThat(all.get("standards")).hasSize(16);
        var codes = ((ObjectNode) scheme.get("codes")).deepCopy();
        String path = ADMIN + "/callsigns/HB";
        ok(editor.send("PUT", path, Map.of("patterns", scheme.get("patterns"), "codes", codes.deepCopy().put("lf-20", "99")), true));
        assertThat(ok2(editor.send("POST", ADMIN + "/callsigns/renumber", Map.of(), true)).get("changed").asInt()).isPositive();
        assertThat(names(fire)).containsExactly("Florian Musterstadt 01/99-01");
        // Leer heißt: allgemeine Kennung des Typs.
        ok(editor.send("PUT", path, Map.of("patterns", scheme.get("patterns"), "codes", codes.put("lf-20", "").put("gibt-es-nicht-mehr", "7")), true));
        ok(editor.send("POST", ADMIN + "/callsigns/renumber", Map.of(), true));
        assertThat(names(fire)).containsExactly("Florian Musterstadt 01/44-01");
    }

    private long at(Client player, String type, double lat, double lon) {
        long id = building(player, type, "Wache");
        db.sql("UPDATE buildings SET place = 'Musterstadt', level = 9, geom = ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography WHERE id = :id")
                .param("lat", lat).param("lon", lon).param("id", id).update();
        return id;
    }

    @Test
    void theNearestOfficeGivesItsWord() {
        Client player = rich();
        long hannover = at(player, "polizeirevier", 52.37, 9.73);
        assertThat(nameOf(player, hannover, "fustw")).isEqualTo("Hanno 1/30-1");
        assertThat(nameOf(player, at(player, "polizeirevier", 51.23, 6.78), "fustw")).isEqualTo("Düssel 2/30-1");
        // Das gewählte Land entscheidet über die Liste.
        choose(player, "HE");
        assertThat(nameOf(player, hannover, "fustw")).isEqualTo("Falke 1/30-1");
        // Ohne Kennwort bleibt es bei Organisation und Ort.
        db.sql("UPDATE callsign_schemes SET words_json = '{\"police\": []}' WHERE key = 'SL'").update();
        choose(player, "SL");
        assertThat(nameOf(player, hannover, "fustw")).isEqualTo("Polizei Musterstadt 1/30-1");
    }

    @Test
    void helicoptersCarryTheNumberOfTheirBase() {
        Client player = rich();
        // Die Luftrettung braucht vorher fünf fertige Gebäude.
        for (int i = 0; i < 5; i++) building(player, "feuerwache", "Wache " + i);
        vehicle(player, building(player, "rettungswache", "Rettung"), "rtw");
        long hannover = at(player, "luftrettungsstation", 52.38, 9.80);
        assertThat(fly(player, hannover)).isEqualTo("Christoph 4");
        assertThat(fly(player, hannover)).isEqualTo("Christoph 4-2");
        assertThat(fly(player, at(player, "luftrettungsstation", 52.75, 9.0))).isEqualTo("Christoph Musterstadt");
    }

    private String fly(Client player, long base) {
        return value("SELECT callsign FROM vehicles WHERE id = :id", vehicle(player, base, "rth"), String.class);
    }

    @Test
    void theUpdateRenewsNamesOnce() {
        Client player = rich();
        long police = at(player, "polizeirevier", 52.37, 9.73);
        long given = vehicle(player, police, "fustw");
        db.sql("UPDATE vehicles SET callsign = 'Polizei Musterstadt 1/30-1' WHERE id = :id").param("id", given).update();
        vehicles.run(null);
        assertThat(names(police)).containsExactly("Polizei Musterstadt 1/30-1");
        db.sql("INSERT INTO callsign_renewals SELECT user_id FROM buildings WHERE id = :id").param("id", police).update();
        vehicles.run(null);
        assertThat(names(police)).containsExactly("Hanno 1/30-1");
        assertThat(db.sql("SELECT count(*) FROM callsign_renewals").query(Long.class).single()).isZero();
    }

    @Test
    void theTeamMaintainsTheWords() {
        Client editor = admin(Role.CONTENT_EDITOR);
        db.sql("INSERT INTO places (kind, name, postcode, population, geom) VALUES ('town', 'Kennwortstadt', '', 5000, ST_MakePoint(9.7, 52.4)::geography)").update();
        var scheme = java.util.stream.StreamSupport.stream(editor.get(ADMIN + "/callsigns").body().get("schemes").spliterator(), false)
                .filter(s -> s.get("key").asText().equals("TH")).findFirst().orElseThrow();
        String path = ADMIN + "/callsigns/TH";
        java.util.function.Function<Object, Response> save = words -> editor.send("PUT", path,
                Map.of("patterns", scheme.get("patterns"), "codes", scheme.get("codes"), "words", words), true);
        ok(save.apply(Map.of("eod", List.of(Map.of("place", "kennwortstadt", "word", "Donner")))));
        assertThat(db.sql("SELECT words_json -> 'eod' -> 0 ->> 'lat' FROM callsign_schemes WHERE key = 'TH'").query(String.class).single()).startsWith("52.4");
        for (Object bad : List.of(Map.of("eod", List.of(Map.of("place", "Gibt es nicht", "word", "Donner"))), Map.of("eod", List.of(Map.of("place", "Kennwortstadt", "word", "{nr}"))),
                Map.of("gibt-es-nicht", List.of()))) {
            assertThat(save.apply(bad).status()).isEqualTo(400);
        }
        // Ohne Kennwörter in der Anfrage bleiben sie, wie sie sind.
        ok(editor.send("PUT", path, Map.of("patterns", scheme.get("patterns"), "codes", scheme.get("codes")), true));
        assertThat(db.sql("SELECT words_json -> 'eod' -> 0 ->> 'word' FROM callsign_schemes WHERE key = 'TH'").query(String.class).single()).isEqualTo("Donner");
        ok(save.apply(scheme.get("words")));
    }
}
