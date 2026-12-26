package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.mail.MailSettings.Config;
import de.leitstellelive.mail.MailSettings.Security;
import de.leitstellelive.mail.MailSettings;
import de.leitstellelive.mail.Mailer;
import de.leitstellelive.users.PasswordReset;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Einrichtung des Mailversands. Nur für den Owner, das Passwort wird nie zurückgegeben. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/mail")
@Requires
class MailController {

    /** @param channels Wege, auf denen Spieler zurzeit einen Code für ein neues Passwort bekommen */
    record State(boolean active, String host, int port, Security security, String username, boolean hasPassword, String sender,
                 List<String> channels) {
    }

    /** @param password leer, um das gespeicherte zu behalten */
    record SaveRequest(@NotNull(message = "Die Adresse des Mailservers fehlt.") String host, int port,
                       @NotNull(message = "Die Verschlüsselung fehlt.") Security security, String username, String password,
                       @NotNull(message = "Die Absenderadresse fehlt.") String sender) {
        @Override
        public String toString() {
            return "SaveRequest[" + host + ", " + sender + "]";
        }
    }

    /** @param christmas Gestaltung der Probe, leer für die, die heute gilt */
    record TestRequest(String to, Boolean christmas) {
    }

    private final MailSettings settings;
    private final Mailer mailer;
    private final PasswordReset resets;
    private final AuditService audit;

    MailController(MailSettings settings, Mailer mailer, PasswordReset resets, AuditService audit) {
        this.settings = settings;
        this.mailer = mailer;
        this.resets = resets;
        this.audit = audit;
    }

    @GetMapping
    State state() {
        return settings.current().map(c -> new State(true, c.host(), c.port(), c.security(), c.username(), !c.password().isEmpty(),
                c.sender(), resets.channels())).orElseGet(() -> new State(false, "", 587, Security.STARTTLS, "", false, "", resets.channels()));
    }

    @PutMapping
    @Transactional
    public State save(@AuthenticationPrincipal SessionUser admin, @Valid @RequestBody SaveRequest body) {
        Optional<Config> before = settings.current();
        String host = body.host.strip();
        String username = body.username == null ? "" : body.username.strip();
        String password = body.password == null ? "" : body.password;
        if (password.isEmpty() && !username.isEmpty()) {
            // Das gespeicherte Passwort geht nur an den Server, für den es eingegeben wurde.
            password = before.filter(c -> c.host().equals(host) && c.username().equals(username) && !c.password().isEmpty())
                    .map(Config::password).orElseThrow(() -> ApiException.badRequest("Bitte gib das Passwort für den Mailserver ein."));
        }
        settings.save(new Config(host, body.port, body.security, username, username.isEmpty() ? "" : password, body.sender.strip()));
        audit.log(admin, "Mailversand eingerichtet", new Target("system", "mail", host), null, visible(before), visible(settings.current()));
        return state();
    }

    @DeleteMapping
    @Transactional
    public State off(@AuthenticationPrincipal SessionUser admin) {
        Optional<Config> before = settings.current();
        settings.off();
        audit.log(admin, "Mailversand abgeschaltet", new Target("system", "mail", null), null, visible(before), null);
        return state();
    }

    @PostMapping("/test")
    void test(@RequestBody TestRequest body) {
        mailer.test(body.to, body.christmas);
    }

    /** Für das Protokoll, ohne Passwort. */
    private static Object visible(Optional<Config> config) {
        return config.map(c -> java.util.Map.of("host", c.host(), "port", c.port(), "security", c.security(), "username", c.username(),
                "sender", c.sender())).orElse(null);
    }
}
