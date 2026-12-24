package de.leitstellelive.system;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.core.ApiException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.HexFormat;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Auskünfte, die nur root geben kann: Zustand der Dienste, Einrichtung des Servers und Protokolle. Das Backend legt eine
 * Anfrage ab, {@code leitstelle-live info} beantwortet sie. Anders als {@link ServerTasks} ändert das nichts und geht auch,
 * während eine Aufgabe läuft.
 */
@Component
public class ServerInfo {

    /** Protokolle, die sich ansehen lassen. */
    public enum Log { APP, ROUTING, TASK, INSTALL, IMPORT, NGINX }

    private static final Logger log = LoggerFactory.getLogger(ServerInfo.class);
    private static final Duration WAIT = Duration.ofSeconds(8);
    /** Mindestabstand der Anfragen, damit systemd den Dienst nicht wegen zu häufiger Starts sperrt. */
    private static final long SPACING_MILLIS = 300;

    private final ObjectMapper mapper;
    private final Path requests;
    private final Path answer;
    private long last;

    ServerInfo(ObjectMapper mapper, @Value("${app.task-requests}") String requests,
               @Value("${app.task-status}") String status) {
        this.mapper = mapper;
        this.requests = Path.of(requests);
        this.answer = Path.of(status).resolveSibling("info");
    }

    /** Dienste, Adresse, Speicher und Einstellungen des Servers. */
    public JsonNode server() {
        try {
            return mapper.readTree(ask("status"));
        } catch (IOException e) {
            throw unavailable();
        }
    }

    /** Die letzten Zeilen eines Protokolls. */
    public String log(Log source) {
        return ask("log-" + source.name().toLowerCase(java.util.Locale.ROOT));
    }

    private synchronized String ask(String what) {
        if (!Files.isWritable(requests)) {
            throw unavailable();
        }
        String id = HexFormat.of().toHexDigits(ThreadLocalRandom.current().nextLong());
        try {
            Thread.sleep(Math.max(0, last + SPACING_MILLIS - System.currentTimeMillis()));
            last = System.currentTimeMillis();
            Path part = requests.resolve("info.part");
            Files.write(part, (id + " " + what).getBytes(StandardCharsets.US_ASCII));
            Files.move(part, requests.resolve("info"), StandardCopyOption.ATOMIC_MOVE);
            long end = System.nanoTime() + WAIT.toNanos();
            while (System.nanoTime() < end) {
                if (Files.isReadable(answer)) {
                    // Das Protokoll kann fremde Bytes enthalten, deshalb ohne strenge Prüfung der Kodierung.
                    String text = new String(Files.readAllBytes(answer), StandardCharsets.UTF_8);
                    if (text.startsWith(id + "\n")) {
                        return text.substring(id.length() + 1);
                    }
                }
                Thread.sleep(100);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            log.warn("Auskunft des Servers nicht lesbar: {}", e.getMessage());
        }
        throw unavailable();
    }

    private static ApiException unavailable() {
        return ApiException.conflict("Der Server gibt keine Auskunft. Führe dort einmal den Installer mit --repair aus.");
    }
}
