package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.leitstellelive.site.SubsitePages;
import de.leitstellelive.site.Subsites;
import de.leitstellelive.users.Role;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Impressum und Datenschutzerklärung: erreichbar für alle, aber erst wenn der Owner sie veröffentlicht. */
@DirtiesContext
class LegalTest extends AdminFixtures {

    private static final String ROOT = "/api/v1/admin/legal";

    @DynamicPropertySource
    static void web(DynamicPropertyRegistry registry) throws IOException {
        Path web = Files.createTempDirectory("legal");
        Files.writeString(web.resolve("index.html"), "<head><title>x</title></head><body><div id=\"app\"></div></body>");
        Files.writeString(web.resolve("wiki.html"), "<head><title>x</title></head><body><div id=\"app\"></div></body>");
        registry.add("app.web-dir", web::toString);
    }

    @Autowired
    private SubsitePages subsites;

    @AfterEach
    void reset() {
        settings.set("system.maintenance", false);
        for (String key : List.of("legal.imprintOpen", "legal.privacyOpen", "legal.imprint", "legal.privacy", "forum.open", "donation.open", "tickets.imageDays")) {
            settings.set(key, settings.standard(key));
        }
    }

    private static Map<String, Object> draft(boolean open, Map<String, Object> imprint, Map<String, Object> privacy) {
        Map<String, Object> i = new HashMap<>(Map.of("name", "Erika <Beispiel>", "address", "c/o Muster GmbH\nMusterweg 1\n12345 Musterstadt", "email", "post@example.org"));
        i.putAll(imprint);
        Map<String, Object> p = new HashMap<>(Map.of("own", false, "host", "Hoster AG\nServerweg 2\n54321 Rechenstadt"));
        p.putAll(privacy);
        return Map.of("imprintOpen", open, "privacyOpen", open, "imprint", i, "privacy", p);
    }

    private Response save(Client client, Map<String, Object> draft) {
        return client.send("PUT", ROOT, draft, true);
    }

    private HttpResponse<String> page(String name) throws Exception {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/site/" + name)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private String wiki() throws IOException {
        return subsites.answer(Subsites.WIKI, "Wiki", true, new SubsitePages.Shown(200, "Wiki", "", "/", true, "<h1>Wiki</h1>")).getBody();
    }

    @Test
    void nothingIsPublicBeforeTheOwnerPublishesIt() throws Exception {
        Client owner = admin(Role.OWNER);
        ok(save(owner, draft(false, Map.of(), Map.of())));
        assertThat(new Client().get("/api/v1/site/legal").body()).isEmpty();
        assertThat(page("impressum").statusCode()).isEqualTo(404);
        assertThat(page("datenschutz").statusCode()).isEqualTo(404);
        assertThat(page("impressum").body()).doesNotContain("Erika");
        assertThat(page("page").body()).doesNotContain("Impressum");

        ok(save(owner, draft(true, Map.of("contact", "Telefon 0123 456"), Map.of())));
        settings.set("system.maintenance", true);
        JsonNode links = new Client().get("/api/v1/site/legal").body();
        assertThat(links.get("imprint").asText()).endsWith("/impressum");
        assertThat(links.get("privacy").asText()).endsWith("/datenschutz");
        var imprint = page("impressum");
        assertThat(imprint.statusCode()).isEqualTo(200);
        assertThat(imprint.body()).contains("Erika &lt;Beispiel&gt;<br>c/o Muster GmbH<br>Musterweg 1", "mailto:post@example.org", "Telefon 0123 456", "content=\"noindex\"", "/datenschutz")
                .doesNotContain("§ 18", "Umsatzsteuer");
        assertThat(page("datenschutz").body()).contains("Hoster AG, Serverweg 2, 54321 Rechenstadt", "LLSESSION", "Art. 15 DSGVO").doesNotContain("noch nicht eingetragen");
        assertThat(page("page").body()).contains("/impressum\">Impressum</a>", "/datenschutz\">Datenschutz</a>");
        // Ohne bekannte Adresse des Spiels führte der Pfad auf anderen Websites ins Leere.
        assertThat(wiki()).doesNotContain("Impressum");
        var options = (ObjectNode) owner.get("/api/v1/admin/discord").body().get("options");
        ok(owner.send("PUT", "/api/v1/admin/discord/options", options.deepCopy().put("gameUrl", "https://spiel.example.org"), true));
        try {
            assertThat(wiki()).contains("\"https://spiel.example.org/impressum\">Impressum</a>", "\"https://spiel.example.org/datenschutz\">Datenschutz</a>");
        } finally {
            ok(owner.send("PUT", "/api/v1/admin/discord/options", options, true));
        }
    }

