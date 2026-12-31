package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.users.Role;
import java.util.List;
import java.util.Map;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.Test;

/** Ein Fahrzeug bringt Personal auf eine andere Wache, eine Person fährt es zurück. */
class StaffMoveTest extends AdminFixtures {

    private Response move(Client client, long from, long target, long vehicle, List<Long> ids) {
        return move(client, from, target, vehicle, ids, settings.getLong("staff.moveFee") * ids.size());
    }

    private Response move(Client client, long from, long target, long vehicle, List<Long> ids, long fee) {
        return client.post("/api/v1/buildings/" + from + "/personnel/move", Map.of("ids", ids, "targetId", target, "vehicleId", vehicle, "fee", fee));
    }

    private JsonNode shown(Client client, long id) {
        return StreamSupport.stream(state(client).get("vehicles").spliterator(), false).filter(v -> v.get("id").asLong() == id).findFirst().orElseThrow();
    }

    private List<Long> freshmen(long station) {
        return db.sql("SELECT id FROM personnel WHERE building_id = :id AND trainings_json = '[]' ORDER BY id").param("id", station).query(Long.class).list();
    }

    private long stationOf(long person) {
        return value("SELECT building_id FROM personnel WHERE id = :id", person, Long.class);
    }

    @Test
    void theOthersStayAndTheDriverComesBack() {
        Client player = rich();
        long from = station(player);
        long target = station(player, SCENE);
        staff(from, 12);
        long truck = bought(player, from, "lf-20");
        // Die ersten zwölf müssen bleiben, sie bringen die Pflichtausbildungen der Wache mit.
        assertThat(move(player, from, target, truck, crewOf(truck).subList(0, 2)).body().toString()).contains("Auf dieser Wache muss bleiben");
        List<Long> crew = freshmen(from).subList(0, 9);
        assertThat(assign(player, truck, crew).status()).isLessThan(300);
        List<Long> people = crew.subList(0, crew.size() - 1);
        int before = staffOf(target).size();
        int home = staffOf(from).size();
        long credits = credits(player);
        travelMillis = 1_500;

        Response response = move(player, from, target, truck, people);
        assertThat(response.status()).as("%s", response.body()).isEqualTo(204);
        assertThat(credits(player)).isEqualTo(credits - 150L * people.size());
        assertThat(value("SELECT reason FROM transactions WHERE user_id = :id ORDER BY id DESC LIMIT 1", player.id, String.class)).startsWith("Bearbeitungsgebühr");
        JsonNode moving = shown(player, truck);
        assertThat(moving.get("status").asInt()).isEqualTo(6);
        assertThat(moving.get("movingTo").asLong()).isEqualTo(target);
        assertThat(moving.hasNonNull("route")).isTrue();
        assertThat(staffOf(target)).as("der Platz ist ab der Abfahrt vergeben").hasSize(before + people.size());
        assertThat(dismiss(player, target, people.subList(0, 1)).status()).as("noch unterwegs").isEqualTo(409);
        assertThat(move(player, from, target, truck, freeOf(from).subList(0, 1)).status()).as("Fahrzeug schon unterwegs").isEqualTo(409);
        assertThat(player.send("DELETE", "/api/v1/buildings/" + target, Map.of(), true).status()).isGreaterThanOrEqualTo(400);

        eventually().until(() -> value("SELECT count(*) FROM personnel WHERE building_id = :id AND trip_vehicle_id IS NOT NULL", target, Long.class) == 0);
        assertThat(shown(player, truck).hasNonNull("movingTo")).isFalse();
        eventually().until(() -> !value("SELECT school_trip FROM vehicles WHERE id = :id", truck, Boolean.class));
        assertThat(people).allMatch(p -> stationOf(p) == target);
        assertThat(stationOf(crew.get(crew.size() - 1))).isEqualTo(from);
        assertThat(value("SELECT building_id FROM vehicles WHERE id = :id", truck, Long.class)).isEqualTo(from);
        assertThat(staffOf(from)).hasSize(home - people.size());
        assertThat(value("SELECT count(*) FROM personnel WHERE building_id = :id AND trip_vehicle_id IS NOT NULL", from, Long.class)).isZero();
        long newcomers = bought(player, target, "lf-20");
        assertThat(assign(player, newcomers, people.subList(0, 2)).status()).as("können hier anfangen").isLessThan(300);
    }

