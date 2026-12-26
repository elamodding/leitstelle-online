package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.alliances.TreasuryService;
import de.leitstellelive.events.EventService;
import de.leitstellelive.mail.MailSettings;
import de.leitstellelive.milestones.MilestoneService;
import de.leitstellelive.newsletter.NewsletterSender;
import de.leitstellelive.users.Role;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

class NewsletterTest extends AdminFixtures {

    private static final String PATH = "/api/v1/newsletter";
    private static final String TEAM = ADMIN + "/communication/newsletter";

    @Autowired
    MailSettings mail;
    @Autowired
    NewsletterSender sender;
    @Autowired
    EventService events;
    @Autowired
    TreasuryService treasury;
    @Autowired
    TransactionTemplate tx;
    @Autowired
    MilestoneService milestones;
    private FakeMail server;

    @BeforeEach
    void start() throws IOException {
        server = new FakeMail();
        clean();
        settings.set("newsletter.perMinute", 50);
        mail.save(new MailSettings.Config("127.0.0.1", server.port(), MailSettings.Security.NONE, "", "", "spiel@example.org"));
    }

    @AfterEach
    void stop() throws IOException {
        clean();
        settings.set("newsletter.perMinute", 10);
        settings.set("newsletter.keepHours", 48);
        mail.off();
        server.close();
    }

    private void clean() {
        db.sql("DELETE FROM newsletters").update();
        db.sql("DELETE FROM newsletter_subscribers").update();
        db.sql("DELETE FROM events").update();
        db.sql("DELETE FROM news").update();
        events.forget();
        ReflectionTestUtils.setField(sender, "pausedUntil", Instant.EPOCH);
        ((Set<?>) ReflectionTestUtils.getField(sender, "refused")).clear();
    }

    private Client reader() {
        Client client = player();
        db.sql("UPDATE users SET email_verified_at = now() WHERE id = :id").param("id", client.id).update();
        ok(set(client, true));
        return client;
    }

    private Response set(Client client, boolean active) {
        return client.send("PUT", PATH, Map.of("active", active), true);
    }

    private String token(Client client) {
        return value("SELECT token FROM newsletter_subscribers WHERE user_id = :id", client.id, String.class);
    }

    private List<String> mailsTo(Client client) {
        return server.received.stream().filter(m -> m.contains(client.name) && m.contains("Newsletter von Leitstelle-Live")).toList();
    }

    private void write(Client admin, String subject) {
        ok(admin.post(TEAM, Map.of("subject", subject, "text", "Hallo zusammen")));
    }

    @Test
    void creditsComeOnlyWithTheFirstSubscription() {
        Client player = player();
        long before = credits(player);
        assertThat(set(player, true).status()).isEqualTo(409);
        db.sql("UPDATE users SET email_verified_at = now() WHERE id = :id").param("id", player.id).update();
        assertThat(player.get(PATH).body().get("reward").asLong()).isEqualTo(15_000);

        Response first = set(player, true);
        ok(first);
        assertThat(first.body().get("credits").asLong()).isEqualTo(15_000);
        assertThat(first.body().at("/newsletter/loss").asLong()).isEqualTo(15_000);
        assertThat(set(player, true).body().get("credits").asLong()).isZero();
        assertThat(credits(player)).isEqualTo(before + 15_000);

        db.sql("UPDATE newsletter_subscribers SET keep_until = now() - interval '1 hour' WHERE user_id = :id").param("id", player.id).update();
        assertThat(set(player, false).body().get("credits").asLong()).isZero();
        assertThat(set(player, true).body().get("credits").asLong()).isZero();
        assertThat(credits(player)).isEqualTo(before + 15_000);
    }

    @Test
    void leavingEarlyTakesTheCreditsBackEvenIntoTheRed() {
        Client player = reader();
        db.sql("UPDATE users SET credits = 4000 WHERE id = :id").param("id", player.id).update();
        assertThat(set(player, false).body().get("credits").asLong()).isEqualTo(-15_000);
        assertThat(credits(player)).isEqualTo(-11_000);
        // Nur einmal, und auch das erneute Abonnieren ändert nichts mehr.
        assertThat(set(player, false).body().get("credits").asLong()).isZero();
        assertThat(set(player, true).body().get("credits").asLong()).isZero();
        assertThat(set(player, false).body().get("credits").asLong()).isZero();
        assertThat(credits(player)).isEqualTo(-11_000);
        // Einnahmen kommen auch im Minus an, kaufen lässt sich damit nichts.
        Client admin = admin(Role.ADMIN);
        ok(admin.post(ADMIN + "/players/" + player.id + "/money", Map.of("mode", "ADD", "amount", 1000, "reason", "Test")));
        assertThat(credits(player)).isEqualTo(-10_000);
        assertThat(player.build(BERLIN).status()).isEqualTo(409);
    }

