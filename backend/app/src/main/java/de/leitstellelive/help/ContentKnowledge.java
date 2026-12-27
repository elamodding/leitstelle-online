package de.leitstellelive.help;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.BuildingType;
import de.leitstellelive.content.Catalog.Care;
import de.leitstellelive.content.Catalog.Clinic;
import de.leitstellelive.content.Catalog.Control;
import de.leitstellelive.content.Catalog.EquipmentType;
import de.leitstellelive.content.Catalog.Extension;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog.Training;
import de.leitstellelive.content.Catalog.TrainingNeed;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.content.Organization;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.economy.Prices;
import de.leitstellelive.help.Piece.Source;
import de.leitstellelive.missions.RequirementRules;
import de.leitstellelive.staff.CourseService;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.springframework.stereotype.Component;

/** Fahrzeuge, Gebäude, Erweiterungen, Ausrüstung, Lehrgänge und Einsätze mit den Preisen, die gerade gelten. */
@Component
class ContentKnowledge implements KnowledgeSource {

    /** Einsätze gibt es so viele, dass sie sonst alles andere verdrängen. */
    private static final double MISSION = 0.8;

    private final Catalog catalog;
    private final Prices prices;
    private final RequirementRules rules;
    private final Json json;
    private final GameSettings settings;

    ContentKnowledge(Catalog catalog, Prices prices, RequirementRules rules, Json json, GameSettings settings) {
        this.settings = settings;
        this.catalog = catalog;
        this.prices = prices;
        this.rules = rules;
        this.json = json;
    }

    @Override
    public List<Piece> pieces() {
        Names names = new Names(catalog);
        List<Piece> result = new ArrayList<>();
        catalog.vehicleTypes().stream().filter(VehicleType::active).forEach(v -> result.add(piece("Fahrzeug " + v.shortName() + ", " + v.name(), 1, vehicle(v, names))));
        for (BuildingType b : catalog.buildingTypes()) {
            if (b.active()) {
                result.add(piece("Gebäude " + b.name(), 1.1, building(b, names)));
                b.extensions().forEach(e -> result.add(piece("Erweiterung " + e.name() + " (" + b.name() + ")", 1, extension(e, names))));
            }
        }
        catalog.equipmentTypes().stream().filter(EquipmentType::active).forEach(e -> result.add(piece(kind(e) + " " + e.shortName() + ", " + e.name(), 1, equipment(e, names))));
        catalog.trainings().stream().filter(Training::active).forEach(t -> result.add(piece("Lehrgang " + t.name(), 1, training(t, names))));
        catalog.missionTemplates().forEach(t -> result.add(piece("Einsatz " + t.keyword(), MISSION, mission(t))));
        return result;
    }

    private static Piece piece(String title, double weight, Stream<String> sentences) {
        return new Piece(Source.CONTENT, title, sentences.filter(s -> !s.isEmpty()).collect(Collectors.joining(". ")) + ".", weight);
    }

    private Stream<String> vehicle(VehicleType v, Names names) {
        return Stream.of(org(v.org()), "Preis " + credits(prices.vehicle(v.cost())),
                "Besatzung " + (v.minCrew() == v.maxCrew() ? v.minCrew() : v.minCrew() + " bis " + v.maxCrew()), names.places(v.key(), v.allowedBuildings()), needs(v.requiredTrainings()));
    }

    private Stream<String> building(BuildingType b, Names names) {
        return Stream.of(org(b.org()), "Preis " + credits(prices.building(b.cost())), "Bauzeit " + building(b.capacity().buildMinutes()),
                b.baseSlots() > 0 ? b.baseSlots() + " Stellplätze zu Beginn" : "",
                "ALLIANCE".equals(b.capacity().owner()) ? "Nur der Verbund kann es bauen" : "BOTH".equals(b.capacity().owner()) ? "Spieler und Verbünde können es bauen" : "",
                b.capacity().minBuildings() > 0 ? "Ab " + b.capacity().minBuildings() + " eigenen Gebäuden" : "",
                b.capacity().firstStation() ? "Kann auch das allererste Gebäude sein, dann für " + credits(prices.firstBuilding(b)) : "",
                b.capacity().needs() == null ? "" : "Braucht vorher: " + names.building(b.capacity().needs()),
                b.capacity().terrain() == null ? "" : "Nur in der Nähe von " + switch (b.capacity().terrain()) {
                    case "WATER" -> "Wasser";
                    case "MOUNTAIN" -> "Bergen";
                    default -> "der Küste";
                },
                b.extensions().isEmpty() ? "" : "Erweiterungen: " + b.extensions().stream().map(Extension::name).distinct().collect(Collectors.joining(", ")));
    }

