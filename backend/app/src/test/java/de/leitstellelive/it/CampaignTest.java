package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.recruiting.CampaignService;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Personalwerbung gegen Credits und Öffentlichkeitsarbeit der Freiwilligen Feuerwehr, bewertet ohne KI. */
class CampaignTest extends StaffFixtures {

    private static final String GOOD = "Am Samstag veranstalten wir einen Tag der offenen Tür mit Fahrzeugschau und "
            + "Hüpfburg für Familien, dazu verteilen wir Flyer in der Schule und zeigen eine Fettbrand-Vorführung.";

    @Autowired
    CampaignService campaigns;

    private Response advertise(Client client, long station, int strength, int days) {
        return client.post("/api/v1/buildings/" + station + "/advertising", Map.of("strength", strength, "days", days));
    }

    private Response present(Client client, long station, String text, int days) {
        return client.post("/api/v1/buildings/" + station + "/public-relations",
                Map.of("description", text, "days", days));
    }

    private long volunteerStation(Client client) {
        long station = station(client);
        db.sql("UPDATE buildings SET volunteer = true WHERE id = :id").param("id", station).update();
        return station;
    }

    private long campaign(long station) {
        return value("SELECT id FROM campaigns WHERE building_id = :id AND state = 'RUNNING'", station, Long.class);
    }

    /** Verschiebt die Laufzeit in die Vergangenheit. */
    private void elapse(long campaign, String interval) {
        db.sql("UPDATE campaigns SET started_at = started_at - CAST(:i AS interval), "
                        + "ends_at = ends_at - CAST(:i AS interval) WHERE id = :id")
                .param("i", interval).param("id", campaign).update();
    }

    @Test
    void aStaffBoosterMakesItFasterAndBringsMorePeople() {
        settings.set("campaigns.membersPerDay", 5);
        try {
            Client player = rich();
            long station = station(player);
            db.sql("INSERT INTO boosters (user_id, kind, scope, factor, minutes, source, starts_at, ends_at) "
                    + "VALUES (:id, 'STAFF', 'PLAYER', 3, 60, 'Test', now(), now() + interval '1 hour')").param("id", player.id).update();
            assertThat(advertise(player, station, 1, 2).status()).isEqualTo(200);
            assertThat(value("SELECT extract(epoch FROM ends_at - started_at) FROM campaigns WHERE id = :id", campaign(station), Double.class))
                    .isEqualTo(2 * 12 * 3600 / 3.0);
            // 1 × 2 × 5 × 3, ohne Booster wären es höchstens 13.
            assertThat(value("SELECT planned FROM campaigns WHERE id = :id", campaign(station), Integer.class)).isBetween(21, 39);
        } finally {
            settings.set("campaigns.membersPerDay", 1);
        }
    }

    @Test
    void advertisingCostsByStrengthAndDaysAndBringsPeopleOverTime() {
        Client player = rich();
        long station = station(player);
        long before = credits(player);

        Response response = advertise(player, station, 4, 2);

        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
        assertThat(response.body().at("/campaign/kind").asText()).isEqualTo("PAID");
        assertThat(credits(player)).isEqualTo(before - 400 * 4 * 2);
        assertThat(staffOf(station)).hasSize(12);
        long campaign = campaign(station);
        int planned = value("SELECT planned FROM campaigns WHERE id = :id", campaign, Integer.class);
        assertThat(planned).isBetween(6, 10);

        assertThat(campaigns.run(campaign)).isAfter(Instant.now());
        assertThat(staffOf(station)).hasSize(12);
        elapse(campaign, "12 hours");
        assertThat(campaigns.run(campaign)).isAfter(Instant.now());
        assertThat(staffOf(station).size()).isBetween(12 + planned / 2, 12 + planned / 2 + 1);
        // Ein doppelt laufender Job ändert nichts.
        int people = staffOf(station).size();
        campaigns.run(campaign);
        assertThat(staffOf(station)).hasSize(people);

        elapse(campaign, "12 hours");
        assertThat(campaigns.run(campaign)).isNull();
        assertThat(staffOf(station)).hasSize(12 + planned);
        assertThat(value("SELECT state FROM campaigns WHERE id = :id", campaign, String.class)).isEqualTo("DONE");
        assertThat(campaigns.run(campaign)).isNull();
        assertThat(staffOf(station)).hasSize(12 + planned);
    }

