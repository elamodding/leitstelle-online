package de.leitstellelive.wiki;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.BuildingType;
import de.leitstellelive.content.Catalog.EquipmentKind;
import de.leitstellelive.content.Catalog.EquipmentType;
import de.leitstellelive.content.Catalog.Extension;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog.PersonGroup;
import de.leitstellelive.content.Catalog.Training;
import de.leitstellelive.content.Catalog.TrainingNeed;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.content.Extra;
import de.leitstellelive.content.Weather;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.economy.Prices;
import de.leitstellelive.geo.Poi;
import de.leitstellelive.help.Wording;
import de.leitstellelive.missions.RequirementRule;
import de.leitstellelive.missions.RequirementRules;
import de.leitstellelive.quests.Holiday;
import de.leitstellelive.wiki.Wiki.Block;
import de.leitstellelive.wiki.Wiki.Drawing;
import de.leitstellelive.wiki.Wiki.Entry;
import de.leitstellelive.wiki.Wiki.Fact;
import de.leitstellelive.wiki.Wiki.Item;
import de.leitstellelive.wiki.Wiki.Link;
import de.leitstellelive.wiki.Wiki.Page;
import de.leitstellelive.wiki.Wiki.Section;
import de.leitstellelive.wiki.WikiIndex.Snapshot;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.springframework.stereotype.Service;

/** Die Seite zu einem Eintrag. Sie entsteht beim Aufruf aus denselben Daten, mit denen das Spiel rechnet. */
@Service
class WikiPages {

    /** So viele Beispiele stehen auf einer Seite, der Rest in der gefilterten Liste. */
    private static final int EXAMPLES = 12;
    private static final int HELPERS = 10;
    private static final Map<String, String> AMOUNTS = new LinkedHashMap<>();
    private static final Map<String, String> PLACES = Map.of("ADDRESS", "beliebige Adresse", "ROAD", "beliebige Straße", "WATER", "Ufer", "MOUNTAIN", "Berg oder Fels", "COAST", "Küste");

    static {
        AMOUNTS.put("water", "Liter Löschwasser");
        AMOUNTS.put("pump", "Liter Pumpenleistung je Minute");
        AMOUNTS.put("foam", "Liter Schaummittel");
        AMOUNTS.put("powder", "Kilogramm Löschpulver");
        AMOUNTS.put("co2", "Kilogramm Kohlendioxid");
        AMOUNTS.put("search", "Punkte Suchleistung");
        AMOUNTS.put("tow", "Plätze zum Abschleppen");
        AMOUNTS.put("care", "Betreuungsplätze");
        AMOUNTS.put("evac", "Plätze zur Evakuierung");
        AMOUNTS.put("meals", "warme Mahlzeiten");
        AMOUNTS.put("drinkwater", "Liter Trinkwasser");
        AMOUNTS.put("fuel", "Liter Kraftstoff");
        AMOUNTS.put("bridge", "Meter Brücke");
        AMOUNTS.put("load", "Plätze für Rollcontainer");
        AMOUNTS.put("treatmentPlaces", "Behandlungsplätze vor Ort");
    }

    private final Catalog catalog;
    private final Prices prices;
    private final RequirementRules rules;
    private final Wording words;
    private final GameSettings settings;
    private final Json json;
    private final WikiIndex index;

    WikiPages(Catalog catalog, Prices prices, RequirementRules rules, Wording words, GameSettings settings, Json json, WikiIndex index) {
        this.catalog = catalog;
        this.prices = prices;
        this.rules = rules;
        this.words = words;
        this.settings = settings;
        this.json = json;
        this.index = index;
    }

