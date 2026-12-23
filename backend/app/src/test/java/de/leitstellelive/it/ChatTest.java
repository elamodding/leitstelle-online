package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Verbundschat: Senden, Flüstern, Löschen, Melden. */
class ChatTest extends AllianceFixtures {

    private long reports(long message) {
        return value("SELECT count(*) FROM chat_reports WHERE message_id = :id", message, Long.class);
    }

    @Test
    void messagesReachAllMembersInOrder() {
        List<Client> a = alliance(2);
        ok(say(a.get(0), "  erste  ", null));
        ok(say(a.get(1), "zweite", null));

        for (Client client : a) {
            assertThat(chatTexts(client)).containsExactly("erste", "zweite");
        }
        JsonNode first = state(a.get(1)).at("/chat/0");
        assertThat(first.get("author").asText()).isEqualTo(a.get(0).name);
        assertThat(first.has("recipientId")).isFalse();
    }

    @Test
    void whispersAreSeenByTheTwoInvolvedOnly() {
        List<Client> a = alliance(3);
        Client from = a.get(1);
        Client to = a.get(2);
        Client leader = a.get(0);

        ok(say(from, "leise", to.id));

        assertThat(chatTexts(from)).containsExactly("leise");
        assertThat(chatTexts(to)).containsExactly("leise");
        assertThat(chatTexts(leader)).isEmpty();
        assertThat(state(to).at("/chat/0/recipient").asText()).isEqualTo(to.name);
        long message = lastMessage(from);
        // Auch die Leitung weiß nichts davon: weder löschen noch melden.
        assertThat(delete(leader, "/api/v1/chat/" + message).status()).isEqualTo(404);
        assertThat(leader.post("/api/v1/chat/" + message + "/report", null).status()).isEqualTo(404);
        // Der Empfänger kann melden, aber nicht löschen.
        ok(to.post("/api/v1/chat/" + message + "/report", null));
        assertThat(delete(to, "/api/v1/chat/" + message).status()).isEqualTo(403);
        ok(delete(from, "/api/v1/chat/" + message));
        assertThat(chatTexts(to)).isEmpty();
    }

    @Test
    void whisperingNeedsAnotherMemberOfTheSameAlliance() {
        List<Client> a = alliance(2);
        Client outsider = settled();
        assertThat(say(a.get(0), "x", a.get(0).id).status()).isEqualTo(404);
        assertThat(say(a.get(0), "x", outsider.id).status()).isEqualTo(404);
        assertThat(say(a.get(0), "x", -1L).status()).isEqualTo(404);
    }

    @Test
    void ownMessagesCanBeDeletedForeignOnesOnlyByModeration() {
        List<Client> a = alliance(4);
        Client leader = a.get(0);
        Client moderator = a.get(1);
        Client finance = a.get(2);
        Client member = a.get(3);
        ok(rank(leader, moderator, "MODERATION"));
        ok(rank(leader, finance, "FINANCE"));
        ok(say(member, "eins", null));
        long one = lastMessage(member);
        ok(say(member, "zwei", null));
        long two = lastMessage(member);
        ok(say(leader, "drei", null));
        long three = lastMessage(leader);

        assertThat(delete(finance, "/api/v1/chat/" + one).status()).isEqualTo(403);
        assertThat(delete(member, "/api/v1/chat/" + three).status()).isEqualTo(403);
        ok(delete(member, "/api/v1/chat/" + one));
        ok(delete(moderator, "/api/v1/chat/" + two));
        ok(delete(moderator, "/api/v1/chat/" + three));

        assertThat(chatTexts(leader)).isEmpty();
        assertThat(delete(leader, "/api/v1/chat/" + one).status()).isEqualTo(404);
        assertThat(leader.post("/api/v1/chat/" + one + "/report", null).status()).isEqualTo(404);
    }

