package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.users.Role;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Die Spendenseite nennt nur Wege zu spenden. Wer sie ändert, bestimmt, wohin das Geld geht. */
@DirtiesContext
class DonationTest extends AdminFixtures {

    private static final String ROOT = "/api/v1/admin/donation";
    private static final String SITE = "https://donation.example.org";
    private static final Map<String, Object> PAYPAL = Map.of("title", "PayPal <3", "text", "", "url", "https://www.paypal.me/beispiel");

    @DynamicPropertySource
    static void web(DynamicPropertyRegistry registry) throws IOException {
        Path web = Files.createTempDirectory("spenden");
        Files.writeString(web.resolve("donation.html"), "<html><head><title>x</title></head><body><div id=\"app\"></div></body></html>");
        registry.add("app.web-dir", web::toString);
    }

    @AfterEach
    void reset() {
        for (String key : List.of("donation.open", "donation.page", "sites.donation.address", "sites.donation.shown")) {
            settings.set(key, settings.standard(key));
        }
    }

    private static Map<String, Object> page(String operator, List<?> ways, Object goal) {
        Map<String, Object> page = new HashMap<>(Map.of("text", "Hilf **mit**", "operator", operator, "receipts", false, "ways", ways));
        page.put("goal", goal);
        return page;
    }

    private Response save(Client client, boolean open, Map<String, Object> page) {
        return client.send("PUT", ROOT, Map.of("open", open, "page", page), true);
    }

    private HttpResponse<String> raw(String path) throws Exception {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/site/donation" + path)).build(), HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void theOwnerOpensThePageAndEveryoneReadsIt() throws Exception {
        settings.set("sites.donation.address", SITE);
        settings.set("sites.donation.shown", "ON");
        JsonNode closed = new Client().get("/api/v1/donation").body();
        assertThat(closed.get("open").asBoolean()).isFalse();
        assertThat(closed.has("page")).isFalse();
        assertThat(new Client().get("/api/v1/site/links").body().has("donation")).isFalse();
        assertThat(raw("/sitemap.xml").statusCode()).isEqualTo(404);
        assertThat(raw("").body()).contains("noindex");

        Client owner = admin(Role.OWNER);
        Map<String, Object> full = page("Erika Beispiel", List.of(PAYPAL), Map.of("title", "Server im Januar", "target", 80, "received", 20, "asOf", "2026-01-05"));
        full.put("imprint", "https://example.org/impressum");
        ok(save(owner, true, full));

        JsonNode page = new Client().get("/api/v1/donation").body().get("page");
        assertThat(page.at("/ways/0/url").asText()).isEqualTo("https://www.paypal.me/beispiel");
        assertThat(page.at("/goal/received").asInt()).isEqualTo(20);
        assertThat(page.at("/goal/asOf").asText()).isEqualTo("2026-01-05");
        assertThat(new Client().get("/api/v1/site/links").body().get("donation").asText()).isEqualTo(SITE);
        assertThat(raw("").body()).contains("PayPal &lt;3", "<strong>mit</strong>", "Erika Beispiel", "keine Vorteile", "https://example.org/impressum");
        assertThat(raw("/robots.txt").body()).contains(SITE + "/sitemap.xml");
        assertThat(raw("/gibt-es-nicht").statusCode()).isEqualTo(404);
        assertThat(db.sql("SELECT count(*) FROM admin_audit_log WHERE action = 'Spendenseite geändert'").query(Long.class).single()).isPositive();
    }

    @Test
    void nobodyButTheOwnerDecidesWhereTheMoneyGoes() {
        Client admin = admin(Role.ADMIN);
        assertThat(admin.get(ROOT).status()).isEqualTo(403);
        assertThat(admin.send("PUT", ROOT + "/address", Map.of("address", "https://example.org", "shown", "ON"), true).status()).isEqualTo(403);
        assertThat(admin.send("POST", ROOT + "/address/check", null, true).status()).isEqualTo(403);
        assertThat(save(admin, true, page("Ich", List.of(PAYPAL), null)).status()).isEqualTo(403);
        // Wer nicht zum Team gehört, erfährt nicht einmal, dass es den Bereich gibt.
        assertThat(save(player(), true, page("Ich", List.of(PAYPAL), null)).status()).isEqualTo(404);
        assertThat(settings.getBoolean("donation.open")).isFalse();
    }

    @Test
    void itOpensOnlyWithARecipientAndAWorkingWay() {
        Client owner = admin(Role.OWNER);
        assertThat(save(owner, true, page(" ", List.of(PAYPAL), null)).status()).isEqualTo(400);
        assertThat(save(owner, true, page("Erika", List.of(), null)).status()).isEqualTo(400);
        for (String url : List.of("http://paypal.me/x", "javascript:alert(1)", "https://paypal.com@example.org/", "https://", "paypal.me/x")) {
            assertThat(save(owner, false, page("Erika", List.of(Map.of("title", "Weg", "text", "", "url", url)), null)).status()).as(url).isEqualTo(400);
        }
        assertThat(save(owner, false, page("Erika", List.of(Map.of("title", "Leer", "text", "", "url", "")), null)).status()).isEqualTo(400);
        assertThat(save(owner, false, page("Erika", List.of(PAYPAL), Map.of("title", "Minus", "target", -5, "received", 0))).status()).isEqualTo(400);
        assertThat(save(owner, false, page("Erika", Arrays.asList(PAYPAL, null), null)).status()).isEqualTo(400);
        assertThat(save(owner, false, page("Erika", List.of(PAYPAL), Map.of("title", "Morgen", "target", 5, "received", 0, "asOf", "2999-01-01"))).status()).isEqualTo(400);
        Map<String, Object> unsafe = page("Erika", List.of(PAYPAL), null);
        unsafe.put("imprint", "javascript:alert(1)");
        assertThat(save(owner, false, unsafe).status()).isEqualTo(400);
        // Vorbereiten geht auch unfertig.
        ok(save(owner, false, page("", List.of(), null)));
    }
}
