package de.leitstellelive.discord;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.net.URI;
import java.time.Duration;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Verknüpfung des eigenen Spielkontos mit Discord. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/discord")
class DiscordAccountController {

    /**
     * @param available der Bot läuft und das Verknüpfen ist erlaubt
     * @param required  ohne Verknüpfung geht es zurzeit nicht ins Spiel
     * @param login     geht auch mit einem Klick über Discord
     * @param invite    Link zum Server, leer ohne
     * @param name      Name des verknüpften Discord-Kontos, {@code null} ohne
     */
    record State(boolean available, boolean required, boolean login, String invite, String name) {
    }

    record Page(String url) {
    }

    private static final String NONCE = "discordNonce";

    private final DiscordBot bot;
    private final DiscordSettings settings;
    private final DiscordLinks links;
    private final RateLimiter limiter;
    private final DiscordGate gate;
    private final DiscordLogin login;

    DiscordAccountController(DiscordBot bot, DiscordSettings settings, DiscordLinks links, RateLimiter limiter,
                             DiscordGate gate, DiscordLogin login) {
        this.bot = bot;
        this.settings = settings;
        this.links = links;
        this.limiter = limiter;
        this.gate = gate;
        this.login = login;
    }

    @GetMapping
    State state(@AuthenticationPrincipal SessionUser user) {
        boolean online = bot.online();
        boolean available = online && settings.options().link().on();
        return new State(available, gate.active(), available && login.ready(), online ? settings.invite() : "",
                links.ofUser(user.id()).map(DiscordLinks.Link::discordName).orElse(null));
    }

    /** Neuer Code, den der Spieler auf Discord eingibt. */
    @PostMapping("/code")
    DiscordLinks.Code code(@AuthenticationPrincipal SessionUser user) {
        limiter.check("discord-code:" + user.id(), 10, Duration.ofMinutes(10));
        return links.code(user.id());
    }

    /** Beginnt das Verknüpfen über Discord. Antwort: die Seite, auf der der Spieler zustimmt. */
    @PostMapping("/login")
    Page login(@AuthenticationPrincipal SessionUser user, HttpSession session) {
        limiter.check("discord-login:" + user.id(), 10, Duration.ofMinutes(10));
        if (!state(user).login) {
            throw ApiException.conflict("Das geht gerade nicht. Nimm den Weg mit dem Code.");
        }
        String nonce = login.nonce();
        session.setAttribute(NONCE, nonce);
        return new Page(login.page(nonce));
    }

    /** Hierher schickt Discord den Browser zurück. Der Zufallswert zeigt, dass der Spieler selbst begonnen hat. */
    @GetMapping("/callback")
    ResponseEntity<Void> callback(@AuthenticationPrincipal SessionUser user, HttpServletRequest request, @RequestParam(defaultValue = "") String code,
                                  @RequestParam(defaultValue = "") String state) {
        HttpSession session = request.getSession(false);
        // Zum Beispiel, wenn der Spieler das Spiel unter einer anderen Adresse offen hat als der eingetragenen.
        if (user == null || session == null) {
            return back("abgemeldet");
        }
        Object nonce = session.getAttribute(NONCE);
        session.removeAttribute(NONCE);
        if (code.isEmpty()) {
            return back("abgebrochen");
        }
        if (nonce == null || !nonce.equals(state) || !state(user).login) {
            return back("fehler");
        }
        Optional<DiscordLogin.Account> account = login.account(code);
        account.ifPresent(a -> {
            links.link(user.id(), a.id(), a.name());
            bot.linked(a.id());
        });
        return back(account.isPresent() ? "verknuepft" : "fehler");
    }

    private static ResponseEntity<Void> back(String result) {
        return ResponseEntity.status(HttpStatus.FOUND).location(URI.create("/?discord=" + result)).build();
    }

    @DeleteMapping
    State unlink(@AuthenticationPrincipal SessionUser user) {
        if (links.unlink(user.id())) {
            bot.unlinked();
        }
        return state(user);
    }
}
