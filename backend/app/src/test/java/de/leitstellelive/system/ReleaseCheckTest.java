package de.leitstellelive.system;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import de.leitstellelive.core.ApiException;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class ReleaseCheckTest {

    @Test
    void comparesVersionsByNumberAndNotByText() {
        assertThat(ReleaseCheck.compare("v0.10.0", "0.9.2")).isPositive();
        assertThat(ReleaseCheck.compare("0.11.0", "0.11.0")).isZero();
        assertThat(ReleaseCheck.compare("0.11.0", "0.12.0-SNAPSHOT")).isNegative();
        assertThat(ReleaseCheck.compare("0.12.0", "0.12.0-SNAPSHOT")).isPositive();
        assertThat(ReleaseCheck.compare("unsinn", "0.1.0")).isZero();
    }

    @Test
    void remembersTheAnswerAndReportsAnUnusableOne() throws IOException {
        AtomicInteger calls = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        String list = "[{\"tag_name\":\"v0.12.0\",\"body\":\"Neu\"},{\"tag_name\":\"v0.11.1\",\"body\":\"Davor\"},"
                + "{\"tag_name\":\"v0.11.2\",\"body\":\"Entwurf\",\"draft\":true},{\"tag_name\":\"v0.11.0\",\"body\":\"Alt\"}]";
        server.createContext("/releases", exchange -> {
            byte[] body = list.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.createContext("/releases/latest", exchange -> {
            byte[] body = (calls.incrementAndGet() < 3 ? "{\"tag_name\":\"v0.12.0\",\"body\":\"Neu\","
                    + "\"published_at\":\"2026-12-24T10:00:00Z\"}" : "{}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        try {
            ReleaseCheck check = new ReleaseCheck(new ObjectMapper(),
                    "http://127.0.0.1:" + server.getAddress().getPort() + "/releases/latest", "0.11.0");
            ReleaseCheck.Release release = check.latest(false);
            assertThat(release.latest()).isEqualTo("0.12.0");
            assertThat(release.newer()).isTrue();
            assertThat(release.notes()).isEqualTo("## Version 0.12.0\n\nNeu\n\n## Version 0.11.1\n\nDavor");
            check.latest(false);
            assertThat(calls).hasValue(1);
            check.latest(true);
            assertThat(calls).hasValue(2);
            assertThatThrownBy(() -> check.latest(true)).isInstanceOf(ApiException.class);
        } finally {
            server.stop(0);
        }
    }
}
