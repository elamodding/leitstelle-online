package de.leitstellelive.press;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.WorldChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.events.EventService;
import de.leitstellelive.events.GameEvent;
import de.leitstellelive.news.NewsService;
import de.leitstellelive.press.Press.Entry;
import de.leitstellelive.press.Press.Kind;
import de.leitstellelive.press.Press.Neighbor;
import de.leitstellelive.press.Press.Page;
import de.leitstellelive.press.Press.Phase;
import de.leitstellelive.press.Press.Story;
import de.leitstellelive.site.SubsitePages;
import de.leitstellelive.site.Subsites;
import de.leitstellelive.system.Changelog;
import de.leitstellelive.users.SiteAddress;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Sammelt Updates, Events und Ankündigungen für die News-Website. */
@Service
public class PressReader {

    private static final int PER_PAGE = 20;
    private static final int TEASER = 260;
    /** Nach jeder Änderung baut sich alles neu auf, die Zeit fängt nur Beginn und Ende der Events ab. */
    private static final long KEEP_MS = 30_000;
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final String IMAGES = "/api/v1/news/web/bild/";

    record Part(String key, String title, String one, String about, long entries) {
    }

    /** @param now laufende und angekündigte Events, @param game Adresse des Spiels, @param forum des Forums, @param wiki des Wikis, {@code null}, solange es keine gibt */
    record Info(boolean open, String game, String forum, String wiki, List<Part> kinds, List<Entry> now) {
    }

    record Listing(List<Entry> entries, long total, int page, int pages) {
    }

    private record Snapshot(List<Story> stories, long builtAt) {
    }

    private final NewsService news;
    private final EventService events;
    private final GameSettings settings;
    private final Subsites sites;
    private final SiteAddress game;
    /** Die Änderungsliste kommt mit dem Spiel und ändert sich erst mit dem nächsten Update. */
    private final List<Story> updates = Changelog.read().stream().map(PressReader::update).toList();
    private volatile Snapshot snapshot;

    PressReader(NewsService news, EventService events, GameSettings settings, Subsites sites, SiteAddress game) {
        this.news = news;
        this.events = events;
        this.settings = settings;
        this.sites = sites;
        this.game = game;
    }

    public boolean open() {
        return settings.getBoolean("newsSite.open");
    }

    public void open(boolean open) {
        settings.set("newsSite.open", open);
    }

    /** Adresse eines Artikels, solange die Website erreichbar ist und ihn zeigt. */
    public Optional<String> articleLink(long id) {
        String start = "/" + Kind.NEWS.key + "/" + id + "-";
        return link(stories().stream().map(s -> s.entry().path()).filter(p -> p.startsWith(start)).findFirst().orElse(null));
    }

    public Optional<String> updateLink(String version) {
        return link("/" + Kind.UPDATE.key + "/" + version);
    }

    private Optional<String> link(String path) {
        return path == null || !open() ? Optional.empty() : sites.linked(Subsites.NEWS).map(u -> u + path);
    }

    Info info() {
        boolean open = open();
        List<Story> all = open ? stories() : List.of();
        return new Info(open, game.known().orElse(null), sites.linked(Subsites.FORUM).orElse(null), sites.linked(Subsites.WIKI).orElse(null),
                Stream.of(Kind.values()).map(k -> new Part(k.key, k.title, k.one, k.about, all.stream().filter(s -> s.entry().kind() == k).count())).toList(),
                all.stream().map(Story::entry).filter(e -> e.phase() == Phase.RUNNING || e.phase() == Phase.SOON)
                        .sorted(Comparator.comparing(Entry::phase).reversed().thenComparing(Entry::at)).toList());
    }

    /** @param kind Schlüssel der Art, {@code null} oder leer für alle */
    Listing list(String kind, int page) {
        Kind wanted = kind == null || kind.isEmpty() ? null : Kind.of(kind);
        if (wanted == null && kind != null && !kind.isEmpty()) {
            throw ApiException.notFound("Diese Seite gibt es nicht.");
        }
        List<Entry> found = stories().stream().map(Story::entry).filter(e -> wanted == null || e.kind() == wanted).sorted(Comparator.comparing(Entry::pinned).reversed()).toList();
        int pages = Math.max(1, (found.size() + PER_PAGE - 1) / PER_PAGE);
        int shown = Math.max(1, Math.min(page, pages));
        return new Listing(found.subList((shown - 1) * PER_PAGE, Math.min(found.size(), shown * PER_PAGE)), found.size(), shown, pages);
    }

    /** Findet die Seite auch, wenn sich der Titel seit dem Teilen des Links geändert hat. */
    Page page(String kindKey, String key) {
        Kind kind = Kind.of(kindKey);
        List<Story> same = stories().stream().filter(s -> s.entry().kind() == kind).toList();
        String wanted = "/" + kindKey + "/" + (kind == Kind.UPDATE ? key : key.replaceFirst("-.*", ""));
        for (int i = 0; i < same.size(); i++) {
            Story story = same.get(i);
            if (story.entry().path().equals(wanted) || kind != Kind.UPDATE && story.entry().path().startsWith(wanted + "-")) {
                return new Page(story.entry(), story.text(), story.facts(), story.author(), story.changedAt(), neighbor(same, i - 1), neighbor(same, i + 1));
            }
        }
        throw ApiException.notFound("Diese Meldung gibt es nicht oder nicht mehr.");
    }

