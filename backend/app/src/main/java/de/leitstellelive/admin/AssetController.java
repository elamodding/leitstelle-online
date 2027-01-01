package de.leitstellelive.admin;

import static de.leitstellelive.admin.Permission.ALLIANCES_EDIT;
import static de.leitstellelive.admin.Permission.LIVE_VEHICLES;
import static de.leitstellelive.admin.Permission.PLAYERS_EDIT;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.admin.PlayerService.Account;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog.Refit;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.missions.MissionControl;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.staff.CourseService;
import de.leitstellelive.staff.PersonnelService;
import de.leitstellelive.staff.ShiftService;
import de.leitstellelive.vehicles.DutyHours;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.vehicles.EquipmentService;
import de.leitstellelive.vehicles.RefitService;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Gebäude (auch von Verbünden), Fahrzeuge und Personal ohne Bezahlung ändern. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin")
public class AssetController {

    /** @param userId oder {@code allianceId}, genau eines davon */
    record BuildRequest(Long userId, Long allianceId, @NotBlank(message = "Gebäudetyp fehlt.") String type,
                        @NotBlank(message = "Bitte gib dem Gebäude einen Namen.")
                        @Size(max = 60, message = "Der Name darf höchstens 60 Zeichen haben.")
                        @Pattern(regexp = "\\P{Cntrl}*", message = "Steuerzeichen sind nicht erlaubt.") String name,
                        double lat, double lon) {
    }

    record ConfigureRequest(@NotBlank(message = "Bitte gib dem Gebäude einen Namen.")
                            @Size(max = 60, message = "Der Name darf höchstens 60 Zeichen haben.")
                            @Pattern(regexp = "\\P{Cntrl}*", message = "Steuerzeichen sind nicht erlaubt.") String name,
                            @Min(value = 0, message = "Die Ausbaustufe geht von 0 bis 20.")
                            @Max(value = 20, message = "Die Ausbaustufe geht von 0 bis 20.") int level,
                            @NotNull(message = "Die Erweiterungen fehlen.") Set<String> extensions) {
    }

    record PositionRequest(double lat, double lon) {
    }

    record VehicleRequest(@NotNull(message = "Die Wache fehlt.") Long buildingId,
                          @NotBlank(message = "Fahrzeugtyp fehlt.") String type) {
    }

    record CallsignRequest(@NotBlank(message = "Der Funkrufname fehlt.")
                           @Size(max = 60, message = "Der Funkrufname darf höchstens 60 Zeichen haben.")
                           @Pattern(regexp = "\\P{Cntrl}*", message = "Steuerzeichen sind nicht erlaubt.")
                           String callsign) {
    }

    /** @param vehicleId fehlt zum Abladen */
    record LoadRequest(Long vehicleId) {
    }

    record StationRequest(@NotNull(message = "Die Wache fehlt.") Long buildingId) {
    }

    record PersonnelRequest(@NotNull(message = "Die Wache fehlt.") Long buildingId,
                            @Min(value = 1, message = "Bitte wähle 1 bis 500 Personen.")
                            @Max(value = 500, message = "Bitte wähle 1 bis 500 Personen.") int count,
                            @NotNull(message = "Die Ausbildungen fehlen.") List<@NotBlank String> trainings) {
    }

    /** @param ids nur diese Personen, fehlt für alle passenden */
    record TeachRequest(@NotEmpty(message = "Die Ausbildung fehlt.") Set<@NotBlank String> trainings, Set<@NotNull Long> ids) {
    }

    private final PlayerService players;
    private final BuildingService buildings;
    private final VehicleService vehicleService;
    private final VehicleRepository vehicles;
    private final EquipmentService equipment;
    private final PersonnelService personnel;
    private final CourseService courses;
    private final ShiftService shifts;
    private final MissionControl control;
    private final RefitService refits;
    private final AuditService audit;
    private final AdminAccess access;
    private final TransactionTemplate tx;

