package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.site.Subsites;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.wiki.WikiArticles;
import de.leitstellelive.wiki.WikiArticles.Article;
import de.leitstellelive.wiki.WikiArticles.Draft;
import de.leitstellelive.wiki.WikiReader;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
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

/** Eigene Texte im Wiki, was es zeigt und unter welcher Adresse es steht. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/wiki")
@Requires(Permission.COMMUNICATION)
class WikiAdminController {

    /** @param about Name des Eintrags, zu dem der Hinweis gehört, {@code null}, wenn es keinen gibt oder nicht mehr */
    record Row(Article article, String about) {
    }

    record State(WikiReader.Options options, List<Row> articles, Subsites.State site) {
    }

    record Address(String address, Subsites.Shown shown) {
    }

    private final WikiReader reader;
    private final WikiArticles articles;
    private final Subsites sites;
    private final AuditService audit;

    WikiAdminController(WikiReader reader, WikiArticles articles, Subsites sites, AuditService audit) {
        this.reader = reader;
        this.articles = articles;
        this.sites = sites;
        this.audit = audit;
    }

    @GetMapping
    State state() {
        return new State(reader.options(), articles.list().stream().map(this::row).toList(), sites.state(Subsites.WIKI));
    }

    private Row row(Article article) {
        return new Row(article, article.subject() == null ? null : reader.title(article.subject()).orElse(null));
    }

    /** Sucht auch, solange das Wiki geschlossen ist. */
    @GetMapping("/search")
    List<WikiReader.Hits> search(@RequestParam String q) {
        return reader.search(q);
    }

    @PutMapping("/options")
    @Requires(Permission.COMMUNICATION_WIKI)
    @Transactional
    public State options(@AuthenticationPrincipal SessionUser admin, @RequestBody WikiReader.Options body) {
        WikiReader.Options before = reader.options();
        reader.save(body);
        audit.log(admin, "Wiki eingestellt", new Target("system", "wiki", null), null, before, body);
        return state();
    }

    @PutMapping("/address")
    @Requires(Permission.SYSTEM_SETTINGS)
    @Transactional
    public State address(@AuthenticationPrincipal SessionUser admin, @RequestBody Address body) {
        Subsites.State before = sites.state(Subsites.WIKI);
        sites.save(Subsites.WIKI, body.address, body.shown);
        audit.log(admin, "Adresse des Wikis geändert", new Target("system", "wiki", null), null, new Address(before.typed(), before.shown()), body);
        return state();
    }

    @PostMapping("/address/check")
    Subsites.State check() {
        return sites.check(Subsites.WIKI);
    }

    @PostMapping("/articles")
    @Requires(Permission.COMMUNICATION_WIKI)
    @Transactional
    public Row add(@AuthenticationPrincipal SessionUser admin, @RequestBody Draft body) {
        Article article = articles.add(admin.id(), body);
        audit.log(admin, "Text im Wiki angelegt", target(article), plain(article));
        return row(article);
    }

    @PutMapping("/articles/{id}")
    @Requires(Permission.COMMUNICATION_WIKI)
    @Transactional
    public Row save(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @RequestBody Draft body) {
        Article before = articles.get(id);
        Article after = articles.save(admin.id(), id, body);
        audit.log(admin, "Text im Wiki geändert", target(after), null, plain(before), plain(after));
        return row(after);
    }

    @DeleteMapping("/articles/{id}")
    @Requires(Permission.COMMUNICATION_WIKI)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        Article article = articles.get(id);
        articles.delete(id);
        audit.log(admin, "Text im Wiki gelöscht", target(article), null, plain(article), null);
    }

    private static Draft plain(Article article) {
        return new Draft(article.title(), article.text(), article.subject(), article.visible());
    }

    private static Target target(Article article) {
        return new Target("wiki", article.id(), article.title());
    }
}
