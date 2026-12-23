package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog.Escalation;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog.PersonGroup;
import de.leitstellelive.routing.RoutingClient;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

/** Spieler mit Wachen, Krankenhaus und Einsätzen mit Personen. */
abstract class PersonFixtures extends IntegrationTest {

    static final String NONE_REQUIRED = "[]";
    static final String ONE_FUSTW = "[{\"type\":\"vehicle\",\"role\":\"FUSTW\",\"count\":1}]";

    @BeforeEach
    void fastHandoverAndMatrix() {
        settings.set("transport.handoverSeconds", 1);
        routing.matrices = (from, to) -> from.stream().map(p -> new RoutingClient.TravelTime(1000, 130_000)).toList();
    }

    @AfterEach
    void restoreHandover() {
        settings.set("transport.handoverSeconds", 45);
    }

    /** Genug Geld für alles, was der Test bauen will. */
    Client rich() {
        Client client = player();
        db.sql("UPDATE users SET credits = 10000000 WHERE id = :id").param("id", client.id).update();
        return client;
    }

    /** Krankenhaus und Bereitschaftspolizei lässt das Spiel nicht als Erstes zu, davor kommt eine Rettungswache. */
    long building(Client client, String type, String name) {
        if ((type.equals("krankenhaus") || type.equals("bereitschaftspolizei"))
                && value("SELECT count(*) FROM buildings WHERE user_id = :id", client.id, Long.class) == 0) {
            building(client, "rettungswache", "Erste Wache");
        }
        Response response = post(client, type, name);
        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
        long id = response.body().get("id").asLong();
        if (response.body().get("slots").asInt() > 0) {
            // Mehrere Stellplätze ohne den Umweg über Ausbaustufen.
            db.sql("UPDATE buildings SET bonus_slots = 3 WHERE id = :id").param("id", id).update();
        }
        return id;
    }

    Response post(Client client, String type, String name) {
        return client.post("/api/v1/buildings",
                Map.of("type", type, "name", name, "lat", BERLIN.lat(), "lon", BERLIN.lon()));
    }

    static PersonGroup patient(String department, double doctor, double transport, int seconds) {
        return new PersonGroup(1, 1, 1, null, department == null ? null : List.of(department), doctor, transport,
                seconds);
    }

    static PersonGroup patients(int count, double transport, int seconds) {
        return new PersonGroup(count, count, 1, null, List.of("Chirurgie"), 0, transport, seconds);
    }

    long mission(Client client, String requirements, int duration, long credits, PersonGroup patients,
                 PersonGroup prisoners) {
        return mission(client, requirements, duration, credits, patients, prisoners, List.of());
    }

    long mission(Client client, String requirements, int duration, long credits, PersonGroup patients,
                 PersonGroup prisoners, List<Escalation> escalations) {
        long templateId = catalog.missionTemplates().get(0).id();
        var template = new MissionTemplate(templateId, "test", "Testeinsatz", "Test", "ems", requirements, duration,
                credits, mapper.createObjectNode(), List.of("ADDRESS"), 1, escalations, List.of(), patients,
                prisoners, null);
        return missions.create(client.id, template, SCENE, "Teststraße 1");
    }

    /** Spalte aller Personen eines Einsatzes, in der Reihenfolge ihrer Entstehung. */
    List<String> persons(long mission, String column) {
        return db.sql("SELECT coalesce((" + column + ")::text, '-') FROM mission_persons WHERE mission_id = :id "
                + "ORDER BY id").param("id", mission).query(String.class).list();
    }

    String state(long mission) {
        return String.join(",", persons(mission, "state"));
    }

    long occupied(long building) {
        return value("SELECT count(*) FROM mission_persons WHERE building_id = :id "
                + "AND state IN ('TRANSPORT','HANDOVER','ADMITTED')", building, Long.class);
    }

    /** Belegt Betten, ohne sie einzeln anzufahren. */
    void fill(Client client, long mission, long building, int count) {
        for (int i = 0; i < count; i++) {
            db.sql("INSERT INTO mission_persons (user_id, mission_id, kind, name, needs_transport, role, state, "
                            + "treatment_ms, remaining_ms, building_id) VALUES (:u, :m, 'PATIENT', 'Belegt', true, "
                            + "'RTW', 'ADMITTED', 1, 0, :b)")
                    .param("u", client.id).param("m", mission).param("b", building).update();
        }
    }

    Response options(Client client, long vehicle) {
        return client.get("/api/v1/vehicles/" + vehicle + "/transport");
    }

    Response depart(Client client, long vehicle, long building) {
        return client.post("/api/v1/vehicles/" + vehicle + "/transport", Map.of("buildingId", building));
    }

    void awaitStatus(long vehicle, int status) {
        eventually().until(vehicleStatus(vehicle), s -> s == status);
    }

    int status(long vehicle) {
        return value("SELECT status FROM vehicles WHERE id = :id", vehicle, Integer.class);
    }

    static JsonNode requirement(JsonNode view, String field, String labelStart) {
        for (JsonNode r : view.get(field)) {
            if (r.get("label").asText().startsWith(labelStart)) {
                return r;
            }
        }
        return null;
    }
}
