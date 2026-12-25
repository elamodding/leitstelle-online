package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.routing.LatLon;
import de.leitstellelive.staff.PersonnelService;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;
import java.util.stream.IntStream;
import org.springframework.beans.factory.annotation.Autowired;

/** Wachen mit Personal: Abfragen und Aufrufe, die Personal- und Lehrgangstests gemeinsam brauchen. */
abstract class StaffFixtures extends PersonFixtures {

    @Autowired
    PersonnelService personnel;

    /** Wache an einem beliebigen Ort, samt Grundpersonal. */
    long station(Client client, LatLon at) {
        Response response = client.build(at);
        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
        return response.body().get("id").asLong();
    }

    /** Kauf ohne zusätzliches Personal, besetzt wird aus dem Bestand der Wache. */
    long bought(Client client, long station, String type) {
        Response response = client.buy(station, type);
        assertThat(response.status()).as("%s", response.body()).isEqualTo(200);
        return response.body().get("id").asLong();
    }

    /** Weitere Kräfte ohne Ausbildung, ohne eine Werbeaktion abzuwarten. */
    void staff(long building, int count) {
        personnel.grant(building, count, List.of());
    }

    Response dismiss(Client client, long building, List<Long> ids) {
        return client.post("/api/v1/buildings/" + building + "/personnel/dismiss", Map.of("ids", ids));
    }

    Response assign(Client client, long vehicle, List<Long> ids) {
        return client.send("PUT", "/api/v1/vehicles/" + vehicle + "/crew", Map.of("ids", ids), true);
    }

    Response auto(Client client, long vehicle) {
        return client.post("/api/v1/vehicles/" + vehicle + "/crew/auto", null);
    }

    Response outOfService(Client client, long vehicle, boolean out) {
        return client.send("PUT", "/api/v1/vehicles/" + vehicle + "/service", Map.of("outOfService", out), true);
    }

    Response relocate(Client client, long vehicle, long building) {
        return client.send("PUT", "/api/v1/vehicles/" + vehicle + "/station", Map.of("buildingId", building), true);
    }

    Response course(Client client, long school, String training, List<Long> ids) {
        return client.post("/api/v1/buildings/" + school + "/courses",
                Map.of("training", training, "ids", ids, "vehicleIds", carriers(ids)));
    }

    /** Stellt auf jede Wache dieser Personen genug Fahrzeuge ohne eigene Besatzung, die sie zur Schule bringen. */
    List<Long> carriers(List<Long> people) {
        if (people.isEmpty()) {
            return List.of();
        }
        return db.sql("""
                        INSERT INTO vehicles (user_id, building_id, type_id, callsign, crew, status, geom)
                        SELECT b.user_id, b.id, t.id, 'Fahrt ' || b.id || '-' || n, 0, 6, b.geom
                        FROM (SELECT building_id, count(*) AS people FROM personnel WHERE id IN (:ids) GROUP BY building_id) p
                            JOIN buildings b ON b.id = p.building_id JOIN vehicle_types t ON t.key = 'lf-20',
                            generate_series(1, (p.people + 8) / 9) n RETURNING id""")
                .param("ids", people).query(Long.class).list();
    }

    /** Alle Fahrzeuge dieses Spielers sind von der Schule zurück. */
    void awaitBack(Client client) {
        eventually().until(() -> value("SELECT count(*) FROM vehicles WHERE user_id = :id AND school_trip", client.id, Long.class) == 0);
    }

    List<Long> staffOf(long building) {
        return ids("SELECT id FROM personnel WHERE building_id = :id ORDER BY id", building);
    }

    List<Long> crewOf(long vehicle) {
        return ids("SELECT id FROM personnel WHERE vehicle_id = :id ORDER BY id", vehicle);
    }

    List<Long> freeOf(long building) {
        return ids("SELECT id FROM personnel WHERE building_id = :id AND vehicle_id IS NULL AND course_id IS NULL "
                + "ORDER BY id", building);
    }

    private List<Long> ids(String sql, long id) {
        return db.sql(sql).param("id", id).query(Long.class).list();
    }

    /** Gibt Personen direkt eine Ausbildung, ohne den Lehrgang abzuwarten. */
    void train(List<Long> ids, String training) {
        db.sql("UPDATE personnel SET trainings_json = trainings_json || to_jsonb(:t::text) WHERE id IN (:ids)")
                .param("t", training).param("ids", ids).update();
    }

    /** Einsatzfähige Besatzung, wie sie am Fahrzeug steht. */
    int crew(long vehicle) {
        return value("SELECT crew FROM vehicles WHERE id = :id", vehicle, Integer.class);
    }

    int trained(long vehicle, String training) {
        return db.sql("SELECT coalesce((crew_trainings_json->>:key)::int, 0) FROM vehicles WHERE id = :id")
                .param("key", training).param("id", vehicle).query(Integer.class).single();
    }

    /** Alle Aufrufe starten gleichzeitig. */
    static <T> List<T> parallel(int n, IntFunction<T> action) {
        var pool = Executors.newFixedThreadPool(n);
        var barrier = new CyclicBarrier(n);
        try {
            List<CompletableFuture<T>> futures = new ArrayList<>(IntStream.range(0, n)
                    .mapToObj(i -> CompletableFuture.supplyAsync(() -> {
                        try {
                            barrier.await(5, TimeUnit.SECONDS);
                        } catch (Exception e) {
                            throw new IllegalStateException(e);
                        }
                        return action.apply(i);
                    }, pool)).toList());
            return futures.stream().map(f -> f.orTimeout(20, TimeUnit.SECONDS).join()).toList();
        } finally {
            pool.shutdownNow();
        }
    }
}
