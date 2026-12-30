package de.leitstellelive.forum;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.site.SearchSite;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.users.Verified;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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

/** Das öffentliche Forum. Lesen geht je nach Einstellung auch ohne Anmeldung, {@code user} ist dann {@code null}. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/forum")
class ForumController {

    /**
     * @param staff  darf auch in Bereichen des Teams Themen eröffnen
     * @param locked dürfte moderieren, hat sich aber nicht mit dem zweiten Faktor bestätigt
     */
    record Me(long id, String name, boolean staff, boolean moderates, boolean locked) {
    }

    /** @param game Adresse des Spiels, {@code null}, solange keine bekannt ist */
    record Info(Me me, boolean open, boolean guests, String game, int title, int text) {
    }

    /** @param tags Markierungen eines neuen Themas */
    record Entered(String title, String text, List<Long> tags) {
    }

    /** @param close {@code false}, wenn noch etwas offen ist */
    record Answer(boolean close) {
    }

    record LoginRequest(String code, String state, String path) {
    }

    private final ForumReader reader;
    private final ForumWriter writer;
    private final ForumAccess access;
    private final ForumLogin login;
    private final ForumTeam team;
    private final ForumClosing closing;
    private final SearchSite game;
    private final RateLimiter limiter;
    private final JdbcClient db;

    ForumController(ForumReader reader, ForumWriter writer, ForumAccess access, ForumLogin login, ForumTeam team, ForumClosing closing, SearchSite game, RateLimiter limiter,
                    JdbcClient db) {
        this.reader = reader;
        this.writer = writer;
        this.access = access;
        this.login = login;
        this.team = team;
        this.closing = closing;
        this.game = game;
        this.limiter = limiter;
        this.db = db;
    }

    /** Immer lesbar, damit die Seite weiß, ob sie zur Anmeldung führen muss. */
    @GetMapping("/info")
    Info info(@AuthenticationPrincipal SessionUser user) {
        ForumAccess.Options options = access.options();
        Me me = user == null ? null : new Me(user.id(), db.sql("SELECT name FROM users WHERE id = :id").param("id", user.id()).query(String.class).single(),
                user.role().isStaff(), access.moderates(user), access.mayModerate(user) && !Verified.here());
        return new Info(me, options.open(), options.guests(), game.url().orElse(null), ForumWriter.TITLE, ForumWriter.TEXT);
    }

    @GetMapping
    ForumReader.Home home(@AuthenticationPrincipal SessionUser user) {
        access.requireRead(user);
        return reader.home(user);
    }

    /** Fragt die Seite immer wieder ab. Hat sich der Wert geändert, lädt sie neu. */
    @GetMapping("/version")
    Map<String, Long> version(@AuthenticationPrincipal SessionUser user, @RequestParam(required = false) Long topic) {
        access.requireRead(user);
        return Map.of("version", reader.version(topic));
    }

    @GetMapping("/boards/{id}")
    ForumReader.BoardPage board(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestParam(defaultValue = "1") int page,
                                @RequestParam(required = false) Long tag) {
        access.requireRead(user);
        return reader.topics(id, page, tag, user);
    }

    /** @param page 0 für die Seite mit dem ersten ungelesenen Beitrag */
    @GetMapping("/topics/{id}")
    ForumReader.TopicPage topic(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestParam(defaultValue = "0") int page) {
        access.requireRead(user);
        return reader.topic(id, page, user);
    }

    @GetMapping("/posts/{id}")
    ForumReader.Place place(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        access.requireRead(user);
        return reader.place(id);
    }

    @GetMapping("/search")
    List<ForumReader.Hit> search(@AuthenticationPrincipal SessionUser user, @RequestParam String q, HttpServletRequest request) {
        access.requireRead(user);
        limiter.check("forum-search:" + (user == null ? RateLimiter.network(request.getRemoteAddr()) : user.id()), 30, Duration.ofMinutes(1));
        return reader.search(q);
    }

    @PostMapping("/boards/{id}/topics")
    Map<String, Long> open(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestBody Entered body) {
        return Map.of("id", writer.open(user, id, body.title, body.text, body.tags));
    }

    @PostMapping("/topics/{id}/posts")
    ForumReader.Place reply(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestBody Entered body) {
        return reader.place(writer.reply(user, id, body.text));
    }

    @PutMapping("/posts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void edit(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestBody Entered body) {
        team.edit(user, id, body.text);
    }

    @DeleteMapping("/posts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        team.delete(user, id);
    }

    @PostMapping("/posts/{id}/report")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void report(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestBody Entered body) {
        writer.report(user, id, body.text);
    }

    @PutMapping("/topics/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void change(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestBody ForumWriter.TopicChange body) {
        team.change(user, id, body);
    }

    @DeleteMapping("/topics/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteTopic(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        team.deleteTopic(user, id);
    }

    /** Das Team fragt den Verfasser, ob das Thema geschlossen werden kann. */
    @PutMapping("/topics/{id}/closing")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void askToClose(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        closing.ask(user, id);
    }

    @DeleteMapping("/topics/{id}/closing")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void withdraw(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        closing.withdraw(user, id);
    }

    /** Der Verfasser antwortet darauf. */
    @PostMapping("/topics/{id}/closing")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void answer(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @RequestBody Answer body) {
        closing.answer(user, id, body.close);
    }

    @PutMapping("/topics/{id}/follow")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void follow(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        writer.follow(user, id, true);
    }

    @DeleteMapping("/topics/{id}/follow")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void unfollow(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        writer.follow(user, id, false);
    }

    @PostMapping("/topics/{id}/read/{post}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void read(@AuthenticationPrincipal SessionUser user, @PathVariable long id, @PathVariable long post) {
        writer.read(user, id, post);
    }

    @PostMapping("/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void readAll(@AuthenticationPrincipal SessionUser user) {
        writer.readAll(user);
    }

    /** Vom Spiel aus aufgerufen: Der angemeldete Spieler möchte auch ins Forum. */
    @PostMapping("/code")
    Map<String, String> code(@AuthenticationPrincipal SessionUser user, @RequestBody LoginRequest body, HttpSession session) {
        return Map.of("url", login.allow(user, body.state, body.path, session.getAttribute(Verified.KEY)));
    }

    /** Vom Forum aus aufgerufen, ohne Anmeldung. */
    @PostMapping("/login")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void login(@RequestBody LoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        if (body == null) {
            throw ApiException.badRequest("Die Angaben fehlen.");
        }
        login.start(body.code, body.state, request, response);
    }
}
