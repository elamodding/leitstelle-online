package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog.PersonGroup;
import de.leitstellelive.missions.MissionGenerator;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Erweiterungen, die Fahrzeuge freischalten, Ausrüstung, Spezialisierungen und Großraumfahrzeuge. */
class EquipmentTest extends StaffFixtures {

    @Autowired
    de.leitstellelive.vehicles.LowLoaders lowLoaders;
    @Autowired
    MissionGenerator generator;
    @Autowired
    BuildingService buildings;
    @Autowired
    Catalog catalog;

    /** Feuerwache mit einem Löschfahrzeug und fertigen Erweiterungen, ohne deren Bauzeit abzuwarten. */
    private long fireStation(Client player, String... extensions) {
        long station = building(player, "feuerwache", "Hauptwache");
        bought(player, station, "lf-20");
        built(station, extensions);
        return station;
    }

    private void built(long station, String... extensions) {
        if (extensions.length == 0) {
            return;
        }
        db.sql("UPDATE buildings SET extensions_json = :e::jsonb WHERE id = :id").param("id", station)
                .param("e", Arrays.stream(extensions).collect(Collectors.joining("\",\"", "[\"", "\"]"))).update();
    }

    private Response equip(Client player, long station, String type) {
        return player.post("/api/v1/buildings/" + station + "/equipment", Map.of("type", type));
    }

    private long equipped(Client player, long station, String type) {
        Response response = equip(player, station, type);
        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
        JsonNode list = response.body().get("equipment");
        return list.get(list.size() - 1).get("id").asLong();
    }

    private Response load(Client player, long equipment, Long vehicle) {
        return player.send("PUT", "/api/v1/equipment/" + equipment + "/vehicle",
                vehicle == null ? Map.of() : Map.of("vehicleId", vehicle), true);
    }

    private Response arrange(Client player, long vehicle, Long... equipment) {
        return player.send("PUT", "/api/v1/vehicles/" + vehicle + "/equipment", Map.of("equipment", List.of(equipment)), true);
    }

    /** Im Alarmierungsmenü wechselt ein WLF mit einem Griff seinen Behälter, auch wenn der noch auf einem anderen steht. */
    @Test
    void aVehicleSwapsItsWholeLoadAtOnce() {
        Client player = rich();
        long station = fireStation(player, "anhaenger-stellplatz-1", "abroll-stellplatz-1", "abroll-stellplatz-2");
        db.sql("UPDATE buildings SET level = 5 WHERE id = :id").param("id", station).update();
        long first = bought(player, station, "wlf");
        long second = bought(player, station, "wlf");
        long ruest = equipped(player, station, "ab-ruest");
        long other = equipped(player, station, "ab-ruest");
        assertThat(load(player, ruest, first).status()).isEqualTo(200);
        assertThat(load(player, other, second).status()).isEqualTo(200);

        assertThat(arrange(player, first, other).status()).isEqualTo(200);
        assertThat(carrier(other)).isEqualTo(first);
        assertThat(carrier(ruest)).isNull();

        // Zwei Behälter passen nicht. Dann bleibt alles, wie es war.
        assertThat(arrange(player, second, other, ruest).status()).isEqualTo(409);
        assertThat(carrier(other)).isEqualTo(first);
        assertThat(carrier(ruest)).isNull();

        assertThat(arrange(player, first).status()).isEqualTo(200);
        assertThat(carrier(other)).isNull();
        assertThat(arrange(rich(), first, other).status()).isEqualTo(404);
        db.sql("UPDATE vehicles SET status = 3 WHERE id = :id").param("id", first).update();
        assertThat(arrange(player, first, other).status()).isEqualTo(409);
    }

    /** Rollcontainer brauchen die Ladefläche des Behälters, egal in welcher Reihenfolge sie genannt sind. Wer ihn abgibt, lädt auch sie ab. */
    @Test
    void modulesMoveTogetherWithTheContainerTheyStandOn() {
        Client player = rich();
        long station = fireStation(player, "lagerraum", "abroll-stellplatz-1", "abroll-stellplatz-2");
        db.sql("UPDATE buildings SET level = 5 WHERE id = :id").param("id", station).update();
        long first = bought(player, station, "wlf");
        long second = bought(player, station, "wlf");
        long module = equipped(player, station, "rc-schlauch");
        long flat = equipped(player, station, "ab-l");
        assertThat(arrange(player, first, module).status()).as("ohne Ladefläche").isEqualTo(409);
        assertThat(arrange(player, first, module, flat).status()).isEqualTo(200);
        assertThat(carrier(module)).isEqualTo(first);
        assertThat(carrier(flat)).isEqualTo(first);

        assertThat(arrange(player, second, flat).status()).isEqualTo(200);
        assertThat(carrier(flat)).isEqualTo(second);
        assertThat(carrier(module)).isNull();

        // Was noch an einer Einsatzstelle steht, kann nicht mit.
        assertThat(arrange(player, second).status()).isEqualTo(200);
        db.sql("INSERT INTO dropped_containers (equipment_id, geom, address, usable_types, dropped_at) SELECT :id, geom, 'Hauptstraße 1', '{}', now() FROM buildings WHERE id = :station")
                .param("id", flat).param("station", station).update();
        assertThat(arrange(player, second, flat).status()).isEqualTo(409);
    }

    private Long carrier(long equipment) {
        return db.sql("SELECT vehicle_id FROM equipment WHERE id = :id").param("id", equipment).query(Long.class)
                .optional().orElse(null);
    }

    private long price(Client player, String path) {
        Response offer = player.get(path + "/resale");
        assertThat(offer.status()).as("%s", offer.body()).isEqualTo(200);
        return offer.body().get("price").asLong();
    }

    @Test
    void furtherStepsHoldMoreTrailersAndContainers() {
        Client player = rich();
        long station = fireStation(player, "anhaenger-stellplatz-1", "anhaenger-stellplatz-2", "anhaenger-stellplatz-3", "abroll-stellplatz-1", "abroll-stellplatz-2", "abroll-stellplatz-3");
        for (int i = 0; i < 4; i++) {
            equipped(player, station, "anh-schlauch");
        }
        assertThat(equip(player, station, "anh-schlauch").status()).isEqualTo(409);
        for (int i = 0; i < 9; i++) {
            equipped(player, station, "ab-ruest");
        }
        assertThat(equip(player, station, "ab-ruest").status()).isEqualTo(409);
    }