    @Test
    void theAllianceLevyWorksInTheRed() {
        List<Client> members = alliance(1);
        Client player = members.get(0);
        db.sql("UPDATE alliances SET tax_percent = 10 WHERE id = (SELECT alliance_id FROM alliance_members WHERE user_id = :id)").param("id", player.id).update();
        db.sql("UPDATE users SET credits = -11000 WHERE id = :id").param("id", player.id).update();
        tx.executeWithoutResult(s -> treasury.income(Map.of(player.id, 1000L), "Einsatz", "mission", 1));
        assertThat(value("SELECT credits FROM users WHERE id = :id", player.id, Long.class)
                - value("SELECT coalesce(sum(amount), 0) FROM transactions WHERE ref_type = 'rank' AND user_id = :id", player.id, Long.class)).isEqualTo(-10_100);
    }

    @Test
    void aFullMailboxProviderDoesNotUseUpTheTries() {
        Client admin = admin(Role.ADMIN);
        List<Client> readers = List.of(reader(), reader(), reader(), reader());
        write(admin, "Limit");
        server.unknown.add("@");
        for (int i = 0; i < 4; i++) {
            ReflectionTestUtils.setField(sender, "pausedUntil", Instant.EPOCH);
            db.sql("UPDATE newsletter_deliveries SET next_at = next_at - interval '1 hour'").update();
            sender.run();
        }
        JsonNode state = admin.get(TEAM).body();
        assertThat(state.get("problem").asText()).contains("Limit");
        assertThat(state.at("/overview/issues/0/failed").asInt()).isZero();
        server.unknown.clear();
        db.sql("UPDATE newsletter_deliveries SET next_at = now()").update();
        ReflectionTestUtils.setField(sender, "pausedUntil", Instant.EPOCH);
        sender.run();
        assertThat(readers).allSatisfy(r -> assertThat(mailsTo(r)).hasSize(1));
        assertThat(admin.get(TEAM).body().hasNonNull("problem")).isFalse();
    }

    @Test
    void deadAddressesDoNotHoldUpTheOthers() {
        Client admin = admin(Role.ADMIN);
        List<Client> dead = List.of(reader(), reader(), reader());
        Client alive = reader();
        dead.forEach(d -> server.unknown.add(d.name.toLowerCase()));
        write(admin, "Erster");
        write(admin, "Zweiter");
        for (int i = 0; i < 12; i++) {
            ReflectionTestUtils.setField(sender, "pausedUntil", Instant.EPOCH);
            db.sql("UPDATE newsletter_deliveries SET next_at = next_at - interval '1 hour'").update();
            sender.run();
        }
        assertThat(mailsTo(alive)).hasSize(2);
        assertThat(value("SELECT count(*) FROM newsletter_deliveries WHERE state = 'FAILED' AND :id = 0", 0, Long.class)).isEqualTo(6);
    }

    @Test
    void theLinkInTheMailWarnsAndUnsubscribesWithoutLogin() {
        Client player = reader();
        long before = credits(player);
        String url = PATH + "/unsubscribe?token=" + token(player);
        Client stranger = new Client();
        assertThat(stranger.get(url).body().get("credits").asLong()).isEqualTo(15_000);
        assertThat(player.get(PATH).body().get("active").asBoolean()).isTrue();
        settings.set("system.maintenance", true);
        Response gone = stranger.send("POST", url, null, false);
        settings.set("system.maintenance", false);
        ok(gone);
        assertThat(gone.body().get("credits").asLong()).isEqualTo(15_000);
        assertThat(player.get(PATH).body().get("active").asBoolean()).isFalse();
        assertThat(credits(player)).isEqualTo(before - 15_000);
        assertThat(stranger.send("POST", PATH + "/unsubscribe?token=falsch", null, false).status()).isEqualTo(404);
        assertThat(stranger.get(PATH).status()).isEqualTo(401);
    }

