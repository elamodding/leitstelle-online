package de.leitstellelive.discord;

import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import java.time.Duration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Verknüpfung des eigenen Spielkontos mit Discord. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/discord")
class DiscordAccountController {

    /**
     * @param available der Bot läuft und das Verknüpfen ist erlaubt
     * @param required  ohne Verknüpfung geht es zurzeit nicht ins Spiel
     * @param invite    Link zum Server, leer ohne
     * @param name      Name des verknüpften Discord-Kontos, {@code null} ohne
     */
    record State(boolean available, boolean required, String invite, String name) {
    }

    private final DiscordBot bot;
    private final DiscordSettings settings;
    private final DiscordLinks links;
    private final RateLimiter limiter;
    private final DiscordGate gate;

    DiscordAccountController(DiscordBot bot, DiscordSettings settings, DiscordLinks links, RateLimiter limiter,
                             DiscordGate gate) {
        this.bot = bot;
        this.settings = settings;
        this.links = links;
        this.limiter = limiter;
        this.gate = gate;
    }

    @GetMapping
    State state(@AuthenticationPrincipal SessionUser user) {
        boolean online = bot.online();
        return new State(online && settings.options().link().on(), gate.active(), online ? settings.invite() : "",
                links.ofUser(user.id()).map(DiscordLinks.Link::discordName).orElse(null));
    }

    /** Neuer Code, den der Spieler auf Discord eingibt. */
    @PostMapping("/code")
    DiscordLinks.Code code(@AuthenticationPrincipal SessionUser user) {
        limiter.check("discord-code:" + user.id(), 10, Duration.ofMinutes(10));
        return links.code(user.id());
    }

    @DeleteMapping
    State unlink(@AuthenticationPrincipal SessionUser user) {
        if (links.unlink(user.id())) {
            bot.unlinked();
        }
        return state(user);
    }
}
