package de.leitstellelive.legal;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.site.Markup;
import de.leitstellelive.users.SiteAddress;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/** Impressum und Datenschutzerklärung. Beide gibt es einmal unter der Adresse des Spiels, alle anderen Websites verlinken dorthin. */
@Service
public class LegalPages {

    public static final String IMPRINT = "imprint";
    public static final String PRIVACY = "privacy";
    static final Map<String, String> PATHS = Map.of(IMPRINT, "/impressum", PRIVACY, "/datenschutz");

    /**
     * @param contact     zweiter schneller Weg neben der E-Mail, zum Beispiel eine Telefonnummer
     * @param responsible wer für redaktionelle Texte verantwortlich ist, mit Anschrift
     * @param taxId       Umsatzsteuer-Identifikationsnummer
     */
    public record Imprint(String name, String address, String email, String contact, String responsible, String taxId, String extra) {
    }

    /**
     * @param own   {@code false}: Das Spiel schreibt den Text selbst und hält ihn aktuell
     * @param text  eigener Text
     * @param host  Anbieter des Servers mit Anschrift
     * @param mail  Anbieter, der die E-Mails verschickt
     * @param extra eigene Ergänzungen unter dem Text des Spiels
     */
    public record Privacy(boolean own, String text, String host, String mail, String extra) {
    }

    public record Draft(boolean imprintOpen, boolean privacyOpen, Imprint imprint, Privacy privacy) {
    }

    private static final Pattern EMAIL = Pattern.compile("[^\\s@<>\"]+@[^\\s@<>\"]+\\.[^\\s@<>\"]+");
    private static final Pattern PO_BOX = Pattern.compile("(?iu)\\bpostfach\\b");

    private final GameSettings settings;
    private final Json json;
    private final SiteAddress site;

    LegalPages(GameSettings settings, Json json, SiteAddress site) {
        this.settings = settings;
        this.json = json;
        this.site = site;
    }

    public Draft draft() {
        return new Draft(settings.getBoolean("legal.imprintOpen"), settings.getBoolean("legal.privacyOpen"),
                json.read(settings.get("legal.imprint").toString(), Imprint.class), json.read(settings.get("legal.privacy").toString(), Privacy.class));
    }

    /** Adressen der veröffentlichten Seiten, Impressum zuerst. */
    public Map<String, String> links() {
        Map<String, String> links = new LinkedHashMap<>();
        for (String key : List.of(IMPRINT, PRIVACY)) {
            link(key).ifPresent(url -> links.put(key, url));
        }
        return links;
    }

    /** Ohne bekannte Adresse des Spiels nur der Pfad. */
    public Optional<String> link(String key) {
        return settings.getBoolean("legal." + key + "Open") ? Optional.of(site.known().orElse("").replaceAll("/+$", "") + PATHS.get(key)) : Optional.empty();
    }

    /** Für andere Websites und E-Mails. Leer, solange die Adresse des Spiels nicht bekannt ist, denn der Pfad allein führte dort ins Leere. */
    public Optional<String> outside(String key) {
        return link(key).filter(url -> url.startsWith("http"));
    }

    /** Links für Seiten des Spiels, die der Server als HTML ausliefert, leer ohne veröffentlichte Seite. */
    public String html() {
        return html(link(IMPRINT), link(PRIVACY));
    }

    /** Dasselbe für die anderen Websites. */
    public String outsideHtml() {
        return html(outside(IMPRINT), outside(PRIVACY));
    }

    private static String html(Optional<String> imprint, Optional<String> privacy) {
        StringBuilder html = new StringBuilder();
        imprint.ifPresent(url -> html.append("<a href=\"").append(Markup.escape(url)).append("\">Impressum</a> "));
        privacy.ifPresent(url -> html.append("<a href=\"").append(Markup.escape(url)).append("\">Datenschutz</a>"));
        return html.isEmpty() ? "" : "<p>" + html.toString().strip() + "</p>\n";
    }

    public void save(Draft typed) {
        Draft clean = check(typed);
        settings.set("legal.imprint", clean.imprint);
        settings.set("legal.privacy", clean.privacy);
        settings.set("legal.imprintOpen", clean.imprintOpen);
        settings.set("legal.privacyOpen", clean.privacyOpen);
    }

