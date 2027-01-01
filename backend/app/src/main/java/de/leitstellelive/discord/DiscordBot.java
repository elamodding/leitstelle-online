package de.leitstellelive.discord;

import de.leitstellelive.core.GameEvents.AllianceBuildingChanged;
import de.leitstellelive.core.GameEvents.AllianceChanged;
import de.leitstellelive.core.GameEvents.BoardChanged;
import de.leitstellelive.core.GameEvents.AllianceMembersRemoved;
import de.leitstellelive.core.GameEvents.AllianceRequestsChanged;
import de.leitstellelive.core.GameEvents.ChatMessageChanged;
import de.leitstellelive.core.GameEvents.ForumChanged;
import de.leitstellelive.core.GameEvents.MembershipChanged;
import de.leitstellelive.core.GameEvents.MissionFinished;
import de.leitstellelive.core.GameEvents.MissionShared;
import de.leitstellelive.core.GameEvents.MissionWithdrawn;
import de.leitstellelive.core.GameEvents.SchoolsChanged;
import de.leitstellelive.core.GameEvents.TreasuryChanged;
import de.leitstellelive.team.TeamApplications;
import net.dv8tion.jda.api.events.message.MessageDeleteEvent;
import net.dv8tion.jda.api.events.message.MessageBulkDeleteEvent;
import java.util.concurrent.ConcurrentHashMap;
import de.leitstellelive.core.GameEvents.ApplicationReceived;
import de.leitstellelive.core.GameEvents.ModerationWaiting;
import de.leitstellelive.forum.ForumClosing;
import de.leitstellelive.moderation.ModerationNews;
import de.leitstellelive.core.GameEvents.WorldChanged;
import java.util.ArrayList;
import java.util.Arrays;
import java.time.DayOfWeek;
import java.time.ZonedDateTime;
import java.time.temporal.IsoFields;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;
import net.dv8tion.jda.api.events.guild.member.GuildMemberUpdateEvent;
import net.dv8tion.jda.api.events.guild.voice.GuildVoiceUpdateEvent;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import net.dv8tion.jda.api.utils.messages.MessagePollBuilder;
import java.util.Collections;
import java.util.Locale;
import de.leitstellelive.core.Sql;
import java.text.NumberFormat;
import org.springframework.jdbc.core.RowMapper;
import de.leitstellelive.alliances.AllianceAds;
import org.springframework.transaction.event.TransactionalEventListener;
import net.dv8tion.jda.api.utils.MarkdownSanitizer;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.exceptions.InsufficientPermissionException;
import de.leitstellelive.discord.DiscordSettings.TikTok;
import de.leitstellelive.discord.TikTokFeed.Video;
import net.dv8tion.jda.api.modals.Modal;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.interactions.commands.Command;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.DefaultMemberPermissions;
import net.dv8tion.jda.api.events.message.MessageUpdateEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.events.guild.member.GuildMemberRemoveEvent;
import net.dv8tion.jda.api.events.guild.member.GuildMemberJoinEvent;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.Activity;
import java.util.regex.Pattern;
import java.util.regex.Matcher;
import java.util.Map;
import java.util.EnumSet;
import java.util.HashMap;
import de.leitstellelive.support.TicketService;
import de.leitstellelive.discord.DiscordSettings.Join;
import de.leitstellelive.core.GameEvents.TicketChanged;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.UserRegistered;
import de.leitstellelive.discord.DiscordSettings.Config;
import de.leitstellelive.discord.DiscordSettings.Options;
import de.leitstellelive.discord.DiscordSettings.Topic;
import de.leitstellelive.milestones.MilestoneService;
import de.leitstellelive.press.PressReader;
import de.leitstellelive.realtime.Presence;
import de.leitstellelive.rewards.RewardService;
import de.leitstellelive.system.Changelog;
import de.leitstellelive.system.ReleaseCheck;
import jakarta.annotation.PreDestroy;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.Channel;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.concrete.ForumChannel;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel;
import net.dv8tion.jda.api.entities.channel.middleman.StandardGuildMessageChannel;
import net.dv8tion.jda.api.events.GenericEvent;
import net.dv8tion.jda.api.events.channel.ChannelDeleteEvent;
import net.dv8tion.jda.api.events.channel.forum.GenericForumTagEvent;
import net.dv8tion.jda.api.events.channel.update.ChannelUpdateAppliedTagsEvent;
import net.dv8tion.jda.api.events.channel.update.ChannelUpdateArchivedEvent;
import net.dv8tion.jda.api.events.channel.update.ChannelUpdateFlagsEvent;
import net.dv8tion.jda.api.events.channel.update.ChannelUpdateLockedEvent;
import net.dv8tion.jda.api.events.channel.update.ChannelUpdateNameEvent;
import net.dv8tion.jda.api.events.guild.GuildJoinEvent;
import net.dv8tion.jda.api.events.guild.GuildReadyEvent;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.CommandAutoCompleteInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.StringSelectInteractionEvent;
import net.dv8tion.jda.api.events.session.ReadyEvent;
import net.dv8tion.jda.api.events.session.SessionDisconnectEvent;
import net.dv8tion.jda.api.events.session.SessionRecreateEvent;
import net.dv8tion.jda.api.events.session.ShutdownEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.requests.RestConfig;
import net.dv8tion.jda.api.utils.ConcurrentSessionController;
import net.dv8tion.jda.api.utils.MemberCachePolicy;
import net.dv8tion.jda.api.utils.cache.CacheFlag;
import net.dv8tion.jda.internal.utils.IOUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Verbindung zu Discord. Fällt sie aus, läuft das Spiel ohne sie weiter. */
@Component
@ConditionalOnWebApplication
public class DiscordBot extends ListenerAdapter {

    public enum Status { OFF, CONNECTING, ONLINE, ERROR }

    public record Server(String id, String name) {
    }

    /**
     * @param content  darf der Bot die Texte von Nachrichten lesen?
     * @param members  erfährt der Bot, wer beitritt und geht?
     * @param missing  Rechte, die dem Bot auf dem Server fehlen
     * @param servers  Server, auf denen der Bot ist
     * @param server   der gewählte Server
     * @param ready    der Server ist eingerichtet
     * @param progress Schritte der letzten Einrichtung
     */
    public record State(Status status, String error, String name, String invite, boolean content, boolean members, List<Server> servers,
                        String server, List<String> missing, boolean ready, boolean running, List<String> progress) {
    }

    /** Antwort von Discord auf die Frage, zu welcher Anwendung der Token gehört. */
    public record Application(String id, String name, boolean content, boolean members) {
    }

    /**
     * @param ping    Verzögerung der Verbindung in Millisekunden
     * @param members Mitglieder auf dem Server
     */
    public record Portal(long ping, int members, long linked, String invite, List<Server> channels, List<DiscordLinks.Link> links,
                         List<DiscordModeration.Incident> incidents, List<DiscordAlliances.Area> alliances) {
    }

    /** @param posted steht schon auf Discord */
    public record Clip(String id, String title, String link, Instant createdAt, boolean posted) {
    }

    /**
     * @param checkedAt letzter Versuch seit dem Start
     * @param error     warum gerade nichts erscheint
     * @param hint      warum gerade niemand benachrichtigt würde
     * @param channels  Kanäle zur Wahl
     */
    public record TikTokState(Instant checkedAt, String error, String hint, List<Clip> videos, List<Server> channels) {
    }

