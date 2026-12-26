package de.leitstellelive.social;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.users.SignIn;
import de.leitstellelive.users.UserService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Temporäre Sitzungen der Social-Media-Accounts. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/social")
class SocialController {

    record OpenRequest(long userId) {
    }

    private final SocialAccounts social;
    private final SignIn signIn;
    private final UserService users;
    private final RateLimiter limiter;

    SocialController(SocialAccounts social, SignIn signIn, UserService users, RateLimiter limiter) {
        this.social = social;
        this.signIn = signIn;
        this.users = users;
        this.limiter = limiter;
    }

    @GetMapping("/accounts")
    List<SocialAccounts.Source> accounts(@AuthenticationPrincipal SessionUser user, @RequestParam(defaultValue = "") String q) {
        return social.sources(owner(user), q);
    }

    @PostMapping("/session")
    UserService.Profile open(@AuthenticationPrincipal SessionUser user, @RequestBody OpenRequest body, HttpServletRequest request,
                             HttpServletResponse response) {
        // Jeder Beginn schickt dem anderen Account eine Nachricht.
        limiter.check("social:" + owner(user), 20, Duration.ofHours(1));
        SessionUser copy = social.open(owner(user), body.userId);
        signIn.start(copy, request, response);
        return users.profile(copy.id());
    }

    /** Löscht die Kopie, danach geht es im eigenen Account weiter. */
    @DeleteMapping("/session")
    UserService.Profile close(@AuthenticationPrincipal SessionUser user, HttpServletRequest request, HttpServletResponse response) {
        if (user.owner() == null) {
            throw ApiException.conflict("Hier läuft keine temporäre Sitzung.");
        }
        UserService.Login login = users.login(user.owner());
        social.close(user.owner());
        signIn.start(new SessionUser(login.id(), login.role(), user.version()), request, response);
        return users.profile(login.id());
    }

    private static long owner(SessionUser user) {
        return user.owner() == null ? user.id() : user.owner();
    }
}
