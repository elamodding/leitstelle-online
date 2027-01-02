package de.leitstellelive.missions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog.PersonGroup;
import de.leitstellelive.content.Catalog.VehicleRole;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.Json;
import de.leitstellelive.missions.PersonRepository.Kind;
import de.leitstellelive.missions.PersonRepository.Person;
import de.leitstellelive.missions.PersonRepository.State;
import de.leitstellelive.missions.RequirementRule.Status;
import de.leitstellelive.missions.RequirementRule.Unit;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleRepository;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PersonCareTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Catalog catalog = mock(Catalog.class);
    private final VehicleRepository vehicles = mock(VehicleRepository.class);
    private final BuildingService buildings = mock(BuildingService.class);
    private final PersonCare care = new PersonCare(null, null, vehicles, buildings, catalog, null, null, null, null, null, null,
            new Json(MAPPER), null, null);

    @Test
    void certainPatientsNeedTheirVehicle() {
        var template = template(group(1, 1, null), PersonGroup.NONE);
        fleet();
        assertThat(care.canHandle(care.ability(1, v -> true), template)).isFalse();
        fleet("FUSTW");
        assertThat(care.canHandle(care.ability(1, v -> true), template)).isFalse();
        fleet("RTW");
        assertThat(care.canHandle(care.ability(1, v -> true), template)).isTrue();
        assertThat(care.canHandle(care.ability(1, v -> true), template(group(1, 1, "KTW"), PersonGroup.NONE))).isFalse();
    }

    /** Ohne Landeplatz und ohne ITW bliebe ein ITH mit dem Patienten stehen. */
    @Test
    void anIntensiveCareHelicopterNeedsSomewhereToLand() {
        var template = template(group(1, 1, "ITW"), PersonGroup.NONE);
        fleet("ITW");
        assertThat(care.canHandle(care.ability(1, v -> true), template)).isTrue();
        VehicleType helicopter = type("ITW");
        when(helicopter.isAirborne()).thenReturn(true);
        when(catalog.equipped(any(), any(), anyInt(), any())).thenReturn(helicopter);
        assertThat(care.canHandle(care.ability(1, v -> true), template)).as("ohne Krankenhaus wird vor Ort versorgt").isTrue();
        Building hospital = mock(Building.class);
        when(hospital.beds()).thenReturn(10);
        when(buildings.usableBy(1)).thenReturn(List.of(hospital));
        assertThat(care.canHandle(care.ability(1, v -> true), template)).isFalse();
        when(buildings.canLand(any())).thenReturn(true);
        assertThat(care.canHandle(care.ability(1, v -> true), template)).isTrue();
    }

    @Test
    void optionalPersonsDoNotBlockAMission() {
        fleet();
        assertThat(care.canHandle(care.ability(1, v -> true), template(group(1, 0.99, null), group(1, 0.5, null)))).isTrue();
        assertThat(care.canHandle(care.ability(1, v -> true), template(group(0, 1, null), PersonGroup.NONE))).isTrue();
        assertThat(care.canHandle(care.ability(1, v -> true), template(PersonGroup.NONE, PersonGroup.NONE))).isTrue();
    }

    @Test
    void certainPrisonersNeedPatrolCarAndCells() {
        var template = template(PersonGroup.NONE, group(1, 1, null));
        fleet("FUSTW");
        cells(0);
        assertThat(care.canHandle(care.ability(1, v -> true), template)).isFalse();
        cells(3);
        assertThat(care.canHandle(care.ability(1, v -> true), template)).isTrue();
        fleet("RTW");
        assertThat(care.canHandle(care.ability(1, v -> true), template)).isFalse();
    }

    @Test
    void everyRequiredVehicleRoleMustBeOwnedRegardlessOfTheCount() {
        var template = new MissionTemplate(1, "t", "T", "T", "police",
                "[{\"type\":\"vehicle\",\"role\":\"FUSTW\",\"count\":2},"
                        + "{\"type\":\"personnel\",\"org\":\"police\",\"count\":99}]",
                1, 1, null, List.of(), 1, List.of(), List.of(), PersonGroup.NONE, PersonGroup.NONE, null);
        fleet("RTW");
        assertThat(care.canHandle(care.ability(1, v -> true), template)).isFalse();
        fleet("FUSTW");
        assertThat(care.canHandle(care.ability(1, v -> true), template)).isTrue();
    }

    @Test
    void trainingRequirementNeedsEnoughTrainedCrewAcrossStaffedVehicles() {
        var template = new MissionTemplate(1, "t", "T", "T", "fire",
                "[{\"type\":\"training\",\"key\":\"gefahrgut\",\"count\":3}]", 1, 1, null, List.of(), 1,
                List.of(), List.of(), PersonGroup.NONE, PersonGroup.NONE, null);
        fleet();
        assertThat(care.canHandle(care.ability(1, v -> true), template)).isFalse();
        trainedFleet(vehicle(2, Map.of("gefahrgut", 2)), vehicle(2, Map.of("taucher", 3)));
        assertThat(care.canHandle(care.ability(1, v -> true), template)).isFalse();
        trainedFleet(vehicle(2, Map.of("gefahrgut", 2)), vehicle(2, Map.of("gefahrgut", 1)));
        assertThat(care.canHandle(care.ability(1, v -> true), template)).isTrue();
        // Status 6: Das Fahrzeug kann nicht ausrücken, seine Ausbildungen zählen nicht.
        trainedFleet(vehicle(2, Map.of("gefahrgut", 2)), vehicle(6, Map.of("gefahrgut", 1)));
        assertThat(care.canHandle(care.ability(1, v -> true), template)).isFalse();
    }

    @Test
    void needsCountPersonsPerRoleAndOneDoctor() {
        assertThat(PersonCare.needs(List.of(person("RTW", true), person("RTW", true), person("FUSTW", false))))
                .isEqualTo(Map.of("RTW", 2, "FUSTW", 1, "NEF", 1));
    }

    @Test
    void withNeedsAppendsOnlyRolesTheTemplateLacks() throws Exception {
        JsonNode requirements = json("[{\"type\":\"vehicle\",\"role\":\"RTW\",\"count\":1}]");
        JsonNode result = PersonCare.withNeeds(requirements, Map.of("RTW", 3, "NEF", 1));
        assertThat(result).hasSize(2);
        assertThat(result.get(0).get("count").asInt()).isEqualTo(1);
        assertThat(result.get(1).get("role").asText()).isEqualTo("NEF");
        assertThat(requirements).hasSize(1);
    }

    @Test
    void addNeedsRaisesDemandOnlyWhenPersonsLackMoreThanTheTemplate() throws Exception {
        when(catalog.role("RTW")).thenReturn(new VehicleRole("RTW", "Rettungswagen", "Rettungswagen"));
        JsonNode requirements = json("[{\"type\":\"vehicle\",\"role\":\"RTW\",\"count\":1}]");
        // Erfüllt durch ein Fahrzeug, das schon unterwegs ins Krankenhaus ist.
        List<Status> fulfilled = List.of(new Status("vehicle", "RTW", "Fahrzeuge", "Rettungswagen", 1, 1));

        Status none = PersonCare.addNeeds(1, requirements, fulfilled, Map.of("RTW", 2), List.of(), catalog).get(0);
        assertThat(none.required()).isEqualTo(3);
        assertThat(none.present()).isEqualTo(1);

        Status one = PersonCare.addNeeds(1, requirements, fulfilled, Map.of("RTW", 2), List.of(new PersonCare.Carrier(unit("RTW").type(), 1)), catalog)
                .get(0);
        assertThat(one.required()).isEqualTo(2);

        Status enough = PersonCare.addNeeds(1, requirements, fulfilled, Map.of("RTW", 1), List.of(new PersonCare.Carrier(unit("RTW").type(), 1)), catalog)
                .get(0);
        assertThat(enough).isEqualTo(fulfilled.get(0));
    }

    @Test
    void waitingLargeVehicleOffersNoMoreFreePlaces() {
        VehicleType type = mock(VehicleType.class);
        when(type.persons()).thenReturn(7);
        Vehicle vehicle = mock(Vehicle.class);
        when(vehicle.status()).thenReturn(4, 4, 5);
        List<Person> waiting = List.of(person("RTW", false));
        assertThat(PersonCare.carrier(vehicle, type, waiting, 0).persons()).isEqualTo(7);
        assertThat(PersonCare.carrier(vehicle, type, waiting, 5).persons()).as("übergebene Patienten belegen ihren Platz").isEqualTo(2);
        assertThat(PersonCare.carrier(vehicle, type, waiting, 0).persons()).isZero();
    }

    @Test
    void largeVehicleCoversTheNeedsOfSeveralPersons() {
        VehicleType large = mock(VehicleType.class);
        when(large.hasRole("RTW")).thenReturn(true);
        when(large.persons()).thenReturn(7);
        // Weitere Rettungswagen nach dem großen tragen nichts mehr bei.
        assertThat(PersonCare.covered(Map.of("RTW", 6), List.of(large))).isEqualTo(6);
        assertThat(PersonCare.covered(Map.of("RTW", 6), List.of(large, large))).isEqualTo(6);
    }

    private void fleet(String... roles) {
        List<Vehicle> list = java.util.stream.IntStream.range(0, roles.length).mapToObj(i -> {
            Vehicle vehicle = mock(Vehicle.class);
            VehicleType type = type(roles[i]);
            when(catalog.equipped(eq(vehicle), any(), anyInt(), any())).thenReturn(type);
            return vehicle;
        }).toList();
        when(vehicles.ofUser(1)).thenReturn(list);
    }

    private Vehicle vehicle(int status, Map<String, Integer> trainings) {
        Vehicle vehicle = mock(Vehicle.class);
        when(vehicle.status()).thenReturn(status);
        when(vehicle.trainings()).thenReturn(trainings);
        return vehicle;
    }

    private void trainedFleet(Vehicle... list) {
        VehicleType type = type("LF");
        when(catalog.equipped(any(), any(), anyInt(), any())).thenReturn(type);
        when(vehicles.ofUser(1)).thenReturn(List.of(list));
    }

    private void cells(int count) {
        Building building = mock(Building.class);
        when(building.cells()).thenReturn(count);
        when(buildings.usableBy(1)).thenReturn(List.of(building));
    }

    private static VehicleType type(String role) {
        VehicleType type = mock(VehicleType.class);
        try {
            when(type.capabilities()).thenReturn(MAPPER.readTree("{\"roles\":[\"" + role + "\"]}"));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        when(type.hasRole(role)).thenReturn(true);
        when(type.persons()).thenReturn(1);
        return type;
    }

    private static Unit unit(String role) {
        return new Unit(type(role), 2, Map.of());
    }

    private static PersonGroup group(int min, double probability, String role) {
        return new PersonGroup(min, 2, probability, role, null, 0, 0, 10);
    }

    @Test
    void childrenAreNotAmongTheInjuredAtWorkOrOnDuty() {
        assertThat(PersonCare.mayInvolveChildren(at("fire", "ROAD", "INDUSTRY"))).isTrue();
        assertThat(PersonCare.mayInvolveChildren(at("fire"))).isTrue();
        assertThat(PersonCare.mayInvolveChildren(at("fire", "INDUSTRY", "CHEMPARK", "CONSTRUCTION"))).isFalse();
        assertThat(PersonCare.mayInvolveChildren(at("police", "ROAD"))).isFalse();
    }

    private static MissionTemplate at(String org, String... places) {
        return new MissionTemplate(1, "t", "T", "T", org, "[]", 1, 1, null, List.of(places), 1, List.of(), List.of(), null, null, null);
    }

    private static MissionTemplate template(PersonGroup patients, PersonGroup prisoners) {
        return new MissionTemplate(1, "t", "T", "T", "ems", "[]", 1, 1, null, List.of(), 1, List.of(), List.of(),
                patients, prisoners, null);
    }

    private static Person person(String role, boolean doctor) {
        return new Person(1, 1, 1, Kind.PATIENT, "n", null, doctor, false, role, State.WAITING, 10, 10, null, null,
                null, null, 3, false, null, null, 0, false, 0, null, null, false, null, false, null, false);
    }

    private static JsonNode json(String text) throws Exception {
        return MAPPER.readTree(text);
    }
}
