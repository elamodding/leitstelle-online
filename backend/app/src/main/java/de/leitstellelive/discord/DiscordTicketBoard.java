package de.leitstellelive.discord;

import de.leitstellelive.core.GameSettings;
import de.leitstellelive.support.TicketService;
import de.leitstellelive.support.TicketService.Order;
import de.leitstellelive.support.TicketService.Priority;
import de.leitstellelive.support.TicketService.State;
import de.leitstellelive.support.TicketService.Ticket;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.requests.restaction.ChannelAction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Zeigt dem Team in einem eigenen Kanal alle offenen Tickets und erinnert es, wenn jemand zu lange auf Antwort wartet. */
@Component
@ConditionalOnWebApplication
class DiscordTicketBoard {

    private static final Logger LOG = LoggerFactory.getLogger(DiscordTicketBoard.class);
    static final String NAME = "📋┃ticket-übersicht";
    static final String TOPIC = "Alle offenen Tickets, die dringenden zuerst. Aktualisiert sich von selbst.";
    /** Schlüssel der einen Nachricht im Kanal. */
    private static final String TEXT = "text:ticketboard";
    /** So viele Zeichen passen sicher in eine Nachricht. */
    private static final int MOST = 3800;

    private final JdbcClient db;
    private final TicketService tickets;
    private final DiscordSettings settings;
    private final DiscordCrew crew;
    private final DiscordTickets discordTickets;
    private final GameSettings game;
    /** Was zuletzt geschrieben wurde, damit Unverändertes nicht noch einmal hinausgeht. */
    private String shown = "";
    private long channelId;

    DiscordTicketBoard(JdbcClient db, TicketService tickets, DiscordSettings settings, DiscordCrew crew, DiscordTickets discordTickets, GameSettings game) {
        this.db = db;
        this.tickets = tickets;
        this.settings = settings;
        this.crew = crew;
        this.discordTickets = discordTickets;
        this.game = game;
    }

    static String mark(Priority priority) {
        return switch (priority) {
            case URGENT -> "🔴";
            case HIGH -> "🟠";
            case NORMAL -> "🟢";
            case LOW -> "⚪";
        };
    }

    void tick(Guild guild) {
        if (!settings.options().tickets() && !settings.options().link().mirror()) {
            return;
        }
        remind(guild);
        TextChannel channel = channel(guild);
        if (channel == null || !channel.canTalk()) {
            return;
        }
        String text = text(guild);
        if (channel.getIdLong() == channelId && text.equals(shown)) {
            return;
        }
        write(channel, text);
        channelId = channel.getIdLong();
        shown = text;
    }

    /** Auf schon eingerichteten Servern kommt der Kanal von selbst dazu. Hat ihn jemand gelöscht, bleibt er weg. */
    private TextChannel channel(Guild guild) {
        OptionalLong known = settings.object(guild.getIdLong(), DiscordSetup.TICKET_BOARD);
        if (known.isPresent()) {
            return guild.getTextChannelById(known.getAsLong());
        }
        OptionalLong area = settings.object(guild.getIdLong(), DiscordSetup.LOG_AREA);
        Category category = area.isPresent() ? guild.getCategoryById(area.getAsLong()) : null;
        if (category == null || !guild.getSelfMember().hasPermission(Permission.MANAGE_CHANNEL, Permission.MANAGE_ROLES)) {
            return null;
        }
        ChannelAction<TextChannel> action = guild.createTextChannel(NAME, category).setTopic(TOPIC)
                .addPermissionOverride(guild.getPublicRole(), Set.of(), DiscordTickets.HIDDEN)
                .addPermissionOverride(guild.getSelfMember(), DiscordSetup.TALK, Set.of());
        discordTickets.allowStaff(action, guild);
        crew.readers(guild).forEach(role -> action.addRolePermissionOverride(role.getIdLong(), DiscordSetup.allowed(), Set.of()));
        TextChannel channel = action.complete();
        settings.remember(guild.getIdLong(), DiscordSetup.TICKET_BOARD, channel.getIdLong());
        return channel;
    }