    Page page(Section section, String key) {
        Snapshot now = index.now();
        Entry entry = now.get(section, key);
        if (entry == null) {
            throw ApiException.notFound("Diese Seite gibt es im Wiki nicht oder nicht mehr.");
        }
        return switch (section) {
            case VEHICLES -> vehicle(entry, one(catalog.vehicleTypes().stream().filter(v -> v.key().equals(key))), now);
            case BUILDINGS -> building(entry, one(catalog.buildingTypes().stream().filter(b -> b.key().equals(key))), now);
            case EQUIPMENT -> equipment(entry, one(catalog.equipmentTypes().stream().filter(e -> e.key().equals(key))), now);
            case TRAININGS -> training(entry, one(catalog.trainings().stream().filter(t -> t.key().equals(key))), now);
            case MISSIONS -> mission(entry, now.missions().get(key), now);
            case GUIDES -> page(entry, now, now.guides().get(key), List.of(), List.of(guides(entry, now)), null);
        };
    }

    /** Der Stand ist bis zu eine Minute alt, so lange kann etwas schon gelöscht sein. */
    private static <T> T one(Stream<T> found) {
        return found.findFirst().orElseThrow(() -> ApiException.notFound("Diese Seite gibt es im Wiki nicht mehr."));
    }

    private static Page page(Entry e, Snapshot now, String text, List<Fact> facts, List<Block> blocks, Drawing drawing) {
        return new Page(e.section().key, e.path(), e.title(), e.name(), e.org(), e.group(), text == null ? "" : text, facts.stream().filter(Objects::nonNull).toList(),
                blocks.stream().filter(b -> !b.items().isEmpty()).toList(), now.notes().getOrDefault(e.path().substring(1), List.of()), drawing);
    }

    private static Block guides(Entry entry, Snapshot now) {
        return new Block("Mehr zu „" + entry.group() + "“", now.of(Section.GUIDES).stream().filter(e -> e.group().equals(entry.group()) && !e.path().equals(entry.path()))
                .map(e -> new Item(e.title(), e.path(), "")).toList());
    }

    // ---- Fahrzeuge und Ausrüstung

    private Page vehicle(Entry entry, VehicleType v, Snapshot now) {
        List<Fact> facts = new ArrayList<>();
        facts.add(new Fact("Organisation", Wording.org(v.org())));
        facts.add(new Fact("Preis", Wording.credits(prices.vehicle(v.cost()))));
        facts.add(new Fact("Besatzung", v.minCrew() == v.maxCrew() ? String.valueOf(v.maxCrew()) : v.minCrew() + " bis " + v.maxCrew()));
        facts.addAll(amounts(v.capabilities()));
        if (v.persons() > 1) {
            facts.add(new Fact("Versorgt zugleich", v.persons() + " Personen"));
        }
        if (v.isAirborne()) {
            facts.add(new Fact("Fliegt mit", number(Math.round(v.airSpeed())) + " km/h auf direktem Weg"));
        } else if (!v.hasLights()) {
            facts.add(new Fact("Blaulicht", "nein, es fährt im normalen Verkehr"));
        }
        if (v.isNationwide()) {
            facts.add(new Fact("Reichweite", "bundesweit"));
        }
        if (v.droneChoice()) {
            facts.add(new Fact("Drohne", "wahlweise, dann mit " + v.fitted(true).maxCrew() + " Personen"));
        }
        String refits = Stream.of(Catalog.Refit.values()).filter(r -> v.isRefittable() && settings.getBoolean("feature.refits") && catalog.mostRefit(v, r) > 0)
                .map(r -> r.label() + " bis +" + catalog.mostRefit(v, r) + " %").collect(Collectors.joining(", "));
        if (!refits.isEmpty()) {
            facts.add(new Fact("Umrüsten", refits, now.get(Section.BUILDINGS, "ftz") == null ? null : "/gebaeude/ftz"));
        }
        List<Item> carried = catalog.equipmentTypes().stream().filter(e -> e.active() && e.carriers().contains(v.key()))
                .map(e -> item(now, Section.EQUIPMENT, e.key(), Wording.kind(e))).filter(Objects::nonNull).toList();
        long most = catalog.vehicleTypes().stream().filter(o -> o.active() && o.org().equals(v.org())).mapToLong(o -> o.capabilities().path("water").asLong()).max().orElse(0);
        return page(entry, now, null, facts, List.of(places(v.key(), v.allowedBuildings(), now), crewTrainings(v, now),
                counts(Section.VEHICLES, entry, r -> !v.droneChoice() ? "" : !roles(v.fitted(false)).contains(r) ? "nur mit Drohne" : !roles(v.fitted(true)).contains(r) ? "nur ohne Drohne" : ""), needed(entry.tags(), now), new Block("Nimmt mit", carried)),
                new Drawing(v.icon(), v.org(), v.capabilities().path("water").asLong(), most));
    }

