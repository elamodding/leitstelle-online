package de.leitstellelive.wiki;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.BuildingType;
import de.leitstellelive.content.Catalog.EquipmentType;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog.Training;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.content.Organization;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.economy.Prices;
import de.leitstellelive.help.Handbook;
import de.leitstellelive.help.Wording;
import de.leitstellelive.wiki.Wiki.Entry;
import de.leitstellelive.wiki.Wiki.Section;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Alle Einträge des Wikis aus den Inhalten des Spiels, im Speicher gehalten und jede Minute neu aufgebaut. */
@Service
class WikiIndex {

    static final String MAJOR = "Großlage";
    static final String SEASON = "Saison";
    private static final String TEAM = "Vom Team";
    private static final long KEEP_MS = 60_000;

    /**
     * Stand des Wikis.
     *
     * @param sections  Einträge je Bereich in der üblichen Reihenfolge
     * @param paths     Eintrag zu jedem Pfad, ohne Schrägstrich am Anfang
     * @param missions  Vorlagen aller Einsätze nach Schlüssel
     * @param byTag     Einsätze, die eine Funktion oder Ausbildung verlangen oder ein Gebäude voraussetzen
     * @param guides    Texte der Anleitungen nach Schlüssel
     * @param notes     Hinweise des Teams nach Pfad des Eintrags
     */
    record Snapshot(long builtAt, Map<Section, List<Entry>> sections, Map<String, Entry> paths, Map<String, MissionTemplate> missions,
                    Map<String, List<Entry>> byTag, Map<String, String> guides,
                    Map<String, List<Wiki.Note>> notes) {

        List<Entry> of(Section section) {
            return sections.get(section);
        }

        Entry get(Section section, String key) {
            return paths.get(section.key + "/" + key);
        }
    }

    private final Catalog catalog;
    private final Prices prices;
    private final Wording words;
    private final Handbook handbook;
    private final WikiArticles articles;
    private final GameSettings settings;
    private final Json json;
    private final AtomicLong changes = new AtomicLong();
    private volatile Snapshot snapshot;

    WikiIndex(Catalog catalog, Prices prices, Wording words, Handbook handbook, WikiArticles articles, GameSettings settings, Json json) {
        this.catalog = catalog;
        this.prices = prices;
        this.words = words;
        this.handbook = handbook;
        this.articles = articles;
        this.settings = settings;
        this.json = json;
    }

