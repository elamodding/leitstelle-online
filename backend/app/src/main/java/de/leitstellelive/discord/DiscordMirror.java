package de.leitstellelive.discord;

import de.leitstellelive.core.Sql;
import de.leitstellelive.support.TicketService;
import de.leitstellelive.support.TicketService.Kind;
import de.leitstellelive.support.TicketService.State;
import de.leitstellelive.support.TicketService.Ticket;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.stream.Collectors;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.PermissionOverride;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.emoji.Emoji;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.modals.Modal;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.requests.restaction.ChannelAction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Führt Tickets aus dem Spiel auch auf Discord: je Ticket ein Kanal für das Team und, wenn das Konto verknüpft ist, für den Spieler.
 * Nachrichten gehen in beide Richtungen. Interne Notizen des Teams bleiben im Admin-Bereich.
 */
@Component
class DiscordMirror {

    /** @param ownerId Discord-Konto, das den Kanal gerade sehen darf */
    private record Row(long ticketId, Long channelId, long lastMessage, Long ownerId) {
    }

    private record Post(long id, Kind kind, String author, String text, Instant createdAt, boolean fromDiscord) {
    }

    private static final Logger LOG = LoggerFactory.getLogger(DiscordMirror.class);
    private static final Map<TicketService.Category, String> TOPICS = Map.of(TicketService.Category.QUESTION, "Frage",
            TicketService.Category.BUG, "Fehler", TicketService.Category.ACCOUNT, "Konto", TicketService.Category.PLAYER, "Spieler melden",
            TicketService.Category.IDEA, "Idee");
    private static final int BATCH = 20;
    private static final int MAX_TEXT = 4000;

    private final JdbcClient db;
    private final DiscordSettings settings;
    private final DiscordTickets discordTickets;
    private final DiscordLinks links;
    private final TicketService tickets;
    private final TransactionTemplate tx;

    DiscordMirror(JdbcClient db, DiscordSettings settings, DiscordTickets discordTickets, DiscordLinks links, TicketService tickets,
                  TransactionTemplate tx) {
        this.db = db;
        this.settings = settings;
        this.discordTickets = discordTickets;
        this.links = links;
        this.tickets = tickets;
        this.tx = tx;
    }

    /** Holt alles nach, was seit dem letzten Mal passiert ist. Läuft immer nur einmal gleichzeitig. */
    void sync(Guild guild) {
        if (!settings.options().link().mirror()) {
            return;
        }
        OptionalLong id = settings.object(guild.getIdLong(), DiscordSetup.TICKETS);
        Category category = id.isPresent() ? guild.getCategoryById(id.getAsLong()) : null;
        if (category == null) {
            return;
        }
        // Auf einem anderen Server angelegte Kanäle sieht der Bot vielleicht nicht mehr.
        db.sql("UPDATE discord_game_tickets SET guild_id = :guild, channel_id = NULL, hidden = false WHERE guild_id <> :guild")
                .param("guild", guild.getIdLong()).update();
        for (long ticket : due()) {
            try {
                sync(guild, category, ticket);
            } catch (RuntimeException e) {
                LOG.warn("Ticket {} nicht mit Discord abgeglichen: {}", ticket, e.getMessage());
            }
        }
    }

    private List<Long> due() {
        return db.sql("""
                SELECT t.id FROM tickets t LEFT JOIN discord_game_tickets g ON g.ticket_id = t.id
                    LEFT JOIN discord_links l ON l.user_id = t.user_id
                WHERE t.state = 'DONE' AND g.channel_id IS NOT NULL
                    OR t.state <> 'DONE' AND (g.ticket_id IS NULL OR g.channel_id IS NULL AND NOT g.hidden
                        OR g.channel_id IS NOT NULL AND g.owner_id IS DISTINCT FROM l.discord_id
                        OR EXISTS (SELECT 1 FROM ticket_messages m WHERE m.ticket_id = t.id AND m.id > g.last_message AND m.kind <> 'NOTE'))
                ORDER BY t.updated_at LIMIT :limit""").param("limit", BATCH).query(Long.class).list();
    }

