package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.support.TicketImages;
import de.leitstellelive.support.TicketService;
import de.leitstellelive.support.TicketService.Category;
import de.leitstellelive.support.TicketService.Change;
import de.leitstellelive.support.TicketService.Order;
import de.leitstellelive.support.TicketService.Priority;
import de.leitstellelive.support.TicketService.State;
import de.leitstellelive.support.TicketService.Ticket;
import de.leitstellelive.support.TicketTemplates;
import de.leitstellelive.support.TicketTemplates.Template;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Tickets der Spieler bearbeiten. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/tickets")
@Requires(Permission.TICKETS)
public class TicketAdminController {

    record Staff(long id, String name) {
    }

    /**
     * @param labels vorgeschlagene und schon benutzte Etiketten
     * @param images so viele passen an eine Nachricht
     */
    record Options(List<Staff> staff, List<Template> templates, List<String> labels, int images) {
    }

    record Counts(Map<State, Long> states, TicketService.Load load) {
    }

    /**
     * @param note    interne Notiz statt einer Antwort
     * @param then    Stand danach, fehlt er, bleibt er
     * @param related dieselbe Antwort geht an alle offenen Tickets, die an diesem Sammelticket hängen
     */
    record MessageRequest(@Size(max = 4000, message = "Der Text darf höchstens 4000 Zeichen haben.") String text,
                          boolean note, List<@NotNull(message = "Ungültiges Bild.") UUID> images, State then, boolean related) {
    }

    record PlayerRequest(@NotBlank(message = "Der Name fehlt.") @Size(max = 50, message = "Diesen Spieler gibt es nicht.") String name) {
    }

    /** @param related denselben Stand bekommen alle offenen Tickets, die an diesem Sammelticket hängen */
    record UpdateRequest(State state, Long assigneeId, Priority priority, @Size(max = 30, message = "Ein Etikett hat höchstens 30 Zeichen.") String addLabel, String removeLabel, Long parentId, boolean related) {

        Change change() {
            return new Change(state, assigneeId, priority, addLabel, removeLabel, parentId);
        }
    }

    /** @param addLabel kommt zu den vorhandenen Etiketten dazu */
    record BulkRequest(@NotEmpty(message = "Wähle mindestens ein Ticket.") @Size(max = 100, message = "Höchstens 100 Tickets auf einmal.") List<@NotNull(message = "Ungültiges Ticket.") Long> ids,
                       State state, Long assigneeId, Priority priority, Long parentId,
                       @Size(max = 30, message = "Ein Etikett hat höchstens 30 Zeichen.") String addLabel) {
    }

    record Bulk(int changed) {
    }

    record TemplateRequest(@NotBlank(message = "Der Titel fehlt.") @Size(max = 60, message = "Der Titel darf höchstens 60 Zeichen haben.") String title, Category category,
                           @NotBlank(message = "Der Text fehlt.") @Size(max = 2000, message = "Der Text darf höchstens 2000 Zeichen haben.") String text) {
    }

    record PresenceRequest(boolean typing) {
    }

    record Watcher(String name, boolean typing) {
    }

    /** @param updatedAt letzte Änderung am Ticket, daran merkt die Seite, dass sie veraltet ist */
    record Presence(List<Watcher> others, Instant updatedAt) {
    }

    private record Seen(String name, boolean typing, Instant at) {
    }

    /** Meldet sich eine Seite so lange nicht, ist sie zu. */
    private static final Duration PRESENT = Duration.ofSeconds(25);

    private final TicketService tickets;
    private final TicketImages images;
    private final TicketTemplates templates;
    private final GameSettings settings;
    private final JdbcClient db;
    private final AuditService audit;
    /** Wer welches Ticket gerade offen hat. Nach einem Neustart ist das nach wenigen Sekunden wieder da. */
    private final Map<Long, Map<Long, Seen>> present = new ConcurrentHashMap<>();

    TicketAdminController(TicketService tickets, TicketImages images, TicketTemplates templates, GameSettings settings, JdbcClient db, AuditService audit) {
        this.tickets = tickets;
        this.images = images;
        this.templates = templates;
        this.settings = settings;
        this.db = db;
        this.audit = audit;
    }

