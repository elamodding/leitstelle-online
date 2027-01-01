package de.leitstellelive.discord;

import de.leitstellelive.admin.AuditService;
import de.leitstellelive.content.Images;
import de.leitstellelive.core.Sql;
import de.leitstellelive.support.TicketImages;
import de.leitstellelive.support.TicketService.Kind;
import de.leitstellelive.support.TicketService.State;
import de.leitstellelive.support.TicketService.Ticket;
import de.leitstellelive.support.TicketService;
import de.leitstellelive.users.RateLimiter;
import java.io.IOException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.selections.SelectOption;
import net.dv8tion.jda.api.components.selections.StringSelectMenu;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.PermissionOverride;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.emoji.Emoji;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.modals.Modal;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.requests.restaction.ChannelAction;
import net.dv8tion.jda.api.utils.FileUpload;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Führt Tickets im Spiel und auf Discord zugleich: je Ticket ein Kanal für das Team und, wenn das Konto verknüpft ist, für den Spieler.
 * Nachrichten gehen in beide Richtungen. Interne Notizen des Teams bleiben im Admin-Bereich.
 */
@Component
class DiscordMirror {

    /** @param ownerId Discord-Konto, das den Kanal gerade sehen darf */
    private record Row(long ticketId, Long channelId, long lastMessage, Long ownerId) {
    }

    /** @param tech Gerät und Messung, leer ohne Angaben */
    private record Post(long id, Kind kind, String author, String text, Instant createdAt, boolean fromDiscord, String tech) {
        private Post withoutTech() {
            return new Post(id, kind, author, text, createdAt, fromDiscord, null);
        }
    }

    private static final Logger LOG = LoggerFactory.getLogger(DiscordMirror.class);
    private static final Map<TicketService.Category, String> TOPICS = Map.of(TicketService.Category.QUESTION, "Frage",
            TicketService.Category.BUG, "Fehler", TicketService.Category.ACCOUNT, "Konto", TicketService.Category.PLAYER, "Spieler melden",
            TicketService.Category.IDEA, "Idee");
    /** Mit der Nachricht darüber höchstens 6.000 Zeichen, mehr nimmt Discord nicht an. */
    private static final int TECH_TEXT = 1_500;
    private static final String TECH_TITLE = "🖥️ Gerät und Messung";
    private static final String PREFIX = "🎮┃spiel-";
    /** Mehr Kanäle erlaubt Discord in einem Bereich nicht. */
    private static final int MAX_CHANNELS = 50;
    private static final int BATCH = 20;
    private static final int HISTORY = 100;
    private static final int MAX_TEXT = 4000;
    /** Größere Anhänge lädt der Bot nicht herunter, sie stehen nur mit Namen im Spiel. */
    private static final int MAX_IMAGE = 25_000_000;
    /** Darauf verkleinert Discord die Bilder schon beim Herunterladen. */
    private static final int MAX_SIDE = 1920;

    /** Discord-Konten der hinzugefügten Spieler. Das Konto dessen, der das Ticket eröffnet hat, führt {@code owner_id}. */
    private static final String WANTED = "SELECT l.discord_id FROM ticket_players p JOIN discord_links l ON l.user_id = p.user_id WHERE p.ticket_id = t.id";

    private final JdbcClient db;
    private final DiscordSettings settings;
    private final DiscordTickets discordTickets;
    private final DiscordLinks links;
    private final TicketService tickets;
    private final TicketImages images;
    private final AuditService audit;
    private final TransactionTemplate tx;
    private final RateLimiter limiter;
    /** Der Abgleich und das Öffnen auf Discord legen Kanäle an, nacheinander, sonst entstünde einer doppelt. */
    private final ReentrantLock lock = new ReentrantLock();

    DiscordMirror(JdbcClient db, DiscordSettings settings, DiscordTickets discordTickets, DiscordLinks links, TicketService tickets, TicketImages images,
                  AuditService audit, TransactionTemplate tx, RateLimiter limiter) {
        this.db = db;
        this.settings = settings;
        this.discordTickets = discordTickets;
        this.links = links;
        this.tickets = tickets;
        this.images = images;
        this.audit = audit;
        this.tx = tx;
        this.limiter = limiter;
    }

    /** Holt alles nach, was seit dem letzten Mal passiert ist. Läuft immer nur einmal gleichzeitig. */
    void sync(Guild guild) {
        lock.lock();
        try {
            syncAll(guild);
        } finally {
            lock.unlock();
        }
    }

    private void syncAll(Guild guild) {
        if (settings.options().link().mirror()) {
            tickets(guild);
        } else {
            // Sonst blieben Kanäle stehen, in denen niemand mehr eine Antwort bekommt. Der Verlauf steht im Spiel.
            attached(guild).forEach(row -> drop(guild, row));
        }
        tidy(guild);
        discordTickets.names(guild);
    }

