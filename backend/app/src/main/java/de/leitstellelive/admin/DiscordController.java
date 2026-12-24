package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.discord.DiscordBot;
import de.leitstellelive.discord.DiscordSettings;
import de.leitstellelive.discord.DiscordTickets;
import de.leitstellelive.users.SessionUser;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Einrichtung des Discord-Bots. Nur für den Owner, der Token wird nie zurückgegeben. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/discord")
@Requires
class DiscordController {

    record State(DiscordBot.State bot, DiscordSettings.Options options, DiscordSettings.Options defaults,
                 List<DiscordTickets.Ticket> tickets) {
    }

    record TokenRequest(String token) {
        @Override
        public String toString() {
            return "TokenRequest[]";
        }
    }

    /**
     * @param reset  vorher alle Kanäle und Rollen löschen
     * @param server der Server, dessen Name in der Sicherheitsabfrage stand
     */
    record SetupRequest(boolean reset, String server) {
    }

    record ServerRequest(String server) {
    }

    private static final Target TARGET = new Target("system", "discord", null);

    private final DiscordBot bot;
    private final DiscordSettings settings;
    private final DiscordTickets tickets;
    private final AuditService audit;
    private final TransactionTemplate tx;

    DiscordController(DiscordBot bot, DiscordSettings settings, DiscordTickets tickets, AuditService audit, TransactionTemplate tx) {
        this.bot = bot;
        this.settings = settings;
        this.tickets = tickets;
        this.audit = audit;
        this.tx = tx;
    }

    @GetMapping
    State state() {
        return new State(bot.state(), settings.options(), settings.defaults(), tickets.open());
    }

    /** Prüft den Token bei Discord, speichert ihn und verbindet den Bot. */
    @PutMapping("/token")
    State token(@AuthenticationPrincipal SessionUser admin, @RequestBody TokenRequest body) {
        DiscordBot.Application app = bot.check(body.token);
        tx.executeWithoutResult(s -> {
            settings.saveToken(body.token);
            audit.log(admin, "Discord-Bot verbunden", TARGET, null, null, Map.of("bot", app.name()));
        });
        bot.restart();
        return state();
    }

    @DeleteMapping
    State off(@AuthenticationPrincipal SessionUser admin) {
        tx.executeWithoutResult(s -> {
            settings.off();
            audit.log(admin, "Discord-Bot abgeschaltet", TARGET, null, null, null);
        });
        bot.restart();
        return state();
    }

    /** Verbindet neu, zum Beispiel nach einer Änderung im Entwicklerportal. */
    @PostMapping("/reconnect")
    State reconnect(@AuthenticationPrincipal SessionUser admin) {
        tx.executeWithoutResult(s -> audit.log(admin, "Discord-Bot neu verbunden", TARGET, null, null, null));
        bot.restart();
        return state();
    }

    @PutMapping("/server")
    State server(@AuthenticationPrincipal SessionUser admin, @RequestBody ServerRequest body) {
        bot.choose(body.server);
        tx.executeWithoutResult(s -> audit.log(admin, "Discord-Server gewählt", TARGET, null, null,
                Map.of("server", body.server)));
        return state();
    }

    @PutMapping("/options")
    State options(@AuthenticationPrincipal SessionUser admin, @RequestBody DiscordSettings.Options body) {
        DiscordSettings.Options before = settings.options();
        tx.executeWithoutResult(s -> {
            settings.saveOptions(body);
            audit.log(admin, "Discord-Einstellungen geändert", TARGET, null, before, body);
        });
        return state();
    }

    @PostMapping("/setup")
    State setup(@AuthenticationPrincipal SessionUser admin, @RequestBody SetupRequest body) {
        bot.setup(body.reset, body.server, server -> tx.executeWithoutResult(s -> audit.log(admin, body.reset
                ? "Leeren und Neuaufbau des Discord-Servers gestartet" : "Einrichten des Discord-Servers gestartet", TARGET, null, null,
                Map.of("server", server.id(), "name", server.name()))));
        return state();
    }
}
