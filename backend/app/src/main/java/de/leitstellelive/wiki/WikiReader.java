package de.leitstellelive.wiki;

import de.leitstellelive.content.Organization;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.help.Wording;
import de.leitstellelive.site.Subsites;
import de.leitstellelive.users.SiteAddress;
import de.leitstellelive.wiki.Wiki.Column;
import de.leitstellelive.wiki.Wiki.Entry;
import de.leitstellelive.wiki.Wiki.Page;
import de.leitstellelive.wiki.Wiki.Section;
import de.leitstellelive.wiki.WikiIndex.Snapshot;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;
import org.springframework.stereotype.Service;

/** Alles, was sich im Wiki aufrufen lässt: Übersicht, Listen mit Filtern, Suche und einzelne Seiten. */
@Service
public class WikiReader {

    private static final int PER_PAGE = 100;
    private static final int HITS = 8;
    private static final int LONGEST = 100;

    public record Options(boolean open, boolean surprises) {
    }

    record Part(String key, String title, String about, int entries) {
    }

    /** @param game Adresse des Spiels, @param forum Adresse des Forums, beide {@code null}, solange es keine gibt */
    record Info(boolean open, String game, String forum, List<Part> sections) {
    }

    /** Auswahl in einem Filter. @param kind Zwischenüberschrift */
    record Choice(String key, String label, String kind, long entries) {
    }

    /** @param art gewünschte Funktion, Ausbildung oder Gebäude, @param ab ob absteigend sortiert wird */
    record Filter(String org, String gruppe, String art, String q, Integer sort, boolean ab, int seite) {
        static final Filter NONE = new Filter(null, null, null, null, null, false, 1);
    }

    record Listing(Part section, List<Column> columns, List<Choice> orgs, List<Choice> groups, String filter, List<Choice> tags, List<Entry> entries, long total, int page, int pages) {
    }

    /** Treffer eines Bereichs. */
    public record Hits(String section, String title, long total, List<Entry> entries) {
    }

    private final WikiIndex index;
    private final WikiPages pages;
    private final GameSettings settings;
    private final Subsites sites;
    private final SiteAddress game;

    WikiReader(WikiIndex index, WikiPages pages, GameSettings settings, Subsites sites, SiteAddress game) {
        this.index = index;
        this.pages = pages;
        this.settings = settings;
        this.sites = sites;
        this.game = game;
    }

    public Options options() {
        return new Options(settings.getBoolean("wiki.open"), settings.getBoolean("wiki.surprises"));
    }

    public void save(Options options) {
        settings.set("wiki.open", options.open);
        settings.set("wiki.surprises", options.surprises);
    }

    /** Vollständige Adresse einer Seite für Links von außen, leer, solange das Wiki nicht erreichbar oder geschlossen ist. */
    public Optional<String> link(String path) {
        return settings.getBoolean("wiki.open") ? sites.linked(Subsites.WIKI).map(u -> u + path) : Optional.empty();
    }

    Info info() {
        boolean open = settings.getBoolean("wiki.open");
        Snapshot now = open ? index.now() : null;
        return new Info(open, game.known().orElse(null), sites.linked(Subsites.FORUM).orElse(null),
                now == null ? List.of() : Arrays.stream(Section.values()).map(s -> part(s, now)).toList());
    }

    private static Part part(Section section, Snapshot now) {
        return new Part(section.key, section.title, section.about, now.of(section).size());
    }

    Listing list(String key, Filter wanted) {
        Section section = section(key);
        Snapshot now = index.now();
        List<Entry> all = now.of(section);
        List<Entry> org = keep(all, blank(wanted.org) ? null : e -> wanted.org.equals(e.org()));
        List<Entry> tagged = keep(org, blank(wanted.art) ? null : e -> e.tags().contains(wanted.art));
        List<Entry> found = keep(tagged, blank(wanted.gruppe) ? null : e -> wanted.gruppe.equals(e.group()));
        if (!blank(wanted.q)) {
            found = matching(found, shortened(wanted.q));
        }
        if (wanted.sort != null && wanted.sort >= -1 && wanted.sort < section.columns.size()) {
            Comparator<Entry> by = wanted.sort < 0 ? Comparator.comparing(e -> e.bare().title()) : Comparator.comparing(e -> e.values().get(wanted.sort));
            found = found.stream().sorted(wanted.ab ? by.reversed() : by).toList();
        }
        int pages = Math.max(1, (found.size() + PER_PAGE - 1) / PER_PAGE);
        int page = Math.max(1, Math.min(pages, wanted.seite));
        return new Listing(part(section, now), section.columns, count(all, Entry::org, o -> new Choice(o, Wording.org(o), null, 0), Comparator.comparingInt(c -> WikiIndex.rank(c.key))),
                count(tagged, Entry::group, g -> new Choice(g, g.isEmpty() ? "Alltag" : g, null, 0), null), section.filter,
                section.filter == null ? List.of() : tags(org), found.subList((page - 1) * PER_PAGE, Math.min(found.size(), page * PER_PAGE)), found.size(), page, pages);
    }

