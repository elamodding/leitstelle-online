package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.leitstellelive.team.TeamApplications;
import de.leitstellelive.users.Role;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Bewerbungen für das Team: absenden, entscheiden, löschen und das Formular einstellen. */
class TeamApplicationTest extends AdminFixtures {

    private static final String PATH = "/api/v1/team-applications";
    private static final String TEAM = ADMIN + "/applications";
    private static final Map<String, String> ANSWERS = Map.of("vorstellung", "Ich bin Lena.", "grund", "Ich helfe gern.", "zeit", "Abends, fünf Stunden");

    @Autowired
    TeamApplications applications;

    @BeforeEach
    void standard() {
        db.sql("DELETE FROM team_applications").update();
        settings.set("team.applications", settings.standard("team.applications"));
    }

    private Response apply(Client player, String post, Map<String, String> answers, boolean oldEnough) {
        return player.post(PATH, Map.of("post", post, "answers", answers, "oldEnough", oldEnough));
    }

    private long applied(Client player) {
        Response response = apply(player, "support", ANSWERS, true);
        ok(response);
        return response.body().at("/own/0/id").asLong();
    }

    private Response decide(Client admin, long id, boolean accept, String reply) {
        return admin.post(TEAM + "/" + id + "/decision", Map.of("accept", accept, "reply", reply));
    }

    private boolean shown(Client client) {
        return client.get("/api/v1/state").body().at("/world/features/teamApplications").asBoolean();
    }

    @Test
    void anApplicationNeedsPostAnswersAndAge() {
        Client player = player();
        JsonNode view = player.get(PATH).body();
        assertThat(view.get("open").asBoolean()).isTrue();
        assertThat(view.path("blocked").isMissingNode() || view.path("blocked").isNull()).isTrue();
        assertThat(view.get("posts").findValuesAsText("key")).contains("support").doesNotContain("technik");

        assertThat(apply(player, "technik", ANSWERS, true).status()).as("nicht gesucht").isEqualTo(400);
        assertThat(apply(player, "support", ANSWERS, false).status()).as("Alter nicht bestätigt").isEqualTo(400);
        Map<String, String> gap = new HashMap<>(ANSWERS);
        gap.put("grund", "  ");
        assertThat(apply(player, "support", gap, true).body().get("message").asText()).contains("Warum möchtest du ins Team?");
        gap.put("grund", "x".repeat(2001));
        assertThat(apply(player, "support", gap, true).status()).isEqualTo(400);

        long id = applied(player);
        JsonNode own = player.get(PATH).body().get("own").get(0);
        assertThat(own.get("post").asText()).isEqualTo("Support");
        assertThat(own.get("answers")).hasSize(3);
        assertThat(own.get("answers").get(0).get("question").asText()).isEqualTo("Stell dich kurz vor");
        assertThat(own.has("note")).as("Notizen des Teams gehen den Spieler nichts an").isFalse();
        assertThat(apply(player, "support", ANSWERS, true).status()).as("nur eine zugleich").isEqualTo(409);

        assertThat(player().send("DELETE", PATH + "/" + id, null, true).status()).as("fremde Bewerbung").isEqualTo(409);
        ok(player.send("DELETE", PATH + "/" + id, null, true));
        assertThat(db.sql("SELECT count(*) FROM team_applications").query(Long.class).single()).isZero();
    }

    @Test
    void theTeamDecidesAndThePlayerGetsTheAnswer() {
        Client lead = admin(Role.HEAD_SUPPORT);
        Client support = admin(Role.SUPPORT);
        Client player = player();
        long id = applied(player);

        assertThat(support.get(TEAM).status()).as("ohne das Recht").isEqualTo(403);
        assertThat(support.get(ADMIN + "/tasks").body().findValuesAsText("key")).doesNotContain("applications");
        assertThat(lead.get(ADMIN + "/tasks").body().findValuesAsText("key")).contains("applications");
        JsonNode entry = lead.get(TEAM).body().get("applications").get(0);
        assertThat(entry.get("name").asText()).isEqualTo(player.name);
        assertThat(entry.get("state").asText()).isEqualTo("NEW");

        ok(lead.send("PUT", TEAM + "/" + id, Map.of("review", true), true));
        ok(lead.send("PUT", TEAM + "/" + id, Map.of("note", "Klingt gut", "noteSeen", ""), true));
        assertThat(lead.send("PUT", TEAM + "/" + id, Map.of("note", "Meine", "noteSeen", ""), true).status()).as("nichts überschreiben").isEqualTo(409);
        assertThat(lead.get(ADMIN + "/tasks").body().findValuesAsText("key")).as("schon in Arbeit").doesNotContain("applications");
        assertThat(player.get(PATH).body().at("/own/0/state").asText()).isEqualTo("REVIEW");

        ok(decide(lead, id, true, "Komm bitte auf unseren Discord."));
        assertThat(decide(lead, id, false, "").status()).as("schon entschieden").isEqualTo(409);
        assertThat(db.sql("SELECT title || text FROM inbox_messages WHERE user_id = :id").param("id", player.id).query(String.class).list())
                .singleElement().asString().contains("angenommen").contains("Komm bitte auf unseren Discord.").doesNotContain("Klingt gut");
        assertThat(value("SELECT role FROM users WHERE id = :id", player.id, String.class)).as("den Rang vergibt der Owner").isEqualTo("PLAYER");
        JsonNode log = audit(admin(Role.OWNER), "player", player.id);
        assertThat(log.findValuesAsText("action")).contains("Bewerbung angenommen", "Bewerbung bearbeitet", "Notiz zur Bewerbung geändert");
        assertThat(log.toString()).as("Antworten und Notizen bleiben draußen").doesNotContain("Ich helfe gern").doesNotContain("Klingt gut");
        assertThat(log.toString()).as("auch der Posten").doesNotContain("Support\"");
        assertThat(player.send("DELETE", PATH + "/" + id, null, true).status()).as("Entschiedenes lässt sich nicht zurückziehen").isEqualTo(409);
    }