    @Test
    void refusesWhatCannotWork() {
        Client player = rich();
        Client other = rich();
        long from = station(player);
        long target = station(player, SCENE);
        long thw = building(player, "thw-ortsverband", "Ortsverband");
        staff(from, 20);
        long truck = bought(player, from, "lf-20");
        long small = bought(player, from, "kdow");
        List<Long> free = freshmen(from);
        int seats = value("SELECT max_crew FROM vehicle_types WHERE key = 'lf-20' AND :id > 0", truck, Integer.class);
        int few = value("SELECT max_crew FROM vehicle_types WHERE key = 'kdow' AND :id > 0", small, Integer.class);

        assertThat(move(other, from, target, truck, free.subList(0, 1)).status()).isEqualTo(404);
        assertThat(move(player, from, station(other), truck, free.subList(0, 1)).status()).isEqualTo(404);
        assertThat(move(player, from, from, truck, free.subList(0, 1)).status()).isEqualTo(400);
        assertThat(move(player, from, thw, truck, free.subList(0, 1)).body().toString()).contains("derselben Organisation");
        assertThat(move(player, from, target, truck, staffOf(target).subList(0, 1)).status()).as("gehört nicht zur Wache").isEqualTo(404);
        assertThat(move(player, from, target, small, free.subList(0, few)).body().toString()).contains("neben dem Fahrer");
        assertThat(move(player, from, target, truck, free.subList(0, 1), 1).body().toString()).contains("Bearbeitungsgebühr hat sich geändert");
        assertThat(seats).isGreaterThan(few);
        assertThat(move(player, from, target, truck, staffOf(from)).status()).as("das Grundpersonal bleibt").isEqualTo(409);
        settings.set("feature.staffMoves", false);
        try {
            assertThat(move(player, from, target, truck, free.subList(0, 1)).body().toString()).contains("abgeschaltet");
        } finally {
            settings.set("feature.staffMoves", true);
        }
        db.sql("UPDATE users SET credits = 0 WHERE id = :id").param("id", player.id).update();
        assertThat(move(player, from, target, truck, free.subList(0, 1)).status()).as("ohne Geld").isGreaterThanOrEqualTo(400);
        assertThat(free).as("nichts davon hat jemanden bewegt").allMatch(p -> stationOf(p) == from);
        assertThat(value("SELECT school_trip FROM vehicles WHERE id = :id", truck, Boolean.class)).isFalse();
    }

    /** Wechselt die ganze Besatzung, übernimmt eine freie Person das Steuer und bleibt auf dem Fahrzeug. Am Ziel füllt sich ein leeres. */
    @Test
    void aVehicleNeverComesBackEmpty() {
        Client player = rich();
        long from = station(player);
        long target = station(player, SCENE);
        db.sql("UPDATE buildings SET volunteer = false WHERE id IN (:ids)").param("ids", List.of(from, target)).update();
        staff(from, 12);
        long truck = bought(player, from, "lf-20");
        long empty = bought(player, target, "lf-20");
        assertThat(assign(player, empty, List.of()).status()).isLessThan(300);
        List<Long> crew = freshmen(from).subList(0, 6);
        assertThat(assign(player, truck, crew).status()).isLessThan(300);
        db.sql("UPDATE personnel SET vehicle_id = NULL WHERE building_id = :id").param("id", target).update();
        Response response = move(player, from, target, truck, crew);
        assertThat(response.status()).as("%s", response.body()).isEqualTo(204);
        eventually().until(() -> !value("SELECT school_trip FROM vehicles WHERE id = :id", truck, Boolean.class));
        assertThat(crewOf(truck)).as("wer gefahren ist, bleibt darauf").hasSize(1);
        assertThat(crew(truck)).isEqualTo(1);
        assertThat(crew(empty)).as("am Ziel gleich besetzt").isPositive();
    }

    /** Holt das Team das Fahrzeug von Hand zurück, sind die Leute trotzdem auf der neuen Wache. */
    @Test
    void theTeamCanEndTheTrip() {
        Client player = rich();
        long from = station(player);
        long target = station(player, SCENE);
        staff(from, 12);
        long truck = bought(player, from, "lf-20");
        List<Long> people = freshmen(from).subList(0, 2);
        travelMillis = 60_000;
        assertThat(move(player, from, target, truck, people).status()).isEqualTo(204);
        assertThat(admin(Role.ADMIN).post(ADMIN + "/vehicles/" + truck + "/reset", null).status()).isLessThan(300);
        assertThat(status(truck)).isEqualTo(2);
        assertThat(crew(truck)).isEqualTo(9);
        assertThat(people).allMatch(p -> stationOf(p) == target);
        assertThat(value("SELECT count(*) FROM personnel WHERE trip_vehicle_id = :id", truck, Long.class)).isZero();
    }
}
