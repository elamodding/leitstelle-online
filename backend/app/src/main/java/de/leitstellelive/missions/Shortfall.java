package de.leitstellelive.missions;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog.Extension;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog.PersonGroup;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.Json;
import de.leitstellelive.missions.MissionGenerator.Fleet;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.StreamSupport;
import org.springframework.stereotype.Component;

/** Sagt in Worten, was einem Spieler für einen Einsatz noch fehlt. Es gelten dieselben Bedingungen wie beim Entstehen. */
@Component
class Shortfall {

    private final MissionGenerator generator;
    private final RequirementRules rules;
    private final Catalog catalog;
    private final Json json;

    Shortfall(MissionGenerator generator, RequirementRules rules, Catalog catalog, Json json) {
        this.generator = generator;
        this.rules = rules;
        this.catalog = catalog;
        this.json = json;
    }

    /** Je Vorlage, was fehlt, in derselben Reihenfolge. Eine leere Liste heißt, der Einsatz kann schon entstehen. */
    List<List<String>> of(long userId, List<MissionTemplate> templates) {
        List<StationProfile> stations = generator.usable(userId);
        Fleet fleet = generator.fleet(userId);
        return templates.stream().map(t -> missing(t, stations, fleet)).toList();
    }

    /** Was die Vorlage verlangt, je Zeile eines. */
    List<String> needs(MissionTemplate template) {
        return rules.evaluate(json.read(template.requirementsJson(), JsonNode.class), List.of()).stream().map(s -> s.required() + " " + s.label()).toList();
    }

    private List<String> missing(MissionTemplate template, List<StationProfile> stations, Fleet fleet) {
        List<String> result = new ArrayList<>();
        JsonNode unlock = template.unlock();
        unlock.path("buildings").fields().forEachRemaining(e -> {
            long have = stations.stream().filter(s -> s.types().contains(e.getKey())).count();
            if (have < e.getValue().asInt()) {
                result.add(e.getValue().asInt() - have + " × " + building(e.getKey()));
            }
        });
        if (!StationProfile.hasAny(unlock, stations)) {
            result.add("1 × " + String.join(" oder ", StationProfile.anyOf(unlock).stream().map(this::building).toList()));
        }
        List<String> extensions = StreamSupport.stream(unlock.path("extensions").spliterator(), false).map(JsonNode::asText).toList();
        if (!extensions.isEmpty() && stations.stream().noneMatch(s -> extensions.stream().anyMatch(s.extensions()::contains))) {
            result.add("Erweiterung " + String.join(" oder ", extensions.stream().map(this::extension).distinct().toList()));
        }
        int vehicles = unlock.path("vehicles").asInt(0) - fleet.perOrg().getOrDefault(template.org(), 0);
        if (vehicles > 0) {
            result.add(vehicles + (vehicles == 1 ? " weiteres Fahrzeug" : " weitere Fahrzeuge") + " dieser Organisation");
        }
        rules.evaluate(json.read(template.requirementsJson(), JsonNode.class), fleet.units()).stream().filter(s -> s.missing() > 0)
                .forEach(s -> result.add(s.missing() + " " + s.label()));
        person(template.patients(), PersonCare.PATIENT_ROLE, fleet, result);
        person(template.prisoners(), PersonCare.PRISONER_ROLE, fleet, result);
        if (template.prisoners().certain() && !fleet.ability().cells()) {
            result.add("Zellen für Festgenommene");
        }
        return result.stream().distinct().toList();
    }

    private void person(PersonGroup group, String usual, Fleet fleet, List<String> result) {
        String role = group.certain() ? group.roleOr(usual) : null;
        if (role != null && !fleet.ability().roles().contains(role)) {
            result.add("1 " + catalog.role(role).labelFor(1));
        }
    }

    private String building(String key) {
        return catalog.buildingTypes().stream().filter(b -> b.key().equals(key)).map(Catalog.BuildingType::name).findFirst().orElse(key);
    }

    private String extension(String key) {
        return catalog.buildingTypes().stream().flatMap(b -> b.extensions().stream()).filter(e -> e.key().equals(key)).map(Extension::name).findFirst().orElse(key);
    }
}
