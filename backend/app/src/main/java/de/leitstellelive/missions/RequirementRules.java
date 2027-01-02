package de.leitstellelive.missions;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog.TrainingNeed;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Organization;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;
import org.springframework.stereotype.Component;

/** Wertet Anforderungslisten aus und enthält die Grundregeln. */
@Component
public class RequirementRules {

    /** Mehr als verdoppeln können Schläuche das Löschwasser nicht. */
    static final long MAX_WATER_BONUS = 100;

    private final Map<String, RequirementRule> rules;

    public RequirementRules(List<RequirementRule> rules) {
        this.rules = rules.stream().collect(Collectors.toMap(RequirementRule::type, Function.identity()));
    }

    public List<RequirementRule.Status> evaluate(JsonNode requirements, List<RequirementRule.Unit> units) {
        return StreamSupport.stream(requirements.spliterator(), false).map(requirement -> {
            RequirementRule rule = rules.get(requirement.path("type").asText());
            if (rule == null) {
                throw new IllegalStateException("Unbekannte Anforderungsart: " + requirement);
            }
            return rule.evaluate(requirement, units);
        }).toList();
    }

    /** Reichen diese Fahrzeuge zusammen für alle Anforderungen, auch für Wasser, Pumpen und Personal? */
    public boolean covers(JsonNode requirements, List<RequirementRule.Unit> units) {
        return evaluate(requirements, units).stream().allMatch(s -> s.missing() == 0);
    }

    /** Je Anforderung die IDs der Fahrzeugtypen, die etwas dazu beitragen (gleiche Reihenfolge). */
    public List<List<Long>> helpfulTypes(JsonNode requirements, List<Catalog.VehicleType> types) {
        List<List<Long>> result = lists(requirements);
        for (Catalog.VehicleType type : types) {
            Map<String, Integer> trainings = type.requiredTrainings().stream()
                    .collect(Collectors.toMap(TrainingNeed::key, TrainingNeed::count));
            // Trupps unter Atemschutz bringt jedes Feuerwehrfahrzeug mit mindestens einer Staffel mit.
            if (type.org().equals("fire") && type.maxCrew() >= 6) {
                trainings.put(Catalog.BREATHING_APPARATUS, type.maxCrew());
            }
            var alone = evaluate(requirements, List.of(new RequirementRule.Unit(type, type.maxCrew(), trainings)));
            for (int i = 0; i < alone.size(); i++) {
                if (alone.get(i).present() > 0) {
                    result.get(i).add(type.id());
                }
            }
        }
        return result;
    }

    private static List<List<Long>> lists(JsonNode requirements) {
        return StreamSupport.stream(requirements.spliterator(), false).<List<Long>>map(r -> new ArrayList<>()).toList();
    }

    /** Wie {@link #helpfulTypes}, für Ausrüstung. Ihr Fahrzeug zählt hier nicht mit. */
    public List<List<Long>> helpfulEquipment(JsonNode requirements, List<Catalog.EquipmentType> types) {
        List<List<Long>> result = lists(requirements);
        for (Catalog.EquipmentType type : types) {
            var carrier = new Catalog.VehicleType(0, "", "", "", "", 0, 0, "", type.capabilities(), 1, 0, List.of(), "",
                    List.of(), true);
            var alone = evaluate(requirements, List.of(new RequirementRule.Unit(carrier, 0, Map.of())));
            for (int i = 0; i < alone.size(); i++) {
                if (alone.get(i).present() > 0) {
                    result.get(i).add(type.id());
                }
            }
        }
        return result;
    }

