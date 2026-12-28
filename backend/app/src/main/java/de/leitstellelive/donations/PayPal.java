package de.leitstellelive.donations;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.ShortCache;
import de.leitstellelive.site.Subsites;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Array;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Spenden über PayPal. Der Spender bestätigt den Betrag bei PayPal, danach löst das Spiel die Zahlung aus. Das Geld geht direkt auf das PayPal-Konto des
 * Owners. PayPal nennt in der Antwort auch den Spender, das Spiel liest davon nur Stand und Betrag und speichert nichts.
 */
@Service
public class PayPal {

    /** @param test Übungsumgebung von PayPal, dort fließt kein Geld, @param brand Name auf der Seite von PayPal, @param amounts Vorschläge in ganzen Euro */
    public record Config(boolean active, boolean test, String clientId, String secret, String brand, List<Integer> amounts) {

        /** Ohne Secret, damit es in keinem Protokoll landet. */
        @Override
        public String toString() {
            return "Config[" + active + ", " + test + ", " + clientId + "]";
        }
    }

    /** Was Besucher brauchen. */
    public record Offer(boolean test, List<Integer> amounts, int least, int most) {
    }

    /** DONE = angekommen, PENDING = bezahlt, aber noch nicht gutgeschrieben, DECLINED = nicht abgebucht, OPEN = bei PayPal nie bestätigt, ACTION = PayPal braucht noch eine Freigabe. */
    public enum Status { DONE, PENDING, DECLINED, OPEN, ACTION }

    /** @param cents Betrag laut PayPal, fehlt ohne Zahlung, @param url Seite bei PayPal für die Freigabe, nur bei ACTION */
    public record Result(Status status, Long cents, String url) {
    }

    private record Answer(int status, JsonNode body) {

        /** Der genaue Grund einer Ablehnung, zum Beispiel ORDER_NOT_APPROVED. */
        String issue() {
            return body.path("details").path(0).path("issue").asText(body.path("name").asText());
        }
    }

    private record Token(Config config, String value, Instant until) {
    }

