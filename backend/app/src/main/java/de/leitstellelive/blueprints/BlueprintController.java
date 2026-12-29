package de.leitstellelive.blueprints;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import de.leitstellelive.blueprints.BlueprintService.Mark;
import de.leitstellelive.blueprints.StationPlanner.Draft;
import de.leitstellelive.blueprints.StationPlanner.Item;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.PlannedSites;
import de.leitstellelive.content.Catalog.BuildingType;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.moderation.TextFilter;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.vehicles.DutyHours;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Echte Wachen übernehmen: lesen, vergleichen, bestätigen, bauen lassen. */
@RestController
@RequestMapping("/api/v1/blueprints")
class BlueprintController {

    /** @param type Gebäudetyp, {@code null} = selbst erkennen */
    record ReadRequest(@NotBlank(message = "Bitte füge die Fahrzeugliste ein.")
                       @Size(max = StationReader.MAX_LENGTH, message = "Der Text ist zu lang.") String text, @Size(max = 60) String type) {
    }

    /**
     * @param days     Dienstzeiten, {@code null} = rund um die Uhr
     * @param callsign Funkrufname, {@code null} = das Spiel vergibt einen
     */
    record MarkRequest(@Size(max = 7) List<DutyHours.Day> days, boolean reserve,
                       @Size(max = ListedCallsigns.MAX_LENGTH, message = "Ein Funkrufname darf höchstens 60 Zeichen haben.")
                       @Pattern(regexp = "\\P{Cntrl}*", message = "Steuerzeichen sind nicht erlaubt.") String callsign) {
        Mark checked() {
            return new Mark(DutyHours.checked(days), reserve, callsign == null || callsign.isBlank() ? null : callsign.strip());
        }
    }

    /** @param marks Dienstzeit, Reserve und Funkrufname je Stück, {@code null} ohne */
    record ItemRequest(@NotBlank @Size(max = 60) String key, @Min(1) @Max(StationPlanner.MAX_ITEMS) int count,
                       @Size(max = StationPlanner.MAX_ITEMS) List<@NotNull @Valid MarkRequest> marks) {
        /** Für jedes Stück eine Angabe. */
        List<Mark> all() {
            return IntStream.range(0, count).mapToObj(i -> marks == null || i >= marks.size() ? Mark.NONE : marks.get(i).checked()).toList();
        }
    }

    /** @param kind Art der Wache, {@code null} ohne */
    record PlanRequest(@NotBlank @Size(max = 60) String type, boolean volunteer, @Size(max = 60) String kind,
                       @NotNull @Size(max = StationPlanner.MAX_ITEMS) List<@Valid @NotNull ItemRequest> items,
                       @Size(max = 100) List<@NotNull @Size(max = 60) String> extensions,
                       @DecimalMin(value = "-90", message = "Ungültige Position.") @DecimalMax(value = "90", message = "Ungültige Position.") Double lat,
                       @DecimalMin(value = "-180", message = "Ungültige Position.") @DecimalMax(value = "180", message = "Ungültige Position.") Double lon) {
        LatLon position() {
            return lat == null || lon == null ? null : new LatLon(lat, lon);
        }

        List<Item> wanted() {
            if (items.stream().mapToInt(ItemRequest::count).sum() > StationPlanner.MAX_ITEMS) {
                throw ApiException.badRequest("Mehr als " + StationPlanner.MAX_ITEMS + " Fahrzeuge und Geräte gehen nicht in einen Plan.");
            }
            return items.stream().map(i -> new Item(i.key, i.count)).toList();
        }

        Map<String, List<Mark>> marks() {
            return items.stream().collect(Collectors.toMap(ItemRequest::key, ItemRequest::all, (a, b) -> Stream.concat(a.stream(), b.stream()).toList()));
        }

        List<String> extras() {
            return extensions == null ? List.of() : extensions;
        }
    }

    /** @param taken Funkrufnamen aus dem Plan, die es im Spiel schon gibt und die es nur einmal geben darf */
    record DraftAnswer(@JsonUnwrapped Draft draft, List<String> taken) {
    }

    record StartRequest(@NotBlank(message = "Bitte gib der Wache einen Namen.") @Size(max = 60, message = "Der Name darf höchstens 60 Zeichen haben.")
                        @Pattern(regexp = "\\P{Cntrl}*", message = "Steuerzeichen sind nicht erlaubt.") String name,
                        @Min(value = 0, message = "Der Rest darf nicht negativ sein.") @Max(1_000_000_000_000L) long keep, @Valid @NotNull PlanRequest plan) {
    }