    /**
     * Öffnet ein auf Discord geschriebenes Ticket im Spiel, der Kanal dazu entsteht wie bei jedem anderen.
     *
     * @return Antwort für das Mitglied, leer ohne verknüpftes Konto. Dann gibt es das Ticket nur auf Discord. Das gilt auch für gesperrte Konten,
     *         denn im Spiel könnten sie es nicht lesen
     */
    Optional<String> open(Guild guild, Member member, String topic, String subject, String text) {
        Optional<DiscordLinks.Link> link = links.ofMember(member.getIdLong());
        if (link.isEmpty() || !settings.options().link().mirror() || !tickets.active() || banned(link.get().userId())) {
            return Optional.empty();
        }
        limiter.check("ticket:" + link.get().userId(), 10, Duration.ofMinutes(10));
        Optional<TicketService.Category> category = category(topic);
        long id = tickets.create(link.get().userId(), category.orElse(TicketService.Category.QUESTION), subject,
                category.isPresent() ? text : "Thema: " + topic + "\n\n" + text);
        channelNow(guild, id);
        TextChannel channel = row("ticket_id", id).map(r -> r.channelId).map(guild::getTextChannelById).orElse(null);
        if (channel == null) {
            return Optional.of("Dein Ticket ist offen. Du findest es im Spiel unter „Hilfe“, der Kanal hier folgt gleich.");
        }
        channel.sendMessageEmbeds(DiscordEmbeds.text(guild.getJDA().getSelfUser(), settings.options().rgb(), settings.options().ticketReply()).build())
                .setAllowedMentions(Set.of()).queue(null, e -> LOG.debug("Begrüßung im Ticket nicht gesendet: {}", e.getMessage()));
        discordTickets.report(member, channel, topic, subject);
        return Optional.of("Dein Ticket ist offen: " + channel.getAsMention() + ". Du findest es auch im Spiel unter „Hilfe“.");
    }

    /** Gespeichert ist das Ticket schon. Ist gerade ein längerer Abgleich dran, legt der den Kanal an. */
    private void channelNow(Guild guild, long id) {
        try {
            if (!lock.tryLock(5, TimeUnit.SECONDS)) {
                return;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        try {
            OptionalLong area = settings.object(guild.getIdLong(), DiscordSetup.TICKETS);
            sync(guild, area.isPresent() ? guild.getCategoryById(area.getAsLong()) : null, id);
        } catch (RuntimeException e) {
            LOG.warn("Kanal zu Ticket {} nicht gleich angelegt: {}", id, e.getMessage());
        } finally {
            lock.unlock();
        }
    }

    private boolean banned(long userId) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM users WHERE id = :id AND banned_until > now())").param("id", userId).query(Boolean.class).single();
    }

    /** Die Themen auf Discord legt der Betreiber fest, deshalb entscheidet ein Wort daraus. */
    static Optional<TicketService.Category> category(String topic) {
        String name = topic.toLowerCase();
        return name.contains("fehler") || name.contains("bug") ? Optional.of(TicketService.Category.BUG)
                : name.contains("konto") || name.contains("account") ? Optional.of(TicketService.Category.ACCOUNT)
                : name.contains("melden") ? Optional.of(TicketService.Category.PLAYER)
                : name.contains("idee") || name.contains("vorschl") ? Optional.of(TicketService.Category.IDEA)
                : name.contains("frage") ? Optional.of(TicketService.Category.QUESTION) : Optional.empty();
    }

    private void tickets(Guild guild) {
        OptionalLong id = settings.object(guild.getIdLong(), DiscordSetup.TICKETS);
        Category category = id.isPresent() ? guild.getCategoryById(id.getAsLong()) : null;
        // Auf einem anderen Server angelegte Kanäle sieht der Bot vielleicht nicht mehr.
        db.sql("UPDATE discord_game_tickets SET guild_id = :guild, channel_id = NULL, owner_id = NULL, hidden = false WHERE guild_id <> :guild")
                .param("guild", guild.getIdLong()).update();
        // Erst vorhandene Kanäle: Erledigte machen Platz für neue.
        update(guild, category, db.sql("""
                SELECT t.id FROM tickets t JOIN discord_game_tickets g ON g.ticket_id = t.id
                    LEFT JOIN discord_links l ON l.user_id = t.user_id
                WHERE g.channel_id IS NOT NULL AND (t.state = 'DONE' OR g.owner_id IS DISTINCT FROM l.discord_id
                    OR EXISTS (%1$s EXCEPT SELECT discord_id FROM discord_ticket_guests WHERE ticket_id = t.id)
                    OR EXISTS (SELECT discord_id FROM discord_ticket_guests WHERE ticket_id = t.id EXCEPT %1$s)
                    OR EXISTS (SELECT 1 FROM ticket_messages m WHERE m.ticket_id = t.id AND m.id > g.last_message AND m.kind <> 'NOTE'))
                ORDER BY t.updated_at""".formatted(WANTED)).query(Long.class).list());
        int free = category == null ? 0 : MAX_CHANNELS - category.getChannels().size();
        if (free > 0) {
            update(guild, category, db.sql("""
                    SELECT t.id FROM tickets t LEFT JOIN discord_game_tickets g ON g.ticket_id = t.id
                    WHERE t.state <> 'DONE' AND g.channel_id IS NULL AND (g.ticket_id IS NULL OR NOT g.hidden
                        OR EXISTS (SELECT 1 FROM ticket_messages m WHERE m.ticket_id = t.id AND m.id > g.last_message AND m.kind <> 'NOTE'))
                    ORDER BY t.updated_at LIMIT :limit""").param("limit", Math.min(BATCH, free)).query(Long.class).list());
        }
    }