    private static Neighbor neighbor(List<Story> list, int i) {
        return i < 0 || i >= list.size() ? null : new Neighbor(list.get(i).entry().path(), list.get(i).entry().title());
    }

    /** Nur Bilder von Artikeln, die auf der Website stehen. */
    Optional<NewsService.Picture> picture(long id) {
        return stories().stream().anyMatch(s -> s.entry().image() != null && s.entry().path().startsWith("/" + Kind.NEWS.key + "/" + id + "-")) ? news.picture(id) : Optional.empty();
    }

    List<Story> stories() {
        Snapshot known = snapshot;
        if (known != null && System.currentTimeMillis() - known.builtAt < KEEP_MS) {
            return known.stories;
        }
        synchronized (this) {
            if (snapshot == null || snapshot == known) {
                long started = System.currentTimeMillis();
                snapshot = new Snapshot(build(), started);
            }
            return snapshot.stories;
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void on(WorldChanged event) {
        synchronized (this) {
            snapshot = null;
        }
    }

    private List<Story> build() {
        Instant now = Instant.now();
        List<Story> all = new ArrayList<>();
        news.onSite().forEach(a -> all.add(new Story(new Entry(Kind.NEWS, "/" + Kind.NEWS.key + "/" + a.id() + "-" + SubsitePages.slug(a.title()), a.title(), teaser(a.text()), a.publishedAt(), null, false,
                null, a.pinned(), a.imageAt() == null ? null : IMAGES + a.id() + "?v=" + a.imageAt().toEpochMilli()), a.text(), List.of(), a.author(),
                a.updatedAt().isAfter(a.publishedAt().plusSeconds(60)) ? a.updatedAt() : null)));
        events.open().forEach(e -> all.add(event(e, now)));
        all.addAll(updates);
        // Was erst kommt, steht oben im eigenen Kasten und in der Liste nicht vor den Meldungen von heute.
        all.sort(Comparator.comparing((Story s) -> s.entry().at() == null ? Instant.EPOCH : s.entry().at().isAfter(now) ? now : s.entry().at()).reversed());
        return List.copyOf(all);
    }

    private static Story update(Changelog.Section section) {
        String text = Changelog.forPlayers(section.text()).replaceAll("\n{3,}", "\n\n");
        return new Story(new Entry(Kind.UPDATE, "/" + Kind.UPDATE.key + "/" + section.version(), "Version " + section.version(), teaser(text),
                section.date() == null ? null : section.date().atStartOfDay(ZONE).toInstant(), null, true, null, false, null), text, List.of(), null, null);
    }

    private static Story event(GameEvent e, Instant now) {
        Phase phase = e.startAt().isAfter(now) ? Phase.SOON : e.isRunning(now) ? Phase.RUNNING : Phase.OVER;
        List<String> facts = effects(e);
        return new Story(new Entry(Kind.EVENT, "/" + Kind.EVENT.key + "/" + e.id() + "-" + SubsitePages.slug(e.name()), e.name(),
                e.description().isBlank() ? String.join(", ", facts) : teaser(e.description()), e.startAt(), e.endAt(), false, phase, false, null), e.description(), facts, null, null);
    }

    /** Was ein Event bringt, mit denselben Worten wie im Spiel. */
    private static List<String> effects(GameEvent e) {
        String where = e.area() == null ? "" : " im betroffenen Gebiet";
        List<String> list = new ArrayList<>();
        if (e.creditsPercent() > 0) {
            list.add("+" + e.creditsPercent() + " % Credits für Einsätze");
        }
        if (e.discountPercent() > 0) {
            list.add(e.discountPercent() + " % Rabatt auf Gebäude und Fahrzeuge");
        }
        if (e.ratePercent() > 0) {
            list.add(e.ratePercent() + " % mehr Einsätze" + (where.isEmpty() ? "" : " für Wachen" + where));
        }
        if (!e.templates().isEmpty()) {
            list.add("Besondere Einsätze" + where);
        }
        if (e.goal() > 0) {
            list.add(String.format(Locale.GERMANY, "%,d Credits Belohnung für %,d abgeschlossene Einsätze", e.rewardCredits(), e.goal()));
        }
        return list;
    }

    /** Der erste Absatz ohne Formatierung, bei einer Liste ihre ersten Punkte. */
    static String teaser(String text) {
        String first = Stream.of(text.strip().split("\\n\\s*\\n")).filter(p -> !p.strip().matches("#{1,4} [^\\n]*")).findFirst().orElse(text);
        String plain = first.replaceAll("(?m)^\\s*(#{1,4} |[-*] |> |\\d+\\. )", "").replaceAll("\\[([^\\]]+)]\\([^)]*\\)", "$1").replaceAll("\\*\\*|__|~~|`|\\|\\|", "").replaceAll("\\s+", " ").strip();
        return plain.length() > TEASER ? plain.substring(0, TEASER).replaceAll("\\s+\\S*$", "") + " …" : plain;
    }
}