    private void sync(Guild guild, Category category, long id) {
        Optional<Ticket> found = tickets.find(id);
        if (found.isEmpty()) {
            return;
        }
        Ticket ticket = found.get();
        Optional<Row> row = row("ticket_id", id);
        TextChannel channel = row.map(r -> r.channelId).map(guild::getTextChannelById).orElse(null);
        List<Post> news = posts(id, row.map(r -> r.lastMessage).orElse(0L));
        if (ticket.state() == State.DONE) {
            if (channel != null) {
                news.stream().filter(p -> !p.fromDiscord).forEach(p -> send(channel, p));
                close(guild, channel, ticket);
            }
            detach(id, false);
            return;
        }
        Long owner = links.ofUser(ticket.userId()).map(l -> Long.valueOf(l.discordId())).orElse(null);
        TextChannel target = channel;
        if (target == null) {
            if (category.getChannels().size() >= 50) {
                return;
            }
            target = open(guild, category, ticket);
            db.sql("INSERT INTO discord_game_tickets (ticket_id, guild_id, channel_id) VALUES (:id, :guild, :channel) ON CONFLICT "
                            + "(ticket_id) DO UPDATE SET channel_id = excluded.channel_id, hidden = false, owner_id = NULL")
                    .param("id", id).param("guild", guild.getIdLong()).param("channel", target.getIdLong()).update();
            // Ein neuer Kanal zeigt den ganzen Verlauf.
            news = posts(id, 0).stream().map(p -> new Post(p.id, p.kind, p.author, p.text, p.createdAt, false)).toList();
        }
        Long now = channel == null ? null : row.map(r -> r.ownerId).orElse(null);
        if (!Objects.equals(owner, now)) {
            admit(target, now, owner);
            db.sql("UPDATE discord_game_tickets SET owner_id = :owner WHERE ticket_id = :id")
                    .param("owner", owner, java.sql.Types.BIGINT).param("id", id).update();
        }
        for (Post post : news) {
            if (!post.fromDiscord) {
                send(target, post);
            }
            db.sql("UPDATE discord_game_tickets SET last_message = greatest(last_message, :message) WHERE ticket_id = :id")
                    .param("message", post.id).param("id", id).update();
        }
    }

    private Optional<Row> row(String column, long value) {
        return db.sql("SELECT * FROM discord_game_tickets WHERE " + column + " = :value").param("value", value)
                .query((rs, i) -> new Row(rs.getLong("ticket_id"), Sql.nullableLong(rs, "channel_id"), rs.getLong("last_message"),
                        Sql.nullableLong(rs, "owner_id"))).optional();
    }

    private List<Post> posts(long ticket, long after) {
        return db.sql("SELECT * FROM ticket_messages WHERE ticket_id = :id AND id > :after AND kind <> 'NOTE' ORDER BY id")
                .param("id", ticket).param("after", after).query((rs, i) -> new Post(rs.getLong("id"), Kind.valueOf(rs.getString("kind")),
                        rs.getString("author"), rs.getString("text"), Sql.instant(rs, "created_at"), rs.getObject("discord_message") != null))
                .list();
    }

    private TextChannel open(Guild guild, Category category, Ticket ticket) {
        ChannelAction<TextChannel> action = guild.createTextChannel(String.format("🎮┃spiel-%04d", ticket.id()), category)
                .setTopic(DiscordTickets.cut(TOPICS.get(ticket.category()) + ": " + ticket.subject(), 1000))
                .addPermissionOverride(guild.getPublicRole(), Set.of(), DiscordTickets.HIDDEN)
                .addPermissionOverride(guild.getSelfMember(), DiscordSetup.TALK, Set.of());
        discordTickets.allowStaff(action, guild);
        TextChannel channel = action.complete();
        channel.sendMessageEmbeds(DiscordEmbeds.of(guild.getJDA().getSelfUser(), settings.options().rgb())
                        .setTitle(DiscordTickets.cut("🎮 " + ticket.subject(), 250))
                        .setDescription("Dieses Ticket kommt aus dem Spiel. Was hier steht, erscheint auch dort, und umgekehrt.")
                        .addField("Spieler", plain(ticket.player()), true).addField("Thema", TOPICS.get(ticket.category()), true)
                        .addField("Ticket", "#" + ticket.id(), true).setTimestamp(ticket.createdAt()).build())
                .addComponents(ActionRow.of(Button.primary("game:reply", "Antworten").withEmoji(Emoji.fromUnicode("💬")),
                        Button.success("game:claim", "Übernehmen").withEmoji(Emoji.fromUnicode("🙋")),
                        Button.danger("game:done", "Erledigt").withEmoji(Emoji.fromUnicode("✅")))).complete();
        return channel;
    }

