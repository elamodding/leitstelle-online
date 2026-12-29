package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.users.Role;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Soundpacks, Mitarbeiter, Galerie und die Arbeit des Teams damit. */
class SoundsTest extends AdminFixtures {

    private static final String API = "/api/v1/sounds";
    private static final String TEAM = ADMIN + "/moderation/sounds";

    @AfterEach
    void restore() {
        settings.set("feature.soundPacks", true);
        settings.set("feature.soundGallery", true);
        settings.set("sounds.maxFiles", 60);
        settings.set("sounds.maxSeconds", 30);
    }

    /** Eine WAV-Datei mit einem fremden Abschnitt davor, wie ihn manche Programme schreiben. */
    private static byte[] wave(double seconds, int rate) {
        int length = (int) (seconds * rate) * 2;
        ByteBuffer out = ByteBuffer.allocate(44 + 12 + length).order(ByteOrder.LITTLE_ENDIAN);
        out.put("RIFF".getBytes()).putInt(48 + length).put("WAVE".getBytes()).put("LIST".getBytes()).putInt(4).put("abcd".getBytes())
                .put("fmt ".getBytes()).putInt(16).putShort((short) 1).putShort((short) 1).putInt(rate).putInt(rate * 2)
                .putShort((short) 2).putShort((short) 16).put("data".getBytes()).putInt(length);
        return out.array();
    }