    /** Der Ortsverband hat eigene Plätze für Anhänger. Der Mehrzweckanhänger steht weiter bei seinem Zugfahrzeug. */
    @Test
    void theReliefStationHoldsMoreTrailers() {
        Client player = rich();
        long station = building(player, "thw-ortsverband", "Ortsverband");
        built(station, "tz1-notversorgung");
        equipped(player, station, "thw-anh-nea-50");
        assertThat(equip(player, station, "thw-anh-nea-50").status()).isEqualTo(409);
        built(station, "tz1-notversorgung", "thw-anhaenger-stellplatz-1", "thw-anhaenger-stellplatz-2", "thw-anhaenger-stellplatz-3");
        for (int i = 0; i < 4; i++) {
            equipped(player, station, "thw-anh-nea-50");
        }
        assertThat(equip(player, station, "thw-anh-nea-50").status()).isEqualTo(409);
        // Ein Stellplatz allein schaltet keine Fachgruppe frei.
        assertThat(equip(player, station, "thw-anh-nea-200").status()).isEqualTo(409);
        var type = catalog.buildingTypes().stream().filter(t -> t.key().equals("thw-ortsverband")).findFirst().orElseThrow();
        assertThat(catalog.equipmentTypes().stream().filter(e -> List.of("thw-anh-ov", "thw-anh-egs", "thw-anh-lima", "thw-anh-hab").contains(e.key())))
                .hasSize(4).noneMatch(type::needsBay);
        // Kein Schlüssel wie bei der Feuerwache, sonst kämen an den Ortsverband Einsätze für Anhänger der Feuerwehr.
        var fire = catalog.buildingTypes().stream().filter(t -> t.key().equals("feuerwache")).findFirst().orElseThrow();
        assertThat(type.extensions().stream().map(Catalog.Extension::key).filter(k -> k.contains("anhaenger")))
                .hasSize(6).doesNotContainAnyElementsOf(fire.extensions().stream().map(Catalog.Extension::key).toList());
    }

    /** Bagger und Stapler gibt es nur noch auf dem Tieflader. So stehen sie noch auf Wachen aus der Zeit davor. */
    private long old(Client player, long station, String key) {
        assertThat(player.buy(station, key).status()).as("nicht mehr einzeln zu kaufen").isEqualTo(409);
        long id = db.sql("INSERT INTO vehicles (user_id, building_id, type_id, callsign, crew, geom, bought_in) SELECT b.user_id, b.id, t.id, :name, 0, b.geom, b.id "
                + "FROM buildings b, vehicle_types t WHERE b.id = :station AND t.key = :key RETURNING id").param("name", "Heros " + uniqueName()).param("station", station).param("key", key)
                .query(Long.class).single();
        db.sql("INSERT INTO transactions (user_id, amount, balance_after, reason, ref_type, ref_id) SELECT user_id, -(SELECT cost FROM vehicle_types WHERE key = :key), 0, 'Fahrzeug', 'vehicle', id "
                + "FROM vehicles WHERE id = :id").param("key", key).param("id", id).update();
        return id;
    }

    /** Selbst fährt der Geländestapler höchstens 30 km/h. Auf dem Tieflader zieht ihn der Lkw, das Umstellen kostet nichts. */
    @Test
    void aForkliftMovesOntoALowLoader() {
        Client player = rich();
        long station = building(player, "thw-ortsverband", "Ortsverband");
        built(station, "trupp-verbrauchsgueter");
        bought(player, station, "gkw");
        long truck = bought(player, station, "mlw-4-logvg");
        long forklift = old(player, station, "stapler-logvg");
        long paid = value("SELECT -sum(amount)::bigint FROM transactions WHERE ref_type = 'vehicle' AND ref_id = :id", forklift, Long.class);
        String path = "/api/v1/vehicles/" + forklift + "/trailer";

        assertThat(rich().post(path, Map.of()).status()).isEqualTo(404);
        assertThat(player.post("/api/v1/vehicles/" + truck + "/trailer", Map.of()).status()).as("passt auf keinen Tieflader").isEqualTo(400);
        db.sql("UPDATE vehicles SET status = 3 WHERE id = :id").param("id", forklift).update();
        assertThat(player.post(path, Map.of()).status()).as("unterwegs").isEqualTo(409);
        lowLoaders.run();
        assertThat(value("SELECT count(*) FROM vehicles WHERE id = :id", forklift, Long.class)).as("erst nach der Rückkehr").isEqualTo(1);
        db.sql("UPDATE vehicles SET status = 2 WHERE id = :id").param("id", forklift).update();
        db.sql("UPDATE vehicles SET status = 3 WHERE id = :id").param("id", truck).update();
        lowLoaders.run();
        assertThat(value("SELECT count(*) FROM vehicles WHERE id = :id", forklift, Long.class)).as("wartet auf den Lkw").isEqualTo(1);
        db.sql("UPDATE vehicles SET status = 2 WHERE id = :id").param("id", truck).update();

        long before = credits(player);
        lowLoaders.run();
        assertThat(credits(player)).isEqualTo(before);
        assertThat(value("SELECT count(*) FROM vehicles WHERE id = :id", forklift, Long.class)).isZero();
        long trailer = value("SELECT id FROM equipment WHERE building_id = :id", station, Long.class);
        assertThat(value("SELECT vehicle_id FROM equipment WHERE id = :id", trailer, Long.class)).as("hängt gleich am Lkw").isEqualTo(truck);
        assertThat(price(player, "/api/v1/equipment/" + trailer)).as("der Kauf des Staplers zählt").isEqualTo(paid / 2);
        assertThat(value("SELECT count(*) FROM transactions WHERE ref_type = 'vehicle' AND ref_id = :id", forklift, Long.class)).isZero();
    }