    private static List<Entry> keep(List<Entry> entries, java.util.function.Predicate<Entry> wanted) {
        return wanted == null ? entries : entries.stream().filter(wanted).toList();
    }

    private static List<Choice> count(List<Entry> entries, Function<Entry, String> key, Function<String, Choice> choice, Comparator<Choice> order) {
        Map<String, Long> counts = new LinkedHashMap<>();
        entries.stream().map(key).filter(k -> k != null).forEach(k -> counts.merge(k, 1L, Long::sum));
        Stream<Choice> choices = counts.entrySet().stream().map(e -> {
            Choice c = choice.apply(e.getKey());
            return new Choice(c.key, c.label, c.kind, e.getValue());
        });
        return (order == null ? choices : choices.sorted(order)).toList();
    }

    private List<Choice> tags(List<Entry> entries) {
        Map<String, Long> counts = new LinkedHashMap<>();
        entries.forEach(e -> e.tags().forEach(t -> counts.merge(t, 1L, Long::sum)));
        return counts.entrySet().stream().map(e -> {
            WikiIndex.Label label = index.label(e.getKey());
            return new Choice(e.getKey(), label.name(), label.kind(), e.getValue());
        }).sorted(Comparator.comparing(Choice::kind, Comparator.comparingInt(List.of("Fahrzeug", "Ausbildung", "Gebäude")::indexOf)).thenComparing(c -> Wiki.bare(c.label))).toList();
    }

    private static String shortened(String text) {
        String words = text.strip();
        return words.length() > LONGEST ? words.substring(0, LONGEST) : words;
    }

    /** Treffer aus allen Bereichen, die besten zuerst. */
    public List<Hits> search(String text) {
        String words = text == null ? "" : shortened(text);
        if (Wiki.bare(words).length() < 2) {
            return List.of();
        }
        Snapshot now = index.now();
        List<Hits> result = new ArrayList<>();
        for (Section section : Section.values()) {
            List<Entry> found = matching(now.of(section), words);
            if (!found.isEmpty()) {
                result.add(new Hits(section.key, section.title, found.size(), found.stream().limit(HITS).toList()));
            }
        }
        String wanted = Wiki.bare(words);
        // Steht irgendwo genau das Gesuchte, kommt dieser Bereich nach vorn.
        result.sort(Comparator.comparingInt(h -> score(h.entries.get(0), wanted)));
        return result;
    }

    /** Der beste einzelne Treffer. */
    public Optional<Entry> best(String text) {
        return search(text).stream().findFirst().map(h -> h.entries.get(0));
    }

    private static List<Entry> matching(List<Entry> entries, String text) {
        List<String> words = Arrays.stream(text.split("\\s+")).map(Wiki::bare).filter(w -> !w.isEmpty()).toList();
        String whole = Wiki.bare(text);
        record Rated(Entry entry, int score) {
        }
        return entries.stream().map(e -> new Rated(e, score(e, whole))).filter(r -> r.score < NOT_IN_NAME || contains(r.entry, words)).sorted(Comparator.comparingInt(Rated::score)).map(Rated::entry).toList();
    }

    private static final int NOT_IN_NAME = 4;

    /** Je kleiner, desto besser trifft es den Namen. */
    private static int score(Entry e, String wanted) {
        String title = e.bare().title();
        String name = e.bare().name();
        return title.equals(wanted) || name.equals(wanted) ? 0 : title.startsWith(wanted) ? 1 : name.startsWith(wanted) ? 2 : title.contains(wanted) || name.contains(wanted) ? 3 : NOT_IN_NAME;
    }

    private static boolean contains(Entry e, List<String> words) {
        return !words.isEmpty() && words.stream().allMatch(e.bare().all()::contains);
    }

    public Page page(String section, String key) {
        return pages.page(section(section), key);
    }

    /** Auch für das Admin-Panel, das einen Hinweis einem Eintrag zuordnet. */
    public Optional<String> title(String subject) {
        return Optional.ofNullable(index.now().paths().get(subject)).map(Entry::title);
    }

    private static Section section(String key) {
        Section section = Section.of(key);
        if (section == null) {
            throw ApiException.notFound("Diesen Bereich gibt es im Wiki nicht.");
        }
        return section;
    }

    private static boolean blank(String text) {
        return text == null || text.isBlank();
    }
}
