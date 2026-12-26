package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.admin.TotpCodes;
import de.leitstellelive.quests.Holiday;
import de.leitstellelive.users.Role;
import java.util.Map;

/** Teammitglieder mit bestätigtem zweiten Faktor. */
abstract class AdminFixtures extends AllianceFixtures {

    static final String ADMIN = "/api/v1/admin";

    /** Schaltet alle Feiertage ab, damit Missionen nicht vom Datum des Testlaufs abhängen. */
    void holidaysOff() {
        for (Holiday holiday : Holiday.values()) {
            db.sql("INSERT INTO holiday_plans (holiday, plan_json) VALUES (:key, :plan::jsonb) ON CONFLICT (holiday) DO UPDATE SET plan_json = excluded.plan_json")
                    .param("key", holiday.name()).param("plan", mapper.valueToTree(holiday.standard()).toString()).update();
        }
        db.sql("UPDATE holiday_plans SET plan_json = plan_json || '{\"enabled\": false}'").update();
    }

    /** Angemeldetes Teammitglied, ohne zweiten Faktor. */
    Client staff(Role role) {
        calm();
        Client client = player();
        users.setRole(client.id, role);
        login(client);
        return client;
    }

    Response login(Client client) {
        return client.post("/api/v1/auth/login", Map.of("login", client.name, "password", PASSWORD));
    }

    /** Teammitglied mit Zugang zum Admin-Bereich. */
    Client admin(Role role) {
        Client client = staff(role);
        enrol(client);
        return client;
    }

    /** Richtet die Authenticator-App ein und gibt ihr Geheimnis zurück. */
    String enrol(Client client) {
        Response setup = client.post(ADMIN + "/session/setup", Map.of("password", PASSWORD));
        ok(setup);
        String secret = setup.body().get("secret").asText();
        Response verified = client.post(ADMIN + "/session/verify", Map.of("code", TotpCodes.current(secret)));
        ok(verified);
        assertThat(verified.body().get("verified").asBoolean()).isTrue();
        return secret;
    }

    JsonNode audit(Client admin, String type, long target) {
        Response response = admin.get(ADMIN + "/audit?type=" + type + "&target=" + target);
        ok(response);
        return response.body();
    }

    JsonNode detail(Client admin, Client player) {
        Response response = admin.get(ADMIN + "/players/" + player.id);
        ok(response);
        return response.body();
    }
}
