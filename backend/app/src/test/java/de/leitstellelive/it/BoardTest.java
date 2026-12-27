package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.alliances.AllianceBoard;
import de.leitstellelive.users.Role;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Termine, Umfragen und Forum im Verbund. */
class BoardTest extends AdminFixtures {

    private static final String PATH = "/api/v1/alliance/board";
    @Autowired
    private AllianceBoard boards;

    private static Map<String, Object> date(String title, Instant start) {
        return Map.of("title", title, "text", "Bitte pünktlich", "startsAt", start.toString(), "minutes", 90);
    }

    @Test
    void membersAnswerDatesAndGetAReminder() {
        List<Client> group = alliance(3);
        Client leader = group.get(0);
        Client member = group.get(1);
        assertThat(member.post(PATH + "/dates", date("Übung", Instant.now().plusSeconds(3600))).status()).isEqualTo(403);
        assertThat(leader.post(PATH + "/dates", date("Gestern", Instant.now().minusSeconds(86_400))).status()).isGreaterThanOrEqualTo(400);
        Response created = leader.post(PATH + "/dates", date("Übung", Instant.now().plusSeconds(3600)));
        ok(created);
        long id = created.body().at("/dates/0/id").asLong();
        assertThat(member.get(PATH).body().at("/open").asInt()).isEqualTo(1);
        ok(member.send("PUT", PATH + "/dates/" + id + "/answer", Map.of("answer", "YES"), true));
        Response declined = group.get(2).send("PUT", PATH + "/dates/" + id + "/answer", Map.of("answer", "NO"), true);
        ok(declined);
        assertThat(declined.body().at("/dates/0/yes")).extracting(JsonNode::asText).contains(member.name);
        assertThat(declined.body().at("/dates/0/mine").asText()).isEqualTo("NO");
        assertThat(member.get(PATH).body().at("/open").asInt()).isZero();

        boards.run(id);
        String count = "SELECT count(*) FROM inbox_messages WHERE title LIKE '%Übung%' AND user_id = :id";
        assertThat(value(count, member.id, Long.class)).isEqualTo(1);
        assertThat(value(count, group.get(2).id, Long.class)).isZero();

        Client stranger = alliance(1).get(0);
        assertThat(stranger.send("PUT", PATH + "/dates/" + id + "/answer", Map.of("answer", "YES"), true).status()).isEqualTo(404);
        assertThat(stranger.send("DELETE", PATH + "/dates/" + id, null, true).status()).isEqualTo(404);
        ok(leader.send("DELETE", PATH + "/dates/" + id, null, true));
        assertThat(member.get(PATH).body().path("dates")).isEmpty();
    }

    @Test
    void pollsCountEveryMemberOnce() {
        List<Client> group = alliance(2);
        Client leader = group.get(0);
        Client member = group.get(1);
        assertThat(leader.post(PATH + "/polls", Map.of("question", "Wann?", "options", List.of("Heute", " heute"), "multiple", false, "hours", 24)).status()).isEqualTo(400);
        Response created = leader.post(PATH + "/polls", Map.of("question", "Wann?", "options", List.of("Heute", "Morgen"), "multiple", false, "hours", 24));
        ok(created);
        long id = created.body().at("/polls/0/id").asLong();
        ok(member.send("PUT", PATH + "/polls/" + id + "/vote", Map.of("choices", List.of(0)), true));
        Response again = member.send("PUT", PATH + "/polls/" + id + "/vote", Map.of("choices", List.of(1)), true);
        ok(again);
        assertThat(again.body().at("/polls/0/voters").asInt()).isEqualTo(1);
        assertThat(again.body().at("/polls/0/options/0/votes").asInt()).isZero();
        assertThat(again.body().at("/polls/0/options/1/votes").asInt()).isEqualTo(1);
        assertThat(member.send("PUT", PATH + "/polls/" + id + "/vote", Map.of("choices", List.of(0, 1)), true).status()).isEqualTo(400);
        assertThat(member.send("PUT", PATH + "/polls/" + id + "/vote", Map.of("choices", List.of(7)), true).status()).isEqualTo(400);
        assertThat(member.post(PATH + "/polls/" + id + "/end", null).status()).isEqualTo(403);
        ok(leader.post(PATH + "/polls/" + id + "/end", null));
        assertThat(member.send("PUT", PATH + "/polls/" + id + "/vote", Map.of("choices", List.of(0)), true).status()).isEqualTo(409);
    }

    @Test
    void theForumKeepsTrackOfNewPosts() {
        List<Client> group = alliance(3);
        Client leader = group.get(0);
        Client member = group.get(1);
        Response opened = member.post(PATH + "/topics", Map.of("title", "Vorstellung", "text", "**Hallo** zusammen"));
        ok(opened);
        long topic = opened.body().at("/topic/id").asLong();
        assertThat(leader.get(PATH).body().at("/topics/0/unread").asBoolean()).isTrue();
        assertThat(member.get(PATH).body().at("/topics/0/unread").asBoolean()).isFalse();
        ok(leader.get(PATH + "/topics/" + topic));
        assertThat(leader.get(PATH).body().at("/topics/0/unread").asBoolean()).isFalse();
        Response reply = leader.post(PATH + "/topics/" + topic + "/posts", Map.of("text", "Willkommen"));
        ok(reply);
        assertThat(member.get(PATH).body().at("/topics/0/unread").asBoolean()).isTrue();

        JsonNode posts = reply.body().path("posts");
        long first = posts.get(0).path("id").asLong();
        long second = posts.get(1).path("id").asLong();
        assertThat(member.send("PUT", PATH + "/posts/" + second, Map.of("text", "Geändert"), true).status()).isIn(403, 404);
        assertThat(member.send("DELETE", PATH + "/posts/" + second, null, true).status()).isIn(403, 404);
        ok(member.send("PUT", PATH + "/posts/" + first, Map.of("text", "Hallo!"), true));

        assertThat(member.send("PUT", PATH + "/topics/" + topic, Map.of("pinned", true, "closed", true), true).status()).isEqualTo(403);
        ok(leader.send("PUT", PATH + "/topics/" + topic, Map.of("pinned", true, "closed", true), true));
        assertThat(member.post(PATH + "/topics/" + topic + "/posts", Map.of("text", "Noch was")).status()).isEqualTo(409);
        Client stranger = alliance(1).get(0);
        assertThat(stranger.get(PATH + "/topics/" + topic).status()).isEqualTo(404);
        assertThat(stranger.post(PATH + "/topics/" + topic + "/posts", Map.of("text", "Ich auch")).status()).isEqualTo(404);
    }

    @Test
    void theTeamCanLookAndDelete() {
        List<Client> group = alliance(2);
        long alliance = allianceOf(group.get(0));
        long topic = group.get(1).post(PATH + "/topics", Map.of("title", "Ärger", "text", "Unschönes")).body().at("/topic/id").asLong();
        Client owner = admin(Role.OWNER);
        String base = "/api/v1/admin/alliances/" + alliance + "/board";
        assertThat(owner.get(base).body().at("/topics/0/title").asText()).isEqualTo("Ärger");
        long post = owner.get(base + "/topics/" + topic).body().at("/0/id").asLong();
        Response removed = owner.send("DELETE", base + "/posts/" + post, null, true);
        ok(removed);
        assertThat(removed.body().path("topics")).isEmpty();
        assertThat(audit(owner, "alliance", alliance).toString()).contains("Beitrag im Verbund gelöscht");
        assertThat(group.get(0).get(base).status()).isEqualTo(404);
    }
}
