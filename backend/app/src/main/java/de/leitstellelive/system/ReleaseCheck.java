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
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Fragt GitHub nach der neuesten Version. Geladen und installiert wird sie erst von {@code leitstelle-live update}. */
@Component
public class ReleaseCheck {

    /**
     * @param newer ist {@code latest} neuer als die laufende Version?
     * @param notes Änderungen aller Versionen, die auf die laufende folgen, in Markdown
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
            HttpResponse<String> response = get(url);
            JsonNode release = response.statusCode() == 200 ? mapper.readTree(response.body()) : mapper.missingNode();
            String tag = release.path("tag_name").asText();
            if (!VERSION.matcher(tag).matches()) {
                throw ApiException.conflict("GitHub nennt gerade keine Version (Antwort " + response.statusCode() + ").");
            }
            known = new Release(current, tag.replaceFirst("^v", ""), compare(tag, current) > 0,
                    notes(tag, release.path("body").asText()), Instant.parse(release.path("published_at").asText()), Instant.now());
            return known;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException | java.time.format.DateTimeParseException e) {
            // Gleiche Meldung wie bei einer unterbrochenen Abfrage.
        }
        throw ApiException.conflict("GitHub ist gerade nicht erreichbar. Versuche es später noch einmal.");
    }

    private HttpResponse<String> get(String address) throws IOException, InterruptedException {
        return http.send(HttpRequest.newBuilder(URI.create(address)).timeout(Duration.ofSeconds(10))
                .header("Accept", "application/vnd.github+json").build(), HttpResponse.BodyHandlers.ofString());
    }

    /** Auch die Änderungen übersprungener Versionen. Gibt GitHub die Liste nicht her, bleibt es bei der neuesten. */
    private String notes(String latest, String newest) throws InterruptedException {
        List<Changelog.Section> all = new ArrayList<>();
        try {
            HttpResponse<String> response = get(url.replaceFirst("/latest$", "") + "?per_page=100");
            for (JsonNode release : response.statusCode() == 200 ? mapper.readTree(response.body()) : mapper.createArrayNode()) {
                String tag = release.path("tag_name").asText();
                if (!release.path("draft").asBoolean() && !release.path("prerelease").asBoolean() && VERSION.matcher(tag).matches()) {
                    all.add(new Changelog.Section(tag.replaceFirst("^v", ""), release.path("body").asText().strip()));
                }
            }
        } catch (IOException e) {
            return newest;
        }
        List<Changelog.Section> fresh = Changelog.between(all, current, latest).stream().sorted((a, b) -> compare(b.version(), a.version())).toList();
        return fresh.size() < 2 ? newest : Changelog.join(fresh);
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
