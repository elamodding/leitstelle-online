package de.leitstellelive.system;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.core.ApiException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class SnapshotsTest {

    @Test
    void thePlacesFollowTheMemory() {
        assertThat(Snapshots.places(512L << 20)).isEqualTo(2);
        assertThat(Snapshots.places(1L << 30)).isEqualTo(2);
        assertThat(Snapshots.places(2L << 30)).isEqualTo(5);
        assertThat(Snapshots.places(16L << 30)).isEqualTo(12);
    }

    @Test
    void neverMoreAtOnceThanThereArePlaces() {
        int places = 3;
        Snapshots snapshots = new Snapshots(new ObjectMapper(), places, 20_000);
        AtomicInteger now = new AtomicInteger();
        AtomicInteger most = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(places * 3);
        try {
            List<CompletableFuture<Integer>> all = new ArrayList<>();
            for (int i = 0; i < places * 3; i++) {
                all.add(CompletableFuture.supplyAsync(() -> snapshots.answer(() -> {
                    most.accumulateAndGet(now.incrementAndGet(), Math::max);
                    pause();
                    now.decrementAndGet();
                    return null;
                }).getStatusCode().value(), pool));
            }
            assertThat(all).allSatisfy(answer -> assertThat(answer.join()).isEqualTo(200));
        } finally {
            pool.shutdownNow();
        }
        assertThat(most.get()).isEqualTo(places);
    }

    @Test
    void aFailureFreesThePlace() {
        Snapshots snapshots = new Snapshots(new ObjectMapper());
        for (int i = 0; i < 20; i++) {
            assertThatThrownBy(() -> snapshots.answer(() -> {
                throw new IllegalArgumentException("kaputt");
            })).hasMessage("kaputt");
        }
        assertThat(snapshots.answer(() -> null).getStatusCode().value()).isEqualTo(200);
    }

    @Test
    void whoeverWaitsTooLongIsToldToComeBack() throws Exception {
        Snapshots snapshots = new Snapshots(new ObjectMapper(), 1, 100);
        var inside = new java.util.concurrent.CountDownLatch(1);
        var leave = new java.util.concurrent.CountDownLatch(1);
        var first = CompletableFuture.supplyAsync(() -> snapshots.answer(() -> {
            inside.countDown();
            try {
                leave.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return "fertig";
        }));
        inside.await();
        assertThatThrownBy(() -> snapshots.answer(() -> "zu früh")).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.status().value()).isEqualTo(503));
        leave.countDown();
        assertThat(first.join().getBody()).asString().contains("fertig");
        assertThat(snapshots.answer(() -> "wieder frei").getStatusCode().value()).isEqualTo(200);
    }

    private static void pause() {
        try {
            Thread.sleep(150);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