    private void update(Guild guild, Category category, List<Long> due) {
        for (long ticket : due) {
            try {
                sync(guild, category, ticket);
            } catch (RuntimeException e) {
                LOG.warn("Ticket {} nicht mit Discord abgeglichen: {}", ticket, e.getMessage());
            }
        }
    }

    private void sync(Guild guild, Category category, long id) {
        Optional<Ticket> found = tickets.find(id);
        if (found.isEmpty()) {
            return;
        }
        Ticket ticket = found.get();
        Optional<Row> row = row("ticket_id", id);
        TextChannel channel = row.map(r -> r.channelId).map(guild::getTextChannelById).orElse(null);
        long shown = row.map(r -> r.lastMessage).orElse(0L);
        if (ticket.state() == State.DONE) {
            if (channel != null) {
                posts(id, shown).forEach(p -> forward(channel, id, p));
                close(guild, channel, ticket);
            }
            detach(id, false);
            return;
        }
        Long owner = links.ofUser(ticket.userId()).map(l -> Long.valueOf(l.discordId())).orElse(null);
        TextChannel target = channel;
        if (target == null) {
            if (category == null || category.getChannels().size() >= MAX_CHANNELS) {
                return;
            }
            target = create(guild, category, ticket);
            // Sofort merken: Scheitert danach etwas, geht es im selben Kanal weiter statt in einem zweiten.
            db.sql("INSERT INTO discord_game_tickets (ticket_id, guild_id, channel_id) VALUES (:id, :guild, :channel) ON CONFLICT "
                            + "(ticket_id) DO UPDATE SET channel_id = excluded.channel_id, hidden = false, owner_id = NULL, last_message = 0")
                    .param("id", id).param("guild", guild.getIdLong()).param("channel", target.getIdLong()).update();
            db.sql("DELETE FROM discord_ticket_guests WHERE ticket_id = :id").param("id", id).update();
            shown = 0;
        }
        List<Post> news = posts(id, shown);
        if (shown == 0) {
            // Ein neuer Kanal zeigt den ganzen Verlauf.
            introduce(target, ticket);
            news = news.stream().map(p -> new Post(p.id, p.kind, p.author, p.text, p.createdAt, false, p.tech)).toList();
        }
        List<Long> guests = db.sql("SELECT discord_id FROM discord_ticket_guests WHERE ticket_id = :id").param("id", id).query(Long.class).list();
        List<Long> wanted = db.sql(WANTED.replace("t.id", ":id")).param("id", id).query(Long.class).list();
        // Zuerst wegnehmen: Ein Konto kann vom hinzugefügten Spieler zum Eröffner wechseln und umgekehrt.
        for (long guest : guests) {
            if (!wanted.contains(guest)) {
                admit(target, guest, null, "", () -> {
                });
                db.sql("DELETE FROM discord_ticket_guests WHERE ticket_id = :id AND discord_id = :guest").param("id", id).param("guest", guest).update();
            }
        }
        Long now = channel == null ? null : row.map(r -> r.ownerId).orElse(null);
        if (!Objects.equals(owner, now)) {
            admit(target, now, owner, "🔗 Dein Ticket. Du findest es auch im Spiel unter „Hilfe“. Schreib einfach hier oder dort weiter.",
                    () -> db.sql("UPDATE discord_game_tickets SET owner_id = :owner WHERE ticket_id = :id")
                            .param("owner", owner, java.sql.Types.BIGINT).param("id", id).update());
        }
        if (!guests.containsAll(wanted)) {
            hideTech(target);
        }
        for (long guest : wanted) {
            if (!guests.contains(guest)) {
                admit(target, null, guest, "🔗 Du wurdest im Spiel zu diesem Ticket hinzugefügt. Hier kannst du mitlesen und antworten.",
                        () -> db.sql("INSERT INTO discord_ticket_guests (ticket_id, discord_id) VALUES (:id, :guest) ON CONFLICT DO NOTHING")
                                .param("id", id).param("guest", guest).update());
            }
        }
        for (Post post : news) {
            forward(target, id, wanted.isEmpty() ? post : post.withoutTech());
        }
    }

    /** Angaben zum Gerät gehen nur den Eröffner und das Team etwas an. Bevor ein anderer Spieler mitliest, verschwinden sie aus dem Kanal. */
    private void hideTech(TextChannel channel) {
        long self = channel.getJDA().getSelfUser().getIdLong();
        channel.getIterableHistory().stream().filter(m -> m.getAuthor().getIdLong() == self
                        && m.getEmbeds().stream().anyMatch(e -> TECH_TITLE.equals(DiscordIcons.plain(e.getTitle())))).toList()
                .forEach(m -> m.editMessageEmbeds(m.getEmbeds().stream().filter(e -> !TECH_TITLE.equals(DiscordIcons.plain(e.getTitle()))).toList()).complete());
    }

