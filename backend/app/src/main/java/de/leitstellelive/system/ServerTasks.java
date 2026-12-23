package de.leitstellelive.system;

import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.core.ApiException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Aufgaben, für die Systemrechte nötig sind: Backups, Wiederherstellung, Hard-Reset, Neuimport der Straßendaten. Das
 * Backend läuft ohne solche Rechte. Es legt nur einen Auftrag ab, den {@code leitstelle-live task} als root prüft und ausführt. Dieser
 * Befehl schreibt auch den Stand, den die Verwaltung hier liest.
 */
@Component
public class ServerTasks {

    public enum State { RUNNING, DONE, FAILED }

    public record Backup(String name, long size, Instant createdAt) {
    }

    /** @param task backup, restore, reset oder routing, {@code null} wenn noch nichts lief */
    public record Status(String task, State state, String message, Instant startedAt, Instant finishedAt,
                         List<Backup> backups) {
    }

    /**
     * @param available die Einrichtung durch den Installer ist vorhanden
     * @param busy      zurzeit geht kein neuer Auftrag
     * @param waiting   ein Auftrag wartet auf seinen Start
     */
    public record Overview(boolean available, boolean busy, boolean waiting, Status status) {
    }

    private static final Logger log = LoggerFactory.getLogger(ServerTasks.class);
    private static final Pattern BACKUP = Pattern.compile("db-\\d{4}-\\d{2}-\\d{2}_\\d{6}\\.dump");
    /** Danach gilt eine Aufgabe als abgestürzt, ein neuer Auftrag ist wieder möglich. */
    private static final Duration MAX_RUN = Duration.ofHours(24);

    private final ObjectMapper mapper;
    private final Path requests;
    private final Path status;

    ServerTasks(ObjectMapper mapper, @Value("${app.task-requests}") String requests,
                @Value("${app.task-status}") String status) {
        this.mapper = mapper;
        this.requests = Path.of(requests);
        this.status = Path.of(status);
    }

    public Overview overview() {
        if (!Files.isWritable(requests) || !Files.isReadable(status)) {
            return new Overview(false, false, false, null);
        }
        try {
            boolean waiting = Files.exists(requests.resolve("request"));
            Status now = mapper.readValue(status.toFile(), Status.class);
            boolean running = now.state == State.RUNNING && now.startedAt != null
                    && now.startedAt.isAfter(Instant.now().minus(MAX_RUN));
            return new Overview(true, waiting || running, waiting, now);
        } catch (IOException e) {
            log.warn("Stand der Serveraufgaben nicht lesbar: {}", e.getMessage());
            return new Overview(false, false, false, null);
        }
    }

    public void backup() {
        request("backup");
    }

    public void routing() {
        request("routing");
    }

    public void restore(String name) {
        if (!BACKUP.matcher(name).matches() || overview().status == null
                || overview().status.backups.stream().noneMatch(b -> b.name.equals(name))) {
            throw ApiException.notFound("Dieses Backup gibt es nicht.");
        }
        request("restore " + name);
    }

    public void reset(Set<HardReset.Part> parts) {
        request("reset " + parts.stream().map(HardReset.Part::key).collect(Collectors.joining(",")));
    }

    private synchronized void request(String text) {
        Overview now = overview();
        if (!now.available) {
            throw ApiException.conflict("Auf diesem Server ist das nicht eingerichtet. Nutze den Befehl leitstelle-live.");
        }
        if (now.busy) {
            throw ApiException.conflict("Es läuft schon eine Aufgabe. Warte, bis sie fertig ist.");
        }
        try {
            // Erst vollständig schreiben, dann umbenennen, damit nie ein halber Auftrag gelesen wird.
            Path part = requests.resolve("request.part");
            Files.write(part, text.getBytes(StandardCharsets.US_ASCII));
            Files.move(part, requests.resolve("request"), StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            log.error("Auftrag nicht gespeichert", e);
            throw ApiException.conflict("Der Auftrag ließ sich nicht speichern.");
        }
    }
}
