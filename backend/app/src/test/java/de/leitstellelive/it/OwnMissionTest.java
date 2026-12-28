package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.routing.RoutingClient.SnappedPoint;
import de.leitstellelive.users.Role;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;

/** Einsätze, die Spieler selbst bauen. */
class OwnMissionTest extends AdminFixtures {

    private static final String API = "/api/v1/own-missions";
    private static final String TEAM = ADMIN + "/moderation/own-missions";

    @Autowired
    Catalog catalog;

    @BeforeEach
    void everyRoadHasAName() {
        routing.snaps = p -> Optional.of(new SnappedPoint(p.lat(), p.lon(), "Teststraße", 5));
    }

    private ObjectNode draft(String keyword) {
        return mapper.valueToTree(Map.of("keyword", keyword, "org", "fire", "description", "Auf einem Hof brennt ein Stapel alter Reifen, Rauch zieht über die Straße.",
                "requirements", List.of(Map.of("type", "vehicle", "role", "LF", "count", 1), Map.of("type", "capability", "key", "water", "label", "Unsinn", "amount", 500)),
                "durationSeconds", 300, "credits", 999_999, "major", true, "season", "winter", "unlock", Map.of("buildings", Map.of("feuerwache", 1)), "locationTypes", List.of("ADDRESS")));
    }

    private long build(Client player, ObjectNode data) {
        Response made = player.post(API, Map.of("data", data));
        ok(made);
        return made.body().get("id").asLong();
    }

    private JsonNode own(Client player, long id) {
        for (JsonNode m : player.get(API).body().get("missions")) {
            if (m.get("id").asLong() == id) {
                return m;
            }
        }
        throw new AssertionError("Einsatz fehlt");
    }

    private JsonNode pending(Client admin, String keyword) {
        for (JsonNode m : admin.get(TEAM).body().get("pending")) {
            if (m.get("data").get("keyword").asText().equals(keyword)) {
                return m;
            }
        }
        return null;
    }

    private long publish(Client author, Client admin, String keyword, boolean consent) {
        long id = build(author, draft(keyword));
        ok(author.post(API + "/" + id + "/submission", Map.of("consent", consent)));
        JsonNode entry = pending(admin, keyword);
        ok(admin.post(TEAM + "/" + entry.get("id").asLong() + "/approve", Map.of("base", entry.get("updatedAt").asText())));
        return id;
    }

    private long inGallery(Client viewer, String keyword) {
        JsonNode found = viewer.get(API + "/gallery?q=" + keyword.replace(" ", "%20")).body();
        return found.isEmpty() ? 0 : found.get(0).get("id").asLong();
    }

    private String shownAt(Client viewer, long id) {
        for (JsonNode m : viewer.get(TEAM + "/published").body().get("missions")) {
            if (m.get("id").asLong() == id) {
                return m.get("updatedAt").asText();
            }
        }
        throw new AssertionError("Einsatz fehlt in der Galerie");
    }

    private boolean arises(Client player, String keyword) {
        List<?> possible = ReflectionTestUtils.invokeMethod(ReflectionTestUtils.getField(this, "ownTemplates"), "of", player.id);
        return possible.toString().contains(keyword);
    }

    @Autowired
    @org.springframework.beans.factory.annotation.Qualifier("ownTemplates")
    Object ownTemplates;

