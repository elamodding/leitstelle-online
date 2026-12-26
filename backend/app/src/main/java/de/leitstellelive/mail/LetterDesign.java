package de.leitstellelive.mail;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.web.util.HtmlUtils;

/**
 * Macht aus einem {@link Letter} Text und HTML. Mailprogramme verstehen nur einfaches HTML: Tabellen, Stil direkt am Element und keine Bilder,
 * denn die werden oft erst auf Nachfrage geladen.
 * Die {@code mso}-Angaben sind für Outlook, das weder Höchstbreite noch Innenabstand am Link kennt.
 */
final class LetterDesign {

    private static final String FONT = "font-family:'Segoe UI',Roboto,Helvetica,Arial,sans-serif;";
    private static final String WISH = "Wir wünschen dir eine schöne Weihnachtszeit. Und wenn es doch irgendwo brennt: Du weißt ja, wer die Leitung hat.";
    private static final List<String> LIGHTS = List.of("#e3121b", "#f2c80f", "#2f9e44", "#f08c00");
    private static final int LIGHT_COUNT = 16;

    private LetterDesign() {
    }

    static String text(Letter letter, String url, boolean christmas) {
        Stream<String> parts = Stream.of(
                Stream.of(letter.name() == null ? null : "Hallo " + letter.name() + ","),
                letter.before().stream(), Stream.of(letter.code()), letter.after().stream(),
                Stream.of(christmas ? WISH : null, url == null ? null : "Zum Spiel: " + url, letter.small(), "Dein Team von Leitstelle-Live"))
                .flatMap(s -> s);
        return parts.filter(Objects::nonNull).collect(Collectors.joining("\n\n", "", "\n"));
    }

    static String html(Letter letter, String url, boolean christmas) {
        List<String> rows = new ArrayList<>();
        rows.add("""
                <tr><td bgcolor="#131313" style="padding:22px 32px;background:#131313;border-bottom:4px solid #e3121b;%s\
                font-size:22px;font-weight:800;font-style:italic;color:#ffffff;">Leitstelle-<span style="color:#f0383f;">Live</span></td></tr>
                """.formatted(FONT));
        if (christmas) {
            rows.add(festive());
        }
        StringBuilder body = new StringBuilder();
        body.append("<h1 style=\"margin:0 0 18px;%sfont-size:25px;line-height:1.25;font-weight:700;color:#131313;\">%s</h1>\n"
                .formatted(FONT, escape(letter.title())));
        if (letter.name() != null) {
            body.append(paragraph("Hallo " + letter.name() + ","));
        }
        letter.before().forEach(p -> body.append(paragraph(p)));
        if (letter.code() != null) {
            body.append("""
                    <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="margin:22px 0;"><tr>\
                    <td align="center" bgcolor="#f4f3f1" style="padding:20px 8px;background:#f4f3f1;border-left:4px solid #e3121b;\
                    font-family:Consolas,Menlo,'Courier New',monospace;font-size:30px;font-weight:700;letter-spacing:5px;color:#131313;">%s</td>\
                    </tr></table>
                    """.formatted(escape(letter.code())));
        }
        letter.after().forEach(p -> body.append(paragraph(p)));
        if (url != null) {
            body.append("""
                    <table role="presentation" cellpadding="0" cellspacing="0" style="margin:24px 0 8px;"><tr>\
                    <td bgcolor="#c40f17" style="background:#c40f17;border-radius:4px;mso-padding-alt:13px 26px;"><a href="%s" style="display:inline-block;padding:13px 26px;%s\
                    font-size:16px;font-weight:700;color:#ffffff;text-decoration:none;">Zum Spiel</a></td></tr></table>
                    """.formatted(escape(url), FONT));
        }
        rows.add("<tr><td style=\"padding:32px 32px 24px;\">\n" + body + "</td></tr>\n");
        String small = letter.small() == null ? "" : escape(letter.small()) + "<br><br>";
        rows.add("""
                <tr><td style="padding:18px 32px 26px;border-top:1px solid #e2e0dc;%sfont-size:13px;line-height:1.5;color:#5f5c57;">\
                %sDein Team von Leitstelle-Live</td></tr>
                """.formatted(FONT, small));
        return """
                <!DOCTYPE html>
                <html lang="de"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
                <title>%s</title></head>
                <body style="margin:0;padding:0;background:#e9e7e3;">
                <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" bgcolor="#e9e7e3" style="background:#e9e7e3;"><tr>
                <td align="center" style="padding:24px 10px;">
                <!--[if mso]><table role="presentation" width="560" cellpadding="0" cellspacing="0"><tr><td><![endif]-->
                <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" bgcolor="#ffffff" style="max-width:560px;background:#ffffff;">
                %s</table>
                <!--[if mso]></td></tr></table><![endif]-->
                </td></tr></table>
                </body></html>
                """.formatted(escape(letter.subject()), String.join("", rows));
    }

    /** Lichterkette und Gruß vor dunklem Tannengrün, nur aus Farben und Schrift. */
    private static String festive() {
        StringBuilder lights = new StringBuilder();
        for (int i = 0; i < LIGHT_COUNT; i++) {
            // Abwechselnd höher und tiefer, damit die Kette durchhängt.
            lights.append("<td align=\"center\" valign=\"top\" style=\"padding-top:%dpx;font-family:Arial,sans-serif;font-size:17px;line-height:15px;"
                    .formatted(i % 4 == 0 ? 0 : i % 4 == 2 ? 9 : 6))
                    .append("color:%s;\">&#9679;</td>".formatted(LIGHTS.get(i % LIGHTS.size())));
        }
        return """
                <tr><td bgcolor="#123524" style="padding:0 20px 24px;background:#123524;">
                <table role="presentation" width="100%%" cellpadding="0" cellspacing="0"><tr>%s</tr></table>
                <div style="padding-top:20px;text-align:center;%sfont-size:23px;line-height:1.3;font-weight:700;color:#ffffff;">\
                <span style="color:#cfe3d6;">&#10052;&#xFE0E;</span>&nbsp; Frohe Weihnachten &nbsp;<span style="color:#cfe3d6;">&#10052;&#xFE0E;</span></div>
                <div style="padding-top:8px;text-align:center;%sfont-size:15px;line-height:1.5;color:#dbe8df;">%s</div>
                </td></tr>
                """.formatted(lights, FONT, FONT, escape(WISH));
    }

    private static String paragraph(String text) {
        return "<p style=\"margin:0 0 14px;%sfont-size:16px;line-height:1.55;color:#2b2a28;\">%s</p>\n".formatted(FONT, escape(text));
    }

    private static String escape(String text) {
        return HtmlUtils.htmlEscape(text, "UTF-8");
    }
}