    @Test
    void thePrivacyTextFollowsWhatIsSwitchedOn() throws Exception {
        Client owner = admin(Role.OWNER);
        ok(save(owner, draft(true, Map.of(), Map.of("extra", "## Eigenes\nMehr dazu"))));
        settings.set("forum.open", false);
        settings.set("donation.open", false);
        settings.set("feature.deviceData", true);
        assertThat(page("datenschutz").body()).contains("<h2>Technische Daten deiner Geräte</h2>").doesNotContain("<h2>Forum</h2>", "<h2>Spenden</h2>").contains("<h2>Eigenes</h2>", "180 Tage");
        settings.set("forum.open", true);
        settings.set("donation.open", true);
        settings.set("tickets.imageDays", 0);
        assertThat(page("datenschutz").body()).contains("<h2>Forum</h2>", "<h2>Spenden</h2>", "solange das Ticket besteht");

        ok(save(owner, draft(true, Map.of(), Map.of("own", true, "text", "Nur **mein** Text, https://example.org/mehr. [Hier](https://example.org/dort?a=1) steht es."))));
        assertThat(page("datenschutz").body()).contains("Nur <strong>mein</strong> Text", "<a href=\"https://example.org/mehr\"", "Hier (<a href=\"https://example.org/dort?a=1\"").doesNotContain("LLSESSION");
    }

    @Test
    void publishingNeedsTheMandatoryDetails() {
        Client owner = admin(Role.OWNER);
        for (Map<String, Object> wrong : List.<Map<String, Object>>of(Map.of("name", "Erika"), Map.of("address", "Musterstadt"), Map.of("address", "Postfach 12\n12345 Musterstadt"),
                Map.of("email", ""), Map.of("email", "keine Adresse"))) {
            assertThat(save(owner, draft(true, wrong, Map.of())).status()).as(wrong.toString()).isEqualTo(400);
        }
        assertThat(save(owner, draft(true, Map.of(), Map.of("host", " "))).status()).isEqualTo(400);
        assertThat(save(owner, draft(true, Map.of(), Map.of("own", true, "text", ""))).status()).isEqualTo(400);
        assertThat(save(owner, Map.of("imprintOpen", true)).status()).isEqualTo(400);
        assertThat(settings.getBoolean("legal.imprintOpen")).isFalse();
        // Vorbereiten und ansehen geht auch unfertig.
        ok(save(owner, draft(false, Map.of("name", "", "address", "", "email", ""), Map.of("host", ""))));
        assertThat(owner.get(ROOT).body().at("/preview/imprint").asText()).contains("noch nicht eingetragen");
    }

    @Test
    void onlyTheOwnerSeesTheDraftAndTheAuditLogKeepsQuiet() {
        Client owner = admin(Role.OWNER);
        ok(save(owner, draft(false, Map.of(), Map.of())));
        String logged = db.sql("SELECT concat(before_json, after_json) FROM admin_audit_log WHERE target_type = 'legal' ORDER BY id DESC LIMIT 1").query(String.class).single();
        assertThat(logged).contains("Anschrift", "Name").doesNotContain("Erika", "Musterweg", "example.org");

        JsonNode preview = owner.send("POST", ROOT + "/preview", draft(true, Map.of("name", "Max Probe"), Map.of()), true).body();
        assertThat(preview.get("imprint").asText()).contains("Max Probe");
        assertThat(owner.get(ROOT).body().at("/draft/imprint/name").asText()).isEqualTo("Erika <Beispiel>");

        Client admin = admin(Role.ADMIN);
        assertThat(admin.get(ROOT).status()).isEqualTo(403);
        assertThat(save(admin, draft(true, Map.of(), Map.of())).status()).isEqualTo(403);
        assertThat(admin.send("POST", ROOT + "/preview", draft(true, Map.of(), Map.of()), true).status()).isEqualTo(403);
        assertThat(player().get(ROOT).status()).isEqualTo(404);
    }
}
