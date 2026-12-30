package de.leitstellelive.discord;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.discord.DiscordBot.Server;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.channel.middleman.StandardGuildMessageChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction;
import net.dv8tion.jda.api.utils.FileUpload;
import net.dv8tion.jda.api.utils.MarkdownSanitizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Was Meldungen über Neues aus sozialen Netzwerken gemeinsam haben: Kanal, Benachrichtigung und das Aussehen der Nachricht. */
@Component
@ConditionalOnWebApplication
class DiscordClips {

    /**
     * @param text   Vorlage mit {@code {titel}} und {@code {account}}
     * @param button Aufschrift des Knopfs zum Beitrag
     */
    record Notice(String kind, String ref, String text, String title, String account, Instant at, String link, String button, FeedHttp.Image image) {
    }

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(titel|account)}");

    private final DiscordSettings settings;
    private final DiscordTickets tickets;
    private final JdbcClient db;

    DiscordClips(DiscordSettings settings, DiscordTickets tickets, JdbcClient db) {
        this.settings = settings;
        this.tickets = tickets;
        this.db = db;
    }

    /** Der gewählte Kanal, sonst der eigene. */
    StandardGuildMessageChannel channel(Guild guild, String key, String name, String chosen) {
        StandardGuildMessageChannel channel = chosen.isEmpty() ? settings.channel(guild, key).orElse(null)
                : guild.getChannelById(StandardGuildMessageChannel.class, chosen);
        if (channel == null) {
            throw ApiException.conflict(chosen.isEmpty() ? "Der Kanal „" + name + "“ fehlt noch. Lege ihn unter „Bot und Aufbau“ mit „Nur ergänzen“ an."
                    : "Den gewählten Kanal gibt es nicht mehr.");
        }
        if (!channel.canTalk()) {
            throw ApiException.conflict("Im Kanal „" + channel.getName() + "“ darf der Bot nicht schreiben.");
        }
        return channel;
    }

    /** Kanäle zur Wahl. */
    List<Server> channels(Guild guild) {
        return guild.getChannels().stream().filter(StandardGuildMessageChannel.class::isInstance)
                .map(StandardGuildMessageChannel.class::cast).filter(c -> c.canTalk() && !tickets.isTicket(c.getIdLong()))
                .map(c -> new Server(c.getId(), c.getName())).toList();
    }

    /** Warum gerade niemand benachrichtigt würde, {@code null} ohne Grund. */
    String hint(Guild guild, String ping) {
        if (ping.isEmpty()) {
            return null;
        }
        // Auch die Rollen darf nur erwähnen, wer dieses Recht hat.
        if (!guild.getSelfMember().hasPermission(Permission.MESSAGE_MENTION_EVERYONE)) {
            return "Dem Bot fehlt in Discord das Recht, alle und alle Rollen zu erwähnen. Bis dahin benachrichtigt er niemanden.";
        }
        boolean gone = DiscordSetup.PINGS.contains(ping) && settings.object(guild.getIdLong(), ping).stream()
                .noneMatch(id -> guild.getRoleById(id) != null);
        return gone ? "Die Rolle für die Benachrichtigung fehlt noch. Lege sie unter „Bot und Aufbau“ mit „Nur ergänzen“ an." : null;
    }

    /** @param ping leer für niemanden, sonst wie in den Einstellungen */
    String mention(Guild guild, String ping) {
        OptionalLong role = DiscordSetup.PINGS.contains(ping) ? settings.object(guild.getIdLong(), ping) : OptionalLong.empty();
        return List.of("everyone", "here").contains(ping) ? "@" + ping : role.isPresent() ? "<@&" + role.getAsLong() + ">" : "";
    }

    /** @param ping leer für niemanden */
    void send(StandardGuildMessageChannel channel, Notice notice, String ping) {
        String title = MarkdownSanitizer.escape(DiscordTickets.cut(notice.title, 1500));
        EmbedBuilder embed = DiscordEmbeds.text(channel.getJDA().getSelfUser(), settings.options().rgb(), DiscordTickets.cut(
                fill(notice.text, Map.of("titel", title, "account", notice.account)), 4000)).setTimestamp(notice.at);
        if (notice.image != null) {
            embed.setImage("attachment://" + notice.image.name());
        }
        MessageCreateAction message = channel.sendMessage(mention(channel.getGuild(), ping)).addEmbeds(embed.build())
                .addComponents(ActionRow.of(Button.link(notice.link, notice.button)))
                .setAllowedMentions(Set.of(Message.MentionType.ROLE, Message.MentionType.EVERYONE, Message.MentionType.HERE));
        if (notice.image != null) {
            message.addFiles(FileUpload.fromData(notice.image.bytes(), notice.image.name()));
        }
        remember(notice.kind, notice.ref, message::complete);
    }

    boolean sent(String kind, String ref) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM discord_posts WHERE kind = :kind AND ref = :ref)").param("kind", kind).param("ref", ref)
                .query(Boolean.class).single();
    }

    /** Merkt sich die Meldung vor dem Senden: Geht nur die Antwort verloren, soll sie nicht noch einmal hinausgehen. */
    void remember(String kind, String ref, Runnable send) {
        boolean added = db.sql("INSERT INTO discord_posts (kind, ref) VALUES (:kind, :ref) ON CONFLICT DO NOTHING").param("kind", kind)
                .param("ref", ref).update() > 0;
        try {
            send.run();
        } catch (RuntimeException e) {
            if (added && !(e instanceof ErrorResponseException response && response.isServerError())) {
                db.sql("DELETE FROM discord_posts WHERE kind = :kind AND ref = :ref").param("kind", kind).param("ref", ref).update();
            }
            throw e;
        }
    }

    /** Ersetzt alle Platzhalter auf einmal, damit einer im Titel eines Videos stehen bleibt. */
    private static String fill(String text, Map<String, String> values) {
        return PLACEHOLDER.matcher(text).replaceAll(m -> Matcher.quoteReplacement(values.get(m.group(1))));
    }
}