    /** Der Kettenbagger kommt auf den leeren Tieflader, der schon da ist. Ohne ihn bekommt er einen dazu, der Schreitbagger ebenso. */
    @Test
    void excavatorsUseTheLowLoaderThatIsAlreadyThere() {
        Client player = rich();
        long station = building(player, "thw-ortsverband", "Ortsverband");
        built(station, "tz1-notversorgung", "tz1-zugtrupp", "fachgruppe-raeumen", "fachgruppe-schwere-bergung", "schreitbagger");
        bought(player, station, "gkw");
        long tipper = bought(player, station, "lkw-k9");
        long loader = equipped(player, station, "thw-anh-tieflader");
        long walking = old(player, station, "thw-schreitbagger");
        long tracked = old(player, station, "thw-kettenbagger");
        db.sql("UPDATE equipment SET vehicle_id = NULL WHERE id = :id").param("id", loader).update();
        db.sql("UPDATE vehicles SET bought_in = NULL WHERE id = :id").param("id", tracked).update();
        lowLoaders.run();
        assertThat(db.sql("SELECT count(*) FROM vehicles WHERE id IN (:ids)").param("ids", List.of(walking, tracked)).query(Long.class).single()).isZero();
        assertThat(db.sql("SELECT t.key FROM equipment e JOIN equipment_types t ON t.id = e.type_id WHERE e.building_id = :id ORDER BY t.key").param("id", station).query(String.class).list())
                .containsExactly("thw-anh-kettenbagger", "thw-anh-schreitbagger");
        assertThat(value("SELECT t.key || ' ' || e.vehicle_id FROM equipment e JOIN equipment_types t ON t.id = e.type_id WHERE e.id = :id", loader, String.class))
                .isEqualTo("thw-anh-kettenbagger " + tipper);
        assertThat(value("SELECT -sum(amount)::bigint FROM transactions WHERE ref_type = 'equipment' AND ref_id = :id", loader, Long.class)).as("beide Käufe zählen")
                .isEqualTo(priceOf("thw-anh-kettenbagger"));
        assertThat(value("SELECT count(*) FROM equipment WHERE building_id = :id AND vehicle_id IS NOT NULL", station, Long.class)).as("beide haben ein Zugfahrzeug").isEqualTo(2);
        assertThat(value("SELECT bought_in IS NULL FROM equipment WHERE id = :id", loader, Boolean.class)).as("der Bagger kam vom Markt").isTrue();
    }

    /** Ohne passenden Lkw steht der Tieflader auf seinem Platz und wartet. Wer den Stapler gefahren hat, steigt später in den Lkw. */
    @Test
    void theDriverOfTheForkliftJoinsTheTruck() {
        Client player = rich();
        long station = building(player, "thw-ortsverband", "Ortsverband");
        db.sql("UPDATE buildings SET volunteer = false WHERE id = :id").param("id", station).update();
        built(station, "trupp-verbrauchsgueter");
        bought(player, station, "gkw");
        long truck = bought(player, station, "mlw-4-logvg");
        long forklift = old(player, station, "stapler-logvg");
        staff(station, 12);
        long driver = value("SELECT max(id) FROM personnel WHERE building_id = :id", station, Long.class);
        train(List.of(driver), "gabelstapler");
        assertThat(assign(player, forklift, List.of(driver)).status()).isLessThan(300);
        Response response = player.post("/api/v1/vehicles/" + forklift + "/trailer", Map.of());
        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
        assertThat(value("SELECT vehicle_id FROM personnel WHERE id = :id", driver, Long.class)).isEqualTo(truck);
        long trailer = response.body().get("equipment").get(0).get("id").asLong();
        assertThat(value("SELECT coalesce(bought_in, 0) FROM equipment WHERE id = :id", trailer, Long.class)).as("zählt beim Abriss").isEqualTo(station);

        // Vom Fahrzeugmarkt: Der Verkäufer hat das Geld schon, beim Abriss gibt es dafür nichts.
        long traded = old(player, station, "stapler-logvg");
        db.sql("UPDATE vehicles SET bought_in = NULL WHERE id = :id").param("id", traded).update();
        lowLoaders.run();
        assertThat(value("SELECT count(*) FROM vehicles WHERE id = :id", traded, Long.class)).as("ohne Stellplatz bleibt er vorerst ein Fahrzeug").isEqualTo(1);
        built(station, "trupp-verbrauchsgueter", "thw-anhaenger-stellplatz-1");
        response = player.post("/api/v1/vehicles/" + traded + "/trailer", Map.of());
        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
        assertThat(value("SELECT count(*) FROM equipment WHERE building_id = :id AND bought_in IS NULL", station, Long.class)).isEqualTo(1);
    }

    private long priceOf(String equipment) {
        return catalog.equipmentTypes().stream().filter(t -> t.key().equals(equipment)).findFirst().orElseThrow().cost();
    }

    @Test
    void vehiclesAndEquipmentCanBeSold() {
        Client player = rich();
        Client stranger = rich();
        long station = fireStation(player);
        long truck = bought(player, station, "lf-20");
        long first = value("SELECT min(id) FROM vehicles WHERE building_id = :id", station, Long.class);
        String path = "/api/v1/vehicles/" + truck;
        long price = price(player, path);
        long paid = value("SELECT -sum(amount)::bigint FROM transactions WHERE ref_type = 'vehicle' AND ref_id = :id", truck, Long.class);
        assertThat(price).isEqualTo(paid / 2).isPositive();

        assertThat(stranger.get(path + "/resale").status()).isEqualTo(404);
        assertThat(stranger.send("DELETE", path + "?price=" + price, null, true).status()).isEqualTo(404);
        assertThat(player.send("DELETE", path + "?price=" + (price + 1), null, true).status()).as("anderer Preis").isEqualTo(409);
        db.sql("UPDATE vehicles SET status = 3 WHERE id = :id").param("id", truck).update();
        assertThat(player.send("DELETE", path + "?price=" + price, null, true).status()).as("unterwegs").isEqualTo(409);
        db.sql("UPDATE vehicles SET status = 2 WHERE id = :id").param("id", truck).update();

        long mission = db.sql("INSERT INTO missions (user_id, org, keyword, description, requirements_json, credits, duration_seconds, geom, address, "
                        + "work_remaining_ms, created_at) VALUES (:user, 'FIRE', 'Test', '', '[]', 1, 60, ST_SetSRID(ST_MakePoint(13, 52), 4326), '', 60000, now()) "
                        + "RETURNING id").param("user", player.id).query(Long.class).single();
        db.sql("INSERT INTO mission_vehicles (mission_id, vehicle_id, state, alarmed_at, arrive_at, transported) VALUES (:m, :v, 'RELEASED', now(), now(), true)")
                .param("m", mission).param("v", truck).update();
        assertThat(player.send("DELETE", path + "?price=" + price, null, true).status()).as("zählt noch im Einsatz").isEqualTo(409);
        db.sql("DELETE FROM missions WHERE id = :id").param("id", mission).update();

        long crew = value("SELECT count(*) FROM personnel WHERE building_id = :id", station, Long.class);
        long before = credits(player);
        assertThat(player.send("DELETE", path + "?price=" + price, null, true).status()).isEqualTo(204);
        assertThat(credits(player)).isEqualTo(before + price);
        assertThat(value("SELECT count(*) FROM vehicles WHERE id = :id", truck, Long.class)).isZero();
        assertThat(value("SELECT count(*) FROM personnel WHERE building_id = :id", station, Long.class)).as("die Besatzung bleibt").isEqualTo(crew);
        assertThat(player.send("DELETE", path + "?price=" + price, null, true).status()).isEqualTo(404);

        db.sql("DELETE FROM transactions WHERE ref_type = 'vehicle' AND ref_id = :id").param("id", first).update();
        assertThat(price(player, "/api/v1/vehicles/" + first)).as("geschenkt").isZero();
        db.sql("UPDATE users SET credits = 0 WHERE id = :id").param("id", player.id).update();
        assertThat(player.send("DELETE", "/api/v1/vehicles/" + first + "?price=0", null, true).status()).as("das letzte Löschfahrzeug ohne Geld für ein neues")
                .isEqualTo(409);
    }