    /**
     * @param state    leer = alle, die nicht erledigt sind
     * @param assignee 0 = ohne Zuständigen
     */
    @GetMapping
    List<Ticket> search(@RequestParam(defaultValue = "") String q, @RequestParam(required = false) State state, @RequestParam(required = false) Category category,
                        @RequestParam(required = false) Priority priority, @RequestParam(required = false) String label, @RequestParam(required = false) Long assignee,
                        @RequestParam(defaultValue = "false") boolean needsAnswer, @RequestParam(defaultValue = "NEWEST") Order order,
                        @RequestParam(defaultValue = "0") int page) {
        return tickets.search(new TicketService.Filter(q, state, category, priority, label, assignee, needsAnswer), order, Math.max(0, page));
    }

    @GetMapping("/counts")
    Counts counts(@AuthenticationPrincipal SessionUser admin) {
        return new Counts(tickets.counts(), tickets.load(admin.id()));
    }

    @GetMapping("/players/{id}")
    List<Ticket> ofPlayer(@PathVariable long id) {
        return tickets.forTeam(id);
    }

    @GetMapping("/options")
    Options options() {
        TreeSet<String> labels = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        labels.addAll(settings.getStrings("texts.ticketLabels"));
        labels.addAll(tickets.usedLabels());
        return new Options(db.sql("SELECT id, name FROM users WHERE role <> 'PLAYER' ORDER BY lower(name)")
                .query((rs, i) -> new Staff(rs.getLong(1), rs.getString(2))).list(), templates.all(), List.copyOf(labels), images.most());
    }

    @GetMapping("/{id}")
    TicketService.Thread thread(@PathVariable long id) {
        return tickets.forTeamOpen(id);
    }

    @PostMapping("/{id}/messages")
    @Requires(Permission.TICKETS_ANSWER)
    @Transactional
    public TicketService.Thread answer(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                                       @Valid @RequestBody MessageRequest body) {
        String text = body.text == null ? "" : body.text;
        if (body.related && (body.note || text.isBlank())) {
            throw ApiException.badRequest("An alle zugehörigen Tickets geht nur eine Antwort mit Text.");
        }
        List<Long> related = body.related ? tickets.related(id) : List.of();
        tickets.answer(admin.id(), id, text, body.images == null ? List.of() : body.images, body.note, body.then);
        List<Long> all = new ArrayList<>(List.of(id));
        if (body.related) {
            all.addAll(tickets.answerRelated(admin.id(), related, text, body.then));
        }
        // Der Text steht im Ticket. Im Protokoll bliebe er auch nach der Löschung des Kontos stehen.
        all.forEach(t -> audit.log(admin, body.note ? "Ticket: Notiz" : "Ticket beantwortet", new Target("ticket", t, null), null));
        return thread(id);
    }

    @PutMapping("/{id}")
    @Requires(Permission.TICKETS_ANSWER)
    @Transactional
    public TicketService.Thread update(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                                       @Valid @RequestBody UpdateRequest body) {
        List<Long> related = body.related && body.state != null ? tickets.related(id) : List.of();
        change(admin, id, body.change());
        related.forEach(r -> change(admin, r, Change.to(body.state)));
        return thread(id);
    }

    private void change(SessionUser admin, long id, Change change) {
        Ticket before = ticket(id);
        tickets.update(id, change, name(admin));
        audit.log(admin, "Ticket geändert", new Target("ticket", id, null), null, values(before), values(ticket(id)));
    }

    /** Ändert mehrere Tickets auf einmal. */
    @PostMapping("/bulk")
    @Requires(Permission.TICKETS_ANSWER)
    @Transactional
    public Bulk bulk(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody BulkRequest body) {
        int changed = 0;
        if (body.parentId != null) {
            tickets.collecting();
        }
        tickets.lock(body.ids);
        for (long id : body.ids.stream().distinct().sorted().toList()) {
            if (tickets.find(id).isEmpty()) {
                continue;
            }
            change(admin, id, new Change(body.state, body.assigneeId, body.priority, body.addLabel, null, body.parentId));
            changed++;
        }
        return new Bulk(changed);
    }

