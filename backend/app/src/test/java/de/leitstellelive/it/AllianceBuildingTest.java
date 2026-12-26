package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Verbundsgebäude: Bau und Erweiterung aus der Kasse, Nutzung durch die Mitglieder. */
class AllianceBuildingTest extends AllianceFixtures {

    private long count(long alliance) {
        return value("SELECT count(*) FROM buildings WHERE alliance_id = :id", alliance, Long.class);
    }

    @Test
    void theTreasuryPaysAndAllMembersSeeTheBuilding() {
        List<Client> a = alliance(2);
        Client leader = a.get(0);
        long id = allianceOf(leader);
        ok(donate(leader, 100_000));
        long credits = credits(leader);

        Response response = allianceBuild(leader, "krankenhaus");

        ok(response);
        assertThat(response.body().get("allianceId").asLong()).isEqualTo(id);
        assertThat(response.body().get("userId").asLong()).isZero();
        assertThat(treasury(id)).isEqualTo(10_000);
        assertThat(bookedSum(id)).isEqualTo(10_000);
        assertThat(credits(leader)).isEqualTo(credits);
        long building = response.body().get("id").asLong();
        assertThat(stateIds(a.get(1), "buildings")).contains(building);

        assertThat(allianceExtend(leader, building, "kardiologie").status()).isEqualTo(409);
        assertThat(count(id)).isEqualTo(1);
        ok(donate(leader, 100_000));
        Response extended = allianceExtend(leader, building, "kardiologie");
        ok(extended);
        assertThat(extended.body().get("departments")).anyMatch(d -> d.asText().equals("Kardiologie"));
        assertThat(treasury(id)).isEqualTo(40_000);
        assertThat(allianceExtend(leader, building, "kardiologie").status()).isEqualTo(409);
        assertThat(allianceExtend(leader, building, "gibt-es-nicht").status()).isEqualTo(400);
        assertThat(treasury(id)).isEqualTo(40_000);
    }

    @Test
    void anEmptyTreasuryBuildsNothing() {
        Client leader = alliance(1).get(0);
        assertThat(allianceBuild(leader, "krankenhaus").status()).isEqualTo(409);
        assertThat(count(allianceOf(leader))).isZero();
    }

    @Test
    void onlyAllowedTypesCanBeBuiltOnEachSide() {
        Client leader = alliance(1).get(0);
        ok(donate(leader, 500_000));
        for (String type : List.of("feuerwache", "rettungswache", "polizeirevier", "gibt-es-nicht")) {
            assertThat(allianceBuild(leader, type).status()).as(type).isEqualTo(400);
        }
        long before = credits(leader);
        assertThat(post(leader, "zentralgewahrsam", "Privat").status()).isEqualTo(400);
        assertThat(credits(leader)).isEqualTo(before);
        ok(allianceBuild(leader, "zentralgewahrsam"));
        assertThat(allianceBuild(leader, "krankenhaus").status()).isEqualTo(200);
        assertThat(leader.post("/api/v1/alliance/buildings",
                Map.of("type", "krankenhaus", "name", "Paris", "lat", 48.8566, "lon", 2.3522)).status())
                .isEqualTo(400);
        assertThat(leader.post("/api/v1/alliance/buildings",
                Map.of("type", "krankenhaus", "name", " ", "lat", BERLIN.lat(), "lon", BERLIN.lon())).status())
                .isEqualTo(400);
    }

    @Test
    void schoolRightsCoverSchoolsOnly() {
        List<Client> a = alliance(3);
        Client leader = a.get(0);
        Client training = a.get(1);
        Client finance = a.get(2);
        ok(rank(leader, training, "TRAINING"));
        ok(rank(leader, finance, "FINANCE"));
        ok(donate(leader, 600_000));
        Response school = allianceBuild(training, "rettungsschule");
        ok(school);
        Response hospital = allianceBuild(finance, "krankenhaus");
        ok(hospital);

        ok(allianceExtend(training, school.body().get("id").asLong(), "lehrsaal"));
        assertThat(allianceExtend(training, hospital.body().get("id").asLong(), "kardiologie").status())
                .isEqualTo(403);
        ok(allianceExtend(finance, hospital.body().get("id").asLong(), "kardiologie"));
    }