    @Test
    void theServerDecidesWhatADraftMayContain() {
        Client player = rich();
        long id = build(player, draft("Reifenbrand Entwurf"));
        JsonNode data = own(player, id).get("data");
        assertThat(own(player, id).hasNonNull("problem")).as("%s", own(player, id)).isFalse();
        assertThat(data.get("key").asText()).isEqualTo("spieler-" + id);
        assertThat(data.get("credits").asLong()).isBetween(500L, 3000L);
        assertThat(data.has("major") || data.has("season")).isFalse();
        assertThat(data.get("requirements").get(1).get("label").asText()).isEqualTo("Liter Löschwasser");

        // Unfertiges lässt sich speichern, aber weder einreichen noch ausprobieren.
        ObjectNode half = draft("Halb fertig");
        half.remove("description");
        String base = own(player, id).get("updatedAt").asText();
        ok(put(player, API + "/" + id, Map.of("data", half, "base", base)));
        assertThat(own(player, id).get("problem").asText()).contains("Beschreibe die Lage");
        assertThat(player.post(API + "/" + id + "/submission", Map.of("consent", false)).status()).isEqualTo(409);
        assertThat(put(player, API + "/" + id, Map.of("data", half, "base", base)).status()).as("alter Stand").isEqualTo(409);

        ObjectNode broken = draft("Unsinnige Teile");
        broken.putArray("requirements").addObject().put("type", "vehicle").put("role", "gibtsnicht").put("count", 1);
        ok(put(player, API + "/" + id, Map.of("data", broken)));
        assertThat(own(player, id).get("problem").asText()).doesNotContain("spieler-").isNotBlank();
        // Auch völlig falsche Formen dürfen den Server nicht aus dem Tritt bringen.
        ObjectNode odd = mapper.valueToTree(Map.of("keyword", List.of(1), "requirements", "x", "unlock", 3, "reinforcements", List.of(1, Map.of("requirements", 5)), "patients", "ja",
                "call", List.of(), "escalations", Map.of("a", 1), "locationTypes", "ADDRESS"));
        ok(put(player, API + "/" + id, Map.of("data", odd)));
        assertThat(own(player, id).hasNonNull("problem")).isTrue();
        ok(player.get(API + "/choices"));
        assertThat(put(rich(), API + "/" + id, Map.of("data", half)).status()).isEqualTo(404);
    }

    private String problemOf(Client player, ObjectNode data) {
        return own(player, build(player, data)).path("problem").asText();
    }

    @Test
    void hugeNumbersAndPaddedDemandsDoNotPay() {
        Client player = rich();
        ObjectNode huge = draft("Zu lange Versorgung");
        // Passt abgeschnitten in ein int und sähe dann wie 60 aus.
        huge.putObject("patients").put("min", 1).put("max", 2).put("probability", 1).put("doctorProbability", 0).put("transportProbability", 1)
                .put("treatmentSeconds", 4_294_967_356L).putArray("departments").add("Chirurgie");
        assertThat(problemOf(player, huge)).contains("zu groß");

        ObjectNode twice = draft("Doppelter Bedarf");
        twice.withArray("requirements").addObject().put("type", "vehicle").put("role", "LF").put("count", 1);
        assertThat(problemOf(player, twice)).contains("doppelt");
        ObjectNode pump = draft("Kaum Pumpe");
        pump.withArray("requirements").addObject().put("type", "capability").put("key", "pump").put("amount", 1);
        assertThat(problemOf(player, pump)).contains("Pumpenleistung");

        // Ein HLF ist Löschfahrzeug und Rüstwagen zugleich, eine Drehleiter braucht ein eigenes Fahrzeug.
        ObjectNode same = draft("Eins für beides");
        same.withArray("requirements").addObject().put("type", "vehicle").put("role", "RW").put("count", 1);
        ObjectNode apart = draft("Zwei Fahrzeuge");
        apart.withArray("requirements").addObject().put("type", "vehicle").put("role", "DLK").put("count", 1);
        long one = own(player, build(player, draft("Nur eins"))).get("data").get("credits").asLong();
        assertThat(own(player, build(player, same)).get("data").get("credits").asLong()).isEqualTo(one);
        assertThat(own(player, build(player, apart)).get("data").get("credits").asLong()).isGreaterThan(one);
    }

    private JsonNode pay(Client player, ObjectNode data) {
        Response response = player.post(API + "/pay", Map.of("data", data));
        ok(response);
        return response.body();
    }