    private Page equipment(Entry entry, EquipmentType e, Snapshot now) {
        List<Fact> facts = new ArrayList<>();
        facts.add(new Fact("Art", Wording.kind(e)));
        facts.add(new Fact("Preis", Wording.credits(prices.vehicle(e.cost()))));
        facts.addAll(amounts(e.capabilities()));
        if (e.size() > 0) {
            facts.add(new Fact("Größe", e.size() == 1 ? "1 Platz auf der Ladefläche" : e.size() + " Plätze auf der Ladefläche"));
        }
        if (e.minCrew() > 0) {
            facts.add(new Fact("Bedienung", "ab " + e.minCrew() + " Personen im Fahrzeug"));
        }
        List<Item> carriers = e.carriers().stream().map(c -> now.get(Section.VEHICLES, c) != null ? item(now, Section.VEHICLES, c, null) : item(now, Section.EQUIPMENT, c, null))
                .filter(Objects::nonNull).toList();
        return page(entry, now, null, facts, List.of(new Block(e.kind() == EquipmentKind.TRAILER ? "Fährt hinter" : "Fährt auf", carriers), places(e.key(), e.allowedBuildings(), now),
                trainings("Ausbildung der Besatzung", e.requiredTrainings(), now), counts(Section.EQUIPMENT, entry, r -> ""), needed(entry.tags(), now)), null);
    }

    private static List<Fact> amounts(JsonNode capabilities) {
        List<Fact> facts = new ArrayList<>();
        AMOUNTS.forEach((key, unit) -> {
            long amount = capabilities.path(key).asLong();
            if (amount > 0) {
                String[] parts = unit.split(" ", 2);
                boolean measure = parts[0].matches("Liter|Kilogramm|Meter|Punkte") && parts.length > 1;
                facts.add(new Fact(measure ? parts[1] : Character.toUpperCase(unit.charAt(0)) + unit.substring(1), number(amount) + (measure ? " " + parts[0] : "")));
            }
        });
        if (capabilities.path("waterBonus").asInt() > 0) {
            facts.add(new Fact("Wasserversorgung", "+" + capabilities.path("waterBonus").asInt() + " % aus dem Löschwasser aller Fahrzeuge"));
        }
        return facts;
    }

    private Block places(String key, List<String> allowed, Snapshot now) {
        return new Block("Zu kaufen in", catalog.buildingTypes().stream().filter(b -> b.active() && allowed.contains(b.key())).map(b -> {
            List<String> needed = b.unlocking(key).stream().map(Extension::name).distinct().toList();
            return item(now, Section.BUILDINGS, b.key(), needed.isEmpty() ? "" : "mit Erweiterung " + String.join(" oder ", needed));
        }).filter(Objects::nonNull).toList());
    }

    private Block trainings(String title, List<TrainingNeed> needs, Snapshot now) {
        return new Block(title, needs.stream().map(n -> new Item(n.count() + " × " + catalog.trainingName(n.key()), target(now, Section.TRAININGS, n.key()), "")).toList());
    }

    /** Die Drohnensteuerer braucht nur, wer die Drohne mitnimmt. */
    private Block crewTrainings(VehicleType v, Snapshot now) {
        List<TrainingNeed> always = v.fitted(false).requiredTrainings();
        return new Block("Ausbildung der Besatzung", v.requiredTrainings().stream()
                .map(n -> new Item(n.count() + " × " + catalog.trainingName(n.key()), target(now, Section.TRAININGS, n.key()), always.contains(n) ? "" : "nur mit Drohne")).toList());
    }

