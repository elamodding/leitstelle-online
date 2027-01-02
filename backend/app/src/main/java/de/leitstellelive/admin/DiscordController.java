package de.leitstellelive.admin;

import de.leitstellelive.discord.DiscordGate;
import de.leitstellelive.discord.DiscordInstagram;
import de.leitstellelive.discord.DiscordGiveaways;
import org.springframework.web.bind.annotation.PathVariable;
import de.leitstellelive.discord.DiscordQuestions;
import de.leitstellelive.discord.DiscordGrants;
import de.leitstellelive.discord.DiscordRights;
import de.leitstellelive.discord.DiscordModeration;
import de.leitstellelive.discord.DiscordLinks;
import de.leitstellelive.discord.DiscordLogin;
import de.leitstellelive.core.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.discord.DiscordAway;
import de.leitstellelive.discord.DiscordArt;
import de.leitstellelive.discord.DiscordBot;
import de.leitstellelive.discord.DiscordRestore;
import de.leitstellelive.discord.DiscordSettings;
import de.leitstellelive.discord.DiscordTickets;
import de.leitstellelive.discord.WeeklyCodes;
import de.leitstellelive.users.SessionUser;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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

    /** @param rights vergebbare Rechte mit ihren deutschen Namen
     *  @param grants Namen der Rollen für einzelne Rechte */
    record State(DiscordBot.State bot, DiscordLogin.State login, DiscordSettings.Options options, DiscordSettings.Options defaults,
                 List<DiscordTickets.Ticket> tickets, List<DiscordRights.Right> rights, List<String> grants) {
    }

    record TrialRequest(String question) {
    }

    record TokenRequest(String token) {
        @Override
        public String toString() {
            return "TokenRequest[]";
        }
    }

    record SecretRequest(String secret) {
        @Override
        public String toString() {
            return "SecretRequest[]";
        }
    }

    /**
     * @param mode   {@code EXTEND}, {@code STYLE} oder {@code RESET}, das löscht vorher alle Kanäle und Rollen
     * @param server der Server, dessen Name in der Sicherheitsabfrage stand
     */
    record SetupRequest(String mode, String server) {
    }

    /** @param ping Rolle, die eine Benachrichtigung bekommt, {@code null} für niemanden */
    record PostRequest(String channel, String title, String text, String ping) {
    }

    record LinkRequest(String link) {
    }

    record IdRequest(String id) {
    }

    record ServerRequest(String server) {
    }

    private static final Map<String, String> SETUPS = Map.of("RESET", "Leeren und Neuaufbau des Discord-Servers gestartet",
            "EXTEND", "Einrichten des Discord-Servers gestartet", "STYLE", "Gestaltung und Rechte des Discord-Servers neu gesetzt");
    private static final Target TARGET = new Target("system", "discord", null);

    private final DiscordBot bot;
    private final DiscordArt art;
    private final DiscordSettings settings;
    private final DiscordTickets tickets;
    private final DiscordLinks links;
    private final DiscordModeration moderation;
    private final DiscordGate gate;
    private final DiscordLogin login;
    private final DiscordGiveaways giveaways;
    private final DiscordQuestions questions;
    private final DiscordInstagram instagram;
    private final DiscordAway away;
    private final DiscordRestore restore;
    private final AuditService audit;
    private final TransactionTemplate tx;

    DiscordController(DiscordBot bot, DiscordArt art, DiscordSettings settings, DiscordTickets tickets, DiscordLinks links,
                      DiscordModeration moderation, DiscordGate gate, DiscordLogin login, DiscordGiveaways giveaways, DiscordQuestions questions, DiscordInstagram instagram, DiscordAway away, DiscordRestore restore, AuditService audit, TransactionTemplate tx) {
        this.bot = bot;
        this.art = art;
        this.settings = settings;
        this.tickets = tickets;
        this.links = links;
        this.moderation = moderation;
        this.gate = gate;
        this.login = login;
        this.giveaways = giveaways;
        this.questions = questions;
        this.instagram = instagram;
        this.away = away;
        this.restore = restore;
        this.audit = audit;
        this.tx = tx;
    }

    @GetMapping
    State state() {
        return new State(bot.state(), login.state(), settings.options(), settings.defaults(), tickets.open(), DiscordRights.all(), DiscordGrants.names());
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

    /** Client-Secret für das Verknüpfen über Discord, leer schaltet es ab. */
    @PutMapping("/secret")
    State secret(@AuthenticationPrincipal SessionUser admin, @RequestBody SecretRequest body) {
        tx.executeWithoutResult(s -> {
            settings.saveSecret(body.secret);
            audit.log(admin, settings.hasSecret() ? "Verknüpfen über Discord eingerichtet" : "Verknüpfen über Discord abgeschaltet",
                    TARGET, null, null, null);
        });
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
    State options(@AuthenticationPrincipal SessionUser admin, @RequestBody JsonNode body) {
        DiscordSettings.Options options = settings.read(body);
        DiscordSettings.Options before = settings.options();
        tx.executeWithoutResult(s -> {
            settings.saveOptions(options);
            audit.log(admin, "Discord-Einstellungen geändert", TARGET, null, before, options);
        });
        gate.refresh();
        bot.optionsChanged(before);
        return state();
    }

    @PostMapping("/setup")
    State setup(@AuthenticationPrincipal SessionUser admin, @RequestBody SetupRequest body) {
        String action = body.mode == null ? null : SETUPS.get(body.mode);
        if (action == null) {
            throw ApiException.badRequest("Diese Art der Einrichtung gibt es nicht.");
        }
        bot.setup(body.mode, body.server, server -> tx.executeWithoutResult(s -> audit.log(admin, action, TARGET, null, null,
                Map.of("server", server.id(), "name", server.name()))));
        return state();
    }

    /** Überblick über Mitglieder, Verknüpfungen und Moderation. */
    @GetMapping("/portal")
    DiscordBot.Portal portal() {
        return bot.portal();
    }

    /** Nachricht im Aussehen des Bots. */
    @PostMapping("/posts")
    void post(@AuthenticationPrincipal SessionUser admin, @RequestBody PostRequest body) {
        bot.write(body.channel, body.title, body.text, body.ping);
        tx.executeWithoutResult(s -> audit.log(admin, "Nachricht auf Discord geschrieben", TARGET, null, null,
                Map.of("channel", body.channel, "title", body.title)));
    }

    @GetMapping("/tiktok")
    DiscordBot.TikTokState tiktok() {
        return bot.tiktokState();
    }

    @PostMapping("/tiktok/check")
    DiscordBot.TikTokState tiktokCheck(@AuthenticationPrincipal SessionUser admin) {
        tx.executeWithoutResult(s -> audit.log(admin, "Nach neuen TikToks gesehen", TARGET, null, null, null));
        return bot.tiktokCheck();
    }

    @PostMapping("/tiktok/posts")
    DiscordBot.TikTokState tiktokPost(@AuthenticationPrincipal SessionUser admin, @RequestBody LinkRequest body) {
        DiscordBot.TikTokState state = bot.tiktokPost(body.link);
        tx.executeWithoutResult(s -> audit.log(admin, "TikTok auf Discord gemeldet", TARGET, null, null, Map.of("link", body.link)));
        return state;
    }

    @GetMapping("/instagram")
    DiscordInstagram.State instagram() {
        return bot.instagramState();
    }

    /** Prüft den Zugangsschlüssel bei Instagram und speichert ihn. */
    @PutMapping("/instagram/token")
    DiscordInstagram.State instagramToken(@AuthenticationPrincipal SessionUser admin, @RequestBody TokenRequest body) {
        String token = DiscordInstagram.clean(body.token);
        DiscordInstagram.Account account = instagram.check(token);
        tx.executeWithoutResult(s -> {
            instagram.save(token, account);
            audit.log(admin, "Instagram verbunden", TARGET, null, null, Map.of("account", account.name()));
        });
        instagram.reset();
        return bot.instagramState();
    }

    @DeleteMapping("/instagram/token")
    DiscordInstagram.State instagramOff(@AuthenticationPrincipal SessionUser admin) {
        tx.executeWithoutResult(s -> {
            instagram.off();
            audit.log(admin, "Instagram getrennt", TARGET, null, null, null);
        });
        instagram.reset();
        return bot.instagramState();
    }

    @PostMapping("/instagram/check")
    DiscordInstagram.State instagramCheck(@AuthenticationPrincipal SessionUser admin) {
        tx.executeWithoutResult(s -> audit.log(admin, "Nach neuen Instagram-Beiträgen gesehen", TARGET, null, null, null));
        return bot.instagramCheck();
    }

    @PostMapping("/instagram/posts")
    DiscordInstagram.State instagramPost(@AuthenticationPrincipal SessionUser admin, @RequestBody IdRequest body) {
        DiscordInstagram.State state = bot.instagramPost(body.id);
        tx.executeWithoutResult(s -> audit.log(admin, "Instagram-Beitrag auf Discord gemeldet", TARGET, null, null, Map.of("id", body.id)));
        return state;
    }

    /** Wie weit der Bot mit Emojis, Stickern und Serverprofil ist. */
    @GetMapping("/art")
    DiscordArt.State art() {
        return bot.art();
    }

    /** Alle Emojis des Bots, ob sie auf dem Server sind und was sie ersetzen. */
    @GetMapping("/art/emojis")
    List<DiscordArt.Emoji> emojis() {
        return bot.emojis();
    }

    @GetMapping("/art/emojis/{file}")
    ResponseEntity<byte[]> emoji(@PathVariable String file) {
        byte[] picture = art.picture(file).orElseThrow(() -> ApiException.notFound("Dieses Emoji gibt es nicht."));
        return ResponseEntity.ok().contentType(file.endsWith(".gif") ? MediaType.IMAGE_GIF : MediaType.IMAGE_PNG)
                .cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePrivate()).body(picture);
    }

    /** Lädt alles Fehlende hoch, auch was jemand auf dem Server gelöscht hat. */
    @PostMapping("/art")
    DiscordArt.State paint(@AuthenticationPrincipal SessionUser admin) {
        bot.repaint();
        tx.executeWithoutResult(s -> audit.log(admin, "Emojis und Sticker auf Discord hochgeladen", TARGET, null, null, null));
        return bot.art();
    }

    /** Mitglieder nach einem Angriff zurückholen: wer zugestimmt hat und wie der letzte Lauf ausging. */
    @GetMapping("/restore")
    DiscordRestore.State restore() {
        return restore.state();
    }

    /** Holt alle, die zugestimmt haben, auf den gewählten Server. {@code server} ist sein Name aus der Sicherheitsabfrage. */
    @PostMapping("/restore")
    DiscordRestore.State startRestore(@AuthenticationPrincipal SessionUser admin, @RequestBody ServerRequest body) {
        restore.start(body.server, name -> audit.log(admin, "Mitglieder auf den Discord-Server zurückgeholt", TARGET, null, null, Map.of("server", name)));
        return restore.state();
    }

    @DeleteMapping("/restore")
    DiscordRestore.State cancelRestore(@AuthenticationPrincipal SessionUser admin) {
        tx.executeWithoutResult(s -> {
            restore.cancel();
            audit.log(admin, "Zurückholen auf den Discord-Server angehalten", TARGET, null, null, null);
        });
        return restore.state();
    }

    /** Was die Erinnerungen nach einer Pause bewirken. */
    @GetMapping("/away")
    DiscordAway.State away() {
        return away.state();
    }

    /** Schickt eine Erinnerung zur Probe an das eigene Discord-Konto. */
    @PostMapping("/away/test")
    void awayTest(@AuthenticationPrincipal SessionUser admin) {
        bot.awayTest(admin.id());
        tx.executeWithoutResult(s -> audit.log(admin, "Erinnerung auf Discord ausprobiert", TARGET, null, null, null));
    }

    /** Die letzten Wochencodes und wie oft sie eingelöst wurden. */
    @GetMapping("/codes")
    WeeklyCodes.State codes() {
        return bot.codes();
    }

    /** Stellt sofort einen neuen Wochencode auf Discord, der bisherige gilt dann nicht mehr. */
    @PostMapping("/codes")
    WeeklyCodes.State newCode(@AuthenticationPrincipal SessionUser admin) {
        WeeklyCodes.State now = bot.newCode();
        tx.executeWithoutResult(s -> audit.log(admin, "Neuen Wochencode auf Discord gestellt", TARGET, null, null, now.codes().get(0)));
        return now;
    }

    /** Laufende und vergangene Gewinnspiele. */
    @GetMapping("/giveaways")
    List<DiscordGiveaways.Giveaway> giveaways() {
        return giveaways.list();
    }

    @PostMapping("/giveaways")
    List<DiscordGiveaways.Giveaway> giveaway(@AuthenticationPrincipal SessionUser admin, @RequestBody DiscordGiveaways.Draft body) {
        DiscordGiveaways.Giveaway started = bot.giveaway(body, admin.id());
        tx.executeWithoutResult(s -> audit.log(admin, "Gewinnspiel auf Discord gestartet", TARGET, null, null, started));
        return giveaways.list();
    }

    /** Sagt ein laufendes Gewinnspiel ab, dann gewinnt niemand. */
    @DeleteMapping("/giveaways/{id}")
    List<DiscordGiveaways.Giveaway> cancelGiveaway(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        DiscordGiveaways.Giveaway ended = bot.cancelGiveaway(id);
        tx.executeWithoutResult(s -> audit.log(admin, "Gewinnspiel auf Discord abgesagt", TARGET, null, Map.of("title", ended.title()), null));
        return giveaways.list();
    }

    /** Was Mitglieder die KI gefragt haben, neueste zuerst. */
    @GetMapping("/questions")
    List<DiscordQuestions.Entry> questions() {
        return questions.list();
    }

    /** Probiert eine Frage aus, ohne dass sie auf Discord erscheint. */
    @PostMapping("/questions/trial")
    DiscordQuestions.Trial trial(@RequestBody TrialRequest body) {
        return questions.trial(body.question());
    }

    @DeleteMapping("/questions/{id}")
    List<DiscordQuestions.Entry> deleteQuestion(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        tx.executeWithoutResult(s -> {
            questions.delete(id);
            audit.log(admin, "Frage an die KI gelöscht", TARGET, null, Map.of("id", id), null);
        });
        return questions.list();
    }

    @DeleteMapping("/links/{userId}")
    DiscordBot.Portal unlink(@AuthenticationPrincipal SessionUser admin, @PathVariable long userId) {
        DiscordLinks.Link link = links.ofUser(userId).orElseThrow(() -> ApiException.notFound("Dieses Konto ist nicht verknüpft."));
        tx.executeWithoutResult(s -> {
            links.unlink(userId);
            audit.log(admin, "Discord-Verknüpfung gelöst", new Target("player", userId, link.player()), null,
                    Map.of("discord", link.discordName()), null);
        });
        bot.unlinked();
        return bot.portal();
    }

    @DeleteMapping("/incidents/{id}")
    DiscordBot.Portal incident(@AuthenticationPrincipal SessionUser admin, @PathVariable long id) {
        tx.executeWithoutResult(s -> audit.log(admin, "Eintrag der Discord-Moderation gelöscht", TARGET, null, moderation.remove(id), null));
        return bot.portal();
    }
}
