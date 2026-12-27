package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.users.Role;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.HashMap;
import java.util.Collections;
import java.util.UUID;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** Grafikpacks, Gestaltung der Wachen, Galerie und die Arbeit des Teams damit. */
class GraphicsTest extends AdminFixtures {

    private static final String API = "/api/v1/graphics";
    private static final String TEAM = ADMIN + "/moderation/graphics";
    private static final String BLINK = "1010000010100000";

    @AfterEach
    void restore() {
        settings.set("feature.graphicPacks", true);
        settings.set("feature.graphicGallery", true);
        settings.set("graphics.maxImages", 100);
        settings.set("graphics.maxPacks", 10);
    }

    private static byte[] image(int width, int height, boolean transparent, String format) throws IOException {
        BufferedImage image = new BufferedImage(width, height, transparent ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        var g = image.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, width / 2, height);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, format, out);
        return out.toByteArray();
    }

    private Response upload(Client client, String kind, byte[] body) throws Exception {
        client.get("/api/v1/config");
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + API + "/images?kind=" + kind + "&name=Bild"))
                .header("Content-Type", "image/png").header("X-XSRF-TOKEN", client.cookie("XSRF-TOKEN"))
                .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build();
        var response = client.http.send(request, HttpResponse.BodyHandlers.ofString());
        return new Response(response.statusCode(), mapper.readTree(response.body()));
    }

    private String uploaded(Client client, String kind) throws Exception {
        Response response = upload(client, kind, image(300, 100, true, "png"));
        ok(response);
        return response.body().get("id").asText();
    }

    private static Map<String, Object> light() {
        return Map.of("x", 0.25, "y", 0.1, "size", 0.08, "shape", "ROUND", "color", "#2f8cff", "pattern", BLINK);
    }

    private static Map<String, Object> picture(String image, List<Map<String, Object>> lights) {
        return Map.of("image", image, "right", true, "size", 1.5, "cycle", 1000, "lights", lights);
    }

    private static Map<String, Object> content(String image) {
        return Map.of("vehicles", Map.of("lf-20", Map.of("side", picture(image, List.of(light())))));
    }

    private long pack(Client client) {
        Response response = client.post(API + "/packs", Map.of("name", "Mein Pack"));
        ok(response);
        return response.body().get("id").asLong();
    }

    private Response save(Client client, long pack, Object content) {
        return put(client, API + "/packs/" + pack, Map.of("name", "Mein Pack", "description", "Rot und schön", "content", content));
    }

    /** Fertiges Pack mit einem Bild für das LF 20. */
    private long filled(Client client) throws Exception {
        long pack = pack(client);
        ok(save(client, pack, content(uploaded(client, "VEHICLE"))));
        return pack;
    }

    private Response submit(Client client, long pack) {
        return client.post(API + "/packs/" + pack + "/submission", Map.of("rights", true));
    }

    private Response choose(Client client, Long pack) {
        return put(client, API + "/choice", pack == null ? Map.of() : Map.of("packId", pack));
    }

    private JsonNode designs(Client client) {
        Response response = client.get(API + "/designs");
        ok(response);
        return response.body();
    }

    private long submission(long pack) {
        return value("SELECT id FROM graphic_packs WHERE origin_id = :id AND state = 'PENDING'", pack, Long.class);
    }

    private long approved(Client admin, Client author, long pack) {
        ok(submit(author, pack));
        ok(admin.post(TEAM + "/packs/" + submission(pack) + "/approve", null));
        return value("SELECT id FROM graphic_packs WHERE origin_id = :id AND state = 'APPROVED'", pack, Long.class);
    }

    private HttpResponse<byte[]> download(Client client, String image) throws Exception {
        return client.http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + API + "/images/" + image)).build(),
                HttpResponse.BodyHandlers.ofByteArray());
    }

    @Test
    void uploadsAreRecalculatedAndLimited() throws Exception {
        Client player = player();
        String cutOut = upload(player, "VEHICLE", image(1600, 800, true, "png")).body().get("id").asText();
        var file = download(player, cutOut);
        assertThat(file.headers().firstValue("Content-Type")).contains("image/png");
        assertThat(ImageIO.read(new ByteArrayInputStream(file.body())).getWidth()).isEqualTo(640);
        String photo = upload(player, "BANNER", image(1600, 400, false, "jpg")).body().get("id").asText();
        assertThat(download(player, photo).headers().firstValue("Content-Type")).contains("image/jpeg");
        assertThat(download(new Client(), photo).statusCode()).as("nur angemeldet").isEqualTo(401);

        assertThat(upload(player, "VEHICLE", "<svg xmlns='http://www.w3.org/2000/svg'/>".getBytes()).status()).isEqualTo(400);
        settings.set("graphics.maxImages", 2);
        assertThat(upload(player, "ICON", image(50, 50, true, "png")).status()).isEqualTo(409);
        ok(delete(player, API + "/images/" + photo));
        ok(upload(player, "ICON", image(50, 50, true, "png")));
        settings.set("feature.graphicPacks", false);
        assertThat(upload(player, "ICON", image(50, 50, true, "png")).status()).isEqualTo(409);
    }

    @Test
    void packsAcceptOnlyOwnImagesAndCleanValues() throws Exception {
        Client player = player();
        Client other = player();
        long pack = pack(player);
        String image = uploaded(player, "VEHICLE");
        ok(save(player, pack, content(image)));
        JsonNode look = player.get(API).body().get("packs").get(0).get("content").get("vehicles").get("lf-20").get("side");
        assertThat(look.get("ratio").asDouble()).isEqualTo(0.3333);
        assertThat(look.get("lights").get(0).get("pattern").asText()).isEqualTo(BLINK);

        assertThat(save(player, pack, content(uploaded(other, "VEHICLE"))).status()).as("fremdes Bild").isEqualTo(400);
        assertThat(save(player, pack, content(uploaded(player, "ICON"))).status()).as("falsche Art").isEqualTo(400);
        assertThat(upload(player, "VEHICLE", image(1000, 20, false, "png")).status()).as("Strich").isEqualTo(400);
        for (Map.Entry<String, Object> bad : Map.<String, Object>of("x", 1.2, "size", 0.9, "color", "red;}", "pattern", "10",
                "y", -0.1).entrySet()) {
            Map<String, Object> light = new HashMap<>(light());
            light.put(bad.getKey(), bad.getValue());
            assertThat(save(player, pack, Map.of("vehicles", Map.of("lf-20", Map.of("side", picture(image, List.of(light)))))).status())
                    .as(bad.getKey()).isEqualTo(400);
        }
        assertThat(save(other, pack, content(image)).status()).as("fremdes Pack").isEqualTo(404);
        assertThat(delete(player, API + "/images/" + image).status()).as("steckt im Pack").isEqualTo(409);
        assertThat(save(player, pack, Map.of("vehicles", Map.of("gibt-es-nicht", Map.of("side", picture(image, List.of()))))).body()
                .at("/packs/0/content/vehicles")).as("gelöschte Typen fallen weg").isEmpty();
        assertThat(choose(other, pack).status()).as("fremdes Pack").isEqualTo(404);
        ok(delete(player, API + "/packs/" + pack));
        ok(delete(player, API + "/images/" + image));
        settings.set("graphics.maxPacks", 1);
        pack(player);
        assertThat(player.post(API + "/packs", Map.of("name", "Noch eins")).status()).isEqualTo(409);
    }

    @Test
    void trailersAndContainersHaveTheirOwnPictures() throws Exception {
        Client player = player();
        long pack = pack(player);
        String image = uploaded(player, "VEHICLE");
        Map<String, Object> look = Map.of("top", picture(image, List.of(light())), "shift", 3.5, "sideShift", 0, "lift", -40, "aside", 2);
        ok(save(player, pack, Map.of("equipment", Map.of("anh-schlauch", look, "ab-ruest", look, "rc-atemschutz", look))));
        JsonNode saved = player.get(API).body().at("/packs/0/content/equipment");
        assertThat(saved).as("Rollcontainer sind auf der Karte nicht zu sehen").hasSize(2);
        assertThat(saved.at("/anh-schlauch/shift").asDouble()).isEqualTo(3.5);
        assertThat(saved.at("/ab-ruest/top/lights")).hasSize(1);
        for (String field : List.of("shift", "sideShift", "lift", "aside")) {
            Map<String, Object> bad = new HashMap<>(look);
            bad.put(field, 41);
            assertThat(save(player, pack, Map.of("equipment", Map.of("anh-schlauch", bad))).status()).as(field).isEqualTo(400);
        }
        Map<String, Object> foreign = new HashMap<>(look);
        foreign.put("top", picture(uploaded(player(), "VEHICLE"), List.of()));
        assertThat(save(player, pack, Map.of("equipment", Map.of("anh-schlauch", foreign))).status()).as("fremdes Bild").isEqualTo(400);
        assertThat(delete(player, API + "/images/" + image).status()).as("steckt im Pack").isEqualTo(409);
        ok(player.post(API + "/packs/" + pack + "/submission", Map.of("rights", true)));
        ok(choose(player, pack));
        assertThat(designs(player).at("/packs/0/content/equipment/ab-ruest/lift").asDouble()).isEqualTo(-40);
        assertThat(designs(player).at("/packs/0/content/equipment/ab-ruest/aside").asDouble()).isEqualTo(2);
    }

    private Response uploadTo(Client client, long pack) throws Exception {
        return upload(client, "VEHICLE&pack=" + pack, image(300, 100, true, "png"));
    }

    @Test
    void membersWorkOnAPackTogether() throws Exception {
        Client owner = player();
        Client helper = settled();
        Client stranger = player();
        long pack = filled(owner);
        String secret = uploaded(owner, "VEHICLE");
        String members = API + "/packs/" + pack + "/members";
        assertThat(helper.post(members, Map.of("name", stranger.name)).status()).isEqualTo(404);
        assertThat(owner.post(members, Map.of("name", "gibt es nicht")).status()).isEqualTo(404);
        assertThat(owner.post(members, Map.of("name", owner.name)).status()).isEqualTo(409);
        ok(owner.post(members, Map.of("name", helper.name.toUpperCase())));
        assertThat(owner.post(members, Map.of("name", helper.name)).status()).isEqualTo(409);
        assertThat(helper.get("/api/v1/inbox").body().toString()).contains("Mitarbeit an einem Grafikpack", owner.name);

        JsonNode shared = helper.get(API).body().get("shared").get(0);
        assertThat(shared.get("author").asText()).isEqualTo(owner.name);
        assertThat(shared.get("images").toString()).as("nur Bilder des Packs").doesNotContain(secret);
        assertThat(save(helper, pack, content(secret)).status()).as("Bild außerhalb des Packs").isEqualTo(400);
        assertThat(save(helper, pack, content(uploaded(helper, "VEHICLE"))).status()).as("eigenes Bild").isEqualTo(400);
        assertThat(uploadTo(stranger, pack).status()).isEqualTo(404);
        Response sent = uploadTo(helper, pack);
        ok(sent);
        String image = sent.body().get("id").asText();
        ok(save(helper, pack, content(image)));
        assertThat(owner.get(API).body().get("packs").get(0).get("content").toString()).contains(image);
        assertThat(delete(owner, API + "/images/" + image).status()).as("steckt im Pack").isEqualTo(409);

        Map<String, Object> outdated = Map.of("name", "Alt", "description", "", "content", content(image), "base",
                shared.get("updatedAt").asText());
        assertThat(put(owner, API + "/packs/" + pack, outdated).status()).as("inzwischen geändert").isEqualTo(409);
        Map<String, Object> current = new HashMap<>(outdated);
        current.put("base", owner.get(API).body().get("packs").get(0).get("updatedAt").asText());
        ok(put(owner, API + "/packs/" + pack, current));

        assertThat(submit(helper, pack).status()).isEqualTo(404);
        assertThat(delete(helper, API + "/packs/" + pack).status()).isEqualTo(404);
        ok(choose(helper, pack));
        ok(put(helper, API + "/stations/" + home(helper), Map.of("packId", pack)));
        assertThat(designs(helper).get("packs")).hasSize(1);

        Client admin = admin(Role.MODERATOR);
        JsonNode seen = admin.get(TEAM + "/images?user=" + helper.id + "&q=" + helper.name).body();
        assertThat(seen.findValuesAsText("id")).contains(image);
        ok(put(admin, TEAM + "/players/" + helper.id + "/block", Map.of("blocked", true, "reason", "Test")));
        assertThat(save(helper, pack, content(image)).status()).isEqualTo(403);
        assertThat(uploadTo(helper, pack).status()).isEqualTo(403);

        assertThat(delete(stranger, members + "/" + helper.id).status()).isEqualTo(404);
        ok(delete(helper, members + "/" + helper.id));
        assertThat(designs(helper).get("packs")).isEmpty();
        assertThat(choose(helper, pack).status()).isEqualTo(404);
        assertThat(save(helper, pack, content(image)).status()).isEqualTo(404);
        assertThat(owner.get(API).body().get("packs").get(0).get("content").toString()).as("Bilder bleiben").contains(image);
        ok(owner.post(members, Map.of("name", helper.name)));
        ok(choose(helper, pack));
        ok(delete(owner, API + "/packs/" + pack));
        assertThat(designs(helper).get("packs")).isEmpty();
        assertThat(helper.get(API).body().get("shared")).isEmpty();
        ok(delete(owner, API + "/images/" + image));
    }

    @Test
    void manyImagesDoNotUseUpTheOtherRequests() throws Exception {
        Client player = player();
        String image = uploaded(player, "VEHICLE");
        for (int i = 0; i < 150; i++) {
            assertThat(download(player, image).statusCode()).isEqualTo(200);
        }
        designs(player);
    }

    @Test
    void allStationsGoBackToThePackOfTheAccountAtOnce() throws Exception {
        Client player = player();
        long pack = filled(player);
        long plain = station(player);
        long marked = station(player);
        String icon = uploaded(player, "ICON");
        ok(put(player, API + "/stations/" + plain, Map.of("packId", pack)));
        ok(put(player, API + "/stations/" + marked, Map.of("packId", pack, "icon", icon)));
        Response response = player.send("DELETE", API + "/stations/packs", null, true);
        ok(response);
        JsonNode stations = response.body().get("stations");
        assertThat(stations).hasSize(1);
        assertThat(stations.get(0).get("buildingId").asLong()).isEqualTo(marked);
        assertThat(stations.get(0).path("packId").isNull() || stations.get(0).path("packId").isMissingNode()).isTrue();
        assertThat(stations.get(0).get("icon").asText()).isEqualTo(icon);
    }

    @Test
    void membersSeeTheDesignAndStrangersDoNot() throws Exception {
        List<Client> alliance = alliance(2);
        Client artist = alliance.get(0);
        Client stranger = settled();
        long pack = filled(artist);
        assertThat(designs(artist).get("packs")).isEmpty();
        ok(choose(artist, pack));
        String icon = uploaded(artist, "ICON");
        String banner = uploaded(artist, "BANNER");
        long station = home(artist);
        ok(put(artist, API + "/stations/" + station, Map.of("icon", icon, "banner", banner)));

        for (Client viewer : alliance) {
            JsonNode design = designs(viewer).get("players").get(0);
            assertThat(design.get("userId").asLong()).isEqualTo(artist.id);
            assertThat(design.get("packId").asLong()).isEqualTo(pack);
            assertThat(design.get("stations").get(0).get("icon").asText()).isEqualTo(icon);
            assertThat(designs(viewer).get("packs").get(0).get("content").get("vehicles").has("lf-20")).isTrue();
        }
        assertThat(designs(stranger).get("players")).isEmpty();
        assertThat(put(stranger, API + "/stations/" + station, Map.of()).status()).as("fremde Wache").isEqualTo(404);
        assertThat(put(artist, API + "/stations/" + station, Map.of("icon", banner)).status()).as("falsche Art").isEqualTo(404);

        ok(leave(alliance.get(1)));
        assertThat(designs(alliance.get(1)).get("players")).isEmpty();
        ok(put(artist, API + "/stations/" + station, Map.of()));
        assertThat(designs(artist).get("players").get(0).get("stations")).isEmpty();
        settings.set("feature.graphicPacks", false);
        assertThat(designs(artist).get("players")).isEmpty();
    }

    @Test
    void galleryShowsOnlyWhatTheTeamHasSeen() throws Exception {
        Client admin = admin(Role.MODERATOR);
        Client artist = player();
        Client fan = settled();
        long pack = pack(artist);
        assertThat(submit(artist, pack).status()).as("leer").isEqualTo(409);
        String first = uploaded(artist, "VEHICLE");
        ok(save(artist, pack, content(first)));
        assertThat(artist.post(API + "/packs/" + pack + "/submission", Map.of("rights", false)).status()).isEqualTo(400);
        long entry = approved(admin, artist, pack);
        assertThat(artist.get("/api/v1/inbox").body().toString()).contains("Grafikpack freigegeben");

        assertThat(choose(fan, entry).status()).as("erst übernehmen").isEqualTo(404);
        ok(fan.post(API + "/gallery/" + entry + "/adoption", null));
        ok(choose(fan, entry));
        ok(put(fan, API + "/stations/" + home(fan), Map.of("packId", entry)));
        assertThat(artist.get(API).body().get("packs").get(0).get("users").asInt()).isEqualTo(1);

        // Änderungen am eigenen Pack erreichen andere erst nach der nächsten Freigabe.
        String second = uploaded(artist, "VEHICLE");
        ok(save(artist, pack, content(second)));
        assertThat(designs(fan).get("packs").toString()).contains(first).doesNotContain(second);
        assertThat(delete(artist, API + "/images/" + first).status()).as("steckt in der Galerie").isEqualTo(409);
        assertThat(approved(admin, artist, pack)).as("gleiche Nummer").isEqualTo(entry);
        assertThat(designs(fan).get("packs").toString()).contains(second).doesNotContain(first);

        ok(submit(artist, pack));
        ok(admin.post(TEAM + "/packs/" + submission(pack) + "/reject", Map.of("reason", "Fremdes Logo")));
        JsonNode own = artist.get(API).body().get("packs").get(0);
        assertThat(own.get("submission").asText()).isEqualTo("REJECTED");
        assertThat(own.get("reason").asText()).isEqualTo("Fremdes Logo");
        assertThat(own.get("published").asBoolean()).isTrue();

        ok(admin.post(TEAM + "/packs/" + entry + "/remove", Map.of("reason", "Beschwerde")));
        assertThat(designs(fan).get("packs")).isEmpty();
        assertThat(fan.get(API).body().get("adopted")).isEmpty();
        assertThat(audit(admin(Role.OWNER), "graphic_pack", entry)).isNotEmpty();
    }

    @Test
    void droppingAndWithdrawingClearEveryUse() throws Exception {
        Client admin = admin(Role.MODERATOR);
        Client artist = player();
        Client fan = settled();
        long pack = filled(artist);
        long entry = approved(admin, artist, pack);
        assertThat(fan.get(API + "/gallery?q=" + artist.name).body().get(0).get("adopted").asBoolean()).isFalse();
        for (int i = 0; i < 2; i++) {
            ok(fan.post(API + "/gallery/" + entry + "/adoption", null));
            ok(choose(fan, entry));
            ok(put(fan, API + "/stations/" + home(fan), Map.of("packId", entry)));
            if (i == 0) {
                ok(delete(fan, API + "/gallery/" + entry + "/adoption"));
            } else {
                ok(delete(artist, API + "/packs/" + pack + "/submission"));
            }
            assertThat(designs(fan).get("packs")).isEmpty();
        }
        assertThat(fan.get(API + "/gallery?q=" + artist.name).body()).isEmpty();
        settings.set("feature.graphicGallery", false);
        assertThat(fan.get(API + "/gallery").status()).isEqualTo(409);
        assertThat(submit(artist, pack).status()).isEqualTo(409);
    }

    /** Meldungen über Teammitglieder sehen und bearbeiten nur höhere Ränge, der Gemeldete selbst erst recht nicht. */
    @Test
    void reportsAboutTheTeamStayWithHigherRanks() throws Exception {
        List<Client> alliance = alliance(2);
        Client artist = alliance.get(0);
        filled(artist);
        ok(alliance.get(1).post(API + "/reports", Map.of("userId", artist.id, "reason", "Geheimer Grund")));
        users.setRole(artist.id, Role.MODERATOR);
        login(artist);
        enrol(artist);
        Client colleague = admin(Role.MODERATOR);
        String image = artist.get(API).body().get("images").get(0).get("id").asText();
        for (Client client : List.of(artist, colleague)) {
            assertThat(client.get(TEAM).body().get("reports").toString()).doesNotContain("Geheimer Grund");
            assertThat(delete(client, TEAM + "/reports?user=" + artist.id).status()).isIn(403, 409);
            assertThat(client.post(TEAM + "/images/" + image + "/delete", Map.of("reason", "Test")).status()).isIn(403, 409);
        }
        Client above = admin(Role.ADMIN);
        assertThat(above.get(TEAM).body().get("reports").toString()).contains("Geheimer Grund");
        ok(delete(above, TEAM + "/reports?user=" + artist.id));
    }

    @Test
    void theTeamHandlesReportsImagesAndBlocks() throws Exception {
        Client admin = admin(Role.MODERATOR);
        List<Client> alliance = alliance(2);
        Client artist = alliance.get(0);
        long pack = filled(artist);
        ok(choose(artist, pack));
        Map<String, Object> report = Map.of("userId", artist.id, "reason", "Unpassendes Bild");
        assertThat(player().post(API + "/reports", report).status()).as("nicht im Verbund").isNotEqualTo(204);
        ok(alliance.get(1).post(API + "/reports", report));
        assertThat(admin.get(TEAM).body().get("reports").toString()).contains("Unpassendes Bild");

        JsonNode images = admin.get(TEAM + "/images?user=" + artist.id).body();
        assertThat(images).hasSize(1);
        String image = images.get(0).get("id").asText();
        ok(admin.post(TEAM + "/images/" + image + "/delete", Map.of("reason", "Verstoß")));
        assertThat(download(artist, image).statusCode()).isEqualTo(404);
        assertThat(artist.get(API).body().get("packs").get(0).get("content").get("vehicles")).isEmpty();
        ok(delete(admin, TEAM + "/reports?user=" + artist.id));
        assertThat(delete(admin, TEAM + "/reports?user=" + artist.id).status()).isEqualTo(404);

        ok(put(admin, TEAM + "/players/" + artist.id + "/block", Map.of("blocked", true, "reason", "Mehrfach")));
        assertThat(upload(artist, "ICON", image(50, 50, true, "png")).status()).isEqualTo(403);
        assertThat(save(artist, pack, Map.of()).status()).isEqualTo(403);
        ok(put(admin, TEAM + "/players/" + artist.id + "/block", Map.of("blocked", false, "reason", "Geklärt")));
        ok(upload(artist, "ICON", image(50, 50, true, "png")));
        assertThat(audit(admin(Role.OWNER), "player", artist.id).toString()).contains("Bild eines Spielers gelöscht", "Gestalten gesperrt");
        assertThat(artist.get(TEAM).status()).isEqualTo(404);
    }

    /** Neues meldet sich einmal je Fall und nur bei denen, die darüber entscheiden dürfen. */
    @Test
    void theTeamHearsWhatIsNewInTheModeration() throws Exception {
        String path = ADMIN + "/moderation/waiting";
        Client moderator = admin(Role.MODERATOR);
        Client above = admin(Role.ADMIN);
        List<Client> alliance = alliance(3);
        Client artist = alliance.get(0);
        JsonNode start = moderator.get(path).body();
        assertThat(start.get("fresh")).isEmpty();
        String after = path + "?after=" + start.get("latest").asLong();

        long pack = filled(artist);
        ok(submit(artist, pack));
        JsonNode now = moderator.get(after).body();
        assertThat(now.get("fresh")).singleElement().satisfies(f -> assertThat(f.get("text").asText())
                .startsWith("Neues Grafikpack zur Freigabe").endsWith(" von " + artist.name));
        assertThat(now.get("open").asLong()).isEqualTo(start.get("open").asLong() + 1);
        after = path + "?after=" + now.get("latest").asLong();
        assertThat(moderator.get(after).body().get("fresh")).isEmpty();

        for (Client reporter : alliance.subList(1, 3)) {
            ok(reporter.post(API + "/reports", Map.of("userId", artist.id, "reason", "Unpassend")));
        }
        assertThat(moderator.get(after).body().get("fresh")).singleElement()
                .satisfies(f -> assertThat(f.get("text").asText()).isEqualTo("Gestaltung gemeldet: " + artist.name));

        ok(player().post("/api/v1/players/" + moderator.id + "/report", Map.of("reason", "Vertraulich")));
        assertThat(moderator.get(after).body().get("fresh")).hasSize(1);
        assertThat(above.get(after).body().get("fresh").toString()).contains("Profil gemeldet: " + moderator.name).doesNotContain("Vertraulich");
        assertThat(artist.get(path).status()).isEqualTo(404);
        ok(delete(above, TEAM + "/reports?user=" + artist.id));
        ok(delete(artist, API + "/packs/" + pack + "/submission"));
    }

    @Test
    void sharedPicturesCanBeFoundAndCopied() throws Exception {
        Client artist = settled();
        Client other = settled();
        Client moderator = admin(Role.MODERATOR);
        String image = uploaded(artist, "ICON");
        String tag = "Wappen" + artist.id;
        String find = API + "/search?kind=ICON&q=leipzig%20" + tag;
        assertThat(other.get(find).body()).as("nicht freigegeben").isEmpty();
        assertThat(other.post(API + "/search/" + image + "/copy", null).status()).isEqualTo(404);
        assertThat(other.post(API + "/images/" + image + "/share", Map.of("rights", true)).status()).as("fremdes Bild").isEqualTo(409);

        ok(artist.post(API + "/images/" + image + "/share", Map.of("rights", true, "name", tag + " Leipzig")));
        assertThat(other.get(find).body()).as("noch nicht geprüft").isEmpty();
        assertThat(moderator.get(TEAM).body().get("images").toString()).contains(image);
        ok(moderator.post(TEAM + "/images/" + image + "/approve", null));
        assertThat(other.get(find).body()).singleElement().satisfies(f -> assertThat(f.get("author").asText()).isEqualTo(artist.name));
        assertThat(other.get(find + "%20Dresden").body()).as("jedes Wort zählt").isEmpty();
        assertThat(other.get(API + "/search?kind=BANNER&q=" + tag).body()).isEmpty();

        Response taken = other.post(API + "/search/" + image + "/copy", null);
        ok(taken);
        String copy = taken.body().get("id").asText();
        assertThat(copy).isNotEqualTo(image);
        assertThat(other.post(API + "/search/" + image + "/copy", null).body().get("id").asText()).as("nur eine Kopie").isEqualTo(copy);
        assertThat(other.post(API + "/images/" + copy + "/share", Map.of("rights", true)).status()).as("Kopien bleiben privat").isEqualTo(409);
        assertThat(other.get(find).body()).hasSize(1);

        ok(delete(artist, API + "/images/" + image + "/share"));
        assertThat(other.get(find).body()).isEmpty();
        assertThat(value("SELECT count(*) FROM graphic_images WHERE user_id = :id", other.id, Long.class)).as("Übernommenes bleibt").isEqualTo(1);

        ok(moderator.post(TEAM + "/images/" + image + "/delete", Map.of("reason", "Echtes Logo")));
        assertThat(value("SELECT count(*) FROM graphic_images WHERE user_id = :id", other.id, Long.class)).as("Kopien verschwinden mit").isZero();
    }

    @Test
    void copiesStayCopiesWhenTheOriginalIsGone() throws Exception {
        Client artist = settled();
        Client other = settled();
        Client third = settled();
        Client moderator = admin(Role.MODERATOR);
        String image = uploaded(artist, "ICON");
        ok(artist.post(API + "/images/" + image + "/share", Map.of("rights", true)));
        ok(moderator.post(TEAM + "/images/" + image + "/approve", null));
        String copy = other.post(API + "/search/" + image + "/copy", null).body().get("id").asText();
        ok(third.post(API + "/search/" + image + "/copy", null));
        ok(delete(artist, API + "/images/" + image));
        assertThat(other.post(API + "/images/" + copy + "/share", Map.of("rights", true)).status()).isEqualTo(409);
        ok(moderator.post(TEAM + "/images/" + copy + "/delete", Map.of("reason", "Echtes Logo")));
        assertThat(value("SELECT count(*) FROM graphic_images WHERE user_id = :id", third.id, Long.class)).as("auch andere Kopien").isZero();
    }

    @Test
    void picturesOfPublishedPacksAreFoundByTheNameOfThePack() throws Exception {
        Client artist = settled();
        Client moderator = admin(Role.MODERATOR);
        long pack = filled(artist);
        db.sql("UPDATE graphic_packs SET name = :name WHERE id = :id").param("name", "Kreis" + artist.id).param("id", pack).update();
        String find = API + "/search?kind=VEHICLE&q=kreis" + artist.id;
        ok(submit(artist, pack));
        assertThat(artist.get(find).body()).isEmpty();
        ok(moderator.post(TEAM + "/packs/" + submission(pack) + "/approve", null));
        assertThat(artist.get(find).body()).hasSize(1);
        String image = artist.get(find).body().get(0).get("id").asText();
        ok(moderator.post(TEAM + "/images/" + image + "/reject", Map.of("reason", "Nicht für alle")));
        assertThat(artist.get(find).body()).as("bleibt trotz Pack draußen").isEmpty();
        ok(artist.post(API + "/images/" + image + "/share", Map.of("rights", true)));
        ok(delete(artist, API + "/images/" + image + "/share"));
        assertThat(artist.get(find).body()).as("zurückgezogen").isEmpty();
        settings.set("feature.imageSearch", false);
        try {
            assertThat(artist.get(find).status()).isEqualTo(409);
        } finally {
            settings.set("feature.imageSearch", true);
        }
    }

    @Test
    void moderatorsDoNotApproveTheirOwnPacks() throws Exception {
        Client admin = admin(Role.MODERATOR);
        long pack = filled(admin);
        ok(submit(admin, pack));
        assertThat(admin.post(TEAM + "/packs/" + submission(pack) + "/approve", null).status()).isEqualTo(409);
        ok(admin(Role.OWNER).post(TEAM + "/packs/" + submission(pack) + "/approve", null));
    }

    @Test
    void deletingAnAuthorTakesTheirPacksEverywhere() throws Exception {
        Client owner = admin(Role.OWNER);
        Client artist = player();
        Client fan = settled();
        long entry = approved(owner, artist, filled(artist));
        ok(fan.post(API + "/gallery/" + entry + "/adoption", null));
        ok(choose(fan, entry));
        ok(delete(owner, ADMIN + "/players/" + artist.id));
        assertThat(designs(fan).get("players")).isEmpty();
        assertThat(value("SELECT count(*) FROM graphic_images WHERE user_id = :id", artist.id, Long.class)).isZero();
    }

    @Test
    void picturesCanBeAdjustedAndLightsHaveTheirOccasion() throws Exception {
        Client player = player();
        long pack = pack(player);
        String image = uploaded(player, "VEHICLE");
        Map<String, Object> plain = picture(image, List.of(with(light(), "when", "BRAKE"), light()));
        Map<String, Object> tune = Map.of("stretch", 1.2, "turn", -90, "bright", 1.1, "contrast", 1, "saturation", 0, "hue", 30);
        ok(save(player, pack, Map.of("vehicles", Map.of("lf-20", Map.of("top", with(plain, "tune", tune), "side",
                with(plain, "tune", Map.of("stretch", 1, "turn", 0, "bright", 1, "contrast", 1, "saturation", 1, "hue", 0)))))));
        JsonNode saved = player.get(API).body().at("/packs/0/content/vehicles/lf-20");
        assertThat(saved.at("/top/tune/turn").asDouble()).isEqualTo(-90);
        assertThat(saved.at("/top/lights/0/when").asText()).isEqualTo("BRAKE");
        assertThat(saved.at("/top/lights/1").has("when")).as("nur mit Blaulicht").isFalse();
        assertThat(saved.get("side").has("tune")).as("unverändert").isFalse();
        for (Map<String, Object> bad : List.<Map<String, Object>>of(with(tune, "stretch", 3), with(tune, "turn", 181), with(tune, "bright", 0), with(tune, "hue", -200))) {
            assertThat(save(player, pack, Map.of("vehicles", Map.of("lf-20", Map.of("top", with(plain, "tune", bad))))).status()).as("%s", bad).isEqualTo(400);
        }
    }

    @Test
    void testDrivesGoThereAndBack() {
        Client player = player();
        String url = API + "/drive?lat=52.52&lon=13.4&vehicle=";
        Response response = player.get(url + "lf-20");
        ok(response);
        JsonNode points = response.body().get("points");
        assertThat(points.get(0)).isEqualTo(points.get(points.size() - 1));
        assertThat(response.body().get("timeMs").asLong()).isPositive();
        ok(player.get(url + "rth"));
        assertThat(player.get(url + "gibt-es-nicht").status()).isEqualTo(400);
        assertThat(player.get(API + "/drive?lat=10&lon=13&vehicle=lf-20").status()).isEqualTo(400);
        routing.routes = (from, to) -> java.util.Optional.empty();
        assertThat(player.get(url + "lf-20").status()).isEqualTo(404);
    }

    /** Hubschrauber: Rotoren und Bildfolge bleiben erhalten, ein gelöschtes Bild fällt nur aus der Bewegung. */
    @Test
    void helicoptersMoveInFlight() throws Exception {
        Client player = player();
        long pack = pack(player);
        String body = uploaded(player, "VEHICLE");
        String second = uploaded(player, "VEHICLE");
        Map<String, Object> rotor = Map.of("x", 0.5, "y", 0.25, "size", 1.6, "blades", 4, "color", "#1b1b1d", "turnMs", 500, "flat", false);
        Map<String, Object> own = new HashMap<>(rotor);
        own.put("image", second);
        ok(save(player, pack, flight(body, Map.of("rotors", List.of(rotor, own), "frames", List.of(second), "frameMs", 120))));
        JsonNode motion = motion(pack);
        assertThat(motion.get("rotors")).hasSize(2);
        assertThat(motion.get("frames").get(0).asText()).isEqualTo(second);

        for (Map<String, Object> bad : List.<Map<String, Object>>of(
                Map.of("rotors", List.of(with(rotor, "turnMs", 5)), "frames", List.of(), "frameMs", 120),
                Map.of("rotors", List.of(with(rotor, "color", "red")), "frames", List.of(), "frameMs", 120),
                Map.of("rotors", List.of(with(rotor, "image", UUID.randomUUID().toString())), "frames", List.of(), "frameMs", 120),
                Map.of("rotors", List.of(), "frames", List.of(second), "frameMs", 1),
                Map.of("rotors", Collections.nCopies(5, rotor), "frames", List.of(), "frameMs", 120),
                Map.of("rotors", List.of(), "frames", Collections.nCopies(9, second), "frameMs", 120))) {
            assertThat(save(player, pack, flight(body, bad)).status()).as("%s", bad).isEqualTo(400);
        }

        assertThat(player.send("DELETE", "/api/v1/graphics/images/" + second, null, true).status()).isEqualTo(409);
        ok(admin(Role.MODERATOR).post(TEAM + "/images/" + second + "/delete", Map.of("reason", "Beschwerde")));
        assertThat(motion(pack).get("rotors")).hasSize(1);
        assertThat(motion(pack).path("frames")).isEmpty();
        ok(save(player, pack, flight(body, Map.of("rotors", List.of(), "frames", List.of(), "frameMs", 120))));
        assertThat(motion(pack)).isNull();
    }

    private static Map<String, Object> with(Map<String, Object> source, String key, Object value) {
        Map<String, Object> result = new HashMap<>(source);
        result.put(key, value);
        return result;
    }

    private static Map<String, Object> flight(String image, Map<String, Object> motion) {
        return Map.of("vehicles", Map.of("rth", Map.of("top", with(picture(image, List.of()), "motion", motion))));
    }

    private JsonNode motion(long pack) throws IOException {
        return new com.fasterxml.jackson.databind.ObjectMapper().readTree(value("SELECT content_json::text FROM graphic_packs WHERE id = :id", pack, String.class))
                .at("/vehicles/rth/top").get("motion");
    }
}