    private static List<String> roles(VehicleType v) {
        return StreamSupport.stream(v.capabilities().path("roles").spliterator(), false).map(JsonNode::asText).toList();
    }

    /** Funktionen, jede führt zur gefilterten Liste. @param note Zusatz zu einer Funktion */
    private Block counts(Section section, Entry entry, UnaryOperator<String> note) {
        return new Block("Zählt am Einsatzort als", entry.tags().stream().map(r -> new Item(catalog.role(r).label(), "/" + section.key + "?art=" + r, note.apply(r))).toList());
    }

    /** Einsätze, die eine dieser Funktionen verlangen. */
    private Block needed(List<String> roles, Snapshot now) {
        List<Entry> all = roles.stream().flatMap(r -> now.byTag().getOrDefault(r, List.of()).stream()).distinct().toList();
        String most = roles.stream().max(Comparator.comparingInt(r -> now.byTag().getOrDefault(r, List.of()).size())).orElse("");
        return missions("Wird gebraucht bei", all, roles.size() < 2 ? all(most)
                : new Link("Alle " + number(now.byTag().getOrDefault(most, List.of()).size()) + " Einsätze mit „" + catalog.role(most).label() + "“ ansehen", "/einsaetze?art=" + most));
    }

    private static Link all(String tag) {
        return new Link("Alle Einsätze ansehen", "/einsaetze?art=" + tag);
    }

    private static Block missions(String title, List<Entry> all, Link more) {
        // Quer durch die Liste, damit nicht nur die kleinsten Einsätze dastehen.
        double step = Math.max(1, all.size() / (double) EXAMPLES);
        List<Item> items = Stream.iterate(0, i -> i + 1).limit(Math.min(EXAMPLES, all.size())).map(i -> all.get((int) (i * step)))
                .map(e -> new Item(e.title(), e.path(), Wording.credits(e.values().get(1)))).toList();
        return new Block(title, all.size() > EXAMPLES ? "In " + number(all.size()) + " Einsätzen, zum Beispiel:" : null, items, all.size() > EXAMPLES ? more : null);
    }

    // ---- Gebäude und Lehrgänge

