package de.leitstellelive.help;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.BuildingType;
import de.leitstellelive.content.Catalog.EquipmentType;
import de.leitstellelive.content.Catalog.Extension;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog.Training;
import de.leitstellelive.content.Catalog.TrainingNeed;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.core.Json;
import de.leitstellelive.economy.Prices;
import de.leitstellelive.help.Piece.Source;
import de.leitstellelive.help.Wording.Names;
import de.leitstellelive.missions.RequirementRules;
import java.util.ArrayList;
import java.util.List;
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
    private final Wording words;

    ContentKnowledge(Catalog catalog, Prices prices, RequirementRules rules, Json json, Wording words) {
        this.catalog = catalog;
        this.prices = prices;
        this.rules = rules;
        this.json = json;
        this.words = words;
    }

    @Override
    public List<Piece> pieces() {
        Names names = words.names();
        List<Piece> result = new ArrayList<>();
        catalog.vehicleTypes().stream().filter(VehicleType::active).forEach(v -> result.add(piece("Fahrzeug " + v.shortName() + ", " + v.name(), 1, vehicle(v, names))));
        for (BuildingType b : catalog.buildingTypes()) {
            if (b.active()) {
                result.add(piece("Gebäude " + b.name(), 1.1, building(b, names)));
                b.extensions().forEach(e -> result.add(piece("Erweiterung " + e.name() + " (" + b.name() + ")", 1, words.extension(e, names))));
            }
        }
        catalog.equipmentTypes().stream().filter(EquipmentType::active).forEach(e -> result.add(piece(Wording.kind(e) + " " + e.shortName() + ", " + e.name(), 1, equipment(e, names))));
        catalog.trainings().stream().filter(Training::active).forEach(t -> result.add(piece("Lehrgang " + t.name(), 1, training(t, names))));
        catalog.missionTemplates().forEach(t -> result.add(piece("Einsatz " + t.keyword(), MISSION, mission(t))));
        return result;
    }

    private static Piece piece(String title, double weight, Stream<String> sentences) {
        return new Piece(Source.CONTENT, title, sentences.filter(s -> !s.isEmpty()).collect(Collectors.joining(". ")) + ".", weight);
    }

    private Stream<String> vehicle(VehicleType v, Names names) {
        return Stream.of(Wording.org(v.org()), "Preis " + Wording.credits(prices.vehicle(v.cost())),
                "Besatzung " + (v.minCrew() == v.maxCrew() ? v.minCrew() : v.minCrew() + " bis " + v.maxCrew()), names.places(v.key(), v.allowedBuildings()), needs(v.requiredTrainings()));
    }

    private Stream<String> building(BuildingType b, Names names) {
        return Stream.of(Wording.org(b.org()), "Preis " + Wording.credits(prices.building(b.cost())), "Bauzeit " + words.buildTime(b.capacity().buildMinutes()),
                b.baseSlots() > 0 ? b.baseSlots() + " Stellplätze zu Beginn" : "",
                "ALLIANCE".equals(b.capacity().owner()) ? "Nur der Verbund kann es bauen" : "BOTH".equals(b.capacity().owner()) ? "Spieler und Verbünde können es bauen" : "",
                b.capacity().minBuildings() > 0 ? "Ab " + b.capacity().minBuildings() + " eigenen Gebäuden" : "",
                b.capacity().firstStation() ? "Kann auch das allererste Gebäude sein, dann für " + Wording.credits(prices.firstBuilding(b)) : "",
                b.capacity().needs() == null ? "" : "Braucht vorher: " + names.building(b.capacity().needs()),
                b.capacity().terrain() == null ? "" : "Nur in der Nähe von " + switch (b.capacity().terrain()) {
                    case "WATER" -> "Wasser";
                    case "MOUNTAIN" -> "Bergen";
                    default -> "der Küste";
                },
                b.extensions().isEmpty() ? "" : "Erweiterungen: " + b.extensions().stream().map(Extension::name).distinct().collect(Collectors.joining(", ")));
    }

    private Stream<String> equipment(EquipmentType e, Names names) {
        return Stream.of("Preis " + Wording.credits(prices.vehicle(e.cost())), names.places(e.key(), e.allowedBuildings()),
                e.carriers().isEmpty() ? "" : "Fährt mit: " + e.carriers().stream().map(names::goods).distinct().collect(Collectors.joining(", ")), needs(e.requiredTrainings()));
    }

    private Stream<String> training(Training t, Names names) {
        return Stream.of("Gibt es hier: " + Stream.concat(Stream.of(t.school()), t.alsoAt().stream()).map(names::building).distinct().collect(Collectors.joining(", ")),
                "Dauer " + words.courseTime(t), "Preis " + Wording.credits(t.cost()) + " je Person",
                t.requires().isEmpty() ? "" : "Braucht vorher: " + t.requires().stream().map(catalog::trainingName).collect(Collectors.joining(", ")), t.description() == null ? "" : t.description());
    }

    private Stream<String> mission(MissionTemplate t) {
        String needs = rules.evaluate(json.read(t.requirementsJson(), JsonNode.class), List.of()).stream().map(s -> s.required() + " " + s.label()).collect(Collectors.joining(", "));
        List<String> extensions = StreamSupport.stream(t.unlock().path("extensions").spliterator(), false).map(JsonNode::asText).toList();
        return Stream.of(Wording.org(t.org()), "Braucht: " + needs, Wording.credits(words.credits(t)),
                extensions.isEmpty() ? "" : "Entsteht nur mit einer passenden Erweiterung");
    }

    private String needs(List<TrainingNeed> needs) {
        return needs.isEmpty() ? "" : "Nötige Ausbildung: " + needs.stream().map(n -> n.count() + " × " + catalog.trainingName(n.key())).collect(Collectors.joining(", "));
    }
}
