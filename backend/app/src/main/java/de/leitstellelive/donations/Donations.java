package de.leitstellelive.donations;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.legal.LegalPages;
import java.net.URI;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * Freiwillige Spenden mit echtem Geld. Das Geld geht über den jeweiligen Anbieter direkt an den Empfänger. Das Spiel speichert nichts
 * über Spenden und gibt dafür keine Gegenleistung. Deshalb gibt es hier auch keine Verbindung zu Spielerkonten.
 */
@Service
public class Donations {

    /** Ein Weg zu spenden. @param text Angaben zum Abschreiben wie eine Bankverbindung, darf leer sein, @param url Seite des Anbieters, darf leer sein */
    public record Way(String title, String text, String url) {
    }

    /** @param target ganze Euro, 0 = kein Ziel, @param received trägt das Team von Hand ein, @param asOf von welchem Tag der Stand ist, ohne Angabe von heute */
    public record Goal(String title, int target, int received, LocalDate asOf) {
    }

    /**
     * @param text     warum und wofür
     * @param operator wer das Geld bekommt
     * @param receipts ob der Empfänger Spendenquittungen ausstellen darf
     * @param imprint  Adresse des Impressums, darf leer sein
     * @param privacy  Adresse der Datenschutzerklärung, darf leer sein
     */
    public record Page(String text, String operator, boolean receipts, String imprint, String privacy, List<Way> ways, Goal goal) {
    }

    private static final String KEY = "donation.page";
    private static final int WAYS = 8;
    private static final int MOST = 1_000_000;
    private static final Pattern HOST = Pattern.compile("[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+");

    private final GameSettings settings;
    private final Json json;
    private final LegalPages legal;
    private final PayPal paypal;

    Donations(GameSettings settings, Json json, LegalPages legal, PayPal paypal) {
        this.settings = settings;
        this.json = json;
        this.legal = legal;
        this.paypal = paypal;
    }

    public boolean open() {
        return settings.getBoolean("donation.open");
    }

    public Page page() {
        return json.read(settings.get(KEY).toString(), Page.class);
    }

    /** Wie Besucher sie sehen: Eigene Adressen für Impressum und Datenschutz zählen nur, solange das Spiel die Seite nicht selbst hat. Sonst stünde der Link doppelt da. */
    public Page shown() {
        Page page = page();
        return new Page(page.text, page.operator, page.receipts, legal.outside(LegalPages.IMPRINT).isPresent() ? "" : page.imprint,
                legal.outside(LegalPages.PRIVACY).isPresent() ? "" : page.privacy, page.ways, page.goal);
    }

    /** Offen ist die Seite nur, wenn klar ist, an wen und wie jemand spendet. */
    public void save(boolean open, Page page) {
        Page clean = check(page);
        if (open && clean.operator.isEmpty()) {
            throw ApiException.badRequest("Trag ein, wer das Geld bekommt. Vorher lässt sich die Seite nicht öffnen.");
        }
        if (open && clean.ways.isEmpty() && !paypal.ready()) {
            throw ApiException.badRequest("Richte PayPal ein oder trag mindestens einen anderen Weg zum Spenden ein. Vorher lässt sich die Seite nicht öffnen.");
        }
        settings.set(KEY, clean);
        settings.set("donation.open", open);
    }

    private Page check(Page page) {
        if (page == null) {
            throw ApiException.badRequest("Der Inhalt der Seite fehlt.");
        }
        if (page.ways != null && page.ways.size() > WAYS) {
            throw ApiException.badRequest("Mehr als " + WAYS + " Wege zum Spenden passen nicht auf die Seite.");
        }
        List<Way> ways = page.ways == null ? List.of() : page.ways.stream().map(Donations::check).toList();
        return new Page(text(page.text, 10_000, "Der Text"), text(page.operator, 1000, "Die Angabe zum Empfänger"), page.receipts,
                address(page.imprint, "des Impressums"), address(page.privacy, "der Datenschutzerklärung"), ways, check(page.goal));
    }

    private static String address(String url, String what) {
        String clean = text(url, 300, "Die Adresse " + what);
        if (!clean.isEmpty() && !safe(clean)) {
            throw ApiException.badRequest("Die Adresse " + what + " stimmt nicht. Sie beginnt mit https://");
        }
        return clean;
    }

    private static Way check(Way way) {
        if (way == null) {
            throw ApiException.badRequest("Jeder Weg zum Spenden braucht einen Namen.");
        }
        Way clean = new Way(text(way.title, 60, "Der Name eines Weges"), text(way.text, 1000, "Die Angaben zu einem Weg"), text(way.url, 300, "Eine Adresse"));
        if (clean.title.isEmpty()) {
            throw ApiException.badRequest("Jeder Weg zum Spenden braucht einen Namen.");
        }
        if (clean.url.isEmpty() && clean.text.isEmpty()) {
            throw ApiException.badRequest("„" + clean.title + "“ braucht eine Adresse oder Angaben wie eine Bankverbindung.");
        }
        if (!clean.url.isEmpty() && !safe(clean.url)) {
            throw ApiException.badRequest("Die Adresse bei „" + clean.title + "“ stimmt nicht. Sie beginnt mit https://");
        }
        return clean;
    }

    /** Nur verschlüsselte Adressen ohne Anmeldedaten davor, die eine fremde Adresse vortäuschen könnten. */
    private static boolean safe(String url) {
        try {
            URI uri = URI.create(url);
            return "https".equals(uri.getScheme()) && uri.getHost() != null && HOST.matcher(uri.getHost()).matches() && uri.getUserInfo() == null;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static Goal check(Goal goal) {
        if (goal == null || goal.target == 0) {
            return null;
        }
        if (goal.target < 0 || goal.target > MOST || goal.received < 0 || goal.received > MOST) {
            throw ApiException.badRequest("Ziel und Stand liegen zwischen 0 und 1.000.000 Euro.");
        }
        String title = text(goal.title, 60, "Der Name des Ziels");
        if (title.isEmpty()) {
            throw ApiException.badRequest("Schreib dazu, wofür das Ziel gilt, zum Beispiel „Serverkosten im Januar“.");
        }
        LocalDate today = LocalDate.now(ZoneId.of("Europe/Berlin"));
        if (goal.asOf != null && goal.asOf.isAfter(today)) {
            throw ApiException.badRequest("Der Tag des Stands liegt in der Zukunft.");
        }
        return new Goal(title, goal.target, goal.received, goal.asOf == null ? today : goal.asOf);
    }

    private static String text(String text, int most, String what) {
        String clean = text == null ? "" : text.strip();
        if (clean.length() > most) {
            throw ApiException.badRequest(what + " ist zu lang, höchstens " + most + " Zeichen.");
        }
        return clean;
    }
}
