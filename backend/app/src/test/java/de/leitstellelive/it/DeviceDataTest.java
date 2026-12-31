package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.devices.DeviceData;
import de.leitstellelive.users.Role;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.ReflectionTestUtils;

/** Technische Daten der Geräte gibt es nur mit Zustimmung. */
class DeviceDataTest extends AdminFixtures {

    private static final String PATH = "/api/v1/me/device-data";

    @Autowired
    private DeviceData devices;

    @BeforeEach
    void open() {
        settings.set("feature.deviceData", true);
        settings.set("legal.privacyOpen", true);
    }

    @AfterEach
    void close() {
        settings.set("feature.deviceData", true);
        settings.set("legal.privacyOpen", false);
    }

    private static Map<String, Object> device(String gpu, Integer fps) {
        Map<String, Object> device = new HashMap<>(Map.of("kind", "COMPUTER", "system", "Windows", "browser", "Chrome 143", "cores", 8, "memoryGb", 8, "width", 1920, "height", 1080, "ratio", 1.25, "quality", "high"));
        device.put("gpu", gpu);
        device.put("fps", fps);
        return device;
    }

    private Response report(Client player, UUID id, Map<String, Object> device) {
        return player.send("PUT", PATH + "/" + id, device, true);
    }

    private Response answer(Client player, boolean allowed) {
        return player.send("PUT", PATH, Map.of("allowed", allowed, "personal", true), true);
    }

    private boolean asks(Client player) {
        return player.send("POST", PATH + "/question", null, true).body().get("ask").asBoolean();
    }

    private int stored(Client player) {
        return value("SELECT count(*) FROM device_reports WHERE user_id = :id", player.id, Integer.class);
    }

    @Test
    void nothingIsStoredWithoutConsentAndRevokingDeletesIt() {
        Client player = player();
        UUID id = UUID.randomUUID();
        assertThat(report(player, id, device("Testkarte", 60)).status()).as("ohne Antwort").isEqualTo(409);
        ok(answer(player, false));
        assertThat(report(player, id, device("Testkarte", 60)).status()).as("abgelehnt").isEqualTo(409);
        assertThat(stored(player)).isZero();

        ok(answer(player, true));
        ok(report(player, id, device("Testkarte", 60)));
        ok(report(player, id, device("Andere Karte", null)));
        JsonNode state = player.get(PATH).body();
        assertThat(state.get("allowed").asBoolean()).isTrue();
        assertThat(state.get("devices")).hasSize(1);
        assertThat(state.at("/devices/0/device/gpu").asText()).isEqualTo("Andere Karte");
        assertThat(state.at("/devices/0/device/fps").asInt()).as("die letzte Messung bleibt").isEqualTo(60);
        assertThat(player().get(PATH).body().get("devices")).as("andere sehen nichts davon").isEmpty();

        settings.set("feature.deviceData", false);
        assertThat(report(player, id, device("Testkarte", 60)).status()).as("abgeschaltet").isEqualTo(409);
        assertThat(answer(player, false).body().get("devices")).as("zurücknehmen geht immer").isEmpty();
        assertThat(stored(player)).isZero();
        assertThat(answer(player, true).status()).isEqualTo(409);
    }

    @Test
    void theQuestionComesOnceAndLaterOnlyWithoutAnAnswer() {
        Client player = player();
        assertThat(asks(player)).isTrue();
        assertThat(asks(player)).isFalse();
        db.sql("UPDATE device_consents SET asked_at = now() - interval '15 days' WHERE user_id = :id").param("id", player.id).update();
        assertThat(asks(player)).as("ohne Antwort später noch einmal").isTrue();
        ok(answer(player, false));
        db.sql("UPDATE device_consents SET asked_at = now() - interval '400 days' WHERE user_id = :id").param("id", player.id).update();
        assertThat(asks(player)).as("Nein heißt nein").isFalse();
        settings.set("feature.deviceData", false);
        assertThat(asks(player())).isFalse();
    }

    /** Das Team fragt einen einzelnen Spieler noch einmal, auch nach einem Nein. */
    @Test
    void theTeamAsksASinglePlayerAgain() {
        Client player = player();
        Client admin = admin(Role.OWNER);
        String path = "/api/v1/admin/players/" + player.id + "/devices";
        assertThat(player.post(path + "/question", null).status()).isEqualTo(404);
        // Noch nie gefragt: Danach fragt das Spiel nicht noch ein zweites Mal von sich aus.
        assertThat(admin.post(path + "/question", null).body().hasNonNull("requestedAt")).isTrue();
        assertThat(admin.get(path).body().hasNonNull("askedAt")).isFalse();
        assertThat(admin.post(path + "/question", null).status()).as("schon unterwegs").isEqualTo(409);
        JsonNode question = player.send("POST", PATH + "/question", null, true).body();
        assertThat(question.get("ask").asBoolean() && question.get("team").asBoolean()).isTrue();
        assertThat(admin.get(path).body().hasNonNull("requestedAt")).as("noch nicht gezeigt").isTrue();
        assertThat(asks(player)).as("bleibt offen, bis das Fenster da war").isTrue();
        ok(player.post(PATH + "/question/shown", null));
        assertThat(asks(player)).isFalse();
        assertThat(player.post(PATH + "/question?team=true", null).body().get("ask").asBoolean()).isFalse();
        JsonNode seen = admin.get(path).body();
        assertThat(seen.hasNonNull("requestedAt")).isFalse();
        assertThat(seen.hasNonNull("askedAt")).isTrue();

        ok(answer(player, false));
        assertThat(admin.get(path).body().hasNonNull("askedAt")).isFalse();
        ok(admin.post(path + "/question", null));
        assertThat(admin.get(path).body().get("allowed").asBoolean()).as("bis dahin gilt das Nein").isFalse();
        assertThat(player.post(PATH + "/question?team=true", null).body().get("ask").asBoolean()).isTrue();
        ok(player.post(PATH + "/question/shown", null));
        assertThat(report(player, UUID.randomUUID(), device("Testkarte", 60)).status()).isEqualTo(409);
        ok(admin.post(path + "/question", null));
        ok(answer(player, true));
        assertThat(asks(player)).as("von sich aus geantwortet, die Frage ist erledigt").isFalse();
        assertThat(admin.post(path + "/question", null).status()).as("schon zugestimmt").isEqualTo(409);

        ok(answer(player, false));
        settings.set("feature.deviceData", false);
        assertThat(admin.post(path + "/question", null).status()).as("abgeschaltet").isEqualTo(409);
        assertThat(value("SELECT count(*) FROM admin_audit_log WHERE action = 'Frage nach technischen Daten gesendet' AND target_id = CAST(:id AS text)", player.id, Integer.class)).isEqualTo(3);
    }