    /**
     * Wie viel schneller das Wasser verschwindet, wenn mehr Pumpenleistung vor Ort ist als nötig. 1, wenn der Einsatz
     * keine Pumpenleistung verlangt.
     */
    double pumpSpeed(JsonNode requirements, List<RequirementRule.Unit> units, double max) {
        for (JsonNode requirement : requirements) {
            long amount = requirement.path("amount").asLong();
            if (requirement.path("type").asText().equals("capability") && requirement.path("key").asText().equals("pump")
                    && amount > 0) {
                double speed = (double) rules.get("capability").evaluate(requirement, units).present() / amount;
                return Math.max(1, Math.min(max, Math.round(speed * 100) / 100.0));
            }
        }
        return 1;
    }

    /** {@code {"type": "vehicle", "role": "LF", "count": 2}} */
    @Component
    static class VehicleRule implements RequirementRule {

        private static final String FEDERAL_CAR = "BPOL";
        private static final String POLICE_CAR = "FUSTW";

        private final Catalog catalog;

        VehicleRule(Catalog catalog) {
            this.catalog = catalog;
        }

        @Override
        public String type() {
            return "vehicle";
        }

        @Override
        public Status evaluate(JsonNode requirement, List<Unit> units) {
            String role = requirement.get("role").asText();
            long required = requirement.get("count").asLong();
            long present = units.stream().filter(u -> u.type().hasRole(role)).count();
            if (role.equals(FEDERAL_CAR) && present < required) {
                // Am Bahnhof und an der Grenze springt die Landespolizei für höchstens die Hälfte des Bedarfs ein.
                long helpers = units.stream().filter(u -> u.type().hasRole(POLICE_CAR) && !u.type().hasRole(role)).count();
                present += Math.min(Math.min(helpers, required / 2), required - present);
            }
            long missing = Math.max(0, required - present);
            return new Status(type(), role, "Fahrzeuge", catalog.role(role).labelFor(missing == 0 ? required : missing), required,
                    present);
        }
    }

    /** {@code {"type": "personnel", "org": "fire", "count": 9}} */
    @Component
    static class PersonnelRule implements RequirementRule {

        @Override
        public String type() {
            return "personnel";
        }

        @Override
        public Status evaluate(JsonNode requirement, List<Unit> units) {
            String org = requirement.get("org").asText();
            long present = units.stream().filter(u -> u.type().org().equals(org)).mapToLong(Unit::crew).sum();
            return new Status(type(), org, "Personal", label(org), requirement.get("count").asLong(), present);
        }

        private static String label(String org) {
            Organization known = Organization.of(org);
            return known == null ? org : known.personnel();
        }
    }

    /** {@code {"type": "training", "key": "gefahrgut", "count": 3}} */
    @Component
    static class TrainingRule implements RequirementRule {

        private final Catalog catalog;

        TrainingRule(Catalog catalog) {
            this.catalog = catalog;
        }

        @Override
        public String type() {
            return "training";
        }

        @Override
        public Status evaluate(JsonNode requirement, List<Unit> units) {
            String key = requirement.get("key").asText();
            long present = units.stream().mapToLong(u -> u.trainings().getOrDefault(key, 0)).sum();
            return new Status(type(), key, "Ausbildungen", catalog.trainingName(key), requirement.get("count").asLong(), present);
        }
    }

    /** {@code {"type": "capability", "key": "water", "label": "Liter Löschwasser", "amount": 2000}} */
    @Component
    static class CapabilityRule implements RequirementRule {

        @Override
        public String type() {
            return "capability";
        }

        @Override
        public Status evaluate(JsonNode requirement, List<Unit> units) {
            String key = requirement.get("key").asText();
            long present = units.stream().mapToLong(u -> u.type().capabilities().path(key).asLong(0)).sum();
            if (key.equals("water")) {
                // Schlauchwagen sichern die Wasserversorgung: Aus demselben Löschwasser wird mehr.
                long bonus = units.stream().mapToLong(u -> u.type().capabilities().path("waterBonus").asLong(0)).sum();
                present += present * Math.min(MAX_WATER_BONUS, bonus) / 100;
            }
            return new Status(type(), key, "Ausstattung", requirement.get("label").asText(), requirement.get("amount").asLong(),
                    present);
        }
    }
}