    @Test
    void equipmentPaysPartOfItsPriceBack() {
        Client player = rich();
        long station = fireStation(player, "abroll-stellplatz-1");
        long item = equipped(player, station, "ab-ruest");
        String path = "/api/v1/equipment/" + item;
        long price = price(player, path);
        long before = credits(player);
        assertThat(price).isPositive();
        assertThat(player.send("DELETE", path + "?price=" + (price - 1), null, true).status()).isEqualTo(409);
        assertThat(player.send("DELETE", path + "?price=" + price, null, true).status()).isEqualTo(200);
        assertThat(credits(player)).isEqualTo(before + price);
    }

    @Test
    void extensionsUnlockVehiclesAndBringTheirOwnBays() {
        Client player = rich();
        long station = fireStation(player);
        assertThat(player.buy(station, "wlf").status()).as("braucht nur einen Stellplatz").isEqualTo(200);
        Response locked = equip(player, station, "ab-ruest");
        assertThat(locked.status()).isEqualTo(409);
        assertThat(locked.body().toString()).contains("Abrollbehälter-Stellplatz 1");

        built(station, "abroll-stellplatz-1");
        // Vier allgemeine Plätze, einer davon belegt: Das WLF steht auf seinem eigenen.
        for (int i = 0; i < 3; i++) {
            bought(player, station, "lf-20");
        }
        assertThat(player.buy(station, "lf-20").status()).isEqualTo(409);
        for (int i = 0; i < 3; i++) {
            assertThat(equip(player, station, "ab-ruest").status()).isEqualTo(200);
        }
        assertThat(equip(player, station, "ab-ruest").status()).as("nur drei Plätze für Behälter").isEqualTo(409);
        assertThat(equip(player, station, "thw-anh-hund").status()).isEqualTo(400);
        assertThat(equip(rich(), station, "ab-ruest").status()).isEqualTo(404);
    }

    @Test
    void theBuildingComplexTakesVehiclesTrailersAndContainers() {
        Client player = rich();
        long station = fireStation(player);
        built(station, "gebaeudekomplex");
        for (int i = 0; i < 15; i++) {
            assertThat(equip(player, station, "ab-ruest").status()).isEqualTo(200);
        }
        assertThat(equip(player, station, "ab-ruest").status()).as("15 Plätze nehmen Behälter").isEqualTo(409);
        // Vier allgemeine Plätze bleiben den Fahrzeugen, einer davon ist belegt.
        for (int i = 0; i < 3; i++) {
            bought(player, station, "lf-20");
        }
        assertThat(player.buy(station, "lf-20").status()).isEqualTo(409);
    }

    @Test
    void loadedEquipmentGivesItsVehicleNewFunctions() {
        Client player = rich();
        long station = fireStation(player, "abroll-stellplatz-1");
        long wlf = bought(player, station, "wlf");
        long tank = equipped(player, station, "ab-tank");
        long rescue = equipped(player, station, "ab-ruest");
        staff(station, 20);
        train(freeOf(station).subList(0, 2), "wechsellader");
        assertThat(auto(player, wlf).status()).isEqualTo(200);
        long mission = mission(player, "[{\"type\":\"vehicle\",\"role\":\"RW\",\"count\":1}]", 600, 100,
                PersonGroup.NONE, PersonGroup.NONE);
        long lf = value("SELECT id FROM vehicles WHERE building_id = :id AND id <> " + wlf, station, Long.class);

        assertThat(load(player, rescue, lf).status()).isEqualTo(409);
        assertThat(load(player, tank, wlf).status()).isEqualTo(200);
        assertThat(load(player, rescue, wlf).status()).as("trägt schon einen").isEqualTo(409);
        assertThat(load(player, tank, null).status()).isEqualTo(200);
        assertThat(load(player, rescue, wlf).status()).isEqualTo(200);
        assertThat(carrier(rescue)).isEqualTo(wlf);

        travelMillis = 50;
        player.alarm(mission, wlf);
        awaitStatus(wlf, 4);
        JsonNode view = player.get("/api/v1/state").body().get("missions").get(0);
        assertThat(requirement(view, "requirements", "Rüst").get("present").asInt()).isEqualTo(1);
        assertThat(view.get("helpfulEquipment").get(0)).isNotEmpty();
        assertThat(load(player, rescue, null).status()).as("nur auf der Wache").isEqualTo(409);
        assertThat(player.send("DELETE", "/api/v1/equipment/" + rescue, null, true).status()).isEqualTo(409);
        assertThat(player.send("DELETE", "/api/v1/equipment/" + tank, null, true).status()).isEqualTo(200);
    }

    /** Ohne Lehrgang läuft die große Anlage wie jede andere, die 200 kVA bringt erst jemand mit Ausbildung. */
    @Test
    void aBigGeneratorAlwaysCountsAsGenerator() {
        Client player = rich();
        long station = fireStation(player, "netzersatzanlage-50", "netzersatzanlage-200");
        long trailer = equipped(player, station, "anh-nea-200");
        long lf = value("SELECT id FROM vehicles WHERE building_id = :id", station, Long.class);
        if (carrier(trailer) == null) {
            assertThat(load(player, trailer, lf).status()).isEqualTo(200);
        }
        long mission = mission(player, "[{\"type\":\"vehicle\",\"role\":\"NEA\",\"count\":1},{\"type\":\"vehicle\",\"role\":\"NEA200\",\"count\":1}]", 600, 100,
                PersonGroup.NONE, PersonGroup.NONE);
        travelMillis = 50;
        player.alarm(mission, lf);
        awaitStatus(lf, 4);
        JsonNode needs = player.get("/api/v1/state").body().get("missions").get(0).get("requirements");
        assertThat(needs.get(0).get("present").asInt()).isEqualTo(1);
        assertThat(needs.get(1).get("present").asInt()).isZero();
    }

