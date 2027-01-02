package de.leitstellelive.discord;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.users.ExternalAuthController;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.net.URI;
import java.time.Duration;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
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
     * @param reward    Credits, die das Verknüpfen diesem Konto noch bringt
     * @param alliance  Link in den Bereich des eigenen Verbunds, leer ohne
     * @param name      Name des verknüpften Discord-Kontos, {@code null} ohne
     * @param awayDays  nach so vielen Tagen ohne Spiel erinnert der Bot, 0 = nie
     * @param away      der Spieler will daran erinnert werden
     * @param restore   ob der Bot ihn zurückholen darf: {@code ALLOWED}, {@code ASK} noch nicht, {@code OFF} danach fragt das Spiel nicht
     */
    record State(boolean available, boolean required, boolean login, String invite, long reward, String alliance, String name, int awayDays, boolean away,
                 String restore) {
    }

    record AwayRequest(boolean on) {
    }

    record LinkCodeRequest(boolean fresh) {
    }

    record Page(String url) {
    }

    private static final String NONCE = "discordNonce";
    private static final Logger LOG = LoggerFactory.getLogger(DiscordAccountController.class);

    private final DiscordBot bot;
    private final DiscordSettings settings;
    private final DiscordLinks links;
    private final RateLimiter limiter;
    private final DiscordGate gate;
    private final DiscordLogin login;
    private final DiscordAway away;
    private final WeeklyCodes codes;
    private final DiscordOffers offers;
    private final ExternalAuthController external;
    private final DiscordRestore restore;

    DiscordAccountController(DiscordBot bot, DiscordSettings settings, DiscordLinks links, RateLimiter limiter,
                             DiscordGate gate, DiscordLogin login, DiscordAway away, WeeklyCodes codes, DiscordOffers offers, ExternalAuthController external,
                             DiscordRestore restore) {
        this.bot = bot;
        this.settings = settings;
        this.links = links;
        this.limiter = limiter;
        this.gate = gate;
        this.login = login;
        this.away = away;
        this.codes = codes;
        this.offers = offers;
        this.external = external;
        this.restore = restore;
    }

    @GetMapping
    State state(@AuthenticationPrincipal SessionUser user) {
        boolean online = bot.online();
        boolean available = online && settings.options().link().on();
        return new State(available, gate.active(), available && login.ready(), online ? settings.invite() : "", links.open(user.id()), bot.allianceUrl(user.id()),
                links.ofUser(user.id()).map(DiscordLinks.Link::discordName).orElse(null), away.days(), away.wanted(user.id()), restore.consent(user.id()));
    }

    /** @param restore stattdessen fragen, ob der Bot den Spieler zurückholen darf */
    record Reminder(boolean ask, boolean restore) {
    }

    /** Ob das Spiel jetzt an das Verknüpfen erinnert. Bis zur nächsten Erinnerung vergehen einige Tage, auf allen Geräten zusammen. */
    @PostMapping("/reminder")
    Reminder remind(@AuthenticationPrincipal SessionUser user) {
        State state = state(user);
        return new Reminder(state.available && !state.required && state.name == null && links.remind(user.id()),
                state.login && state.name != null && restore.ask(user.id()));
    }

    record CodeRequest(String code) {
    }

    /** @param offer was Discord dem Spieler danach noch bringt */
    record Redeemed(long credits, DiscordOffers.Offer offer) {
    }

    /** Löst den Wochencode von Discord ein. */
    @PostMapping("/weekly-code")
    Redeemed redeem(@AuthenticationPrincipal SessionUser user, @RequestBody CodeRequest body) {
        limiter.check("weekly-code:" + user.id(), 15, Duration.ofMinutes(10));
        return new Redeemed(codes.redeem(user.id(), body.code), offers.of(user.id()));
    }

    /** Erinnerung per Direktnachricht nach einer Pause an- oder abschalten. */
    @PutMapping("/away")
    State away(@AuthenticationPrincipal SessionUser user, @RequestBody AwayRequest body) {
        away.choose(user.id(), body.on);
        return state(user);
    }

    /** Code, den der Spieler auf Discord eingibt. Solange einer gilt, bleibt es dabei, außer er will einen neuen. */
    @PostMapping("/code")
    DiscordLinks.Code code(@AuthenticationPrincipal SessionUser user, @RequestBody(required = false) LinkCodeRequest body) {
        limiter.check("discord-code:" + user.id(), 10, Duration.ofMinutes(10));
        return links.code(user.id(), body != null && body.fresh);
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
    ResponseEntity<Void> callback(@AuthenticationPrincipal SessionUser user, HttpServletRequest request, HttpServletResponse response,
                                  @RequestParam(defaultValue = "") String code,
                                  @RequestParam(defaultValue = "") String state) {
        // Anmelden und Verknüpfen teilen sich diese Adresse, damit im Entwicklerportal eine genügt.
        if (external.expects("DISCORD", request, state)) {
            return external.finish("DISCORD", user, request, response, code, state);
        }
        HttpSession session = request.getSession(false);
        // Zum Beispiel, wenn der Spieler das Spiel unter einer anderen Adresse offen hat als der eingetragenen.
        if (user == null || session == null) {
            return back("abgemeldet");
        }
        if (code.isEmpty()) {
            return back("abgebrochen");
        }
        // Ein älterer Versuch aus einem zweiten Tab lässt den neueren gelten.
        if (state.isEmpty() || !state.equals(session.getAttribute(NONCE))) {
            return back("fehler");
        }
        session.removeAttribute(NONCE);
        try {
            return back(finish(user, code));
        } catch (RuntimeException e) {
            // Der Browser zeigt die Antwort als Seite, deshalb geht es auch hier zurück ins Spiel.
            LOG.warn("Verknüpfen über Discord fehlgeschlagen", e);
            return back("fehler");
        }
    }

    private String finish(SessionUser user, String code) {
        if (!state(user).login) {
            return "fehler";
        }
        Optional<DiscordLogin.Account> account = login.account(code);
        if (account.isEmpty()) {
            return "fehler";
        }
        long discordId = account.get().id();
        Optional<DiscordLinks.Link> linked = links.ofUser(user.id());
        if (linked.isPresent()) {
            if (!linked.get().discordId().equals(String.valueOf(discordId))) {
                // Der Browser ist auf Discord mit einem anderen Konto angemeldet. Umhängen soll das die Verknüpfung nicht.
                return "anderes";
            }
            // Schon verknüpft, es geht nur um die Zustimmung.
            restore.allow(discordId, account.get().refresh());
            return account.get().refresh() == null ? "verknuepft" : "erlaubt";
        }
        // Wie beim Code: Verknüpfen kann nur, wer auf dem Server ist.
        if (!bot.isMember(discordId)) {
            return "server";
        }
        long credits = links.link(user.id(), discordId, account.get().name());
        restore.allow(discordId, account.get().refresh());
        bot.linked(discordId);
        return credits > 0 ? "belohnt" : "verknuepft";
    }

    private static ResponseEntity<Void> back(String result) {
        return ResponseEntity.status(HttpStatus.FOUND).location(URI.create("/?discord=" + result)).build();
    }

    /** Der Bot darf diesen Spieler nicht mehr zurückholen. Die Verknüpfung bleibt. */
    @DeleteMapping("/restore")
    State withdraw(@AuthenticationPrincipal SessionUser user) {
        restore.withdraw(user.id());
        return state(user);
    }

    @DeleteMapping
    State unlink(@AuthenticationPrincipal SessionUser user) {
        restore.withdraw(user.id());
        if (links.unlink(user.id())) {
            bot.unlinked();
        }
        return state(user);
    }
}
