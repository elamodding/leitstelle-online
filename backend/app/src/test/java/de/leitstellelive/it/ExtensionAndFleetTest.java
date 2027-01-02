package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Erweiterungen von Gebäuden, Grundfahrzeuge und Funkrufnamen. */
class ExtensionAndFleetTest extends PersonFixtures {

    @Autowired
    de.leitstellelive.missions.MissionGenerator generator;

    @Test
    void extensionRaisesCapacityAndDepartmentsAndCostsCredits() {
        Client player = rich();
        long hospital = building(player, "krankenhaus", "Klinik");
        long before = credits(player);

        Response first = extend(player, hospital, "kardiologie");
        Response second = extend(player, hospital, "bettenhaus");

        assertThat(first.status()).isEqualTo(200);
        assertThat(second.body().get("beds").asInt()).isEqualTo(8 + 2 + 10);
        assertThat(second.body().get("departments")).extracting(d -> d.asText())
                .containsExactlyInAnyOrder("Innere Medizin", "Chirurgie", "Kardiologie");
        assertThat(second.body().get("extensions")).hasSize(2);
        assertThat(credits(player)).isEqualTo(before - 70_000 - 50_000);
    }

    /** Mit der Erweiterung rücken vom Krankenhaus aus Rettungsmittel aus. */
    @Test
    void aHospitalCanHaveItsOwnAmbulanceStation() {
        Client player = rich();
        long hospital = building(player, "krankenhaus", "Klinik");
        assertThat(player.buy(hospital, "rtw").status()).isEqualTo(409);
        assertThat(extend(player, hospital, "rettungswache-ausbau").status()).isEqualTo(409);

        Response built = extend(player, hospital, "rettungswache");

        assertThat(built.status()).as("%s", built.body()).isEqualTo(200);
        assertThat(built.body().get("slots").asInt()).isEqualTo(3);
        assertThat(built.body().get("personnel").asInt()).isEqualTo(4);
        assertThat(built.body().get("beds").asInt()).isEqualTo(8);
        assertThat(player.buy(hospital, "rtw").status()).isEqualTo(200);
        assertThat(player.buy(hospital, "ktw").status()).isEqualTo(200);
        assertThat(player.buy(hospital, "lf-20").status()).isEqualTo(400);
        assertThat(value("SELECT count(*) FROM vehicles WHERE building_id = :id AND status = 2 AND crew = 2", hospital,
                Long.class)).isEqualTo(2);
        assertThat(generator.possible(player.id)).extracting(t -> t.key()).contains("rd-brustschmerz");
        assertThat(extend(player, hospital, "rettungswache-ausbau").body().get("slots").asInt()).isEqualTo(6);
    }

    @Test
    void anAmbulanceExtensionTrainsPeopleOfTheStation() {
        Client player = rich();
        String paramedics = "SELECT count(*) FROM personnel WHERE building_id = :id AND jsonb_exists(trainings_json, 'notfallsanitaeter')";
        long station = building(player, "feuerwache", "Feuerwache");
        assertThat(value(paramedics, station, Long.class)).isZero();

        assertThat(extend(player, station, "rettungsdienst").status()).isEqualTo(200);

        assertThat(value(paramedics, station, Long.class)).isEqualTo(3);
        assertThat(player.buy(station, "rtw").status()).isEqualTo(200);
        assertThat(value("SELECT count(*) FROM vehicles WHERE building_id = :id AND status = 2 AND (crew_trainings_json ->> 'notfallsanitaeter')::int > 0",
                station, Long.class)).isEqualTo(1);
    }

    @Test
    void cellBlockAddsCells() {
        Client player = rich();
        long police = building(player, "polizeirevier", "Revier");
        Response response = extend(player, police, "zellentrakt");
        assertThat(response.body().get("cells").asInt()).isEqualTo(8);
        assertThat(response.body().get("beds").asInt()).isZero();
    }

    @Test
    void invalidExtensionsChangeNothing() {
        Client player = rich();
        long hospital = building(player, "krankenhaus", "Klinik");
        assertThat(extend(player, hospital, "kardiologie").status()).isEqualTo(200);
        long balance = credits(player);

        assertThat(extend(player, hospital, "kardiologie").status()).isEqualTo(409);
        assertThat(extend(player, hospital, "gibt-es-nicht").status()).isEqualTo(400);
        assertThat(extend(player, hospital, "zellentrakt").status()).isEqualTo(400);
        assertThat(extend(rich(), hospital, "neurologie").status()).isEqualTo(404);
        assertThat(extend(player, 999_999_999L, "neurologie").status()).isEqualTo(404);
        assertThat(credits(player)).isEqualTo(balance);

        db.sql("UPDATE users SET credits = 100 WHERE id = :id").param("id", player.id).update();
        assertThat(extend(player, hospital, "neurologie").status()).isEqualTo(409);
        assertThat(credits(player)).isEqualTo(100);
        assertThat(value("SELECT jsonb_array_length(extensions_json) FROM buildings WHERE id = :id", hospital,
                Integer.class)).isEqualTo(1);
    }