    @Test
    void reportingIsStoredOnce() {
        List<Client> a = alliance(2);
        ok(say(a.get(0), "frech", null));
        long message = lastMessage(a.get(0));

        ok(a.get(1).post("/api/v1/chat/" + message + "/report", null));
        ok(a.get(1).post("/api/v1/chat/" + message + "/report", null));

        assertThat(reports(message)).isEqualTo(1);
    }

    @Test
    void onlyReportedMessagesSurviveDissolving() {
        List<Client> a = alliance(2);
        ok(say(a.get(0), "harmlos", null));
        long harmless = lastMessage(a.get(0));
        ok(say(a.get(0), "frech", null));
        long rude = lastMessage(a.get(0));
        ok(a.get(1).post("/api/v1/chat/" + rude + "/report", null));

        ok(dissolve(a.get(0)));

        assertThat(value("SELECT count(*) FROM chat_messages WHERE id = :id", harmless, Long.class)).isZero();
        assertThat(value("SELECT count(*) FROM chat_messages WHERE id = :id AND alliance_id IS NULL", rude,
                Long.class)).isOne();
        assertThat(reports(rude)).isEqualTo(1);
    }

    @Test
    void textIsValidated() {
        Client leader = alliance(1).get(0);
        ok(say(leader, "x".repeat(500), null));
        for (String text : List.of("", "   ", "x".repeat(501), "a\nb", "a\u0000b")) {
            assertThat(say(leader, text, null).status()).isEqualTo(400);
        }
        assertThat(chatTexts(leader)).hasSize(1);
    }

    @Test
    void sendingIsRateLimited() {
        Client leader = alliance(1).get(0);
        for (int i = 0; i < 20; i++) {
            ok(say(leader, "n" + i, null));
        }
        assertThat(say(leader, "zu viel", null).status()).isEqualTo(429);
    }

    @Test
    void leavingEndsAccessToTheHistory() {
        List<Client> a = alliance(2);
        Client leader = a.get(0);
        Client member = a.get(1);
        ok(say(leader, "intern", null));
        ok(say(leader, "an dich", member.id));
        long whisper = lastMessage(leader);
        ok(say(member, "meins", null));
        long own = lastMessage(member);

        ok(kick(leader, member));

        assertThat(chatTexts(member)).isEmpty();
        assertThat(delete(member, "/api/v1/chat/" + own).status()).isEqualTo(409);
        assertThat(member.post("/api/v1/chat/" + whisper + "/report", null).status()).isEqualTo(409);
        assertThat(say(member, "noch da?", null).status()).isEqualTo(409);
        assertThat(say(leader, "bist du weg?", member.id).status()).isEqualTo(404);

        found(member);
        assertThat(chatTexts(member)).isEmpty();
        assertThat(delete(member, "/api/v1/chat/" + own).status()).isEqualTo(404);
        assertThat(member.post("/api/v1/chat/" + whisper + "/report", null).status()).isEqualTo(404);
    }

    @Test
    void reportsGoToTheChatOnlyOnRequest() {
        List<Client> a = alliance(2);
        Client owner = a.get(0);
        long mission = mission(owner, 30, 100);
        ok(share(owner, mission));

        ok(owner.post("/api/v1/missions/" + mission + "/reports", java.util.Map.of("text", "still", "toChat", false)));
        assertThat(chatTexts(a.get(1))).isEmpty();
        ok(a.get(1).post("/api/v1/missions/" + mission + "/reports",
                java.util.Map.of("text", " Brauchen DLK ", "toChat", true)));

        JsonNode message = state(owner).at("/chat/0");
        assertThat(message.get("missionId").asLong()).isEqualTo(mission);
        assertThat(message.get("text").asText()).isEqualTo("„Testeinsatz“: Brauchen DLK");
        assertThat(message.get("author").asText()).isEqualTo(a.get(1).name);
        assertThat(missionView(owner, mission).get("reports")).hasSize(2);
    }
}