    @Test
    void aContainerIsPulledUpBeforeLeaving() {
        Client player = rich();
        long station = fireStation(player, "abroll-stellplatz-1");
        long wlf = bought(player, station, "wlf");
        long tank = equipped(player, station, "ab-tank");
        staff(station, 20);
        train(freeOf(station).subList(0, 2), "wechsellader");
        assertThat(auto(player, wlf).status()).isEqualTo(200);
        long mission = mission(player, "[{\"type\":\"vehicle\",\"role\":\"RW\",\"count\":1}]", 600, 100,
                PersonGroup.NONE, PersonGroup.NONE);
        settings.set("turnout.containerSeconds", 30);
        travelMillis = 60_000;

        long lf = value("SELECT id FROM vehicles WHERE building_id = :id AND id <> " + wlf, station, Long.class);
        assertThat(auto(player, lf).status()).isEqualTo(200);
        assertThat(load(player, tank, wlf).status()).isEqualTo(200);

        player.alarm(mission, wlf, lf);
        assertThat(waitingSeconds(lf)).as("ohne Behälter sofort").isLessThan(1);
        assertThat(waitingSeconds(wlf)).isBetween(20.0, 30.0);
    }

    private double waitingSeconds(long vehicle) {
        return value("SELECT extract(epoch FROM depart_at - now()) FROM vehicles WHERE id = :id", vehicle, Double.class);
    }

    @Test
    void rollContainersNeedStorageAndLoadingSpace() {
        Client player = rich();
        long station = fireStation(player);
        long truck = bought(player, station, "gw-l1");
        assertThat(equip(player, station, "rc-oel").status()).as("ohne Lagerraum").isEqualTo(409);
        built(station, "lagerraum");
        long oil = equipped(player, station, "rc-oel");
        long breathing = equipped(player, station, "rc-atemschutz");
        long storm = equipped(player, station, "rc-unwetter");
        assertThat(equip(player, station, "rc-oel").status()).as("40 Lagerplätze sind voll").isEqualTo(409);

        assertThat(load(player, oil, truck).status()).isEqualTo(200);
        assertThat(load(player, breathing, truck).status()).as("10 von 20 sind belegt").isEqualTo(409);
        assertThat(load(player, storm, truck).status()).isEqualTo(200);

        long multi = bought(player, station, "mzf");
        assertThat(load(player, breathing, multi).status()).as("passt nicht ins MZF").isEqualTo(409);
        assertThat(load(player, oil, null).status()).isEqualTo(200);
        assertThat(load(player, oil, multi).status()).isEqualTo(200);
        assertThat(load(player, storm, null).status()).isEqualTo(200);
        assertThat(load(player, storm, multi).status()).as("10 von 15 sind belegt").isEqualTo(409);
    }

    @Test
    void theSmallLogisticsEngineLoadsHosesAndPullsATrailer() {
        Client player = rich();
        long station = fireStation(player, "lagerraum", "anhaenger-stellplatz-1");
        long small = bought(player, station, "tsf-l");
        long hoses = equipped(player, station, "rc-schlauch-klein");
        long oil = equipped(player, station, "rc-oel");
        assertThat(load(player, hoses, small).status()).isEqualTo(200);
        assertThat(load(player, oil, small).status()).as("15 von 15 sind belegt").isEqualTo(409);
        assertThat(load(player, hoses, null).status()).isEqualTo(200);
        assertThat(load(player, oil, small).status()).isEqualTo(200);
        long trailer = equipped(player, station, "anh-schlauch");
        assertThat(load(player, trailer, null).status()).isEqualTo(200);
        assertThat(load(player, trailer, small).status()).isEqualTo(200);
    }

    @Test
    void modulesLeaveTheVehicleWithTheirContainer() {
        Client player = rich();
        long station = fireStation(player, "abroll-stellplatz-1", "lagerraum");
        long wlf = bought(player, station, "wlf");
        long flat = equipped(player, station, "ab-l");
        long oil = equipped(player, station, "rc-oel");
        assertThat(load(player, oil, wlf).status()).isEqualTo(409);
        assertThat(load(player, flat, wlf).status()).isEqualTo(200);
        assertThat(load(player, oil, wlf).status()).isEqualTo(200);
        assertThat(load(player, flat, null).status()).isEqualTo(200);
        assertThat(carrier(oil)).isNull();
    }

    @Test
    void trailersGetTheirVehicleWhenBought() {
        Client player = rich();
        long station = fireStation(player, "anhaenger-stellplatz-1", "anhaenger-stellplatz-2");
        long lf = value("SELECT id FROM vehicles WHERE building_id = :id", station, Long.class);
        long first = equipped(player, station, "anh-schlauch");
        assertThat(carrier(first)).isEqualTo(lf);
        long second = equipped(player, station, "anh-schlauch");
        assertThat(carrier(second)).as("jedes Fahrzeug zieht nur einen").isNull();
        long next = bought(player, station, "lf-10");
        assertThat(carrier(second)).as("wartender Anhänger kommt ans neue Fahrzeug").isEqualTo(next);
        // Aus einem Update kann ein Anhänger zu viel stammen. Fahrzeuge lassen sich trotzdem kaufen.
        db.sql("INSERT INTO equipment (user_id, building_id, type_id) SELECT user_id, building_id, type_id FROM equipment "
                + "WHERE id = :id").param("id", second).update();
        assertThat(player.buy(station, "lf-10").status()).isEqualTo(200);
        assertThat(equip(player, station, "anh-schlauch").status()).isEqualTo(409);
    }

