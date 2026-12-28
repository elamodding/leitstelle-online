package de.leitstellelive.legal;

import de.leitstellelive.legal.LegalPages.Draft;
import de.leitstellelive.legal.LegalPages.Imprint;
import de.leitstellelive.site.Markup;
import de.leitstellelive.site.PageHead;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** Impressum und Datenschutzerklärung als fertige Seiten, die ohne JavaScript lesbar sind. */
@Component
public class LegalView {

    /** @param text der Text der Datenschutzerklärung, den das Spiel zurzeit selbst schreiben würde */
    public record Preview(String imprint, String privacy, String text, List<String> services) {
    }

    private static final Pattern URL = Pattern.compile("https://[^\\s<>\"']+[^\\s<>\"'.,;:)]");
    private static final Pattern NAMED = Pattern.compile("\\[([^\\]]+)]\\((https://[^)\\s]+)\\)");
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+");

    private final LegalPages pages;
    private final PrivacyText privacy;

    LegalView(LegalPages pages, PrivacyText privacy) {
        this.pages = pages;
        this.privacy = privacy;
    }

    /** Zeigt auch Unfertiges, damit sich die Seiten in Ruhe vorbereiten lassen. */
    public Preview preview(Draft draft) {
        return new Preview(imprint(draft), privacy(draft), privacy.automatic(draft), privacy.services().names());
    }

    String imprint(Draft draft) {
        Imprint i = draft.imprint();
        StringBuilder html = new StringBuilder("<h2>Angaben gemäß § 5 DDG</h2>\n<p>").append(lines(PrivacyText.given(i.name()) + "\n" + PrivacyText.given(i.address()))).append("</p>\n<h2>Kontakt</h2>\n<p>E-Mail: ").append(linked(Markup.escape(PrivacyText.given(i.email()))));
        if (!i.contact().isEmpty()) {
            html.append("<br>").append(lines(i.contact()));
        }
        html.append("</p>\n");
        if (!i.taxId().isEmpty()) {
            html.append("<h2>Umsatzsteuer-Identifikationsnummer</h2>\n<p>").append(Markup.escape(i.taxId())).append("</p>\n");
        }
        if (!i.responsible().isEmpty()) {
            html.append("<h2>Verantwortlich für redaktionelle Inhalte nach § 18 Abs. 2 MStV</h2>\n<p>").append(lines(i.responsible())).append("</p>\n");
        }
        html.append(written(i.extra()));
        return page("Impressum", "Wer Leitstelle-Live betreibt.", LegalPages.IMPRINT, html.toString());
    }

    String privacy(Draft draft) {
        return page("Datenschutzerklärung", "Welche Daten Leitstelle-Live speichert und wofür.", LegalPages.PRIVACY, written(privacy.of(draft)));
    }

    String missing(String title) {
        return page(title, "", null, "<p>Diese Seite ist noch nicht veröffentlicht.</p>");
    }

    /** Links mit eigener Aufschrift behalten ihr Ziel, es steht in Klammern dahinter. */
    private static String written(String text) {
        String shown = NAMED.matcher(text).replaceAll(m -> Matcher.quoteReplacement(m.group(1).equals(m.group(2)) ? m.group(2) : m.group(1) + " (" + m.group(2) + ")"));
        return linked(Markup.html(shown, 2));
    }

    private static String lines(String text) {
        return linked(Markup.escape(text.strip()).replaceAll("\\R", "<br>"));
    }

    /** Adressen im fertigen HTML anklickbar machen. In ihm stehen bis hierhin nur Elemente ohne Attribute. */
    private static String linked(String html) {
        String mails = EMAIL.matcher(html).replaceAll("<a href=\"mailto:$0\">$0</a>");
        return URL.matcher(mails).replaceAll("<a href=\"$0\" rel=\"noopener nofollow\">$0</a>");
    }

    /** Suchmaschinen sollen Namen und Anschrift nicht aufnehmen. Erreichbar sind die Seiten trotzdem für jeden. */
    private String page(String title, String description, String key, String body) {
        String other = LegalPages.IMPRINT.equals(key) ? LegalPages.PRIVACY : LegalPages.IMPRINT;
        String link = pages.link(other).map(u -> "<a href=\"" + LegalPages.PATHS.get(other) + "\">" + (other.equals(LegalPages.IMPRINT) ? "Impressum" : "Datenschutz") + "</a>").orElse("");
        return """
                <!doctype html>
                <html lang="de">
                <head>
                <meta charset="utf-8" />
                <meta name="viewport" content="width=device-width, initial-scale=1" />
                <meta name="color-scheme" content="dark" />
                <link rel="icon" type="image/svg+xml" href="/favicon.svg" />
                %s
                <style>
                body { margin: 0; background: #0d0d0d; color: #e8e6e3; font: 16px/1.6 Barlow, 'Segoe UI', Roboto, Arial, sans-serif; }
                main { max-width: 760px; margin: 0 auto; padding: 32px 20px 64px; overflow-wrap: anywhere; }
                h1, h2, h3, h4 { line-height: 1.25; }
                h1 { border-bottom: 3px solid #e3121b; padding-bottom: 10px; }
                h2 { margin-top: 32px; font-size: 21px; }
                a { color: #fff; }
                nav { display: flex; flex-wrap: wrap; gap: 8px 20px; }
                nav a { padding: 6px 0; }
                li { margin: 6px 0; }
                </style>
                </head>
                <body><main>
                <nav><a href="/">Zum Spiel</a>%s</nav>
                <h1>%s</h1>
                %s</main></body>
                </html>
                """.formatted(PageHead.of("Leitstelle-Live", title + " – Leitstelle-Live", description, false, null, "/"), link, title, body);
    }
}