    private Page building(Entry entry, BuildingType b, Snapshot now) {
        Catalog.Capacity c = b.capacity();
        List<Fact> facts = new ArrayList<>();
        facts.add(new Fact("Organisation", Wording.org(b.org())));
        facts.add(new Fact("Preis", Wording.credits(prices.building(b.cost()))));
        long free = settings.getLong("game.freeStations");
        if (b.baseSlots() > 0 && free > 0) {
            facts.add(new Fact("Kostenlos", free == 1 ? "als erste Wache" : "als eine der ersten " + free + " Wachen"));
        } else if (c.firstStation() && prices.firstBuilding(b) != prices.building(b.cost())) {
            facts.add(new Fact("Als erstes Gebäude", Wording.credits(prices.firstBuilding(b))));
        }
        facts.add(new Fact("Bauzeit", words.buildTime(c.buildMinutes())));
        facts.add(positive("Stellplätze", b.baseSlots()));
        if (c.levels() != null) {
            facts.add(new Fact("Ausbaustufen", c.levels().max() + ", jede bringt einen Stellplatz, die erste kostet " + Wording.credits(prices.building(c.levels().cost()))));
        }
        facts.add(positive("Platz für Personal", c.personnel()));
        int staff = c.staff().stream().mapToInt(Catalog.Staff::count).sum();
        facts.add(positive("Personal zu Beginn", staff));
        facts.add(positive("Betten", c.beds()));
        facts.add(positive("Zellen", c.cells()));
        if (c.helipad()) {
            facts.add(new Fact("Hubschrauberlandeplatz", "von Anfang an"));
        }
        if (!c.departments().isEmpty()) {
            facts.add(new Fact("Fachabteilungen", String.join(", ", c.departments())));
        }
        if (c.classrooms() > 0) {
            facts.add(new Fact("Lehrgänge zugleich", c.classrooms() + " mit je " + c.seats() + " Plätzen"));
        }
        facts.add(new Fact("Baut", "ALLIANCE".equals(c.owner()) ? "nur der Verbund" : "BOTH".equals(c.owner()) ? "Spieler und Verbünde" : "jeder Spieler"));
        if (c.minBuildings() > 0) {
            facts.add(new Fact("Voraussetzung", c.minBuildings() + " eigene Gebäude" + (c.firstStation() ? ", als allererstes Gebäude keine" : "")));
        }
        if (c.needs() != null) {
            facts.add(new Fact("Braucht vorher", words.names().building(c.needs()), target(now, Section.BUILDINGS, c.needs())));
        }
        if (c.maxPerPlayer() > 0) {
            facts.add(new Fact("Je Spieler", "höchstens " + c.maxPerPlayer()));
        }
        if (c.terrain() != null) {
            facts.add(new Fact("Lage", switch (c.terrain()) {
                case "WATER" -> "in der Nähe von Wasser";
                case "MOUNTAIN" -> "in der Nähe von Bergen";
                default -> "in der Nähe der Küste";
            }));
        }
        if (c.volunteerOption()) {
            facts.add(new Fact("Besetzung", "ehrenamtlich oder hauptamtlich"));
        }
        Wording.Names names = words.names();
        List<Item> extensions = b.extensions().stream().map(e -> new Item(e.name(), null,
                words.extension(e, names).filter(s -> !s.isEmpty() && !s.startsWith("Schaltet frei")).collect(Collectors.joining(". ")) + ".",
                e.unlocks().stream().map(u -> goods(u, now)).filter(Objects::nonNull).toList())).toList();
        List<Item> vehicles = catalog.vehicleTypes().stream().filter(v -> v.active() && v.allowedBuildings().contains(b.key())).map(v -> offered(b, v.key(), Section.VEHICLES, now)).filter(Objects::nonNull).toList();
        List<Item> equipment = catalog.equipmentTypes().stream().filter(e -> e.active() && e.allowedBuildings().contains(b.key())).map(e -> offered(b, e.key(), Section.EQUIPMENT, now)).filter(Objects::nonNull).toList();
        List<Item> courses = c.classrooms() == 0 ? List.of() : catalog.trainings().stream().filter(t -> t.active() && t.isTaughtAt(b.key())).map(t -> item(now, Section.TRAININGS, t.key(), words.courseTime(t)))
                .filter(Objects::nonNull).toList();
        List<Item> areas = c.startAreas().stream().map(a -> new Item(a.name(), null, a.text() == null ? "" : a.text())).toList();
        return page(entry, now, null, facts, List.of(new Block("Fachbereiche zum Anfang", areas), new Block("Erweiterungen", extensions), new Block("Fahrzeuge", vehicles), new Block("Anhänger und Behälter", equipment),
                new Block("Lehrgänge", courses), missions("Bringt Einsätze wie", now.byTag().getOrDefault(b.key(), List.of()), all(b.key()))), null);
    }

    private static Fact positive(String label, long value) {
        return value > 0 ? new Fact(label, number(value)) : null;
    }

    private static Item offered(BuildingType b, String key, Section section, Snapshot now) {
        List<String> needed = b.unlocking(key).stream().map(Extension::name).distinct().toList();
        return item(now, section, key, needed.isEmpty() ? "" : "mit " + String.join(" oder ", needed));
    }

