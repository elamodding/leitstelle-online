package de.leitstellelive.content;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import de.leitstellelive.quests.Holiday;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SeedDataTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @ParameterizedTest(name = "{0} matches its schema")
    @ValueSource(strings = {"vehicle-types", "equipment-types", "building-types", "mission-templates", "vehicle-roles", "trainings"})
    void seedMatchesSchema(String name) throws IOException {
        var schema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
                .getSchema(read("seed/schema/" + name + ".schema.json"));
        assertThat(schema.validate(read("seed/" + name + ".json"))).isEmpty();
    }

    /** Beim Einspielen gewinnt sonst still der ältere Eintrag. */
    @ParameterizedTest(name = "{0} uses every key once")
    @ValueSource(strings = {"vehicle-types", "equipment-types", "building-types", "mission-templates", "vehicle-roles", "trainings"})
    void keysAreUnique(String name) throws IOException {
        assertThat(read("seed/" + name + ".json").findValuesAsText("key")).isNotEmpty();
        Set<String> seen = new HashSet<>();
        read("seed/" + name + ".json").forEach(entry -> assertThat(seen.add(entry.get("key").asText())).as(entry.get("key").asText()).isTrue());
    }

    /** Auch wer erst ein Fahrzeug hat, soll an jedem Feiertag etwas davon merken. Der Winter ist keiner. */
    @Test
    void everyHolidayHasMissionsForBeginners() throws IOException {
        Map<String, Map<String, Integer>> easy = new HashMap<>();
        read("seed/mission-templates.json").forEach(m -> {
            if (m.has("season") && m.get("requirements").size() <= 1) {
                easy.computeIfAbsent(m.get("season").asText(), k -> new HashMap<>()).merge(m.get("org").asText(), 1, Integer::sum);
            }
        });
        for (Holiday holiday : Holiday.values()) {
            if (holiday != Holiday.WINTER) {
                assertThat(easy.getOrDefault(holiday.label(), Map.of())).as(holiday.label()).containsKeys("fire", "ems", "police");
            }
        }
    }

    /** Eine Jahreszeit ohne eigenen Feiertag kommt nur, wenn ein Event die Vorlage nennt. */
    @Test
    void missionsOfNewVehiclesDoNotWaitForAnEvent() throws IOException {
        Set<String> holidays = new HashSet<>();
        for (Holiday holiday : Holiday.values()) {
            holidays.add(holiday.label());
        }
        read("seed/mission-templates.json").forEach(m -> {
            String key = m.get("key").asText();
            if (m.has("season") && !key.startsWith("sai-")) {
                assertThat(holidays).as(key).contains(m.get("season").asText());
            }
        });
    }

    @Test
    void everyRequiredRoleIsProvidedByAVehicleType() throws IOException {
        Set<String> provided = new HashSet<>();
        carriers()
                .forEach(v -> v.path("capabilities").path("roles").forEach(r -> provided.add(r.asText())));
        Set<String> required = new HashSet<>();
        read("seed/mission-templates.json").forEach(m -> {
            collectRoles(m.get("requirements"), required);
            m.path("reinforcements").forEach(r -> collectRoles(r.get("requirements"), required));
        });
        assertThat(required).isNotEmpty();
        assertThat(provided).containsAll(required);
    }

    @Test
    void everyEscalationTargetExists() throws IOException {
        Map<String, List<String>> targets = escalationTargets();
        assertThat(targets.values()).anyMatch(list -> !list.isEmpty());
        targets.forEach((key, list) -> assertThat(targets.keySet()).as(key).containsAll(list));
    }

    @Test
    void escalationsContainNoCycle() throws IOException {
        Map<String, List<String>> targets = escalationTargets();
        Set<String> acyclic = new HashSet<>();
        targets.keySet().forEach(key -> assertNoCycle(key, targets, new LinkedHashSet<>(), acyclic));
    }

    @ParameterizedTest(name = "probabilities of {0} add up to at most 1")
    @ValueSource(strings = {"escalations", "reinforcements"})
    void probabilitiesAddUpToAtMostOne(String field) throws IOException {
        read("seed/mission-templates.json").forEach(m -> {
            BigDecimal sum = BigDecimal.ZERO;
            for (JsonNode entry : m.path(field)) {
                sum = sum.add(entry.get("probability").decimalValue());
            }
            assertThat(sum).as(m.get("key").asText()).isLessThanOrEqualTo(BigDecimal.ONE);
        });
    }

    @Test
    void everyPersonRoleAndDepartmentExists() throws IOException {
        Set<String> roles = new HashSet<>();
        read("seed/vehicle-types.json")
                .forEach(v -> v.path("capabilities").path("roles").forEach(r -> roles.add(r.asText())));
        Set<String> departments = new HashSet<>();
        read("seed/building-types.json").forEach(b -> {
            b.path("capacity").path("departments").forEach(d -> departments.add(d.asText()));
            b.path("extensions").forEach(e -> e.path("departments").forEach(d -> departments.add(d.asText())));
        });
        read("seed/mission-templates.json").forEach(m -> {
            String key = m.get("key").asText();
            if (m.has("patients")) {
                assertThat(roles).as(key).contains(m.get("patients").path("role").asText("RTW"));
                m.get("patients").path("departments")
                        .forEach(d -> assertThat(departments).as(key).contains(d.asText()));
            }
            if (m.has("prisoners")) {
                assertThat(roles).as(key).contains(m.get("prisoners").path("role").asText("FUSTW"));
            }
        });
    }

    @Test
    void everyUnlockBuildingExists() throws IOException {
        Set<String> buildings = new HashSet<>();
        read("seed/building-types.json").forEach(b -> buildings.add(b.get("key").asText()));
        read("seed/mission-templates.json").forEach(m -> unlocking(m)
                .forEach(key -> assertThat(buildings).as(m.get("key").asText()).contains(key)));
    }

    /** Was eine Vorlage sicher verlangt, muss in den Gebäuden kaufbar sein, die sie freischalten. Großlagen startet
     *  der Verbund ohne solche Bedingung, für sie zählen alle Gebäude. */
    /** Verlangte Kräfte müssen aus einem Gebäude kommen können, das den Einsatz freischaltet. */
    @Test
    void requiredPersonnelComesFromTheUnlockingBuildings() throws IOException {
        Map<String, Set<String>> orgs = new HashMap<>();
        read("seed/vehicle-types.json").forEach(v -> v.get("allowedBuildings")
                .forEach(b -> orgs.computeIfAbsent(b.asText(), k -> new HashSet<>()).add(v.get("org").asText())));
        read("seed/mission-templates.json").forEach(m -> {
            Set<String> available = new HashSet<>();
            unlocking(m).forEach(b -> available.addAll(orgs.getOrDefault(b, Set.of())));
            m.path("requirements").forEach(r -> {
                if (r.path("type").asText().equals("personnel") && r.has("org") && !available.isEmpty()) {
                    assertThat(available).as(m.get("key").asText()).contains(r.get("org").asText());
                }
            });
        });
    }

    @Test
    void everyRequiredRoleCanBeBoughtInTheUnlockingBuildings() throws IOException {
        Map<String, Set<String>> rolesByBuilding = new HashMap<>();
        carriers().forEach(v -> v.path("allowedBuildings").forEach(b -> v.path("capabilities")
                .path("roles").forEach(r -> rolesByBuilding.computeIfAbsent(b.asText(), k -> new HashSet<>())
                        .add(r.asText()))));
        read("seed/mission-templates.json").forEach(m -> {
            Set<String> buyable = new HashSet<>();
            unlocking(m)
                    .forEach(b -> buyable.addAll(rolesByBuilding.getOrDefault(b, Set.of())));
            if (m.path("major").asBoolean()) {
                rolesByBuilding.values().forEach(buyable::addAll);
            }
            Set<String> required = new HashSet<>();
            collectRoles(m.get("requirements"), required);
            JsonNode patients = m.path("patients");
            if (patients.path("min").asInt() > 0 && patients.path("probability").asDouble() >= 1) {
                required.add(patients.path("role").asText("RTW"));
            }
            assertThat(buyable).as(m.get("key").asText()).containsAll(required);
        });
    }

    private static List<String> unlocking(JsonNode mission) {
        List<String> result = new ArrayList<>();
        mission.path("unlock").path("buildings").fieldNames().forEachRemaining(result::add);
        mission.path("unlock").path("anyBuildings").forEach(b -> result.add(b.asText()));
        return result;
    }

    /** Funktionen liefern Fahrzeuge und die Ausrüstung, die sie mitnehmen. */
    private static List<JsonNode> carriers() throws IOException {
        List<JsonNode> result = new ArrayList<>();
        read("seed/vehicle-types.json").forEach(result::add);
        read("seed/equipment-types.json").forEach(result::add);
        return result;
    }

    @Test
    void extensionsOnlyNameThingsThatFitTheirBuilding() throws IOException {
        Map<String, JsonNode> placeable = new HashMap<>();
        carriers().forEach(v -> assertThat(placeable.put(v.get("key").asText(), v)).as(v.get("key").asText()).isNull());
        read("seed/building-types.json").forEach(b -> {
            Set<String> earlier = new HashSet<>();
            b.path("extensions").forEach(e -> {
                List<String> named = new ArrayList<>();
                e.path("unlocks").forEach(k -> named.add(k.asText()));
                e.path("bays").forEach(bay -> bay.path("types").forEach(k -> named.add(k.asText())));
                assertThat(placeable.keySet()).as(e.get("key").asText()).containsAll(named);
                named.forEach(k -> {
                    List<String> allowed = new ArrayList<>();
                    placeable.get(k).path("allowedBuildings").forEach(a -> allowed.add(a.asText()));
                    assertThat(allowed).as(k).contains(b.get("key").asText());
                });
                e.path("requires").forEach(r -> assertThat(earlier).contains(r.asText()));
                if (e.has("specialization")) {
                    assertThat(earlier).contains(e.get("specialization").asText());
                }
                earlier.add(e.get("key").asText());
            });
        });
    }

    /** Jede Fachabteilung braucht ein Krankheitsbild, das auch ohne passendes Meldebild gilt. */
    @Test
    void everyPatientGetsAPlausibleCondition() throws IOException {
        JsonNode file = read("seed/patient-conditions.json");
        Set<String> measures = new HashSet<>();
        file.get("measures").fieldNames().forEachRemaining(measures::add);
        Map<String, JsonNode> conditions = new HashMap<>();
        Set<String> general = new HashSet<>();
        file.get("conditions").forEach(c -> {
            conditions.put(c.get("key").asText(), c);
            Set<String> offered = new HashSet<>();
            c.get("right").forEach(m -> offered.add(m.asText()));
            c.get("wrong").forEach(m -> offered.add(m.asText()));
            assertThat(offered).as(c.get("key").asText()).hasSize(5).isSubsetOf(measures);
            assertThat(c.get("right")).hasSize(2);
            if (!c.has("words")) {
                c.get("departments").forEach(d -> general.add(d.asText()));
            }
        });
        Map<String, Set<String>> departments = new HashMap<>();
        read("seed/mission-templates.json").forEach(t -> {
            Set<String> wanted = new HashSet<>();
            t.path("patients").path("departments").forEach(d -> wanted.add(d.asText()));
            departments.put(t.get("key").asText(), wanted);
            assertThat(general).as(t.get("key").asText()).containsAll(wanted);
        });
        file.get("templates").fields().forEachRemaining(e -> e.getValue().forEach(key -> {
            assertThat(conditions).as(e.getKey()).containsKey(key.asText());
            Set<String> own = new HashSet<>();
            conditions.get(key.asText()).get("departments").forEach(d -> own.add(d.asText()));
            assertThat(own).as(e.getKey() + ": " + key.asText()).containsAnyElementsOf(departments.get(e.getKey()));
        }));
    }

    /** Zu jeder Fachabteilung für Kinder gibt es Krankheitsbilder, und kein Alter schließt sich selbst aus. */
    @Test
    void agesOfConditionsAndCasesArePlausible() throws IOException {
        List<JsonNode> all = new java.util.ArrayList<>();
        read("seed/patient-conditions.json").get("conditions").forEach(all::add);
        read("seed/clinic-cases.json").get("walkIns").forEach(all::add);
        for (JsonNode c : all) {
            int from = c.path("minAge").asInt(0);
            int to = c.path("maxAge").asInt(120);
            assertThat(from).as(c.get("name").asText()).isBetween(0, to);
            // Nur für Kinder gedacht ist etwas bloß, wenn auch eine Abteilung für Kinder dabei ist.
            boolean all18 = stream(c.get("departments")).allMatch(d -> Age.forChildren(d.asText()));
            boolean some = stream(c.get("departments")).anyMatch(d -> Age.forChildren(d.asText()));
            assertThat(all18 ? from < Age.ADULT : some || to >= Age.ADULT).as(c.get("name").asText() + " von " + from + " bis " + to).isTrue();
        }
    }

    /** Ohne eigenen Weg behandelt die Klinik jeden gleich, und ohne Diagnose kommt in eine Fachabteilung niemand von selbst. */
    @Test
    void everyConditionHasAPathThroughTheClinic() throws IOException {
        JsonNode file = read("seed/clinic-cases.json");
        Set<String> stations = Stream.of(Catalog.Station.values()).map(Enum::name).collect(Collectors.toSet());
        Set<String> conditions = new HashSet<>();
        Set<String> departments = new HashSet<>();
        read("seed/patient-conditions.json").get("conditions").forEach(c -> {
            conditions.add(c.get("key").asText());
            c.get("departments").forEach(d -> departments.add(d.asText()));
        });
        Set<String> paths = new HashSet<>();
        file.get("paths").fieldNames().forEachRemaining(paths::add);
        assertThat(paths).isEqualTo(conditions);
        Set<String> names = new HashSet<>();
        Set<String> covered = new HashSet<>();
        file.get("walkIns").forEach(w -> {
            assertThat(names.add(w.get("name").asText())).as(w.get("name").asText()).isTrue();
            assertThat(w.get("severity").asInt()).isBetween(1, 3);
            assertThat(w.get("weight").asInt()).isPositive();
            w.get("departments").forEach(d -> covered.add(d.asText()));
        });
        assertThat(covered).isEqualTo(departments);
        file.findValues("station").forEach(s -> assertThat(stations).contains(s.asText()));
        file.findValues("share").forEach(s -> assertThat(s.asInt()).isPositive());
        Stream.concat(Stream.of(file.get("general")), Stream.concat(stream(file.get("paths")), stream(file.get("walkIns")).map(w -> w.get("steps"))))
                .forEach(steps -> assertThat(steps.size()).isBetween(2, 6));
        file.findValues("prefer").forEach(s -> assertThat(stations).contains(s.asText()));
        file.get("rehab").fields().forEachRemaining(e -> {
            assertThat(conditions).contains(e.getKey());
            e.getValue().get("after").forEach(a -> assertThat(conditions.contains(a.asText()) || names.contains(a.asText())).as(a.asText()).isTrue());
        });
    }

    private static Stream<JsonNode> stream(JsonNode node) {
        return java.util.stream.StreamSupport.stream(node.spliterator(), false);
    }

    /** Abrollbehälter brauchen einen eigenen Platz, ohne ihn ließen sie sich nicht kaufen. */
    @Test
    void everyContainerHasABay() throws IOException {
        Map<String, Set<String>> bays = new HashMap<>();
        read("seed/building-types.json").forEach(b -> b.path("extensions").forEach(e -> e.path("bays").forEach(
                bay -> bay.path("types").forEach(k -> bays.computeIfAbsent(b.get("key").asText(), x -> new HashSet<>()).add(k.asText())))));
        read("seed/equipment-types.json").forEach(q -> {
            if (q.get("kind").asText().equals("CONTAINER")) {
                q.get("allowedBuildings").forEach(b -> assertThat(bays.getOrDefault(b.asText(), Set.of()))
                        .as(b.asText()).contains(q.get("key").asText()));
            }
        });
    }

    @Test
    void everyEquipmentHasACarrierAtItsStation() throws IOException {
        Map<String, JsonNode> all = new HashMap<>();
        carriers().forEach(v -> all.put(v.get("key").asText(), v));
        read("seed/equipment-types.json").forEach(q -> q.path("allowedBuildings").forEach(b -> {
            List<String> stations = new ArrayList<>();
            q.path("carriers").forEach(c -> {
                assertThat(all).as(q.get("key").asText()).containsKey(c.asText());
                all.get(c.asText()).path("allowedBuildings").forEach(a -> stations.add(a.asText()));
            });
            assertThat(stations).as(q.get("key").asText()).contains(b.asText());
        }));
    }

    private static void collectRoles(JsonNode requirements, Set<String> roles) {
        requirements.forEach(r -> {
            if (r.get("type").asText().equals("vehicle")) {
                roles.add(r.get("role").asText());
            }
        });
    }

    private static Map<String, List<String>> escalationTargets() throws IOException {
        Map<String, List<String>> targets = new HashMap<>();
        read("seed/mission-templates.json").forEach(m -> {
            List<String> list = new ArrayList<>();
            m.path("escalations").forEach(e -> list.add(e.get("template").asText()));
            targets.put(m.get("key").asText(), list);
        });
        return targets;
    }

    private static void assertNoCycle(String key, Map<String, List<String>> targets, Set<String> path,
                                      Set<String> acyclic) {
        if (acyclic.contains(key)) {
            return;
        }
        assertThat(path.add(key)).as("escalation cycle %s -> %s", path, key).isTrue();
        targets.getOrDefault(key, List.of()).forEach(next -> assertNoCycle(next, targets, path, acyclic));
        path.remove(key);
        acyclic.add(key);
    }

    private static JsonNode read(String path) throws IOException {
        try (InputStream in = SeedDataTest.class.getClassLoader().getResourceAsStream(path)) {
            assertThat(in).as(path).isNotNull();
            return MAPPER.readTree(in);
        }
    }
}
