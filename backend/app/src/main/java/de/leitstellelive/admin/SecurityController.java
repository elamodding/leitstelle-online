package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.users.IpBlocks;
import de.leitstellelive.users.LoginLog;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.users.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Auffälligkeiten, Adressen, Anmeldungen und Sperrliste. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/security")
@Requires(Permission.SECURITY)
public class SecurityController {

    /** @param untilAt {@code null} = dauerhaft */
    record BlockRequest(@NotBlank(message = "Die Adresse fehlt.")
                        @Size(max = 50, message = "Die Adresse ist zu lang.") String network,
                        @NotBlank(message = "Bitte gib einen Grund an.")
                        @Size(max = 200, message = "Der Grund darf höchstens 200 Zeichen haben.") String reason,
                        Instant untilAt) {
    }

    private final SecurityService security;
    private final IpBlocks blocks;
    private final UserService users;
    private final AuditService audit;

    SecurityController(SecurityService security, IpBlocks blocks, UserService users, AuditService audit) {
        this.security = security;
        this.blocks = blocks;
        this.users = users;
        this.audit = audit;
    }

    @GetMapping("/suspicions")
    List<SecurityService.Suspicion> suspicions() {
        return security.suspicions();
    }

    @GetMapping("/addresses")
    List<SecurityService.Address> addresses() {
        return security.addresses();
    }

    @GetMapping("/logins")
    List<SecurityService.Login> logins(@RequestParam(defaultValue = "") String q,
                                       @RequestParam(required = false) LoginLog.Kind kind,
                                       @RequestParam(defaultValue = "9223372036854775807") long before) {
        return security.logins(q, kind, before);
    }

    @GetMapping("/blocks")
    List<IpBlocks.Block> blocks() {
        return blocks.all();
    }

    @PostMapping("/blocks")
    @Requires(Permission.SECURITY_BLOCK)
    @Transactional
    public List<IpBlocks.Block> block(@AuthenticationPrincipal SessionUser admin,
                                      @Valid @RequestBody BlockRequest body, HttpServletRequest request) {
        if (body.untilAt != null && !body.untilAt.isAfter(Instant.now())) {
            throw ApiException.badRequest("Das Ende muss in der Zukunft liegen.");
        }
        String network = body.network.trim().toLowerCase();
        blocks.add(network, body.reason.trim(), body.untilAt, users.profile(admin.id()).name(),
                request.getRemoteAddr());
        audit.log(admin, "IP-Adresse gesperrt", new Target("ip", network, null), body.reason.trim(), null, body);
        return blocks.all();
    }

    @DeleteMapping("/blocks/{id}")
    @Requires(Permission.SECURITY_BLOCK)
    @Transactional
    public List<IpBlocks.Block> unblock(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        audit.log(admin, "IP-Sperre aufgehoben", new Target("ip", blocks.remove(id), null), null);
        return blocks.all();
    }
}
