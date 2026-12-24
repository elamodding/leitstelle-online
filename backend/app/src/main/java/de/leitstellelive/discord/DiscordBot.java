package de.leitstellelive.discord;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.discord.DiscordSettings.Config;
import de.leitstellelive.discord.DiscordSettings.Options;
import de.leitstellelive.discord.DiscordSettings.Topic;
import de.leitstellelive.realtime.Presence;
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
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.middleman.StandardGuildMessageChannel;
import net.dv8tion.jda.api.events.channel.ChannelDeleteEvent;
import net.dv8tion.jda.api.events.guild.GuildJoinEvent;
import net.dv8tion.jda.api.events.guild.GuildReadyEvent;
import net.dv8tion.jda.api.events.interaction.ModalInteractionEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.interaction.component.ButtonInteractionEvent;
import net.dv8tion.jda.api.events.session.ReadyEvent;
import net.dv8tion.jda.api.events.session.ShutdownEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.callbacks.IReplyCallback;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.requests.RestConfig;
import net.dv8tion.jda.api.utils.ConcurrentSessionController;
import net.dv8tion.jda.api.utils.cache.CacheFlag;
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
     * @param servers  Server, auf denen der Bot ist
     * @param server   der gewählte Server
     * @param ready    der Server ist eingerichtet
     * @param progress Schritte der letzten Einrichtung
     */
    public record State(Status status, String error, String name, String invite, boolean content, List<Server> servers,
                        String server, boolean ready, boolean running, List<String> progress) {
    }

    /** Antwort von Discord auf die Frage, zu welcher Anwendung der Token gehört. */
    public record Application(String id, String name, boolean content) {
    }

    private static final Logger LOG = LoggerFactory.getLogger(DiscordBot.class);
    private static final String BUILDING = "Der Server wird gerade eingerichtet. Bitte versuch es in ein paar Minuten noch einmal.";
    /** GATEWAY_MESSAGE_CONTENT und GATEWAY_MESSAGE_CONTENT_LIMITED. */
    private static final long CONTENT_FLAGS = 1 << 18 | 1 << 19;

    private final DiscordSettings settings;
    private final DiscordTickets tickets;
    private final JdbcClient db;
    private final Presence presence;
    private final ReleaseCheck releases;
    private final ObjectMapper mapper;
    private final String url;
    private final String gateway;
    private final String version;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    /** Verbinden, einrichten und Meldungen nacheinander. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> daemon(r, "discord"));
    private final ExecutorService events = Executors.newFixedThreadPool(8, r -> daemon(r, "discord-ereignis"));
    private final AtomicBoolean running = new AtomicBoolean();
    private final List<String> progress = new CopyOnWriteArrayList<>();

    private volatile JDA jda;
    private volatile Application application;
    private volatile Status status = Status.OFF;
    private volatile String error;
    /** Nach einem Ausfall noch einmal versuchen, bei einem falschen Token nicht. */
    private volatile boolean retry;

    DiscordBot(DiscordSettings settings, DiscordTickets tickets, JdbcClient db, Presence presence, ReleaseCheck releases,
               ObjectMapper mapper, @Value("${app.discord-url}") String url,
               @Value("${app.discord-gateway}") String gateway, @Value("${app.version}") String version) {
        this.settings = settings;
        this.tickets = tickets;
        this.db = db;
        this.presence = presence;
        this.releases = releases;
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
                        + Permission.getRaw(DiscordSetup.INVITED), app != null && app.content, servers,
                guild.map(Guild::getId).orElse(null),
                guild.isPresent() && settings.object(guild.get().getIdLong(), "text:welcome").isPresent(),
                running.get(), List.copyOf(progress));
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
                        (app.path("flags").asLong() & CONTENT_FLAGS) != 0);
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
            jda = JDABuilder.createLight(config.token(), List.of()).setRestConfig(new RestConfig().setBaseUrl(url + "/v10/"))
                    .enableCache(CacheFlag.MEMBER_OVERRIDES).setEventPool(events).setEnableShutdownHook(false)
                    .setSessionController(new ConcurrentSessionController() {
                        @Override
                        public String getGateway() {
                            return gateway;
                        }
                    }).addEventListeners(this).build();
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
    }

    private void disconnect() {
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
        try {
            worker.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        disconnect();
        events.shutdownNow();
    }

    /** Der gewählte Server, ohne Wahl der einzige. */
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
     * @param reset  vorher alle Kanäle und Rollen des Servers löschen
     * @param server der Server, den das Teammitglied beim Bestätigen gesehen hat, nur für {@code reset} nötig
     * @param start  läuft vor der ersten Änderung, schlägt es fehl, passiert nichts
     */
    public void setup(boolean reset, String server, Consumer<Server> start) {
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
                new DiscordSetup(guild, settings, settings.current().options(), reset, progress::add).run();
            } catch (IllegalStateException e) {
                progress.add(e.getMessage());
            } catch (RuntimeException e) {
                LOG.warn("Discord-Einrichtung abgebrochen", e);
                progress.add("Abgebrochen: " + e.getMessage() + " Du kannst die Einrichtung einfach noch einmal starten.");
            } finally {
                running.set(false);
            }
        });
    }

    @Override
    public void onReady(ReadyEvent event) {
        if (event.getJDA() == jda) {
            error = null;
            status = Status.ONLINE;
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
        tickets.reconcile(guild);
        guild.updateCommands().addCommands(
                Commands.slash("status", "Zeigt, was im Spiel gerade los ist"),
                Commands.slash("ticket-hinzufuegen", "Team: nimmt ein Mitglied in dieses Ticket auf")
                        .addOption(OptionType.USER, "mitglied", "Wer soll mitlesen?", true),
                Commands.slash("ticket-entfernen", "Team: nimmt ein Mitglied aus diesem Ticket")
                        .addOption(OptionType.USER, "mitglied", "Wer soll gehen?", true),
                Commands.slash("ticket-schliessen", "Schließt dieses Ticket")).queue(null,
                e -> LOG.warn("Discord nimmt die Befehle nicht an: {}", e.getMessage()));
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
    }

    @Override
    public void onButtonInteraction(ButtonInteractionEvent event) {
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
        } else if (id.startsWith("role:")) {
            answer(event, () -> toggle(event.getGuild(), member, options, id.substring("role:".length())));
        }
    }

    private void askToClose(ButtonInteractionEvent event, Member member) {
        if (tickets.mayClose(member, event.getChannel().getIdLong())) {
            event.replyModal(tickets.closing()).queue();
        } else {
            event.replyEmbeds(note("Das können nur das Team und wer das Ticket eröffnet hat.")).setEphemeral(true).queue();
        }
    }

    private String toggle(Guild guild, Member member, Options options, String name) {
        String key = DiscordLayout.plain(name);
        OptionalLong current = settings.object(guild.getIdLong(), "role:" + key);
        OptionalLong id = current.isPresent() ? current : settings.object(guild.getIdLong(), "role:" + name);
        Role role = options.picks().stream().anyMatch(p -> p.key().equals(key)) && id.isPresent() ? guild.getRoleById(id.getAsLong()) : null;
        // Hat jemand der Rolle inzwischen Rechte gegeben, darf sie sich niemand mehr selbst nehmen.
        if (role == null || !DiscordSetup.harmless(role, settings)) {
            return "Diese Rolle steht nicht mehr zur Wahl.";
        }
        if (member.getUnsortedRoles().contains(role)) {
            guild.removeRoleFromMember(member, role).complete();
            return "Die Rolle „" + role.getName() + "“ hast du abgegeben.";
        }
        guild.addRoleToMember(member, role).complete();
        return "Du hast jetzt die Rolle „" + role.getName() + "“.";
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
            answer(event, () -> running.get() ? BUILDING : topic(options, id.substring("ticket:new:".length())).map(t -> tickets.create(event.getGuild(),
                    member, options, t.label(), event.getValue("subject").getAsString(), event.getValue("text").getAsString()))
                    .orElse("Dieses Thema gibt es nicht mehr."));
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
        if (event.getName().equals("status")) {
            long missions = db.sql("SELECT count(*) FROM missions WHERE state = 'OPEN'").query(Long.class).single();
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
        if (event.getName().equals("ticket-schliessen")) {
            close(event, member, channel, "");
        } else {
            answer(event, () -> tickets.share(member, channel, event.getOption("mitglied").getAsMember(),
                    event.getName().equals("ticket-hinzufuegen")));
        }
    }

    private static Optional<Topic> topic(Options options, String label) {
        return options.topics().stream().filter(t -> DiscordLayout.plain(t.label()).equals(DiscordLayout.plain(label))).findFirst();
    }

    private MessageEmbed note(String text) {
        return new EmbedBuilder().setColor(settings.options().rgb()).setDescription(text).build();
    }

    /** Bestätigt sofort, denn Discord wartet nur drei Sekunden. {@code null} braucht keine Antwort mehr. */
    private void answer(IReplyCallback event, Supplier<String> work) {
        event.deferReply(true).queue();
        String text;
        try {
            text = work.get();
        } catch (RuntimeException e) {
            LOG.warn("Discord-Anfrage fehlgeschlagen", e);
            text = "Das hat nicht geklappt. Bitte sag dem Team Bescheid.";
        }
        if (text != null) {
            event.getHook().sendMessageEmbeds(note(text)).setAllowedMentions(Set.of()).queue(null, e -> LOG.warn("Discord-Antwort nicht zugestellt: {}", e.getMessage()));
        }
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    void tick() {
        if (retry && status == Status.ERROR) {
            restart();
        } else if (status == Status.ONLINE) {
            worker.execute(this::post);
        }
    }

    /** Auch bei abgeschaltetem Bot. */
    @Scheduled(fixedDelay = 3_600_000, initialDelay = 60_000)
    void cleanup() {
        tickets.cleanup();
    }

    /** Übernimmt neue Neuigkeiten und meldet eine neue Version des Spiels. */
    void post() {
        Optional<Guild> guild = guild();
        if (guild.isEmpty()) {
            return;
        }
        try {
            Config config = settings.current();
            if (config.options().news()) {
                target(guild.get(), DiscordSetup.NEWS).ifPresent(channel -> news(channel, config));
            }
            if (config.options().releases()) {
                target(guild.get(), DiscordSetup.UPDATES).ifPresent(this::release);
            }
        } catch (RuntimeException e) {
            LOG.warn("Meldung an Discord fehlgeschlagen: {}", e.getMessage());
        }
    }

    private Optional<StandardGuildMessageChannel> target(Guild guild, String key) {
        OptionalLong id = settings.object(guild.getIdLong(), key);
        return id.isPresent() ? Optional.ofNullable(guild.getChannelById(StandardGuildMessageChannel.class,
                id.getAsLong())) : Optional.empty();
    }

    private void news(StandardGuildMessageChannel channel, Config config) {
        record Article(long id, String title, String text) {
        }
        db.sql("SELECT id, title, text FROM news n WHERE published_at > :since AND NOT EXISTS (SELECT 1 FROM discord_posts p "
                        + "WHERE p.kind = 'news' AND p.ref = n.id::text) ORDER BY published_at LIMIT 5")
                .param("since", java.sql.Timestamp.from(config.postsSince()))
                .query((rs, i) -> new Article(rs.getLong(1), rs.getString(2), rs.getString(3))).list().forEach(a -> {
                    send(channel, "📢 " + a.title, a.text);
                    posted("news", String.valueOf(a.id));
                });
    }

    /** Beim ersten Mal merkt sich der Bot nur die Version, sonst meldete er eine alte als neu. */
    private void release(StandardGuildMessageChannel channel) {
        List<String> known = db.sql("SELECT ref FROM discord_posts WHERE kind = 'release'").query(String.class).list();
        if (known.contains(version)) {
            return;
        }
        if (!known.isEmpty()) {
            send(channel, "🚀 Version " + version + " ist da", notes());
        }
        posted("release", version);
    }

    private String notes() {
        try {
            ReleaseCheck.Release release = releases.latest(false);
            if (release.latest().equals(version) && !release.notes().isBlank()) {
                return forPlayers(release.notes());
            }
        } catch (ApiException e) {
            LOG.debug("Keine Änderungsliste", e);
        }
        return "Der Server wurde aktualisiert.";
    }

    /** Lässt Abschnitte weg, die sich an Betreiber oder das Team richten. */
    static String forPlayers(String notes) {
        String result = notes.replaceAll("(?ms)^### Für (?:Betreiber|das Team)\\b.*?(?=^#{1,3} |\\z)", "").strip();
        return result.isEmpty() ? "Der Server wurde aktualisiert." : result;
    }

    private void send(StandardGuildMessageChannel channel, String title, String text) {
        channel.sendMessageEmbeds(DiscordEmbeds.of(channel.getJDA().getSelfUser(), settings.options().rgb())
                .setTitle(DiscordTickets.cut(title, 250)).setTimestamp(Instant.now())
                .setDescription(DiscordTickets.cut(text, 4000)).build()).setAllowedMentions(Set.of()).complete();
    }

    private void posted(String kind, String ref) {
        db.sql("INSERT INTO discord_posts (kind, ref) VALUES (:kind, :ref) ON CONFLICT DO NOTHING").param("kind", kind)
                .param("ref", ref).update();
    }
}