    record ChangeRequest(boolean paused, @Min(value = 0, message = "Der Rest darf nicht negativ sein.") @Max(1_000_000_000_000L) long keep) {
    }

    /**
     * Was eine vorgeplante Wache mitbringt, wie es die Oberfläche beim Bauen wieder einsetzt.
     *
     * @param plan ohne Bauplatz, denn der lässt sich noch verschieben
     */
    record Wish(long keep, PlanRequest plan) {
    }

    /** @param replaces Vormerkung, an deren Stelle diese tritt, {@code null} ohne */
    record SiteRequest(@Valid @NotNull StartRequest start, Long replaces) {
    }

    private final StationReader reader;
    private final StationPlanner planner;
    private final BlueprintService blueprints;
    private final PlannedSites sites;
    private final TextFilter filter;

    BlueprintController(StationReader reader, StationPlanner planner, BlueprintService blueprints, PlannedSites sites, TextFilter filter) {
        this.reader = reader;
        this.planner = planner;
        this.blueprints = blueprints;
        this.sites = sites;
        this.filter = filter;
    }

    @GetMapping
    List<BlueprintService.Blueprint> all(@AuthenticationPrincipal SessionUser user) {
        return blueprints.of(user.id());
    }

    @PostMapping("/read")
    StationReader.Reading read(@Valid @RequestBody ReadRequest body) {
        blueprints.requireOpen();
        return reader.read(body.text, body.type);
    }

    @PostMapping("/draft")
    DraftAnswer draft(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody PlanRequest body) {
        blueprints.requireOpen();
        Draft draft = planner.draft(user.id(), planner.station(body.type), body.kind, body.volunteer, body.wanted(), body.extras(), body.position());
        return new DraftAnswer(draft, blueprints.taken(user.id(), body.marks()));
    }

    @PostMapping
    Building start(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody StartRequest body) {
        filter.requireClean(body.name);
        Map<String, List<Mark>> marks = clean(body.plan.marks());
        if (body.plan.position() == null) {
            throw ApiException.badRequest("Bitte wähle einen Bauplatz.");
        }
        BuildingType type = planner.station(body.plan.type);
        return blueprints.start(user.id(), type, body.name.strip(), body.plan.position(), body.plan.volunteer, body.plan.kind, body.plan.wanted(), body.plan.extras(), marks, body.keep);
    }

    /** Funkrufnamen sehen auch andere Spieler. */
    private Map<String, List<Mark>> clean(Map<String, List<Mark>> marks) {
        marks.values().stream().flatMap(List::stream).map(Mark::callsign).filter(c -> c != null && filter.matches(c)).findFirst().ifPresent(c -> {
            throw ApiException.badRequest("Der Funkrufname „" + c + "“ enthält ein Wort, das hier nicht erlaubt ist.");
        });
        return marks;
    }

    /** Merkt die ganze Wache nur vor. Das kostet nichts und geht auch, wenn schon so viele Baupläne laufen wie erlaubt. */
    @PostMapping("/sites")
    List<PlannedSites.Site> plan(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody SiteRequest body) {
        blueprints.requireOpen();
        StartRequest start = body.start;
        filter.requireClean(start.name);
        PlanRequest p = start.plan;
        if (p.position() == null) {
            throw ApiException.badRequest("Bitte wähle einen Bauplatz.");
        }
        BuildingType type = planner.station(p.type);
        // Prüft, ob es alle Fahrzeuge und Ausbauten gibt. Gebaut wird später.
        planner.draft(user.id(), type, p.kind, p.volunteer, p.wanted(), p.extras(), p.position());
        clean(p.marks());
        sites.add(user.id(), type.key(), start.name.strip(), p.position(),
                new Wish(start.keep, new PlanRequest(p.type, p.volunteer, p.kind, p.items, p.extensions, null, null)), body.replaces);
        return sites.of(user.id());
    }

    @PutMapping("/{id}")
    List<BlueprintService.Blueprint> change(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @Valid @RequestBody ChangeRequest body) {
        blueprints.change(user.id(), id, body.paused, body.keep);
        return blueprints.of(user.id());
    }

    @DeleteMapping("/{id}/steps/{key}")
    List<BlueprintService.Blueprint> skip(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @PathVariable String key) {
        blueprints.skip(user.id(), id, key);
        return blueprints.of(user.id());
    }

    @DeleteMapping("/{id}")
    List<BlueprintService.Blueprint> cancel(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        blueprints.cancel(user.id(), id);
        return blueprints.of(user.id());
    }
}
