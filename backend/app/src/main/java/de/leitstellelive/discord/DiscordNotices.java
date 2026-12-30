package de.leitstellelive.discord;

import java.util.List;
import java.util.OptionalLong;
import java.util.Set;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.PermissionOverride;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.middleman.StandardGuildMessageChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.requests.restaction.ChannelAction;
import org.springframework.stereotype.Component;

/** Kanäle, in denen nur der Bot schreibt, und Nachrichten darin, die er immer wieder erneuert statt neu zu schicken. */
@Component
class DiscordNotices {

    private final DiscordSettings settings;

    DiscordNotices(DiscordSettings settings) {
        this.settings = settings;
    }

    /**
     * Auf schon eingerichteten Servern kommt der Kanal von selbst dazu. Hat ihn jemand gelöscht, bleibt er weg.
     *
     * @param areas Schlüssel der Bereiche, der erste vorhandene gilt
     * @param below Schlüssel des Kanals, unter dem er stehen soll, {@code null} für ganz unten
     */
    StandardGuildMessageChannel channel(Guild guild, String key, String name, String topic, List<String> areas, String below) {
        OptionalLong known = settings.object(guild.getIdLong(), key);
        if (known.isPresent()) {
            return guild.getChannelById(StandardGuildMessageChannel.class, known.getAsLong());
        }
        if (!creates(guild, areas)) {
            return null;
        }
        Category category = category(guild, areas);
        ChannelAction<TextChannel> action = guild.createTextChannel(name, category).setTopic(topic)
                .addPermissionOverride(guild.getPublicRole(), Set.of(), DiscordSetup.WRITE)
                .addPermissionOverride(guild.getSelfMember(), DiscordSetup.TALK, Set.of());
        for (String staff : DiscordSetup.STAFF) {
            OptionalLong id = settings.object(guild.getIdLong(), staff);
            Role role = id.isPresent() ? guild.getRoleById(id.getAsLong()) : null;
            if (role != null) {
                action = action.addPermissionOverride(role, DiscordSetup.TALK, Set.of());
            }
        }
        OptionalLong upper = below == null ? OptionalLong.empty() : settings.object(guild.getIdLong(), below);
        StandardGuildMessageChannel above = upper.isPresent() ? guild.getChannelById(StandardGuildMessageChannel.class, upper.getAsLong()) : null;
        if (above != null) {
            // Bei gleicher Position steht der ältere Kanal oben.
            action = action.setPosition(above.getPositionRaw());
        }
        TextChannel channel = action.complete();
        settings.remember(guild.getIdLong(), key, channel.getIdLong());
        return channel;
    }

    private Category category(Guild guild, List<String> areas) {
        OptionalLong area = areas.stream().map(a -> settings.object(guild.getIdLong(), a)).filter(OptionalLong::isPresent).findFirst().orElse(OptionalLong.empty());
        return area.isPresent() ? guild.getCategoryById(area.getAsLong()) : null;
    }

    /** Ob der Bot einen Kanal in einem dieser Bereiche selbst anlegen kann. */
    boolean creates(Guild guild, List<String> areas) {
        return category(guild, areas) != null && guild.getSelfMember().hasPermission(Permission.MANAGE_CHANNEL, Permission.MANAGE_ROLES);
    }

    /** Kanal bei den Protokollen, mit denselben Rechten wie der Bereich. Ist der nicht für alle anderen gesperrt, bleibt es still. */
    StandardGuildMessageChannel teamChannel(Guild guild, String key, String name, String topic) {
        OptionalLong known = settings.object(guild.getIdLong(), key);
        if (known.isPresent()) {
            return guild.getChannelById(StandardGuildMessageChannel.class, known.getAsLong());
        }
        OptionalLong area = settings.object(guild.getIdLong(), "category:log");
        Category category = area.isPresent() ? guild.getCategoryById(area.getAsLong()) : null;
        PermissionOverride everyone = category == null ? null : category.getPermissionOverride(guild.getPublicRole());
        if (everyone == null || !everyone.getDenied().contains(Permission.VIEW_CHANNEL)
                || !guild.getSelfMember().hasPermission(category, Permission.MANAGE_CHANNEL, Permission.MANAGE_ROLES)) {
            return null;
        }
        TextChannel channel = guild.createTextChannel(name, category).setTopic(topic).syncPermissionOverrides().complete();
        settings.remember(guild.getIdLong(), key, channel.getIdLong());
        return channel;
    }

    void write(StandardGuildMessageChannel channel, String key, EmbedBuilder embed, List<ActionRow> rows) {
        OptionalLong known = settings.object(channel.getGuild().getIdLong(), key);
        if (known.isPresent()) {
            try {
                channel.editMessageEmbedsById(known.getAsLong(), embed.build()).setComponents(rows).complete();
                return;
            } catch (ErrorResponseException e) {
                // Gelöscht oder in einem inzwischen neu angelegten Kanal: neu schreiben.
                if (e.getErrorResponse() != ErrorResponse.UNKNOWN_MESSAGE && e.getErrorResponse() != ErrorResponse.UNKNOWN_CHANNEL) {
                    throw e;
                }
            }
        }
        settings.remember(channel.getGuild().getIdLong(), key, channel.sendMessageEmbeds(embed.build()).setComponents(rows).complete().getIdLong());
    }
}
