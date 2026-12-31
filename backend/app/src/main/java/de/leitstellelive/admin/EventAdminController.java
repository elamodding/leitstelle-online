package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.events.EventService;
import de.leitstellelive.events.GameEvent;
import de.leitstellelive.geo.Polygons;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Events planen: Bonusaktionen, saisonale Vorlagen und Unwetterlagen. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/events")
@Requires(Permission.EVENTS)
public class EventAdminController {

    record Template(String key, String keyword, String org, String season) {
    }

    /** @param players Spieler mit mindestens einem gezählten Einsatz */
    record Row(GameEvent event, long players, long claimed) {
    }

    record Overview(List<Row> events, List<Template> templates) {
    }

    record EventRequest(@NotBlank(message = "Der Name fehlt.")
                        @Size(max = 60, message = "Der Name darf höchstens 60 Zeichen haben.") String name,
                        @NotNull(message = "Die Beschreibung fehlt.")
                        @Size(max = 1000, message = "Die Beschreibung ist zu lang.") String description,
                        @NotNull(message = "Die Gestaltung fehlt.") GameEvent.Theme theme,
                        @NotNull(message = "Der Beginn fehlt.") Instant startAt,
                        @NotNull(message = "Das Ende fehlt.") Instant endAt,
                        @Min(value = 0, message = "Der Zuschlag liegt zwischen 0 und 500 %.")
                        @Max(value = 500, message = "Der Zuschlag liegt zwischen 0 und 500 %.") int creditsPercent,
                        @Min(value = 0, message = "Der Rabatt liegt zwischen 0 und 90 %.")
                        @Max(value = 90, message = "Der Rabatt liegt zwischen 0 und 90 %.") int discountPercent,
                        @Min(value = 0, message = "Die Einsatzrate steigt um 0 bis 400 %.")
                        @Max(value = 400, message = "Die Einsatzrate steigt um 0 bis 400 %.") int ratePercent,
                        @NotNull(message = "Die Vorlagen fehlen.")
                        @Size(max = 200, message = "Höchstens 200 Vorlagen sind möglich.")
                        List<@NotNull(message = "Ungültige Vorlage.") String> templates,
                        @Min(value = 1, message = "Der Faktor liegt zwischen 1 und 50.")
                        @Max(value = 50, message = "Der Faktor liegt zwischen 1 und 50.") int templateFactor,
                        List<@NotNull(message = "Ungültiger Punkt.") LatLon> area,
                        @Min(value = 0, message = "Das Ziel darf nicht negativ sein.")
                        @Max(value = 100_000, message = "Das Ziel ist zu hoch.") int goal,
                        @Min(value = 0, message = "Die Belohnung darf nicht negativ sein.")
                        @Max(value = 100_000_000, message = "Die Belohnung ist zu hoch.") long rewardCredits, boolean announced) {
    }

    private static final Duration MAX_LENGTH = Duration.ofDays(366);

    private final EventService events;
    private final JdbcClient db;
    private final AuditService audit;

    EventAdminController(EventService events, JdbcClient db, AuditService audit) {
        this.events = events;
        this.db = db;
        this.audit = audit;
    }

    @GetMapping
    Overview overview() {
        Map<Long, long[]> counts = db.sql("SELECT event_id, count(*), count(claimed_at) FROM event_progress GROUP BY event_id")
                .query((rs, i) -> Map.entry(rs.getLong(1), new long[] {rs.getLong(2), rs.getLong(3)})).list().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        return new Overview(events.all().stream().map(e -> {
            long[] n = counts.getOrDefault(e.id(), new long[2]);
            return new Row(e, n[0], n[1]);
        }).toList(), db.sql("SELECT key, keyword, org, season FROM mission_templates WHERE active AND NOT major "
                        + "ORDER BY season NULLS LAST, org, keyword")
                .query((rs, i) -> new Template(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)))
                .list());
    }

    /** Mit Nummer 0 entsteht ein neues Event. */
    @PutMapping("/{id}")
    @Requires(Permission.EVENTS_EDIT)
    @Transactional
    public GameEvent save(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                          @Valid @RequestBody EventRequest body) {
        if (!body.endAt.isAfter(body.startAt) || body.endAt.isAfter(body.startAt.plus(MAX_LENGTH))) {
            throw ApiException.badRequest("Das Ende muss nach dem Beginn liegen, höchstens ein Jahr später.");
        }
        if (body.area != null && !Polygons.isValid(body.area)) {
            throw ApiException.badRequest("Zeichne ein Gebiet mit 3 bis 200 Punkten.");
        }
        if (body.goal > 0 && body.rewardCredits == 0) {
            throw ApiException.badRequest("Zum Ziel gehört eine Belohnung.");
        }
        List<String> templates = body.templates.stream().distinct().toList();
        if (!templates.isEmpty() && db.sql("SELECT count(*) FROM mission_templates WHERE key IN (:keys) AND NOT major")
                .param("keys", templates).query(Integer.class).single() != templates.size()) {
            throw ApiException.badRequest("Mindestens eine Vorlage gibt es nicht mehr.");
        }
        GameEvent before = id == 0 ? null : events.find(id)
                .orElseThrow(() -> ApiException.notFound("Dieses Event gibt es nicht mehr."));
        long saved = events.save(new GameEvent(id, body.name.trim(), body.description.trim(), body.theme, body.startAt,
                body.endAt, body.creditsPercent, body.discountPercent, body.ratePercent, templates,
                body.templateFactor, body.area, body.goal, body.rewardCredits, body.announced));
        GameEvent after = events.find(saved).orElseThrow();
        audit.log(admin, before == null ? "Event angelegt" : "Event geändert",
                new Target("event", saved, after.name()), null, before, after);
        return after;
    }

    @DeleteMapping("/{id}")
    @Requires(Permission.EVENTS_EDIT)
    @Transactional
    public void delete(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        GameEvent event = events.find(id).orElseThrow(() -> ApiException.notFound("Dieses Event gibt es nicht mehr."));
        events.delete(id);
        audit.log(admin, "Event gelöscht", new Target("event", id, event.name()), null, event, null);
    }
}