    private static final Logger LOG = LoggerFactory.getLogger(DiscordBot.class);
    private static final DefaultMemberPermissions MODERATORS = DefaultMemberPermissions.enabledFor(Permission.MODERATE_MEMBERS);
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(name|mention|server|anzahl)}");
    private static final String BUILDING = "Der Server wird gerade eingerichtet. Bitte versuch es in ein paar Minuten noch einmal.";
    /** GATEWAY_MESSAGE_CONTENT und GATEWAY_MESSAGE_CONTENT_LIMITED. */
    private static final long CONTENT_FLAGS = 1 << 18 | 1 << 19;

    /** GATEWAY_GUILD_MEMBERS und GATEWAY_GUILD_MEMBERS_LIMITED. */
    private static final long MEMBER_FLAGS = 1 << 14 | 1 << 15;
    /** Zwischen dem Text eines Verbunds und dem, was der Bot anhängt. */
    private static final String AD_FOOT = "\n\n👥 **";
    /** So viele Nachrichten im Kanal der Werbung sieht der Bot durch. */
    private static final int AD_HISTORY = 1000;
    private static final int PORTAL_ROWS = 200;
    private static final int MAX_WAIT_MINUTES = 60;

    private final DiscordSettings settings;
    private final DiscordCrew crew;
    private final DiscordTickets tickets;
    private final DiscordTicketHelp ticketHelp;
    private final DiscordLinks links;
    private final DiscordRanks ranks;
    private final DiscordMirror mirror;
    private final DiscordModeration moderation;
    private final DiscordBase base;
    private final DiscordRooms rooms;
    private final DiscordLevels levels;
    private final DiscordGames games;
    private final DiscordGiveaways giveaways;
    private final DiscordPulse pulse;
    private final DiscordCreators creatorList;
    private final DiscordSites siteList;
    private final WeeklyCodes codes;
    private final DiscordFeedback feedback;
    private final DiscordTicketBoard ticketBoard;
    private final DiscordQuestions questions;
    private final DiscordAway away;
    private final DiscordStaffRoom staffRoom;
    private final DiscordAlliances alliances;
    private final DiscordAllianceChat allianceChat;
    private final DiscordForum forum;
    private final ForumClosing closing;
    private final DiscordWiki wiki;
    private final DiscordArt art;
    private final DiscordIcons icons;
    private final PressReader press;
    private final AtomicBoolean foruming = new AtomicBoolean();
    private final GameAddress address;
    private final ModerationNews moderationNews;
    private final TeamApplications applications;
    private final AllianceAds ads;
    private final MilestoneService milestones;
    private final RewardService rewards;
    private final TikTokFeed tiktok;
    private final DiscordClips feeds;
    private final DiscordInstagram instagram;
    private final JdbcClient db;
    private final Presence presence;
    /** So viele Nachrichten füllt eine Änderungsliste höchstens. */
    private static final int RELEASE_PARTS = 5;
    private final ObjectMapper mapper;
    private final String url;
    private final String gateway;
    private final String version;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    /** Verbinden, einrichten und Meldungen nacheinander. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> daemon(r, "discord"));
    /** TikTok antwortet manchmal langsam, das darf den Minutentakt nicht aufhalten. */
    private final ExecutorService clips = Executors.newSingleThreadExecutor(r -> daemon(r, "discord-tiktok"));
    /** Nachrichten in Tickets nacheinander: Bilder zu laden dauert, und die Reihenfolge muss stimmen. */
    private final ExecutorService incoming = Executors.newSingleThreadExecutor(r -> daemon(r, "discord-tickets"));
    private final ExecutorService painter = Executors.newSingleThreadExecutor(r -> daemon(r, "discord-bilder"));
    private final ReentrantLock clipLock = new ReentrantLock();
    private final ReentrantLock postLock = new ReentrantLock();
    /** Zählt hoch, sobald eine laufende Suche veraltet ist. */
    private final AtomicInteger tiktokRound = new AtomicInteger();
    private final ExecutorService events = Executors.newFixedThreadPool(8, r -> daemon(r, "discord-ereignis"));
    private final AtomicBoolean running = new AtomicBoolean();
    /** Diese Aufträge warten höchstens einmal, sonst verstopfen ihre eigenen Folgen den Arbeitsfaden. */
    private final AtomicBoolean basing = new AtomicBoolean();
    private final AtomicBoolean ranking = new AtomicBoolean();
    private final AtomicBoolean ticking = new AtomicBoolean();
    private final AtomicBoolean greeting = new AtomicBoolean();
    private final AtomicBoolean allying = new AtomicBoolean();
    private final AtomicBoolean chatting = new AtomicBoolean();
    /** Verbünde, bei denen sich etwas geändert hat, und ob alle an der Reihe sind. */
    private final Set<Long> changedAlliances = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean allAlliances = new AtomicBoolean();
    private final List<String> progress = new CopyOnWriteArrayList<>();

    private volatile JDA jda;
    private volatile Application application;
    private volatile Status status = Status.OFF;
    private volatile String error;
    /** Nach einem Ausfall noch einmal versuchen, bei einem falschen Token nicht. */
    private volatile boolean retry;
    /** Gehalten, solange eine neue Verbindung entsteht. */
    private final Object building = new Object();
    private volatile Instant tiktokNext = Instant.MIN;
    private volatile Instant tiktokAt;
    private volatile String tiktokError;
    private volatile List<Video> tiktokVideos = List.of();
    private volatile int tiktokFailures;

    DiscordBot(DiscordSettings settings, DiscordCrew crew, DiscordTickets tickets, DiscordTicketHelp ticketHelp, DiscordLinks links, DiscordRanks ranks, DiscordMirror mirror,
               DiscordModeration moderation, DiscordBase base, DiscordRooms rooms, DiscordLevels levels, DiscordGames games,
               DiscordGiveaways giveaways, DiscordPulse pulse, DiscordCreators creatorList, DiscordSites siteList, WeeklyCodes codes, DiscordFeedback feedback, DiscordTicketBoard ticketBoard, DiscordStaffRoom staffRoom, DiscordQuestions questions, DiscordAway away, DiscordAlliances alliances, DiscordAllianceChat allianceChat, DiscordForum forum, ForumClosing closing, DiscordWiki wiki, PressReader press, GameAddress address, ModerationNews moderationNews, TeamApplications applications, AllianceAds ads, MilestoneService milestones, RewardService rewards, TikTokFeed tiktok, DiscordClips feeds, DiscordInstagram instagram, JdbcClient db, Presence presence,
               DiscordArt art, DiscordIcons icons, ObjectMapper mapper, @Value("${app.discord-url}") String url,
               @Value("${app.discord-gateway}") String gateway, @Value("${app.version}") String version) {
        this.settings = settings;
        this.crew = crew;
        this.tickets = tickets;
        this.ticketHelp = ticketHelp;
        this.links = links;
        this.ranks = ranks;
        this.mirror = mirror;
        this.wiki = wiki;
        this.art = art;
        this.icons = icons;
        this.press = press;
        this.moderation = moderation;
        this.base = base;
        this.rooms = rooms;
        this.levels = levels;
        this.games = games;
        this.giveaways = giveaways;
        this.pulse = pulse;
        this.creatorList = creatorList;
        this.siteList = siteList;
        this.codes = codes;
        this.feedback = feedback;
        this.ticketBoard = ticketBoard;
        this.staffRoom = staffRoom;
        this.questions = questions;
        this.away = away;
        this.alliances = alliances;
        this.allianceChat = allianceChat;
        this.forum = forum;
        this.closing = closing;
        this.address = address;
        this.moderationNews = moderationNews;
        this.applications = applications;
        this.ads = ads;
        this.milestones = milestones;
        this.rewards = rewards;
        this.tiktok = tiktok;
        this.feeds = feeds;
        this.instagram = instagram;
        this.db = db;
        this.presence = presence;
        this.mapper = mapper;
        this.url = url;
        this.gateway = gateway;
        this.version = version;
    }

    private static Thread daemon(Runnable task, String name) {
        Thread thread = new Thread(task, name);
        thread.setDaemon(true);
        return thread;
    }

    public State state() {
        JDA now = jda;
        Application app = application;
        List<Server> servers = now == null ? List.of()
                : now.getGuilds().stream().map(g -> new Server(g.getId(), g.getName())).toList();
        Optional<Guild> guild = guild();
        // Kurze Ausfälle überbrückt die Bibliothek selbst.
        Status shown = status == Status.ONLINE && (now == null || now.getStatus() != JDA.Status.CONNECTED)
                ? Status.CONNECTING : status;
        return new State(shown, error, app == null ? null : app.name, app == null ? null
                : "https://discord.com/oauth2/authorize?client_id=" + app.id + "&scope=bot+applications.commands&permissions="
                        + Permission.getRaw(DiscordSetup.INVITED), app != null && app.content, app != null && app.members, servers,
                guild.map(Guild::getId).orElse(null),
                // Beim Verbinden kennt die Bibliothek den Server schon, die eigenen Rechte aber noch nicht.
                shown == Status.ONLINE ? guild.map(DiscordBot::missing).orElse(List.of()) : List.of(),
                guild.isPresent() && settings.object(guild.get().getIdLong(), "text:welcome").isPresent(),
                running.get(), List.copyOf(progress));
    }

    public boolean online() {
        return status == Status.ONLINE && guild().isPresent();
    }

    private static List<String> missing(Guild guild) {
        return DiscordSetup.INVITED.stream().filter(p -> !guild.getSelfMember().hasPermission(p)).map(p ->
                p == Permission.ADMINISTRATOR ? "Administrator (für die eigene Rolle des Bots)" : p == Permission.MANAGE_SERVER ? "Server verwalten" : p == Permission.MANAGE_ROLES ? "Rollen verwalten"
                        : p == Permission.MANAGE_CHANNEL ? "Kanäle verwalten" : DiscordRights.label(p)).toList();
    }

    /** Überblick für die Verwaltung des Bots. */
    public Portal portal() {
        Optional<Guild> guild = guild();
        return new Portal(guild.map(g -> g.getJDA().getGatewayPing()).orElse(-1L), guild.map(Guild::getMemberCount).orElse(0),
                links.count(), settings.invite(), guild.map(this::channels).orElse(List.of()), links.list(PORTAL_ROWS), moderation.list(PORTAL_ROWS), alliances.areas(PORTAL_ROWS));
    }

    /**
     * Schreibt eine Nachricht im Aussehen des Bots.
     *
     * @param ping diese Rolle benachrichtigen, siehe {@link DiscordSetup#PING_NEWS}, {@code null} für niemanden
     */
    public void write(String channelId, String title, String text, String ping) {
        Guild guild = connected();
        TextChannel channel = channelId == null || !channelId.matches("\\d{1,19}") ? null : guild.getTextChannelById(channelId);
        if (channel == null || !channel.canTalk()) {
            throw ApiException.badRequest("In diesen Kanal kann der Bot nicht schreiben.");
        }
        if (title == null || title.isBlank() || title.length() > 250 || text == null || text.isBlank() || text.length() > 4000) {
            throw ApiException.badRequest("Der Titel hat 1 bis 250 Zeichen, der Text 1 bis 4000.");
        }
        if (ping != null && !DiscordSetup.PINGS.contains(ping)) {
            throw ApiException.badRequest("Diese Benachrichtigung gibt es nicht.");
        }
        try {
            send(channel, title.strip(), text.strip(), ping);
        } catch (RuntimeException e) {
            LOG.warn("Nachricht nicht gesendet: {}", e.getMessage());
            throw ApiException.conflict("Discord hat die Nachricht nicht angenommen.");
        }
    }

    /** Direktnachricht. Scheitert, wenn das Mitglied keine annimmt. */
    void tell(long discordId, String title, String text) {
        JDA now = connected().getJDA();
        now.openPrivateChannelById(discordId).complete().sendMessageEmbeds(DiscordEmbeds.of(now.getSelfUser(), settings.options().rgb())
                .setTitle(title).setDescription(text).build()).setAllowedMentions(java.util.Set.of()).complete();
    }

    /** Erinnerung zur Probe an das eigene Discord-Konto. */
    public void awayTest(long userId) {
        away.test(connected().getJDA(), userId);
    }

    public WeeklyCodes.State codes() {
        return codes.state(guild().orElse(null));
    }

    /** Stellt sofort einen neuen Wochencode auf Discord. */
    public WeeklyCodes.State newCode() {
        try {
            codes.renew(connected());
        } catch (ErrorResponseException | InsufficientPermissionException e) {
            LOG.warn("Wochencode nicht gesendet: {}", e.getMessage());
            throw ApiException.conflict("Discord hat die Nachricht nicht angenommen.");
        }
        return codes();
    }

    /** Kennung der Anwendung, zu der der Bot gehört, {@code null}, solange sie nicht bekannt ist. */
    String applicationId() {
        Application app = application;
        return app == null ? null : app.id;
    }

    /** Nach dem Verknüpfen: Tickets aus dem Spiel und die Rollen kommen dazu. */
    void linked(long discordId) {
        mirror.joined(discordId);
        alliances.joined(discordId);
        worker.execute(() -> {
            mirror();
            roles();
        });
        alliances(null);
    }

    /** Nach dem Lösen im Spiel oder durch das Team: nimmt Rollen und den Zugang zu Tickets weg. */
    public void unlinked() {
        worker.execute(() -> {
            mirror();
            roles();
        });
        alliances(null);
    }

    /** Link in den Chat des eigenen Verbunds auf Discord, leer ohne. */
    String allianceUrl(long userId) {
        return online() ? alliances.url(userId).orElse("") : "";
    }

    /** Übernimmt, was ohne neue Einrichtung gilt. */
    public void optionsChanged(Options before) {
        codes.changed(before);
        JDA now = jda;
        if (now != null) {
            now.getPresence().setActivity(activity(settings.options()));
        }
        resetTikTok();
        instagram.reset();
        base.restart();
        alliances.changed();
        if (!settings.options().look().equals(before.look())) {
            // Läuft gerade einer, folgt der nächste gleich danach.
            art.again();
            paint(false);
            worker.execute(() -> guild().ifPresent(this::renewIcons));
        }
        worker.execute(() -> {
            mirror();
            base();
        });
        alliances(null);
    }

    private static Activity activity(Options options) {
        String text = options.look().activity();
        return text.isBlank() ? null : Activity.listening(text);
    }

    /** Prüft einen Token. */
    public Application check(String token) {
        try {
            HttpResponse<String> answer = http.send(HttpRequest.newBuilder(URI.create(url + "/v10/applications/@me"))
                    .timeout(Duration.ofSeconds(10)).header("Authorization", "Bot " + DiscordSettings.checkToken(token))
                    .header("User-Agent", "DiscordBot (https://discord.com, 1.0)").build(), HttpResponse.BodyHandlers.ofString());
            if (answer.statusCode() == 401) {
                throw ApiException.badRequest("Discord lehnt diesen Token ab. Erzeuge im Entwicklerportal einen neuen.");
            }
            if (answer.statusCode() == 200) {
                JsonNode app = mapper.readTree(answer.body());
                return new Application(app.path("id").asText(), app.path("name").asText(),
                        (app.path("flags").asLong() & CONTENT_FLAGS) != 0, (app.path("flags").asLong() & MEMBER_FLAGS) != 0);
            }
            throw ApiException.conflict("Discord antwortet mit Fehler " + answer.statusCode() + ".");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            LOG.debug("Discord nicht erreichbar", e);
        }
        throw ApiException.conflict("Discord ist gerade nicht erreichbar.");
    }

    @EventListener(ApplicationReadyEvent.class)
    public void restart() {
        status = Status.CONNECTING;
        worker.execute(this::connect);
    }

    private void connect() {
        disconnect();
        error = null;
        retry = false;
        progress.clear();
        try {
            Config config = settings.current();
            if (!config.active()) {
                application = null;
                status = Status.OFF;
                return;
            }
            Message.suppressContentIntentWarning();
            application = check(config.token());
            // Ohne Freigabe im Entwicklerportal lehnte Discord die Verbindung ab.
            Set<GatewayIntent> intents = EnumSet.of(GatewayIntent.GUILD_MESSAGES, GatewayIntent.GUILD_VOICE_STATES);
            if (application.content) {
                intents.add(GatewayIntent.MESSAGE_CONTENT);
            }
            if (application.members) {
                intents.add(GatewayIntent.GUILD_MEMBERS);
            }
            synchronized (building) {
                jda = JDABuilder.createLight(config.token(), intents).setActivity(activity(config.options())).setHttpClientBuilder(IOUtil.newHttpClientBuilder().addInterceptor(icons)).setRestConfig(new RestConfig().setBaseUrl(url + "/v10/"))
                        .enableCache(CacheFlag.MEMBER_OVERRIDES, CacheFlag.VOICE_STATE, CacheFlag.FORUM_TAGS).setMemberCachePolicy(MemberCachePolicy.VOICE).setEventPool(events).setEnableShutdownHook(false)
                        .setSessionController(new ConcurrentSessionController() {
                            @Override
                            public String getGateway() {
                                return gateway;
                            }
                        }).addEventListeners(this).build();
            }
        } catch (ApiException e) {
            retry = e.status().value() == 409;
            fail(e.getMessage());
        } catch (RuntimeException e) {
            retry = true;
            LOG.warn("Der Discord-Bot startet nicht: {}", e.getClass().getSimpleName());
            fail("Der Bot konnte sich nicht verbinden.");
        }
    }

    private void fail(String message) {
        error = message;
        status = Status.ERROR;
        forum.offline();
    }

    private void disconnect() {
        allianceChat.lost();
        forum.offline();
        JDA old = jda;
        jda = null;
        if (old != null) {
            old.removeEventListener(this);
            old.shutdownNow();
        }
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
        clips.shutdownNow();
        painter.shutdownNow();
        incoming.shutdownNow();
        try {
            worker.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        disconnect();
        events.shutdownNow();
    }

    /** Der gewählte Server, ohne Wahl der einzige. Leer ohne Verbindung. */
    Optional<Guild> server() {
        return guild();
    }

    private Optional<Guild> guild() {
        JDA now = jda;
        if (now == null) {
            return Optional.empty();
        }
        Long chosen = settings.current().guildId();
        if (chosen != null) {
            return Optional.ofNullable(now.getGuildById(chosen));
        }
        return now.getGuilds().size() == 1 ? Optional.of(now.getGuilds().get(0)) : Optional.empty();
    }

    /** Ob das Konto auf dem gewählten Server ist. */
    boolean isMember(long discordId) {
        Optional<Guild> guild = guild();
        if (guild.isEmpty()) {
            return false;
        }
        try {
            guild.get().retrieveMemberById(discordId).useCache(false).complete();
            return true;
        } catch (ErrorResponseException e) {
            if (e.getErrorResponse() != ErrorResponse.UNKNOWN_MEMBER && e.getErrorResponse() != ErrorResponse.UNKNOWN_USER) {
                throw e;
            }
            return false;
        }
    }

    private boolean ours(Guild guild) {
        return guild != null && guild().filter(g -> g.getIdLong() == guild.getIdLong()).isPresent();
    }

    public void choose(String id) {
        JDA now = jda;
        Guild guild = now == null || id == null || !id.matches("\\d{1,19}") ? null : now.getGuildById(id);
        if (guild == null) {
            throw ApiException.badRequest("Auf diesem Server ist der Bot nicht.");
        }
        settings.saveGuild(guild.getIdLong());
        worker.execute(() -> welcome(guild));
    }

    /**
     * Legt Rollen, Kanäle und Texte an.
     *
     * @param name   siehe {@link DiscordSetup.Mode}
     * @param server der Server, den das Teammitglied beim Bestätigen gesehen hat, nur für {@code RESET} nötig
     * @param start  läuft vor der ersten Änderung, schlägt es fehl, passiert nichts
     */
    public void setup(String name, String server, Consumer<Server> start) {
        DiscordSetup.Mode mode = DiscordSetup.Mode.valueOf(name);
        boolean reset = mode == DiscordSetup.Mode.RESET;
        Guild guild = guild().orElseThrow(() -> ApiException.conflict(status == Status.ONLINE
                ? "Lade den Bot auf deinen Server ein oder wähle einen Server." : "Der Bot ist nicht verbunden."));
        if (reset && !guild.getId().equals(server)) {
            throw ApiException.conflict("Inzwischen ist ein anderer Server gewählt. Prüfe die Auswahl und bestätige noch einmal.");
        }
        if (!running.compareAndSet(false, true)) {
            throw ApiException.conflict("Die Einrichtung läuft schon.");
        }
        try {
            start.accept(new Server(guild.getId(), guild.getName()));
        } catch (RuntimeException e) {
            running.set(false);
            throw e;
        }
        progress.clear();
        // Fest gewählt, sonst wäre die Wahl offen, sobald jemand den Bot auf einen zweiten Server einlädt.
        settings.saveGuild(guild.getIdLong());
        worker.execute(() -> {
            try {
                new DiscordSetup(guild, settings, settings.current().options(), mode, new DiscordLook(this::call), ranks, crew, address.url(), progress::add).run();
                if (reset) {
                    links.refresh();
                }
            } catch (IllegalStateException e) {
                progress.add(e.getMessage());
            } catch (RuntimeException e) {
                LOG.warn("Discord-Einrichtung abgebrochen", e);
                progress.add("Abgebrochen: " + e.getMessage() + " Du kannst die Einrichtung einfach noch einmal starten.");
            } finally {
                resetTikTok();
                instagram.reset();
                base.restart();
                running.set(false);
            }
            mirror();
            if (mode == DiscordSetup.Mode.EXTEND) {
                roles();
            } else {
                // Die Ränge stehen schon. Ihre neue Reihenfolge meldet Discord erst gleich, bis dahin würde der Abgleich sie zurückstellen.
                members();
            }
            alliances(null);
        });
    }

    /**
     * Emojis, Sticker und leere Felder im Serverprofil. Discord bremst das Hochladen stark, deshalb im eigenen Faden.
     *
     * @return falsch, wenn noch ein Lauf unterwegs ist
     */
    private boolean paint(boolean all) {
        JDA now = jda;
        if (now == null || status != Status.ONLINE || !art.begin()) {
            return false;
        }
        try {
            painter.execute(() -> {
                try {
                    // Das Hochladen kann Stunden dauern, was schon da ist, soll vorher in die Nachrichten.
                    guild().ifPresent(this::icons);
                    guild().ifPresent(g -> art.sync(g, new DiscordLook(this::call), all,
                            () -> now == jda && !running.get() && guild().filter(chosen -> chosen.getIdLong() == g.getIdLong()).isPresent()));
                    guild().ifPresent(this::icons);
                } catch (RuntimeException e) {
                    LOG.warn("Serverprofil auf Discord nicht abgeglichen: {}", e.toString());
                } finally {
                    art.end();
                }
            });
            return true;
        } catch (RuntimeException e) {
            art.end();
            throw e;
        }
    }

    private void renewIcons(Guild guild) {
        try {
            icons.renew(guild, this::call);
        } catch (RuntimeException e) {
            LOG.warn("Emojis in festen Nachrichten nicht erneuert: {}", e.toString());
        }
    }

    private void icons(Guild guild) {
        try {
            icons.refresh(guild);
            worker.execute(() -> renewIcons(guild));
        } catch (RuntimeException e) {
            LOG.warn("Emojis des Servers nicht abgefragt: {}", e.toString());
        }
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 180_000)
    void paintMissing() {
        if (status == Status.ONLINE && !running.get() && guild().filter(g -> art.due(g.getIdLong())).isPresent()) {
            paint(false);
        }
    }

    public DiscordArt.State art() {
        return art.state(guild().map(Guild::getIdLong).orElse(null));
    }

    public List<DiscordArt.Emoji> emojis() {
        return art.list(guild().map(Guild::getIdLong).orElse(null));
    }

    /** Auf Knopfdruck auch das, was jemand gelöscht hat. */
    public void repaint() {
        if (status != Status.ONLINE || guild().isEmpty()) {
            throw ApiException.conflict("Der Bot ist gerade nicht mit einem Server verbunden.");
        }
        DiscordSettings.Look look = settings.options().look();
        if (!look.emojis() && !look.stickers()) {
            throw ApiException.conflict("Schalte zuerst Emojis oder Sticker ein und speichere.");
        }
        if (running.get() || !paint(true)) {
            throw ApiException.conflict("Der Bot ist noch beschäftigt. Bitte versuch es später noch einmal.");
        }
    }

    /** Für das, was die Bibliothek nicht anbietet. */
    private JsonNode call(String method, String path, Map<String, ?> body) {
        try {
            HttpResponse<String> answer = http.send(HttpRequest.newBuilder(URI.create(url + "/v10" + path)).timeout(Duration.ofSeconds(10))
                    .header("Authorization", "Bot " + settings.current().token()).header("Content-Type", "application/json")
                    .header("User-Agent", "DiscordBot (https://discord.com, 1.0)")
                    .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body))).build(),
                    HttpResponse.BodyHandlers.ofString());
            if (answer.statusCode() / 100 != 2) {
                int code = mapper.readTree(answer.body()).path("code").asInt();
                if (code == ErrorResponse.UNKNOWN_CHANNEL.getCode()) {
                    throw new DiscordForum.UnknownChannel();
                }
                if (code == ErrorResponse.UNKNOWN_MESSAGE.getCode()) {
                    throw new DiscordForum.UnknownMessage();
                }
                throw ApiException.conflict("Discord antwortet: " + mapper.readTree(answer.body()).path("message").asText("Fehler " + answer.statusCode()));
            }
            return mapper.readTree(answer.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw ApiException.conflict("Abgebrochen.");
        } catch (IOException e) {
            throw ApiException.conflict("Discord ist gerade nicht erreichbar.");
        }
    }

    /** Nur auf dem Arbeitsfaden, sonst entstünde ein Kanal doppelt. */
    private void mirror() {
        try {
            guild().ifPresent(mirror::sync);
        } catch (RuntimeException e) {
            LOG.warn("Tickets nicht mit Discord abgeglichen: {}", e.getMessage());
        }
    }

    /** @param alliance der geänderte Verbund, {@code null} prüft alle */
    private void alliances(Long alliance) {
        if (status != Status.ONLINE) {
            return;
        }
        if (alliance == null) {
            allAlliances.set(true);
        } else {
            changedAlliances.add(alliance);
        }
        once(allying, () -> {
            boolean all = allAlliances.getAndSet(false);
            Set<Long> changed = Set.copyOf(changedAlliances);
            changedAlliances.removeAll(changed);
            try {
                if (guild().map(g -> alliances.sync(g, all ? null : changed)).orElse(false)) {
                    // In Portionen, damit Tickets und Rollen nicht warten müssen.
                    alliances(null);
                }
            } catch (RuntimeException e) {
                LOG.warn("Bereiche der Verbünde nicht abgeglichen: {}", e.getMessage());
            }
            if (base.waiting()) {
                once(basing, this::base);
            }
        });
        chat();
        forum();
    }

    private void chat() {
        once(chatting, () -> {
            try {
                guild().ifPresent(allianceChat::missed);
                if (guild().map(allianceChat::sync).orElse(false)) {
                    chat();
                }
            } catch (RuntimeException e) {
                LOG.warn("Verbundschat nicht abgeglichen: {}", e.getMessage());
            }
        });
    }

    private final DiscordForum.Wire wire = new DiscordForum.Wire() {
        @Override
        public JsonNode patch(long channel, Map<String, ?> body) {
            return call("PATCH", "/channels/" + channel, body);
        }

        @Override
        public JsonNode get(long channel) {
            return call("GET", "/channels/" + channel, null);
        }
    };

    /** Forum auf der Website und auf Discord, in Portionen, damit Tickets und Rollen nicht warten müssen. */
    private void forum() {
        once(foruming, () -> {
            Application app = application;
            // Während des Neuaufbaus verschwinden Kanäle, danach entstehen sie neu.
            if (running.get()) {
                return;
            }
            try {
                if (guild().map(g -> forum.sync(g, app != null && app.content, wire)).orElse(false)) {
                    forum();
                }
            } catch (RuntimeException e) {
                LOG.warn("Forum nicht abgeglichen: {}", e.getMessage());
            }
        });
    }

    private void once(AtomicBoolean waiting, Runnable work) {
        if (waiting.compareAndSet(false, true)) {
            worker.execute(() -> {
                // Vorher, damit nichts verloren geht, was währenddessen dazukommt.
                waiting.set(false);
                work.run();
            });
        }
    }

    private void roles() {
        try {
            if (!guild().map(ranks::sync).orElse(true)) {
                // In Portionen, damit Tickets und Nachrichten nicht warten müssen.
                once(ranking, this::roles);
                return;
            }
        } catch (RuntimeException e) {
            LOG.warn("Rollen für die Ränge auf Discord nicht angelegt: {}", e.getMessage());
        }
        members();
    }

    /** Verteilt die Rollen an die Verknüpften, ebenfalls in Portionen. */
    private void members() {
        try {
            if (guild().map(links::sync).orElse(false)) {
                worker.execute(this::members);
                return;
            }
        } catch (RuntimeException e) {
            LOG.warn("Rollen auf Discord nicht abgeglichen: {}", e.getMessage());
        }
        base();
    }

    /** Was jeder von selbst hat, zuletzt, denn die Überschrift des Teams hängt am Teamrang. */
    private void base() {
        try {
            if (guild().map(g -> base.sync(g, () -> once(basing, this::base))).orElse(false)) {
                once(basing, this::base);
            }
        } catch (RuntimeException e) {
            LOG.warn("Rollen für alle auf Discord nicht abgeglichen: {}", e.getMessage());
        }
    }

    /** Geänderte Ränge und Teamränge stehen gleich auf Discord. */
    @TransactionalEventListener(fallbackExecution = true)
    void onWorld(WorldChanged event) {
        if (status == Status.ONLINE) {
            once(ranking, this::roles);
        }
    }

    @TransactionalEventListener(fallbackExecution = true)
    void onTicket(TicketChanged event) {
        if (status == Status.ONLINE) {
            worker.execute(this::mirror);
        }
    }

    @TransactionalEventListener(fallbackExecution = true)
    void onAlliance(AllianceChanged event) {
        alliances(event.allianceId());
    }

    @TransactionalEventListener(fallbackExecution = true)
    void onBoard(BoardChanged event) {
        alliances(event.allianceId());
    }

    @TransactionalEventListener(fallbackExecution = true)
    void onTreasury(TreasuryChanged event) {
        alliances(event.allianceId());
    }

    @TransactionalEventListener(fallbackExecution = true)
    void onAllianceBuilding(AllianceBuildingChanged event) {
        alliances(event.allianceId());
    }

    @TransactionalEventListener(fallbackExecution = true)
    void onSchools(SchoolsChanged event) {
        alliances(event.allianceId());
    }

    @TransactionalEventListener(fallbackExecution = true)
    void onMembership(MembershipChanged event) {
        alliances(null);
    }

    @TransactionalEventListener(fallbackExecution = true)
    void onRemoved(AllianceMembersRemoved event) {
        alliances(event.allianceId());
    }

    @TransactionalEventListener(fallbackExecution = true)
    void onRequests(AllianceRequestsChanged event) {
        alliances(null);
    }

    @TransactionalEventListener(fallbackExecution = true)
    void onShared(MissionShared event) {
        alliances(event.allianceId());
    }

    @TransactionalEventListener(fallbackExecution = true)
    void onWithdrawn(MissionWithdrawn event) {
        alliances(event.allianceId());
    }

    @TransactionalEventListener(fallbackExecution = true)
    void onFinished(MissionFinished event) {
        if (event.allianceId() != null) {
            alliances(event.allianceId());
        }
    }

    @TransactionalEventListener(fallbackExecution = true)
    void onChat(ChatMessageChanged event) {
        if (status == Status.ONLINE) {
            chat();
        }
    }

    @TransactionalEventListener(fallbackExecution = true)
    void onForum(ForumChanged event) {
        if (status == Status.ONLINE) {
            forum();
        }
    }

    /** Die ersten Ereignisse können schon da sein, bevor {@link #jda} gesetzt ist. Dann gälten sie als die einer alten Verbindung und gingen verloren. */
    @Override
    public void onGenericEvent(GenericEvent event) {
        synchronized (building) {
            // Nur warten, bis die Verbindung eingetragen ist.
        }
    }

    @Override
    public void onReady(ReadyEvent event) {
        worker.execute(staffRoom::connected);
        if (event.getJDA() == jda) {
            error = null;
            status = Status.ONLINE;
            // Die Ereignisse laufen nebeneinander. War der Server schon vorher bereit, bliebe dessen Abgleich sonst bis zum nächsten Takt liegen.
            alliances(null);
        }
    }

    @Override
    public void onGuildReady(GuildReadyEvent event) {
        if (ours(event.getGuild())) {
            welcome(event.getGuild());
        }
    }

    @Override
    public void onGuildJoin(GuildJoinEvent event) {
        if (ours(event.getGuild())) {
            welcome(event.getGuild());
        }
    }

    private void welcome(Guild guild) {
        worker.execute(() -> {
            try {
                icons.refresh(guild);
            } catch (RuntimeException e) {
                LOG.warn("Emojis des Servers nicht abgefragt: {}", e.toString());
            }
        });
        base.restart();
        once(ranking, this::roles);
        tickets.reconcile(guild);
        reconcile();
        guild.updateCommands().addCommands(
                Commands.slash("status", "Zeigt, was im Spiel gerade los ist"),
                Commands.slash("ticket-hinzufuegen", "Team: nimmt ein Mitglied in dieses Ticket auf")
                        .addOption(OptionType.USER, "mitglied", "Wer soll mitlesen?", true),
                Commands.slash("ticket-entfernen", "Team: nimmt ein Mitglied aus diesem Ticket")
                        .addOption(OptionType.USER, "mitglied", "Wer soll gehen?", true),
                Commands.slash("ticket-schliessen", "Schließt dieses Ticket"),
                Commands.slash("rangliste", "Die fleißigsten Leitstellen der letzten 7 Tage"),
                Commands.slash("level", "Zeigt deine Stufe auf diesem Server oder die eines anderen")
                        .addOption(OptionType.USER, "mitglied", "Von wem?", false),
                Commands.slash("bestenliste", "Die aktivsten Mitglieder dieses Servers"),
                Commands.slash("umfrage", "Team: startet eine Umfrage in diesem Kanal").setDefaultPermissions(MODERATORS)
                        .addOptions(new OptionData(OptionType.STRING, "frage", "Was willst du wissen?", true).setMaxLength(300),
                                new OptionData(OptionType.STRING, "antworten", "2 bis 10 Antworten, getrennt mit |", true).setMaxLength(600),
                                new OptionData(OptionType.INTEGER, "stunden", "Wie lange? Sonst 24 Stunden", false).setRequiredRange(1, 168),
                                new OptionData(OptionType.BOOLEAN, "mehrfach", "Mehrere Antworten erlauben?", false)),
                Commands.slash("frage", "Stell der KI eine Frage zum Spiel, die Antwort steht nicht im Kanal")
                        .addOptions(new OptionData(OptionType.STRING, "text", "Was willst du wissen?", true).setMaxLength(DiscordQuestions.LONGEST)),
                Commands.slash("wiki", "Schlägt Fahrzeuge, Gebäude, Lehrgänge, Einsätze und Anleitungen nach")
                        .addOptions(new OptionData(OptionType.STRING, "suche", "Was suchst du?", true, true).setMaxLength(100)),
                Commands.slash("profil", "Zeigt dein verknüpftes Spielkonto"),
                Commands.slash("auszeichnungen", "Zeigt deine Auszeichnungen im Spiel und welche bald kommen"),
                Commands.slash("verknuepfen", "Verknüpft Discord mit deinem Spielkonto")
                        .addOption(OptionType.STRING, "code", "Der Code aus dem Spiel", true),
                Commands.slash("beitrag-fertig", "Team: fragt, ob dieser Forumsbeitrag geschlossen werden kann").setDefaultPermissions(MODERATORS),
                Commands.slash("verwarnen", "Team: verwarnt ein Mitglied").setDefaultPermissions(MODERATORS)
                        .addOption(OptionType.USER, "mitglied", "Wen?", true).addOptions(reason()),
                Commands.slash("verwarnungen", "Team: zeigt die Einträge zu einem Mitglied").setDefaultPermissions(MODERATORS)
                        .addOption(OptionType.USER, "mitglied", "Zu wem?", true),
                Commands.slash("stumm", "Team: gibt einem Mitglied eine Pause").setDefaultPermissions(MODERATORS)
                        .addOption(OptionType.USER, "mitglied", "Wem?", true)
                        .addOptions(new OptionData(OptionType.INTEGER, "minuten", "Wie lange?", true).setRequiredRange(1, 40_320), reason()),
                Commands.slash("aufraeumen", "Team: löscht die letzten Nachrichten dieses Kanals")
                        .setDefaultPermissions(DefaultMemberPermissions.enabledFor(Permission.MESSAGE_MANAGE))
                        .addOptions(new OptionData(OptionType.INTEGER, "anzahl", "Wie viele?", true).setRequiredRange(1, 100))
                        .addOption(OptionType.USER, "mitglied", "Nur von diesem Mitglied", false)).queue(null,
                e -> LOG.warn("Discord nimmt die Befehle nicht an: {}", e.getMessage()));
    }

    /** Nach einer neuen Sitzung: Was in der Zwischenzeit geschah, meldet Discord nicht von selbst. */
    private void reconcile() {
        allianceChat.lost();
        forum.lost();
        alliances.reconnected();
        worker.execute(() -> {
            try {
                guild().ifPresent(g -> {
                    rooms.sweep(g);
                    mirror.reconcile(g);
                });
            } catch (RuntimeException e) {
                LOG.warn("Tickets nach der Verbindung nicht abgeglichen: {}", e.getMessage());
            }
        });
        alliances(null);
    }

    /** Auch wenn die Bibliothek die Sitzung gleich wieder aufnimmt, holt der nächste Abgleich lieber einmal zu viel nach. */
    @Override
    public void onSessionDisconnect(SessionDisconnectEvent event) {
        allianceChat.lost();
        forum.lost();
    }

    @Override
    public void onSessionRecreate(SessionRecreateEvent event) {
        worker.execute(staffRoom::connected);
        reconcile();
    }

    private static OptionData reason() {
        return new OptionData(OptionType.STRING, "grund", "Warum?", true).setMaxLength(500);
    }

    /** Endgültig getrennt, zum Beispiel weil der Token zurückgesetzt wurde. Kurze Ausfälle überbrückt die Bibliothek. */
    @Override
    public void onShutdown(ShutdownEvent event) {
        if (event.getJDA() == jda) {
            fail(event.getCloseCode() == null ? "Die Verbindung wurde beendet."
                    : "Discord hat die Verbindung beendet: " + event.getCloseCode().getMeaning());
        }
    }

    @Override
    public void onChannelDelete(ChannelDeleteEvent event) {
        tickets.channelDeleted(event.getChannel().getIdLong());
        ticketHelp.forget(event.getChannel().getIdLong());
        mirror.channelDeleted(event.getChannel().getIdLong());
        rooms.gone(event.getChannel().getIdLong());
        alliances.channelDeleted(event.getChannel().getIdLong());
        if (event.getChannel() instanceof ThreadChannel thread) {
            Guild guild = event.getGuild();
            long parent = thread.getParentChannel().getIdLong();
            worker.execute(() -> forum.threadDeleted(guild, parent, thread.getIdLong()));
        } else if (event.getChannel() instanceof ForumChannel channel) {
            boolean rebuilding = running.get();
            worker.execute(() -> forum.channelDeleted(channel.getIdLong(), rebuilding));
        }
    }

    @Override
    public void onChannelUpdateName(ChannelUpdateNameEvent event) {
        forum(event.getChannel());
    }

    @Override
    public void onChannelUpdateLocked(ChannelUpdateLockedEvent event) {
        forum(event.getChannel());
    }

    @Override
    public void onChannelUpdateAppliedTags(ChannelUpdateAppliedTagsEvent event) {
        forum(event.getChannel());
    }

    /** Mit dem Öffnen eines alten Beitrags kommen Änderungen, die niemand einzeln meldet. */
    @Override
    public void onChannelUpdateArchived(ChannelUpdateArchivedEvent event) {
        forum(event.getChannel());
    }

    @Override
    public void onChannelUpdateFlags(ChannelUpdateFlagsEvent event) {
        if (event.getChannel() instanceof ForumChannel channel && ours(channel.getGuild())) {
            forum();
        }
    }

    @Override
    public void onGenericForumTag(GenericForumTagEvent event) {
        if (event.getChannel() instanceof ForumChannel channel && ours(channel.getGuild())) {
            forum.tagsChanged(channel.getIdLong());
            forum();
        }
    }

    private void forum(Channel changed) {
        if (changed instanceof ThreadChannel thread && ours(thread.getGuild())) {
            worker.execute(() -> forum.threadChanged(thread));
        }
    }

    @Override
    public void onMessageDelete(MessageDeleteEvent event) {
        if (event.isFromGuild() && ours(event.getGuild())) {
            allianceChat.deleted(event.getMessageIdLong());
            worker.execute(() -> {
                staffRoom.deleted(List.of(event.getMessageIdLong()));
                forum.deleted(List.of(event.getMessageIdLong()));
            });
        }
    }

    @Override
    public void onMessageBulkDelete(MessageBulkDeleteEvent event) {
        if (ours(event.getGuild())) {
            event.getMessageIds().forEach(id -> allianceChat.deleted(Long.parseLong(id)));
            List<Long> ids = event.getMessageIds().stream().map(Long::parseLong).toList();
            worker.execute(() -> {
                staffRoom.deleted(ids);
                forum.deleted(ids);
            });
        }
    }

    @Override
    public void onMessageReceived(MessageReceivedEvent event) {
        if (!event.isFromGuild() || !person(event.getMessage()) || !ours(event.getGuild())) {
            return;
        }
        if (mirror.mirrors(event.getChannel().getIdLong())) {
            incoming.execute(() -> mirror.received(event.getMessage()));
            return;
        }
        if (!moderation.inspect(event.getMessage(), false)) {
            return;
        }
        if (event.getChannel() instanceof ThreadChannel thread && forum.here(thread)) {
            levels.message(event.getMessage());
            worker.execute(() -> forum.received(thread, event.getMessage()));
            return;
        }
        Optional<Long> alliance = allianceChat.alliance(event.getChannel().getIdLong());
        if (alliance.isPresent()) {
            allianceChat.received(alliance.get(), event.getMessage());
        } else if (event.getGuild().getPublicRole().hasPermission(event.getGuildChannel(), Permission.VIEW_CHANNEL)) {
            // Tickets und Kanäle des Teams zählen nicht.
            levels.message(event.getMessage());
            if (questions.here(event.getGuildChannel())) {
                return;
            }
            games.active(event.getGuildChannel());
            pulse.suggestion(event.getMessage());
        } else {
            Application app = application;
            ticketHelp.received(event.getMessage(), app != null && app.content);
        }
    }

    @Override
    public void onGuildVoiceUpdate(GuildVoiceUpdateEvent event) {
        if (ours(event.getGuild())) {
            worker.execute(() -> {
                try {
                    rooms.moved(event.getGuild(), event.getMember(), event.getChannelLeft(), event.getChannelJoined());
                } catch (RuntimeException e) {
                    LOG.warn("Eigener Sprachkanal: {}", e.getMessage());
                }
            });
        }
    }

    /** Auch wenn jemand Rollen von Hand vergibt, stimmen die Überschriften. */
    @Override
    public void onGuildMemberUpdate(GuildMemberUpdateEvent event) {
        if (ours(event.getGuild()) && !event.getUser().isBot()) {
            touch(event.getMember());
            if (alliances.strayed(event.getMember())) {
                alliances(null);
            }
        }
    }

    private void touch(Member member) {
        if (base.touch(member)) {
            once(basing, this::base);
        }
    }

    @Override
    public void onMessageUpdate(MessageUpdateEvent event) {
        // Auch eine nachgeladene Vorschau meldet Discord als Änderung.
        if (event.getMessage().isEdited() && event.isFromGuild() && person(event.getMessage()) && ours(event.getGuild())) {
            if (moderation.inspect(event.getMessage(), true) && event.getChannel() instanceof ThreadChannel) {
                worker.execute(() -> forum.edited(event.getMessage()));
            }
        }
    }

    static boolean person(Message message) {
        User author = message.getAuthor();
        return !author.isBot() && !author.isSystem() && !message.isWebhookMessage() && !message.getType().isSystem();
    }

    @Override
    public void onGuildMemberJoin(GuildMemberJoinEvent event) {
        Member member = event.getMember();
        if (!ours(event.getGuild()) || member.getUser().isBot()) {
            return;
        }
        links.refresh(member.getIdLong());
        links.returned(member.getIdLong());
        base.touch(member.getIdLong());
        mirror.joined(member.getIdLong());
        alliances.joined(member.getIdLong());
        worker.execute(() -> {
            mirror();
            roles();
        });
        alliances(null);
        if (links.broughtBack(member.getIdLong())) {
            // Hunderte Begrüßungen auf einmal hielte Discord für Werbung.
            return;
        }
        Options options = settings.options();
        Join join = options.join();
        if (join.on()) {
            target(event.getGuild(), DiscordSetup.JOINS).ifPresent(channel -> channel.sendMessage(member.getAsMention())
                    .setAllowedMentions(Set.of(Message.MentionType.USER))
                    .addEmbeds(greeting(event.getGuild(), member.getUser(), join.text()).setThumbnail(member.getEffectiveAvatarUrl()).build())
                    .queue(null, e -> LOG.warn("Begrüßung nicht gesendet: {}", e.getMessage())));
        }
        if (join.dm()) {
            member.getUser().openPrivateChannel()
                    .flatMap(c -> c.sendMessageEmbeds(greeting(event.getGuild(), member.getUser(), join.dmText()).build()))
                    .queue(null, e -> LOG.debug("Keine Direktnachricht möglich"));
        }
    }

    @Override
    public void onGuildMemberRemove(GuildMemberRemoveEvent event) {
        Join join = settings.options().join();
        if (ours(event.getGuild())) {
            alliances.left(event.getUser().getIdLong());
            links.left(event.getUser().getIdLong(), event.getGuild().getIdLong());
        }
        if (ours(event.getGuild()) && join.leave() && !event.getUser().isBot()) {
            target(event.getGuild(), DiscordSetup.JOINS).ifPresent(channel -> channel.sendMessageEmbeds(new EmbedBuilder()
                    .setColor(DiscordEmbeds.CLOSED).setDescription(fill(event.getGuild(), event.getUser(), join.leaveText())).build())
                    .setAllowedMentions(Set.of()).queue(null, e -> LOG.warn("Abschied nicht gesendet: {}", e.getMessage())));
        }
    }

    private EmbedBuilder greeting(Guild guild, User user, String text) {
        return DiscordEmbeds.text(guild.getJDA().getSelfUser(), settings.options().rgb(), fill(guild, user, text));
    }

    /** Ein Name kann Zeichen enthalten, die Discord als Formatierung liest, oder selbst wie ein Platzhalter aussehen. */
    static String fill(Guild guild, User user, String text) {
        Map<String, String> values = Map.of("name", MarkdownSanitizer.escape(user.getEffectiveName()), "mention", user.getAsMention(),
                "server", guild.getName(), "anzahl", String.valueOf(guild.getMemberCount()));
        return PLACEHOLDER.matcher(text).replaceAll(m -> Matcher.quoteReplacement(values.get(m.group(1))));
    }

    @Override
    public void onButtonInteraction(ButtonInteractionEvent event) {
        // Steht in einer Direktnachricht, dort gibt es weder Server noch Mitglied.
        if (event.getComponentId().equals(DiscordAway.OFF)) {
            answer(event, () -> away.stop(event.getUser().getIdLong()));
            return;
        }
        Member member = event.getMember();
        if (!ours(event.getGuild()) || member == null) {
            return;
        }
        String id = event.getComponentId();
        Options options = settings.current().options();
        if (id.startsWith("ticket:open:")) {
            Optional<Topic> topic = topic(options, id.substring("ticket:open:".length()));
            Optional<String> refusal = topic.isEmpty() ? Optional.of("Dieses Thema gibt es nicht mehr.")
                    : running.get() ? Optional.of(BUILDING) : tickets.refusal(event.getGuild(), event.getUser(), options);
            if (refusal.isPresent()) {
                event.replyEmbeds(note(refusal.get())).setEphemeral(true).queue();
            } else {
                event.replyModal(tickets.form(topic.get())).queue();
            }
        } else if (id.equals("ticket:claim")) {
            answer(event, () -> tickets.claim(member, event.getChannel().asTextChannel()));
        } else if (id.equals("ticket:close")) {
            askToClose(event, member);
        } else if (id.equals("link:enter")) {
            event.replyModal(links.form()).queue();
        } else if (id.equals("link:profile")) {
            show(event, links::profile);
        } else if (id.equals("game:reply")) {
            event.replyModal(mirror.form()).queue();
        } else if (id.equals("game:claim") || id.equals("game:done")) {
            answer(event, () -> mirror.update(member, event.getChannel().asTextChannel(),
                    id.equals("game:done") ? TicketService.State.DONE : TicketService.State.IN_PROGRESS));
        } else if (id.equals("game:wait") || id.equals("game:finish")) {
            if (tickets.isStaff(member)) {
                event.replyModal(mirror.form(id.equals("game:wait") ? TicketService.State.WAITING : TicketService.State.DONE)).queue();
            } else {
                event.replyEmbeds(note("Das kann nur das Team.")).setEphemeral(true).queue();
            }
        } else if (id.startsWith("quiz:")) {
            String[] parts = id.split(":");
            answer(event, () -> games.answer(Long.parseLong(parts[1]), Integer.parseInt(parts[2]), event.getUser()));
        } else if (id.startsWith("alarm:")) {
            answer(event, () -> games.take(event.getGuild(), Long.parseLong(id.substring("alarm:".length())), event.getUser()));
        } else if (id.startsWith("gift:")) {
            answer(event, () -> giveaways.enter(Long.parseLong(id.substring("gift:".length())), event.getUser()));
        } else if (id.equals("ally:write")) {
            event.replyModal(allianceChat.form()).queue();
        } else if (id.startsWith("ally:yes:") || id.startsWith("ally:no:")) {
            boolean yes = id.startsWith("ally:yes:");
            answer(event, () -> alliances.decide(event.getUser().getIdLong(), event.getChannel().getIdLong(), Long.parseLong(id.substring(yes ? 9 : 8)), yes));
        } else if (id.startsWith("ally:date:") || id.startsWith("ally:vote:")) {
            answer(event, () -> alliances.respond(event.getUser().getIdLong(), event.getChannel().getIdLong(), id));
        } else if (id.startsWith("room:") && event.getChannelType() == ChannelType.VOICE) {
            room(event, member, id);
        } else if (id.startsWith("staff:")) {
            staff(event, member, id);
        } else if (id.equals("ask:new")) {
            event.replyModal(questions.form()).queue();
        } else if (id.startsWith("ask:yes:") || id.startsWith("ask:no:")) {
            boolean yes = id.startsWith("ask:yes:");
            answer(event, () -> questions.rate(event.getUser().getIdLong(), Long.parseLong(id.substring(yes ? 8 : 7)), yes));
        } else if (id.equals(DiscordForum.CLOSE) || id.equals(DiscordForum.KEEP)) {
            answer(event, () -> closing.answerOnDiscord(event.getChannel().getIdLong(), member.getIdLong(), account(member), member.getUser().getName(), tickets.isStaff(member),
                    id.equals(DiscordForum.CLOSE)));
        } else if (id.startsWith("role:")) {
            answer(event, () -> toggle(event.getGuild(), member, options, id.substring("role:".length())));
        }
    }

    @Override
    public void onStringSelectInteraction(StringSelectInteractionEvent event) {
        Member member = event.getMember();
        if (ours(event.getGuild()) && member != null && event.getComponentId().equals("game:priority") && !event.getValues().isEmpty()) {
            answer(event, () -> mirror.prioritise(member, event.getChannel().getIdLong(), event.getValues().get(0)));
        }
    }

    private void room(ButtonInteractionEvent event, Member member, String id) {
        VoiceChannel room = event.getChannel().asVoiceChannel();
        switch (id) {
            case "room:lock" -> answer(event, () -> rooms.lock(member, room));
            case "room:take" -> answer(event, () -> rooms.take(member, room));
            default -> rooms.refusal(member, room.getIdLong()).ifPresentOrElse(text -> event.replyEmbeds(note(text)).setEphemeral(true).queue(),
                    () -> event.replyModal(rooms.form(id.equals("room:name"))).queue());
        }
    }

    private void askToClose(ButtonInteractionEvent event, Member member) {
        if (tickets.mayClose(member, event.getChannel().getIdLong())) {
            event.replyModal(tickets.closing()).queue();
        } else {
            event.replyEmbeds(note("Das können nur das Team und wer das Ticket eröffnet hat.")).setEphemeral(true).queue();
        }
    }

    /** Etwas zum eigenen Spielkonto, nur für den Fragenden sichtbar. */
    private void show(IReplyCallback event, java.util.function.ObjLongConsumer<EmbedBuilder> content) {
        respond(event, () -> {
            EmbedBuilder embed = DiscordEmbeds.of(event.getJDA().getSelfUser(), settings.options().rgb());
            content.accept(embed, event.getUser().getIdLong());
            return embed.build();
        });
    }

    private String link(IReplyCallback event, String code) {
        String text = links.redeem(event.getUser().getIdLong(), event.getUser().getName(), code);
        linked(event.getUser().getIdLong());
        return text;
    }

    private String ping(Guild guild, Member member, String key) {
        OptionalLong id = settings.object(guild.getIdLong(), key);
        Role role = id.isPresent() ? guild.getRoleById(id.getAsLong()) : null;
        return role == null || !DiscordSetup.harmless(role, settings) ? "Diese Rolle steht nicht mehr zur Wahl." : flip(guild, member, role);
    }

    private String flip(Guild guild, Member member, Role role) {
        boolean had = member.getUnsortedRoles().contains(role);
        (had ? guild.removeRoleFromMember(member, role) : guild.addRoleToMember(member, role)).complete();
        // Ohne die Freigabe für Mitglieder ist das die Gelegenheit, die übrigen Rollen nachzutragen.
        touch(member);
        return had ? "Die Rolle „" + role.getName() + "“ hast du abgegeben." : "Du hast jetzt die Rolle „" + role.getName() + "“.";
    }

    private String toggle(Guild guild, Member member, Options options, String name) {
        if (DiscordSetup.PINGS.contains(name)) {
            return ping(guild, member, name);
        }
        String key = DiscordLayout.plain(name);
        OptionalLong current = settings.object(guild.getIdLong(), "role:" + key);
        OptionalLong id = current.isPresent() ? current : settings.object(guild.getIdLong(), "role:" + name);
        Role role = options.picks().stream().anyMatch(p -> p.key().equals(key)) && id.isPresent() ? guild.getRoleById(id.getAsLong()) : null;
        // Hat jemand der Rolle inzwischen Rechte gegeben, darf sie sich niemand mehr selbst nehmen.
        if (role == null || !DiscordSetup.harmless(role, settings)) {
            return "Diese Rolle steht nicht mehr zur Wahl.";
        }
        return flip(guild, member, role);
    }

    @Override
    public void onModalInteraction(ModalInteractionEvent event) {
        Member member = event.getMember();
        if (!ours(event.getGuild()) || member == null) {
            return;
        }
        String id = event.getModalId();
        Options options = settings.current().options();
        if (id.startsWith("ticket:new:")) {
            answer(event, () -> running.get() ? BUILDING : topic(options, id.substring("ticket:new:".length())).map(t -> {
                String subject = event.getValue("subject").getAsString();
                String text = event.getValue("text").getAsString();
                return tickets.refusal(event.getGuild(), event.getUser(), options)
                        .or(() -> mirror.open(event.getGuild(), member, t.label(), subject, text))
                        .orElseGet(() -> {
                            String answer = tickets.create(event.getGuild(), member, options, t.label(), subject, text);
                            ticketHelp.opened(event.getGuild(), member.getIdLong());
                            return answer;
                        });
            })
                    .orElse("Dieses Thema gibt es nicht mehr."));
        } else if (id.equals("link:code")) {
            answer(event, () -> link(event, event.getValue("code").getAsString()));
        } else if (id.startsWith("staff:")) {
            answer(event, () -> crew.member(member) ? staffRoom.submitted(member, id, field -> event.getValue(field) == null ? "" : event.getValue(field).getAsString()) : "Das kann nur das Team.");
        } else if (id.equals("ask:text")) {
            answer(event, () -> questions.asked(event.getGuild(), event.getUser(), event.getValue("text").getAsString()));
        } else if (id.equals("room:naming") && event.getChannelType() == ChannelType.VOICE) {
            answer(event, () -> rooms.rename(member, event.getChannel().asVoiceChannel(), event.getValue("name").getAsString()));
        } else if (id.equals("room:sizing") && event.getChannelType() == ChannelType.VOICE) {
            answer(event, () -> rooms.resize(member, event.getChannel().asVoiceChannel(), event.getValue("size").getAsString()));
        } else if (id.equals("ally:text")) {
            answer(event, () -> allianceChat.submit(event.getUser().getIdLong(), event.getChannel().getIdLong(), event.getValue("text").getAsString()));
        } else if (id.equals("game:replying")) {
            answer(event, () -> mirror.reply(member, event.getChannel().getIdLong(), event.getValue("text").getAsString()));
        } else if (id.startsWith("game:then:") && event.getChannelType() == ChannelType.TEXT) {
            answer(event, () -> mirror.reply(member, event.getChannel().asTextChannel(), event.getValue("text").getAsString(),
                    TicketService.State.valueOf(id.substring("game:then:".length()))));
        } else if (id.equals("ticket:closing") && event.getChannelType() == ChannelType.TEXT) {
            String reason = event.getValue("reason") == null ? "" : event.getValue("reason").getAsString();
            close(event, member, event.getChannel().asTextChannel(), reason);
        }
    }

    private void close(IReplyCallback event, Member member, TextChannel channel, String reason) {
        Application app = application;
        answer(event, () -> {
            try {
                return tickets.close(member, channel, reason, app != null && app.content);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    @Override
    public void onSlashCommandInteraction(SlashCommandInteractionEvent event) {
        Member member = event.getMember();
        if (!ours(event.getGuild()) || member == null) {
            return;
        }
        if (member(event, member)) {
            return;
        }
        if (event.getName().equals("status")) {
            long missions = db.sql("SELECT count(*) FROM missions m WHERE state = 'OPEN' AND NOT EXISTS (SELECT 1 FROM users s WHERE s.id = m.user_id AND s.social)").query(Long.class).single();
            event.replyEmbeds(DiscordEmbeds.of(event.getJDA().getSelfUser(), settings.options().rgb())
                    .setTitle("🚨 Lage in der Leitstelle").addField("👥 Online", String.valueOf(presence.onlineCount()), true)
                    .addField("🚒 Laufende Einsätze", String.valueOf(missions), true)
                    .addField("🚀 Version", version, true).build()).queue();
            return;
        }
        if (event.getChannelType() != ChannelType.TEXT) {
            event.replyEmbeds(note("Das geht nur in einem Ticket.")).setEphemeral(true).queue();
            return;
        }
        TextChannel channel = event.getChannel().asTextChannel();
        boolean shared = mirror.mirrors(channel.getIdLong());
        if (event.getName().equals("ticket-schliessen")) {
            if (shared) {
                answer(event, () -> mirror.update(member, channel, TicketService.State.DONE));
            } else {
                close(event, member, channel, "");
            }
        } else if (shared) {
            answer(event, () -> mirror.share(member, channel.getIdLong(), event.getOption("mitglied").getAsMember(),
                    event.getName().equals("ticket-hinzufuegen")));
        } else {
            answer(event, () -> tickets.share(member, channel, event.getOption("mitglied").getAsMember(),
                    event.getName().equals("ticket-hinzufuegen")));
        }
    }

    /** Vorschläge beim Tippen. Klappt es nicht, gibt es keine, suchen lässt sich trotzdem. */
    @Override
    public void onCommandAutoCompleteInteraction(CommandAutoCompleteInteractionEvent event) {
        List<Command.Choice> choices = List.of();
        try {
            if (event.getName().equals("wiki") && event.isFromGuild() && ours(event.getGuild())) {
                choices = wiki.choices(event.getFocusedOption().getValue());
            }
        } catch (RuntimeException e) {
            LOG.warn("Keine Vorschläge aus dem Wiki", e);
        }
        event.replyChoices(choices).queue(null, e -> { });
    }

    /** Verknüpftes Spielkonto, sonst {@code null}. */
    private Long account(Member member) {
        return links.ofMember(member.getIdLong()).map(DiscordLinks.Link::userId).orElse(null);
    }

    /** Befehle rund um Konto und Moderation. */
    private boolean member(SlashCommandInteractionEvent event, Member member) {
        switch (event.getName()) {
            case "rangliste" -> event.replyEmbeds(DiscordEmbeds.of(event.getJDA().getSelfUser(), settings.options().rgb())
                    .setTitle("🏆 Rangliste der letzten 7 Tage").setDescription(links.ranking()).build()).setAllowedMentions(Set.of()).queue();
            case "level" -> card(event);
            case "bestenliste" -> best(event);
            case "umfrage" -> poll(event);
            case "frage" -> questions.privately(event, event.getOption("text").getAsString());
            case "wiki" -> lookUp(event);
            case "profil" -> show(event, links::profile);
            case "auszeichnungen" -> show(event, links::medals);
            case "verknuepfen" -> answer(event, () -> link(event, event.getOption("code").getAsString()));
            case "beitrag-fertig" -> answer(event, () -> closing.askOnDiscord(event.getChannel().getIdLong(), account(member), member.getUser().getName()));
            case "verwarnen" -> answer(event, () -> moderation.warn(member, event.getOption("mitglied").getAsMember(),
                    event.getOption("grund").getAsString()));
            case "verwarnungen" -> answer(event, () -> moderation.history(member, event.getOption("mitglied").getAsUser()));
            case "stumm" -> answer(event, () -> moderation.mute(member, event.getOption("mitglied").getAsMember(),
                    event.getOption("minuten").getAsInt(), event.getOption("grund").getAsString()));
            case "aufraeumen" -> answer(event, () -> moderation.purge(member, event.getGuildChannel(), event.getOption("anzahl").getAsInt(),
                    event.getOption("mitglied") == null ? null : event.getOption("mitglied").getAsUser()));
            default -> {
                return false;
            }
        }
        return true;
    }

    private void lookUp(SlashCommandInteractionEvent event) {
        EmbedBuilder embed = DiscordEmbeds.of(event.getJDA().getSelfUser(), settings.options().rgb());
        String wanted = event.getOption("suche").getAsString();
        String problem = null;
        try {
            problem = !wiki.open() ? "Das Wiki ist zurzeit geschlossen."
                    : wiki.show(embed, wanted) ? null : "Dazu steht nichts im Wiki. Versuch es mit einem kürzeren Wort oder einer Abkürzung.";
        } catch (RuntimeException e) {
            LOG.warn("Suche im Wiki fehlgeschlagen", e);
            problem = "Das hat nicht geklappt. Bitte sag dem Team Bescheid.";
        }
        if (problem == null) {
            event.replyEmbeds(embed.build()).setAllowedMentions(Set.of()).queue();
        } else {
            event.replyEmbeds(note(problem)).setEphemeral(true).queue();
        }
    }

    private void card(SlashCommandInteractionEvent event) {
        if (!settings.options().life().levels().on()) {
            event.replyEmbeds(note("Stufen sind auf diesem Server zurzeit abgeschaltet.")).setEphemeral(true).queue();
            return;
        }
        EmbedBuilder embed = new EmbedBuilder().setColor(settings.options().rgb());
        levels.card(embed, event.getOption("mitglied") == null ? event.getUser() : event.getOption("mitglied").getAsUser());
        event.replyEmbeds(embed.build()).queue();
    }

    private void best(SlashCommandInteractionEvent event) {
        String top = levels.top(false, 10);
        event.replyEmbeds(DiscordEmbeds.of(event.getJDA().getSelfUser(), settings.options().rgb()).setTitle("🏅 Bestenliste des Servers")
                .setDescription(top.isEmpty() ? "Noch hat niemand Punkte gesammelt." : top).build()).setAllowedMentions(Set.of()).queue();
    }

    private void poll(SlashCommandInteractionEvent event) {
        List<String> answers = Arrays.stream(event.getOption("antworten").getAsString().split("\\|")).map(String::strip).filter(a -> !a.isEmpty()).distinct().toList();
        if (!settings.options().life().polls() || answers.size() < 2 || answers.size() > 10 || answers.stream().anyMatch(a -> a.length() > 55)) {
            event.replyEmbeds(note(!settings.options().life().polls() ? "Umfragen sind zurzeit abgeschaltet."
                    : "Gib 2 bis 10 verschiedene Antworten mit je höchstens 55 Zeichen an, getrennt mit |.")).setEphemeral(true).queue();
            return;
        }
        long hours = event.getOption("stunden") == null ? 24 : event.getOption("stunden").getAsLong();
        MessagePollBuilder poll = new MessagePollBuilder(event.getOption("frage").getAsString()).setDuration(Duration.ofHours(hours))
                .setMultiAnswer(event.getOption("mehrfach") != null && event.getOption("mehrfach").getAsBoolean());
        answers.forEach(poll::addAnswer);
        event.reply(new MessageCreateBuilder().setPoll(poll.build()).build()).queue(null, e -> LOG.warn("Umfrage nicht gestartet: {}", e.getMessage()));
    }

    private static Optional<Topic> topic(Options options, String label) {
        return options.topics().stream().filter(t -> DiscordLayout.plain(t.label()).equals(DiscordLayout.plain(label))).findFirst();
    }

    private MessageEmbed note(String text) {
        return new EmbedBuilder().setColor(settings.options().rgb()).setDescription(text).build();
    }

    private void staff(ButtonInteractionEvent event, Member member, String id) {
        Optional<Modal> form = staffRoom.form(id);
        if (!crew.member(member)) {
            event.replyEmbeds(note("Das kann nur das Team.")).setEphemeral(true).queue();
        } else if (form.isPresent()) {
            event.replyModal(form.get()).queue();
        } else {
            answer(event, () -> staffRoom.pressed(member, id));
        }
    }

    /** Bestätigt sofort, denn Discord wartet nur drei Sekunden. {@code null} braucht keine Antwort mehr. */
    private void answer(IReplyCallback event, Supplier<String> work) {
        respond(event, () -> {
            String text = work.get();
            return text == null ? null : note(text);
        });
    }

    private void respond(IReplyCallback event, Supplier<MessageEmbed> work) {
        event.deferReply(true).queue();
        MessageEmbed embed;
        try {
            embed = work.get();
        } catch (ApiException e) {
            embed = note(e.getMessage());
        } catch (RuntimeException e) {
            LOG.warn("Discord-Anfrage fehlgeschlagen", e);
            embed = note("Das hat nicht geklappt. Bitte sag dem Team Bescheid.");
        }
        if (embed != null) {
            event.getHook().sendMessageEmbeds(embed).setAllowedMentions(Set.of()).queue(null, e -> LOG.warn("Discord-Antwort nicht zugestellt: {}", e.getMessage()));
        }
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    void tick() {
        if (retry && status == Status.ERROR) {
            restart();
        } else if (status == Status.ONLINE) {
            once(ticking, () -> {
                post();
                mirror();
                roles();
                guild().ifPresent(this::life);
            });
            alliances(null);
        }
    }

    /** Der Gruß zum Jahreswechsel soll nicht erst mit dem nächsten Takt kommen. */
    @Scheduled(cron = "1 0 0 1 1 *", zone = "Europe/Berlin")
    void midnight() {
        if (status == Status.ONLINE) {
            once(greeting, this::post);
        }
    }

    /** Derselbe Text wie im Pop-up. Hat das Team es gelöscht oder nur für einige gedacht, bleibt es auch hier still. */
    private void newYear(StandardGuildMessageChannel channel) {
        db.sql("SELECT new_year, title, text FROM popups WHERE new_year IS NOT NULL AND audience = 'ALL' AND start_at <= now() AND end_at > now() "
                        + "AND NOT EXISTS (SELECT 1 FROM discord_posts p WHERE p.kind = 'newYear' AND p.ref = new_year::text)")
                .query((rs, i) -> List.of(rs.getString(1), rs.getString(2), rs.getString(3))).list()
                .forEach(wish -> feeds.remember("newYear", wish.get(0), () -> send(channel, "🎆 " + wish.get(1), wish.get(2), null)));
    }

    /** Auch bei abgeschaltetem Bot. */
    @Scheduled(fixedDelay = 3_600_000, initialDelay = 60_000)
    void cleanup() {
        tickets.cleanup();
        moderation.cleanup();
        links.forgetCodes();
        games.cleanup();
        questions.cleanup();
        staffRoom.cleanup();
    }

    /** Was den Server lebendig hält. Scheitert eines, läuft der Rest trotzdem. */
    private void life(Guild guild) {
        for (Consumer<Guild> part : List.<Consumer<Guild>>of(rooms::sweep, levels::voices, games::tick, giveaways::tick, pulse::counters, creatorList::tick, siteList::tick, codes::tick, feedback::tick, ticketBoard::tick, staffRoom::tick, questions::tick, away::tick, this::week)) {
            try {
                part.accept(guild);
            } catch (RuntimeException e) {
                LOG.warn("Discord: {}", e.getMessage());
            }
        }
    }

    /** Montags ab 10 Uhr: die Besten der letzten Woche, danach beginnt die Zählung neu. */
    private void week(Guild guild) {
        ZonedDateTime now = ZonedDateTime.now(DiscordGames.ZONE);
        String week = now.get(IsoFields.WEEK_BASED_YEAR) + "-" + now.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
        List<String> known = db.sql("SELECT ref FROM discord_posts WHERE kind = 'week'").query(String.class).list();
        if (known.contains(week) || !known.isEmpty() && now.getDayOfWeek() == DayOfWeek.MONDAY && now.getHour() < 10) {
            return;
        }
        // Beim ersten Mal läuft die Woche schon, dann gibt es noch nichts zu ehren.
        if (known.isEmpty()) {
            posted("week", week);
            return;
        }
        String top = levels.top(true, 5);
        // Vor dem Senden: Lieber fehlt einmal die Ehrung, als dass die nächste zwei Wochen zählt.
        levels.newWeek(week);
        if (settings.options().life().weekly()) {
            target(guild, DiscordSetup.HALL).filter(StandardGuildMessageChannel::canTalk).ifPresent(channel -> send(channel, "🏆 Die Besten der Woche",
                    (top.isEmpty() ? "" : "**Hier auf Discord**\n" + top + "\n") + "**Im Spiel**\n" + links.ranking(), null));
        }
    }

    /** Startet ein Gewinnspiel im eigenen Kanal. */
    public DiscordGiveaways.Giveaway giveaway(DiscordGiveaways.Draft draft, long by) {
        DiscordGiveaways.check(draft);
        StandardGuildMessageChannel channel = target(connected(), DiscordSetup.GIVEAWAYS).filter(StandardGuildMessageChannel::canTalk)
                .orElseThrow(() -> ApiException.conflict("Der Kanal für Gewinnspiele fehlt noch. Lege ihn unter „Bot und Aufbau“ mit „Nur ergänzen“ an."));
        try {
            return giveaways.start(channel, draft, by);
        } catch (RuntimeException e) {
            LOG.warn("Gewinnspiel nicht gestartet: {}", e.getMessage());
            throw ApiException.conflict("Discord hat das Gewinnspiel nicht angenommen.");
        }
    }

    public DiscordGiveaways.Giveaway cancelGiveaway(long id) {
        return giveaways.cancel(guild().orElse(null), id);
    }

    /** Übernimmt neue Neuigkeiten und meldet eine neue Version des Spiels. Nie zweimal zugleich, sonst ginge eine Meldung doppelt hinaus. */
    void post() {
        postLock.lock();
        try {
            postNews();
        } finally {
            postLock.unlock();
        }
    }

    private void postNews() {
        Optional<Guild> guild = guild();
        if (guild.isEmpty()) {
            return;
        }
        Config config = settings.current();
        Options options = config.options();
        post(options.news(), guild.get(), DiscordSetup.NEWS, channel -> news(channel, config));
        post(true, guild.get(), DiscordSetup.NEWS, this::milestones);
        post(true, guild.get(), DiscordSetup.NEWS, this::newYear);
        post(options.releases(), guild.get(), DiscordSetup.UPDATES, this::release);
        // Wer nach dem Update noch keinen eigenen Kanal hat, liest es bei den Ankündigungen.
        post(options.events(), guild.get(), present(guild.get(), DiscordSetup.EVENTS), this::events);
        String major = present(guild.get(), DiscordSetup.GLOBALS);
        post(options.globals(), guild.get(), major, this::globals);
        // Jede für sich: Scheitert eine Meldung, gehen die anderen trotzdem hinaus.
        post(options.globals(), guild.get(), major, this::gatherings);
        post(options.globals(), guild.get(), major, this::openedAreas);
        post(options.ads(), guild.get(), DiscordSetup.ADS, channel -> {
            ads(channel);
            retrofit(channel);
        });
        // Ohne eigenen Kanal bleibt es still: Namen neuer Konten gehören nicht in die öffentlichen Ankündigungen.
        post(options.signups(), guild.get(), DiscordSetup.SIGNUPS, channel -> signups(channel, config));
        post(options.moderation(), guild.get(), DiscordSetup.MOD_LOG, this::waiting);
        applied(guild.get());
        if (options.tiktok().on() && !Instant.now().isBefore(tiktokNext)) {
            // Bis zum Ergebnis soll der nächste Takt nicht noch einmal nachsehen.
            tiktokNext = Instant.now().plus(Duration.ofMinutes(options.tiktok().minutes()));
            clips.execute(() -> tiktok(guild.get()));
        }
        instagram.tick(guild.get());
    }

    /** Sucht neue Videos und meldet sie, das älteste zuerst. */
    private void tiktok(Guild guild) {
        clipLock.lock();
        try {
            search(guild);
        } finally {
            clipLock.unlock();
        }
    }

    private void search(Guild guild) {
        int round = tiktokRound.get();
        Config config = settings.current();
        TikTok wanted = config.options().tiktok();
        if (!wanted.on()) {
            return;
        }
        String error = null;
        int failures = 0;
        Duration pause = Duration.ofMinutes(wanted.minutes());
        try {
            clips(guild, wanted);
        } catch (ApiException e) {
            // Daran ändert TikTok nichts. Sobald der Kanal da ist, geht es weiter.
            finish(round, e.getMessage(), 0, Duration.ofMinutes(1));
            return;
        }
        try {
            tiktokAt = Instant.now();
            List<Video> videos = tiktok.latest(wanted.account());
            tiktokVideos = videos;
            List<Video> fresh = new ArrayList<>(videos.stream().filter(v -> v.createdAt().isAfter(config.tiktokSince()) && !feeds.sent("tiktok", v.id())).toList());
            Collections.reverse(fresh);
            for (Video video : fresh) {
                if (tiktokRound.get() != round) {
                    // Inzwischen gelten andere Einstellungen.
                    return;
                }
                // Nach einer Pause kommen mehrere auf einmal, dann reicht eine Benachrichtigung.
                announce(clips(guild, wanted), wanted, video, video == fresh.get(fresh.size() - 1));
            }
        } catch (RuntimeException e) {
            LOG.warn("TikTok: {}", e.getMessage());
            error = e instanceof ApiException ? e.getMessage() : "Discord hat die Nachricht nicht angenommen.";
            // Lehnt TikTok ab, macht häufigeres Fragen es nur schlimmer.
            failures = Math.min(tiktokFailures + 1, 5);
            pause = Duration.ofMinutes(Math.max(wanted.minutes(), Math.min(MAX_WAIT_MINUTES, wanted.minutes() << failures)));
        }
        finish(round, error, failures, pause);
    }

    private void finish(int round, String error, int failures, Duration pause) {
        if (tiktokRound.get() == round) {
            tiktokError = error;
            tiktokFailures = failures;
            tiktokNext = Instant.now().plus(pause);
        }
    }

    /** Nach geänderten Einstellungen oder neuen Kanälen gleich wieder nachsehen. */
    private void resetTikTok() {
        tiktokRound.incrementAndGet();
        tiktokNext = Instant.MIN;
        tiktokError = null;
        tiktokFailures = 0;
    }

    private StandardGuildMessageChannel clips(Guild guild, TikTok wanted) {
        return feeds.channel(guild, DiscordSetup.TIKTOK, "tiktok", wanted.channel());
    }

    private void announce(StandardGuildMessageChannel channel, TikTok wanted, Video video, boolean notify) {
        feeds.send(channel, new DiscordClips.Notice("tiktok", video.id(), wanted.text(), video.title(), video.account(), video.createdAt(), video.link(),
                "Auf TikTok ansehen", tiktok.image(video).orElse(null)), notify ? wanted.ping() : "");
    }

    public TikTokState tiktokState() {
        Optional<Guild> guild = guild();
        TikTok wanted = settings.options().tiktok();
        return new TikTokState(tiktokAt, wanted.on() ? tiktokError : null,
                guild.map(g -> feeds.hint(g, wanted.ping())).orElse(null),
                tiktokVideos.stream().filter(v -> v.account().equalsIgnoreCase(wanted.account()))
                        .map(v -> new Clip(v.id(), v.title(), v.link(), v.createdAt(), feeds.sent("tiktok", v.id()))).toList(),
                guild.map(feeds::channels).orElse(List.of()));
    }

    /** Sofort nachsehen statt erst zur nächsten Runde. */
    public TikTokState tiktokCheck() {
        if (!settings.options().tiktok().on()) {
            throw ApiException.conflict("Schalte die Meldungen zuerst ein und speichere.");
        }
        Guild guild = connected();
        lockClips();
        try {
            search(guild);
        } finally {
            clipLock.unlock();
        }
        return tiktokState();
    }

    /** Meldet ein bestimmtes Video, auch ein älteres oder schon gemeldetes. */
    public TikTokState tiktokPost(String link) {
        Guild guild = connected();
        TikTok wanted = settings.options().tiktok();
        StandardGuildMessageChannel channel = clips(guild, wanted);
        Video video = tiktok.byLink(link);
        lockClips();
        try {
            announce(channel, wanted, video, true);
        } catch (RuntimeException e) {
            LOG.warn("TikTok nicht gemeldet: {}", e.getMessage());
            throw ApiException.conflict("Discord hat die Nachricht nicht angenommen.");
        } finally {
            clipLock.unlock();
        }
        return tiktokState();
    }

    /** Der Webserver bricht nach 30 Sekunden ab, so lange darf niemand warten. */
    private void lockClips() {
        try {
            if (clipLock.tryLock(3, TimeUnit.SECONDS)) {
                return;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        throw ApiException.conflict("Der Bot sieht gerade nach neuen Videos. Versuche es gleich noch einmal.");
    }

    public DiscordInstagram.State instagramState() {
        return instagram.state(guild());
    }

    public DiscordInstagram.State instagramCheck() {
        return instagram.checkNow(connected());
    }

    public DiscordInstagram.State instagramPost(String id) {
        return instagram.publish(connected(), id);
    }

    private Guild connected() {
        return guild().orElseThrow(() -> ApiException.conflict("Der Bot ist nicht verbunden."));
    }

    private List<Server> channels(Guild guild) {
        return guild.getTextChannels().stream().filter(c -> c.canTalk() && !tickets.isTicket(c.getIdLong()))
                .map(c -> new Server(c.getId(), c.getName())).toList();
    }

    /** Scheitert eine Art von Meldung, kommen die anderen trotzdem an. */
    private void post(boolean on, Guild guild, String key, Consumer<StandardGuildMessageChannel> action) {
        try {
            if (on) {
                target(guild, key).ifPresent(action);
            }
        } catch (RuntimeException e) {
            LOG.warn("Meldung an Discord fehlgeschlagen: {}", e.getMessage());
        }
    }

    private String present(Guild guild, String key) {
        return target(guild, key).isPresent() ? key : DiscordSetup.NEWS;
    }

    /** Kann ein Verbund gerade Werbung schalten? */
    boolean takesAds() {
        return ads.enabled() && online() && settings.options().ads()
                && guild().flatMap(g -> target(g, DiscordSetup.ADS)).filter(StandardGuildMessageChannel::canTalk).isPresent();
    }

    /** Die erste Nachricht soll nicht erst mit der nächsten Runde kommen. */
    void adsChanged() {
        worker.execute(() -> guild().ifPresent(g -> post(settings.options().ads(), g, DiscordSetup.ADS, this::ads)));
    }

    private void ads(StandardGuildMessageChannel channel) {
        for (AllianceAds.Ad ad : ads.due()) {
            if (!ads.claim(ad)) {
                continue;
            }
            try {
                advertise(channel, ad);
            } catch (RuntimeException e) {
                LOG.warn("Werbung {} nicht gesendet: {}", ad.id(), e.getMessage());
                ads.failed(ad);
            }
        }
    }

    private void advertise(StandardGuildMessageChannel channel, AllianceAds.Ad ad) {
        Optional<String> url = address.url();
        send(channel, "📣 " + ad.alliance() + " [" + ad.tag() + "]", ad.text() + AD_FOOT + ad.members()
                + (ad.members() == 1 ? " Mitglied" : " Mitglieder") + "** · Beitreten: "
                + (url.isPresent() ? "Knopf unter dieser Nachricht" : "im Spiel unter „Verbund“ nach **" + ad.tag() + "** suchen"), null,
                url.map(u -> joinButton(u, ad.allianceId())).orElse(null));
    }

    private static Button joinButton(String url, long allianceId) {
        return Button.link(url + "/?verbund=" + allianceId, "🤝 Verbund beitreten");
    }

    /**
     * Gibt früher gesendeter Werbung den Knopf zum Beitreten, je Kanal und Adresse des Spiels einmal. Welcher Verbund gemeint
     * ist, sagt der gebuchte Text, denn Name und Kürzel können sich seitdem geändert haben.
     */
    private void retrofit(StandardGuildMessageChannel channel) {
        Optional<String> url = address.url();
        String ref = channel.getId() + " " + url.orElse("");
        if (url.isEmpty() || db.sql("SELECT EXISTS (SELECT 1 FROM discord_posts WHERE kind = 'ad-buttons' AND ref = :ref)")
                .param("ref", ref).query(Boolean.class).single()) {
            return;
        }
        Map<String, Long> booked = new HashMap<>();
        db.sql("SELECT text, alliance_id FROM alliance_ads ORDER BY id").query(rs -> {
            booked.put(DiscordIcons.same(rs.getString("text")), rs.getLong("alliance_id"));
        });
        long self = channel.getJDA().getSelfUser().getIdLong();
        channel.getIterableHistory().stream().limit(AD_HISTORY).filter(m -> m.getAuthor().getIdLong() == self && m.getEmbeds().size() == 1)
                .forEach(message -> {
                    String text = DiscordIcons.same(message.getEmbeds().get(0).getDescription());
                    int foot = text == null ? -1 : text.lastIndexOf(AD_FOOT);
                    Long alliance = foot < 0 ? null : booked.get(text.substring(0, foot));
                    if (alliance != null) {
                        message.editMessageComponents(ActionRow.of(joinButton(url.get(), alliance)))
                                .queue(null, e -> LOG.warn("Werbung ohne Knopf geblieben: {}", e.getMessage()));
                    }
                });
        posted("ad-buttons", ref);
    }

    private void events(StandardGuildMessageChannel channel) {
        record Event(long id, String name, String description, Instant start, Instant end, int credits, int discount, int rate,
                     int goal, long reward) {
        }
        db.sql("SELECT * FROM events e WHERE start_at <= now() AND end_at > now() AND NOT EXISTS (SELECT 1 FROM discord_posts p "
                        + "WHERE p.kind = 'event-start' AND p.ref = e.id::text) ORDER BY start_at LIMIT 5")
                .query((rs, i) -> new Event(rs.getLong("id"), rs.getString("name"), rs.getString("description"),
                        Sql.instant(rs, "start_at"), Sql.instant(rs, "end_at"), rs.getInt("credits_percent"),
                        rs.getInt("discount_percent"), rs.getInt("rate_percent"), rs.getInt("goal"), rs.getLong("reward_credits")))
                .list().forEach(e -> {
                    List<String> facts = new ArrayList<>();
                    if (e.credits > 0) {
                        facts.add("💰 " + e.credits + " % mehr Credits für Einsätze");
                    }
                    if (e.discount > 0) {
                        facts.add("🏷️ " + e.discount + " % Rabatt");
                    }
                    if (e.rate > 0) {
                        facts.add("🚨 " + e.rate + " % mehr Einsätze");
                    }
                    if (e.goal > 0) {
                        facts.add("🎯 Ziel: " + e.goal + " Einsätze, Belohnung " + number(e.reward) + " Credits");
                    }
                    facts.add("⏳ Endet " + stamp(e.end));
                    send(channel, "🎉 " + e.name + " hat begonnen", (e.description + "\n\n" + String.join("\n", facts)).strip(),
                            DiscordSetup.PING_EVENTS);
                    posted("event-start", String.valueOf(e.id));
                });
        // Nur was der Bot auch angekündigt hat, sonst meldete er nach einem Ausfall längst Vergangenes.
        db.sql("SELECT id, name FROM events e WHERE end_at <= now() AND EXISTS (SELECT 1 FROM discord_posts p WHERE "
                        + "p.kind = 'event-start' AND p.ref = e.id::text) AND NOT EXISTS (SELECT 1 FROM discord_posts p WHERE "
                        + "p.kind = 'event-end' AND p.ref = e.id::text) ORDER BY end_at LIMIT 5")
                .query((rs, i) -> Map.entry(rs.getLong(1), rs.getString(2))).list().forEach(e -> {
                    send(channel, "🏁 " + e.getValue() + " ist vorbei", "Danke an alle, die mitgemacht haben!", null);
                    posted("event-end", String.valueOf(e.getKey()));
                });
    }

    private void globals(StandardGuildMessageChannel channel) {
        record Global(long id, String keyword, String description, String address, long credits, Instant expires, boolean success,
                      long players, long units, Instant created, Instant finished) {
        }
        String select = """
                SELECT m.*, h.players, h.units FROM missions m CROSS JOIN LATERAL (
                    SELECT count(DISTINCT v.user_id) AS players, count(*) AS units
                    FROM mission_vehicles a JOIN vehicles v ON v.id = a.vehicle_id
                    WHERE a.mission_id = m.id AND a.arrive_at <= m.finished_at
                        AND a.released_at >= m.finished_at - interval '10 seconds') h
                WHERE m.global AND m.special IS DISTINCT FROM 'TEST'
                """;
        RowMapper<Global> row = (rs, i) -> new Global(rs.getLong("id"), rs.getString("keyword"), rs.getString("description"),
                rs.getString("address"), rs.getLong("credits"), Sql.instant(rs, "expires_at"), "DONE".equals(rs.getString("state")),
                rs.getLong("players"), rs.getLong("units"), Sql.instant(rs, "created_at"), Sql.instant(rs, "finished_at"));
        db.sql(select + "AND m.state = 'OPEN' AND NOT EXISTS (SELECT 1 FROM discord_posts p WHERE p.kind = 'global-start' "
                + "AND p.ref = m.id::text) ORDER BY m.id LIMIT 5").query(row).list().forEach(m -> {
                    send(channel, "🌍 Großschadenslage: " + m.keyword, m.description + "\n\n📍 " + m.address
                            + "\n💰 Zusammen rund " + number(m.credits) + " Credits, geteilt nach eingesetzten Fahrzeugen"
                            + "\n⏳ Spätestens vorbei " + stamp(m.expires)
                            + "\n\nAlle Spieler können jetzt gemeinsam alarmieren, egal aus welchem Verbund.", DiscordSetup.PING_GLOBALS);
                    posted("global-start", String.valueOf(m.id));
                });
        db.sql(select + "AND m.state <> 'OPEN' AND EXISTS (SELECT 1 FROM discord_posts p WHERE p.kind = 'global-start' "
                + "AND p.ref = m.id::text) AND NOT EXISTS (SELECT 1 FROM discord_posts p WHERE p.kind = 'global-end' "
                + "AND p.ref = m.id::text) ORDER BY m.id LIMIT 5").query(row).list().forEach(m -> {
                    long minutes = Math.max(1, Duration.between(m.created, m.finished).toMinutes());
                    send(channel, (m.success ? "✅ Geschafft: " : "⛔ Beendet: ") + m.keyword, m.success
                            ? "Die Lage ist nach " + (minutes < 60 ? minutes + " min" : minutes / 60 + " h " + minutes % 60 + " min")
                            + " abgearbeitet." + (m.players == 0 ? "" : "\n\n👥 " + number(m.players) + " Spieler mit " + number(m.units)
                            + " Fahrzeugen\n💰 " + number(m.credits) + " Credits verteilt\n\nDanke an alle Beteiligten!")
                            : "Die Lage ist vorbei, ohne dass sie abgearbeitet war. Bei der nächsten zählt jedes Fahrzeug.", null);
                    posted("global-end", String.valueOf(m.id));
                });
        deletedGlobals(channel);
    }

    /** Einmal je geplanter Lage, sobald ihre Vorlaufzeit beginnt, auch wenn ihr Raum schon lange offen ist. */
    private void gatherings(StandardGuildMessageChannel channel) {
        record Gathering(long deployment, long area, String title, String name, String address, Instant start) {
        }
        db.sql("""
                        SELECT d.id, d.title, d.run_at, s.id AS area, s.name, s.address
                        FROM staging_links l JOIN staging_areas s ON s.id = l.staging_id JOIN deployments d ON d.id = l.deployment_id
                        WHERE l.announced_at IS NOT NULL AND l.mission_id IS NULL AND d.state = 'PLANNED'
                            AND d.request_json ->> 'special' IS DISTINCT FROM 'TEST'
                            AND NOT EXISTS (SELECT 1 FROM discord_posts p WHERE p.kind = 'staging-open' AND p.ref = 'lage:' || d.id)
                        ORDER BY d.run_at, d.id LIMIT 5""")
                .query((rs, i) -> new Gathering(rs.getLong("id"), rs.getLong("area"), rs.getString("title"), rs.getString("name"),
                        rs.getString("address"), Sql.instant(rs, "run_at")))
                .list().forEach(g -> {
                    send(channel, "🚩 Bereitstellungsraum offen: " + g.title, "Bald beginnt eine globale Großschadenslage für alle Spieler. Ab sofort könnt ihr "
                            + "Fahrzeuge in den Bereitstellungsraum alarmieren, egal wie weit eure Wachen entfernt sind. Du findest ihn im Spiel unter „Wachen“ "
                            + "und auf der Karte.\n\n🚒 " + g.name + "\n📍 " + g.address + "\n⏳ Die globale Großschadenslage beginnt " + stamp(g.start),
                            DiscordSetup.PING_GLOBALS);
                    posted("staging-open", "lage:" + g.deployment);
                    // Damit ist auch der Raum selbst gemeldet.
                    posted("staging-open", "area:" + g.area);
                });
    }

    /** Räume, die das Team ohne geplante Lage öffnet, einmal je Raum. Läuft die Lage schon, hat ihr Beginn die Rolle gerade erst erwähnt. */
    private void openedAreas(StandardGuildMessageChannel channel) {
        record Opened(long id, String name, String address) {
        }
        db.sql("""
                        SELECT s.id, s.name, s.address FROM staging_areas s
                        WHERE s.user_id IS NULL AND s.opens_at <= now()
                            AND (s.keep AND NOT EXISTS (SELECT 1 FROM staging_links l WHERE l.staging_id = s.id)
                                OR EXISTS (SELECT 1 FROM staging_links l JOIN missions m ON m.id = l.mission_id
                                    WHERE l.staging_id = s.id AND m.state = 'OPEN' AND m.special IS DISTINCT FROM 'TEST'))
                            AND NOT EXISTS (SELECT 1 FROM discord_posts p WHERE p.kind = 'staging-open' AND p.ref = 'area:' || s.id)
                        ORDER BY s.id LIMIT 5""")
                .query((rs, i) -> new Opened(rs.getLong("id"), rs.getString("name"), rs.getString("address")))
                .list().forEach(a -> {
                    send(channel, "🚩 Bereitstellungsraum offen: " + a.name, "Ab sofort könnt ihr Fahrzeuge dorthin alarmieren, egal wie weit eure Wachen "
                            + "entfernt sind. Du findest ihn im Spiel unter „Wachen“ und auf der Karte.\n\n📍 " + a.address, null);
                    posted("staging-open", "area:" + a.id);
                });
    }

    /** Vom Team gelöschte Lagen hinterlassen sonst eine Ankündigung ohne Ende. */
    private void deletedGlobals(StandardGuildMessageChannel channel) {
        db.sql("SELECT p.ref FROM discord_posts p WHERE p.kind = 'global-start' AND NOT EXISTS (SELECT 1 FROM missions m "
                        + "WHERE m.id::text = p.ref) AND NOT EXISTS (SELECT 1 FROM discord_posts e WHERE e.kind = 'global-end' "
                        + "AND e.ref = p.ref) LIMIT 5").query(String.class).list().forEach(ref -> {
                    send(channel, "⛔ Beendet", "Das Team hat die letzte Großschadenslage beendet.", null);
                    posted("global-end", ref);
                });
    }

    private static String number(long value) {
        return NumberFormat.getIntegerInstance(Locale.GERMANY).format(value);
    }

    /** Zeigt jedem die Zeit in seiner Zeitzone. */
    private static String stamp(Instant at) {
        return "<t:" + at.getEpochSecond() + ":R>, <t:" + at.getEpochSecond() + ":f>";
    }

    private Optional<StandardGuildMessageChannel> target(Guild guild, String key) {
        return settings.channel(guild, key);
    }

    private void news(StandardGuildMessageChannel channel, Config config) {
        record Article(long id, String title, String text) {
        }
        db.sql("SELECT id, title, text FROM news n WHERE published_at > :since AND on_site AND NOT EXISTS (SELECT 1 FROM discord_posts p "
                        + "WHERE p.kind = 'news' AND p.ref = n.id::text) ORDER BY published_at LIMIT 5")
                .param("since", java.sql.Timestamp.from(config.postsSince()))
                .query((rs, i) -> new Article(rs.getLong(1), rs.getString(2), rs.getString(3))).list().forEach(a -> {
                    send(channel, "📢 " + a.title, a.text, DiscordSetup.PING_NEWS, press.articleLink(a.id).map(u -> Button.link(u, "Auf der Website lesen")).orElse(null));
                    posted("news", String.valueOf(a.id));
                });
    }

    /** Dank für einen erreichten Meilenstein, solange sich die Belohnung noch abholen lässt. */
    private void milestones(StandardGuildMessageChannel channel) {
        if (!milestones.enabled() || !milestones.plan().discord()) {
            return;
        }
        record Party(long id, long reward) {
        }
        db.sql("SELECT m.id, m.reward_id FROM milestones m JOIN special_rewards s ON s.id = m.reward_id WHERE NOT m.skipped AND s.end_at > now() "
                        + "AND NOT EXISTS (SELECT 1 FROM discord_posts p WHERE p.kind = 'milestone' AND p.ref = m.id::text) ORDER BY m.id LIMIT 5")
                .query((rs, i) -> new Party(rs.getLong(1), rs.getLong(2))).list().forEach(party -> rewards.find(party.reward).ifPresent(special -> {
                    List<String> gifts = new ArrayList<>();
                    if (special.credits() > 0) {
                        gifts.add("💰 " + number(special.credits()) + " Credits");
                    }
                    special.boosters().forEach(b -> gifts.add("⚡ " + b.label()));
                    String text = special.text() + "\n\n### Als Dankeschön für alle Spieler\n" + String.join("\n", gifts)
                            + "\n\nHol dir deine Belohnung im Spiel unter „Belohnungen“ → „Boni“. Sie läuft ab " + stamp(special.endAt());
                    feeds.remember("milestone", String.valueOf(party.id),
                            () -> send(channel, "🎉 Danke! " + special.title(), text, DiscordSetup.PING_NEWS));
                }));
    }

    /** Die Meldung kommt sofort, der Minutentakt holt nach, was der Bot verpasst hat. */
    @TransactionalEventListener
    void registered(UserRegistered event) {
        if (online()) {
            worker.execute(() -> {
                Config config = settings.current();
                guild().ifPresent(g -> post(config.options().signups(), g, DiscordSetup.SIGNUPS, channel -> signups(channel, config)));
            });
        }
    }

    @TransactionalEventListener
    void waiting(ModerationWaiting event) {
        tellTeam();
    }

    @TransactionalEventListener
    void applied(ApplicationReceived event) {
        tellTeam();
    }

    private void tellTeam() {
        if (online()) {
            worker.execute(() -> guild().ifPresent(g -> {
                post(settings.options().moderation(), g, DiscordSetup.MOD_LOG, this::waiting);
                applied(g);
            }));
        }
    }

    /** Den Kanal liest das ganze Team. Um wen es bei Meldungen zu Teammitgliedern geht und was gemeldet wurde, steht nur im Admin-Bereich. */
    private void waiting(StandardGuildMessageChannel channel) {
        moderationNews.unposted().forEach(item -> {
            boolean open = item.kind().submitted || item.role() == de.leitstellelive.users.Role.PLAYER;
            String text = (!open ? "Es geht um ein Teammitglied." : item.pack() == null ? "Spieler: **" + MarkdownSanitizer.escape(item.subject()) + "**"
                    : "**" + MarkdownSanitizer.escape(item.pack()) + "** von **" + MarkdownSanitizer.escape(item.subject()) + "**")
                    + "\n\n🕒 " + stamp(item.at());
            Button button = address.known().map(url -> Button.link(url.replaceAll("/+$", "") + "/admin/moderation", "Zur Moderation")).orElse(null);
            feeds.remember("moderation", String.valueOf(item.id()), () -> send(channel, "🛡️ " + item.kind().title, text, "crew:" + DiscordCrew.MOD, button));
        });
    }

    /** Neue Bewerbungen stehen in der Teamzentrale, ohne sie bei der Moderation. */
    private void applied(Guild guild) {
        boolean own = staffRoom.channel(guild, DiscordStaffRoom.APPLICATIONS).isPresent();
        post(own || settings.options().moderation(), guild, own ? DiscordStaffRoom.APPLICATIONS : DiscordSetup.MOD_LOG, this::applied);
    }

    private void applied(StandardGuildMessageChannel channel) {
        // Wer sich bewirbt, steht nur im Admin-Bereich. Den Kanal liest das ganze Team, und von hier löscht das Spiel nichts mehr.
        applications.unposted().forEach(a -> feeds.remember("application", String.valueOf(a.id()), () -> send(channel, "📝 Neue Bewerbung für das Team",
                "Posten: **" + MarkdownSanitizer.escape(a.post()) + "**\n\n🕒 " + stamp(a.at()), null,
                address.known().map(url -> Button.link(url.replaceAll("/+$", "") + "/admin/bewerbungen", "Zu den Bewerbungen")).orElse(null))));
    }

    private void signups(StandardGuildMessageChannel channel, Config config) {
        record Signup(long id, String name, Instant at, long number) {
        }
        db.sql("SELECT u.id, u.name, u.created_at, (SELECT count(*) FROM users a WHERE a.role = 'PLAYER' AND NOT a.social AND a.id <= u.id) FROM users u "
                        + "WHERE u.role = 'PLAYER' AND NOT u.social AND u.created_at > :since AND NOT EXISTS (SELECT 1 FROM discord_posts p "
                        + "WHERE p.kind = 'signup' AND p.ref = u.id::text) ORDER BY u.id LIMIT 10")
                .param("since", java.sql.Timestamp.from(config.signupsSince()))
                .query((rs, i) -> new Signup(rs.getLong(1), rs.getString(2), Sql.instant(rs, "created_at"), rs.getLong(4))).list().forEach(s -> {
                    String text = "**" + MarkdownSanitizer.escape(s.name) + "** ist neu im Spiel.\n\n🕒 " + stamp(s.at)
                            + "\n👥 Damit sind es " + number(s.number) + " Spieler";
                    feeds.remember("signup", String.valueOf(s.id), () -> send(channel, "🆕 Neue Registrierung", text, null));
                });
    }

    /** Beim ersten Mal merkt sich der Bot nur die Version, sonst meldete er eine alte als neu. */
    private void release(StandardGuildMessageChannel channel) {
        List<String> known = db.sql("SELECT ref FROM discord_posts WHERE kind = 'release'").query(String.class).list();
        if (known.contains(version)) {
            return;
        }
        // Übersprungene Versionen stehen mit in der Meldung, denn für sie gab es keine eigene.
        known.stream().max(ReleaseCheck::compare).ifPresent(last -> {
            List<String> parts = Changelog.split(Changelog.forPlayers(Changelog.join(Changelog.between(Changelog.read(), last, version))), 4000);
            feeds.remember("release", version, () -> send(channel, "🚀 Version " + version + " ist da", parts.get(0), DiscordSetup.PING_UPDATES,
                    press.updateLink(version).map(u -> Button.link(u, "Alle Änderungen auf der Website")).orElse(null)));
            for (int i = 1; i < Math.min(parts.size(), RELEASE_PARTS); i++) {
                send(channel, "Version " + version + ", Teil " + (i + 1), parts.get(i), null);
            }
            if (parts.size() > RELEASE_PARTS) {
                send(channel, "Und noch mehr", "Seit der letzten Meldung hat sich so viel geändert, dass hier nur die neuesten Versionen stehen.", null);
            }
        });
        posted("release", version);
    }

    private void send(StandardGuildMessageChannel channel, String title, String text, String ping) {
        send(channel, title, text, ping, null);
    }

    /** @param button steht unter der Nachricht, {@code null} für keinen */
    private void send(StandardGuildMessageChannel channel, String title, String text, String ping, Button button) {
        String mention = ping == null ? "" : ping.startsWith("crew:") ? crew.mention(channel.getGuild(), ping.substring("crew:".length()))
                : settings.object(channel.getGuild().getIdLong(), ping).stream().mapToObj(id -> "<@&" + id + ">").findFirst().orElse("");
        // Eine Erwähnung benachrichtigt nur außerhalb der Embeds.
        channel.sendMessage(mention).addEmbeds(DiscordEmbeds.of(channel.getJDA().getSelfUser(), settings.options().rgb())
                .setTitle(DiscordTickets.cut(title, 250)).setTimestamp(Instant.now())
                .setDescription(DiscordTickets.cut(text, 4000)).build()).setComponents(button == null ? List.of() : List.of(ActionRow.of(button)))
                .setAllowedMentions(Set.of(Message.MentionType.ROLE)).complete();
    }

    private void posted(String kind, String ref) {
        db.sql("INSERT INTO discord_posts (kind, ref) VALUES (:kind, :ref) ON CONFLICT DO NOTHING").param("kind", kind)
                .param("ref", ref).update();
    }
}