    AssetController(PlayerService players, BuildingService buildings, VehicleService vehicleService,
                    VehicleRepository vehicles, EquipmentService equipment, PersonnelService personnel, CourseService courses,
                    ShiftService shifts,
                    MissionControl control, RefitService refits, AuditService audit, AdminAccess access, TransactionTemplate tx) {
        this.players = players;
        this.buildings = buildings;
        this.vehicleService = vehicleService;
        this.vehicles = vehicles;
        this.equipment = equipment;
        this.personnel = personnel;
        this.courses = courses;
        this.shifts = shifts;
        this.control = control;
        this.refits = refits;
        this.audit = audit;
        this.access = access;
        this.tx = tx;
    }

    @PostMapping("/buildings")
    @Requires({PLAYERS_EDIT, ALLIANCES_EDIT})
    Building build(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody BuildRequest body) {
        if (body.userId == null == (body.allianceId == null)) {
            throw ApiException.badRequest("Wähle einen Spieler oder einen Verbund.");
        }
        requireRight(admin, body.allianceId != null);
        var plan = buildings.plan(body.type, new LatLon(body.lat, body.lon), body.allianceId != null);
        return tx.execute(status -> {
            if (body.userId != null) {
                manage(admin, body.userId);
            }
            Building building = buildings.grant(plan, body.name, body.userId, body.allianceId);
            log(admin, "Gebäude angelegt", building, null, body);
            return building;
        });
    }

    @PutMapping("/buildings/{id}")
    @Requires({PLAYERS_EDIT, ALLIANCES_EDIT})
    @Transactional
    public Building configure(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                              @Valid @RequestBody ConfigureRequest body) {
        Building before = building(admin, id);
        Building after = buildings.configure(id, body.name, body.level, body.extensions);
        log(admin, "Gebäude geändert", after, new ConfigureRequest(before.name(), before.level(),
                Set.copyOf(before.extensions())), body);
        return after;
    }

    @PutMapping("/buildings/{id}/position")
    @Requires({PLAYERS_EDIT, ALLIANCES_EDIT})
    Building move(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                  @RequestBody PositionRequest body) {
        Building before = building(admin, id);
        var plan = buildings.planMove(before, new LatLon(body.lat, body.lon));
        return tx.execute(status -> {
            Building after = buildings.move(id, plan);
            log(admin, "Gebäude verlegt", after, before.position(), after.position());
            return after;
        });
    }

    /** @param centerId zuständige Leitstelle, {@code null}: die nächste */
    record CenterRequest(Long centerId) {
    }

    @PutMapping("/buildings/{id}/center")
    @Requires(PLAYERS_EDIT)
    @Transactional
    public Building assignCenter(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @RequestBody CenterRequest body) {
        Building before = playerBuilding(admin, id);
        Building after = buildings.assignCenter(before.userId(), Set.of(id), body.centerId).get(0);
        log(admin, "Leitstelle zugeordnet", after, before.centerId(), after.centerId());
        return after;
    }

    @DeleteMapping("/buildings/{id}")
    @Requires({PLAYERS_EDIT, ALLIANCES_EDIT})
    @Transactional
    public void delete(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        Building before = building(admin, id);
        buildings.delete(id);
        log(admin, "Gebäude gelöscht", before, before, null);
    }

    @PostMapping("/vehicles")
    @Requires(PLAYERS_EDIT)
    @Transactional
    public Vehicle addVehicle(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody VehicleRequest body) {
        Building building = playerBuilding(admin, body.buildingId);
        Vehicle vehicle = vehicleService.grant(building.userId(), body.buildingId, body.type);
        log(admin, "Fahrzeug hinzugefügt", vehicle, null, body);
        return vehicle;
    }

    @PutMapping("/vehicles/{id}/callsign")
    @Requires(PLAYERS_EDIT)
    @Transactional
    public Vehicle rename(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                          @Valid @RequestBody CallsignRequest body) {
        Vehicle before = vehicle(admin, id);
        Vehicle after = vehicleService.rename(before.userId(), id, body.callsign);
        log(admin, "Fahrzeug umbenannt", after, before.callsign(), after.callsign());
        return after;
    }