    @Test
    void theGameSetsThePayFromTheDemands() {
        Client player = rich();
        ObjectNode plain = draft("Vergütung");
        long base = pay(player, plain).get("credits").asLong();
        assertThat(base).as("wie nach dem Speichern, der mitgeschickte Wert zählt nicht")
                .isEqualTo(own(player, build(player, plain)).get("data").get("credits").asLong()).isLessThan(999_999);

        ObjectNode water = draft("Viel Wasser");
        ((ObjectNode) water.get("requirements").get(1)).put("amount", 60_000);
        assertThat(pay(player, water).get("credits").asLong()).as("so viel Wasser braucht mehrere Fahrzeuge").isGreaterThan(base);

        ObjectNode one = draft("Ein Verletzter");
        one.putObject("patients").put("max", 1);
        ObjectNode five = draft("Fünf Verletzte");
        five.putObject("patients").put("max", 5);
        long hurt = pay(player, one).get("credits").asLong();
        assertThat(hurt).isGreaterThan(base);
        assertThat(pay(player, five).get("credits").asLong()).isGreaterThan(hurt);

        ObjectNode more = draft("Mit Nachforderung");
        more.putArray("reinforcements").addObject().put("credits", 500_000).set("requirements", plain.get("requirements"));
        JsonNode result = pay(player, more);
        assertThat(result.get("reinforcements").get(0).asLong()).isBetween(50L, 5000L);
        assertThat(result.get("parts").get(0).get("label").asText()).isEqualTo("1 Fahrzeug");
        ok(player.post(API + "/pay", Map.of("data", Map.of())));

        ObjectNode rare = draft("Fast nie ein Verletzter");
        rare.putObject("patients").put("min", 0).put("max", 10).put("probability", 0.01);
        assertThat(pay(player, rare).get("credits").asLong()).as("seltene Verletzte bringen kaum etwas").isLessThanOrEqualTo(base + 50);

        ObjectNode huge = draft("Zu viel");
        for (int i = 0; i < 500; i++) {
            huge.withArray("requirements").addObject().put("type", "vehicle").put("role", "R" + i).put("count", 1);
        }
        assertThat(player.post(API + "/pay", Map.of("data", huge)).status()).isEqualTo(400);
        assertThat(player.post(API, Map.of("data", huge)).status()).isEqualTo(400);
    }

    @Test
    void submittingCountsThePayAgainAndTheTeamSeesTheOldOne() {
        Client player = rich();
        long id = build(player, draft("Neu gerechnet"));
        long right = own(player, id).get("data").get("credits").asLong();
        db.sql("UPDATE own_missions SET data_json = jsonb_set(data_json, '{credits}', '90000') WHERE id = :id").param("id", id).update();
        ok(player.post(API + "/" + id + "/submission", Map.of("consent", false)));
        assertThat(own(player, id).get("data").get("credits").asLong()).isEqualTo(right);

        db.sql("UPDATE own_missions SET state = 'APPROVED', data_json = jsonb_set(data_json, '{credits}', '350') WHERE origin_id = :id").param("id", id).update();
        assertThat(own(player, id).get("credits").asLong()).as("was in der Galerie gilt").isEqualTo(350);
        ok(player.post(API + "/" + id + "/submission", Map.of("consent", false)));
        JsonNode pending = admin(Role.ADMIN).get("/api/v1/admin/moderation/own-missions").body().get("pending");
        assertThat(pending).anySatisfy(m -> {
            assertThat(m.get("data").get("keyword").asText()).isEqualTo("Neu gerechnet");
            assertThat(m.get("credits").asLong()).isEqualTo(350);
            assertThat(m.get("data").get("credits").asLong()).isEqualTo(right);
        });
    }

