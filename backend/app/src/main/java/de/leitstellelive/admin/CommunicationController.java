package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.content.Images;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.news.NewsService.Announcement;
import de.leitstellelive.news.NewsService.Article;
import de.leitstellelive.news.NewsService.Audience;
import de.leitstellelive.news.NewsService;
import de.leitstellelive.news.PopupFeedback;
import de.leitstellelive.news.PopupService.Popup;
import de.leitstellelive.news.PopupService;
import de.leitstellelive.ranks.RankService;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.users.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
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

/** Ankündigungen, Neuigkeiten und Nachrichten ins Postfach vieler Spieler. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/communication")
@Requires(Permission.COMMUNICATION)
public class CommunicationController {

    record Overview(List<Announcement> announcements, List<Popup> popups, List<Article> news, List<BulkService.Overview> messages) {
    }

    record AllianceName(long id, String name, String tag) {
    }

    record AnnouncementRequest(@NotBlank(message = "Der Text fehlt.")
                               @Size(max = 300, message = "Der Text darf höchstens 300 Zeichen haben.") String text,
                               @NotNull(message = "Die Art fehlt.") NewsService.Level level,
                               @NotNull(message = "Die Zielgruppe fehlt.") Audience audience, Long allianceId,
                               Long rankFrom, Long rankTo,
                               @NotNull(message = "Der Beginn fehlt.") Instant startAt,
                               @NotNull(message = "Das Ende fehlt.") Instant endAt) {
    }

    /** @param again Spieler, die es schon geschlossen haben, sehen es noch einmal */
    record PopupRequest(@NotBlank(message = "Die Überschrift fehlt.") @Size(max = 100, message = "Die Überschrift ist zu lang.") String title,
                        @NotBlank(message = "Der Text fehlt.") @Size(max = 4000, message = "Der Text ist zu lang.") String text,
                        @NotNull(message = "Die Art fehlt.") NewsService.Level level,
                        @Size(max = 40, message = "Die Aufschrift des Knopfs ist zu lang.") String button,
                        @Size(max = 500, message = "Der Link ist zu lang.") @Pattern(regexp = "|https://[^\\s\"<>]+", message = "Der Link muss mit https:// beginnen.") String link,
                        @NotNull(message = "Die Zielgruppe fehlt.") Audience audience, Long allianceId, Long rankFrom, Long rankTo,
                        @NotNull(message = "Der Beginn fehlt.") Instant startAt, @NotNull(message = "Das Ende fehlt.") Instant endAt, boolean again, PopupFeedback.Question question) {
    }

    record ArticleRequest(@NotBlank(message = "Die Überschrift fehlt.")
                          @Size(max = 120, message = "Die Überschrift ist zu lang.") String title,
                          @NotBlank(message = "Der Text fehlt.")
                          @Size(max = 20_000, message = "Der Text ist zu lang.") String text, boolean published, Boolean onSite, boolean pinned) {
    }

    /** @param names Empfänger bei ausgewählten Spielern, sonst leer */
    record MessageRequest(Long allianceId, Long rankFrom, Long rankTo,
                          @Size(max = 200, message = "Höchstens 200 Namen auf einmal.")
                          List<@NotNull(message = "Ungültiger Name.") String> names,
                          @NotBlank(message = "Der Betreff fehlt.")
                          @Size(max = 100, message = "Der Betreff ist zu lang.") String title,
                          @NotBlank(message = "Der Text fehlt.")
                          @Size(max = 4000, message = "Der Text ist zu lang.") String text) {
    }

    private final NewsService news;
    private final PopupService popups;
    private final PopupFeedback feedback;
    private final BulkService bulk;
    private final UserService users;
    private final JdbcClient db;
    private final AuditService audit;
    private final RankService ranks;

    CommunicationController(NewsService news, PopupService popups, PopupFeedback feedback, BulkService bulk, UserService users, JdbcClient db,
                            AuditService audit, RankService ranks) {
        this.news = news;
        this.popups = popups;
        this.feedback = feedback;
        this.bulk = bulk;
        this.users = users;
        this.db = db;
        this.audit = audit;
        this.ranks = ranks;
    }

    @GetMapping
    Overview overview() {
        return new Overview(news.announcements(), popups.all(), news.articles(), bulk.latest().stream()
                .filter(o -> o.request().action() == BulkService.Action.MESSAGE).toList());
    }

    @GetMapping("/alliances")
    List<AllianceName> alliances(@RequestParam(defaultValue = "") String q) {
        return db.sql("SELECT id, name, tag FROM alliances WHERE strpos(lower(name || ' ' || tag), :q) > 0 "
                        + "ORDER BY lower(name) LIMIT 20").param("q", q.trim().toLowerCase())
                .query((rs, i) -> new AllianceName(rs.getLong(1), rs.getString(2), rs.getString(3))).list();
    }

    /** Mit Nummer 0 entsteht eine neue Ankündigung. */
    @PutMapping("/announcements/{id}")
    @Requires(Permission.COMMUNICATION_ANNOUNCE)
    @Transactional
    public Announcement announce(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                                 @Valid @RequestBody AnnouncementRequest body) {
        if (!body.endAt.isAfter(body.startAt)) {
            throw ApiException.badRequest("Das Ende muss nach dem Beginn liegen.");
        }
        Announcement before = id == 0 ? null : news.announcement(id).orElse(null);
        long saved = news.save(new Announcement(id, body.text.trim(), body.level, body.audience, body.allianceId, null,
                body.rankFrom, body.rankTo, body.startAt, body.endAt));
        Announcement after = news.announcement(saved).orElseThrow();
        audit.log(admin, before == null ? "Ankündigung angelegt" : "Ankündigung geändert",
                new Target("announcement", saved, null), null, before, after);
        return after;
    }

    @DeleteMapping("/announcements/{id}")
    @Requires(Permission.COMMUNICATION_ANNOUNCE)
    @Transactional
    public void deleteAnnouncement(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        Announcement before = news.announcement(id)
                .orElseThrow(() -> ApiException.notFound("Diese Ankündigung gibt es nicht mehr."));
        news.deleteAnnouncement(id);
        audit.log(admin, "Ankündigung gelöscht", new Target("announcement", id, null), null, before, null);
    }

    /** Mit Nummer 0 entsteht ein neues Pop-up. */
    @PutMapping("/popups/{id}")
    @Requires(Permission.COMMUNICATION_ANNOUNCE)
    @Transactional
    public Popup savePopup(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @Valid @RequestBody PopupRequest body) {
        if (!body.endAt.isAfter(body.startAt)) {
            throw ApiException.badRequest("Das Ende muss nach dem Beginn liegen.");
        }
        String button = blankToNull(body.button);
        String link = blankToNull(body.link);
        if ((button == null) != (link == null)) {
            throw ApiException.badRequest("Ein Knopf braucht eine Aufschrift und einen Link.");
        }
        Popup before = id == 0 ? null : popups.find(id).orElse(null);
        long saved = popups.save(new Popup(id, body.title.trim(), body.text.trim(), body.level, button, link, body.audience, body.allianceId, null,
                body.rankFrom, body.rankTo, body.startAt, body.endAt, 0, 0, body.question, 0, null), body.again);
        Popup after = popups.find(saved).orElseThrow();
        audit.log(admin, before == null ? "Pop-up angelegt" : body.again ? "Pop-up geändert und noch einmal gezeigt" : "Pop-up geändert",
                new Target("popup", saved, after.title()), null, before, after);
        return after;
    }

    /** Auswertung und Antworten zur Frage eines Pop-ups. */
    @GetMapping("/popups/{id}/answers")
    PopupFeedback.Results answers(@PathVariable long id, @RequestParam(defaultValue = "") String q, @RequestParam(required = false) Integer value,
                                  @RequestParam(defaultValue = "false") boolean written, @RequestParam(defaultValue = "0") int page) {
        return feedback.results(id, q, value, written, page);
    }

    @DeleteMapping("/popups/{id}")
    @Requires(Permission.COMMUNICATION_ANNOUNCE)
    @Transactional
    public void deletePopup(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        Popup before = popups.find(id).orElseThrow(() -> ApiException.notFound("Dieses Pop-up gibt es nicht mehr."));
        popups.delete(id);
        audit.log(admin, "Pop-up gelöscht", new Target("popup", id, before.title()), null, before, null);
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text.trim();
    }

    /** Mit Nummer 0 entsteht ein neuer Artikel. */
    @PutMapping("/news/{id}")
    @Requires(Permission.COMMUNICATION_NEWS)
    @Transactional
    public Article saveArticle(@AuthenticationPrincipal SessionUser admin, @PathVariable long id,
                               @Valid @RequestBody ArticleRequest body) {
        Article before = id == 0 ? null : news.article(id).orElse(null);
        long saved = news.saveArticle(id, body.title.trim(), body.text.trim(), users.profile(admin.id()).name(),
                body.published, body.onSite == null || body.onSite, body.pinned);
        Article after = news.article(saved).orElseThrow();
        audit.log(admin, before == null ? "Neuigkeit angelegt" : "Neuigkeit geändert",
                new Target("news", saved, after.title()), null, before, after);
        return after;
    }

    @DeleteMapping("/news/{id}")
    @Requires(Permission.COMMUNICATION_NEWS)
    @Transactional
    public void deleteArticle(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        Article before = news.article(id)
                .orElseThrow(() -> ApiException.notFound("Diesen Artikel gibt es nicht mehr."));
        news.deleteArticle(id);
        audit.log(admin, "Neuigkeit gelöscht", new Target("news", id, before.title()), null, before, null);
    }

    @PostMapping(value = "/news/{id}/image", consumes = {MediaType.IMAGE_PNG_VALUE, MediaType.IMAGE_JPEG_VALUE})
    @Requires(Permission.COMMUNICATION_NEWS)
    @Transactional
    public Article picture(@AuthenticationPrincipal SessionUser admin, @PathVariable long id, @RequestBody byte[] image) {
        Images.Encoded picture = Images.encode(image, 4, 1200, 1200);
        return changePicture(admin, id, new NewsService.Picture(picture.mediaType(), picture.data()));
    }

    @DeleteMapping("/news/{id}/image")
    @Requires(Permission.COMMUNICATION_NEWS)
    @Transactional
    public Article removePicture(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        return changePicture(admin, id, null);
    }

    private Article changePicture(SessionUser admin, long id, NewsService.Picture picture) {
        Article article = news.article(id).orElseThrow(() -> ApiException.notFound("Diesen Artikel gibt es nicht mehr."));
        news.savePicture(id, picture);
        audit.log(admin, picture == null ? "Bild einer Neuigkeit entfernt" : "Bild einer Neuigkeit gesetzt", new Target("news", id, article.title()), null);
        return news.article(id).orElseThrow();
    }

    @GetMapping("/news/{id}/image")
    ResponseEntity<byte[]> picture(@PathVariable long id) {
        NewsService.Picture picture = news.picture(id).orElseThrow(() -> ApiException.notFound("Dieses Bild gibt es nicht mehr."));
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(picture.mediaType())).body(picture.data());
    }

    /** Nachricht ins Postfach, als Massenaktion. */
    @PostMapping("/messages")
    @Requires(Permission.COMMUNICATION_MESSAGES)
    @Transactional
    public Map<String, Integer> message(@AuthenticationPrincipal SessionUser admin,
                                        @Valid @RequestBody MessageRequest body) {
        List<Long> userIds = null;
        if (body.names != null && !body.names.isEmpty()) {
            List<String> names = body.names.stream().map(n -> n.trim().toLowerCase()).distinct().toList();
            Map<String, Long> found = new java.util.HashMap<>();
            db.sql("SELECT lower(name), id FROM users WHERE lower(name) IN (:names)").param("names", names)
                    .query(rs -> {
                        found.put(rs.getString(1), rs.getLong(2));
                    });
            List<String> missing = names.stream().filter(n -> !found.containsKey(n)).toList();
            if (!missing.isEmpty()) {
                throw ApiException.badRequest("Diese Spieler gibt es nicht: " + String.join(", ", missing));
            }
            userIds = found.values().stream().sorted().toList();
        }
        if (body.rankFrom != null || body.rankTo != null) {
            ranks.requireRange(body.rankFrom, body.rankTo);
        }
        var request = new BulkService.Request(BulkService.Action.MESSAGE, body.allianceId, 0, null,
                body.title.trim(), body.text.trim(), body.rankFrom, body.rankTo, userIds, null);
        long id = bulk.create(admin.id(), request);
        audit.log(admin, "Rundnachricht gesendet", new Target("bulk", id, body.title.trim()), request);
        return Map.of("count", bulk.count(request));
    }
}
