package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.leitstellelive.admin.AuditService;
import de.leitstellelive.admin.NightlyUpdate;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.system.ReleaseCheck;
import de.leitstellelive.system.ServerTasks;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

class NightlyUpdateTest extends IntegrationTest {

    /** Im Winter ist es in Deutschland eine Stunde später als in UTC. */
    private static final Instant FIVE = Instant.parse("2027-01-10T04:10:00Z");

    @Value("${app.task-requests}")
    Path requests;
    @Value("${app.task-status}")
    Path status;
    @Autowired
    GameSettings settings;
    @Autowired
    ServerTasks tasks;
    @Autowired
    AuditService audit;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    TransactionTemplate tx;
    private final ReleaseCheck releases = mock(ReleaseCheck.class);
    private NightlyUpdate nightly;

    @BeforeEach
    void prepareNightly() throws IOException {
        Files.createDirectories(requests);
        Files.deleteIfExists(requests.resolve("request"));
        Files.writeString(status, "{\"backups\":[]}");
        jdbc.sql("DELETE FROM admin_audit_log WHERE target_id LIKE 'update-%'").update();
        nightly = new NightlyUpdate(settings, releases, tasks, audit, jdbc, tx);
        offer("9.9.8", true);
    }

    @AfterEach
    void cleanUpNightly() throws IOException {
        settings.set("updates.nightly", true);
        Files.deleteIfExists(requests.resolve("request"));
        Files.deleteIfExists(status);
    }

    private void offer(String version, boolean newer) {
        when(releases.latest(anyBoolean())).thenReturn(new ReleaseCheck.Release("0.1.0", version, newer, "", Instant.now(), Instant.now()));
    }

    private void triedAt(Instant time) {
        jdbc.sql("UPDATE admin_audit_log SET created_at = :time WHERE id = (SELECT max(id) FROM admin_audit_log WHERE target_id LIKE 'update-%')")
                .param("time", time.atOffset(java.time.ZoneOffset.UTC)).update();
    }

    private boolean ordered() throws IOException {
        Path request = requests.resolve("request");
        return Files.exists(request) && Files.readString(request).equals("update") && Files.deleteIfExists(request);
    }

    @Test
    void installsAFinishedVersionOnceAtFive() throws IOException {
        nightly.run(FIVE.minusSeconds(3600));
        assertThat(ordered()).as("um vier").isFalse();
        nightly.run(FIVE);
        assertThat(ordered()).isTrue();
        triedAt(FIVE);
        nightly.run(FIVE.plusSeconds(600));
        assertThat(ordered()).as("kein zweites Mal in derselben Nacht").isFalse();
        for (int night = 1; night < 3; night++) {
            nightly.run(FIVE.plusSeconds(night * 86_400));
            assertThat(ordered()).as("noch ein Versuch in der nächsten Nacht").isTrue();
            triedAt(FIVE.plusSeconds(night * 86_400));
        }
        nightly.run(FIVE.plusSeconds(3 * 86_400));
        assertThat(ordered()).as("nach drei Nächten ist Schluss").isFalse();
        offer("9.9.9", true);
        nightly.run(FIVE.plusSeconds(3 * 86_400));
        assertThat(ordered()).isTrue();
        assertThat(jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE admin_name = 'Spiel' AND target_id LIKE 'update-%'").query(Long.class).single()).isEqualTo(4);
    }

    @Test
    void staysQuietWhenSwitchedOffOrUpToDate() throws IOException {
        offer("0.1.0", false);
        nightly.run(FIVE);
        assertThat(ordered()).isFalse();
        offer("9.9.8", true);
        settings.set("updates.nightly", false);
        nightly.run(FIVE);
        assertThat(ordered()).isFalse();
    }
}
