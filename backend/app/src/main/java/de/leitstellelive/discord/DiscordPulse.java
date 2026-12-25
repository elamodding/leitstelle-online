package de.leitstellelive.discord;

import de.leitstellelive.realtime.Presence;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.concurrent.TimeUnit;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;
import net.dv8tion.jda.api.entities.emoji.Emoji;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Kleine Dinge, die von selbst laufen: Zahlen in Kanalnamen und Abstimmungen über Vorschläge. */
@Component
class DiscordPulse {

    private static final Logger LOG = LoggerFactory.getLogger(DiscordPulse.class);
    /** Discord erlaubt je Kanal nur zwei neue Namen in zehn Minuten. */
    private static final Duration PAUSE = Duration.ofMinutes(10);

    private final JdbcClient db;
    private final DiscordSettings settings;
    private final Presence presence;
    private volatile Instant next = Instant.MIN;

    DiscordPulse(JdbcClient db, DiscordSettings settings, Presence presence) {
        this.db = db;
        this.settings = settings;
        this.presence = presence;
    }

    static final Map<String, String> COUNTERS = Map.of("counter:members", "👥 Mitglieder", "counter:online", "🟢 Im Spiel", "counter:missions", "🚨 Einsätze");

    void counters(Guild guild) {
        if (!settings.options().life().counters() || Instant.now().isBefore(next)) {
            return;
        }
        next = Instant.now().plus(PAUSE);
        COUNTERS.forEach((key, label) -> {
            OptionalLong id = settings.object(guild.getIdLong(), key);
            VoiceChannel channel = id.isPresent() ? guild.getVoiceChannelById(id.getAsLong()) : null;
            String name = channel == null ? "" : label + ": " + NumberFormat.getIntegerInstance(Locale.GERMANY).format(value(guild, key));
            if (channel != null && !channel.getName().equals(name)) {
                channel.getManager().setName(name).timeout(30, TimeUnit.SECONDS).queue(null, e -> LOG.debug("Zahl nicht gezeigt: {}", e.getMessage()));
            }
        });
    }

    private long value(Guild guild, String key) {
        return switch (key) {
            case "counter:members" -> guild.getMemberCount();
            case "counter:online" -> presence.onlineCount();
            default -> db.sql("SELECT count(*) FROM missions WHERE state = 'OPEN'").query(Long.class).single();
        };
    }

    /** Unter einen Vorschlag kommen Daumen und ein Thema zum Besprechen. */
    void suggestion(Message message) {
        if (!settings.options().life().suggestions() || !(message.getChannel() instanceof TextChannel channel)
                || settings.objects(channel.getGuild().getIdLong(), "free:").entrySet().stream()
                        .noneMatch(e -> e.getValue() == channel.getIdLong() && e.getKey().toLowerCase(Locale.ROOT).contains("vorschl"))) {
            return;
        }
        message.addReaction(Emoji.fromUnicode("👍")).queue(null, DiscordPulse::missed);
        message.addReaction(Emoji.fromUnicode("👎")).queue(null, DiscordPulse::missed);
        String title = message.getContentDisplay().strip().replaceAll("\\s+", " ");
        message.createThreadChannel(title.isEmpty() ? "Vorschlag" : DiscordTickets.cut(title, 80)).queue(null, DiscordPulse::missed);
    }

    private static void missed(Throwable e) {
        LOG.warn("Vorschlag nicht vorbereitet: {}", e.getMessage());
    }
}
