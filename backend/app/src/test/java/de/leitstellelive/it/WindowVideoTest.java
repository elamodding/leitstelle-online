package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.users.Role;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Das Video, das Spieler als Fenster über die Karte legen. */
class WindowVideoTest extends AdminFixtures {

    private static final String API = ADMIN + "/video";
    private static final int PART = 4_000_000;

    @AfterEach
    void restore() {
        settings.set("feature.videoWindow", true);
        db.sql("DELETE FROM window_videos").update();
    }

    private static byte[] video(int length) {
        byte[] data = new byte[length];
        new Random(1).nextBytes(data);
        System.arraycopy("ftyp".getBytes(), 0, data, 4, 4);
        return data;
    }

    private int append(Client client, String id, int offset, byte[] part) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + API + "/" + id + "/parts?offset=" + offset))
                .header("Content-Type", "application/octet-stream").header("X-XSRF-TOKEN", client.cookie("XSRF-TOKEN"))
                .POST(HttpRequest.BodyPublishers.ofByteArray(part)).build();
        return client.http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    private String begin(Client client, int bytes) {
        Response started = client.post(API + "?name=Film&bytes=" + bytes, null);
        ok(started);
        return started.body().get("id").asText();
    }

    private String uploaded(Client client, byte[] data) throws Exception {
        String id = begin(client, data.length);
        for (int at = 0; at < data.length; at += PART) {
            assertThat(append(client, id, at, Arrays.copyOfRange(data, at, Math.min(data.length, at + PART)))).isEqualTo(200);
        }
        ok(client.post(API + "/" + id + "/finish", null));
        return id;
    }

    private String shown(Client client) {
        var video = client.get("/api/v1/state").body().get("world").get("video");
        return video == null || video.isNull() ? null : video.asText();
    }

    private HttpResponse<byte[]> download(Client client, String id, String range) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/videos/" + id));
        return client.http.send(range == null ? request.build() : request.header("Range", range).build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    @Test
    void theTeamUploadsAVideoInPartsAndPlayersLoadItInSections() throws Exception {
        Client owner = admin(Role.OWNER);
        Client player = player();
        assertThat(shown(player)).isNull();
        byte[] data = video(PART + 1234);
        String id = uploaded(owner, data);
        assertThat(shown(player)).isEqualTo(id);
        assertThat(download(player, id, null)).satisfies(all -> {
            assertThat(all.statusCode()).isEqualTo(200);
            assertThat(all.headers().firstValue("Content-Type")).contains("video/mp4");
            assertThat(Arrays.equals(all.body(), data)).isTrue();
        });
        HttpResponse<byte[]> section = download(player, id, "bytes=" + (PART - 10) + "-" + (PART + 9));
        assertThat(section.statusCode()).isEqualTo(206);
        assertThat(section.body()).isEqualTo(Arrays.copyOfRange(data, PART - 10, PART + 10));

        settings.set("feature.videoWindow", false);
        assertThat(shown(player)).isNull();
        settings.set("feature.videoWindow", true);

        String next = uploaded(owner, video(500));
        assertThat(shown(player)).isEqualTo(next);
        assertThat(download(player, id, null).statusCode()).isEqualTo(404);
        ok(delete(owner, API));
        assertThat(shown(player)).isNull();
    }

    @Test
    void incompleteAndForeignFilesAreRefused() throws Exception {
        Client owner = admin(Role.OWNER);
        assertThat(owner.post(API + "?name=Film&bytes=40000001", null).status()).isEqualTo(400);
        String id = begin(owner, 100);
        byte[] data = video(100);
        assertThat(append(owner, id, 0, Arrays.copyOf(data, 60))).isEqualTo(200);
        assertThat(append(owner, id, 0, Arrays.copyOf(data, 60))).as("doppelt").isEqualTo(409);
        assertThat(append(owner, id, 60, new byte[41])).as("mehr als angekündigt").isEqualTo(409);
        assertThat(owner.post(API + "/" + id + "/finish", null).status()).as("unvollständig").isEqualTo(409);
        String page = begin(owner, 100);
        assertThat(append(owner, page, 0, new byte[100])).isEqualTo(200);
        assertThat(owner.post(API + "/" + page + "/finish", null).status()).as("kein Video").isEqualTo(400);
        assertThat(player().get(API).status()).isEqualTo(404);
    }
}