    @Test
    void allianceBuildingsAreNotPrivateProperty() {
        List<Client> a = alliance(2);
        Client leader = a.get(0);
        long hospital = allianceBuilding(leader, "krankenhaus");
        long school = allianceBuilding(leader, "feuerwehrschule");
        long credits = credits(leader);

        assertThat(leader.post("/api/v1/buildings/" + hospital + "/extensions", Map.of("key", "kardiologie")).status())
                .isEqualTo(404);
        assertThat(leader.buy(school, "lf-20").status()).isEqualTo(404);
        assertThat(leader.post("/api/v1/buildings/" + school + "/advertising", Map.of("strength", 1, "days", 1))
                .status()).isEqualTo(404);
        long vehicle = bought(leader, home(leader), "lf-20");
        assertThat(relocate(leader, vehicle, school).status()).isEqualTo(404);
        assertThat(credits(leader)).isLessThanOrEqualTo(credits);
        // Ein privates Gebäude lässt sich nicht aus der Kasse erweitern.
        long own = building(leader, "krankenhaus", "Privat");
        assertThat(allianceExtend(leader, own, "kardiologie").status()).isEqualTo(404);
    }

    @Test
    void buildingsGetANewName() {
        List<Client> a = alliance(2);
        Client leader = a.get(0);
        long school = allianceBuilding(leader, "feuerwehrschule");
        long own = building(leader, "krankenhaus", "Falscher Name");

        assertThat(put(leader, "/api/v1/buildings/" + own + "/name", Map.of("name", " Klinikum Nord ")).body().get("name").asText()).isEqualTo("Klinikum Nord");
        assertThat(put(leader, "/api/v1/buildings/" + own + "/name", Map.of("name", " ")).status()).isEqualTo(400);
        assertThat(put(a.get(1), "/api/v1/buildings/" + own + "/name", Map.of("name", "Meins")).status()).isEqualTo(404);
        assertThat(put(leader, "/api/v1/buildings/" + school + "/name", Map.of("name", "Meins")).status()).isEqualTo(404);
        assertThat(put(a.get(1), "/api/v1/alliance/buildings/" + school + "/name", Map.of("name", "Meins")).status()).as("ohne Recht").isEqualTo(403);
        assertThat(put(leader, "/api/v1/alliance/buildings/" + school + "/name", Map.of("name", "Akademie")).body().get("name").asText()).isEqualTo("Akademie");
    }

    @Test
    void membersTrainInAnAllianceSchoolAndTheCourseSurvivesDissolving() {
        List<Client> a = alliance(2);
        Client leader = a.get(0);
        Client member = a.get(1);
        long school = allianceBuilding(leader, "feuerwehrschule");
        long vehicle = bought(member, home(member), "lf-20");
        List<Long> participants = crewOf(vehicle).subList(0, 4);
        long before = credits(member);
        long id = allianceOf(leader);
        long treasury = treasury(id);

        Response response = course(member, school, "gefahrgut", participants);

        ok(response);
        assertThat(response.body().get("courses")).hasSize(1);
        assertThat(credits(member)).isEqualTo(before - 4 * 3500);
        assertThat(treasury(id)).isEqualTo(treasury);
        assertThat(crew(vehicle)).isEqualTo(5);

        Client outsider = settled();
        long theirs = bought(outsider, home(outsider), "lf-20");
        assertThat(course(outsider, school, "gefahrgut", crewOf(theirs).subList(0, 2)).status()).isEqualTo(404);
        // Fremde Leute lassen sich auch von Mitgliedern nicht anmelden.
        assertThat(course(leader, school, "gefahrgut", crewOf(vehicle).subList(4, 6)).status()).isIn(404, 409);

        ok(dissolve(leader));
        db.sql("UPDATE courses SET ends_at = now() WHERE user_id = :u").param("u", member.id).update();
        db.sql("UPDATE jobs SET run_at = now() WHERE type = 'course.finish' AND ref_id IN "
                + "(SELECT id FROM courses WHERE user_id = :u)").param("u", member.id).update();

        eventually().until(() -> value("SELECT count(*) FROM courses WHERE user_id = :id", member.id,
                Long.class) == 0);
        awaitBack(member);
        assertThat(crew(vehicle)).isEqualTo(9);
        assertThat(trained(vehicle, "gefahrgut")).isEqualTo(4);
    }

    @Test
    void prisonersCanUseTheAllianceDetentionCentre() {
        List<Client> a = alliance(2);
        Client leader = a.get(0);
        Client member = a.get(1);
        long centre = allianceBuilding(leader, "zentralgewahrsam");

        JsonNode view = state(member).get("buildings");

        assertThat(view).anyMatch(b -> b.get("id").asLong() == centre && b.get("cells").asInt() == 12);
    }
}
