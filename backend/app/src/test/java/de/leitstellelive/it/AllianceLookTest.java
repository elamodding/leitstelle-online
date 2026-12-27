package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.users.Role;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/** Eigene Ränge, Logo, Banner, Farbe, Motto, Begrüßung und Bewerbungsstopp. */
class AllianceLookTest extends AdminFixtures {

    private static final String API = "/api/v1/alliance";
    private static final String TEAM = ADMIN + "/moderation/graphics";

    private static Map<String, Object> draft(Long id, String name, String... rights) {
        Map<String, Object> result = new HashMap<>(Map.of("name", name, "color", "#12B886", "rights", List.of(rights)));
        result.put("id", id);
        return result;
    }

    private Response save(Client client, List<Map<String, Object>> ranks) {
        return put(client, API + "/ranks", Map.of("ranks", ranks));
    }

    private Response upload(Client client, String kind, int width, int height) throws IOException, InterruptedException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        g.setColor(Color.ORANGE);
        g.fillRect(0, 0, width / 2, height);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + API + "/images/" + kind))
                .header("Content-Type", "image/png").header("X-XSRF-TOKEN", client.cookie("XSRF-TOKEN"))
                .POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray())).build();
        HttpResponse<String> response = client.http.send(request, HttpResponse.BodyHandlers.ofString());
        return new Response(response.statusCode(), response.body().isEmpty() ? null : mapper.readTree(response.body()));
    }

    private int download(String image) throws IOException, InterruptedException {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/alliance-images/" + image))
                .build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    @Test
    void theLeaderDefinesRanksAndTheirRights() {
        List<Client> a = alliance(4);
        Client leader = a.get(0);
        long top = rankId(leader, "LEADER");
        long low = rankId(leader, "MEMBER");
        long finance = rankId(leader, "FINANCE");
        ok(rank(leader, a.get(1), "MODERATION"));
        ok(rank(leader, a.get(2), "FINANCE"));
        assertThat(save(a.get(1), List.of(draft(top, "Chef"), draft(low, "Neu"))).status()).isEqualTo(403);

        Response saved = save(leader, List.of(draft(top, "Wehrführung"), draft(null, "Zugführung", "MEMBERS", "RANKS", "CHAT"),
                draft(finance, "Schatzmeister", "FINANCE"), draft(low, "Anwärter", "MAJOR")));

        ok(saved);
        JsonNode ranks = saved.body().get("ranks");
        assertThat(ranks.findValuesAsText("name")).containsExactly("Wehrführung", "Zugführung", "Schatzmeister", "Anwärter");
        assertThat(ranks.at("/1/color").asText()).isEqualTo("#12b886");
        assertThat(ranks.at("/0/rights")).hasSize(10);
        assertThat(rankOf(a.get(2))).isEqualTo("Schatzmeister");
        assertThat(rankOf(a.get(1))).as("Rang gestrichen").isEqualTo("Anwärter");
        assertThat(state(a.get(3)).at("/alliance/rights/0").asText()).as("Rechte gelten auch unten").isEqualTo("MAJOR");

        ok(rank(leader, a.get(1), "Zugführung"));
        ok(rank(a.get(1), a.get(3), "Schatzmeister"));
        assertThat(rank(a.get(1), a.get(3), "Zugführung").status()).as("nicht der eigene").isEqualTo(403);
        assertThat(rank(a.get(2), a.get(3), "Anwärter").status()).as("ohne Recht").isEqualTo(403);
        ok(tax(a.get(3), 5));
        ok(kick(a.get(1), a.get(3)));
    }

    @Test
    void brokenRankListsChangeNothing() {
        List<Client> a = alliance(2);
        Client leader = a.get(0);
        long top = rankId(leader, "LEADER");
        long low = rankId(leader, "MEMBER");
        long foreign = rankId(alliance(1).get(0), "FINANCE");
        List<Map<String, Object>> many = new ArrayList<>(List.of(draft(top, "Leitung")));
        for (int i = 0; i < 19; i++) {
            many.add(draft(null, "Rang " + i));
        }
        many.add(draft(low, "Mitglied"));
        for (List<Map<String, Object>> bad : List.of(List.<Map<String, Object>>of(), List.of(draft(top, "Leitung")),
                List.of(draft(low, "Mitglied"), draft(top, "Leitung")), List.of(draft(top, "Gleich"), draft(low, "gleich")),
                List.of(draft(top, "Leitung"), draft(null, " x "), draft(low, "Mitglied")),
                List.of(draft(top, "Leitung"), draft(null, "Rang", "ALLES"), draft(low, "Mitglied")), many)) {
            assertThat(save(leader, bad).status()).as("%s", bad).isEqualTo(400);
        }
        Map<String, Object> color = draft(null, "Bunt");
        color.put("color", "red");
        assertThat(save(leader, List.of(draft(top, "Leitung"), color, draft(low, "Mitglied"))).status()).isEqualTo(400);
        assertThat(save(leader, List.of(draft(top, "Leitung"), draft(foreign, "Fremd"), draft(low, "Mitglied"))).status()).isEqualTo(409);
        assertThat(state(leader).at("/alliance/ranks")).hasSize(6);
        assertThat(put(leader, API + "/ranks", Map.of("ranks", List.of(draft(top, "Leitung"), draft(low, "Mitglied")), "known", List.of(top, low)))
                .status()).as("inzwischen kamen Ränge dazu").isEqualTo(409);
        assertThat(put(leader, API + "/members/" + a.get(1).id + "/rank", Map.of("rankId", foreign)).status()).isEqualTo(400);
    }

    @Test
    void handingOverGivesTheSecondRankEvenIfItIsTheLowest() {
        List<Client> a = alliance(2);
        ok(save(a.get(0), List.of(draft(rankId(a.get(0), "LEADER"), "Leitung"), draft(rankId(a.get(0), "MEMBER"), "Mitglied"))));
        ok(rank(a.get(0), a.get(1), "LEADER"));
        assertThat(rankOf(a.get(0))).isEqualTo("MEMBER");
        assertThat(rankOf(a.get(1))).isEqualTo("LEADER");
    }

    @Test
    void profileColorsMottoWelcomeAndClosedApplications() {
        Client leader = alliance(1).get(0);
        long id = allianceOf(leader);
        JsonNode own = state(leader).get("alliance");
        Map<String, Object> profile = new HashMap<>(Map.of("name", own.get("name").asText(), "tag", own.get("tag").asText(), "description", "",
                "rules", "", "color", "#40c057", "motto", "Immer da", "welcome", "Schön, dass du da bist.", "applications", false));
        ok(put(leader, API + "/profile", profile));
        JsonNode found = settled().get("/api/v1/alliances/" + id).body();
        assertThat(found.get("color").asText()).isEqualTo("#40c057");
        assertThat(found.get("motto").asText()).isEqualTo("Immer da");
        assertThat(found.get("applications").asBoolean()).isFalse();
        Client guest = settled();
        assertThat(apply(guest, id).status()).isEqualTo(409);

        join(leader, guest);
        assertThat(db.sql("SELECT count(*) FROM inbox_messages WHERE user_id = :id AND text LIKE '%Schön, dass du da bist.%'").param("id", guest.id)
                .query(Long.class).single()).isEqualTo(1);
        profile.put("color", "blau");
        assertThat(put(leader, API + "/profile", profile).status()).isEqualTo(400);
        assertThat(put(guest, API + "/profile", profile).status()).isEqualTo(403);
    }

    @Test
    void picturesBelongToTheAllianceAndTheTeamCanDeleteThem() throws Exception {
        List<Client> a = alliance(2);
        Client leader = a.get(0);
        assertThat(upload(a.get(1), "LOGO", 300, 300).status()).isEqualTo(403);
        assertThat(upload(leader, "LOGO", 600, 200).status()).as("nicht quadratisch").isEqualTo(400);
        assertThat(upload(leader, "BANNER", 200, 300).status()).as("hochkant").isEqualTo(400);
        Response logo = upload(leader, "LOGO", 600, 600);
        ok(logo);
        String first = logo.body().get("logo").asText();
        assertThat(download(first)).as("ohne Anmeldung").isEqualTo(200);
        String second = upload(leader, "LOGO", 500, 500).body().get("logo").asText();
        assertThat(second).isNotEqualTo(first);
        assertThat(download(first)).isEqualTo(404);
        String banner = upload(leader, "BANNER", 1500, 500).body().get("banner").asText();
        assertThat(state(a.get(1)).at("/alliance/banner").asText()).isEqualTo(banner);

        Client admin = admin(Role.MODERATOR);
        String name = state(leader).at("/alliance/name").asText();
        JsonNode list = admin.get(TEAM + "/alliance-images?q=" + java.net.URLEncoder.encode(name, java.nio.charset.StandardCharsets.UTF_8)).body();
        assertThat(list).hasSize(2);
        ok(admin.post(TEAM + "/alliance-images/" + second + "/delete", Map.of("reason", "Echtes Wappen")));
        assertThat(download(second)).isEqualTo(404);
        assertThat(admin.post(TEAM + "/alliance-images/" + second + "/delete", Map.of("reason", "Noch einmal")).status()).isEqualTo(404);
        assertThat(leader.get(TEAM + "/alliance-images").status()).isIn(401, 403, 404);

        db.sql("UPDATE users SET role = 'ADMIN' WHERE id = :id").param("id", leader.id).update();
        assertThat(admin.post(TEAM + "/alliance-images/" + banner + "/delete", Map.of("reason", "Vom Admin")).status())
                .as("über höhere Ränge entscheidet niemand darunter").isEqualTo(403);
        db.sql("UPDATE users SET role = 'PLAYER' WHERE id = :id").param("id", leader.id).update();
        ok(put(admin, TEAM + "/players/" + leader.id + "/block", Map.of("blocked", true, "reason", "Mehrfach verstoßen")));
        assertThat(upload(leader, "LOGO", 600, 600).status()).as("Gestalten gesperrt").isEqualTo(403);
        ok(delete(leader, API + "/images/BANNER"));
        assertThat(state(leader).at("/alliance/banner").isMissingNode()).isTrue();
    }

    @Test
    void theOverviewShowsWhatTheAllianceDid() {
        List<Client> a = alliance(2);
        Client leader = a.get(0);
        long id = allianceOf(leader);
        ok(donate(a.get(1), 5000));
        for (boolean major : new boolean[] {false, true}) {
            db.sql("INSERT INTO missions (user_id, org, keyword, description, requirements_json, credits, duration_seconds, geom, address, state, "
                            + "work_remaining_ms, created_at, finished_at, alliance_id, major) VALUES (:user, 'fire', :keyword, '', '[]', 0, 1, "
                            + "ST_SetSRID(ST_MakePoint(13.4, 52.5), 4326)::geography, '', 'DONE', 0, now(), now(), :alliance, :major)")
                    .param("user", leader.id).param("keyword", major ? "Hochwasser" : "Brand").param("alliance", id).param("major", major).update();
        }

        JsonNode overview = a.get(1).get(API + "/overview").body();

        assertThat(overview.get("missions").asLong()).isEqualTo(1);
        assertThat(overview.get("majors").asLong()).isEqualTo(1);
        assertThat(overview.get("stations").asLong()).isEqualTo(2);
        assertThat(overview.get("place").asInt()).isBetween(1, overview.get("alliances").asInt());
        assertThat(overview.get("days")).hasSize(14);
        assertThat(overview.at("/days/13/missions").asInt()).isEqualTo(2);
        assertThat(overview.at("/days/13/income").asLong()).isEqualTo(5000);
        assertThat(overview.get("contributors").findValuesAsText("name")).containsExactly(a.get(1).name, leader.name);
        assertThat(overview.at("/contributors/1/missions").asInt()).as("Großlagen zählen für alle").isEqualTo(1);
        assertThat(overview.get("news").findValuesAsText("kind")).containsExactlyInAnyOrder("JOINED", "JOINED", "MAJOR", "BOOKING");
        assertThat(settled().get(API + "/overview").status()).isEqualTo(409);
    }
}