    private static String plain(String name) {
        return net.dv8tion.jda.api.utils.MarkdownSanitizer.escape(name);
    }

    private void send(TextChannel channel, Post post) {
        boolean team = post.kind == Kind.STAFF;
        channel.sendMessageEmbeds(new EmbedBuilder().setColor(team ? DiscordEmbeds.GOOD : settings.options().rgb())
                .setAuthor(DiscordTickets.cut((team ? "🎧 Team · " : "🎮 ") + post.author, 250))
                .setDescription(DiscordTickets.cut(post.text, MAX_TEXT)).setTimestamp(post.createdAt).build())
                .setAllowedMentions(Set.of()).complete();
    }

    /** Lässt das verknüpfte Discord-Konto des Spielers in den Kanal und ein früheres nicht mehr. */
    private void admit(TextChannel channel, Long before, Long now) {
        PermissionOverride old = before == null ? null : channel.getPermissionOverrides().stream()
                .filter(o -> o.getIdLong() == before).findFirst().orElse(null);
        if (old != null) {
            old.delete().complete();
        }
        if (now == null) {
            return;
        }
        try {
            Member member = channel.getGuild().retrieveMemberById(now).complete();
            channel.upsertPermissionOverride(member).setAllowed(DiscordSetup.TALK).complete();
            channel.sendMessage(member.getAsMention()).setAllowedMentions(Set.of(Message.MentionType.USER))
                    .addEmbeds(new EmbedBuilder().setColor(settings.options().rgb())
                            .setDescription("🔗 Dein Ticket aus dem Spiel. Schreib einfach hier weiter.").build()).complete();
        } catch (ErrorResponseException e) {
            // Nicht auf dem Server, dann sieht den Kanal nur das Team.
            if (e.getErrorResponse() != ErrorResponse.UNKNOWN_MEMBER && e.getErrorResponse() != ErrorResponse.UNKNOWN_USER) {
                throw e;
            }
        }
    }

    /** Nach dem Beitritt zum Server bekommt der Spieler Zugang zu seinen Tickets. */
    void joined(long discordId) {
        db.sql("UPDATE discord_game_tickets SET owner_id = NULL WHERE owner_id = :id").param("id", discordId).update();
    }

    private void close(Guild guild, TextChannel channel, Ticket ticket) {
        OptionalLong id = settings.object(guild.getIdLong(), DiscordSetup.LOG);
        TextChannel log = id.isPresent() ? guild.getTextChannelById(id.getAsLong()) : null;
        if (log != null) {
            log.sendMessageEmbeds(DiscordEmbeds.of(guild.getJDA().getSelfUser(), DiscordEmbeds.CLOSED)
                    .setTitle(DiscordTickets.cut("✅ Ticket aus dem Spiel erledigt: " + ticket.subject(), 250))
                    .setDescription("Der Verlauf steht im Admin-Bereich.").addField("Spieler", plain(ticket.player()), true)
                    .addField("Ticket", "#" + ticket.id(), true).setTimestamp(Instant.now()).build()).complete();
        }
        // Erst vergessen, dann löschen, sonst gälte der Kanal als von Hand entfernt.
        detach(ticket.id(), false);
        channel.delete().reason("Ticket erledigt").complete();
    }