    private void forward(TextChannel channel, long ticket, Post post) {
        if (!post.fromDiscord) {
            send(channel, post);
        }
        db.sql("UPDATE discord_game_tickets SET last_message = greatest(last_message, :message) WHERE ticket_id = :id")
                .param("message", post.id).param("id", ticket).update();
    }

    private Optional<Row> row(String column, long value) {
        return db.sql("SELECT * FROM discord_game_tickets WHERE " + column + " = :value").param("value", value)
                .query(DiscordMirror::row).optional();
    }

    private static Row row(ResultSet rs, int i) throws SQLException {
        return new Row(rs.getLong("ticket_id"), Sql.nullableLong(rs, "channel_id"), rs.getLong("last_message"), Sql.nullableLong(rs, "owner_id"));
    }

    private List<Post> posts(long ticket, long after) {
        return db.sql("SELECT *, (SELECT string_agg('**' || key || ':** ' || value, E'\\n' ORDER BY key LIKE 'Messung%' DESC, key) FROM jsonb_each_text(tech_json)) "
                        + "AS tech FROM ticket_messages WHERE ticket_id = :id AND id > :after AND kind <> 'NOTE' ORDER BY id")
                .param("id", ticket).param("after", after).query((rs, i) -> new Post(rs.getLong("id"), Kind.valueOf(rs.getString("kind")),
                        rs.getString("author"), rs.getString("text"), Sql.instant(rs, "created_at"), rs.getObject("discord_message") != null, rs.getString("tech")))
                .list();
    }

    private TextChannel create(Guild guild, Category category, Ticket ticket) {
        ChannelAction<TextChannel> action = guild.createTextChannel(String.format(PREFIX + "%04d", ticket.id()), category)
                .setTopic(DiscordTickets.cut(TOPICS.get(ticket.category()) + ": " + ticket.subject(), 1000))
                .addPermissionOverride(guild.getPublicRole(), Set.of(), DiscordTickets.HIDDEN)
                .addPermissionOverride(guild.getSelfMember(), DiscordSetup.TALK, Set.of());
        discordTickets.allowStaff(action, guild);
        return action.complete();
    }

    private void introduce(TextChannel channel, Ticket ticket) {
        channel.sendMessageEmbeds(DiscordEmbeds.of(channel.getJDA().getSelfUser(), settings.options().rgb())
                        .setTitle(DiscordTickets.cut("🎮 " + ticket.subject(), 250))
                        .setDescription("Dieses Ticket steht auch im Spiel. Was hier steht, erscheint auch dort, und umgekehrt.")
                        .addField("Spieler", plain(ticket.player()), true).addField("Thema", TOPICS.get(ticket.category()), true)
                        .addField("Ticket", "#" + ticket.id(), true).setTimestamp(ticket.createdAt()).build())
                .addComponents(ActionRow.of(Button.primary("game:reply", "Antworten").withEmoji(Emoji.fromUnicode("💬")),
                        Button.success("game:claim", "Übernehmen").withEmoji(Emoji.fromUnicode("🙋")),
                        Button.secondary("game:wait", "Rückfrage").withEmoji(Emoji.fromUnicode("⏳")),
                        Button.danger("game:done", "Erledigt").withEmoji(Emoji.fromUnicode("✅")),
                        Button.secondary("game:finish", "Mit Antwort erledigen").withEmoji(Emoji.fromUnicode("📨"))),
                        ActionRow.of(StringSelectMenu.create("game:priority").setPlaceholder("Dringlichkeit ändern (nur Team)")
                                .addOptions(Arrays.stream(TicketService.Priority.values()).map(p -> SelectOption.of(p.label(), p.name())
                                        .withEmoji(Emoji.fromUnicode(DiscordTicketBoard.mark(p)))).toList()).build())).complete();
    }

    private static String plain(String name) {
        return net.dv8tion.jda.api.utils.MarkdownSanitizer.escape(name);
    }

    private void send(TextChannel channel, Post post) {
        boolean team = post.kind == Kind.STAFF;
        boolean ai = post.kind == Kind.AI;
        List<FileUpload> files = new ArrayList<>();
        List<TicketImages.File> pictures = images.ofMessage(post.id);
        for (TicketImages.File image : pictures) {
            files.add(FileUpload.fromData(image.data(), "bild-" + (files.size() + 1) + (image.mediaType().endsWith("png") ? ".png" : ".jpg")));
        }
        // Zusammen zu groß für diesen Server: Dann bleibt der Hinweis, wo die Bilder stehen.
        boolean fits = pictures.stream().mapToLong(i -> i.data().length).sum() < channel.getGuild().getMaxFileSize();
        try {
            post(channel, post, team, ai, fits ? files : List.of(), !fits && !files.isEmpty());
        } catch (ErrorResponseException e) {
            // Was Discord einmal ablehnt, nimmt es auch beim nächsten Mal nicht. Alles danach käme sonst nie an.
            if (files.isEmpty() || e.isServerError() || e.getErrorCode() == ErrorResponse.UNKNOWN_CHANNEL.getCode()) {
                throw e;
            }
            LOG.warn("Bilder aus Ticket-Nachricht {} nimmt Discord nicht an: {}", post.id, e.getMessage());
            post(channel, post, team, ai, List.of(), true);
        }
    }

