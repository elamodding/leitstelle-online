package de.leitstellelive.mail;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Inhalt einer E-Mail, noch ohne Gestaltung.
 *
 * @param subject  Betreff
 * @param title    Überschrift
 * @param name     Name in der Anrede, {@code null} ohne Anrede
 * @param before   Absätze vor dem Code
 * @param code     Code zum Abtippen, {@code null} ohne
 * @param after    Absätze nach dem Code
 * @param small    Hinweis am Ende, abgesetzt vom Rest
 * @param seasonal bekommt zu Weihnachten das festliche Kleid. Warnungen bleiben immer sachlich
 */
public record Letter(String subject, String title, String name, List<String> before, String code, List<String> after, String small,
                     boolean seasonal) {

    /** @param credits Belohnung für das Bestätigen, 0 = keine */
    public static Letter confirm(String name, String code, long minutes, long credits) {
        return confirm("Bestätige deine E-Mail-Adresse", "Nur noch ein Schritt", name,
                "mit diesem Code bestätigst du deine E-Mail-Adresse bei Leitstelle-Live:", code, minutes, credits);
    }

    /** Erste E-Mail nach dem Registrieren. */
    public static Letter welcome(String name, String code, long minutes, long credits) {
        return confirm("Willkommen in der Leitstelle: Bestätige deine E-Mail-Adresse", "Willkommen in der Leitstelle", name,
                "schön, dass du da bist! Deine Leitstelle steht bereit. Mit diesem Code bestätigst du noch deine E-Mail-Adresse:",
                code, minutes, credits);
    }

    private static Letter confirm(String subject, String title, String name, String intro, String code, long minutes, long credits) {
        List<String> after = new ArrayList<>();
        after.add("Gib ihn im Spiel unter „Einstellungen“ bei „Konto“ ein. Er gilt %d Minuten.".formatted(minutes));
        if (credits > 0) {
            after.add(String.format(Locale.GERMANY, "Als Dankeschön bekommst du dafür %,d Credits.", credits));
        }
        after.add("Mit einer bestätigten Adresse kommst du auch dann wieder in dein Konto, wenn du dein Passwort vergessen hast.");
        return new Letter(subject, title, name, List.of(intro), code, List.copyOf(after),
                "Kennst du Leitstelle-Live nicht, musst du nichts tun. Ohne den Code wird deine Adresse nicht verwendet.", true);
    }

    static Letter newPassword(String name, String code, long minutes) {
        return new Letter("Dein Code für ein neues Passwort", "Neues Passwort", name,
                List.of("für dein Konto bei Leitstelle-Live wurde ein neues Passwort angefordert. Dein Code:"), code,
                List.of("Gib ihn auf der Anmeldeseite unter „Passwort vergessen?“ ein. Er gilt %d Minuten.".formatted(minutes)),
                "Warst du das nicht, musst du nichts tun. Dein Passwort bleibt, wie es ist. Gib den Code niemandem weiter, auch nicht dem Team.",
                false);
    }

    public static Letter addressChanged(String name) {
        return new Letter("Deine E-Mail-Adresse wurde geändert", "Neue E-Mail-Adresse", name,
                List.of("zu deinem Konto bei Leitstelle-Live gehört ab jetzt eine andere E-Mail-Adresse."), null,
                List.of("Warst du das nicht, melde dich bitte sofort beim Team."), null, false);
    }

    /** Probe für den Betreiber. Sie sieht aus wie eine Bestätigung. */
    static Letter sample() {
        return new Letter("Probe vom Spielserver", "Der Mailversand klappt", null,
                List.of("Diese E-Mail kommt von deinem Spielserver. So sieht der Code zum Bestätigen einer E-Mail-Adresse aus:"), "MUSTER24",
                List.of("Spieler bestätigen damit ihre Adresse und setzen ihr Passwort selbst zurück."),
                "Dieser Code ist nur ein Beispiel und lässt sich nicht einlösen.", true);
    }
}
