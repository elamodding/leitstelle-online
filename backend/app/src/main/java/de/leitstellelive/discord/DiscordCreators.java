package de.leitstellelive.discord;

import de.leitstellelive.creators.CreatorService;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.middleman.StandardGuildMessageChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.requests.restaction.ChannelAction;
import net.dv8tion.jda.api.utils.MarkdownSanitizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.stereotype.Component;

/** Hält im Kanal für Creator die Liste aller aktiven Codes mit kurzen Zahlen aktuell. */
@Component
@ConditionalOnWebApplication
class DiscordCreators {

    private static final Logger LOG = LoggerFactory.getLogger(DiscordCreators.class);
    static final String NAME = "🎬┃creator";
    static final String TOPIC = "Unsere Creator, ihre Codes und wie viele Spieler schon dabei sind";
    /** Schlüssel der Nachrichten, eine je Seite. */
    private static final String TEXT = "text:creators:";
    private static final Duration PAUSE = Duration.ofMinutes(10);
    /** So viele Zeichen passen sicher in eine Nachricht. */
    private static final int PAGE = 3800;

    private final CreatorService creators;
    private final DiscordSettings settings;
    private final GameAddress address;
    private volatile Instant next = Instant.MIN;
    /** Was zuletzt geschrieben wurde, damit Unverändertes nicht noch einmal hinausgeht. */
    private volatile List<String> shown = List.of();
    private volatile long channelId;

    DiscordCreators(CreatorService creators, DiscordSettings settings, GameAddress address) {
        this.creators = creators;
        this.settings = settings;
        this.address = address;
    }

    void tick(Guild guild) {
        if (!settings.options().life().creators() || !creators.enabled() || Instant.now().isBefore(next)) {
            return;
        }
        next = Instant.now().plus(PAUSE);
        StandardGuildMessageChannel channel = channel(guild);
        if (channel == null || !channel.canTalk()) {
            return;
        }
        List<String> pages = pages();
        if (channel.getIdLong() == channelId && pages.equals(shown)) {
            return;
        }
        for (int i = 0; i < pages.size(); i++) {
            write(channel, TEXT + (i + 1), i == 0 ? "🎬 Unsere Creator" : null, pages.get(i));
        }
        // Sind es weniger Seiten als zuvor, verschwinden die übrigen.
        for (Map.Entry<String, Long> old : settings.objects(guild.getIdLong(), TEXT).entrySet()) {
            if (Integer.parseInt(old.getKey().substring(TEXT.length())) > pages.size()) {
                settings.forget(guild.getIdLong(), old.getKey());
                channel.deleteMessageById(old.getValue()).queue(null, e -> LOG.debug("Alte Seite nicht gelöscht: {}", e.getMessage()));
            }
        }
        channelId = channel.getIdLong();
        shown = pages;
    }

    /** Auf schon eingerichteten Servern kommt der Kanal von selbst dazu. Hat ihn jemand gelöscht, bleibt er weg. */
    private StandardGuildMessageChannel channel(Guild guild) {
        OptionalLong known = settings.object(guild.getIdLong(), DiscordSetup.CREATORS);
        if (known.isPresent()) {
            return guild.getChannelById(StandardGuildMessageChannel.class, known.getAsLong());
        }
        OptionalLong news = settings.object(guild.getIdLong(), "category:news");
        // Ältere Server haben ihre Nachrichtenkanäle noch im Bereich „Start“.
        OptionalLong area = news.isPresent() ? news : settings.object(guild.getIdLong(), "category:start");
        Category category = area.isPresent() ? guild.getCategoryById(area.getAsLong()) : null;
        if (category == null || !guild.getSelfMember().hasPermission(Permission.MANAGE_CHANNEL, Permission.MANAGE_ROLES)) {
            return null;
        }
        ChannelAction<TextChannel> action = guild.createTextChannel(NAME, category).setTopic(TOPIC)
                .addPermissionOverride(guild.getPublicRole(), Set.of(), DiscordSetup.WRITE)
                .addPermissionOverride(guild.getSelfMember(), DiscordSetup.TALK, Set.of());
        for (String key : DiscordSetup.STAFF) {
            OptionalLong id = settings.object(guild.getIdLong(), key);
            Role role = id.isPresent() ? guild.getRoleById(id.getAsLong()) : null;
            if (role != null) {
                action = action.addPermissionOverride(role, DiscordSetup.TALK, Set.of());
            }
        }
        TextChannel channel = action.complete();
        settings.remember(guild.getIdLong(), DiscordSetup.CREATORS, channel.getIdLong());
        return channel;
    }

    private List<String> pages() {
        List<CreatorService.Card> cards = creators.cards();
        String url = address.known().map(u -> u.replaceFirst("/+$", "")).orElse("");
        List<String> pages = new ArrayList<>();
        StringBuilder page = new StringBuilder("Gib bei der Registrierung einen dieser Codes ein, dann startest du mit einer Belohnung und unterstützt den Creator.\n");
        if (cards.isEmpty()) {
            page.append("\nGerade ist kein Code aktiv.");
        }
        for (CreatorService.Card c : cards) {
            String code = url.isEmpty() ? "`" + c.code() + "`" : "[`" + c.code() + "`](" + url + "/?creator=" + c.code() + ")";
            String entry = "\n**" + MarkdownSanitizer.escape(c.owner()) + "** · " + code + "\n" + (c.players() == 0 ? "Noch keine Spieler, sei der erste\n"
                    : (c.players() == 1 ? "1 Spieler" : c.players() + " Spieler") + " · " + c.fresh() + " neu und " + c.active() + " aktiv in 7 Tagen\n");
            if (page.length() + entry.length() > PAGE) {
                pages.add(page.toString().strip());
                page.setLength(0);
            }
            page.append(entry);
        }
        pages.add(page.toString().strip());
        return pages;
    }

    private void write(StandardGuildMessageChannel channel, String key, String title, String text) {
        EmbedBuilder embed = DiscordEmbeds.of(channel.getJDA().getSelfUser(), settings.options().rgb()).setTitle(title).setDescription(text);
        OptionalLong known = settings.object(channel.getGuild().getIdLong(), key);
        if (known.isPresent()) {
            try {
                channel.editMessageEmbedsById(known.getAsLong(), embed.build()).complete();
                return;
            } catch (ErrorResponseException e) {
                // Gelöscht oder in einem inzwischen neu angelegten Kanal: neu schreiben.
                if (e.getErrorResponse() != ErrorResponse.UNKNOWN_MESSAGE && e.getErrorResponse() != ErrorResponse.UNKNOWN_CHANNEL) {
                    throw e;
                }
            }
        }
        settings.remember(channel.getGuild().getIdLong(), key, channel.sendMessageEmbeds(embed.build()).complete().getIdLong());
    }
}