    private Stream<String> extension(Extension e, Names names) {
        return Stream.of("Preis " + credits(prices.building(e.cost())), "Bauzeit " + building(e.minutes()), e.slots() > 0 ? "Bringt " + e.slots() + " Stellplätze" : "",
                e.series() == null ? "" : "Steht im Ausbau als Stufe im Block „" + e.series() + "“",
                e.refitPlaces() > 0 ? "Rüstet " + e.refitPlaces() + " Fahrzeug der Feuerwehr zugleich um" : "",
                e.care() == Care.HOSES ? "Eigene Feuerwehreinsätze in der Umgebung gehen schneller" : e.care() == Care.BREATHING ? "Eigene Feuerwehreinsätze in der Umgebung bringen mehr Credits" : "",
                e.clinic() == null ? "" : clinic(e.clinic()), e.control() == null ? "" : control(e.control()),
                e.atBuild() ? "Nur beim Bau einer neuen Wache wählbar, nicht im Ausbau" : "",
                e.requires().isEmpty() ? "" : "Braucht vorher: " + e.requires().stream().map(names::extension).distinct().collect(Collectors.joining(", ")),
                e.unlocks().isEmpty() ? "" : "Schaltet frei: " + e.unlocks().stream().map(names::goods).distinct().collect(Collectors.joining(", ")));
    }

    private static String clinic(Clinic c) {
        return "Klinikbetrieb: " + Stream.concat(c.stations().entrySet().stream().map(s -> s.getKey().label() + " +" + s.getValue()),
                Stream.of(c.ambulances() > 0 ? c.ambulances() + " Krankenwagen für Verlegungen" : "", c.speed() > 0 ? "Behandlung " + c.speed() + " Prozent schneller" : "",
                        c.walkIns() > 0 ? c.walkIns() + " Prozent mehr Patienten, die von selbst kommen" : "")).filter(t -> !t.isEmpty()).collect(Collectors.joining(", "));
    }

    private static String control(Control c) {
        return "Leitstelle: " + Stream.of(c.desks() > 0 ? c.desks() + " Arbeitsplätze mehr für Disponenten" : "", c.perDay() > 0 ? "jeder Disponent schafft " + c.perDay() + " Einsätze mehr am Tag" : "",
                c.speed() > 0 ? "Pause zwischen zwei Einsätzen " + c.speed() + " Prozent kürzer" : "", c.credits() > 0 ? c.credits() + " Prozentpunkte mehr von den Credits" : "",
                c.training() > 0 ? "Ausbildung " + c.training() + " Prozent kürzer" : "", c.courses() ? "Fachlehrgänge für Disponenten" : "",
                c.turnout() > 0 ? "hauptamtliche Wachen rücken " + c.turnout() + " Prozent schneller aus" : "").filter(t -> !t.isEmpty()).collect(Collectors.joining(", "));
    }

    private Stream<String> equipment(EquipmentType e, Names names) {
        return Stream.of("Preis " + credits(prices.vehicle(e.cost())), names.places(e.key(), e.allowedBuildings()),
                e.carriers().isEmpty() ? "" : "Fährt mit: " + e.carriers().stream().map(names::goods).distinct().collect(Collectors.joining(", ")), needs(e.requiredTrainings()));
    }

