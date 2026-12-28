package de.leitstellelive.donations;

import de.leitstellelive.donations.Donations.Page;
import de.leitstellelive.donations.Donations.Way;
import de.leitstellelive.site.Markup;
import de.leitstellelive.site.SearchSite;
import de.leitstellelive.site.SubsitePages;
import de.leitstellelive.site.SubsitePages.Place;
import de.leitstellelive.site.SubsitePages.Shown;
import de.leitstellelive.site.Subsites;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Die Spendenseite, wie sie Suchmaschinen und Vorschauen sehen. */
@RestController
@ConditionalOnWebApplication
@RequestMapping(DonationSite.PATH)
class DonationSite {

    static final String PATH = "/api/v1/site/donation";
    private static final String NAME = "Leitstelle-Live Spenden";
    private static final String ABOUT = "Leitstelle-Live freiwillig unterstützen. Spenden bringen im Spiel keine Vorteile.";

    private final Donations donations;
    private final PayPal paypal;
    private final SubsitePages site;
    private final SearchSite game;

    DonationSite(Donations donations, PayPal paypal, SubsitePages site, SearchSite game) {
        this.donations = donations;
        this.paypal = paypal;
        this.site = site;
        this.game = game;
    }

    private boolean indexed() {
        return donations.open() && game.content().indexed();
    }

    @GetMapping("/robots.txt")
    ResponseEntity<String> robots() {
        return site.robots(Subsites.DONATION, indexed());
    }

    @GetMapping("/sitemap.xml")
    ResponseEntity<String> sitemap() {
        return indexed() ? site.sitemap(Subsites.DONATION, List.of(new Place("/", null))) : ResponseEntity.notFound().build();
    }

    @GetMapping({"", "/**"})
    ResponseEntity<String> page(HttpServletRequest request) throws IOException {
        String path = request.getServletPath().substring(PATH.length());
        boolean start = path.isEmpty() || path.equals("/");
        Shown shown = !start ? new Shown(404, "Nicht gefunden – " + NAME, ABOUT, path, false, "")
                : donations.open() ? new Shown(200, NAME, ABOUT, "/", true, body(donations.shown(), paypal.ready())) : new Shown(200, NAME, ABOUT, "/", false, "");
        return site.answer(Subsites.DONATION, NAME, indexed(), shown);
    }

    private static String body(Page page, boolean paypal) {
        StringBuilder html = new StringBuilder("<h1>Leitstelle-Live unterstützen</h1>\n").append(Markup.html(page.text(), 2)).append("<h2>So kannst du spenden</h2>\n<ul>\n");
        if (paypal) {
            html.append("<li><b>PayPal</b> Betrag wählen und bei PayPal bestätigen.</li>\n");
        }
        for (Way way : page.ways()) {
            html.append("<li><b>").append(Markup.escape(way.title())).append("</b> ").append(Markup.escape(way.text()).replace("\n", "<br>"))
                    .append(way.url().isEmpty() ? "" : " <a rel=\"nofollow\" href=\"" + Markup.escape(way.url()) + "\">" + Markup.escape(way.url()) + "</a>").append("</li>\n");
        }
        return html.append("</ul>\n<p>Das Geld bekommt: ").append(Markup.escape(page.operator()).replace("\n", "<br>")).append("</p>\n<p>").append(ABOUT).append("</p>\n")
                .append(link(page.imprint(), "Impressum")).append(link(page.privacy(), "Datenschutz")).toString();
    }

    private static String link(String url, String name) {
        return url.isEmpty() ? "" : "<p><a href=\"" + Markup.escape(url) + "\">" + name + "</a></p>\n";
    }
}