    @Test
    void boatsAreTrailersThatLeaveWithTheirVehicle() {
        Client player = rich();
        fireStation(player);
        // Ohne Geländedaten lässt sich an der Küste nicht bauen.
        long station = building(player, "feuerwache", "Hafen");
        db.sql("UPDATE buildings SET type_id = (SELECT id FROM building_types WHERE key = 'seenotrettungsstation') "
                + "WHERE id = :id").param("id", station).update();
        assertThat(equip(player, station, "anh-srb").status()).as("ohne Zugfahrzeug").isEqualTo(409);
        assertThat(player.buy(station, "srb-gespann").status()).isBetween(400, 409);
        long tow = bought(player, station, "zf-see");
        long boat = equipped(player, station, "anh-srb");
        assertThat(carrier(boat)).isEqualTo(tow);
        assertThat(carrier(equipped(player, station, "anh-srb"))).as("das zweite Boot wartet, bis das Zugfahrzeug frei ist").isNull();
        staff(station, 5);
        assertThat(auto(player, tow).status()).isEqualTo(200);
        assertThat(generator.possible(player.id)).anyMatch(t -> t.key().equals("see-motorboot-antrieb"));
        long mission = mission(player, "[{\"type\":\"vehicle\",\"role\":\"SRB\",\"count\":1}]", 600, 100,
                PersonGroup.NONE, PersonGroup.NONE);
        travelMillis = 50;
        player.alarm(mission, tow);
        awaitStatus(tow, 4);
        assertThat(requirement(player.get("/api/v1/state").body().get("missions").get(0), "requirements",
                "Seenotrettungsboot").get("present").asInt()).isEqualTo(1);
    }

    @Test
    void equipmentMovesWithItsVehicleOnlyWhereItFits() {
        Client player = rich();
        long station = fireStation(player, "anhaenger-stellplatz-1");
        long other = building(player, "feuerwache", "Nebenwache");
        long lf = bought(player, station, "lf-10");
        long hose = equipped(player, station, "anh-schlauch");
        assertThat(load(player, hose, lf).status()).isEqualTo(200);

        assertThat(relocate(player, lf, other).status()).as("kein Platz für den Anhänger").isEqualTo(409);
        assertThat(value("SELECT building_id FROM equipment WHERE id = :id", hose, Long.class)).isEqualTo(station);
        built(other, "anhaenger-stellplatz-1");
        assertThat(relocate(player, lf, other).status()).isEqualTo(200);
        assertThat(value("SELECT building_id FROM equipment WHERE id = :id", hose, Long.class)).isEqualTo(other);
        assertThat(carrier(hose)).isEqualTo(lf);
    }

    @Test
    void medicalSupplyTruckNeedsTheAmbulanceExtensionAtAFireStation() {
        Client player = rich();
        long plain = fireStation(player);
        assertThat(player.buy(plain, "gw-san").status()).isEqualTo(409);
        long ems = building(player, "feuerwache", "Mit Rettungsdienst");
        built(ems, "rettungsdienst");
        long truck = bought(player, ems, "gw-san");
        long base = building(player, "seg-standort", "Ortsverband");
        travelMillis = 50;
        for (long target : List.of(base, ems, plain)) {
            // Erst wenn die vorige Überführung ganz vorbei ist, sonst überschreibt sie den Status gleich wieder.
            eventually().until(() -> value("SELECT count(*) FROM jobs WHERE type LIKE 'vehicle.%' AND ref_id = :id", truck, Long.class), n -> n == 0);
            db.sql("UPDATE vehicles SET status = 2 WHERE id = :id").param("id", truck).update();
            Response moved = relocate(player, truck, target);
            assertThat(moved.status()).as("%s", moved.body()).isEqualTo(target == plain ? 409 : 200);
            assertThat(moved.body() == null ? "" : moved.body().toString()).doesNotContain("Status 2");
        }
    }

    /** Eine Feuerwache mit Rettungsdienst genügt, ohne sie nennt die Liste beide Gebäude. */
    @Test
    void aFireStationIsEnoughForMedicalSupplyMissions() {
        Client player = rich();
        building(player, "rettungswache", "Rettungswache");
        assertThat(missing(player, "rd65-dienst-konzert")).contains("1 × Ortsverband Rettungsdienst oder Feuerwache");
        long ems = building(player, "feuerwache", "Mit Rettungsdienst");
        built(ems, "rettungsdienst");
        assertThat(missing(player, "rd65-dienst-konzert")).doesNotContain("Ortsverband").contains("Gerätewagen Sanitätsdienst");
        bought(player, ems, "rtw");
        long supply = bought(player, ems, "gw-san");
        staff(ems, 20);
        train(freeOf(ems), "sanitaetseinsatz");
        assertThat(auto(player, supply).status()).isEqualTo(200);
        bought(player, ems, "ktw");
        bought(player, ems, "ktw");
        assertThat(missing(player, "rd65-dienst-konzert")).isEqualTo("[]");
    }

    private String missing(Client player, String key) {
        String keyword = db.sql("SELECT keyword FROM mission_templates WHERE key = :key").param("key", key).query(String.class).single();
        for (var entry : player.get("/api/v1/missions/possible?filter=ALL&q=" + keyword.replace(" ", "%20")).body().get("entries")) {
            if (entry.get("key").asText().equals(key)) {
                return entry.get("missing").toString();
            }
        }
        throw new AssertionError(key + " fehlt");
    }

    @Test
    void largeAmbulanceTakesSeveralPatientsAndLeavesWhoDoesNotFit() {
        Client player = rich();
        long station = fireStation(player, "rettungsdienst");
        bought(player, station, "rtw");
        long large = bought(player, station, "grtw");
        long hospital = building(player, "krankenhaus", "Klinik");
        long mission = mission(player, NONE_REQUIRED, 1, 1000, patients(3, 1, 1), PersonGroup.NONE);
        staff(station, 20);
        auto(player, large);
        travelMillis = 50;
        player.alarm(mission, large);

        awaitStatus(large, 5);
        assertThat(state(mission)).as("ein Sprechwunsch für alle").isEqualTo("READY,READY,READY");
        assertThat(options(player, large).body().get("persons")).hasSize(3);

        fill(player, mission, hospital, 6);
        assertThat(depart(player, large, hospital).status()).isEqualTo(204);
        assertThat(persons(mission, "state").subList(0, 3)).containsExactly("TRANSPORT", "TRANSPORT", "WAITING");
        eventually().until(() -> persons(mission, "state").subList(0, 2).equals(List.of("ADMITTED", "ADMITTED")));
        eventually().until(vehicleStatus(large), s -> s == 1 || s == 2);
        assertThat(radioTexts(large)).anyMatch(t -> t.startsWith("2 Patienten aufgenommen"));
    }