    @Test
    void aTrialRunsWithoutCredits() {
        Client player = rich();
        long id = build(player, draft("Reifenbrand Probe"));
        long station = building(player, "feuerwache", "Probe-Wache");
        assertThat(player.post(API + "/" + id + "/trial", Map.of("buildingId", station, "call", false)).body().toString()).contains("fehlt dir noch");
        long car = bought(player, station, "lf-20");
        Response started = player.post(API + "/" + id + "/trial", Map.of("buildingId", station, "call", false));
        ok(started);
        long mission = started.body().get("id").asLong();
        assertThat(db.sql("SELECT special || ' ' || keyword FROM missions WHERE id = :id").param("id", mission).query(String.class).single()).isEqualTo("TEST Reifenbrand Probe");
        long before = player.get(API).body().get("trialsLeft").asLong();
        assertThat(before).isEqualTo(started.body().get("overview").get("trialsLeft").asLong());
        player.post("/api/v1/alliances", Map.of("name", allianceName(), "tag", tag(), "description", "Test"));
        assertThat(player.post("/api/v1/missions/" + mission + "/share", null).body().toString()).contains("Probeläufe");
        player.alarm(mission, car);
        ok(delete(player, "/api/v1/operations/" + mission));
        settings.set("ownMissions.testsPerDay", 1);
        assertThat(player.post(API + "/" + id + "/trial", Map.of("buildingId", station, "call", false)).status()).isEqualTo(409);
        settings.set("ownMissions.testsPerDay", 10);
    }

    @Test
    void aTrialCanComeInAsACall() {
        Client player = rich();
        ObjectNode data = draft("Reifenbrand Anruf");
        data.putObject("call").put("opening", "Hier brennt es!").put("caller", "Eine Nachbarin").put("what", "Alte Reifen brennen.").put("count", "Niemand.");
        long id = build(player, data);
        long station = building(player, "feuerwache", "Anruf-Wache");
        bought(player, station, "lf-20");
        ok(player.post(API + "/" + id + "/trial", Map.of("buildingId", station, "call", true)));
        assertThat(db.sql("SELECT call_json::text FROM missions WHERE user_id = :id AND special = 'TEST'").param("id", player.id).query(String.class).single())
                .contains("Hier brennt es!", "spieler-" + id);
    }

    @Test
    void theTeamDecidesWhatOthersSee() {
        Client author = rich();
        Client fan = rich();
        Client admin = admin(Role.MODERATOR);
        long id = build(author, draft("Galeriebrand"));
        ok(author.post(API + "/" + id + "/submission", Map.of("consent", false)));
        assertThat(inGallery(fan, "Galeriebrand")).isZero();
        assertThat(arises(author, "Galeriebrand")).isFalse();
        JsonNode entry = pending(admin, "Galeriebrand");
        assertThat(author.post(TEAM + "/" + entry.get("id").asLong() + "/approve", Map.of("base", entry.get("updatedAt").asText())).status()).isIn(403, 404);
        ok(admin.post(TEAM + "/" + entry.get("id").asLong() + "/reject", Map.of("reason", "Mehr Details bitte")));
        assertThat(own(author, id).get("reason").asText()).isEqualTo("Mehr Details bitte");

        ok(author.post(API + "/" + id + "/submission", Map.of("consent", false)));
        entry = pending(admin, "Galeriebrand");
        ObjectNode better = entry.get("data").deepCopy();
        better.put("credits", 1234);
        assertThat(admin.post(TEAM + "/" + entry.get("id").asLong() + "/approve", Map.of("base", "2020-01-01T00:00:00Z")).status()).isEqualTo(404);
        ok(admin.post(TEAM + "/" + entry.get("id").asLong() + "/approve", Map.of("base", entry.get("updatedAt").asText(), "data", better)));
        long shown = inGallery(fan, "Galeriebrand");
        assertThat(fan.get(API + "/gallery?q=Galeriebrand").body().get(0).get("data").get("credits").asLong()).isEqualTo(1234);
        assertThat(arises(author, "Galeriebrand")).isTrue();
        assertThat(arises(fan, "Galeriebrand")).isFalse();
        assertThat(author.post(API + "/gallery/" + shown + "/adoption", null).status()).isEqualTo(409);
        ok(fan.post(API + "/gallery/" + shown + "/adoption", null));
        assertThat(arises(fan, "Galeriebrand")).isTrue();
        settings.set("feature.ownMissions", false);
        assertThat(arises(fan, "Galeriebrand")).isFalse();
        assertThat(fan.get(API).status()).isEqualTo(409);
        settings.set("feature.ownMissions", true);

        // Eine neue Fassung behält alle, die den Einsatz übernommen haben.
        ok(put(author, API + "/" + id, Map.of("data", draft("Galeriebrand Neu"))));
        ok(author.post(API + "/" + id + "/submission", Map.of("consent", false)));
        assertThat(arises(fan, "Galeriebrand Neu")).isFalse();
        entry = pending(admin, "Galeriebrand Neu");
        assertThat(entry.get("update").asBoolean()).isTrue();
        ok(admin.post(TEAM + "/" + entry.get("id").asLong() + "/approve", Map.of("base", entry.get("updatedAt").asText())));
        assertThat(inGallery(fan, "Galeriebrand Neu")).isEqualTo(shown);
        assertThat(arises(fan, "Galeriebrand Neu")).isTrue();

        // Wer von einem alten Stand aus ändert, überschreibt nichts Neueres.
        String at = shownAt(admin, shown);
        ok(put(admin, TEAM + "/" + shown, Map.of("base", at, "data", draft("Galeriebrand Neu"))));
        assertThat(put(admin, TEAM + "/" + shown, Map.of("base", at, "data", draft("Galeriebrand Alt"))).status()).isEqualTo(409);

        ok(fan.post(API + "/gallery/" + shown + "/report", Map.of("reason", "Abgeschrieben")));
        assertThat(admin.get(TEAM).body().get("reports").toString()).contains("Abgeschrieben", "Galeriebrand Neu");
        ok(delete(admin, TEAM + "/" + shown + "/reports"));
        ok(admin.post(TEAM + "/" + shown + "/remove", Map.of("reason", "Abgeschrieben")));
        assertThat(arises(fan, "Galeriebrand Neu")).isFalse();
        assertThat(own(author, id).get("published").asBoolean()).isFalse();

        ok(put(admin, TEAM + "/players/" + author.id + "/block", Map.of("blocked", true, "reason", "Immer wieder")));
        assertThat(author.post(API, Map.of("data", draft("Noch einer"))).status()).isEqualTo(403);
        assertThat(author.get(API).body().get("blocked").asBoolean()).isTrue();
    }

