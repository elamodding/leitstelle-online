package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.users.Role;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Statistikseite des Admin-Bereichs. */
class InsightTest extends AdminFixtures {

    private static final String PATH = "/api/v1/admin/insights";

    private static JsonNode named(JsonNode list, String field, String name) {
        for (JsonNode entry : list) {
            if (entry.get(field).asText().equals(name)) {
                return entry;
            }
        }
        throw new AssertionError(name + " fehlt in " + list);
    }

    /** Jede Abfrage läuft über jeden Zeitraum, und jede Reihe hat zu jeder Beschriftung einen Wert. */
    @Test
    void everyTopicWorksForEveryPeriod() {
        Client player = rich();
        long station = station(player);
        long car = vehicle(player, station);
        mission(player, 30, 1000);
        db.sql("INSERT INTO player_days (user_id, day, minutes) VALUES (:id, (now() AT TIME ZONE 'Europe/Berlin')::date, 25) ON CONFLICT DO NOTHING").param("id", player.id).update();
        db.sql("INSERT INTO stats_samples (at, online, open_missions, credits_total, requests, errors, millis) VALUES (now() - interval '3 minutes', 3, 4, 5000, 100, 2, 900) ON CONFLICT DO NOTHING").update();
        assertThat(car).isPositive();

        Client owner = admin(Role.OWNER);
        JsonNode choices = owner.get(PATH).body();
        assertThat(choices.get("topics")).hasSizeGreaterThanOrEqualTo(9);
        List<String> failed = new java.util.ArrayList<>();
        for (JsonNode topic : choices.get("topics")) {
            for (JsonNode days : choices.get("days")) {
                String where = topic.get("key").asText() + " über " + days.asInt() + " Tage";
                var response = owner.get(PATH + "/" + topic.get("key").asText() + "?days=" + days.asInt() + "&fresh=true");
                if (response.status() != 200) { failed.add(where); continue; }
                assertThat(response.body().get("figures")).as(where).isNotEmpty();
                assertThat(response.body().get("charts")).as(where).isNotEmpty();
                for (JsonNode chart : response.body().get("charts")) {
                    for (JsonNode series : chart.get("series")) {
                        assertThat(series.get("values")).as(where + ", " + chart.get("title").asText()).hasSize(chart.get("labels").size());
                    }
                }
                for (JsonNode table : response.body().get("tables")) {
                    for (JsonNode row : table.get("rows")) {
                        assertThat(row).as(where + ", " + table.get("title").asText()).hasSize(table.get("columns").size());
                    }
                }
            }
        }
        assertThat(failed).isEmpty();
    }

    @Test
    void figuresCountWhatHappened() {
        Client player = rich();
        long station = station(player);
        vehicle(player, station);
        db.sql("INSERT INTO player_days (user_id, day, minutes) VALUES (:id, (now() AT TIME ZONE 'Europe/Berlin')::date, 25) "
                + "ON CONFLICT (user_id, day) DO UPDATE SET minutes = 25").param("id", player.id).update();
        JsonNode players = admin(Role.OWNER).get(PATH + "/players?days=7&fresh=true").body();
        int real = value("SELECT count(*) FROM users WHERE NOT social AND :id > 0", 1, Integer.class);
        assertThat(named(players.get("figures"), "label", "Spieler gesamt").get("value").asInt()).isEqualTo(real);
        assertThat(named(players.get("figures"), "label", "Aktive Spieler").get("value").asInt()).isPositive();
        assertThat(players.get("tables").toString()).contains("\"id\":" + player.id);

        db.sql("UPDATE users SET social = true WHERE id = :id").param("id", player.id).update();
        JsonNode without = admin(Role.OWNER).get(PATH + "/players?days=7&fresh=true").body();
        assertThat(without.get("tables").toString()).as("Social-Media-Konten zählen nicht").doesNotContain("\"id\":" + player.id + ",");
    }

    @Test
    void onlyTheTeamWithTheRightSeesThem() {
        assertThat(player().get(PATH).status()).isEqualTo(404);
        assertThat(admin(Role.SUPPORT).get(PATH).status()).isEqualTo(403);
        assertThat(admin(Role.OWNER).get(PATH + "/gibtesnicht").status()).isEqualTo(404);
        assertThat(admin(Role.OWNER).get(PATH + "/players?days=3").status()).isEqualTo(400);
        assertThat(List.of(1, 7, 30)).allSatisfy(d -> assertThat(admin(Role.OWNER).get(PATH + "/server?days=" + d).status()).isEqualTo(200));
    }
}
