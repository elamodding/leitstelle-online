package de.leitstellelive.system;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.core.ApiException;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Fragt GitHub nach der neuesten Version. Geladen und installiert wird sie erst von {@code leitstelle-live update}. */
@Component
public class ReleaseCheck {

    /**
     * @param newer ist {@code latest} neuer als die laufende Version?
     * @param notes Änderungen in Markdown
     */
    public record Release(String current, String latest, boolean newer, String notes, Instant publishedAt,
                          Instant checkedAt) {
    }

    private static final Duration KEEP = Duration.ofMinutes(15);
    private static final Pattern VERSION = Pattern.compile("v?(\\d{1,5})\\.(\\d{1,5})\\.(\\d{1,5})(-.*)?");

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NORMAL).build();
    private final ObjectMapper mapper;
    private final String url;
    private final String current;
    private Release known;

    ReleaseCheck(ObjectMapper mapper, @Value("${app.release-url}") String url, @Value("${app.version}") String current) {
        this.mapper = mapper;
        this.url = url;
        this.current = current;
    }

    /** @param fresh nicht den gemerkten Stand der letzten Minuten verwenden */
    public synchronized Release latest(boolean fresh) {
        if (known != null && !fresh && known.checkedAt.isAfter(Instant.now().minus(KEEP))) {
            return known;
        }
        try {
            HttpResponse<String> response = http.send(HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(10)).header("Accept", "application/vnd.github+json").build(),
                    HttpResponse.BodyHandlers.ofString());
            JsonNode release = response.statusCode() == 200 ? mapper.readTree(response.body()) : mapper.missingNode();
            String tag = release.path("tag_name").asText();
            if (!VERSION.matcher(tag).matches()) {
                throw ApiException.conflict("GitHub nennt gerade keine Version (Antwort " + response.statusCode() + ").");
            }
            known = new Release(current, tag.replaceFirst("^v", ""), compare(tag, current) > 0,
                    release.path("body").asText(), Instant.parse(release.path("published_at").asText()), Instant.now());
            return known;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | java.time.format.DateTimeParseException e) {
            // Gleiche Meldung wie bei einer unterbrochenen Abfrage.
        }
        throw ApiException.conflict("GitHub ist gerade nicht erreichbar. Versuche es später noch einmal.");
    }

    /** Vergleicht Versionen der Form 1.2.3. Eine Vorabversion (1.2.3-SNAPSHOT) liegt vor der fertigen. */
    public static int compare(String a, String b) {
        Matcher left = VERSION.matcher(a);
        Matcher right = VERSION.matcher(b);
        if (!left.matches() || !right.matches()) {
            return 0;
        }
        for (int i = 1; i <= 3; i++) {
            int order = Integer.compare(Integer.parseInt(left.group(i)), Integer.parseInt(right.group(i)));
            if (order != 0) {
                return order;
            }
        }
        return Boolean.compare(left.group(4) == null, right.group(4) == null);
    }
}
