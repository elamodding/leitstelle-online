package de.leitstellelive.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.content.ContentService.Change;
import de.leitstellelive.content.ContentService.Kind;
import de.leitstellelive.content.ContentService;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.missions.Deployments.Audience;
import de.leitstellelive.missions.Deployments.Place;
import de.leitstellelive.missions.Deployments;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.users.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Inhalts-Editoren. {@code kind} heißt wie die Seed-Datei, z. B. {@code mission-templates}. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/content/{kind}")
@Requires(Permission.CONTENT)
class ContentController {

    record SaveRequest(@NotNull(message = "Der Inhalt fehlt.") ObjectNode data,
                       @NotNull(message = "Der Zustand fehlt.") Boolean active) {
    }

    record ImportRequest(@NotEmpty(message = "Die Datei enthält keine Einträge.")
                         @Size(max = 10_000, message = "Mehr als 10.000 Einträge auf einmal gehen nicht.")
                         List<@NotNull(message = "Ungültiger Eintrag.") ObjectNode> items) {
    }

    /** @param creditsPercent Änderung der Vergütung in Prozent, {@code null} = keine */
    record BulkRequest(@NotEmpty(message = "Wähle mindestens eine Vorlage.") Set<@NotNull String> keys,
                       @Min(value = -90, message = "Möglich sind -90 bis +500 %.")
                       @Max(value = 500, message = "Möglich sind -90 bis +500 %.") Integer creditsPercent,
                       Boolean active) {
    }

    /** @param position Einsatzort, {@code null} = nahe einer eigenen Wache */
    record TestRequest(@NotNull(message = "Der Inhalt fehlt.") ObjectNode data, LatLon position) {
    }

    private final ContentService content;
    private final Deployments deployments;
    private final AuditService audit;
    private final UserService users;
    private final TransactionTemplate tx;

    ContentController(ContentService content, Deployments deployments, AuditService audit, UserService users,
                      TransactionTemplate tx) {
        this.content = content;
        this.deployments = deployments;
        this.audit = audit;
        this.users = users;
        this.tx = tx;
    }

    @GetMapping
    List<ContentService.Item> list(@PathVariable String kind) {
        return content.list(Kind.of(kind));
    }

    @GetMapping("/export")
    ResponseEntity<JsonNode> export(@PathVariable String kind) {
        Kind k = Kind.of(kind);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,
                "attachment; filename=\"" + k.path() + ".json\"").body(content.export(k));
    }

    @GetMapping("/{key}/versions")
    List<ContentService.Version> versions(@PathVariable String kind, @PathVariable String key) {
        return content.versions(Kind.of(kind), key);
    }

    @PutMapping("/{key}")
    @Requires(Permission.CONTENT_EDIT)
    void save(@AuthenticationPrincipal SessionUser admin, @PathVariable String kind, @PathVariable String key,
              @Valid @RequestBody SaveRequest body) {
        if (!key.equals(body.data.path("key").asText())) {
            throw ApiException.badRequest("Der Schlüssel lässt sich nicht ändern.");
        }
        Kind k = Kind.of(kind);
        SaveRequest before = content.list(k).stream().filter(i -> i.key().equals(key)).findFirst()
                .map(i -> new SaveRequest((ObjectNode) i.data(), i.active())).orElse(null);
        content.save(k, List.of(new Change(body.data, body.active)), name(admin), () -> audit.log(admin,
                before == null ? "Inhalt angelegt" : "Inhalt geändert", target(k, key), null, before, body));
    }

    /** Neue Einträge werden Entwürfe, vorhandene behalten ihren Zustand. */
    @PostMapping("/import")
    @Requires(Permission.CONTENT_EDIT)
    Map<String, Integer> importAll(@AuthenticationPrincipal SessionUser admin, @PathVariable String kind,
                                   @Valid @RequestBody ImportRequest body) {
        Kind k = Kind.of(kind);
        content.save(k, body.items.stream().map(i -> new Change(i, null)).toList(), name(admin),
                () -> audit.log(admin, "Inhalte importiert", target(k, null),
                        body.items.stream().map(i -> i.path("key").asText()).toList()));
        return Map.of("count", body.items.size());
    }

    @PostMapping("/bulk")
    @Requires(Permission.CONTENT_EDIT)
    Map<String, Integer> bulk(@AuthenticationPrincipal SessionUser admin, @PathVariable String kind,
                              @Valid @RequestBody BulkRequest body) {
        Kind k = Kind.of(kind);
        if (body.creditsPercent != null && k != Kind.MISSION_TEMPLATES) {
            throw ApiException.badRequest("Nur Einsatzvorlagen haben eine Vergütung.");
        }
        List<Change> changes = new ArrayList<>();
        // Erst unter der Sperre lesen, sonst gingen gleichzeitige Änderungen verloren.
        content.save(k, () -> {
            for (ContentService.Item item : content.list(k)) {
                if (body.keys.contains(item.key())) {
                    ObjectNode data = item.data().deepCopy();
                    if (body.creditsPercent != null) {
                        data.put("credits", Math.round(data.path("credits").asLong()
                                * (100 + body.creditsPercent) / 100.0));
                    }
                    changes.add(new Change(data, body.active));
                }
            }
            return changes;
        }, name(admin),
                () -> audit.log(admin, "Inhalte gemeinsam geändert", target(k, null), body));
        return Map.of("count", changes.size());
    }

    /** Erzeugt den Einsatz beim angemeldeten Teammitglied, ohne ihn zu speichern. Er bringt keine Credits. */
    @PostMapping("/test")
    void test(@AuthenticationPrincipal SessionUser admin, @PathVariable String kind,
              @Valid @RequestBody TestRequest body) {
        if (Kind.of(kind) != Kind.MISSION_TEMPLATES) {
            throw ApiException.badRequest("Nur Einsätze lassen sich testen.");
        }
        content.checkMission(body.data);
        var request = new Deployments.Request(Audience.PLAYER, admin.id(), null,
                body.position == null ? Place.STATION : Place.POINT, body.position, null, null,
                LiveController.complete(body.data), 1, 0, "TEST", null, false, false, 0, null, null, null, null, false);
        deployments.check(request);
        tx.executeWithoutResult(status -> {
            long id = deployments.create(admin.id(), request, null);
            audit.log(admin, "Testeinsatz erzeugt", new Target("deployment", id, body.data.path("keyword").asText()),
                    body.data);
        });
    }

    @DeleteMapping("/{key}")
    @Requires(Permission.CONTENT_EDIT)
    void delete(@AuthenticationPrincipal SessionUser admin, @PathVariable String kind, @PathVariable String key) {
        Kind k = Kind.of(kind);
        content.delete(k, key, () -> audit.log(admin, "Entwurf gelöscht", target(k, key), null));
    }

    private String name(SessionUser admin) {
        return users.profile(admin.id()).name();
    }

    private static Target target(Kind kind, String key) {
        return new Target("content", key == null ? kind.path() : kind.path() + "/" + key, key);
    }
}