    /** Die offene Seite meldet sich alle paar Sekunden und erfährt, wer noch am selben Ticket sitzt. */
    @PostMapping("/{id}/presence")
    Presence presence(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @RequestBody PresenceRequest body) {
        Instant now = Instant.now();
        Instant updated = ticket(id).updatedAt();
        Map<Long, Seen> here = present.computeIfAbsent(id, k -> new ConcurrentHashMap<>());
        String name = here.containsKey(admin.id()) ? here.get(admin.id()).name : name(admin);
        here.put(admin.id(), new Seen(name, body.typing, now));
        present.values().forEach(m -> m.values().removeIf(s -> s.at.isBefore(now.minus(PRESENT))));
        present.values().removeIf(Map::isEmpty);
        return new Presence(here.entrySet().stream().filter(e -> e.getKey() != admin.id()).map(e -> new Watcher(e.getValue().name, e.getValue().typing)).toList(), updated);
    }

    private String name(SessionUser admin) {
        return db.sql("SELECT name FROM users WHERE id = :id").param("id", admin.id()).query(String.class).single();
    }

    @PostMapping(value = "/images", consumes = {MediaType.IMAGE_PNG_VALUE, MediaType.IMAGE_JPEG_VALUE})
    @Requires(Permission.TICKETS_ANSWER)
    TicketImages.Image upload(@AuthenticationPrincipal SessionUser admin, @RequestBody byte[] image) {
        return images.upload(admin.id(), image);
    }

    @GetMapping("/images/{id}")
    ResponseEntity<byte[]> image(@PathVariable UUID id) {
        TicketImages.File file = images.file(id).orElseThrow(() -> ApiException.notFound("Dieses Bild gibt es nicht mehr."));
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.mediaType())).cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePrivate()).body(file.data());
    }

    @PostMapping("/templates")
    @Requires(Permission.TICKETS_TEMPLATES)
    @Transactional
    public List<Template> addTemplate(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody TemplateRequest body) {
        return save(admin, 0, body);
    }

    @PutMapping("/templates/{id}")
    @Requires(Permission.TICKETS_TEMPLATES)
    @Transactional
    public List<Template> saveTemplate(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody TemplateRequest body) {
        return save(admin, id, body);
    }

    private List<Template> save(SessionUser admin, long id, TemplateRequest body) {
        Template before = templates.all().stream().filter(t -> t.id() == id).findFirst().orElse(null);
        long saved = templates.save(id, body.title, body.category, body.text);
        audit.log(admin, id == 0 ? "Antwortvorlage angelegt" : "Antwortvorlage geändert", new Target("texts", "ticket-template-" + saved, body.title.trim()), null, before, body);
        return templates.all();
    }

    @DeleteMapping("/templates/{id}")
    @Requires(Permission.TICKETS_TEMPLATES)
    @Transactional
    public List<Template> deleteTemplate(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        audit.log(admin, "Antwortvorlage gelöscht", new Target("texts", "ticket-template-" + id, templates.delete(id)), null);
        return templates.all();
    }

    @PostMapping("/{id}/players")
    @Requires(Permission.TICKETS_ANSWER)
    @Transactional
    public TicketService.Thread invite(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody PlayerRequest body) {
        TicketService.Player player = tickets.invite(id, body.name);
        audit.log(admin, "Ticket: Spieler hinzugefügt", new Target("ticket", id, null), null, null, Map.of("userId", player.id()));
        return thread(id);
    }

    @DeleteMapping("/{id}/players/{playerId}")
    @Requires(Permission.TICKETS_ANSWER)
    @Transactional
    public TicketService.Thread remove(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @PathVariable long playerId) {
        tickets.remove(id, playerId);
        audit.log(admin, "Ticket: Spieler entfernt", new Target("ticket", id, null), null, Map.of("userId", playerId), null);
        return thread(id);
    }

    private static Map<String, Object> values(Ticket ticket) {
        Map<String, Object> result = new HashMap<>();
        result.put("state", ticket.state());
        result.put("assignee", ticket.assignee());
        result.put("priority", ticket.priority());
        result.put("labels", ticket.labels());
        result.put("parent", ticket.parentId());
        return result;
    }

    private Ticket ticket(long id) {
        return tickets.find(id).orElseThrow(() -> ApiException.notFound("Dieses Ticket gibt es nicht mehr."));
    }
}
