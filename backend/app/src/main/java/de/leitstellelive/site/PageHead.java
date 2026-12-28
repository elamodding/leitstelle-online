package de.leitstellelive.site;

/** Alles im Kopf einer Seite, was Suchmaschinen und Vorschauen auswerten. */
public final class PageHead {

    static final String PICTURE = "/vorschau.png";

    private PageHead() {
    }

    /**
     * @param site    Name der Website
     * @param address ihre Adresse ohne Schrägstrich am Ende, {@code null}, solange keine bekannt ist
     * @param path    Pfad der Seite
     */
    public static String of(String site, String title, String description, boolean indexed, String address, String path) {
        return of(site, title, description, indexed, address, path, null);
    }

    /** @param picture Pfad eines eigenen Vorschaubilds, {@code null} für das übliche */
    public static String of(String site, String title, String description, boolean indexed, String address, String path, String picture) {
        StringBuilder head = new StringBuilder("<title>" + Markup.escape(title) + "</title>\n");
        meta(head, "name", "description", description);
        meta(head, "name", "robots", indexed ? "index, follow, max-image-preview:large" : "noindex");
        meta(head, "property", "og:type", "website");
        meta(head, "property", "og:site_name", site);
        meta(head, "property", "og:locale", "de_DE");
        meta(head, "property", "og:title", title);
        meta(head, "property", "og:description", description);
        meta(head, "name", "twitter:card", "summary_large_image");
        if (address != null) {
            head.append("<link rel=\"canonical\" href=\"").append(Markup.escape(address + path)).append("\" />\n");
            meta(head, "property", "og:url", address + path);
            meta(head, "property", "og:image", address + (picture == null ? PICTURE : picture));
            if (picture == null) {
                meta(head, "property", "og:image:width", "1200");
                meta(head, "property", "og:image:height", "630");
            }
        }
        return head.toString();
    }

    static void meta(StringBuilder head, String kind, String name, String value) {
        head.append("<meta ").append(kind).append("=\"").append(name).append("\" content=\"").append(Markup.escape(value)).append("\" />\n");
    }
}