    @Test
    void parallelPurchaseOfTheSameExtensionIsBookedOnce() {
        Client player = rich();
        long hospital = building(player, "krankenhaus", "Klinik");
        long before = credits(player);
        var a = CompletableFuture.supplyAsync(() -> extend(player, hospital, "kardiologie").status());
        var b = CompletableFuture.supplyAsync(() -> extend(player, hospital, "kardiologie").status());
        assertThat(List.of(a.join(), b.join())).containsExactlyInAnyOrder(200, 409);
        assertThat(credits(player)).isEqualTo(before - 70_000);
    }

    @Test
    void firstBuildingMustLeaveRoomForABasicVehicle() {
        for (String type : List.of("krankenhaus", "bereitschaftspolizei", "notarztstandort")) {
            Client player = player();
            assertThat(post(player, type, "Zuerst").status()).as(type).isEqualTo(409);
            assertThat(credits(player)).as(type).isEqualTo(150_000);
            assertThat(value("SELECT count(*) FROM buildings WHERE user_id = :id", player.id, Long.class)).isZero();
        }
        Client player = player();
        db.sql("UPDATE users SET credits = 97000 WHERE id = :id").param("id", player.id).update();
        assertThat(post(player, "feuerwache", "Wache").status()).isEqualTo(200);
        // Danach bliebe zu wenig für das erste Fahrzeug.
        assertThat(post(player, "rettungswache", "Zweite").status()).isEqualTo(409);
        assertThat(credits(player)).isEqualTo(47_000);
    }

    @Test
    void extensionMustNotSpendTheMoneyForTheFirstVehicle() {
        Client player = rich();
        long hospital = building(player, "krankenhaus", "Klinik");
        // Günstigstes Grundfahrzeug der Rettungswache: RTW für 12 000.
        db.sql("UPDATE users SET credits = 81999 WHERE id = :id").param("id", player.id).update();
        assertThat(extend(player, hospital, "kardiologie").status()).isEqualTo(409);
        assertThat(credits(player)).isEqualTo(81_999);
        db.sql("UPDATE users SET credits = 82000 WHERE id = :id").param("id", player.id).update();
        assertThat(extend(player, hospital, "kardiologie").status()).isEqualTo(200);
    }

    @Test
    void withABasicVehicleSpendingIsUnrestricted() {
        Client player = rich();
        long hospital = building(player, "krankenhaus", "Klinik");
        long ems = value("SELECT id FROM buildings WHERE name = 'Erste Wache' AND user_id = :id", player.id,
                Long.class);
        vehicle(player, ems, "rtw");
        db.sql("UPDATE users SET credits = 70000 WHERE id = :id").param("id", player.id).update();
        assertThat(extend(player, hospital, "kardiologie").status()).isEqualTo(200);
        assertThat(credits(player)).isZero();
    }

    @Test
    void everyOrganisationNeedsItsBasicVehicleFirst() {
        Client player = rich();
        long fire = station(player);
        long ems = building(player, "rettungswache", "Rettung");
        long police = building(player, "polizeirevier", "Revier");
        long riot = building(player, "bereitschaftspolizei", "Bereitschaft");
        // Ein Löschfahrzeug hilft den anderen Organisationen nicht.
        vehicle(player, fire);

        assertThat(player.buy(ems, "nef").status()).isEqualTo(409);
        assertThat(player.buy(ems, "ktw").status()).isEqualTo(409);
        assertThat(player.buy(riot, "grukw").status()).isEqualTo(409);
        assertThat(player.buy(ems, "rtw").status()).isEqualTo(200);
        assertThat(player.buy(ems, "nef").status()).isEqualTo(200);
        assertThat(player.buy(ems, "ktw").status()).isEqualTo(200);
        assertThat(player.buy(riot, "grukw").status()).isEqualTo(409);
        assertThat(player.buy(police, "fustw").status()).isEqualTo(200);
        assertThat(player.buy(riot, "grukw").status()).isEqualTo(200);
    }

    @Test
    void callSignsFollowTheFederalStateOrTheChosenScheme() {
        Client player = rich();
        long ems = building(player, "rettungswache", "Rettung");
        long police = building(player, "polizeirevier", "Revier");
        long fire = station(player);

        assertThat(player.buy(ems, "rtw").body().get("callsign").asText()).matches("Rettung .+ RTW 0100/1");
        assertThat(player.buy(police, "fustw").body().get("callsign").asText()).matches("(Nepal|Watte|Capri|Senta|Soda|Artus|Sinus) 1/30-1");
        assertThat(player.buy(fire, "lf-20").body().get("callsign").asText()).matches("Florian .+ LHF 0100/1");

        assertThat(player.send("PUT", "/api/v1/me/settings", Map.of("callsignScheme", "SH"), true).status()).isEqualTo(200);
        assertThat(player.buy(fire, "lf-20").body().get("callsign").asText()).matches("Florian .+ 01-46-01");
    }

    @Test
    void hospitalHasNoParkingSpaces() {
        Client player = rich();
        long hospital = building(player, "krankenhaus", "Klinik");
        assertThat(player.buy(hospital, "rtw").status()).isBetween(400, 409);
    }

    private Response extend(Client client, long building, String key) {
        return client.post("/api/v1/buildings/" + building + "/extensions", Map.of("key", key));
    }
}
