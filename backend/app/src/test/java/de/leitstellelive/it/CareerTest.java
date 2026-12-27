package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.core.GameEvents.MissionFinished;
import de.leitstellelive.staff.Careers;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;

/** Dienstgrade, Alter und Ruhestand des Personals. */
class CareerTest extends AllianceFixtures {

    @Autowired
    private Careers careers;
    @Autowired
    private ApplicationEventPublisher events;

    @AfterEach
    void on() {
        settings.set("feature.careers", true);
    }

    private JsonNode person(Client player, long id) {
        for (JsonNode p : player.get("/api/v1/personnel").body()) {
            if (p.get("id").asLong() == id) {
                return p;
            }
        }
        return mapper.missingNode();
    }

    @Test
    void missionsBringPromotions() {
        Client player = rich();
        long station = building(player, "feuerwache", "Wache");
        player.buy(station, "lf-20");
        long vehicle = db.sql("SELECT min(id) FROM vehicles WHERE building_id = :id").param("id", station).query(Long.class).single();
        long member = db.sql("SELECT min(id) FROM personnel WHERE vehicle_id = :id").param("id", vehicle).query(Long.class).single();
        db.sql("UPDATE personnel SET missions = 9 WHERE id = :id").param("id", member).update();
        long mission = db.sql("INSERT INTO missions (user_id, org, keyword, description, requirements_json, credits, duration_seconds, geom, address, work_remaining_ms, state, created_at) "
                + "SELECT user_id, 'fire', 'Test', 'Test', '[]', 100, 60, geom, '', 0, 'DONE', now() FROM buildings WHERE id = :id RETURNING id")
                .param("id", station).query(Long.class).single();
        db.sql("INSERT INTO mission_vehicles (mission_id, vehicle_id, building_id, state, alarmed_at, arrive_at, released_at) "
                        + "VALUES (:mission, :vehicle, :station, 'RELEASED', now() - interval '2 hours', now() - interval '1 hour', now())")
                .param("mission", mission).param("vehicle", vehicle).param("station", station).update();
        long before = credits(player);
        assertThat(person(player, member).get("rank").asText()).isEqualTo("Brandmeisteranwärter");
        events.publishEvent(new MissionFinished(player.id, null, false, mission, true, Map.of()));
        careers.flush();
        assertThat(person(player, member).get("missions").asInt()).isEqualTo(10);
        assertThat(person(player, member).get("rank").asText()).isEqualTo("Brandmeister");
        assertThat(credits(player)).isEqualTo(before + 100);

        settings.set("feature.careers", false);
        assertThat(person(player, member).hasNonNull("rank")).isFalse();
    }

    /** Platz und Ausbildungen gehen an die Nachfolge über. */
    @Test
    void oldPeopleRetire() {
        Client player = rich();
        long station = building(player, "feuerwache", "Wache");
        player.buy(station, "lf-20");
        long member = db.sql("SELECT min(id) FROM personnel WHERE building_id = :id AND vehicle_id IS NOT NULL").param("id", station).query(Long.class).single();
        JsonNode before = person(player, member);
        db.sql("UPDATE personnel SET start_age = 62, name = 'Alte Kraft', missions = 50, hired_at = now() - interval '13 days' WHERE id = :id").param("id", member).update();
        careers.retire();
        assertThat(person(player, member).get("name").asText()).isEqualTo("Alte Kraft");
        db.sql("UPDATE personnel SET hired_at = now() - interval '15 days' WHERE id = :id").param("id", member).update();
        assertThat(person(player, member).get("age").asInt()).isEqualTo(63);
        careers.retire();
        JsonNode after = person(player, member);
        assertThat(after.get("name").asText()).isNotEqualTo("Alte Kraft");
        assertThat(after.get("age").asInt()).isLessThan(30);
        assertThat(after.get("missions").asInt()).isZero();
        assertThat(after.get("vehicleId")).isEqualTo(before.get("vehicleId"));
        assertThat(after.get("trainings")).isEqualTo(before.get("trainings"));
        assertThat(db.sql("SELECT text FROM inbox_messages WHERE user_id = :id AND title LIKE 'Verabschiedung%'").param("id", player.id).query(String.class).single())
                .contains("Alte Kraft (63, ");
    }
}
