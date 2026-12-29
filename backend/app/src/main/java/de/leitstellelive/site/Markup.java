package de.leitstellelive.site;

import java.util.regex.Pattern;

/** Überschriften, Listen, Absätze und fette Stellen als HTML. Andere Formatierungen fallen weg, der Text bleibt. */
public final class Markup {

    private static final Pattern BOLD = Pattern.compile("\\*\\*(.+?)\\*\\*");

    /** Endet an der nächsten Klammer. Sonst dauert ein Text aus lauter öffnenden Klammern quadratisch lange. */
    private static final Pattern LINK = Pattern.compile("\\[([^\\[\\]]+)]\\([^()]*\\)");

    private Markup() {
    }

    public static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }

    /** @param top Ebene der größten Überschrift */
    public static String html(String text, int top) {
        StringBuilder html = new StringBuilder();
        StringBuilder open = new StringBuilder();
        String tag = "";
        boolean list = false;
        for (String line : (text + "\n").split("\\R", -1)) {
            String plain = line.strip().replaceFirst("^> ", "").replaceFirst("^\\d+\\. ", "- ");
            boolean heading = plain.matches("#{1,4} .+");
            boolean item = plain.matches("[-*] .+");
            if (plain.isEmpty() || heading || item) {
                close(html, open, tag);
                if (list && !item) {
                    html.append("</ul>\n");
                    list = false;
                }
                tag = "";
            }
            if (heading) {
                int level = Math.min(6, Math.max(top, top - 2 + plain.indexOf(' ')));
                html.append("<h").append(level).append('>').append(inline(plain.substring(plain.indexOf(' ') + 1))).append("</h").append(level).append(">\n");
            } else if (item) {
                if (!list) {
                    html.append("<ul>\n");
                    list = true;
                }
                tag = "li";
                open.append(plain.substring(2));
            } else if (!plain.isEmpty()) {
                tag = tag.isEmpty() ? "p" : tag;
                open.append(open.isEmpty() ? "" : " ").append(plain);
            }
        }
        return html.toString();
    }

    private static void close(StringBuilder html, StringBuilder open, String tag) {
        if (!tag.isEmpty()) {
            html.append('<').append(tag).append('>').append(inline(open.toString())).append("</").append(tag).append(">\n");
        }
        open.setLength(0);
    }

    private static String inline(String text) {
        return BOLD.matcher(escape(LINK.matcher(text).replaceAll("$1"))).replaceAll("<strong>$1</strong>").replaceAll("__|~~|`|\\|\\|", "").replaceAll("\\*([^*]+)\\*", "$1");
    }
}
