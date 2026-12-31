package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.ForumChanged;
import de.leitstellelive.discord.DiscordForum;
import de.leitstellelive.forum.ForumAccess;
import de.leitstellelive.forum.ForumBoards;
import de.leitstellelive.forum.ForumBoards.Board;
import de.leitstellelive.forum.ForumBoards.Draft;
import de.leitstellelive.forum.ForumTags;
import de.leitstellelive.site.Subsites;
import de.leitstellelive.users.SessionUser;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Bereiche des Forums, wer es lesen darf, Abgleich mit Discord und Adresse. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/forum")
@Requires(Permission.COMMUNICATION)
class ForumAdminController {

    /** @param discord Zustand des Bots und die Forenkanäle, die es auf dem Server gibt */
    record State(ForumAccess.Options options, List<Board> boards, DiscordForum.Status discord, Subsites.State site) {
    }

    record Order(List<Long> ids) {
    }

    record Address(String address, Subsites.Shown shown) {
    }

    private final ForumAccess access;
    private final ForumBoards boards;
    private final DiscordForum discord;
    private final Subsites sites;
    private final AuditService audit;
    private final ApplicationEventPublisher events;

    ForumAdminController(ForumAccess access, ForumBoards boards, DiscordForum discord, Subsites sites, AuditService audit, ApplicationEventPublisher events) {
        this.access = access;
        this.boards = boards;
        this.discord = discord;
        this.sites = sites;
        this.audit = audit;
        this.events = events;
    }

    @GetMapping
    State state() {
        return new State(access.options(), boards.list(), discord.status(), sites.state(Subsites.FORUM));
    }

    @PutMapping("/options")
    @Requires(Permission.COMMUNICATION_FORUM)
    @Transactional
    public State options(@AuthenticationPrincipal SessionUser admin, @RequestBody ForumAccess.Options body) {
        ForumAccess.Options before = access.options();
        access.save(body);
        audit.log(admin, "Forum eingestellt", new Target("system", "forum", null), null, before, body);
        events.publishEvent(new ForumChanged());
        return state();
    }

    /** Dorthin gehen die Codes der Anmeldung, darum zählt das Recht für den Server. */
    @PutMapping("/address")
    @Requires(Permission.SYSTEM_SETTINGS)
    @Transactional
    public State address(@AuthenticationPrincipal SessionUser admin, @RequestBody Address body) {
        Subsites.State before = sites.state(Subsites.FORUM);
        sites.save(Subsites.FORUM, body.address, body.shown);
        audit.log(admin, "Adresse des Forums geändert", new Target("system", "forum", null), null, new Address(before.typed(), before.shown()), body);
        return state();
    }

    @PostMapping("/address/check")
    Subsites.State check() {
        return sites.check(Subsites.FORUM);
    }

    @PostMapping("/boards")
    @Requires(Permission.COMMUNICATION_FORUM)
    @Transactional
    public Board add(@AuthenticationPrincipal SessionUser admin, @RequestBody Draft body) {
        Board board = boards.add(body);
        audit.log(admin, "Bereich im Forum angelegt", target(board), body);
        return board;
    }

    @PutMapping("/boards/{id}")
    @Requires(Permission.COMMUNICATION_FORUM)
    @Transactional
    public Board save(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @RequestBody Draft body) {
        Board before = boards.get(id);
        Board after = boards.save(id, body);
        audit.log(admin, "Bereich im Forum geändert", target(after), null, plain(before), plain(after));
        return after;
    }

    @PostMapping("/boards/order")
    @Requires(Permission.COMMUNICATION_FORUM)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void order(@AuthenticationPrincipal SessionUser admin, @RequestBody Order body) {
        boards.order(body.ids);
        audit.log(admin, "Bereiche im Forum sortiert", new Target("system", "forum", null), Map.of("order", boards.list().stream().map(Board::name).toList()));
    }

    /** @param into Bereich, in den die Themen umziehen. Ohne ihn werden sie gelöscht, dann muss {@code topics} ihre Zahl nennen */
    @DeleteMapping("/boards/{id}")
    @Requires(Permission.COMMUNICATION_FORUM)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @RequestParam(required = false) Long into, @RequestParam(defaultValue = "0") long topics) {
        Board board = boards.get(id);
        if (into == null && board.topics() > topics) {
            throw ApiException.conflict("In diesem Bereich sind neue Themen dazugekommen. Lade die Seite neu.");
        }
        boards.delete(id, into);
        audit.log(admin, "Bereich im Forum gelöscht", target(board), null, plain(board), into == null ? null : Map.of("movedTo", boards.get(into).name()));
    }

    /** Ohne die Zahlen, die sich ständig ändern. */
    private static Draft plain(Board board) {
        return new Draft(board.name(), board.description(), board.teamOnly(), board.synced(), board.channel(),
                board.tags().stream().map(t -> new ForumTags.Draft(t.id(), t.name(), t.emoji(), t.team(), t.server())).toList(), board.tagRequired(), null);
    }

    private static Target target(Board board) {
        return new Target("forum", board.id(), board.name());
    }
}