    @Test
    void eventsAndNewsReachEverySubscriberOnce() {
        Client reader = reader();
        Client other = player();
        Client banned = reader();
        db.sql("UPDATE users SET banned_until = now() + interval '1 day' WHERE id = :id").param("id", banned.id).update();
        db.sql("INSERT INTO events (name, description, start_at, end_at, credits_percent) VALUES "
                + "('Sturmwoche', 'Es weht', now() - interval '1 minute', now() + interval '1 day', 25), "
                + "('Bald', '', now() + interval '1 hour', now() + interval '1 day', 25)").update();
        db.sql("INSERT INTO news (title, text, author, published_at) VALUES ('Frisch', 'Gerade erst', 'Ole', now()), "
                + "('Teamtreffen', 'Kommt alle', 'Ole', now() - interval '10 minutes'), ('Alt', 'Lange her', 'Ole', now() - interval '9 days')").update();
        // Davon erzählt nur das Spiel und Discord.
        milestones.reach(MilestoneService.Type.ONLINE, 10);
        events.forget();
        sender.run();
        sender.run();
        db.sql("DELETE FROM special_rewards WHERE id IN (SELECT reward_id FROM milestones)").update();
        db.sql("DELETE FROM milestones").update();
        assertThat(mailsTo(reader)).hasSize(2).anyMatch(m -> m.contains("Sturmwoche") && m.contains("+25 % Credits"))
                .anyMatch(m -> m.contains("Teamtreffen"));
        assertThat(mailsTo(other)).isEmpty();
        assertThat(mailsTo(banned)).isEmpty();
    }

    @Test
    void updatesBringTheChangesSinceTheLastOne() {
        Client reader = reader();
        db.sql("UPDATE newsletter_state SET version = '0.41.0'").update();
        ReflectionTestUtils.invokeMethod(sender, "updates", ReflectionTestUtils.invokeMethod(changelog(), "read"), "0.42.0");
        assertThat(db.sql("SELECT text FROM newsletters WHERE source = 'update:0.42.0'").query(String.class).single()).contains("- ");
        assertThat(db.sql("SELECT version FROM newsletter_state").query(String.class).single()).isEqualTo("0.42.0");
        ReflectionTestUtils.invokeMethod(sender, "updates", ReflectionTestUtils.invokeMethod(changelog(), "read"), "0.42.0");
        assertThat(db.sql("SELECT count(*) FROM newsletters").query(Long.class).single()).isEqualTo(1);
        sender.run();
        assertThat(mailsTo(reader)).hasSize(1);
    }

    private static Class<?> changelog() {
        try {
            return Class.forName("de.leitstellelive.newsletter.Changelog");
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void teamWritesAndStopsNewslettersAndSeesFailures() {
        Client admin = admin(Role.ADMIN);
        assertThat(admin.post(TEAM, Map.of("subject", "Leer", "text", "x")).status()).isEqualTo(409);
        Client reader = reader();
        Client lost = reader();
        server.unknown.add(lost.name.toLowerCase());
        ok(admin.send("PUT", TEAM + "/imprint", Map.of("imprint", "Muster Betreiber"), true));
        write(admin, "Rundbrief");
        for (int i = 0; i < 3; i++) {
            sender.run();
            db.sql("UPDATE newsletter_deliveries SET next_at = now()").update();
        }
        assertThat(mailsTo(reader)).hasSize(1).allMatch(m -> m.contains("Muster Betreiber"));
        JsonNode issue = admin.get(TEAM).body().at("/overview/issues/0");
        assertThat(issue.get("sent").asInt()).isEqualTo(1);
        assertThat(issue.get("failed").asInt()).isEqualTo(1);
        assertThat(admin.get(TEAM).body().at("/overview/readers").asInt()).isEqualTo(2);

        write(admin, "Doch nicht");
        long id = admin.get(TEAM).body().at("/overview/issues/0/id").asLong();
        ok(admin.post(TEAM + "/" + id + "/stop", null));
        sender.run();
        assertThat(mailsTo(reader)).hasSize(1);
        assertThat(admin(Role.DESIGNER).get(TEAM).status()).isEqualTo(403);
        assertThat(reader.get(TEAM).status()).isEqualTo(404);
        db.sql("UPDATE newsletter_state SET imprint = ''").update();
    }

    @Test
    void aBrokenServerCostsNoTries() throws IOException {
        Client admin = admin(Role.ADMIN);
        Client reader = reader();
        write(admin, "Später");
        server.close();
        sender.run();
        assertThat(admin.get(TEAM).body().get("problem").asText()).isNotBlank();
        assertThat(value("SELECT tries FROM newsletter_deliveries WHERE user_id = :id AND state = 'OPEN'", reader.id, Integer.class)).isZero();
    }
}