    @Test
    void newPeopleCrewWaitingVehiclesAndStopAtTheCapacity() {
        Client player = rich();
        long station = station(player);
        bought(player, station, "lf-20");
        long thin = bought(player, station, "lf-10");
        assertThat(crew(thin)).isEqualTo(3);
        long waiting = bought(player, station, "lf-10");
        assertThat(status(waiting)).isEqualTo(6);
        advertise(player, station, 5, 3);
        long campaign = campaign(station);
        db.sql("UPDATE campaigns SET planned = 9 WHERE id = :id").param("id", campaign).update();
        elapse(campaign, "3 days");
        campaigns.run(campaign);
        // Die Neuen verstärken zuerst das unterbesetzte Fahrzeug.
        assertThat(crew(thin)).isEqualTo(9);
        assertThat(trained(thin, "agt")).as("ohne Lehrgang").isEqualTo(3);
        assertThat(status(waiting)).isEqualTo(2);

        staff(station, 17);
        advertise(player, station, 1, 1);
        campaign = campaign(station);
        db.sql("UPDATE campaigns SET planned = 5 WHERE id = :id").param("id", campaign).update();
        elapse(campaign, "1 day");
        campaigns.run(campaign);
        assertThat(staffOf(station)).hasSize(40);
        assertThat(value("SELECT joined FROM campaigns WHERE id = :id", campaign, Integer.class)).isEqualTo(2);
        assertThat(advertise(player, station, 1, 1).status()).isEqualTo(409);
    }

    @Test
    void advertisingIsValidatedAndRunsOncePerStation() {
        Client player = rich();
        long station = station(player);
        player.get("/api/v1/config");
        for (int[] bad : List.of(new int[] {0, 1}, new int[] {6, 1}, new int[] {1, 0}, new int[] {1, 4})) {
            assertThat(advertise(player, station, bad[0], bad[1]).status()).isEqualTo(400);
        }
        assertThat(advertise(rich(), station, 1, 1).status()).isEqualTo(404);
        assertThat(player.post("/api/v1/buildings/" + station + "/personnel", Map.of("count", 1)).status())
                .isGreaterThanOrEqualTo(400);
        long before = credits(player);

        List<Integer> statuses = parallel(4, i -> advertise(player, station, 1, 1).status());

        assertThat(statuses).filteredOn(s -> s == 200).hasSize(1);
        assertThat(statuses).filteredOn(s -> s == 409).hasSize(3);
        assertThat(credits(player)).isEqualTo(before - 400);
    }

    @Test
    void advertisingNeedsCreditsAndKeepsTheFirstVehicleAffordable() {
        Client player = player();
        long station = station(player);
        // Das günstigste Löschfahrzeug kostet 4.500.
        db.sql("UPDATE users SET credits = 4800 WHERE id = :id").param("id", player.id).update();
        Response refused = advertise(player, station, 1, 1);
        assertThat(refused.status()).isEqualTo(409);
        assertThat(refused.body().get("message").asText()).contains("erstes Fahrzeug");
        bought(player, station, "tsf");
        assertThat(advertise(player, station, 1, 1).status()).isEqualTo(409);
        assertThat(credits(player)).isEqualTo(300);
        assertThat(value("SELECT count(*) FROM campaigns WHERE building_id = :id", station, Long.class)).isZero();
    }

    @Test
    void volunteersDescribeTheirPublicRelationsForFree() {
        Client player = rich();
        long station = volunteerStation(player);
        long before = credits(player);
        assertThat(advertise(player, station, 1, 1).status()).isEqualTo(409);

        Response response = present(player, station, GOOD, 3);

        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
        assertThat(response.body().get("started").asBoolean()).isTrue();
        assertThat(response.body().get("strength").asInt()).isGreaterThanOrEqualTo(4);
        assertThat(response.body().get("ratedBy").asText()).isEqualTo("RULES");
        assertThat(response.body().at("/building/campaign/reason").asText()).isNotBlank();
        assertThat(credits(player)).isEqualTo(before);
        assertThat(present(player, station, GOOD + " Auch am Sonntag.", 3).status()).isEqualTo(409);
        // Ein Wechsel mitten in der Aktion geht nicht.
        assertThat(player.send("PUT", "/api/v1/buildings/" + station + "/staffing", Map.of("volunteer", false), true)
                .status()).isEqualTo(409);
    }

    @Test
    void uselessOrRepeatedIdeasBringNobody() {
        Client player = rich();
        long station = volunteerStation(player);
        String nonsense = "asdf jklö asdf jklö qwertz uiop";

        Response refused = present(player, station, nonsense, 1);

        assertThat(refused.status()).isEqualTo(200);
        assertThat(refused.body().get("started").asBoolean()).isFalse();
        assertThat(refused.body().at("/building/campaign").isMissingNode()).isTrue();
        assertThat(present(player, station, nonsense.toUpperCase() + "!", 1).status()).isEqualTo(409);
        assertThat(present(player, station, "zu kurz", 1).status()).isEqualTo(400);

        present(player, station, GOOD, 1);
        long campaign = campaign(station);
        elapse(campaign, "1 day");
        campaigns.run(campaign);
        assertThat(present(player, station, GOOD, 1).status()).isEqualTo(409);
        assertThat(present(player, station(player), GOOD, 1).status()).isEqualTo(409);
    }