    /** @param elsewhere die Bilder fehlen hier */
    private void post(TextChannel channel, Post post, boolean team, boolean ai, List<FileUpload> files, boolean elsewhere) {
        String text = elsewhere ? DiscordTickets.cut(post.text, MAX_TEXT - 60) + "\n\n📎 Die Bilder dazu stehen im Spiel beim Ticket." : DiscordTickets.cut(post.text, MAX_TEXT);
        List<MessageEmbed> embeds = new ArrayList<>();
        embeds.add(new EmbedBuilder().setColor(team ? DiscordEmbeds.GOOD : settings.options().rgb())
                .setAuthor(DiscordTickets.cut(team ? "🎧 " + post.author + " · Team" : ai ? "🤖 KI-Hilfe" : post.kind == Kind.SYSTEM ? "ℹ️ Hinweis" : "🎮 " + post.author, 250))
                .setDescription(text.isBlank() ? null : text.strip()).setFooter(ai ? DiscordTicketHelp.FOOTER : null).setTimestamp(post.createdAt).build());
        if (post.tech != null) {
            embeds.add(new EmbedBuilder().setColor(settings.options().rgb()).setTitle(TECH_TITLE).setDescription(DiscordTickets.cut(post.tech, TECH_TEXT)).build());
        }
        channel.sendMessageEmbeds(embeds)
                .addFiles(files).setAllowedMentions(Set.of()).complete();
    }

    /** Lässt das verknüpfte Discord-Konto des Spielers in den Kanal und ein früheres nicht mehr. */
    private void admit(TextChannel channel, Long before, Long now, String welcome, Runnable remember) {
        PermissionOverride old = before == null ? null : channel.getPermissionOverrides().stream()
                .filter(o -> o.getIdLong() == before).findFirst().orElse(null);
        if (old != null) {
            old.delete().complete();
        }
        if (now == null) {
            remember.run();
            return;
        }
        try {
            Member member = channel.getGuild().retrieveMemberById(now).complete();
            channel.upsertPermissionOverride(member).setAllowed(DiscordSetup.TALK).complete();
            // Vor der Begrüßung: Scheitert sie, ließe sich der Zugang sonst später nicht mehr wegnehmen.
            remember.run();
            channel.sendMessage(member.getAsMention()).setAllowedMentions(Set.of(Message.MentionType.USER))
                    .addEmbeds(new EmbedBuilder().setColor(settings.options().rgb())
                            .setDescription(welcome).build()).complete();
        } catch (ErrorResponseException e) {
            // Nicht auf dem Server, dann sieht den Kanal nur das Team.
            if (e.getErrorResponse() != ErrorResponse.UNKNOWN_MEMBER && e.getErrorResponse() != ErrorResponse.UNKNOWN_USER) {
                throw e;
            }
            remember.run();
        }
    }

    /** Nach dem Beitritt zum Server bekommt der Spieler Zugang zu seinen Tickets. */
    void joined(long discordId) {
        // Nur eigene: Bei Tickets eines früher verknüpften Kontos muss der Abgleich den Zugang erst wegnehmen.
        db.sql("UPDATE discord_game_tickets g SET owner_id = NULL FROM tickets t, discord_links l WHERE g.owner_id = :id "
                + "AND t.id = g.ticket_id AND l.user_id = t.user_id AND l.discord_id = :id").param("id", discordId).update();
        db.sql("DELETE FROM discord_ticket_guests g USING ticket_players p, discord_links l WHERE g.discord_id = :id AND p.ticket_id = g.ticket_id "
                + "AND l.user_id = p.user_id AND l.discord_id = :id").param("id", discordId).update();
    }

    private void close(Guild guild, TextChannel channel, Ticket ticket) {
        OptionalLong id = settings.object(guild.getIdLong(), DiscordSetup.LOG);
        TextChannel log = id.isPresent() ? guild.getTextChannelById(id.getAsLong()) : null;
        if (log != null) {
            try {
                log.sendMessageEmbeds(DiscordEmbeds.of(guild.getJDA().getSelfUser(), DiscordEmbeds.CLOSED)
                    .setTitle(DiscordTickets.cut("✅ Ticket aus dem Spiel erledigt: " + ticket.subject(), 250))
                    .setDescription("Der Verlauf steht im Admin-Bereich.").addField("Spieler", plain(ticket.player()), true)
                    .addField("Ticket", "#" + ticket.id(), true).setTimestamp(Instant.now()).build()).complete();
            } catch (RuntimeException e) {
                // Der Verlauf steht im Spiel, daran soll das Schließen nicht hängen bleiben.
                LOG.warn("Erledigtes Ticket {} nicht protokolliert: {}", ticket.id(), e.getMessage());
            }
        }
        // Der Kanal verschwindet gleich, sonst wüsste der Spieler nicht, wohin.
        row("ticket_id", ticket.id()).map(r -> r.ownerId).ifPresent(owner -> DiscordTickets.farewell(channel, owner, ticket.subject(),
                "Den Verlauf findest du im Spiel unter „Hilfe“. Ist doch noch etwas offen, antworte dort einfach, dann geht das Ticket wieder auf."));
        drop(guild, new Row(ticket.id(), channel.getIdLong(), 0, null));
    }