    @Test
    void withConsentAMissionComesIntoTheGame() {
        Client author = rich();
        Client admin = admin(Role.ADMIN);
        long id = publish(author, admin, "Gemeinschaftsbrand", false);
        long shown = inGallery(admin, "Gemeinschaftsbrand");
        assertThat(admin.post(TEAM + "/" + shown + "/game", Map.of("base", shownAt(admin, shown))).status()).isEqualTo(409);
        ok(admin.post(TEAM + "/" + shown + "/consent", null));
        assertThat(own(author, id).get("asked").asBoolean()).isTrue();
        assertThat(admin.post(TEAM + "/" + shown + "/consent", null).status()).isEqualTo(409);
        ok(put(author, API + "/" + id + "/consent", Map.of("consent", true)));

        long before = credits(author);
        ok(admin.post(TEAM + "/" + shown + "/game", Map.of("base", shownAt(admin, shown))));
        assertThat(credits(author)).isEqualTo(before + settings.getLong("ownMissions.reward"));
        eventually().until(() -> catalog.missionTemplate("spieler-" + id).isPresent());
        assertThat(own(author, id).get("inGame").asBoolean()).isTrue();
        // Jetzt kommt er aus dem gemeinsamen Vorrat und nicht doppelt.
        assertThat(arises(author, "Gemeinschaftsbrand")).isFalse();
        ok(admin.post(TEAM + "/" + shown + "/game", Map.of("base", shownAt(admin, shown))));
        assertThat(credits(author)).as("Belohnung nur einmal").isEqualTo(before + settings.getLong("ownMissions.reward"));
        // Löscht der Spieler seinen Einsatz, bleibt er im Spiel.
        ok(delete(author, API + "/" + id));
        assertThat(catalog.missionTemplate("spieler-" + id)).isPresent();
        db.sql("UPDATE mission_templates SET active = false WHERE key = :key").param("key", "spieler-" + id).update();
        catalog.reload();
    }
}