    private String text(Guild guild) {
        Map<Long, Long> channels = new HashMap<>();
        db.sql("SELECT ticket_id, channel_id FROM discord_game_tickets WHERE guild_id = :guild AND channel_id IS NOT NULL").param("guild", guild.getIdLong())
                .query((org.springframework.jdbc.core.RowCallbackHandler) rs -> channels.put(rs.getLong(1), rs.getLong(2)));
        List<Ticket> open = tickets.search(new TicketService.Filter("", null, null, null, null, null, false), Order.PRIORITY, 0);
        List<String> lines = new ArrayList<>();
        for (Ticket t : open) {
            String state = t.state() == State.WAITING ? "⏳ wartet auf den Spieler" : t.needsAnswer() ? "✍️ wartet auf euch" : t.state().label();
            lines.add(mark(t.priority()) + " " + Optional.ofNullable(channels.get(t.id())).map(c -> "<#" + c + ">").orElse("**#" + t.id() + "**") + " "
                    + DiscordAlliances.plain(DiscordTickets.cut(t.subject(), 60)) + "\n└ " + DiscordAlliances.plain(t.player()) + " · " + state + " · "
                    + (t.assignee() == null ? "niemand zuständig" : DiscordAlliances.plain(t.assignee())) + " · seit <t:" + t.createdAt().getEpochSecond() + ":R>");
        }
        db.sql("SELECT channel_id, subject, user_name, claimed_by, created_at FROM discord_tickets WHERE guild_id = :guild AND closed_at IS NULL AND channel_id IS NOT NULL ORDER BY created_at")
                .param("guild", guild.getIdLong()).query((rs, i) -> "🎫 <#" + rs.getLong("channel_id") + "> " + DiscordAlliances.plain(DiscordTickets.cut(rs.getString("subject"), 60))
                        + "\n└ " + DiscordAlliances.plain(rs.getString("user_name")) + " · nur auf Discord · "
                        + (rs.getString("claimed_by") == null ? "niemand zuständig" : DiscordAlliances.plain(rs.getString("claimed_by")))
                        + " · seit <t:" + rs.getTimestamp("created_at").toInstant().getEpochSecond() + ":R>").list().forEach(lines::add);
        if (lines.isEmpty()) {
            return "Gerade ist kein Ticket offen. 🎉";
        }
        StringBuilder text = new StringBuilder("🔴 dringend · 🟠 hoch · 🟢 normal · ⚪ niedrig\n");
        int written = 0;
        for (String line : lines) {
            if (text.length() + line.length() > MOST) {
                break;
            }
            text.append('\n').append(line);
            written++;
        }
        if (written < lines.size()) {
            text.append("\n\n… und weitere. Alle stehen im Admin-Bereich.");
        }
        return text.toString();
    }

    private void write(TextChannel channel, String text) {
        EmbedBuilder embed = DiscordEmbeds.of(channel.getJDA().getSelfUser(), settings.options().rgb()).setTitle("📋 Offene Tickets").setDescription(text);
        OptionalLong known = settings.object(channel.getGuild().getIdLong(), TEXT);
        if (known.isPresent()) {
            try {
                channel.editMessageEmbedsById(known.getAsLong(), embed.build()).complete();
                return;
            } catch (ErrorResponseException e) {
                if (e.getErrorResponse() != ErrorResponse.UNKNOWN_MESSAGE && e.getErrorResponse() != ErrorResponse.UNKNOWN_CHANNEL) {
                    throw e;
                }
            }
        }
        settings.remember(channel.getGuild().getIdLong(), TEXT, channel.sendMessageEmbeds(embed.build()).complete().getIdLong());
    }

    /** Alle überfälligen auf einmal, damit das Team nur eine Benachrichtigung bekommt. */
    private void remind(Guild guild) {
        long hours = game.getLong("tickets.teamHours");
        OptionalLong id = settings.object(guild.getIdLong(), DiscordSetup.LOG);
        TextChannel channel = id.isPresent() ? guild.getTextChannelById(id.getAsLong()) : null;
        if (hours == 0 || channel == null || !channel.canTalk()) {
            return;
        }
        List<Ticket> late = tickets.overdue(hours);
        if (late.isEmpty()) {
            return;
        }
        StringBuilder text = new StringBuilder();
        for (Ticket t : late.subList(0, Math.min(15, late.size()))) {
            text.append(mark(t.priority())).append(" **#").append(t.id()).append("** ").append(DiscordAlliances.plain(t.subject())).append(" · ")
                    .append(t.assignee() == null ? "niemand zuständig" : DiscordAlliances.plain(t.assignee())).append('\n');
        }
        if (late.size() > 15) {
            text.append("… und ").append(late.size() - 15).append(" weitere");
        }
        String ping = crew.mention(guild, DiscordCrew.SUPPORT);
        channel.sendMessageEmbeds(DiscordEmbeds.of(guild.getJDA().getSelfUser(), settings.options().rgb())
                        .setTitle(late.size() == 1 ? "⏰ Ein Spieler wartet auf Antwort" : "⏰ " + late.size() + " Spieler warten auf Antwort")
                        .setDescription(text + "\nSeit mehr als " + (hours == 1 ? "einer Stunde" : hours + " Stunden") + " hat hier niemand vom Team geantwortet.").build())
                .setContent(ping.isEmpty() ? null : ping).setAllowedMentions(Set.of(Message.MentionType.ROLE))
                .complete();
        tickets.nudged(late.stream().map(Ticket::id).toList());
    }
}
