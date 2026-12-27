package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.support.TicketService.Category;
import de.leitstellelive.support.TicketService.State;
import de.leitstellelive.support.TicketService.Ticket;
import de.leitstellelive.support.TicketService;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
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

    /** @param answers Antwortvorlagen */
    record Options(List<Staff> staff, List<String> answers) {
    }

    /** @param note interne Notiz statt einer Antwort */
    record MessageRequest(@NotBlank(message = "Der Text fehlt.")
                          @Size(max = 4000, message = "Der Text darf höchstens 4000 Zeichen haben.") String text,
                          boolean note) {
    }

    record PlayerRequest(@NotBlank(message = "Der Name fehlt.") @Size(max = 50, message = "Diesen Spieler gibt es nicht.") String name) {
    }

    /** Was fehlt, bleibt unverändert. {@code assigneeId} 0 hebt die Zuweisung auf. */
    record UpdateRequest(State state, Long assigneeId) {
    }

    private final TicketService tickets;
    private final GameSettings settings;
    private final JdbcClient db;
    private final AuditService audit;

    TicketAdminController(TicketService tickets, GameSettings settings, JdbcClient db, AuditService audit) {
        this.tickets = tickets;
        this.settings = settings;
        this.db = db;
        this.audit = audit;
    }

    /** @param state leer = alle, die nicht erledigt sind */
    @GetMapping
    List<Ticket> search(@AuthenticationPrincipal SessionUser admin, @RequestParam(defaultValue = "") String q,
                        @RequestParam(required = false) State state, @RequestParam(required = false) Category category,
                        @RequestParam(defaultValue = "false") boolean mine, @RequestParam(defaultValue = "false") boolean oldest,
                        @RequestParam(defaultValue = "0") int page) {
        return tickets.search(q, state, category, mine ? admin.id() : null, oldest, Math.max(0, page));
    }

    @GetMapping("/counts")
    Map<State, Long> counts() {
        return tickets.counts();
    }

    @GetMapping("/players/{id}")
    List<Ticket> ofPlayer(@PathVariable long id) {
        return tickets.forTeam(id);
    }

    @GetMapping("/options")
    Options options() {
        return new Options(db.sql("SELECT id, name FROM users WHERE role <> 'PLAYER' ORDER BY lower(name)")
                .query((rs, i) -> new Staff(rs.getLong(1), rs.getString(2))).list(),
                settings.getStrings("texts.ticketAnswers"));
    }

    @GetMapping("/{id}")
    TicketService.Thread thread(@PathVariable long id) {
        return new TicketService.Thread(ticket(id), tickets.messages(id), tickets.players(id), tickets.answeredByAi(id));
    }

    @PostMapping("/{id}/messages")
    @Transactional
    public TicketService.Thread answer(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                                       @Valid @RequestBody MessageRequest body) {
        tickets.answer(admin.id(), id, body.text, body.note);
        // Der Text steht im Ticket. Im Protokoll bliebe er auch nach der Löschung des Kontos stehen.
        audit.log(admin, body.note ? "Ticket: Notiz" : "Ticket beantwortet", new Target("ticket", id, null), null);
        return thread(id);
    }

    @PutMapping("/{id}")
    @Transactional
    public TicketService.Thread update(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                                       @Valid @RequestBody UpdateRequest body) {
        Ticket before = ticket(id);
        tickets.update(id, body.state, body.assigneeId);
        audit.log(admin, "Ticket geändert", new Target("ticket", id, null), null, values(before), values(ticket(id)));
        return thread(id);
    }

    @PostMapping("/{id}/players")
    @Transactional
    public TicketService.Thread invite(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody PlayerRequest body) {
        TicketService.Player player = tickets.invite(id, body.name);
        audit.log(admin, "Ticket: Spieler hinzugefügt", new Target("ticket", id, null), null, null, Map.of("userId", player.id()));
        return thread(id);
    }

    @DeleteMapping("/{id}/players/{playerId}")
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
        return result;
    }

    private Ticket ticket(long id) {
        return tickets.find(id).orElseThrow(() -> ApiException.notFound("Dieses Ticket gibt es nicht mehr."));
    }
}
