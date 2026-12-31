package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.newsletter.NewsletterSender;
import de.leitstellelive.newsletter.NewsletterService;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.users.UserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Newsletter: Abonnenten, Verlauf, eigene Newsletter und die Angaben zum Betreiber. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/communication/newsletter")
@Requires(Permission.COMMUNICATION)
public class NewsletterAdminController {

    /** @param problem warum der Versand gerade stockt, sonst {@code null} */
    record State(NewsletterService.Overview overview, String problem) {
    }

    record IssueRequest(@NotBlank(message = "Der Betreff fehlt.")
                        @Size(max = 120, message = "Der Betreff ist zu lang.") String subject,
                        @NotBlank(message = "Der Text fehlt.")
                        @Size(max = 20_000, message = "Der Text ist zu lang.") String text) {
    }

    record ImprintRequest(@NotNull(message = "Die Angaben fehlen.")
                          @Size(max = 1000, message = "Die Angaben sind zu lang.") String imprint) {
    }

    private final NewsletterService newsletter;
    private final NewsletterSender sender;
    private final UserService users;
    private final AuditService audit;

    NewsletterAdminController(NewsletterService newsletter, NewsletterSender sender, UserService users, AuditService audit) {
        this.newsletter = newsletter;
        this.sender = sender;
        this.users = users;
        this.audit = audit;
    }

    @GetMapping
    State state() {
        return new State(newsletter.overview(), sender.problem());
    }

    /** Probe an die eigene, bestätigte Adresse. */
    @PostMapping("/test")
    @Requires(Permission.COMMUNICATION_NEWSLETTER)
    void test(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody IssueRequest body) {
        sender.test(admin.id(), body.subject.trim(), body.text.trim());
    }

    @PostMapping
    @Requires(Permission.COMMUNICATION_NEWSLETTER)
    @Transactional
    public Map<String, Integer> send(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody IssueRequest body) {
        int count = newsletter.write(body.subject.trim(), body.text.trim(), users.profile(admin.id()).name());
        audit.log(admin, "Newsletter verschickt", new Target("newsletter", null, body.subject.trim()), body);
        return Map.of("count", count);
    }

    /** Wer ihn noch nicht hat, bekommt ihn nicht mehr. */
    @PostMapping("/{id}/stop")
    @Requires(Permission.COMMUNICATION_NEWSLETTER)
    @Transactional
    public void stop(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        NewsletterService.Issue issue = newsletter.stop(id);
        audit.log(admin, "Newsletter angehalten", new Target("newsletter", id, issue.subject()), Map.of("open", issue.open()));
    }

    @PutMapping("/imprint")
    @Requires(Permission.COMMUNICATION_NEWSLETTER)
    @Transactional
    public void imprint(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody ImprintRequest body) {
        String before = newsletter.overview().imprint();
        newsletter.saveImprint(body.imprint.trim());
        audit.log(admin, "Angaben im Newsletter geändert", new Target("newsletter", null, null), null,
                Map.of("imprint", before), Map.of("imprint", body.imprint.trim()));
    }
}