    @Test
    void afterARejectionThePlayerWaitsAndOldOnesDisappear() {
        Client lead = admin(Role.HEAD_ADMIN);
        Client player = player();
        long id = applied(player);
        ok(decide(lead, id, false, ""));

        assertThat(apply(player, "support", ANSWERS, true).body().get("message").asText()).contains("in 30 Tagen");
        db.sql("UPDATE team_applications SET decided_at = now() - interval '31 days'").update();
        long second = applied(player);

        db.sql("UPDATE team_applications SET decided_at = now() - interval '181 days' WHERE id = :id").param("id", id).update();
        applications.clean();
        assertThat(db.sql("SELECT id FROM team_applications").query(Long.class).list()).containsExactly(second);
        ok(lead.send("DELETE", TEAM + "/" + second, null, true));
        assertThat(lead.get(TEAM).body().get("applications")).isEmpty();
    }

    @Test
    void undecidedOnesDisappearToo() {
        long id = applied(player());
        db.sql("UPDATE team_applications SET created_at = now() - interval '179 days'").update();
        applications.clean();
        assertThat(applications.find(id)).isNotNull();
        db.sql("UPDATE team_applications SET created_at = now() - interval '181 days'").update();
        applications.clean();
        assertThat(applications.all()).isEmpty();
    }

    @Test
    void nobodyDecidesAboutThemselvesOrTheirEquals() {
        Client owner = admin(Role.OWNER);
        Client lead = admin(Role.HEAD_SUPPORT);
        db.sql("INSERT INTO team_applications (user_id, post, answers_json) VALUES (:id, 'Support', '[]')").param("id", lead.id).update();
        long own = value("SELECT id FROM team_applications WHERE user_id = :id", lead.id, Long.class);
        assertThat(lead.get(TEAM).body().get("applications")).isEmpty();
        assertThat(lead.send("PUT", TEAM + "/" + own, Map.of("review", true), true).status()).isEqualTo(403);
        assertThat(decide(lead, own, true, "").status()).isEqualTo(403);
        assertThat(lead.send("DELETE", TEAM + "/" + own, null, true).status()).isEqualTo(403);
        assertThat(decide(admin(Role.HEAD_SUPPORT), own, true, "").status()).as("gleicher Rang").isEqualTo(403);
        assertThat(owner.get(TEAM).body().get("applications")).hasSize(1);
        ok(decide(owner, own, false, ""));
    }

    @Test
    void accountDetailsNeedTheirOwnRight() {
        applied(player());
        JsonNode lead = admin(Role.CONTENT_LEAD).get(TEAM).body().at("/applications/0");
        assertThat(lead.hasNonNull("rankPoints")).isTrue();
        assertThat(lead.hasNonNull("warnings") || lead.hasNonNull("lastSeen") || lead.hasNonNull("discord")).isFalse();
        assertThat(admin(Role.OWNER).get(TEAM).body().at("/applications/0/warnings").asInt(-1)).isZero();
    }

    @Test
    void joiningTheTeamEndsAnOpenApplication() {
        Client player = player();
        applied(player);
        users.setRole(player.id, Role.TRIAL_SUPPORT);
        assertThat(applications.all()).isEmpty();
    }

    @Test
    void theTeamChangesTheForm() {
        Client lead = admin(Role.HEAD_MODERATOR);
        Client player = player();
        assertThat(shown(player)).isTrue();
        ObjectNode form = lead.get(TEAM).body().get("form").deepCopy();
        ((ObjectNode) form.get("questions").get(0)).put("text", " Wer bist du? ");
        ok(lead.send("PUT", TEAM + "/form", form, true));
        assertThat(player.get(PATH).body().at("/questions/0/text").asText()).isEqualTo("Wer bist du?");

        long id = applied(player);
        form.put("open", false);
        ok(lead.send("PUT", TEAM + "/form", form, true));
        assertThat(shown(player)).as("die eigene läuft noch").isTrue();
        Client other = player();
        assertThat(shown(other)).isFalse();
        assertThat(apply(other, "support", ANSWERS, true).status()).isEqualTo(409);
        ok(player.send("DELETE", PATH + "/" + id, null, true));
        assertThat(shown(player)).isFalse();

        form.put("waitDays", 181);
        assertThat(lead.send("PUT", TEAM + "/form", form, true).status()).as("länger, als die letzte Bewerbung bleibt").isEqualTo(400);
        form.put("waitDays", 180);
        ok(lead.send("PUT", TEAM + "/form", form, true));
        form.set("questions", mapper.createArrayNode());
        assertThat(lead.send("PUT", TEAM + "/form", form, true).status()).isEqualTo(400);
        assertThat(player.send("PUT", TEAM + "/form", form, true).status()).isEqualTo(404);
    }

    @Test
    void staffAndGuestsCannotApply() {
        Client staff = staff(Role.DESIGNER);
        assertThat(staff.get(PATH).body().get("blocked").asText()).contains("schon zum Team");
        assertThat(apply(staff, "support", ANSWERS, true).status()).isEqualTo(409);
        assertThat(List.of(new Client().get(PATH).status())).as("nur angemeldet").containsExactly(401);
    }
}
