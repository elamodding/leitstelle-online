package de.leitstellelive.discord;

import de.leitstellelive.realtime.Presence;
import java.text.NumberFormat;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.List;
import java.util.OptionalLong;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;
import net.dv8tion.jda.api.entities.emoji.Emoji;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Kleine Dinge, die von selbst laufen: Adresse und Zahlen in Kanalnamen und Abstimmungen über Vorschläge. */
@Component
@ConditionalOnWebApplication
class DiscordPulse {

    private static final Logger LOG = LoggerFactory.getLogger(DiscordPulse.class);
    /** Discord erlaubt je Kanal nur zwei neue Namen in zehn Minuten. */
    private static final Duration PAUSE = Duration.ofMinutes(10);

    private final JdbcClient db;
    private final DiscordSettings settings;
    private final Presence presence;
    private final GameAddress address;
    private volatile Instant next = Instant.MIN;

    DiscordPulse(JdbcClient db, DiscordSettings settings, Presence presence, GameAddress address) {
        this.db = db;
        this.settings = settings;
        this.presence = presence;
        this.address = address;
    }

    /** Ein Sprachkanal, der nur etwas zeigt. */
    record Sign(String key, String label) {
    }

    static final String DOMAIN = "counter:domain";
    /** Die Zahlen von oben nach unten. Darüber steht die Adresse des Spiels. */
    static final List<Sign> COUNTERS = List.of(new Sign("counter:online", "🟢 Im Spiel"), new Sign("counter:missions", "🚨 Einsätze"),
            new Sign("counter:members", "👥 Mitglieder"));

    /** So steht die Adresse in der Kanalliste, ohne {@code https://}. */
    static String domain(String url) {
        return "🌐 " + DiscordTickets.cut(url.replaceFirst("^https?://", "").replaceFirst("/+$", ""), 90);
    }

    void counters(Guild guild) {
        if (!settings.options().life().counters() || Instant.now().isBefore(next)) {
            return;
        }
        next = Instant.now().plus(PAUSE);
        address.known().ifPresent(url -> show(guild, DOMAIN, () -> domain(url)));
        COUNTERS.forEach(c -> show(guild, c.key, () -> c.label + ": " + NumberFormat.getIntegerInstance(Locale.GERMANY).format(value(guild, c.key))));
    }

    private void show(Guild guild, String key, Supplier<String> text) {
        OptionalLong id = settings.object(guild.getIdLong(), key);
        VoiceChannel channel = id.isPresent() ? guild.getVoiceChannelById(id.getAsLong()) : null;
        if (channel == null) {
            return;
        }
        String name = text.get();
        if (!channel.getName().equals(name)) {
            channel.getManager().setName(name).timeout(30, TimeUnit.SECONDS).queue(null, e -> LOG.debug("Kanalname nicht geändert: {}", e.getMessage()));
        }
    }

    private long value(Guild guild, String key) {
        return switch (key) {
            case "counter:members" -> guild.getMemberCount();
            case "counter:online" -> presence.onlineCount();
            default -> db.sql("SELECT count(*) FROM missions m WHERE state = 'OPEN' AND NOT EXISTS (SELECT 1 FROM users s WHERE s.id = m.user_id AND s.social)").query(Long.class).single();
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