    private List<Row> attached(Guild guild) {
        return db.sql("SELECT * FROM discord_game_tickets WHERE guild_id = :guild AND channel_id IS NOT NULL")
                .param("guild", guild.getIdLong()).query(DiscordMirror::row).list();
    }

    /** Vergisst den Kanal und merkt ihn zum Löschen vor. Ohne das Vergessen gälte er als von Hand entfernt. */
    private void drop(Guild guild, Row row) {
        tx.executeWithoutResult(s -> {
            detach(row.ticketId, false);
            db.sql("INSERT INTO discord_leftovers (kind, discord_id, guild_id) VALUES ('CHANNEL', :id, :guild) ON CONFLICT DO NOTHING")
                    .param("id", row.channelId).param("guild", guild.getIdLong()).update();
        });
    }

    /** Löscht vorgemerkte Kanäle, was scheitert, kommt beim nächsten Mal wieder dran. */
    private void tidy(Guild guild) {
        for (long id : db.sql("SELECT discord_id FROM discord_leftovers WHERE kind = 'CHANNEL' AND guild_id = :guild")
                .param("guild", guild.getIdLong()).query(Long.class).list()) {
            try {
                TextChannel channel = guild.getTextChannelById(id);
                if (channel != null) {
                    channel.delete().reason("Kanal zu einem Ticket aus dem Spiel nicht mehr gebraucht").complete();
                }
                db.sql("DELETE FROM discord_leftovers WHERE kind = 'CHANNEL' AND discord_id = :id").param("id", id).update();
            } catch (RuntimeException e) {
                LOG.warn("Kanal eines Tickets nicht gelöscht: {}", e.getMessage());
            }
        }
    }

    private void detach(long ticket, boolean hidden) {
        db.sql("DELETE FROM discord_ticket_guests WHERE ticket_id = :id").param("id", ticket).update();
        db.sql("UPDATE discord_game_tickets SET channel_id = NULL, owner_id = NULL, hidden = :hidden, last_message = greatest(last_message, "
                        + "coalesce((SELECT max(id) FROM ticket_messages WHERE ticket_id = :id), 0)) WHERE ticket_id = :id")
                .param("hidden", hidden).param("id", ticket).update();
    }

    /** Jemand hat den Kanal von Hand gelöscht. Im Spiel läuft das Ticket weiter, erst eine neue Nachricht öffnet wieder einen Kanal. */
    void channelDeleted(long channelId) {
        row("channel_id", channelId).ifPresent(r -> detach(r.ticketId, true));
    }

    /** Gleicht nach einem Neustart ab, welche Kanäle es noch gibt, und holt nach, was inzwischen darin geschrieben wurde. */
    void reconcile(Guild guild) {
        lock.lock();
        try {
            catchUp(guild);
        } finally {
            lock.unlock();
        }
    }

    private void catchUp(Guild guild) {
        List<Row> rows = attached(guild);
        for (Row row : rows) {
            TextChannel channel = guild.getTextChannelById(row.channelId);
            if (channel == null) {
                channelDeleted(row.channelId);
                continue;
            }
            try {
                missed(channel, row.ticketId);
            } catch (RuntimeException e) {
                LOG.warn("Verlauf zu Ticket {} nicht nachgeholt: {}", row.ticketId, e.getMessage());
            }
        }
        // Das Spiel endete zwischen Anlegen und Merken eines Kanals.
        OptionalLong id = settings.object(guild.getIdLong(), DiscordSetup.TICKETS);
        Category category = id.isPresent() ? guild.getCategoryById(id.getAsLong()) : null;
        if (category != null) {
            category.getTextChannels().stream().filter(c -> c.getName().startsWith(PREFIX)
                    && rows.stream().noneMatch(r -> r.channelId == c.getIdLong())).forEach(c -> c.delete().reason("Ohne Ticket").complete());
        }
    }

    private void missed(TextChannel channel, long ticket) {
        long after = db.sql("SELECT coalesce(max(discord_message), 0) FROM ticket_messages WHERE ticket_id = :id").param("id", ticket)
                .query(Long.class).single();
        after = Math.max(after, channel.getIdLong());
        List<Message> page;
        do {
            page = channel.getHistoryAfter(after, HISTORY).complete().getRetrievedHistory().stream()
                    .sorted(Comparator.comparingLong(Message::getIdLong)).toList();
            page.stream().filter(DiscordBot::person).forEach(this::received);
            after = page.isEmpty() ? after : page.get(page.size() - 1).getIdLong();
        } while (page.size() == HISTORY);
    }

    boolean mirrors(long channelId) {
        return row("channel_id", channelId).isPresent();
    }

    /** Eine Nachricht im Kanal des Tickets geht ins Spiel. */
    void received(Message message) {
        // Namen in einem Stück, damit die Hilfe der KI sie ganz unkenntlich machen kann.
        List<Message.Attachment> files = message.getAttachments();
        List<Images.Encoded> pictures = pictures(files);
        String text = DiscordTicketHelp.renamed(message, name -> name.replaceAll("[^\\p{L}\\d_.\\-]+", "_"));
        // Was sich nicht als Bild übernehmen ließ, steht wenigstens mit Namen da.
        String rest = pictures.size() == files.size() ? "" : files.stream().map(a -> "📎 Anhang auf Discord: " + a.getFileName()).collect(Collectors.joining("\n"));
        String all = text.isBlank() ? rest : rest.isEmpty() ? text : text + "\n" + rest;
        if (!all.isBlank() || !pictures.isEmpty()) {
            write(message.getChannel().getIdLong(), author(message), all, pictures, message.getIdLong());
        }
    }

