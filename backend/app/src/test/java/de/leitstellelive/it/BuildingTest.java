package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.geo.PlayArea;
import de.leitstellelive.routing.LatLon;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class BuildingTest extends IntegrationTest {

    @Autowired
    PlayArea area;

    @Test
    void buildingChargesCreditsAndBooksTransaction() {
        Client player = player();
        long before = credits(player);
        long station = station(player);

        assertThat(credits(player)).isEqualTo(before - 50_000);
        var booking = db.sql("SELECT amount, balance_after FROM transactions "
                        + "WHERE user_id = :user AND ref_type = 'building' AND ref_id = :ref")
                .param("user", player.id).param("ref", station).query().singleRow();
        assertThat(booking).containsEntry("amount", -50_000L).containsEntry("balance_after", before - 50_000);
    }

    @Test
    void buildingOutsideGermanyIsRejected() {
        Client player = player();
        assertThat(player.build(new LatLon(48.857, 2.352)).status()).isEqualTo(400);
        assertThat(count("buildings", player)).isZero();
    }

    @Test
    void harboursAndIslandsCutOffByTheSimplifiedBorderAreBuildable() {
        Client player = player();
        // Warnemünde und die Lindauer Insel liegen knapp jenseits der vereinfachten Küstenlinie.
        assertThat(player.build(new LatLon(54.18, 12.085)).status()).isEqualTo(200);
        assertThat(area.contains(new LatLon(47.546, 9.684))).isTrue();
        assertThat(area.contains(new LatLon(47.705, 9.196))).as("Mainau").isTrue();
        assertThat(area.contains(new LatLon(47.645, 9.178))).as("Kreuzlingen").isFalse();
        assertThat(area.contains(new LatLon(53.62, 7.15))).as("Norddeich").isTrue();
        assertThat(area.contains(new LatLon(47.557, 7.588))).as("Basel").isFalse();
        assertThat(area.contains(new LatLon(52.351, 14.575))).as("Słubice").isFalse();
        assertThat(area.contains(new LatLon(47.503, 9.747))).as("Bregenz").isFalse();
        assertThat(area.contains(new LatLon(53.91, 14.247))).as("Swinemünde").isFalse();
        assertThat(count("buildings", player)).isEqualTo(1);
    }

    @Test
    void insufficientCreditsLeaveNothingBehind() {
        Client player = player();
        station(player);
        db.sql("UPDATE users SET credits = 40000 WHERE id = :id").param("id", player.id).update();
        long balance = credits(player);
        long bookings = count("transactions", player);

        assertThat(player.build(BERLIN).status()).isEqualTo(409);

        assertThat(count("buildings", player)).isEqualTo(1);
        assertThat(count("transactions", player)).isEqualTo(bookings);
        assertThat(credits(player)).isEqualTo(balance);
    }

    @Test
    void parallelBuildsCannotOverdraw() {
        Client player = player();
        db.sql("UPDATE users SET credits = 90000 WHERE id = :id").param("id", player.id).update();
        List<Integer> statuses = parallel(3, () -> player.build(BERLIN).status());
        assertThat(statuses).containsExactlyInAnyOrder(200, 409, 409);
        assertThat(count("buildings", player)).isEqualTo(1);
    }

    @Test
    void slotLimitStopsFifthVehicle() {
        Client player = player();
        long station = station(player);
        for (int i = 0; i < 4; i++) {
            vehicle(player, station);
        }
        long balance = credits(player);
        assertThat(player.buy(station, "lf-20").status()).isEqualTo(409);
        assertThat(count("vehicles", player)).isEqualTo(4);
        assertThat(credits(player)).isEqualTo(balance);
    }

    @Test
    void parallelPurchasesRespectSlotLimit() {
        Client player = player();
        long station = station(player);
        List<Integer> statuses = parallel(8, () -> player.buy(station, "tsf-w").status());
        assertThat(statuses).filteredOn(s -> s == 200).hasSize(4);
        assertThat(statuses).filteredOn(s -> s == 409).hasSize(4);
        assertThat(count("vehicles", player)).isEqualTo(4);
        assertThat(credits(player)).isEqualTo(150_000 - 50_000 - 4 * 6_500);
    }

    private long count(String table, Client client) {
        return value("SELECT count(*) FROM " + table + " WHERE user_id = :id", client.id, Long.class);
    }

    private static <T> List<T> parallel(int n, Supplier<T> action) {
        var pool = Executors.newFixedThreadPool(n);
        try {
            List<CompletableFuture<T>> futures = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                futures.add(CompletableFuture.supplyAsync(action, pool));
            }
            return futures.stream().map(CompletableFuture::join).toList();
        } finally {
            pool.shutdown();
        }
    }

    @Test
    void firstVehicleMustBeFirefightingVehicle() {
        Client player = player();
        long station = station(player);
        assertThat(player.buy(station, "elw-1").status()).isEqualTo(409);
        assertThat(player.buy(station, "tsf-w").status()).isEqualTo(200);
        assertThat(player.buy(station, "elw-1").status()).isEqualTo(200);
    }
}
