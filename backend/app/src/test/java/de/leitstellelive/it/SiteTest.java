package de.leitstellelive.it;

import static org.assertj.core.api.Assertions.assertThat;

import de.leitstellelive.site.SearchSite;
import de.leitstellelive.users.Role;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/** Was Suchmaschinen vom Spiel sehen. Der eigene Server endet danach, sonst nähme er den folgenden Tests ihre Aufgaben weg. */
@DirtiesContext
class SiteTest extends AdminFixtures {

    @DynamicPropertySource
    static void web(DynamicPropertyRegistry registry) throws IOException {
        Path web = Files.createTempDirectory("web");
        Files.writeString(web.resolve("index.html"), "<head><title>Leitstelle-Live</title></head><body><div id=\"app\"></div></body>");
        registry.add("app.web-dir", web::toString);
    }

    @Autowired
    private SearchSite site;
    private SearchSite.Content before;

    @BeforeEach
    void remember() {
        before = site.content();
    }

    @AfterEach
    void restore() {
        settings.set("system.maintenance", false);
        site.save(before);
    }

    private HttpResponse<String> page(String name) throws Exception {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/v1/site/" + name)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private Map<String, Object> content(String code, boolean indexed) {
        return new HashMap<>(Map.of("title", "Spiel <b>", "description", "Kurz & gut", "text", "## Los\n- **Feuerwehr**", "code", code, "indexed", indexed));
    }

    @Test
    void everyoneCanReadTheStartPageEvenDuringMaintenance() throws Exception {
        settings.set("system.maintenance", true);
        var home = page("page");
        assertThat(home.statusCode()).isEqualTo(200);
        assertThat(home.headers().firstValue("content-type").orElse("")).contains("text/html");
        assertThat(home.body()).contains("<title>Leitstelle-Live: ", "name=\"description\"", "application/ld+json", "<h2>", "index, follow");
        assertThat(page("changelog").body()).contains("<h2>Version ", "<li>");
        assertThat(page("robots").body()).contains("Disallow: /admin");
        assertThat(new Client().get("/api/v1/site/intro").body().get("text").asText()).contains("## ");
    }

    @Test
    void theTeamDecidesWhatIsShown() throws Exception {
        Client owner = admin(Role.OWNER);
        String tag = "<meta name=\"google-site-verification\" content=\"abcDEF123_-xyz0\" />";
        assertThat(owner.send("PUT", ADMIN + "/site", content(tag, true), true).body().at("/content/code").asText()).isEqualTo("abcDEF123_-xyz0");
        assertThat(page("page").body()).contains("<title>Spiel &lt;b&gt;</title>", "Kurz &amp; gut", "content=\"abcDEF123_-xyz0\"", "<li><strong>Feuerwehr</strong></li>");
        assertThat(owner.send("PUT", ADMIN + "/site", content("<script>", true), true).status()).isEqualTo(400);
        ok(owner.send("PUT", ADMIN + "/site", content("", false), true));
        assertThat(page("page").body()).contains("content=\"noindex\"").doesNotContain("google-site-verification");
        assertThat(page("sitemap").statusCode()).isEqualTo(404);
        assertThat(player().get(ADMIN + "/site").status()).isEqualTo(404);
    }
}