    @Test
    void nobodyIsAskedBeforeThePrivacyPolicyIsPublished() {
        settings.set("legal.privacyOpen", false);
        Client player = player();
        assertThat(asks(player)).isFalse();
        assertThat(answer(player, true).status()).isEqualTo(409);
        assertThat(player.get(PATH).body().get("available").asBoolean()).isFalse();
        settings.set("legal.privacyOpen", true);
        assertThat(asks(player)).as("die Frage ist noch nicht verbraucht").isTrue();
    }

    @Test
    void oldDevicesAndDeletedAccountsLeaveNothing() {
        Client player = player();
        ok(answer(player, true));
        UUID old = UUID.randomUUID();
        ok(report(player, old, device("Testkarte", 60)));
        ok(report(player, UUID.randomUUID(), device("Testkarte", 60)));
        db.sql("UPDATE device_reports SET seen_at = now() - interval '181 days' WHERE device = :id").param("id", old).update();
        ReflectionTestUtils.invokeMethod(devices, "clean");
        assertThat(stored(player)).isEqualTo(1);
        db.sql("DELETE FROM users WHERE id = :id").param("id", player.id).update();
        assertThat(stored(player)).isZero();
        assertThat(value("SELECT count(*) FROM device_consents WHERE user_id = :id", player.id, Integer.class)).isZero();
    }

    @Test
    void badValuesAreRefusedAndOldDevicesMakeRoom() {
        Client player = player();
        ok(answer(player, true));
        for (Map.Entry<String, Object> wrong : Map.<String, Object>of("gpu", "x".repeat(81), "system", "a\nb", "kind", "TOASTER", "cores", 0, "quality", "ultra", "width", -1).entrySet()) {
            Map<String, Object> device = device("Testkarte", 60);
            device.put(wrong.getKey(), wrong.getValue());
            assertThat(report(player, UUID.randomUUID(), device).status()).as(wrong.getKey()).isEqualTo(400);
        }
        for (int i = 0; i < 12; i++) {
            ok(report(player, UUID.randomUUID(), device(null, null)));
        }
        assertThat(stored(player)).isEqualTo(10);
    }

    @Test
    void theTeamSeesNumbersButNoNames() {
        Client player = player();
        ok(answer(player, true));
        String gpu = "Karte " + player.id;
        ok(report(player, UUID.randomUUID(), device(gpu, 12)));
        String report = admin(Role.OWNER).get("/api/v1/admin/insights/devices?days=7&fresh=true").body().toString();
        assertThat(report).contains("[\"" + gpu + "\",1.0,12.0,100.0]").doesNotContain(player.name);
    }

    /** Wer vor dieser Neuerung zugestimmt hat, wird noch einmal gefragt. Bis dahin sieht das Team seine Geräte nicht. */
    @Test
    void theTeamSeesTheDevicesOfAPlayerWhoKnowsAboutIt() {
        Client player = player();
        Client admin = admin(Role.OWNER);
        String path = "/api/v1/admin/players/" + player.id + "/devices";
        assertThat(player.get(path).status()).isEqualTo(404);
        assertThat(admin.get(path).body().has("allowed")).as("ohne Antwort").isFalse();
        ok(answer(player, true));
        ok(report(player, UUID.randomUUID(), device("Testkarte", 60)));
        assertThat(admin.get(path).body().at("/devices/0/device/gpu").asText()).isEqualTo("Testkarte");

        db.sql("UPDATE device_consents SET personal = false, asked_at = now() - interval '365 days' WHERE user_id = :id").param("id", player.id).update();
        assertThat(admin.get(path).body().get("devices")).isEmpty();
        assertThat(player.get(PATH).body().get("devices")).as("er selbst sieht sie").hasSize(1);
        assertThat(asks(player)).isTrue();
        assertThat(asks(player)).isFalse();
        ok(player.send("PUT", PATH, Map.of("allowed", true), true));
        assertThat(admin.get(path).body().get("devices")).as("Antwort auf den alten Text").isEmpty();
        assertThat(asks(player)).isTrue();
        ok(answer(player, true));
        assertThat(asks(player)).isFalse();
        assertThat(admin.get(path).body().get("devices")).hasSize(1);
        ok(answer(player, false));
        assertThat(asks(player)).isFalse();
        assertThat(admin.get(path).body().get("devices")).isEmpty();
        assertThat(admin.get(path).body().get("allowed").asBoolean()).isFalse();
    }
}