    /** Die Werkfeuerwehr ist eine Art der Wache: nur beim Bau zu haben, dann aber für immer. */
    @Test
    void plantBrigadesAreChosenWhenBuilding() {
        Client player = rich();
        long usual = fireStation(player);
        assertThat(player.post("/api/v1/buildings/" + usual + "/extensions", Map.of("key", "werkfeuerwehr")).status()).isEqualTo(409);
        Map<String, Object> order = Map.of("type", "feuerwache", "name", "Werk 1", "lat", 52.52, "lon", 13.405, "kind", "werkfeuerwehr");
        long before = value("SELECT credits FROM users WHERE id = :id", player.id, Long.class);
        Response built = player.post("/api/v1/buildings", order);
        assertThat(built.status()).isEqualTo(200);
        long plant = built.body().get("id").asLong();
        assertThat(built.body().get("extensions").toString()).contains("werkfeuerwehr");
        assertThat(built.body().get("volunteer").asBoolean()).isFalse();
        assertThat(db.sql("SELECT reason FROM transactions WHERE user_id = :u AND ref_id = :id AND ref_type = 'building'").param("u", player.id).param("id", plant)
                .query(String.class).list()).anyMatch(t -> t.startsWith("Art der Wache: Werkfeuerwehr"));
        assertThat(before - value("SELECT credits FROM users WHERE id = :id", player.id, Long.class)).isGreaterThan(100_000);
        db.sql("DELETE FROM constructions WHERE building_id = :id").param("id", plant).update();
        String path = "/api/v1/buildings/" + plant + "/extensions/werkfeuerwehr";
        long refund = player.get(path + "/removal").body().path("refund").asLong();
        assertThat(player.send("DELETE", path + "?refund=" + refund, null, true).status()).isEqualTo(409);
        assertThat(player.post("/api/v1/buildings", Map.of("type", "feuerwache", "name", "X", "lat", 52.52, "lon", 13.405, "kind", "rettungsdienst")).status()).isEqualTo(400);
    }

    @Test
    void specializedStationOnlyGetsItsOwnMissions() {
        Client player = rich();
        long station = fireStation(player, "werkfeuerwehr", "spezialisierung-werkfeuerwehr");
        MissionTemplate usual = template("b2-pkw");
        MissionTemplate plant = template("werk-filter");
        assertThat(generator.fitting(usual, buildings.ofUser(player.id))).extracting(Building::id)
                .containsExactly(station);
        assertThat(generator.fitting(plant, buildings.ofUser(player.id))).hasSize(1);

        String path = "/api/v1/buildings/" + station + "/specialization";
        assertThat(player.send("PUT", path, Map.of("key", "werkfeuerwehr"), true).status()).isEqualTo(400);
        assertThat(player.send("PUT", path, Map.of("key", "spezialisierung-werkfeuerwehr"), true).status()).isEqualTo(200);
        assertThat(generator.fitting(usual, buildings.ofUser(player.id))).isEmpty();
        assertThat(generator.fitting(plant, buildings.ofUser(player.id))).hasSize(1);
        assertThat(player.send("PUT", path, Map.of(), true).body().has("specialization")).isFalse();
        assertThat(generator.fitting(usual, buildings.ofUser(player.id))).hasSize(1);
    }

    @Test
    void fireStationWithAmbulancesCountsAsAmbulanceStation() {
        Client player = rich();
        long station = fireStation(player);
        assertThat(player.buy(station, "rtw").status()).isEqualTo(409);
        assertThat(generator.possible(player.id)).noneMatch(t -> t.org().equals("ems"));
        built(station, "rettungsdienst");
        db.sql("UPDATE personnel SET trainings_json = trainings_json || '\"notfallsanitaeter\"' WHERE building_id = :id").param("id", station).update();
        bought(player, station, "rtw");
        assertThat(generator.possible(player.id)).anyMatch(t -> t.key().equals("rd-bauchschmerz"));
    }

    private MissionTemplate template(String key) {
        return catalog.missionTemplates().stream().filter(t -> t.key().equals(key)).findFirst().orElseThrow();
    }


    private List<String> radioTexts(long vehicle) {
        return db.sql("SELECT text FROM radio_messages WHERE vehicle_id = :id ORDER BY id").param("id", vehicle)
                .query(String.class).list();
    }

    @Test
    void aFireEngineTowsTheBoatAndMissionsForItNeedNoDivers() {
        Client player = rich();
        long station = fireStation(player, "wasserrettung", "anhaenger-stellplatz-1");
        long engine = bought(player, station, "hlf-20");
        assertThat(generator.possible(player.id)).noneMatch(t -> t.key().startsWith("mzb-"));

        long boat = equipped(player, station, "anh-mzb");
        assertThat(carrier(boat)).isEqualTo(engine);
        train(crewOf(engine).subList(0, 1), "bootsfuehrer");
        assertThat(auto(player, engine).status()).isEqualTo(200);

        assertThat(generator.possible(player.id)).anyMatch(t -> t.key().equals("mzb-insel"))
                .noneMatch(t -> t.key().equals("wr-person-wasser"));
    }

    /** Motorrettungsboot und GW-Bt bringen einer Feuerwache eigene Einsätze, sobald sie einsatzbereit sind. */
    @Test
    void motorBoatAndCareTruckBringTheirMissions() {
        Client player = rich();
        long station = fireStation(player, "wasserrettung", "verpflegungsdienst", "anhaenger-stellplatz-1");
        long engine = bought(player, station, "hlf-20");
        bought(player, station, "lf-10");
        assertThat(generator.possible(player.id)).noneMatch(t -> t.key().startsWith("mrb116-") || t.key().startsWith("bt116-"));

        long boat = equipped(player, station, "anh-mrb");
        assertThat(carrier(boat)).isEqualTo(engine);
        train(crewOf(engine).subList(0, 1), "bootsfuehrer");
        assertThat(auto(player, engine).status()).isEqualTo(200);
        long care = bought(player, station, "gw-betreuung");
        db.sql("UPDATE vehicles SET crew = 3, status = 2 WHERE id = :id").param("id", care).update();

        assertThat(generator.possible(player.id)).extracting(MissionTemplate::key).contains("mrb116-motorausfall", "bt116-stromausfall");
    }