    private void detach(long ticket, boolean hidden) {
        db.sql("UPDATE discord_game_tickets SET channel_id = NULL, owner_id = NULL, hidden = :hidden, last_message = greatest(last_message, "
                        + "coalesce((SELECT max(id) FROM ticket_messages WHERE ticket_id = :id), 0)) WHERE ticket_id = :id")
                .param("hidden", hidden).param("id", ticket).update();
    }

    /** Jemand hat den Kanal von Hand gelöscht. Im Spiel läuft das Ticket weiter, erst eine neue Nachricht öffnet wieder einen Kanal. */
    void channelDeleted(long channelId) {
        row("channel_id", channelId).ifPresent(r -> detach(r.ticketId, true));
    }

    /** Gleicht nach einem Neustart ab, welche Kanäle es noch gibt. */
    void reconcile(Guild guild) {
        db.sql("SELECT channel_id FROM discord_game_tickets WHERE guild_id = :guild AND channel_id IS NOT NULL")
                .param("guild", guild.getIdLong()).query(Long.class).list().stream()
                .filter(id -> guild.getTextChannelById(id) == null).forEach(this::channelDeleted);
    }

    boolean mirrors(long channelId) {
        return row("channel_id", channelId).isPresent();
    }

    /** Eine Nachricht im Kanal des Tickets geht ins Spiel. */
    void received(Message message) {
        String text = message.getContentDisplay();
        String files = message.getAttachments().stream().map(a -> "📎 Anhang auf Discord: " + a.getFileName()).collect(Collectors.joining("\n"));
        String all = text.isBlank() ? files : files.isEmpty() ? text : text + "\n" + files;
        if (!all.isBlank()) {
            write(message.getChannel().getIdLong(), message.getMember(), all, message.getIdLong());
        }
    }

    Modal form() {
        return Modal.create("game:replying", "Antwort schreiben").addComponents(Label.of("Nachricht", "Sie erscheint auch im Spiel.",
                TextInput.create("text", TextInputStyle.PARAGRAPH).setRequiredRange(1, 4000).build())).build();
    }

    String reply(Member member, long channelId, String text) {
        return write(channelId, member, text, null) ? "Gesendet." : "Das können hier nur das Team und der Spieler.";
    }

    private boolean write(long channelId, Member member, String text, Long message) {
        Optional<Ticket> ticket = row("channel_id", channelId).flatMap(r -> tickets.find(r.ticketId));
        if (ticket.isEmpty() || member == null) {
            return false;
        }
        Optional<DiscordLinks.Link> link = links.ofMember(member.getIdLong());
        Kind kind = link.isPresent() && link.get().userId() == ticket.get().userId() ? Kind.PLAYER
                : discordTickets.isStaff(member) ? Kind.STAFF : null;
        if (kind == null) {
            return false;
        }
        tickets.fromDiscord(ticket.get().id(), link.map(DiscordLinks.Link::userId).orElse(null),
                link.map(DiscordLinks.Link::player).orElse(member.getEffectiveName()), kind, DiscordTickets.cut(text, MAX_TEXT), message);
        return true;
    }

    /** Übernehmen oder Erledigen durch das Team. */
    String update(Member member, TextChannel channel, State state) {
        Optional<Row> row = row("channel_id", channel.getIdLong());
        if (row.isEmpty() || !discordTickets.isStaff(member)) {
            return "Das kann nur das Team.";
        }
        // Zuständig im Admin-Bereich wird nur, wer dort auch ein Teamkonto hat.
        Long assignee = state == State.DONE ? null : links.ofMember(member.getIdLong()).map(DiscordLinks.Link::userId)
                .filter(id -> db.sql("SELECT role <> 'PLAYER' FROM users WHERE id = :id").param("id", id).query(Boolean.class).single())
                .orElse(null);
        tx.executeWithoutResult(s -> tickets.update(row.get().ticketId, state, assignee));
        if (state == State.DONE) {
            return null;
        }
        channel.sendMessageEmbeds(new EmbedBuilder().setColor(DiscordEmbeds.GOOD)
                .setDescription("🙋 " + member.getAsMention() + " kümmert sich um dieses Ticket.").build()).setAllowedMentions(Set.of()).queue();
        return "Du hast das Ticket übernommen.";
    }
}
