package de.leitstellelive.site;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.users.SiteAddress;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * Websites neben dem Spiel, jede unter eigener Adresse, aber vom selben Server. Ohne Eintrag gilt die Subdomain mit ihrem Namen. Im Spiel steht der Link
 * erst, wenn die Adresse wirklich hierher führt.
 */
@Service
public class Subsites {

    /** {@code AUTO} prüft selbst, ob die Adresse erreichbar ist. */
    public enum Shown { AUTO, ON, OFF }

    /**
     * @param typed     eingetragene Adresse, leer für die Subdomain
     * @param url       die gültige Adresse, {@code null}, solange keine bekannt ist
     * @param reachable Ergebnis der letzten Prüfung, {@code null} vor der ersten
     * @param problem   warum sie nicht erreichbar ist
     * @param linked    der Link steht gerade im Spiel
     */
    public record State(String key, String typed, Shown shown, String url, Boolean reachable, String problem, Instant checkedAt, boolean linked) {
    }

    private record Checked(String url, boolean reachable, String problem, Instant at) {
    }

    public static final String FORUM = "forum";
    public static final String WIKI = "wiki";
    public static final String NEWS = "news";
    public static final String DONATION = "donation";
    /** Alle Websites, die es gibt. Der Installer kennt dieselbe Liste. */
    public static final List<String> KEYS = List.of(FORUM, WIKI, NEWS, DONATION);
    private static final Pattern ADDRESS = Pattern.compile("https?://[A-Za-z0-9.-]+(:\\d{1,5})?");
    private static final Duration KEEP = Duration.ofMinutes(30);
    /** Eine gescheiterte Prüfung gilt kürzer, denn gleich nach dem Start ist oft nur der Webserver noch nicht so weit. */
    private static final Duration RETRY = Duration.ofMinutes(5);

    private final GameSettings settings;
    private final SiteAddress game;
    /** Daran erkennt dieser Server seine eigene Antwort. */
    private final String mark = UUID.randomUUID().toString();
    private final Map<String, Checked> checks = new ConcurrentHashMap<>();
    private final Map<String, CompletableFuture<Void>> running = new ConcurrentHashMap<>();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build();

    Subsites(GameSettings settings, SiteAddress game) {
        this.settings = settings;
        this.game = game;
    }

    String mark() {
        return mark;
    }

    /** Adresse ohne Schrägstrich am Ende. */
    public Optional<String> url(String key) {
        String typed = settings.get("sites." + key + ".address").asText();
        return typed.isEmpty() ? game.known().flatMap(u -> derive(u, key)) : Optional.of(typed);
    }

    /** Aus {@code https://www.spiel.de} wird {@code https://forum.spiel.de}. Zu einer reinen IP-Adresse gibt es keine Subdomain. */
    static Optional<String> derive(String game, String key) {
        URI uri = URI.create(game);
        String host = uri.getHost();
        if (host == null || host.matches("[0-9.]+") || !host.contains(".")) {
            return Optional.empty();
        }
        return Optional.of(uri.getScheme() + "://" + key + "." + host.replaceFirst("^www\\.", ""));
    }

    /** Schon beim Start, sonst fehlte der Link in der Meldung zum Update, die der Bot gleich danach schreibt. */
    @EventListener(ApplicationReadyEvent.class)
    void warmUp() {
        KEYS.forEach(this::linked);
    }

    /** Für den Link im Spiel. Wartet nie auf die Prüfung. */
    public Optional<String> linked(String key) {
        // Anders als die übrigen ist die Spendenseite ab Werk geschlossen und dann auch nicht verlinkt.
        if (key.equals(DONATION) && !settings.getBoolean("donation.open")) {
            return Optional.empty();
        }
        Shown shown = shown(key);
        Optional<String> url = url(key);
        if (shown != Shown.AUTO || url.isEmpty()) {
            return shown == Shown.OFF ? Optional.empty() : url;
        }
        Checked last = checks.get(key);
        if (last == null || !last.url.equals(url.get()) || last.at.plus(last.reachable ? KEEP : RETRY).isBefore(Instant.now())) {
            running.computeIfAbsent(key, k -> CompletableFuture.runAsync(() -> check(k)).whenComplete((v, e) -> running.remove(k)));
        }
        return url.filter(u -> last != null && last.reachable && last.url.equals(u));
    }

    private Shown shown(String key) {
        return Shown.valueOf(settings.get("sites." + key + ".shown").asText());
    }

    public State state(String key) {
        String url = url(key).orElse(null);
        Checked last = checks.get(key);
        Checked now = last == null || !last.url.equals(url) ? null : last;
        return new State(key, settings.get("sites." + key + ".address").asText(), shown(key), url, now == null ? null : now.reachable,
                now == null ? null : now.problem, now == null ? null : now.at, linked(key).isPresent());
    }

    public void save(String key, String address, Shown shown) {
        String typed = address == null ? "" : address.strip().replaceAll("/+$", "");
        if (!typed.isEmpty() && (typed.length() > 200 || !ADDRESS.matcher(typed).matches())) {
            throw ApiException.badRequest("Die Adresse sieht so aus: https://" + key + ".example.de");
        }
        if (shown == null) {
            throw ApiException.badRequest("Wähle, wann der Link im Spiel steht.");
        }
        settings.set("sites." + key + ".address", typed);
        settings.set("sites." + key + ".shown", shown.name());
        checks.remove(key);
    }

    /** Fragt die eigene Adresse von außen ab. Dauert bis zu zehn Sekunden. */
    public State check(String key) {
        url(key).ifPresent(url -> checks.put(key, ask(url)));
        return state(key);
    }

    private Checked ask(String url) {
        String problem;
        try {
            HttpResponse<String> answer = http.send(HttpRequest.newBuilder(URI.create(url + "/api/v1/site/mark")).timeout(Duration.ofSeconds(8)).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            if (answer.statusCode() == 200 && answer.body().strip().equals(mark)) {
                return new Checked(url, true, null, Instant.now());
            }
            problem = "Unter dieser Adresse antwortet etwas anderes als dieses Spiel. Zeigt der DNS-Eintrag auf diesen Server, und leitet ein vorgeschalteter Proxy sie hierher?";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            problem = "Die Prüfung wurde unterbrochen.";
        } catch (javax.net.ssl.SSLException e) {
            problem = "Das Zertifikat passt nicht. Wähle unter „Server und KI“ → „Domain und HTTPS“ → „Neu einrichten und reparieren“, dann holt der Server es für die neue Adresse.";
        } catch (IOException | IllegalArgumentException e) {
            problem = "Die Adresse ist nicht erreichbar. Fehlt noch der DNS-Eintrag? Zeigt er auf diesen Server, richtet „Server und KI“ → „Domain und HTTPS“ → „Neu einrichten und reparieren“ sie ein.";
        }
        return new Checked(url, false, problem, Instant.now());
    }
}