    /** Ein MTW mit Boot und ein KdoW reichen einer Wasserrettungswache für eigene Einsätze. Die der fehlenden Fahrzeuge bleiben weg. */
    @Test
    void waterRescueStationsGetMissionsForTheirOwnVehicles() {
        Client player = rich();
        long station = building(player, "feuerwache", "Wasserrettung");
        // Bauen ginge nur am Wasser, und die Testdaten haben keins.
        db.sql("UPDATE buildings SET type_id = (SELECT id FROM building_types WHERE key = 'wasserrettungswache'), extensions_json = '[]' WHERE id = :id").param("id", station).update();
        db.sql("UPDATE buildings SET bonus_slots = 5 WHERE id = :id").param("id", station).update();
        long bus = bought(player, station, "mtw-wasser");
        long boat = equipped(player, station, "anh-luftkissenboot");
        assertThat(carrier(boat)).isEqualTo(bus);
        train(crewOf(bus).subList(0, 1), "bootsfuehrer");
        assertThat(auto(player, bus).status()).isEqualTo(200);
        assertThat(generator.possible(player.id)).extracting(MissionTemplate::key).contains("wr153-mtw-abloesung")
                .doesNotContain("wr153-hover-niedrigwasser", "wr153-schlauch-hund");

        long car = bought(player, station, "kdow-wasser");
        db.sql("UPDATE vehicles SET crew = 1, status = 2 WHERE id = :id").param("id", car).update();
        assertThat(generator.possible(player.id)).extracting(MissionTemplate::key).contains("wr153-hover-niedrigwasser").doesNotContain("wr153-elw-paddler");

        // Das Schlauchboot steht abgestellt daneben. Der MTW könnte es statt des anderen ziehen, aber nicht beide.
        long raft = equipped(player, station, "anh-rtb-1");
        assertThat(carrier(raft)).isNull();
        assertThat(generator.possible(player.id)).extracting(MissionTemplate::key).contains("wr153-hover-niedrigwasser", "wr153-schlauch-hund").doesNotContain("wr153-fuehrung-kanutour");
        // Die Liste der möglichen Einsätze rechnet genauso.
        assertThat(player.get("/api/v1/missions/possible?q=Nistinsel").body().get("entries").findValuesAsText("key")).containsExactly("wr153-schlauch-hund");
        // Zwei freie Zugfahrzeuge machen aus einem Schlauchboot keine zwei Boote.
        long second = bought(player, station, "mtw-wasser");
        assertThat(carrier(raft)).isEqualTo(second);
        db.sql("UPDATE vehicles SET crew = 4, status = 2 WHERE id IN (:ids)").param("ids", List.of(bus, second)).update();
        assertThat(generator.possible(player.id)).extracting(MissionTemplate::key).contains("wr153-fuehrung-kanutour");
        db.sql("DELETE FROM equipment WHERE id = :id").param("id", boat).update();
        db.sql("UPDATE equipment SET vehicle_id = NULL WHERE id = :id").param("id", raft).update();
        assertThat(generator.possible(player.id)).extracting(MissionTemplate::key).contains("wr153-schlauch-hund").doesNotContain("wr153-fuehrung-kanutour");
        long other = equipped(player, station, "anh-rtb-1");
        db.sql("UPDATE equipment SET vehicle_id = NULL WHERE id = :id").param("id", other).update();
        assertThat(generator.possible(player.id)).extracting(MissionTemplate::key).contains("wr153-schlauch-hund", "wr153-fuehrung-kanutour");
        db.sql("UPDATE vehicles SET status = 6 WHERE id IN (:ids)").param("ids", List.of(bus, second)).update();
        assertThat(generator.possible(player.id)).extracting(MissionTemplate::key).doesNotContain("wr153-schlauch-hund");
    }

    /** Stehen zwei Boote bereit und nur ein Zugfahrzeug, zählt das, das mehr Lücken schließt. */
    @Test
    void theTrailerThatClosesMoreGapsCountsFirst() {
        Client player = rich();
        long station = building(player, "feuerwache", "Seenot");
        db.sql("UPDATE buildings SET type_id = (SELECT id FROM building_types WHERE key = 'seenotrettungsstation'), extensions_json = '[\"drohnenrettung\"]', bonus_slots = 5 WHERE id = :id").param("id", station).update();
        long tow = bought(player, station, "zf-see");
        long drone = bought(player, station, "drohne-see");
        bought(player, station, "kuestenfahrzeug");
        equipped(player, station, "anh-srb");
        equipped(player, station, "anh-srb-schwer");
        db.sql("UPDATE equipment SET vehicle_id = NULL WHERE building_id = :id").param("id", station).update();
        db.sql("UPDATE vehicles SET status = 6, crew = 0 WHERE building_id = :id").param("id", station).update();
        db.sql("UPDATE personnel SET vehicle_id = NULL WHERE building_id = :id").param("id", station).update();
        staff(station, 5);
        train(freeOf(station).subList(0, 2), "drohne");
        assertThat(auto(player, drone).status()).isEqualTo(200);
        assertThat(auto(player, tow).status()).isEqualTo(200);
        train(crewOf(tow).subList(0, 2), "seenot-bootsfuehrung");
        assertThat(auto(player, tow).status()).isEqualTo(200);
        assertThat(generator.possible(player.id)).extracting(MissionTemplate::key).contains("see64-windpark-person-wasser");
    }

    /** Der Wechsellader des THW steht überall, seine Behälter gehören zur Fachgruppe. Der Anhänger EGS braucht keine Erweiterung. */
    @Test
    void theThwCarriesTheContainersOfItsSpecialistGroups() {
        Client player = rich();
        long station = building(player, "thw-ortsverband", "OV Mitte");
        vehicle(player, station, "gkw");
        long truck = vehicle(player, station, "thw-wlf");
        assertThat(equip(player, station, "thw-anh-egs").status()).isEqualTo(200);
        assertThat(equip(player, station, "thw-ab-hochwasser").status()).as("ohne Fachgruppe").isEqualTo(409);
        db.sql("UPDATE buildings SET extensions_json = '[\"fachgruppe-wasserschaden\"]' WHERE id = :id").param("id", station).update();
        Response bought = equip(player, station, "thw-ab-hochwasser");
        assertThat(bought.status()).as("%s", bought.body()).isEqualTo(200);
        assertThat(equip(player, station, "thw-ab-hochwasser").status()).as("nur ein Platz").isEqualTo(409);
        long container = value("SELECT max(id) FROM equipment WHERE building_id = :id", station, Long.class);
        assertThat(load(player, container, truck).status()).isEqualTo(200);
        assertThat(carrier(container)).isEqualTo(truck);
    }
}
