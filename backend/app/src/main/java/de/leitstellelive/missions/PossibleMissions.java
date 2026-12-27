package de.leitstellelive.missions;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog.Extension;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog.PersonGroup;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Weather;
import de.leitstellelive.core.Json;
import de.leitstellelive.missions.MissionGenerator.Fleet;
import de.leitstellelive.users.SessionUser;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.StreamSupport;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Alle Einsätze, die es gibt, mit dem, was dem Spieler dafür noch fehlt. */
@RestController
class PossibleMissions {

    enum Filter { READY, NEAR, ALL }

    /**
     * @param missing leer, wenn der Einsatz schon entstehen kann, sonst je Zeile etwas, das fehlt
     * @param weather nur bei diesem Wetter, leer = bei jedem
     */
    record Entry(String key, String keyword, String org, String description, long credits, int durationSeconds, int patients, int prisoners,
                 List<String> needs, List<String> missing, List<Weather> weather) {
    }

    /** @param ready so viele Einsätze aus der Auswahl von Organisation und Suche können schon entstehen */
    record Page(List<Entry> entries, int total, int ready, int near, int all) {
    }

    /** Mit höchstens so vielen fehlenden Dingen zählt ein Einsatz als „fast geschafft“. */
    private static final int NEAR = 2;
    private static final int PAGE = 40;

    private final MissionGenerator generator;
    private final RequirementRules rules;
    private final Catalog catalog;
    private final Json json;

    PossibleMissions(MissionGenerator generator, RequirementRules rules, Catalog catalog, Json json) {
        this.generator = generator;
        this.rules = rules;
        this.catalog = catalog;
        this.json = json;
    }

    @GetMapping("/api/v1/missions/possible")
    Page list(@AuthenticationPrincipal SessionUser user, @RequestParam(defaultValue = "READY") Filter filter,
              @RequestParam(required = false) String org, @RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "0") int offset) {
        List<StationProfile> stations = generator.usable(user.id());
        Fleet fleet = generator.fleet(user.id());
        String text = q.strip().toLowerCase(Locale.GERMAN);
        List<Map.Entry<MissionTemplate, List<String>>> found = catalog.missionTemplates().stream()
                .filter(t -> org == null || org.isEmpty() || t.org().equals(org))
                .filter(t -> text.isEmpty() || (t.keyword() + " " + t.description()).toLowerCase(Locale.GERMAN).contains(text))
                .map(t -> Map.entry(t, missing(t, stations, fleet))).toList();
        List<Map.Entry<MissionTemplate, List<String>>> shown = found.stream().filter(e -> fits(filter, e.getValue().size()))
                .sorted(Comparator.comparing((Map.Entry<MissionTemplate, List<String>> e) -> e.getValue().size())
                        .thenComparing(e -> e.getKey().credits(), Comparator.reverseOrder())
                        .thenComparing(e -> e.getKey().keyword())).toList();
        return new Page(shown.stream().skip(Math.max(0, offset)).limit(PAGE).map(e -> entry(e.getKey(), e.getValue())).toList(), shown.size(),
                count(found, Filter.READY), count(found, Filter.NEAR), found.size());
    }

    private static int count(List<Map.Entry<MissionTemplate, List<String>>> found, Filter filter) {
        return (int) found.stream().filter(e -> fits(filter, e.getValue().size())).count();
    }

    private static boolean fits(Filter filter, int missing) {
        return switch (filter) {
            case READY -> missing == 0;
            case NEAR -> missing > 0 && missing <= NEAR;
            case ALL -> true;
        };
    }

    private Entry entry(MissionTemplate t, List<String> missing) {
        return new Entry(t.key(), t.keyword(), t.org(), t.description(), t.credits(), t.durationSeconds(), t.patients().max(), t.prisoners().max(),
                rules.evaluate(json.read(t.requirementsJson(), JsonNode.class), List.of()).stream().map(s -> s.required() + " " + s.label()).toList(),
                missing, t.weather());
    }

    /** Dieselben Bedingungen wie beim Entstehen eines Einsatzes, nur in Worten. */
    private List<String> missing(MissionTemplate template, List<StationProfile> stations, Fleet fleet) {
        List<String> result = new ArrayList<>();
        JsonNode unlock = template.unlock();
        unlock.path("buildings").fields().forEachRemaining(e -> {
            long have = stations.stream().filter(s -> s.types().contains(e.getKey())).count();
            if (have < e.getValue().asInt()) {
                result.add(e.getValue().asInt() - have + " × " + building(e.getKey()));
            }
        });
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