    private Response upload(Client client, byte[] body, String query) throws Exception {
        client.get("/api/v1/config");
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + API + "/files?name=Horn" + query))
                .header("Content-Type", "audio/wav").header("X-XSRF-TOKEN", client.cookie("XSRF-TOKEN"))
                .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();
        var response = client.http.send(request, HttpResponse.BodyHandlers.ofString());
        return new Response(response.statusCode(), mapper.readTree(response.body()));
    }

    private String uploaded(Client client) throws Exception {
        Response response = upload(client, wave(1, 24_000), "");
        ok(response);
        return response.body().get("id").asText();
    }

    private long pack(Client client) {
        Response response = client.post(API + "/packs", Map.of("name", "Mein Klang"));
        ok(response);
        return response.body().get("id").asLong();
    }

    private static Map<String, Object> sound(String file) {
        return Map.of("file", file, "volume", 80);
    }

    private Response save(Client client, long pack, Map<String, Object> sounds, Map<String, Object> horns, String base) {
        Map<String, Object> body = new HashMap<>(Map.of("name", "Mein Klang", "description", "", "content", Map.of("sounds", sounds, "horns", horns)));
        if (base != null) {
            body.put("base", base);
        }
        return put(client, API + "/packs/" + pack, body);
    }

    private Response choose(Client client, Long pack) {
        return put(client, API + "/choice", pack == null ? Map.of() : Map.of("packId", pack));
    }

    private JsonNode active(Client client) {
        return client.get(API + "/active").body();
    }

    @Test
    void aPackReplacesSounds() throws Exception {
        Client player = player();
        assertThat(upload(player, new byte[100], "").status()).isEqualTo(400);
        assertThat(upload(player, wave(1, 44_100), "").status()).as("falsches Format").isEqualTo(400);
        assertThat(upload(player, wave(31, 24_000), "").status()).as("zu lang").isEqualTo(400);
        assertThat(upload(player, wave(0.01, 24_000), "").status()).as("zu kurz").isEqualTo(400);
        String file = uploaded(player);
        assertThat(value("SELECT bytes FROM sound_files WHERE id = '" + file + "' AND user_id = :id", player.id, Integer.class)).as("ohne den fremden Abschnitt").isEqualTo(48_044);
        assertThat(value("SELECT get_byte(data, 0) * 256 + get_byte(data, 1) FROM sound_files WHERE id = '" + file + "' AND user_id = :id", player.id, Integer.class)).isEqualTo('R' * 256 + 'I');

        long pack = pack(player);
        // Ein gelöschtes Fahrzeug darf nicht das ganze Pack unbrauchbar machen.
        Response unknown = save(player, pack, Map.of("gibt-es-nicht", sound(file)), Map.of("kein-auto", sound(file)), null);
        ok(unknown);
        assertThat(unknown.body().toString()).doesNotContain("gibt-es-nicht", "kein-auto");
        assertThat(save(player, pack, Map.of("ring", Map.of("file", file, "volume", 900)), Map.of(), null).status()).isEqualTo(400);
        assertThat(save(player, pack, Map.of("ring", sound(uploaded(player()))), Map.of(), null).status()).as("fremder Ton").isEqualTo(409);
        ok(save(player, pack, Map.of("ring", sound(file), "horn-federal-police", sound(file), "horn-all", sound(file)), Map.of("lf-20", sound(file)), null));

        assertThat(active(player).get("content").get("sounds")).as("das erste Pack gilt gleich").hasSize(3);
        ok(choose(player, null));
        assertThat(active(player).get("content").get("sounds")).isEmpty();
        assertThat(pack(player)).as("ein zweites gilt auch gleich, solange keines gewählt ist").isEqualTo(active(player).get("packId").asLong());
        ok(choose(player, pack));
        pack(player);
        assertThat(active(player).get("packId").asLong()).as("ein gewähltes bleibt").isEqualTo(pack);
        assertThat(active(player).get("content").get("sounds").get("ring").get("volume").asInt()).isEqualTo(80);
        assertThat(active(player).get("content").get("horns").has("lf-20")).isTrue();
        assertThat(choose(player(), pack).status()).isEqualTo(404);
        assertThat(player.send("DELETE", API + "/files/" + file, null, true).status()).as("in Verwendung").isEqualTo(409);

        settings.set("feature.soundPacks", false);
        assertThat(active(player).get("content").get("sounds")).isEmpty();
        assertThat(upload(player, wave(1, 24_000), "").status()).isEqualTo(409);
        settings.set("feature.soundPacks", true);
        ok(choose(player, null));
        assertThat(active(player).get("content").get("sounds")).isEmpty();
        ok(player.send("DELETE", API + "/packs/" + pack, null, true));
        ok(player.send("DELETE", API + "/files/" + file, null, true));
        settings.set("sounds.maxFiles", 1);
        uploaded(player);
        assertThat(upload(player, wave(1, 24_000), "").status()).as("Grenze").isEqualTo(409);
    }

    @Test
    void severalWorkOnAPack() throws Exception {
        Client owner = player();
        Client helper = player();
        String own = uploaded(owner);
        String secret = uploaded(owner);
        long pack = pack(owner);
        ok(save(owner, pack, Map.of("ring", sound(own)), Map.of(), null));
        assertThat(upload(helper, wave(1, 24_000), "&pack=" + pack).status()).isEqualTo(404);
        ok(owner.post(API + "/packs/" + pack + "/members", Map.of("name", helper.name)));
        assertThat(owner.post(API + "/packs/" + pack + "/members", Map.of("name", helper.name)).status()).isEqualTo(409);
        String theirs = upload(helper, wave(1, 24_000), "&pack=" + pack).body().get("id").asText();
        JsonNode shared = helper.get(API).body().get("shared").get(0);
        assertThat(shared.get("files")).as("der unbenutzte Ton bleibt privat").hasSize(2);
        assertThat(save(helper, pack, Map.of("ring", sound(secret)), Map.of(), null).status()).isEqualTo(409);
        String base = shared.get("updatedAt").asText();
        ok(save(helper, pack, Map.of("ring", sound(own), "chat", sound(theirs)), Map.of(), base));
        assertThat(save(owner, pack, Map.of(), Map.of(), base).status()).as("inzwischen geändert").isEqualTo(409);
        ok(choose(helper, pack));
        assertThat(helper.post(API + "/packs/" + pack + "/submission", Map.of("rights", true)).status()).isEqualTo(404);
        ok(owner.send("DELETE", API + "/packs/" + pack + "/members/" + helper.id, null, true));
        assertThat(active(helper).get("content").get("sounds")).isEmpty();
        assertThat(helper.get(API).body().get("shared")).isEmpty();
    }

    @Test
    void theTeamDecidesAboutTheGallery() throws Exception {
        Client author = player();
        Client fan = player();
        Client admin = admin(Role.ADMIN);
        String file = uploaded(author);
        long pack = pack(author);
        assertThat(author.post(API + "/packs/" + pack + "/submission", Map.of("rights", true)).status()).as("leer").isEqualTo(409);
        ok(save(author, pack, Map.of("ring", sound(file)), Map.of(), null));
        assertThat(author.post(API + "/packs/" + pack + "/submission", Map.of("rights", false)).status()).isEqualTo(400);
        ok(author.post(API + "/packs/" + pack + "/submission", Map.of("rights", true)));
        assertThat(author.get(TEAM).status()).isGreaterThanOrEqualTo(403);
        long open = admin.get(ADMIN + "/moderation/waiting").body().get("open").asLong();
        assertThat(open).isPositive();
        long pending = pending(admin, author);
        ok(admin.post(TEAM + "/packs/" + pending + "/reject", Map.of("reason", "Zu laut")));
        assertThat(author.get(API).body().get("packs").get(0).get("reason").asText()).isEqualTo("Zu laut");
        ok(author.post(API + "/packs/" + pack + "/submission", Map.of("rights", true)));
        ok(admin.post(TEAM + "/packs/" + pending(admin, author) + "/approve", Map.of()));

        JsonNode entry = fan.get(API + "/gallery?q=" + author.name).body().get(0);
        assertThat(entry.get("files")).hasSize(1);
        long published = entry.get("id").asLong();
        assertThat(choose(fan, published).status()).as("noch nicht übernommen").isEqualTo(404);
        ok(fan.post(API + "/gallery/" + published + "/adoption", Map.of()));
        assertThat(active(fan).get("packId").asLong()).as("gilt gleich").isEqualTo(published);

        // Eine neue Fassung kommt unter derselben Nummer an.
        ok(save(author, pack, Map.of("ring", sound(file), "chat", sound(file)), Map.of(), null));
        assertThat(active(fan).get("content").get("sounds")).hasSize(1);
        ok(author.post(API + "/packs/" + pack + "/submission", Map.of("rights", true)));
        ok(admin.post(TEAM + "/packs/" + pending(admin, author) + "/approve", Map.of()));
        assertThat(active(fan).get("content").get("sounds")).hasSize(2);

        assertThat(fan.post(API + "/reports", Map.of("packId", published, "reason", "Schimpfwort")).status()).isEqualTo(204);
        assertThat(admin.get(TEAM).body().get("reports").toString()).contains("Schimpfwort");
        ok(admin.post(TEAM + "/files/" + file + "/delete", Map.of("reason", "Unpassend")));
        assertThat(active(fan).get("content").get("sounds")).isEmpty();
        ok(admin.send("DELETE", TEAM + "/reports/" + published, null, true));
        ok(admin.post(TEAM + "/packs/" + published + "/remove", Map.of("reason", "Leer")));
        assertThat(active(fan).has("packId")).isFalse();

        ok(put(admin, ADMIN + "/moderation/graphics/players/" + author.id + "/block", Map.of("blocked", true, "reason", "Mehrfach")));
        assertThat(upload(author, wave(1, 24_000), "").status()).isEqualTo(403);
        settings.set("feature.soundGallery", false);
        assertThat(fan.get(API + "/gallery").status()).isEqualTo(409);
    }

    @Test
    void withdrawingEndsItForEveryone() throws Exception {
        Client moderator = staff(Role.MODERATOR);
        Client admin = admin(Role.ADMIN);
        Client fan = player();
        String file = uploaded(moderator);
        long pack = pack(moderator);
        ok(save(moderator, pack, Map.of("ring", sound(file)), Map.of(), null));
        ok(moderator.post(API + "/packs/" + pack + "/submission", Map.of("rights", true)));
        long pending = pending(admin, moderator);
        assertThat(moderator.post(TEAM + "/packs/" + pending + "/approve", Map.of()).status()).as("nicht über sich selbst").isGreaterThanOrEqualTo(400);
        ok(admin.post(TEAM + "/packs/" + pending + "/approve", Map.of()));
        long published = fan.get(API + "/gallery?q=" + moderator.name).body().get(0).get("id").asLong();
        ok(fan.post(API + "/gallery/" + published + "/adoption", Map.of()));
        assertThat(active(fan).get("packId").asLong()).as("gilt gleich").isEqualTo(published);
        assertThat(active(fan).get("content").get("sounds")).hasSize(1);
        ok(moderator.send("DELETE", API + "/packs/" + pack + "/submission", null, true));
        assertThat(active(fan).get("content").get("sounds")).isEmpty();
        assertThat(fan.get(API).body().get("adopted")).isEmpty();
        assertThat(moderator.get(API).body().get("packs")).as("das eigene Pack bleibt").hasSize(1);
    }

    /** Safari fragt Töne nur stückweise ab. */
    @Test
    void filesCanBeReadInParts() throws Exception {
        Client player = player();
        String file = uploaded(player);
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + API + "/files/" + file)).header("Range", "bytes=0-1").build();
        var response = player.http.send(request, HttpResponse.BodyHandlers.ofByteArray());
        assertThat(response.statusCode()).isEqualTo(206);
        assertThat(response.body()).isEqualTo("RI".getBytes());
        assertThat(response.headers().firstValue("Content-Type")).hasValue("audio/wav");
    }

    private long pending(Client admin, Client author) {
        for (JsonNode p : admin.get(TEAM).body().get("pending")) {
            if (p.get("authorId").asLong() == author.id) {
                return p.get("id").asLong();
            }
        }
        throw new AssertionError("nicht eingereicht");
    }
}