    @PutMapping("/vehicles/{id}/station")
    @Requires(PLAYERS_EDIT)
    @Transactional
    public Vehicle relocate(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                            @Valid @RequestBody StationRequest body) {
        Vehicle before = vehicle(admin, id);
        Vehicle after = vehicleService.relocate(before.userId(), id, body.buildingId);
        log(admin, "Fahrzeug verlegt", after, before.buildingId(), after.buildingId());
        return after;
    }

    /** Ohne {@code days} rund um die Uhr. */
    record DutyRequest(List<DutyHours.Day> days) {
    }

    @PutMapping("/vehicles/{id}/duty")
    @Requires(PLAYERS_EDIT)
    @Transactional
    public Vehicle duty(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @RequestBody DutyRequest body) {
        Vehicle before = vehicle(admin, id);
        DutyHours duty = DutyHours.checked(body.days);
        Vehicle after = shifts.set(before.userId(), id, duty, ShiftService.Scope.VEHICLE).get(0);
        log(admin, "Dienstzeit geändert", after, before.duty(), after.duty());
        return after;
    }

    /** Umrüstungen aus dem Feuerwehrtechnischen Zentrum, ohne Bezahlung. Eine laufende endet dabei. */
    @PutMapping("/vehicles/{id}/refits")
    @Requires(PLAYERS_EDIT)
    @Transactional
    public Vehicle refit(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @RequestBody Map<Refit, Integer> percents) {
        Vehicle before = vehicle(admin, id);
        Vehicle after = refits.set(id, percents);
        log(admin, "Umrüstung geändert", after, before.refits(), after.refits());
        return after;
    }

    /** Fährt über die Straße zurück zur Wache. */
    @PostMapping("/vehicles/{id}/recall")
    @Requires({LIVE_VEHICLES, PLAYERS_EDIT})
    @Transactional
    public void recall(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        Vehicle before = vehicle(admin, id);
        control.recall(id);
        log(admin, "Fahrzeug zurückgeholt", before, before.status(), 1);
    }

    /** Steht sofort wieder auf der Wache, für hängende Fahrzeuge. */
    @PostMapping("/vehicles/{id}/reset")
    @Requires({LIVE_VEHICLES, PLAYERS_EDIT})
    @Transactional
    public void reset(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        Vehicle before = vehicle(admin, id);
        control.reset(id);
        log(admin, "Fahrzeugstatus zurückgesetzt", before, before.status(), 2);
    }

    @DeleteMapping("/vehicles/{id}")
    @Requires(PLAYERS_EDIT)
    @Transactional
    public void removeVehicle(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        Vehicle before = vehicle(admin, id);
        vehicleService.remove(id);
        log(admin, "Fahrzeug entfernt", before, Map.of("typeId", before.typeId(), "buildingId", before.buildingId()),
                null);
    }

    @PostMapping("/equipment")
    @Requires(PLAYERS_EDIT)
    @Transactional
    public Building addEquipment(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody VehicleRequest body) {
        Building building = playerBuilding(admin, body.buildingId);
        Building after = equipment.grant(building.userId(), body.buildingId, body.type);
        log(admin, "Ausrüstung hinzugefügt", building, null, body);
        return after;
    }

    @PutMapping("/buildings/{building}/equipment/{id}/vehicle")
    @Requires(PLAYERS_EDIT)
    @Transactional
    public Building loadEquipment(@AuthenticationPrincipal SessionUser admin, @PathVariable("building") long buildingId,
                                  @PathVariable long id, @RequestBody LoadRequest body) {
        Building building = playerBuilding(admin, buildingId);
        Object before = item(building, id);
        Building after = equipment.load(building.userId(), id, body.vehicleId);
        log(admin, body.vehicleId == null ? "Ausrüstung abgeladen" : "Ausrüstung verladen", building,
                before, item(after, id));
        return after;
    }