    /** Lädt die Bilder einer Nachricht, alle nebeneinander und zusammen höchstens ein paar Sekunden lang. Große kommen schon verkleinert. */
    private List<Images.Encoded> pictures(List<Message.Attachment> files) {
        List<CompletableFuture<Optional<Images.Encoded>>> loading = files.stream()
                .filter(a -> a.isImage() && a.getWidth() > 0 && a.getHeight() > 0 && a.getSize() < MAX_IMAGE).limit(images.most()).map(a -> {
                    double scale = Math.min(1, (double) MAX_SIDE / Math.max(a.getWidth(), a.getHeight()));
                    return a.getProxy().download(Math.max(1, (int) (a.getWidth() * scale)), Math.max(1, (int) (a.getHeight() * scale))).thenApply(in -> {
                        try (in) {
                            return images.readable(in.readNBytes(MAX_IMAGE));
                        } catch (IOException e) {
                            return Optional.<Images.Encoded>empty();
                        }
                    }).completeOnTimeout(Optional.empty(), 10, TimeUnit.SECONDS).exceptionally(e -> Optional.empty());
                }).toList();
        return loading.stream().map(CompletableFuture::join).flatMap(Optional::stream).toList();
    }

    /** Nachgeladene Nachrichten nennen das Mitglied nicht. */
    private static Member author(Message message) {
        if (message.getMember() != null) {
            return message.getMember();
        }
        try {
            return message.getGuild().retrieveMemberById(message.getAuthor().getIdLong()).complete();
        } catch (ErrorResponseException e) {
            if (e.getErrorResponse() == ErrorResponse.UNKNOWN_MEMBER || e.getErrorResponse() == ErrorResponse.UNKNOWN_USER) {
                return null;
            }
            throw e;
        }
    }

    Modal form() {
        return Modal.create("game:replying", "Antwort schreiben").addComponents(Label.of("Nachricht", "Sie erscheint auch im Spiel.",
                TextInput.create("text", TextInputStyle.PARAGRAPH).setRequiredRange(1, 4000).build())).build();
    }

    /** @param state danach wartet das Ticket auf den Spieler oder ist erledigt */
    Modal form(State state) {
        return Modal.create("game:then:" + state.name(), state == State.DONE ? "Mit Antwort erledigen" : "Rückfrage an den Spieler").addComponents(
                Label.of("Nachricht", state == State.DONE ? "Danach ist das Ticket erledigt." : "Danach wartet das Ticket auf den Spieler.",
                        TextInput.create("text", TextInputStyle.PARAGRAPH).setRequiredRange(1, 4000).build())).build();
    }

    /** Antwort des Teams, danach wechselt der Stand. */
    String reply(Member member, TextChannel channel, String text, State then) {
        if (!discordTickets.isStaff(member) || !write(channel.getIdLong(), member, text, List.of(), null)) {
            return "Das kann nur das Team.";
        }
        return update(member, channel, then);
    }

    /** Dringlichkeit, die nur das Team sieht. */
    String prioritise(Member member, long channelId, String value) {
        Optional<Row> row = row("channel_id", channelId);
        if (row.isEmpty() || !discordTickets.isStaff(member)) {
            return "Das kann nur das Team.";
        }
        TicketService.Priority priority = TicketService.Priority.valueOf(value);
        Optional<DiscordLinks.Link> link = links.ofMember(member.getIdLong());
        long id = row.get().ticketId;
        tx.executeWithoutResult(s -> {
            Map<String, Object> before = values(id);
            tickets.update(id, new TicketService.Change(null, null, priority, null, null, null), name(member, link));
            audit(member, link, "Ticket geändert", id, before, values(id));
        });
        return "Dringlichkeit: " + priority.label() + ". Der Spieler sieht das nicht.";
    }

    String reply(Member member, long channelId, String text) {
        return write(channelId, member, text, List.of(), null) ? "Gesendet." : "Das können hier nur das Team und die Spieler im Ticket.";
    }

    private boolean write(long channelId, Member member, String text, List<Images.Encoded> pictures, Long message) {
        Optional<Ticket> ticket = row("channel_id", channelId).flatMap(r -> tickets.find(r.ticketId));
        if (ticket.isEmpty() || member == null) {
            return false;
        }
        Optional<DiscordLinks.Link> link = links.ofMember(member.getIdLong());
        // Das Team antwortet als Team, auch wenn ein Spieler es zu seinem Ticket hinzugefügt hat.
        Kind kind = link.isPresent() && link.get().userId() == ticket.get().userId() ? Kind.PLAYER
                : discordTickets.isStaff(member) ? Kind.STAFF
                : link.isPresent() && tickets.takesPart(ticket.get().id(), link.get().userId()) ? Kind.PLAYER : null;
        if (kind == null) {
            return false;
        }
        long id = ticket.get().id();
        tx.executeWithoutResult(s -> {
            if (tickets.fromDiscord(id, link.map(DiscordLinks.Link::userId).orElse(null), name(member, link), kind,
                    DiscordTickets.cut(text, MAX_TEXT), pictures, message) && kind == Kind.STAFF) {
                audit(member, link, "Ticket beantwortet", id, null, null);
            }
        });
        return true;
    }

