package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import de.leitstellelive.donations.PayPal;
import de.leitstellelive.users.Role;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;

/** Spenden mit PayPal, das hier ein kleiner Server im Test spielt. */
class PayPalTest extends AdminFixtures {

    private static final String ROOT = "/api/v1/admin/donation";
    private static final String SITE = "https://donation.example.org";
    private static final String ID = "AY-nur-fuer-tests-client";
    private static final String SECRET = "EK-nur-fuer-tests-kein-secret";
    private static final String ORDER = "5O190127TN364715T";
    private static final String DONOR = "spender@example.org";

    @Autowired
    PayPal paypal;
    @Autowired
    StringRedisTemplate redis;
    @Value("${app.paypal-url}")
    private String url;
    private final ObjectMapper mapper = new ObjectMapper();
    private HttpServer server;
    private Client owner;
    /** Wie PayPal beim Auslösen antwortet. */
    private volatile int status = 201;
    private volatile String capture = "COMPLETED";
    private volatile String issue;
    private volatile String forward = "https://www.paypal.com/checkoutnow?token=" + ORDER;
    private volatile JsonNode created;
    private volatile String once;
    private volatile String again;
    private volatile String begun;
    private volatile String refused = "";
    private volatile String expired = "";
    private final AtomicInteger tokens = new AtomicInteger();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), URI.create(url).getPort()), 0);
        String login = "Basic " + Base64.getEncoder().encodeToString((ID + ":" + SECRET).getBytes(StandardCharsets.UTF_8));
        server.createContext("/v1/oauth2/token", e -> {
            boolean fits = !refused.equals(ID) && login.equals(e.getRequestHeaders().getFirst("Authorization"));
            answer(e, fits ? 200 : 401, fits ? "{\"access_token\":\"zugang-" + tokens.incrementAndGet() + "\",\"expires_in\":30000}" : "{\"error\":\"invalid_client\"}");
        });
        server.createContext("/v2/checkout/orders", e -> {
            String access = e.getRequestHeaders().getFirst("Authorization");
            if (!access.startsWith("Bearer zugang-") || access.equals(expired)) {
                answer(e, 401, "{\"name\":\"AUTHENTICATION_FAILURE\"}");
            } else if (e.getRequestURI().getPath().endsWith("/orders")) {
                begun = e.getRequestHeaders().getFirst("PayPal-Request-Id");
                created = mapper.readTree(e.getRequestBody().readAllBytes());
                answer(e, 200, "{\"id\":\"" + ORDER + "\",\"status\":\"PAYER_ACTION_REQUIRED\",\"links\":[{\"rel\":\"self\",\"href\":\"https://api-m.paypal.com/x\"},{\"rel\":\"payer-action\",\"href\":\"" + forward + "\"}]}");
            } else if (e.getRequestMethod().equals("POST") && issue != null) {
                String key = e.getRequestHeaders().getFirst("PayPal-Request-Id");
                once = key.contains(ORDER) ? key : once;
                again = key.contains(ORDER) ? null : key;
                answer(e, status, "{\"name\":\"UNPROCESSABLE_ENTITY\",\"details\":[{\"issue\":\"" + issue + "\"}],\"links\":[{\"rel\":\"payer-action\",\"href\":\"" + forward + "\"}]}");
            } else {
                answer(e, e.getRequestMethod().equals("POST") ? status : 200, "{\"id\":\"" + ORDER + "\",\"status\":\"COMPLETED\",\"payer\":{\"email_address\":\"" + DONOR + "\"},"
                        + "\"purchase_units\":[{\"payments\":{\"captures\":[{\"status\":\"" + capture + "\",\"amount\":{\"currency_code\":\"EUR\",\"value\":\"12.50\"}}]}}]}");
            }
        });
        server.start();
        settings.set("sites.donation.address", SITE);
        redis.delete(redis.keys("leitstelle:rate:donation*"));
        owner = admin(Role.OWNER);
    }

    @AfterEach
    void stop() {
        server.stop(0);
        paypal.remove();
        for (String key : List.of("donation.open", "donation.page", "sites.donation.address")) {
            settings.set(key, settings.standard(key));
        }
    }

    private static void answer(HttpExchange exchange, int status, String body) throws IOException {
        exchange.getRequestBody().readAllBytes();
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    private static Map<String, Object> access(boolean active, String secret) {
        return new HashMap<>(Map.of("active", active, "test", false, "clientId", ID, "secret", secret, "brand", "Leitstelle-Live", "amounts", List.of(25, 5, 10, 5)));
    }

    private Response configure(Client client, Map<String, Object> body) {
        return client.send("PUT", ROOT + "/paypal", body, true);
    }

    private Response page(boolean open) {
        return owner.send("PUT", ROOT, Map.of("open", open, "page", Map.of("text", "Hilf mit", "operator", "Erika Beispiel", "receipts", false, "ways", List.of())), true);
    }

    private Response begin(long cents) {
        return new Client().post("/api/v1/donation/paypal", Map.of("cents", cents));
    }

    private Response finish() {
        return new Client().post("/api/v1/donation/paypal/finish", Map.of("order", ORDER));
    }

    @Test
    void aVisitorDonatesAndTheGameKeepsNothing() {
        assertThat(page(true).status()).as("noch kein Weg").isEqualTo(400);
        ok(configure(owner, access(true, SECRET)));
        ok(page(true));
        JsonNode offer = new Client().get("/api/v1/donation").body().get("paypal");
        assertThat(offer.get("amounts").toString()).isEqualTo("[5,10,25]");
        assertThat(offer.toString()).doesNotContain(ID, SECRET);

        Response forwarded = begin(1250);
        ok(forwarded);
        assertThat(forwarded.body().get("url").asText()).isEqualTo(forward);
        assertThat(begun).as("PayPal erwartet eine Kennung").isNotBlank();
        assertThat(created.get("intent").asText()).isEqualTo("CAPTURE");
        assertThat(created.at("/purchase_units/0/amount/value").asText()).isEqualTo("12.50");
        assertThat(created.at("/purchase_units/0/amount/breakdown/item_total/value").asText()).isEqualTo("12.50");
        assertThat(created.at("/purchase_units/0/items/0/category").asText()).isEqualTo("DONATION");
        JsonNode look = created.at("/payment_source/paypal/experience_context");
        assertThat(look.get("shipping_preference").asText()).isEqualTo("NO_SHIPPING");
        assertThat(look.get("return_url").asText()).isEqualTo(SITE + "/?paypal=fertig");

        Response done = finish();
        ok(done);
        assertThat(done.body().toString()).isEqualTo("{\"status\":\"DONE\",\"cents\":1250}");
        capture = "PENDING";
        assertThat(finish().body().get("status").asText()).isEqualTo("PENDING");
        assertThat(db.sql("SELECT count(*) FROM admin_audit_log WHERE concat(before_json, after_json) LIKE '%" + DONOR + "%'").query(Long.class).single()).isZero();
        assertThat(tokens.get()).as("ein Zugang für alle Anfragen").isEqualTo(1);
    }

    @Test
    void everyAnswerOfPayPalLeadsToAClearResult() {
        ok(configure(owner, access(true, SECRET)));
        ok(page(true));
        status = 422;
        issue = "ORDER_NOT_APPROVED";
        assertThat(finish().body().toString()).isEqualTo("{\"status\":\"OPEN\"}");
        String first = once;
        assertThat(again).as("nach einer Bestätigung zählt keine alte Antwort").isNotBlank();
        issue = "PAYER_ACTION_REQUIRED";
        assertThat(finish().body().toString()).isEqualTo("{\"status\":\"ACTION\",\"url\":\"" + forward + "\"}");
        forward = "https://paypal.example.org/";
        assertThat(finish().body().toString()).isEqualTo("{\"status\":\"OPEN\"}");
        issue = "PAYMENT_DENIED";
        assertThat(finish().body().toString()).isEqualTo("{\"status\":\"DECLINED\"}");
        issue = "INSTRUMENT_DECLINED";
        assertThat(finish().body().toString()).isEqualTo("{\"status\":\"DECLINED\"}");
        assertThat(once).as("eine Wiederholung bucht nicht doppelt ab").isEqualTo(first).contains(ORDER);
        issue = "ORDER_ALREADY_CAPTURED";
        assertThat(finish().body().toString()).isEqualTo("{\"status\":\"DONE\",\"cents\":1250}");
        issue = "ETWAS_NEUES";
        assertThat(finish().status()).isEqualTo(503);
        status = 404;
        assertThat(finish().status()).isEqualTo(404);
        issue = null;
        status = 201;
        capture = "DECLINED";
        assertThat(finish().body().toString()).isEqualTo("{\"status\":\"DECLINED\"}");
        assertThat(new Client().post("/api/v1/donation/paypal/finish", Map.of("order", "../../v1")).status()).isEqualTo(400);
        assertThat(new Client().post("/api/v1/donation/paypal/finish", Map.of()).status()).isEqualTo(400);

        capture = "COMPLETED";
        expired = "Bearer zugang-" + tokens.get();
        ok(finish());
        assertThat(tokens.get()).as("abgelaufener Zugang wird erneuert").isEqualTo(2);
        ok(page(false));
        assertThat(finish().status()).as("wer schon bestätigt hat, bekommt eine Antwort").isEqualTo(200);
        assertThat(begin(500).status()).isEqualTo(403);
        ok(page(true));
        for (long cents : new long[] {0, 99, -500, 100_001}) {
            assertThat(begin(cents).status()).isEqualTo(400);
        }
        for (String elsewhere : List.of("https://paypal.example.org/", "http://www.paypal.com/", "https://www.paypal.com@example.org/")) {
            forward = elsewhere;
            assertThat(begin(500).status()).as(elsewhere).isEqualTo(503);
        }
        expired = "Bearer zugang-" + tokens.get();
        refused = ID;
        Response kept = finish();
        assertThat(kept.status()).as("der Spender behält seinen Vorgang").isEqualTo(503);
        assertThat(kept.body().toString()).doesNotContain("Secret");
        server.stop(0);
        assertThat(finish().status()).isEqualTo(503);
    }

    @Test
    void onlyTheOwnerConnectsPayPalAndTheSecretStaysOnTheServer() {
        assertThat(configure(admin(Role.ADMIN), access(true, SECRET)).status()).isEqualTo(403);
        assertThat(admin(Role.ADMIN).send("DELETE", ROOT + "/paypal", null, true).status()).isEqualTo(403);
        assertThat(configure(owner, access(true, "")).status()).as("ohne Secret").isEqualTo(400);
        assertThat(configure(owner, access(true, "EK-ein-falsches-secret-123")).status()).isEqualTo(409);
        assertThat(paypal.current().secret()).as("ein falscher Zugang wird nicht gespeichert").isEmpty();
        assertThat(begin(500).status()).isEqualTo(403);

        Response saved = configure(owner, access(true, SECRET));
        ok(saved);
        assertThat(saved.body().toString()).doesNotContain(SECRET).contains("\"hasSecret\":true");
        ok(configure(owner, access(true, "")));
        assertThat(paypal.current().secret()).isEqualTo(SECRET);
        Map<String, Object> practice = access(true, "");
        practice.put("test", true);
        assertThat(configure(owner, practice).status()).as("die Testumgebung hat ein anderes Secret").isEqualTo(400);
        Map<String, Object> amounts = access(true, "");
        amounts.put("amounts", List.of(0));
        assertThat(configure(owner, amounts).status()).isEqualTo(400);

        ok(page(true));
        assertThat(configure(owner, access(false, "")).status()).as("einziger Weg").isEqualTo(409);
        assertThat(owner.send("DELETE", ROOT + "/paypal", null, true).status()).isEqualTo(409);
        assertThat(owner.send("PUT", ROOT + "/address", Map.of("address", "", "shown", "AUTO"), true).status()).as("ohne Adresse fände PayPal nicht zurück").isEqualTo(409);
        assertThat(paypal.ready()).isTrue();
        ok(page(false));
        ok(configure(owner, access(false, "")));
        assertThat(page(true).status()).as("abgeschaltet zählt nicht als Weg").isEqualTo(400);
        ok(owner.send("DELETE", ROOT + "/paypal", null, true));
        assertThat(paypal.current().secret()).isEmpty();
        assertThat(paypal.toString() + paypal.current()).doesNotContain(SECRET);
        assertThat(db.sql("SELECT count(*) FROM admin_audit_log WHERE action LIKE 'PayPal für Spenden%'").query(Long.class).single()).isPositive();
        assertThat(db.sql("SELECT count(*) FROM admin_audit_log WHERE concat(action, before_json, after_json) LIKE '%" + SECRET + "%'").query(Long.class).single()).isZero();
    }
}