    @DeleteMapping("/buildings/{building}/equipment/{id}")
    @Requires(PLAYERS_EDIT)
    @Transactional
    public Building removeEquipment(@AuthenticationPrincipal SessionUser admin,
                                    @PathVariable("building") long buildingId, @PathVariable long id) {
        Building building = playerBuilding(admin, buildingId);
        Object before = item(building, id);
        Building after = equipment.remove(building.userId(), id);
        log(admin, "Ausrüstung entfernt", building, before, null);
        return after;
    }

    private static Object item(Building building, long id) {
        return building.equipment().stream().filter(e -> e.id() == id).findFirst().orElseThrow(EquipmentService::notFound);
    }

    @PostMapping("/personnel")
    @Requires(PLAYERS_EDIT)
    @Transactional
    public void addPersonnel(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody PersonnelRequest body) {
        Building building = playerBuilding(admin, body.buildingId);
        personnel.grant(body.buildingId, body.count, List.copyOf(Set.copyOf(body.trainings)));
        log(admin, "Personal hinzugefügt", building, null, body);
    }

    /** Vergibt Ausbildungen ohne Lehrgang. */
    @PostMapping("/players/{id}/trainings")
    @Requires(PLAYERS_EDIT)
    @Transactional
    public Map<String, Integer> teach(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                                      @Valid @RequestBody TeachRequest body) {
        Account account = manage(admin, id);
        List<String> trainings = body.trainings.stream().sorted().toList();
        int count = trainings.stream().mapToInt(t -> personnel.teach(id, t, body.ids)).sum();
        audit.log(admin, "Ausbildung vergeben", PlayerController.target(account),
                Map.of("trainings", trainings, "count", count));
        return Map.of("count", count);
    }

    @PostMapping("/players/{id}/courses/finish")
    @Requires(PLAYERS_EDIT)
    @Transactional
    public Map<String, Integer> finishCourses(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        Account account = manage(admin, id);
        int count = courses.finishAll(id);
        audit.log(admin, "Lehrgänge abgeschlossen", PlayerController.target(account), Map.of("count", count));
        return Map.of("count", count);
    }

    private Account manage(SessionUser admin, long userId) {
        Account account = players.account(userId);
        AdminAccess.requireRankOver(admin, userId, account.role());
        return account;
    }

    private Building building(SessionUser admin, long id) {
        Building building = buildings.find(id).orElseThrow(() -> ApiException.notFound("Gebäude nicht gefunden."));
        requireRight(admin, building.allianceId() != null);
        if (building.allianceId() == null) {
            manage(admin, building.userId());
        }
        return building;
    }

    /** Für Verbundsgebäude gilt das Recht an Verbünden, für andere das an Spielern. */
    private void requireRight(SessionUser admin, boolean alliance) {
        if (!access.may(admin.role(), alliance ? ALLIANCES_EDIT : PLAYERS_EDIT)) {
            throw ApiException.forbidden("Dafür fehlt dir das Recht.");
        }
    }

    private Building playerBuilding(SessionUser admin, long id) {
        Building building = building(admin, id);
        if (building.allianceId() != null) {
            throw ApiException.badRequest("Verbundsgebäude haben weder Fahrzeuge noch Personal.");
        }
        return building;
    }

    private Vehicle vehicle(SessionUser admin, long id) {
        Vehicle vehicle = vehicles.find(id).orElseThrow(() -> ApiException.notFound("Fahrzeug nicht gefunden."));
        manage(admin, vehicle.userId());
        return vehicle;
    }

    /** Protokolliert beim Besitzer, damit in dessen Verlauf alles zusammensteht. */
    private void log(SessionUser admin, String action, Building building, Object before, Object after) {
        audit.log(admin, action, building.allianceId() != null ? new Target("alliance", building.allianceId(), null)
                : PlayerController.target(players.account(building.userId())), building.name() + " (" + building.id()
                + ")", before, after);
    }

    private void log(SessionUser admin, String action, Vehicle vehicle, Object before, Object after) {
        audit.log(admin, action, PlayerController.target(players.account(vehicle.userId())),
                vehicle.callsign() + " (" + vehicle.id() + ")", before, after);
    }
}
