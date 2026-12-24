package de.leitstellelive.discord;

import de.leitstellelive.discord.DiscordLayout.Access;
import de.leitstellelive.discord.DiscordLayout.Section;
import de.leitstellelive.discord.DiscordSettings.Options;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.Consumer;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.requests.restaction.ChannelAction;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import net.dv8tion.jda.api.utils.messages.MessageEditData;

/**
 * Legt Rollen, Kanäle und Texte an. Vorhandenes bleibt, gelöscht wird nie, ein weiterer Lauf ergänzt nur und bringt die
 * Texte des Bots auf den neuen Stand.
 */
final class DiscordSetup {

    record StaffRole(String key, String name, int color, Set<Permission> permissions) {
    }

    static final List<StaffRole> STAFF = List.of(
            new StaffRole("staff:lead", "Leitung", 0xE3141B, EnumSet.of(Permission.KICK_MEMBERS, Permission.BAN_MEMBERS,
                    Permission.MODERATE_MEMBERS, Permission.MESSAGE_MANAGE)),
            new StaffRole("staff:mod", "Moderation", 0xF2C311, EnumSet.of(Permission.KICK_MEMBERS, Permission.MODERATE_MEMBERS,
                    Permission.MESSAGE_MANAGE)));

    static final String NEWS = "channel:news";
    static final String UPDATES = "channel:updates";
    static final String TICKETS = "category:tickets";
    static final String LOG = "channel:log";