    private Page training(Entry entry, Training t, Snapshot now) {
        List<Fact> facts = List.of(new Fact("Organisation", Wording.org(t.org())), new Fact("Dauer", words.courseTime(t)), new Fact("Kosten", Wording.credits(t.cost()) + " je Person"));
        List<Item> schools = Stream.concat(Stream.of(t.school()), t.alsoAt().stream()).distinct().map(s -> item(now, Section.BUILDINGS, s, "")).filter(Objects::nonNull).toList();
        List<Item> before = t.requires().stream().map(r -> item(now, Section.TRAININGS, r, "")).filter(Objects::nonNull).toList();
        List<Item> opens = catalog.trainings().stream().filter(o -> o.active() && o.requires().contains(t.key())).map(o -> item(now, Section.TRAININGS, o.key(), "")).filter(Objects::nonNull).toList();
        List<Item> vehicles = Stream.concat(catalog.vehicleTypes().stream().filter(VehicleType::active).map(v -> crew(v.requiredTrainings(), t, now, Section.VEHICLES, v.key())),
                catalog.equipmentTypes().stream().filter(EquipmentType::active).map(e -> crew(e.requiredTrainings(), t, now, Section.EQUIPMENT, e.key()))).filter(Objects::nonNull).toList();
        List<Entry> missions = now.byTag().getOrDefault(t.key(), List.of());
        return page(entry, now, t.description(), facts, List.of(new Block("Gibt es hier", schools), new Block("Vorher nötig", before), new Block("Danach möglich", opens), new Block("Gebraucht auf", vehicles),
                missions("Wird gebraucht bei", missions, all(t.key()))), null);
    }

    private static Item crew(List<TrainingNeed> needs, Training t, Snapshot now, Section section, String key) {
        return needs.stream().filter(n -> n.key().equals(t.key())).findFirst().map(n -> item(now, section, key, n.count() == 1 ? "1 Person" : n.count() + " Personen")).orElse(null);
    }

    // ---- Einsätze

    private Page mission(Entry entry, MissionTemplate t, Snapshot now) {
        List<Fact> facts = new ArrayList<>();
        facts.add(new Fact("Organisation", Wording.org(t.org())));
        facts.add(new Fact("Vergütung", Wording.credits(entry.values().get(1))));
        facts.add(new Fact("Arbeitszeit vor Ort", "etwa " + Wording.minutes(Math.max(1, entry.values().get(0) / 60.0))));
        persons(facts, "Patienten", t.patients());
        persons(facts, "Gefangene", t.prisoners());
        facts.add(new Fact("Orte", t.locationTypes().stream().map(p -> Poi.isKind(p) ? Poi.valueOf(p).label() : PLACES.getOrDefault(p, p)).distinct().collect(Collectors.joining(", "))));
        if (!t.weather().isEmpty()) {
            facts.add(new Fact("Nur bei", t.weather().stream().map(WikiPages::weather).collect(Collectors.joining(", "))));
        }
        if (entry.group().equals(WikiIndex.SEASON)) {
            String season = catalog.season(t.key());
            facts.add(new Fact("Gibt es", Holiday.isHoliday(season) ? "nur zum Feiertag „" + season + "“ oder während eines Events, zu dem er gehört"
                    : "nur während eines Events, zu dem er gehört"));
        }
        if (runs(t.procedure())) {
            facts.add(new Fact("Ablauf", switch (t.procedure()) {
                case CLOSURE -> "Erst muss die Bahnstrecke gesperrt sein";
                case SEARCH -> "Erst wird gesucht";
                case BOMB -> "Sperrkreis, Evakuierung, Entschärfung";
                case CHASE -> "Verfolgung eines flüchtenden Wagens";
                case GUARD -> "Absicherung";
            }));
        }
        if (t.procedure() == Catalog.Procedure.GUARD) {
            facts.add(longGuard(t));
        }
        if (!t.extras().isEmpty()) {
            facts.add(new Fact("Mehr Credits mit", t.extras().stream().map(Extra::label).collect(Collectors.joining(", "))));
        }
        List<Block> blocks = new ArrayList<>();
        blocks.add(new Block("Bedarf", requirements(json.read(t.requirementsJson(), JsonNode.class), now)));
        blocks.add(new Block("Voraussetzungen", unlock(t, now)));
        if (settings.getBoolean("wiki.surprises")) {
            for (Catalog.Reinforcement r : t.reinforcements()) {
                blocks.add(new Block("Mögliche Nachforderung", percent(r.probability()) + ": " + r.text() + (r.credits() > 0 ? " Dafür gibt es " + Wording.credits(r.credits()) + " mehr." : ""),
                        requirements(r.requirements(), now), null));
            }
            blocks.add(new Block("Kann sich ausweiten zu", t.escalations().stream().map(e -> item(now, Section.MISSIONS, e.template(), percent(e.probability()))).filter(Objects::nonNull).toList()));
        }
        return page(entry, now, t.description(), facts, blocks, null);
    }

