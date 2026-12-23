package de.leitstellelive.missions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.TrainingNeed;
import de.leitstellelive.content.Catalog.VehicleRole;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.missions.RequirementRule.Status;
import de.leitstellelive.missions.RequirementRule.Unit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RequirementRulesTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Catalog catalog = mock(Catalog.class);
    private final RequirementRules rules = new RequirementRules(List.of(new RequirementRules.VehicleRule(catalog),
            new RequirementRules.PersonnelRule(), new RequirementRules.CapabilityRule(),
            new RequirementRules.TrainingRule(catalog)));

    @Test
    void vehicleRuleCountsUnitsWithRole() {
        when(catalog.role("LF")).thenReturn(new VehicleRole("LF", "Löschfahrzeug", "Löschfahrzeuge"));
        var requirement = json("[{\"type\":\"vehicle\",\"role\":\"LF\",\"count\":2}]");

        Status one = rules.evaluate(requirement, List.of(unit("fire", 9, "{\"roles\":[\"LF\",\"RW\"]}"),
                unit("fire", 3, "{\"roles\":[\"DLK\"]}"))).get(0);
        assertThat(one.present()).isEqualTo(1);
        assertThat(one.missing()).isEqualTo(1);
        assertThat(one.label()).isEqualTo("Löschfahrzeug");

        Status none = rules.evaluate(requirement, List.of()).get(0);
        assertThat(none.missing()).isEqualTo(2);
        assertThat(none.label()).isEqualTo("Löschfahrzeuge");
    }

    @Test
    void personnelRuleSumsCrewOfSameOrganisationOnly() {
        Status status = rules.evaluate(json("[{\"type\":\"personnel\",\"org\":\"fire\",\"count\":12}]"),
                List.of(unit("fire", 9, "{}"), unit("fire", 6, "{}"), unit("ems", 2, "{}"))).get(0);
        assertThat(status.present()).isEqualTo(15);
        assertThat(status.missing()).isZero();
    }

    @Test
    void capabilityRuleSumsAmountsAndIgnoresUnitsWithout() {
        Status status = rules.evaluate(
                json("[{\"type\":\"capability\",\"key\":\"water\",\"label\":\"Liter\",\"amount\":3000}]"),
                List.of(unit("fire", 9, "{\"water\":2000}"), unit("fire", 6, "{\"water\":750}"),
                        unit("fire", 3, "{}"))).get(0);
        assertThat(status.present()).isEqualTo(2750);
        assertThat(status.missing()).isEqualTo(250);
    }

    @Test
    void helpfulTypesListsContributingTypesPerRequirement() {
        when(catalog.role("LF")).thenReturn(new VehicleRole("LF", "Löschfahrzeug", "Löschfahrzeuge"));
        var requirements = json("[{\"type\":\"vehicle\",\"role\":\"LF\",\"count\":5},"
                + "{\"type\":\"personnel\",\"org\":\"fire\",\"count\":30},"
                + "{\"type\":\"capability\",\"key\":\"water\",\"label\":\"Liter\",\"amount\":9000},"
                + "{\"type\":\"personnel\",\"org\":\"police\",\"count\":1}]");

        assertThat(rules.helpfulTypes(requirements, List.of(
                type(1, "fire", 9, "{\"roles\":[\"LF\"],\"water\":2000}"),
                type(2, "fire", 3, "{\"roles\":[\"DLK\"]}"),
                type(3, "ems", 2, "{}"))))
                .containsExactly(List.of(1L), List.of(1L, 2L), List.of(1L), List.of());
        assertThat(rules.helpfulTypes(json("[]"), List.of(type(1, "fire", 9, "{}")))).isEmpty();
    }

    @Test
    void trainingRuleSumsTrainedCrewOfAllUnits() {
        when(catalog.trainingName("gefahrgut")).thenReturn("Gefahrgut");
        var requirement = json("[{\"type\":\"training\",\"key\":\"gefahrgut\",\"count\":4}]");

        Status status = rules.evaluate(requirement, List.of(trained(Map.of("gefahrgut", 2)),
                trained(Map.of("gefahrgut", 1, "taucher", 3)), trained(Map.of("taucher", 2)))).get(0);
        assertThat(status.category()).isEqualTo("Ausbildungen");
        assertThat(status.label()).isEqualTo("Gefahrgut");
        assertThat(status.required()).isEqualTo(4);
        assertThat(status.present()).isEqualTo(3);
        assertThat(status.missing()).isEqualTo(1);

        assertThat(rules.evaluate(requirement, List.of()).get(0).missing()).isEqualTo(4);
    }

    @Test
    void helpfulTypesForTrainingAreThoseThatRequireIt() {
        var requirement = json("[{\"type\":\"training\",\"key\":\"gefahrgut\",\"count\":4}]");
        VehicleType special = new VehicleType(2, "x", "x", "x", "fire", 2, 3, "1", json("{}"), 1, 0, List.of(), "x",
                List.of(new TrainingNeed("gefahrgut", 2)), true);

        assertThat(rules.helpfulTypes(requirement, List.of(type(1, "fire", 9, "{}"), special)))
                .containsExactly(List.of(2L));
    }

    private static Unit trained(Map<String, Integer> trainings) {
        return new Unit(type(1, "fire", 9, "{}"), 9, trainings);
    }

    private static VehicleType type(long id, String org, int maxCrew, String capabilities) {
        return new VehicleType(id, "x", "x", "x", org, 1, maxCrew, "1", json(capabilities), 1, 0, List.of(), "x", List.of(), true);
    }

    @Test
    void unknownRequirementTypeFails() {
        assertThatThrownBy(() -> rules.evaluate(json("[{\"type\":\"magic\"}]"), List.of()))
                .isInstanceOf(IllegalStateException.class);
    }

    private static Unit unit(String org, int crew, String capabilities) {
        return new Unit(new VehicleType(1, "x", "x", "x", org, 1, 9, "1", json(capabilities), 1, 0, List.of(), "x", List.of(), true),
                crew, Map.of());
    }

    private static JsonNode json(String text) {
        try {
            return MAPPER.readTree(text);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