    /** Rechte für Mitglieder eines Tickets und das Team. */
    static final Set<Permission> TALK = EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_HISTORY,
            Permission.MESSAGE_ATTACH_FILES, Permission.MESSAGE_EMBED_LINKS);
    private static final Set<Permission> WRITE = EnumSet.of(Permission.MESSAGE_SEND, Permission.CREATE_PUBLIC_THREADS,
            Permission.CREATE_PRIVATE_THREADS, Permission.MESSAGE_SEND_IN_THREADS);
    private static final Set<Permission> SEE = EnumSet.of(Permission.VIEW_CHANNEL, Permission.VOICE_CONNECT);

    /** Was der Bot auf dem Server dürfen muss. Rechte kann er nur vergeben, wenn er sie selbst hat. */
    static final Set<Permission> NEEDED = EnumSet.of(Permission.MANAGE_ROLES, Permission.MANAGE_CHANNEL,
            Permission.VOICE_CONNECT, Permission.CREATE_PUBLIC_THREADS, Permission.CREATE_PRIVATE_THREADS,
            Permission.MESSAGE_SEND_IN_THREADS);

    static {
        STAFF.forEach(s -> NEEDED.addAll(s.permissions));
        NEEDED.addAll(TALK);
    }

    private final Guild guild;
    private final DiscordSettings settings;
    private final Options options;
    private final Consumer<String> log;
    private final List<Role> staff = new ArrayList<>();

    DiscordSetup(Guild guild, DiscordSettings settings, Options options, Consumer<String> log) {
        this.guild = guild;
        this.settings = settings;
        this.options = options;
        this.log = log;
    }

    void run() {
        List<Permission> missing = NEEDED.stream().filter(p -> !guild.getSelfMember().hasPermission(p)).toList();
        if (!missing.isEmpty()) {
            throw new IllegalStateException("Dem Bot fehlen Rechte auf dem Server: "
                    + String.join(", ", missing.stream().map(Permission::getName).toList())
                    + ". Lade ihn über den Einladungslink noch einmal ein.");
        }
        STAFF.forEach(s -> staff.add(role(s.key, s.name, s.color, s.permissions)));
        options.roles().forEach(name -> role("role:" + name, name, 0, Set.of()));

        Category start = category("category:start", "Leitstelle", Access.READ, true);
        text("text:welcome", channel("channel:welcome", start, "willkommen", "Start hier", Access.READ, true), options.welcome());
        text("text:rules", channel("channel:rules", start, "regeln", "Was hier gilt", Access.READ, true), options.rules());
        channel(NEWS, start, "ankündigungen", "Neuigkeiten, Events und Wartungen", Access.READ, true);
        channel(UPDATES, start, "updates", "Neue Versionen und Änderungen", Access.READ, true);
        if (!options.roles().isEmpty()) {
            message("text:roles", channel("channel:roles", start, "rollen", "Zeig, was dich interessiert", Access.READ, true),
                    options.roleText(), options.roles().stream().map(r -> Button.secondary("role:" + r, r)).toList());
        }
        if (options.tickets()) {
            // Beides nur für das Team. Einen gleichnamigen Kanal übernimmt der Bot hier nie, er könnte offen sein.
            category(TICKETS, "Tickets", Access.TEAM, false);
            channel(LOG, category("category:log", "Ticket-Archiv", Access.TEAM, false), "ticket-protokoll",
                    "Neue und geschlossene Tickets mit Verlauf", Access.TEAM, false);
            message("text:tickets", channel("channel:tickets", start, "ticket-eröffnen", "Hilfe vom Team", Access.READ, true),
                    options.ticketIntro(), options.topics().stream()
                            .map(t -> Button.primary("ticket:open:" + t.label(), t.label())).toList());
        }
        for (Section section : DiscordLayout.parse(options.layout()).sections()) {
            Category category = category("section:" + section.name(), section.name(), section.access(),
                    section.access() != Access.TEAM);
            for (DiscordLayout.Channel c : section.channels()) {
                String key = "free:" + section.name() + "/" + c.name();
                if (c.voice()) {
                    voice(key + "/voice", category, c.name(), section.access());
                } else {
                    channel(key, category, c.name(), c.topic(), section.access(), section.access() != Access.TEAM);
                }
            }
        }
        log.accept("Fertig.");
    }

    private Role role(String key, String name, int color, Collection<Permission> permissions) {
        OptionalLong known = settings.object(guild.getIdLong(), key);
        Role role = known.isPresent() ? guild.getRoleById(known.getAsLong()) : null;
        // Gleichnamige Rollen mit Rechten übernimmt der Bot nicht zur freien Wahl.
        if (role == null) {
            role = guild.getRolesByName(name, true).stream().filter(r -> !r.isManaged() && guild.getSelfMember().canInteract(r)
                    && (!permissions.isEmpty() || r.getPermissionsRaw() == 0)).findFirst().orElse(null);
        }
        if (role == null) {
            role = guild.createRole().setName(name).setColor(color).setHoisted(!permissions.isEmpty())
                    .setPermissions(permissions).complete();
            log.accept("Rolle " + name + " angelegt");
        }
        settings.remember(guild.getIdLong(), key, role.getIdLong());
        return role;
    }

    private Category category(String key, String name, Access access, boolean adopt) {
        OptionalLong known = settings.object(guild.getIdLong(), key);
        Category category = known.isPresent() ? guild.getCategoryById(known.getAsLong()) : null;
        if (category == null && adopt) {
            category = guild.getCategoriesByName(name, true).stream().findFirst().orElse(null);
        }
        if (category == null) {
            category = restrict(guild.createCategory(name), access).complete();
            log.accept("Bereich " + name + " angelegt");
        }
        settings.remember(guild.getIdLong(), key, category.getIdLong());
        return category;
    }

    private TextChannel channel(String key, Category category, String name, String topic, Access access, boolean adopt) {
        OptionalLong known = settings.object(guild.getIdLong(), key);
        TextChannel channel = known.isPresent() ? guild.getTextChannelById(known.getAsLong()) : null;
        if (channel == null && adopt) {
            channel = category.getTextChannels().stream().filter(c -> same(c, name)).findFirst().orElse(null);
        }
        if (channel == null) {
            channel = restrict(guild.createTextChannel(name, category).setTopic(topic), access).complete();
            log.accept("Kanal " + name + " angelegt");
        }
        settings.remember(guild.getIdLong(), key, channel.getIdLong());
        return channel;
    }

    private void voice(String key, Category category, String name, Access access) {
        OptionalLong known = settings.object(guild.getIdLong(), key);
        GuildChannel channel = known.isPresent() ? guild.getVoiceChannelById(known.getAsLong()) : null;
        if (channel == null && access != Access.TEAM) {
            channel = category.getVoiceChannels().stream().filter(c -> c.getName().equalsIgnoreCase(name)).findFirst().orElse(null);
        }
        if (channel == null) {
            channel = restrict(guild.createVoiceChannel(name, category), access).complete();
            log.accept("Sprachkanal " + name + " angelegt");
        }
        settings.remember(guild.getIdLong(), key, channel.getIdLong());
    }

    private static boolean same(GuildChannel channel, String name) {
        return DiscordLayout.normal(channel.getName()).equals(DiscordLayout.normal(name));
    }

    private <T extends GuildChannel> ChannelAction<T> restrict(ChannelAction<T> action, Access access) {
        if (access == Access.OPEN) {
            return action;
        }
        action.addPermissionOverride(guild.getPublicRole(), Set.of(), access == Access.TEAM ? SEE : WRITE);
        Set<Permission> allowed = EnumSet.copyOf(TALK);
        allowed.add(Permission.VOICE_CONNECT);
        staff.forEach(role -> action.addPermissionOverride(role, allowed, Set.of()));
        return action.addPermissionOverride(guild.getSelfMember(), allowed, Set.of());
    }

    private void text(String key, TextChannel channel, String text) {
        message(key, channel, text, List.of());
    }

    /** Schreibt den Text oder ändert die eigene frühere Nachricht. */
    private void message(String key, TextChannel channel, String text, List<Button> buttons) {
        MessageCreateData data = new MessageCreateBuilder().setContent(text).setAllowedMentions(Set.of())
                .setComponents(buttons.isEmpty() ? List.of() : ActionRow.partitionOf(buttons)).build();
        OptionalLong known = settings.object(guild.getIdLong(), key);
        if (known.isPresent()) {
            try {
                channel.editMessageById(known.getAsLong(), MessageEditData.fromCreateData(data)).complete();
                return;
            } catch (ErrorResponseException e) {
                // Gelöscht oder in einem inzwischen neu angelegten Kanal: neu schreiben.
                if (e.getErrorResponse() != ErrorResponse.UNKNOWN_MESSAGE && e.getErrorResponse() != ErrorResponse.UNKNOWN_CHANNEL) {
                    throw e;
                }
            }
        }
        Message sent = channel.sendMessage(data).complete();
        settings.remember(guild.getIdLong(), key, sent.getIdLong());
    }
}