    /** Abschnitte ohne Dauer gibt es im Spiel nicht. */
    private boolean runs(Catalog.Procedure procedure) {
        if (procedure == null || procedure == Catalog.Procedure.GUARD) {
            return procedure != null;
        }
        return settings.getBoolean("feature.procedures") && switch (procedure) {
            case CLOSURE -> settings.getLong("procedure.closureSeconds") > 0;
            case SEARCH -> settings.getDouble("procedure.searchShare") > 0;
            case CHASE -> settings.getLong("procedure.chaseSeconds") > 0;
            default -> true;
        };
    }

    /** Viele Absicherungen dauern Stunden und bringen dafür mehr. */
    private Fact longGuard(MissionTemplate t) {
        long shortest = settings.getLong("guard.minMinutes");
        long longest = Math.max(shortest, settings.getLong("guard.maxMinutes"));
        double share = settings.getDouble("guard.longShare");
        if (longest == 0 || share <= 0) {
            return null;
        }
        int vehicles = 0;
        for (JsonNode need : json.read(t.requirementsJson(), JsonNode.class)) {
            vehicles += need.path("type").asText().equals("vehicle") ? need.path("count").asInt() : 0;
        }
        long fleet = settings.getLong("guard.fleet") * Math.max(1, vehicles);
        long extra = Math.round(settings.getLong("guard.creditsPerMinute") * settings.getDouble("economy.missionCreditsFactor"));
        return new Fact("Lange Absicherung", percent(share) + " " + (shortest == longest ? "" : number(shortest) + " bis ") + number(longest) + " Minuten"
                + (extra > 0 ? ", dafür " + Wording.credits(extra) + " mehr je Fahrzeug und Minute" : "") + (fleet > 0 ? ". Das gilt ab " + number(fleet) + " eigenen Fahrzeugen" : ""));
    }

    private List<Item> requirements(JsonNode requirements, Snapshot now) {
        List<VehicleType> vehicles = catalog.vehicleTypes().stream().filter(VehicleType::active).toList();
        List<EquipmentType> equipment = catalog.equipmentTypes().stream().filter(EquipmentType::active).toList();
        Map<Long, String> vehicleKeys = vehicles.stream().collect(Collectors.toMap(VehicleType::id, VehicleType::key));
        Map<Long, String> equipmentKeys = equipment.stream().collect(Collectors.toMap(EquipmentType::id, EquipmentType::key));
        List<RequirementRule.Status> needs = rules.evaluate(requirements, List.of());
        List<List<Long>> byVehicle = rules.helpfulTypes(requirements, vehicles);
        List<List<Long>> byEquipment = rules.helpfulEquipment(requirements, equipment);
        List<Item> items = new ArrayList<>();
        for (int i = 0; i < needs.size(); i++) {
            RequirementRule.Status need = needs.get(i);
            boolean vehicle = need.type().equals("vehicle");
            // Manche Funktionen haben nur Anhänger und Behälter.
            Section shown = byVehicle.get(i).isEmpty() ? Section.EQUIPMENT : Section.VEHICLES;
            String path = vehicle ? now.of(shown).stream().anyMatch(e -> e.tags().contains(need.key())) ? "/" + shown.key + "?art=" + need.key() : null
                    : need.type().equals("training") ? target(now, Section.TRAININGS, need.key()) : null;
            // Bei Personal hilft jedes Fahrzeug der Organisation, das sagt schon der Text.
            List<Link> links = need.type().equals("personnel") ? List.of()
                    : Stream.concat(byVehicle.get(i).stream().map(id -> now.get(Section.VEHICLES, vehicleKeys.get(id))), byEquipment.get(i).stream().map(id -> now.get(Section.EQUIPMENT, equipmentKeys.get(id))))
                    .filter(Objects::nonNull).map(e -> new Link(e.title(), e.path())).toList();
            items.add(new Item(number(need.required()) + (vehicle || need.type().equals("training") ? " × " : " ") + need.label(), path,
                    links.size() > HELPERS ? "und " + number(links.size() - HELPERS) + " weitere" : "", links.stream().limit(HELPERS).toList()));
        }
        return items;
    }