    private Stream<String> training(Training t, Names names) {
        return Stream.of("Gibt es hier: " + Stream.concat(Stream.of(t.school()), t.alsoAt().stream()).map(names::building).distinct().collect(Collectors.joining(", ")),
                "Dauer " + minutes(CourseService.length(t.durationMinutes() * settings.getDouble("trainings.durationFactor")) / 60_000.0), "Preis " + credits(t.cost()) + " je Person",
                t.requires().isEmpty() ? "" : "Braucht vorher: " + t.requires().stream().map(catalog::trainingName).collect(Collectors.joining(", ")), t.description() == null ? "" : t.description());
    }

    private Stream<String> mission(MissionTemplate t) {
        String needs = rules.evaluate(json.read(t.requirementsJson(), JsonNode.class), List.of()).stream().map(s -> s.required() + " " + s.label()).collect(Collectors.joining(", "));
        List<String> extensions = StreamSupport.stream(t.unlock().path("extensions").spliterator(), false).map(JsonNode::asText).toList();
        return Stream.of(org(t.org()), "Braucht: " + needs, credits(Math.round(t.credits() * settings.getDouble("economy.missionCreditsFactor"))),
                extensions.isEmpty() ? "" : "Entsteht nur mit einer passenden Erweiterung");
    }

    private String needs(List<TrainingNeed> needs) {
        return needs.isEmpty() ? "" : "Nötige Ausbildung: " + needs.stream().map(n -> n.count() + " × " + catalog.trainingName(n.key())).collect(Collectors.joining(", "));
    }

    private static String kind(EquipmentType e) {
        return switch (e.kind()) {
            case TRAILER -> "Anhänger";
            case CONTAINER -> "Abrollbehälter";
            case MODULE -> "Rollcontainer";
        };
    }

    private static String org(String key) {
        return Stream.of(Organization.values()).filter(o -> o.key().equals(key)).map(Organization::label).findFirst().orElse("");
    }

    private static String credits(long amount) {
        return NumberFormat.getInstance(Locale.GERMANY).format(amount) + " Credits";
    }

    private String building(int minutes) {
        return minutes(Math.min(minutes * settings.getDouble("construction.timeFactor"), settings.getLong("construction.maxHours") * 60));
    }

    private static String minutes(double minutes) {
        return minutes < 60 ? Math.round(minutes) + " Minuten" : NumberFormat.getInstance(Locale.GERMANY).format(Math.round(minutes / 6.0) / 10.0) + " Stunden";
    }

    /** Namen zu Schlüsseln und wo es etwas zu kaufen gibt. */
    private static class Names {

        private final Map<String, String> buildings = new HashMap<>();
        private final Map<String, String> extensions = new HashMap<>();
        private final Map<String, String> goods = new HashMap<>();
        /** Gebäude und Ware, dazu die Erweiterungen, von denen eine nötig ist. */
        private final Map<String, List<String>> unlocking = new HashMap<>();

        Names(Catalog catalog) {
            catalog.vehicleTypes().forEach(v -> goods.put(v.key(), v.shortName()));
            catalog.equipmentTypes().forEach(e -> goods.put(e.key(), e.shortName()));
            for (BuildingType b : catalog.buildingTypes()) {
                buildings.put(b.key(), b.name());
                for (Extension e : b.extensions()) {
                    extensions.put(e.key(), e.name());
                    e.unlocks().forEach(u -> unlocking.computeIfAbsent(b.key() + "|" + u, k -> new ArrayList<>()).add(e.name()));
                }
            }
        }

        String building(String key) {
            return buildings.getOrDefault(key, key);
        }

        String extension(String key) {
            return extensions.getOrDefault(key, key);
        }

        String goods(String key) {
            return goods.getOrDefault(key, key);
        }

        String places(String key, List<String> allowed) {
            return allowed.isEmpty() ? "" : "Zu kaufen in: " + allowed.stream().map(b -> {
                List<String> needed = unlocking.get(b + "|" + key);
                return building(b) + (needed == null ? "" : " mit Erweiterung " + needed.stream().distinct().collect(Collectors.joining(" oder ")));
            }).collect(Collectors.joining("; "));
        }
    }
}