    /** In Cent. */
    static final int LEAST = 100;
    static final int MOST = 100_000;
    private static final Config NONE = new Config(false, false, "", "", "Leitstelle-Live", List.of(5, 10, 25));
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9_-]{20,200}");
    private static final Pattern ORDER = Pattern.compile("[A-Z0-9]{8,36}");
    private static final List<String> UNCONFIRMED = List.of("ORDER_NOT_APPROVED", "PAYER_ACTION_REQUIRED");
    private static final Logger LOG = LoggerFactory.getLogger(PayPal.class);

    private final JdbcClient db;
    private final ObjectMapper mapper;
    private final Subsites sites;
    private final String liveUrl;
    private final String testUrl;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ShortCache<Config> cache = new ShortCache<>(this::load);
    private volatile Token token;

    PayPal(JdbcClient db, ObjectMapper mapper, Subsites sites, @Value("${app.paypal-url}") String liveUrl, @Value("${app.paypal-test-url}") String testUrl) {
        this.db = db;
        this.mapper = mapper;
        this.sites = sites;
        this.liveUrl = liveUrl;
        this.testUrl = testUrl;
    }

    public Config current() {
        return cache.get();
    }

    private Config load() {
        return db.sql("SELECT active, test, client_id, secret, brand, amounts FROM donation_paypal").query((rs, i) -> {
            Array amounts = rs.getArray("amounts");
            return new Config(rs.getBoolean("active"), rs.getBoolean("test"), rs.getString("client_id"), rs.getString("secret"), rs.getString("brand"), List.of((Integer[]) amounts.getArray()));
        }).optional().orElse(NONE);
    }

    /** Ob Besucher mit PayPal spenden können. Ohne Adresse der Spendenseite fände PayPal nicht zurück. */
    public boolean ready() {
        return current().active && sites.url(Subsites.DONATION).isPresent();
    }

    public Offer offer() {
        Config config = current();
        return ready() ? new Offer(config.test, config.amounts, LEAST, MOST) : null;
    }

    /** Prüft Angaben und Zugang, auch bei PayPal selbst. Ein leeres Secret behält das gespeicherte, solange Client-ID und Umgebung dieselben sind. */
    public Config check(Config wanted) {
        Config before = current();
        String id = wanted.clientId == null ? "" : wanted.clientId.strip();
        String secret = wanted.secret == null ? "" : wanted.secret.strip();
        String brand = wanted.brand == null ? "" : wanted.brand.strip();
        if (brand.isEmpty() || brand.length() > 60) {
            throw ApiException.badRequest("Der Name auf der Seite von PayPal hat 1 bis 60 Zeichen.");
        }
        List<Integer> amounts = wanted.amounts == null ? List.of() : wanted.amounts;
        if (amounts.size() > 6 || amounts.stream().anyMatch(a -> a == null || a * 100L < LEAST || a * 100L > MOST)) {
            throw ApiException.badRequest("Höchstens sechs Vorschläge, jeder zwischen 1 und 1.000 Euro.");
        }
        if (secret.isEmpty() && id.equals(before.clientId) && wanted.test == before.test) {
            secret = before.secret;
        }
        if (!KEY.matcher(id).matches()) {
            throw ApiException.badRequest("Das sieht nicht nach einer Client-ID von PayPal aus.");
        }
        if (secret.isEmpty()) {
            throw ApiException.badRequest("Trag auch das Secret ein. Es gehört zur Client-ID und ist in der Testumgebung ein anderes.");
        }
        if (!KEY.matcher(secret).matches()) {
            throw ApiException.badRequest("Das sieht nicht nach einem Secret von PayPal aus.");
        }
        Config config = new Config(wanted.active, wanted.test, id, secret, brand, amounts.stream().distinct().sorted().toList());
        if (config.active && sites.url(Subsites.DONATION).isEmpty()) {
            throw ApiException.conflict("Trag zuerst die Adresse der Spendenseite ein. Dorthin schickt PayPal die Spender zurück.");
        }
        if (config.active) {
            fresh(config);
        }
        return config;
    }

    public void save(Config config) {
        db.sql("INSERT INTO donation_paypal (active, test, client_id, secret, brand, amounts) VALUES (:active, :test, :id, :secret, :brand, :amounts) "
                        + "ON CONFLICT (id) DO UPDATE SET active = excluded.active, test = excluded.test, client_id = excluded.client_id, secret = excluded.secret, "
                        + "brand = excluded.brand, amounts = excluded.amounts")
                .param("active", config.active).param("test", config.test).param("id", config.clientId).param("secret", config.secret)
                .param("brand", config.brand).param("amounts", config.amounts.toArray(Integer[]::new)).update();
        cache.forget();
    }

    /** Vergisst auch den Zugang. */
    public void remove() {
        db.sql("DELETE FROM donation_paypal").update();
        cache.forget();
        token = null;
    }

    /** Legt die Zahlung bei PayPal an. @return Seite bei PayPal, auf der der Spender sie bestätigt */
    String begin(long cents) {
        if (cents < LEAST || cents > MOST) {
            throw ApiException.badRequest("Möglich sind 1 bis 1.000 Euro.");
        }
        Config config = current();
        String site = sites.url(Subsites.DONATION).orElse(null);
        if (!config.active || site == null) {
            throw ApiException.conflict("Mit PayPal kannst du hier zurzeit nicht spenden.");
        }
        Map<String, Object> value = Map.of("currency_code", "EUR", "value", BigDecimal.valueOf(cents, 2).toPlainString());
        Map<String, Object> total = Map.of("currency_code", "EUR", "value", value.get("value"), "breakdown", Map.of("item_total", value));
        Map<String, Object> unit = Map.of("description", "Freiwillige Spende ohne Gegenleistung", "amount", total,
                "items", List.of(Map.of("name", "Freiwillige Spende", "quantity", "1", "unit_amount", value, "category", "DONATION")));
        Map<String, Object> look = Map.of("brand_name", config.brand, "locale", "de-DE", "shipping_preference", "NO_SHIPPING", "user_action", "PAY_NOW",
                "return_url", site + "/?paypal=fertig", "cancel_url", site + "/?paypal=abbruch");
        Answer answer = ask(config, "POST", "/v2/checkout/orders", UUID.randomUUID().toString(),
                Map.of("intent", "CAPTURE", "purchase_units", List.of(unit), "payment_source", Map.of("paypal", Map.of("experience_context", look))));
        if (answer.status / 100 == 2) {
            String page = page(answer);
            if (page != null) {
                return page;
            }
        }
        LOG.warn("PayPal legt keine Zahlung an: {} {}", answer.status, answer.issue());
        throw unavailable("PayPal nimmt die Spende gerade nicht an. Bitte versuch es später noch einmal.");
    }

    /** Löst die bestätigte Zahlung aus. Lässt sich beliebig oft wiederholen, abgebucht wird nur einmal. */
    Result finish(String order) {
        if (order == null || !ORDER.matcher(order).matches()) {
            throw ApiException.badRequest("Diese Adresse von PayPal ist unvollständig.");
        }
        Config config = current();
        // Auch nach dem Schließen der Seite: Wer bei PayPal schon bestätigt hat, soll eine klare Antwort bekommen.
        if (config.secret.isEmpty()) {
            throw ApiException.conflict("Mit PayPal kannst du hier zurzeit nicht spenden.");
        }
        String path = "/v2/checkout/orders/" + order;
        Answer answer = ask(config, "POST", path + "/capture", "spende-" + order, Map.of());
        if (answer.status == 422 && UNCONFIRMED.contains(answer.issue())) {
            // Mit derselben Kennung könnte PayPal die alte Antwort wiederholen, obwohl der Spender inzwischen bestätigt hat. Abgebucht wurde bis hier nichts.
            answer = ask(config, "POST", path + "/capture", UUID.randomUUID().toString(), Map.of());
        }
        if (answer.status == 422 && answer.issue().equals("ORDER_ALREADY_CAPTURED")) {
            answer = ask(config, "GET", path, null, null);
        }
        if (answer.status == 422) {
            switch (answer.issue()) {
                case "ORDER_NOT_APPROVED", "PAYER_ACTION_REQUIRED" -> {
                    String page = answer.issue().equals("PAYER_ACTION_REQUIRED") ? page(answer) : null;
                    return new Result(page == null ? Status.OPEN : Status.ACTION, null, page);
                }
                case "PAYMENT_DENIED", "INSTRUMENT_DECLINED", "TRANSACTION_REFUSED", "PAYER_CANNOT_PAY" -> {
                    return new Result(Status.DECLINED, null, null);
                }
                default -> { }
            }
        }
        if (answer.status == 404) {
            throw ApiException.notFound("PayPal kennt diesen Vorgang nicht mehr. Ob etwas abgebucht wurde, siehst du in deinem PayPal-Konto.");
        }
        JsonNode capture = answer.body.path("purchase_units").path(0).path("payments").path("captures").path(0);
        Status status = switch (capture.path("status").asText()) {
            case "COMPLETED", "PARTIALLY_REFUNDED", "REFUNDED" -> Status.DONE;
            case "PENDING" -> Status.PENDING;
            case "DECLINED", "FAILED" -> Status.DECLINED;
            default -> null;
        };
        if (answer.status / 100 != 2 || status == null) {
            LOG.warn("PayPal schließt eine Zahlung nicht ab: {} {}", answer.status, answer.issue());
            throw unavailable("PayPal hat die Spende noch nicht bestätigt. Versuch es gleich noch einmal, doppelt abgebucht wird nichts. Klappt es weiter nicht, sieh in deinem PayPal-Konto nach, ob etwas abgebucht wurde.");
        }
        if (status == Status.PENDING) {
            // Manchmal muss der Owner selbst etwas tun, zum Beispiel sein Konto bestätigen.
            LOG.info("PayPal hält eine Spende zurück: {}", capture.path("status_details").path("reason").asText());
        }
        return new Result(status, status == Status.DECLINED ? null : new BigDecimal(capture.path("amount").path("value").asText("0")).movePointRight(2).longValue(), null);
    }

    /** Seite bei PayPal, auf der der Spender zustimmt. */
    private static String page(Answer answer) {
        for (JsonNode link : answer.body.path("links")) {
            if (List.of("payer-action", "approve").contains(link.path("rel").asText()) && trusted(link.path("href").asText())) {
                return link.get("href").asText();
            }
        }
        return null;
    }

    private Answer ask(Config config, String method, String path, String once, Object body) {
        Answer answer = ask(config, access(config), method, path, once, body);
        if (answer.status != 401) {
            return answer;
        }
        // PayPal hat den Zugang vor der Zeit verfallen lassen.
        token = null;
        return ask(config, access(config), method, path, once, body);
    }

    private Answer ask(Config config, String access, String method, String path, String once, Object body) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url(config) + path)).header("Authorization", "Bearer " + access)
                .header("Content-Type", "application/json").header("Prefer", "return=representation");
        if (once != null) {
            request.header("PayPal-Request-Id", once);
        }
        try {
            return send(request.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body))));
        } catch (IOException e) {
            LOG.warn("PayPal antwortet nicht: {}", e.toString());
            throw unavailable("PayPal antwortet gerade nicht. Versuch es gleich noch einmal, doppelt abgebucht wird nichts.");
        }
    }

    /** Stimmt der Zugang nicht mehr, liegt das am Owner. Der Spender soll seinen Vorgang behalten und es später noch einmal versuchen können. */
    private String access(Config config) {
        try {
            return token(config);
        } catch (ApiException e) {
            throw e.status() == HttpStatus.CONFLICT ? unavailable("Die Verbindung zu PayPal klappt gerade nicht. Bitte versuch es später noch einmal, doppelt abgebucht wird nichts.") : e;
        }
    }

    private String token(Config config) {
        Token now = token;
        return now != null && now.config.equals(config) && now.until.isAfter(Instant.now()) ? now.value : fresh(config);
    }

    private String fresh(Config config) {
        String login = Base64.getEncoder().encodeToString((config.clientId + ":" + config.secret).getBytes(StandardCharsets.UTF_8));
        Answer answer;
        try {
            answer = send(HttpRequest.newBuilder(URI.create(url(config) + "/v1/oauth2/token")).header("Authorization", "Basic " + login)
                    .header("Content-Type", "application/x-www-form-urlencoded").POST(HttpRequest.BodyPublishers.ofString("grant_type=client_credentials")));
        } catch (IOException e) {
            LOG.warn("PayPal antwortet nicht: {}", e.toString());
            throw unavailable("PayPal antwortet gerade nicht. Bitte versuch es gleich noch einmal.");
        }
        String value = answer.body.path("access_token").asText();
        if (answer.status != 200 || value.isEmpty()) {
            LOG.warn("PayPal lehnt den Zugang der Spendenseite ab: {}", answer.status);
            throw answer.status == 401 || answer.status == 400
                    ? ApiException.conflict("PayPal lehnt den Zugang ab. Passen Client-ID und Secret zusammen und zur gewählten Umgebung?")
                    : unavailable("PayPal antwortet gerade nicht richtig. Bitte versuch es später noch einmal.");
        }
        token = new Token(config, value, Instant.now().plusSeconds(Math.max(0, answer.body.path("expires_in").asLong() - 120)));
        return value;
    }

    private Answer send(HttpRequest.Builder request) throws IOException {
        try {
            HttpResponse<String> answer = http.send(request.timeout(Duration.ofSeconds(12)).build(), HttpResponse.BodyHandlers.ofString());
            JsonNode body;
            try {
                body = mapper.readTree(answer.body());
            } catch (IOException e) {
                // Bei Störungen kommt statt JSON eine Webseite. Dann entscheidet allein der Status.
                body = mapper.missingNode();
            }
            return new Answer(answer.statusCode(), body);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("unterbrochen", e);
        }
    }

    private String url(Config config) {
        return config.test ? testUrl : liveUrl;
    }

    /** Spender landen nur auf Seiten von PayPal. */
    private static boolean trusted(String url) {
        try {
            URI uri = URI.create(url);
            return "https".equals(uri.getScheme()) && uri.getHost() != null && uri.getHost().endsWith(".paypal.com") && uri.getUserInfo() == null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static ApiException unavailable(String message) {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, message);
    }
}