    private List<Item> unlock(MissionTemplate t, Snapshot now) {
        List<Item> items = new ArrayList<>();
        Wording.Names names = words.names();
        t.unlock().path("buildings").fields().forEachRemaining(b -> items.add(new Item((b.getValue().asInt() > 1 ? b.getValue().asInt() + " × " : "") + names.building(b.getKey()), target(now, Section.BUILDINGS, b.getKey()), "")));
        List<String> any = StreamSupport.stream(t.unlock().path("anyBuildings").spliterator(), false).map(b -> names.building(b.asText())).toList();
        if (!any.isEmpty()) {
            items.add(new Item(String.join(" oder ", any), null, ""));
        }
        List<String> extensions = StreamSupport.stream(t.unlock().path("extensions").spliterator(), false).map(e -> names.extension(e.asText())).distinct().toList();
        if (!extensions.isEmpty()) {
            items.add(new Item("Erweiterung " + String.join(" oder ", extensions), null, ""));
        }
        int vehicles = t.unlock().path("vehicles").asInt();
        if (vehicles > 0) {
            items.add(new Item(vehicles == 1 ? "1 Fahrzeug dieser Organisation" : vehicles + " Fahrzeuge dieser Organisation", null, ""));
        }
        return items;
    }

    private static void persons(List<Fact> facts, String label, PersonGroup group) {
        if (group != null && group.max() > 0) {
            facts.add(new Fact(label, (group.min() == group.max() ? number(group.max()) : number(group.min()) + " bis " + number(group.max())) + (group.probability() < 1 ? ", " + percent(group.probability()) : "")));
        }
    }

    private static String weather(Weather weather) {
        return switch (weather) {
            case CLEAR -> "klarem Wetter";
            case CLOUDY -> "Wolken";
            case RAIN -> "Regen";
            case STORM -> "Sturm";
            case THUNDER -> "Gewitter";
            case SNOW -> "Schnee";
            case ICE -> "Glatteis";
            case FOG -> "Nebel";
            case HEAT -> "Hitze";
        };
    }

    private static String percent(double share) {
        return "in " + Math.round(share * 100) + " % der Fälle";
    }

    // ---- Verweise

    private static String target(Snapshot now, Section section, String key) {
        Entry entry = now.get(section, key);
        return entry == null ? null : entry.path();
    }

    /** @param note {@code null} = der volle Name */
    private static Item item(Snapshot now, Section section, String key, String note) {
        Entry entry = now.get(section, key);
        return entry == null ? null : new Item(entry.title(), entry.path(), note == null ? entry.name() : note);
    }

    private static Link goods(String key, Snapshot now) {
        Entry entry = Objects.requireNonNullElseGet(now.get(Section.VEHICLES, key), () -> Objects.requireNonNullElse(now.get(Section.EQUIPMENT, key), NONE));
        return entry == NONE ? null : new Link(entry.title(), entry.path());
    }

    private static final Entry NONE = new Entry(Section.VEHICLES, "", "", "", null, "", List.of(), List.of(), "");

    private static String number(long value) {
        return NumberFormat.getInstance(Locale.GERMANY).format(value);
    }
}