    private static String name(Member member, Optional<DiscordLinks.Link> link) {
        return link.map(DiscordLinks.Link::player).orElse(member.getEffectiveName());
    }

    private void audit(Member member, Optional<DiscordLinks.Link> link, String action, long ticket, Object before, Object after) {
        audit.logDiscord(link.map(DiscordLinks.Link::userId).orElse(null), name(member, link), action,
                new AuditService.Target("ticket", ticket, null), before, after);
    }

    private Map<String, Object> values(long ticket) {
        Map<String, Object> result = new HashMap<>();
        tickets.find(ticket).ifPresent(t -> {
            result.put("state", t.state());
            result.put("assignee", t.assignee());
            result.put("priority", t.priority());
        });
        return result;
    }

    /** Das Team nimmt weitere Spieler in das Ticket auf oder entfernt sie, wie im Admin-Bereich. */
    String share(Member staff, long channelId, Member other, boolean add) {
        Optional<Row> row = row("channel_id", channelId);
        if (row.isEmpty() || !discordTickets.isStaff(staff)) {
            return "Das kann nur das Team.";
        }
        if (other == null) {
            return "Dieses Mitglied ist nicht auf dem Server.";
        }
        Optional<DiscordLinks.Link> player = links.ofMember(other.getIdLong());
        if (player.isEmpty()) {
            return "Dieses Ticket steht auch im Spiel, " + other.getAsMention() + " braucht dafür ein verknüpftes Spielkonto.";
        }
        long id = row.get().ticketId;
        tx.executeWithoutResult(s -> {
            if (add) {
                tickets.invite(id, player.get().player());
            } else {
                tickets.remove(id, player.get().userId());
            }
            audit(staff, links.ofMember(staff.getIdLong()), add ? "Ticket: Spieler hinzugefügt" : "Ticket: Spieler entfernt", id,
                    add ? null : Map.of("userId", player.get().userId()), add ? Map.of("userId", player.get().userId()) : null);
        });
        return other.getAsMention() + (add ? " kann das Ticket jetzt lesen und mitschreiben." : " ist nicht mehr im Ticket.");
    }

    /** Übernehmen oder Erledigen durch das Team. Als erledigt melden kann es auch, wer das Ticket eröffnet hat. */
    String update(Member member, TextChannel channel, State state) {
        Optional<Row> row = row("channel_id", channel.getIdLong());
        boolean staff = discordTickets.isStaff(member);
        boolean owner = row.flatMap(r -> tickets.find(r.ticketId)).map(Ticket::userId)
                .equals(links.ofMember(member.getIdLong()).map(DiscordLinks.Link::userId));
        if (row.isEmpty() || !staff && !(owner && state == State.DONE)) {
            return "Das kann nur das Team.";
        }
        // Zuständig im Admin-Bereich wird nur, wer dort auch ein Teamkonto hat.
        Optional<DiscordLinks.Link> link = links.ofMember(member.getIdLong());
        Long assignee = state != State.IN_PROGRESS ? null : link.map(DiscordLinks.Link::userId)
                .filter(user -> db.sql("SELECT role <> 'PLAYER' FROM users WHERE id = :id").param("id", user).query(Boolean.class).single())
                .orElse(null);
        long id = row.get().ticketId;
        tx.executeWithoutResult(s -> {
            Map<String, Object> before = values(id);
            db.sql("UPDATE discord_game_tickets SET claimed_by = :name WHERE ticket_id = :id")
                    .param("name", state == State.IN_PROGRESS && assignee == null ? member.getEffectiveName() : null, java.sql.Types.VARCHAR).param("id", id).update();
            tickets.update(id, new TicketService.Change(state, state == State.IN_PROGRESS ? assignee : null, null, null, null, null), name(member, link));
            if (!staff) {
                return;
            }
            audit(member, link, "Ticket geändert", id, before, values(id));
        });
        if (state == State.DONE) {
            return null;
        }
        if (state == State.WAITING) {
            channel.sendMessageEmbeds(new EmbedBuilder().setColor(settings.options().rgb())
                    .setDescription("⏳ Das Team wartet auf deine Antwort. Schreib einfach hier oder im Spiel weiter.").build()).setAllowedMentions(Set.of()).queue();
            return "Das Ticket wartet jetzt auf den Spieler. Sobald er schreibt, geht es wieder an dich.";
        }
        channel.sendMessageEmbeds(new EmbedBuilder().setColor(DiscordEmbeds.GOOD)
                .setDescription("🙋 " + member.getAsMention() + " kümmert sich um dieses Ticket.").build()).setAllowedMentions(Set.of()).queue();
        return "Du hast das Ticket übernommen.";
    }
}