    private Response answer(Client client, long station, String... answers) {
        return client.post("/api/v1/buildings/" + station + "/public-relations/answers", Map.of("answers", List.of(answers)));
    }

    @Test
    void shortIdeasLeadToQuestionsFirst() {
        Client player = rich();
        long station = volunteerStation(player);
        String idea = "Wir verteilen Flyer und Plakate im ganzen Ort";
        assertThat(answer(player, station, "Zu früh").status()).isEqualTo(409);

        Response asked = present(player, station, idea, 2);
        assertThat(asked.status()).as("%s", asked.body()).isEqualTo(200);
        assertThat(asked.body().get("started").asBoolean()).isFalse();
        assertThat(asked.body().get("questions")).hasSizeBetween(1, 3);
        assertThat(asked.body().at("/building/campaign").isMissingNode()).isTrue();
        assertThat(answer(rich(), station, "Fremd").status()).isEqualTo(404);
        assertThat(answer(player, station, "x".repeat(401)).status()).isEqualTo(400);
        assertThat(answer(player, station, "1", "2", "3", "4").status()).isEqualTo(400);

        // Noch einmal abschicken ersetzt die offenen Rückfragen.
        assertThat(present(player, station, idea, 2).body().get("questions")).isNotEmpty();
        Response rated = answer(player, station, "Am Samstag auf dem Marktplatz beim Stadtfest", "Von 10 bis 16 Uhr",
                "Familien und Zugezogene, dazu ein Probetraining");
        assertThat(rated.status()).as("%s", rated.body()).isEqualTo(200);
        assertThat(rated.body().get("started").asBoolean()).isTrue();
        assertThat(rated.body().get("questions")).isEmpty();
        assertThat(rated.body().get("strength").asInt()).isGreaterThan(2);
        assertThat(answer(player, station, "Noch einmal").status()).isEqualTo(409);
        assertThat(value("SELECT days FROM campaigns WHERE id = :id", campaign(station), Integer.class)).isEqualTo(2);
    }

    @Test
    void questionsMayStayUnanswered() {
        Client player = rich();
        long station = volunteerStation(player);
        present(player, station, "Wir verteilen Flyer und Plakate im ganzen Ort", 1);
        Response silent = answer(player, station, "", "");
        assertThat(silent.body().get("started").asBoolean()).as("%s", silent.body()).isTrue();
        assertThat(silent.body().get("strength").asInt()).isEqualTo(1);
    }

    @Test
    void ratingsAreLimitedPerHour() {
        Client player = rich();
        long station = volunteerStation(player);
        for (int i = 0; i < 10; i++) {
            assertThat(present(player, station, "völlig sinnfreier Text ohne Bezug Nummer " + i, 1).status())
                    .isEqualTo(200);
        }
        assertThat(present(player, station, "völlig sinnfreier Text ohne Bezug Nummer zehn", 1).status()).isEqualTo(429);
    }

    @Test
    void volunteersCanHaveACampaignPlannedForCredits() {
        Client player = rich();
        long station = volunteerStation(player);
        String path = "/api/v1/buildings/" + station + "/public-relations/planned";
        present(player, station, "Wir verteilen Flyer und Plakate im ganzen Ort", 1);
        long before = credits(player);

        assertThat(player.post(path, Map.of("strength", 6, "days", 1)).status()).isEqualTo(400);
        assertThat(rich().post(path, Map.of("strength", 1, "days", 1)).status()).isEqualTo(404);
        Response planned = player.post(path, Map.of("strength", 4, "days", 2));

        assertThat(planned.status()).as("%s", planned.body()).isEqualTo(200);
        assertThat(planned.body().at("/campaign/kind").asText()).isEqualTo("PUBLIC");
        assertThat(planned.body().at("/campaign/reason").asText()).isNotBlank();
        assertThat(planned.body().at("/campaign").hasNonNull("ratedBy")).isFalse();
        assertThat(credits(player)).isEqualTo(before - 800 * 4 * 2);
        assertThat(answer(player, station, "Später").status()).as("offene Rückfragen sind erledigt").isEqualTo(409);
        assertThat(player.post(path, Map.of("strength", 1, "days", 1)).status()).isEqualTo(409);

        long campaign = campaign(station);
        elapse(campaign, "24 hours");
        assertThat(campaigns.run(campaign)).isNull();
        assertThat(value("SELECT joined FROM campaigns WHERE id = :id", campaign, Integer.class)).isPositive();
        // Eine geplante Aktion steht einer eigenen Beschreibung nicht im Weg.
        assertThat(present(player, station, GOOD, 1).status()).isEqualTo(200);
    }

    @Test
    void staffedStationsAdvertiseInsteadOfPlanning() {
        Client player = rich();
        assertThat(player.post("/api/v1/buildings/" + station(player) + "/public-relations/planned", Map.of("strength", 1, "days", 1)).status())
                .isEqualTo(409);
    }
}