    /** Vorbereiten geht unfertig, veröffentlichen erst mit den Pflichtangaben. */
    static Draft check(Draft typed) {
        Draft draft = clean(typed);
        Imprint imprint = draft.imprint;
        if (!imprint.email.isEmpty() && !EMAIL.matcher(imprint.email).matches()) {
            throw ApiException.badRequest("Die E-Mail-Adresse stimmt nicht.");
        }
        if (draft.imprintOpen || draft.privacyOpen) {
            require(imprint.name.contains(" "), "Trag Vor- und Nachnamen ein. Vorher lässt sich nichts veröffentlichen.");
            require(imprint.address.lines().filter(l -> !l.isBlank()).count() >= 2 && imprint.address.matches("(?s).*\\d.*"),
                    "Trag die Anschrift ein, Straße mit Hausnummer und darunter Postleitzahl mit Ort. Vorher lässt sich nichts veröffentlichen.");
            require(!PO_BOX.matcher(imprint.address).find(), "Ein Postfach genügt im Impressum nicht. Es muss eine Anschrift sein, an der dir jemand Post zustellen kann.");
            require(!imprint.email.isEmpty(), "Trag eine E-Mail-Adresse ein. Vorher lässt sich nichts veröffentlichen.");
        }
        if (draft.privacyOpen) {
            require(draft.privacy.own || !draft.privacy.host.isEmpty(), "Trag ein, bei welchem Anbieter der Server steht. Vorher lässt sich die Datenschutzerklärung nicht veröffentlichen.");
            require(!draft.privacy.own || !draft.privacy.text.isEmpty(), "Dein eigener Text zum Datenschutz ist noch leer.");
        }
        return draft;
    }

    /** Kürzt nichts, sondern lehnt zu Langes ab. */
    public static Draft clean(Draft typed) {
        if (typed == null || typed.imprint == null || typed.privacy == null) {
            throw ApiException.badRequest("Es fehlen Angaben.");
        }
        Imprint i = typed.imprint;
        Privacy p = typed.privacy;
        return new Draft(typed.imprintOpen, typed.privacyOpen,
                new Imprint(line(i.name, 120, "Der Name"), text(i.address, 500, "Die Anschrift"), line(i.email, 200, "Die E-Mail-Adresse"), text(i.contact, 300, "Der weitere Kontakt"),
                        text(i.responsible, 500, "Die Angabe zu den Texten"), line(i.taxId, 60, "Die Umsatzsteuer-Identifikationsnummer"), text(i.extra, 10_000, "Die Ergänzung zum Impressum")),
                new Privacy(p.own, text(p.text, 60_000, "Der Text zum Datenschutz"), text(p.host, 500, "Die Angabe zum Server"), text(p.mail, 500, "Die Angabe zu den E-Mails"),
                        text(p.extra, 20_000, "Die Ergänzung zum Datenschutz")));
    }

    /** Namen der geänderten Angaben. Der Inhalt gehört nicht ins Audit-Log, denn den liest das ganze Team, auch bevor etwas veröffentlicht ist. */
    public static List<String> changed(Draft before, Draft after) {
        List<String> changed = new ArrayList<>();
        Imprint a = before.imprint;
        Imprint b = after.imprint;
        Privacy c = before.privacy;
        Privacy d = after.privacy;
        String[][] pairs = {{"Name", a.name, b.name}, {"Anschrift", a.address, b.address}, {"E-Mail", a.email, b.email}, {"Weiterer Kontakt", a.contact, b.contact},
                {"Verantwortlich für Texte", a.responsible, b.responsible}, {"Umsatzsteuer-ID", a.taxId, b.taxId}, {"Ergänzung zum Impressum", a.extra, b.extra},
                {"Art des Datenschutztexts", String.valueOf(c.own), String.valueOf(d.own)}, {"Eigener Datenschutztext", c.text, d.text}, {"Anbieter des Servers", c.host, d.host},
                {"Anbieter der E-Mails", c.mail, d.mail}, {"Ergänzung zum Datenschutz", c.extra, d.extra}};
        for (String[] pair : pairs) {
            if (!pair[1].equals(pair[2])) {
                changed.add(pair[0]);
            }
        }
        return changed;
    }

    private static void require(boolean valid, String message) {
        if (!valid) {
            throw ApiException.badRequest(message);
        }
    }

    private static String line(String text, int most, String what) {
        return text(text, most, what).replaceAll("\\s+", " ");
    }

    private static String text(String text, int most, String what) {
        String clean = text == null ? "" : text.strip();
        if (clean.length() > most) {
            throw ApiException.badRequest(what + " ist zu lang, höchstens " + most + " Zeichen.");
        }
        return clean;
    }
}
