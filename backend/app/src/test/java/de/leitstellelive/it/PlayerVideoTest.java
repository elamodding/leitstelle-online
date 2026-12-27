package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.users.Role;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Arrays;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Eigene Videos und YouTube-Links für das Fenster über der Karte. */
class PlayerVideoTest extends AdminFixtures {

    private static final String API = "/api/v1/my-videos";
    private static final int PART = 4_000_000;

    @AfterEach
    void restore() {
        db.sql("DELETE FROM player_videos").update();
        settings.set("feature.playerVideos", true);
        settings.set("feature.youtubeVideos", true);
        settings.set("videos.maxFiles", 3);
        settings.set("videos.maxLinks", 30);
        settings.set("videos.totalMegabytes", 5000);
    }

    private static byte[] video(int length) {
        byte[] data = new byte[length];
        new Random(1).nextBytes(data);
        System.arraycopy("ftyp".getBytes(), 0, data, 4, 4);
        return data;
    }

    private static Response begin(Client client, int bytes) {
        return client.post(API + "/files", Map.of("name", "Film", "bytes", bytes));
    }

    private int append(Client client, String id, int offset, byte[] part) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + API + "/files/" + id + "/parts?offset=" + offset))
                .header("Content-Type", "application/octet-stream").header("X-XSRF-TOKEN", client.cookie("XSRF-TOKEN"))
                .POST(HttpRequest.BodyPublishers.ofByteArray(part)).build();
        return client.http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private String uploaded(Client client, byte[] data) throws Exception {
        Response started = begin(client, data.length);
        ok(started);
        String id = started.body().get("id").asText();
        for (int at = 0; at < data.length; at += PART) {
            assertThat(append(client, id, at, Arrays.copyOfRange(data, at, Math.min(data.length, at + PART)))).isEqualTo(200);
        }
        ok(client.post(API + "/files/" + id + "/finish", null));
        return id;
    }

    private HttpResponse<byte[]> download(Client client, String id, String range) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + API + "/files/" + id));
        return client.http.send(range == null ? request.build() : request.header("Range", range).build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private static Response link(Client client, String id, String name) {
        return client.post(API + "/links", Map.of("name", name, "youtubeId", id, "portrait", false));
    }

    @Test
    void onlyTheOwnerSeesAnUploadedVideo() throws Exception {
        Client player = player();
        byte[] data = video(2 * PART + 1234);
        String id = uploaded(player, data);
        assertThat(player.get(API).body().at("/videos/0/name").asText()).isEqualTo("Film");
        assertThat(download(player, id, null)).satisfies(all -> {
            assertThat(all.statusCode()).isEqualTo(200);
            assertThat(all.headers().firstValue("Content-Type")).contains("video/mp4");
            assertThat(Arrays.equals(all.body(), data)).isTrue();
        });
        HttpResponse<byte[]> section = download(player, id, "bytes=" + (2 * PART - 10) + "-" + (2 * PART + 9));
        assertThat(section.statusCode()).isEqualTo(206);
        assertThat(section.body()).isEqualTo(Arrays.copyOfRange(data, 2 * PART - 10, 2 * PART + 10));

        Client other = player();
        assertThat(download(other, id, null).statusCode()).isEqualTo(404);
        assertThat(delete(other, API + "/" + id).status()).isEqualTo(404);
        assertThat(other.get(API).body().get("videos")).isEmpty();

        settings.set("feature.playerVideos", false);
        assertThat(download(player, id, null).statusCode()).isEqualTo(403);
        assertThat(begin(player, 100).status()).isEqualTo(403);
        ok(delete(player, API + "/" + id));
        assertThat(player.get(API).body().get("videos")).isEmpty();
    }

    @Test
    void uploadsKeepToTheLimits() throws Exception {
        Client player = player();
        assertThat(begin(player, 40_000_001).status()).isEqualTo(400);
        assertThat(begin(player, 0).status()).isEqualTo(400);
        settings.set("videos.maxFiles", 1);
        String id = begin(player, 100).body().get("id").asText();
        byte[] data = video(100);
        assertThat(append(player, id, 0, Arrays.copyOf(data, 60))).as("zu kurzer Teil").isEqualTo(409);
        assertThat(append(player, id, 0, new byte[101])).as("mehr als angekündigt").isEqualTo(409);
        assertThat(player.post(API + "/files/" + id + "/finish", null).status()).as("unvollständig").isEqualTo(409);
        assertThat(append(player(), id, 0, data)).as("fremd").isEqualTo(404);
        assertThat(append(player, id, 0, new byte[100])).isEqualTo(200);
        assertThat(player.post(API + "/files/" + id + "/finish", null).status()).as("kein Video").isEqualTo(400);
        uploaded(player, data);
        assertThat(begin(player, 100).status()).as("Anzahl").isEqualTo(409);
        settings.set("videos.totalMegabytes", 0);
        assertThat(begin(player(), 100).status()).as("Speicher").isEqualTo(409);
    }

    @Test
    void youtubeVideosAreOnlyStoredAsLinks() {
        Client player = player();
        settings.set("videos.maxLinks", 1);
        assertThat(link(player, "kein-video", "x").status()).isEqualTo(400);
        assertThat(link(player, "abc' OR '1'", "x").status()).isEqualTo(400);
        ok(link(player, "aqz-KE-bpKQ", "Hase"));
        ok(link(player, "aqz-KE-bpKQ", "Großer Hase"));
        JsonNode videos = player.get(API).body().get("videos");
        assertThat(videos).hasSize(1);
        assertThat(videos.get(0).get("name").asText()).isEqualTo("Großer Hase");
        assertThat(link(player, "bbbbbbbbbbb", "zu viel").status()).isEqualTo(409);
        settings.set("feature.youtubeVideos", false);
        assertThat(link(player, "aqz-KE-bpKQ", "aus").status()).isEqualTo(403);
    }

    @Test
    void theTeamSeesAndClearsTheStorage() throws Exception {
        Client owner = admin(Role.OWNER);
        Client player = player();
        String id = uploaded(player, video(500));
        ok(link(player, "aqz-KE-bpKQ", "Hase"));
        JsonNode usage = owner.get(ADMIN + "/video/players").body();
        assertThat(usage.get("bytes").asLong()).isEqualTo(500);
        assertThat(usage.at("/players/0/files").asInt()).isEqualTo(1);
        assertThat(usage.at("/players/0/links").asInt()).isEqualTo(1);
        assertThat(owner.get(ADMIN + "/video/players/" + player.id).body().get("videos")).hasSize(2);
        ok(delete(owner, ADMIN + "/video/players/" + player.id + "/" + id));
        assertThat(player.get(API).body().get("videos")).hasSize(1);
        ok(delete(owner, ADMIN + "/video/players/" + player.id));
        assertThat(player.get(API).body().get("videos")).isEmpty();
        assertThat(player.get(ADMIN + "/video/players").status()).isEqualTo(404);
    }
}
