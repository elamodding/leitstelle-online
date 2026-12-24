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
 * Aufgaben, für die Systemrechte nötig sind, zum Beispiel Backups, Updates und die Einrichtung der Domain. Das
 * Backend läuft ohne solche Rechte. Es legt nur einen Auftrag ab, den {@code leitstelle-live task} als root prüft und ausführt. Dieser
 * Befehl schreibt auch den Stand, den die Verwaltung hier liest.
 */
@Component
public class ServerTasks {

    public enum State { RUNNING, DONE, FAILED }

    public record Backup(String name, long size, Instant createdAt) {
    }

    /** @param task Name wie in {@code leitstelle-live task}, {@code null} wenn noch nichts lief */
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
    private static final Pattern REGION = Pattern.compile(
            "https://download\\.geofabrik\\.de/[a-z0-9/-]{1,150}-latest\\.osm\\.pbf");
    private static final Pattern DOMAIN = Pattern.compile("([a-z0-9]([a-z0-9-]*[a-z0-9])?\\.)+[a-z]{2,}");
    private static final Pattern EMAIL = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._%+-]*@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    /** Wie {@code INTERNAL_PORTS} im Installer. */
    private static final Set<Integer> INTERNAL_PORTS = Set.of(5432, 6379, 8080, 8990);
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

    /** @param url Ausschnitt von Geofabrik, {@code null} für das bisherige Gebiet */
    public void routing(String url) {
        if (url != null && !REGION.matcher(url).matches()) {
            throw ApiException.badRequest("Das ist kein Ausschnitt von download.geofabrik.de (…-latest.osm.pbf).");
        }
        request(url == null ? "routing" : "routing " + url);
    }

    public void restart() {
        request("restart");
    }

    public void update() {
        request("update");
    }

    /**
     * Richtet Dienste, Webserver und Zertifikat neu ein.
     *
     * @param domain leer für Betrieb über die IP-Adresse
     */
    public void setup(String domain, String email, int port) {
        if (!domain.isEmpty() && (domain.length() > 200 || !DOMAIN.matcher(domain).matches())) {
            throw ApiException.badRequest("Die Domain ist ungültig. Gib sie ohne https:// ein, zum Beispiel spiel.example.de.");
        }
        if (email.isEmpty() ? !domain.isEmpty() : email.length() > 200 || !EMAIL.matcher(email).matches()) {
            throw ApiException.badRequest("Für eine Domain ist eine gültige E-Mail-Adresse nötig.");
        }
        if (port != 80 && (port < 1024 || port > 65535 || INTERNAL_PORTS.contains(port))) {
            throw ApiException.badRequest("Erlaubt sind Port 80 oder ein freier Port von 1024 bis 65535, zum Beispiel 8090.");
        }
        request("setup " + (domain.isEmpty() ? "keine" : domain) + " " + (email.isEmpty() ? "-" : email) + " " + port);
    }

    /** Arbeitsspeicher von Spiel und Routing in GB. */
    public void memory(int app, int routing) {
        request("memory " + app + " " + routing);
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