    Snapshot now() {
        Snapshot known = snapshot;
        if (known != null && System.currentTimeMillis() - known.builtAt < KEEP_MS) {
            return known;
        }
        synchronized (this) {
            Snapshot current = snapshot;
            if (current != null && current != known) {
                return current;
            }
            long before = changes.get();
            Snapshot built = build();
            // Hat das Team währenddessen etwas geändert, gilt dieser Stand nur für diesen Aufruf.
            snapshot = built;
            if (changes.get() != before) {
                snapshot = null;
            }
            return built;
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    void on(WikiArticles.Changed event) {
        refresh();
    }

    /** Beim nächsten Aufruf baut sich alles neu auf. */
    void refresh() {
        changes.incrementAndGet();
        snapshot = null;
    }

    private Snapshot build() {
        Map<Section, List<Entry>> sections = new EnumMap<>(Section.class);
        sections.put(Section.VEHICLES, catalog.vehicleTypes().stream().filter(VehicleType::active).sorted(order(VehicleType::org, v -> v.capabilities().path("order").asInt(99_999)))
                .map(v -> entry(Section.VEHICLES, v.key(), v.shortName(), v.name(), v.org(), group(v.capabilities().path("category").asText()),
                        List.of((long) v.maxCrew(), prices.vehicle(v.cost())), roles(v.capabilities()))).toList());
        sections.put(Section.BUILDINGS, catalog.buildingTypes().stream().filter(BuildingType::active).sorted(order(BuildingType::org, b -> 0))
                .map(b -> entry(Section.BUILDINGS, b.key(), b.name(), "", b.org(), kind(b),
                        List.of(Math.round(words.buildMinutes(b.capacity().buildMinutes())), prices.building(b.cost())), List.of())).toList());
        Map<String, String> places = catalog.buildingTypes().stream().collect(Collectors.toMap(BuildingType::key, BuildingType::org));
        Function<EquipmentType, String> owner = e -> e.allowedBuildings().stream().map(places::get).filter(o -> o != null).findFirst().orElse("fire");
        sections.put(Section.EQUIPMENT, catalog.equipmentTypes().stream().filter(EquipmentType::active)
                .sorted(Comparator.<EquipmentType>comparingInt(e -> rank(owner.apply(e))).thenComparing(EquipmentType::kind)
                        .thenComparingInt(e -> e.capabilities().path("order").asInt(99_999)).thenComparing(EquipmentType::shortName))
                .map(e -> entry(Section.EQUIPMENT, e.key(), e.shortName(), e.name(), owner.apply(e), Wording.kind(e), List.of(prices.vehicle(e.cost())), roles(e.capabilities()))).toList());
        sections.put(Section.TRAININGS, catalog.trainings().stream().filter(Training::active).sorted(order(Training::org, t -> 0).thenComparing(Training::name))
                .map(t -> entry(Section.TRAININGS, t.key(), t.name(), "", t.org(), "", List.of(Math.round(words.courseMinutes(t)), t.cost()), List.of())).toList());
        Map<String, MissionTemplate> missions = new LinkedHashMap<>();
        List<Entry> calls = missions(missions);
        sections.put(Section.MISSIONS, calls);
        Map<String, String> guides = new HashMap<>();
        Map<String, List<Wiki.Note>> notes = new HashMap<>();
        sections.put(Section.GUIDES, guides(guides, notes));

        // Was zusammengehört, steht zusammen, in der Reihenfolge des ersten Eintrags.
        sections.replaceAll((section, list) -> list.stream().collect(Collectors.groupingBy(e -> e.org() + "|" + e.group(), LinkedHashMap::new, Collectors.toList()))
                .values().stream().flatMap(List::stream).toList());
        Map<String, Entry> paths = new HashMap<>();
        sections.values().forEach(list -> list.forEach(e -> paths.put(e.path().substring(1), e)));
        Map<String, List<Entry>> byTag = new HashMap<>();
        calls.forEach(e -> e.tags().forEach(t -> byTag.computeIfAbsent(t, k -> new ArrayList<>()).add(e)));
        return new Snapshot(System.currentTimeMillis(), sections, paths, missions, byTag, guides, notes);
    }

    private List<Entry> missions(Map<String, MissionTemplate> known) {
        double factor = settings.getDouble("missions.workFactor");
        Set<String> places = catalog.buildingTypes().stream().filter(BuildingType::active).map(BuildingType::key).collect(Collectors.toSet());
        record Kind(MissionTemplate template, String group) {
        }
        return Stream.of(catalog.missionTemplates().stream().map(t -> new Kind(t, "")), (settings.getBoolean("feature.majorMissions") ? catalog.majorTemplates() : List.<MissionTemplate>of()).stream().map(t -> new Kind(t, MAJOR)),
                        catalog.seasonalTemplates().stream().map(t -> new Kind(t, SEASON))).flatMap(s -> s)
                .sorted(Comparator.<Kind>comparingInt(k -> rank(k.template.org())).thenComparing(k -> k.group).thenComparingLong(k -> k.template.credits()).thenComparing(k -> k.template.keyword()))
                .map(k -> {
                    MissionTemplate t = k.template;
                    known.put(t.key(), t);
                    Set<String> needed = new LinkedHashSet<>();
                    requirements(t).forEach(r -> {
                        String type = r.path("type").asText();
                        if (type.equals("vehicle") || type.equals("training")) {
                            needed.add(r.path(type.equals("vehicle") ? "role" : "key").asText());
                        }
                    });
                    t.unlock().path("buildings").fieldNames().forEachRemaining(b -> {
                        if (places.contains(b)) {
                            needed.add(b);
                        }
                    });
                    return entry(Section.MISSIONS, t.key(), t.keyword(), "", t.org(), k.group, List.of(t.procedure() == Catalog.Procedure.GUARD ? t.durationSeconds() : Math.round(t.durationSeconds() / factor), words.credits(t)), List.copyOf(needed));
                }).toList();
    }

    private Stream<JsonNode> requirements(MissionTemplate template) {
        return StreamSupport.stream(json.read(template.requirementsJson(), JsonNode.class).spliterator(), false);
    }

    private List<Entry> guides(Map<String, String> texts, Map<String, List<Wiki.Note>> notes) {
        Map<String, List<Entry>> groups = new LinkedHashMap<>();
        for (Handbook.Guide guide : handbook.guides()) {
            String key = slug(guide.title());
            texts.put(key, guide.text());
            groups.computeIfAbsent(guide.group(), g -> new ArrayList<>())
                    .add(new Entry(Section.GUIDES, path(Section.GUIDES, key), guide.title(), "", null, guide.group(), List.of(), List.of(), guide.words() + " " + guide.text()));
        }
        for (WikiArticles.Article article : articles.visible()) {
            if (article.subject() != null) {
                notes.computeIfAbsent(article.subject(), s -> new ArrayList<>()).add(new Wiki.Note(article.title(), article.text()));
                continue;
            }
            // Die Nummer hält die Adresse eindeutig, auch bei gleichen Titeln.
            String key = "t" + article.id() + "-" + slug(article.title());
            texts.put(key, article.text());
            groups.computeIfAbsent(TEAM, g -> new ArrayList<>())
                    .add(new Entry(Section.GUIDES, path(Section.GUIDES, key), article.title(), "", null, TEAM, List.of(), List.of(), article.text()));
        }
        return groups.values().stream().flatMap(Collection::stream).toList();
    }

    private Entry entry(Section section, String key, String title, String name, String org, String group, List<Long> values, List<String> tags) {
        String roles = tags.stream().map(t -> label(t).name).collect(Collectors.joining(" "));
        return new Entry(section, path(section, key), title, name.equals(title) ? "" : name, org, group, values, tags, group + " " + roles);
    }

    /** @param kind ob die Funktion eines Fahrzeugs, eine Ausbildung oder ein Gebäude gemeint ist */
    record Label(String kind, String name) {
    }

    /** Funktionen sind groß geschrieben, Ausbildungen und Gebäude klein. Kein Schlüssel kommt doppelt vor. */
    Label label(String tag) {
        if (!tag.equals(tag.toLowerCase(Locale.ROOT))) {
            return new Label("Fahrzeug", catalog.role(tag).label());
        }
        return catalog.buildingTypes().stream().filter(b -> b.key().equals(tag)).findFirst().map(b -> new Label("Gebäude", b.name()))
                .orElseGet(() -> new Label("Ausbildung", catalog.trainingName(tag)));
    }

    private static String path(Section section, String key) {
        return "/" + section.key + "/" + key;
    }

    private static String group(String category) {
        return category.isEmpty() ? "Weitere Fahrzeuge" : category;
    }

    private static String kind(BuildingType b) {
        return b.capacity().classrooms() > 0 ? "Schulen" : b.capacity().beds() > 0 || b.capacity().clinic() != null ? "Kliniken" : b.capacity().controlCenter() ? "Leitstellen"
                : "ALLIANCE".equals(b.capacity().owner()) ? "Gebäude des Verbunds" : b.baseSlots() > 0 ? "Wachen" : "Weitere Gebäude";
    }

    private static List<String> roles(JsonNode capabilities) {
        Set<String> roles = new LinkedHashSet<>();
        capabilities.path("roles").forEach(r -> roles.add(r.asText()));
        return List.copyOf(roles);
    }

    private static <T> Comparator<T> order(Function<T, String> org, ToIntFunction<T> order) {
        return Comparator.<T>comparingInt(t -> rank(org.apply(t))).thenComparingInt(order);
    }

    /** Reihenfolge der Organisationen wie im Spiel. */
    static int rank(String org) {
        Organization known = Organization.of(org);
        return known == null ? 99 : known.ordinal();
    }

    static String slug(String text) {
        String slug = text.toLowerCase(Locale.GERMAN).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss").replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        return slug.length() > 70 ? slug.substring(0, 70).replaceAll("-$", "") : slug;
    }
}
