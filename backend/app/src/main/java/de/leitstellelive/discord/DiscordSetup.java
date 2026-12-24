package de.leitstellelive.discord;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.discord.DiscordLayout.Access;
import de.leitstellelive.discord.DiscordLayout.Section;
import de.leitstellelive.discord.DiscordSettings.Options;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.OptionalLong;
import java.util.Set;
import java.util.function.Consumer;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.ISnowflake;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.PermissionOverride;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.UserSnowflake;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.attribute.IPermissionContainer;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import net.dv8tion.jda.api.entities.channel.middleman.StandardGuildMessageChannel;
import net.dv8tion.jda.api.entities.emoji.Emoji;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.requests.restaction.AuditableRestAction;
import net.dv8tion.jda.api.requests.restaction.ChannelAction;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import net.dv8tion.jda.api.utils.messages.MessageEditBuilder;

/**
 * Legt Rollen, Kanäle und Texte an. Vorhandenes bleibt, ein weiterer Lauf ergänzt nur und bringt die Texte des Bots
 * auf den neuen Stand. Nur auf ausdrücklichen Wunsch löscht er vorher alle Kanäle und Rollen.
 */
final class DiscordSetup {

    record StaffRole(String key, String name, int color, Set<Permission> permissions) {
    }

    static final List<StaffRole> STAFF = List.of(
            new StaffRole("staff:lead", "👑 Leitung", 0xE3141B, EnumSet.of(Permission.KICK_MEMBERS, Permission.BAN_MEMBERS,
                    Permission.MODERATE_MEMBERS, Permission.MESSAGE_MANAGE)),
            new StaffRole("staff:mod", "🛡️ Moderation", 0xF2C311, EnumSet.of(Permission.KICK_MEMBERS, Permission.MODERATE_MEMBERS,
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

    /** Was nach dem Leeren jeder darf. Sonst sähe niemand etwas, wenn das bisher eine gelöschte Rolle erlaubte. */
    private static final Set<Permission> EVERYONE = EnumSet.of(Permission.VIEW_CHANNEL, Permission.CREATE_INSTANT_INVITE,
            Permission.NICKNAME_CHANGE, Permission.MESSAGE_SEND, Permission.MESSAGE_HISTORY, Permission.MESSAGE_ATTACH_FILES,
            Permission.MESSAGE_EMBED_LINKS, Permission.MESSAGE_ADD_REACTION, Permission.MESSAGE_SEND_IN_THREADS,
            Permission.CREATE_PUBLIC_THREADS, Permission.USE_APPLICATION_COMMANDS, Permission.VOICE_CONNECT,
            Permission.VOICE_SPEAK, Permission.VOICE_USE_VAD, Permission.VOICE_STREAM);
    /** Für den Einladungslink. */
    static final Set<Permission> INVITED = EnumSet.copyOf(EVERYONE);

    static {
        STAFF.forEach(s -> NEEDED.addAll(s.permissions));
        NEEDED.addAll(TALK);
        INVITED.addAll(NEEDED);
    }

    private final Guild guild;
    private final DiscordSettings settings;
    private final Options options;
    private final Consumer<String> log;
    /** Vorher alles löschen. */
    private final boolean reset;
    private final List<Role> staff = new ArrayList<>();

    DiscordSetup(Guild guild, DiscordSettings settings, Options options, boolean reset, Consumer<String> log) {
        this.guild = guild;
        this.settings = settings;
        this.options = options;
        this.log = log;
        this.reset = reset;
    }

    void run() {
        List<Permission> missing = NEEDED.stream().filter(p -> !guild.getSelfMember().hasPermission(p)).toList();
        if (!missing.isEmpty()) {
            throw new IllegalStateException("Dem Bot fehlen Rechte auf dem Server: "
                    + String.join(", ", missing.stream().map(Permission::getName).toList())
                    + ". Lade ihn über den Einladungslink noch einmal ein.");
        }
        try {
            // Vor dem Löschen, denn gespeicherte Einstellungen können älter sein als die heutigen Regeln.
            DiscordSettings.check(options);
        } catch (ApiException e) {
            throw new IllegalStateException("Es wurde nichts geändert. Die Einstellungen passen nicht: " + e.getMessage()
                    + " Ändere und speichere sie zuerst.");
        }
        if (reset) {
            clear();
        } else {
            renameKeys();
        }
        STAFF.forEach(s -> staff.add(role(s.key, s.name, s.color, s.permissions)));
        options.picks().forEach(p -> role("role:" + p.key(), p.name(), p.color(), Set.of()));
        crown();

        Category start = category("category:start", "🚨 Leitstelle", Access.READ, true);
        StandardGuildMessageChannel welcome = channel("channel:welcome", start, "👋┃willkommen", "Start hier", Access.READ, true);
        StandardGuildMessageChannel rules = channel("channel:rules", start, "📜┃regeln", "Was hier gilt", Access.READ, true);
        message("text:rules", rules, embed(options.rules()), List.of());
        List<Button> links = new ArrayList<>(List.of(link("📜", "Regeln", rules)));
        channel(NEWS, start, "📢┃ankündigungen", "Neuigkeiten, Events und Wartungen", Access.READ, true);
        channel(UPDATES, start, "🚀┃updates", "Neue Versionen und Änderungen", Access.READ, true);
        if (!options.roles().isEmpty()) {
            StandardGuildMessageChannel roles =
                    channel("channel:roles", start, "🎭┃rollen", "Zeig, was dich interessiert", Access.READ, true);
            message("text:roles", roles, embed(options.roleText()),
                    options.picks().stream().map(p -> Button.secondary("role:" + p.key(), p.name())).toList());
            links.add(link("🎭", "Rollen", roles));
        }
        if (options.tickets()) {
            // Beides nur für das Team. Einen gleichnamigen Kanal übernimmt der Bot hier nie, er könnte offen sein.
            category(TICKETS, "🎫 Tickets", Access.TEAM, false);
            channel(LOG, category("category:log", "🗄️ Ticket-Archiv", Access.TEAM, false), "📁┃ticket-protokoll",
                    "Neue und geschlossene Tickets mit Verlauf", Access.TEAM, false);
            StandardGuildMessageChannel tickets =
                    channel("channel:tickets", start, "🎫┃ticket-eröffnen", "Hilfe vom Team", Access.READ, true);
            EmbedBuilder intro = embed(options.ticketIntro());
            options.topics().stream().filter(t -> !t.hint().isBlank()).forEach(t -> intro.addField(t.label(), t.hint(), true));
            message("text:tickets", tickets, intro, options.topics().stream()
                    .map(t -> Button.primary("ticket:open:" + DiscordLayout.plain(t.label()), t.label())).toList());
            links.add(link("🎫", "Ticket", tickets));
        }
        for (Section section : DiscordLayout.parse(options.layout()).sections()) {
            String area = DiscordLayout.plain(section.name());
            Category category = category("section:" + area, section.name(), section.access(),
                    section.access() != Access.TEAM);
            for (DiscordLayout.Channel c : section.channels()) {
                String key = "free:" + area + "/" + DiscordLayout.plain(c.name());
                if (c.voice()) {
                    voice(key + "/voice", category, c.name(), section.access());
                } else {
                    channel(key, category, c.name(), c.topic(), section.access(), section.access() != Access.TEAM);
                }
            }
        }
        // Zuletzt, denn die Knöpfe führen in die anderen Kanäle.
        message("text:welcome", welcome, embed(options.welcome())
                .setThumbnail(guild.getSelfMember().getUser().getEffectiveAvatarUrl()), links);
        log.accept("Fertig.");
    }

    private void renameKeys() {
        long id = guild.getIdLong();
        options.picks().forEach(p -> settings.rename(id, "role:" + p.name(), "role:" + p.key()));
        for (Section section : DiscordLayout.parse(options.layout()).sections()) {
            String area = DiscordLayout.plain(section.name());
            settings.rename(id, "section:" + section.name(), "section:" + area);
            section.channels().forEach(c -> settings.rename(id, "free:" + section.name() + "/" + c.name() + (c.voice() ? "/voice" : ""),
                    "free:" + area + "/" + DiscordLayout.plain(c.name()) + (c.voice() ? "/voice" : "")));
        }
    }

    /** Die Rechte, die dem Bot bleiben, wenn alle löschbaren Rollen weg sind. */
    private Set<Permission> lasting() {
        long raw = guild.getPublicRole().getPermissionsRaw();
        for (Role role : guild.getSelfMember().getUnsortedRoles()) {
            raw |= role.isManaged() ? role.getPermissionsRaw() : 0;
        }
        Set<Permission> rights = Permission.getPermissions(raw);
        return rights.contains(Permission.ADMINISTRATOR) ? EnumSet.allOf(Permission.class) : rights;
    }

    /** Prüft erst alles, damit der Server nicht halb gelöscht stehen bleibt. */
    private void clear() {
        if (guild.getFeatures().contains("COMMUNITY")) {
            throw new IllegalStateException("Es wurde nichts gelöscht. Auf Community-Servern schützt Discord einzelne Kanäle. Schalte in "
                    + "den Servereinstellungen die Community-Funktion ab und starte noch einmal.");
        }
        Set<Permission> lasting = lasting();
        if (!lasting.containsAll(NEEDED)) {
            throw new IllegalStateException("Es wurde nichts gelöscht. Der Bot hat einen Teil seiner Rechte aus Rollen, die er dabei löscht. "
                    + "Lade ihn über den Einladungslink noch einmal ein und starte dann neu.");
        }
        List<GuildChannel> channels = guild.getChannels().stream().sorted(Comparator.comparing(c -> c instanceof Category)).toList();
        List<String> closed = channels.stream().filter(c -> !guild.getSelfMember().hasPermission(c, Permission.VIEW_CHANNEL,
                Permission.MANAGE_CHANNEL, Permission.VOICE_CONNECT)).map(GuildChannel::getName).toList();
        if (!closed.isEmpty()) {
            throw new IllegalStateException("Es wurde nichts gelöscht. Der Bot kommt an diese Kanäle nicht heran: " + names(closed)
                    + ". Gib der Rolle des Bots in Discord vorübergehend das Recht „Administrator“ und starte noch einmal.");
        }
        // Rollen anderer Bots und die Booster-Rolle verwaltet Discord selbst.
        List<Role> roles = guild.getRoles().stream().filter(r -> !r.isPublicRole() && !r.isManaged()).toList();
        List<String> above = roles.stream().filter(r -> !guild.getSelfMember().canInteract(r)).map(Role::getName).toList();
        if (!above.isEmpty()) {
            throw new IllegalStateException("Es wurde nichts gelöscht. Diese Rollen stehen über der des Bots: " + names(above)
                    + ". Ziehe die Rolle des Bots in den Servereinstellungen unter „Rollen“ ganz nach oben und starte noch einmal.");
        }
        Set<Long> deleted = new HashSet<>();
        try {
            log.accept("Lösche " + channels.size() + " Kanäle und Bereiche");
            channels.forEach(c -> delete(c.delete(), c, deleted));
            // Was währenddessen noch entstanden ist, zum Beispiel ein Ticket.
            guild.getChannels().stream().filter(c -> !deleted.contains(c.getIdLong())).toList()
                    .forEach(c -> delete(c.delete(), c, deleted));
            log.accept("Lösche " + roles.size() + " Rollen");
            roles.forEach(r -> delete(r.delete(), r, deleted));
            // Die Bibliothek kennt Gelöschtes noch kurz, deshalb zählen die vorher bestimmten Rechte.
            Set<Permission> everyone = EnumSet.copyOf(EVERYONE);
            everyone.retainAll(lasting);
            guild.getPublicRole().getManager().setPermissions(everyone).complete();
        } catch (ErrorResponseException e) {
            throw new IllegalStateException("Discord hat abgebrochen: " + e.getMeaning() + ". Gelöscht sind bisher " + deleted.size()
                    + " Kanäle und Rollen, starte einfach noch einmal."
                    + (guild.getRequiredMFALevel() == Guild.MFALevel.TWO_FACTOR_AUTH ? " Der Server verlangt für die Moderation die "
                    + "Zwei-Faktor-Anmeldung, sie muss am Discord-Konto eingeschaltet sein, dem der Bot gehört." : ""));
        }
        settings.forget(guild.getIdLong());
        log.accept("Der Server ist leer, jetzt beginnt der Aufbau");
    }

    private static String names(List<String> names) {
        return String.join(", ", names.subList(0, Math.min(10, names.size()))) + (names.size() > 10 ? " und weitere" : "");
    }

    private void delete(AuditableRestAction<Void> action, ISnowflake what, Set<Long> deleted) {
        try {
            action.reason("Server neu aufgebaut").complete();
        } catch (ErrorResponseException e) {
            // Schon weg, zum Beispiel weil jemand gleichzeitig aufräumt.
            if (e.getErrorResponse() != ErrorResponse.UNKNOWN_CHANNEL && e.getErrorResponse() != ErrorResponse.UNKNOWN_ROLE) {
                throw e;
            }
        }
        deleted.add(what.getIdLong());
        settings.gone(guild.getIdLong(), what.getIdLong());
    }

    /** Wem der Server gehört, der bekommt nach dem Leeren gleich wieder die Leitung. */
    private void crown() {
        if (!reset) {
            return;
        }
        try {
            guild.addRoleToMember(UserSnowflake.fromId(guild.getOwnerIdLong()), staff.get(0)).complete();
            log.accept("Wem der Server gehört, hat jetzt die Rolle " + staff.get(0).getName());
        } catch (RuntimeException e) {
            log.accept("Gib dir in Discord selbst die Rolle " + staff.get(0).getName());
        }
    }

    private EmbedBuilder embed(String text) {
        return DiscordEmbeds.text(guild.getJDA().getSelfUser(), options.rgb(), text);
    }

    private static Button link(String emoji, String label, GuildChannel channel) {
        return Button.link("https://discord.com/channels/" + channel.getGuild().getId() + "/" + channel.getId(), label)
                .withEmoji(Emoji.fromUnicode(emoji));
    }

    private Role role(String key, String name, int color, Collection<Permission> permissions) {
        OptionalLong known = settings.object(guild.getIdLong(), key);
        Role role = known.isPresent() ? guild.getRoleById(known.getAsLong()) : null;
        // Nach dem Leeren kennt die Bibliothek Gelöschtes noch kurz, deshalb übernimmt der Bot dann nichts.
        if (role == null && !reset) {
            List<Role> same = guild.getRolesByName(name, true);
            if (permissions.isEmpty()) {
                role = same.stream().filter(r -> !r.isManaged() && guild.getSelfMember().canInteract(r) && harmless(r, settings))
                        .findFirst().orElse(null);
            } else if (!same.isEmpty()) {
                // Wer sie hat, sähe sonst ungefragt alle Tickets.
                log.accept("Eine Rolle „" + name + "“ gab es schon, sie bleibt unberührt. Tickets sieht nur die neue");
            }
        }
        if (role == null) {
            role = guild.createRole().setName(name).setColor(color).setHoisted(!permissions.isEmpty())
                    .setPermissions(permissions).complete();
            log.accept("Rolle " + name + " angelegt");
        }
        settings.remember(guild.getIdLong(), key, role.getIdLong());
        return role;
    }

    /** Ohne Rechte auf dem Server und in Kanälen, also gefahrlos für jeden. */
    static boolean harmless(Role role, DiscordSettings settings) {
        Guild guild = role.getGuild();
        return role.getPermissionsRaw() == 0
                && STAFF.stream().noneMatch(s -> settings.object(guild.getIdLong(), s.key).orElse(0) == role.getIdLong())
                && guild.getChannels().stream().filter(IPermissionContainer.class::isInstance)
                        .map(c -> ((IPermissionContainer) c).getPermissionOverride(role))
                        .noneMatch(o -> o != null && o.getAllowedRaw() != 0);
    }

    /** Zieht die Rechte vorhandener Kanäle nach, zum Beispiel wenn ein Bereich nachträglich nur dem Team gehören soll. */
    private void protect(IPermissionContainer channel, String name, Access access) {
        PermissionOverride everyone = channel.getPermissionOverride(guild.getPublicRole());
        Set<Permission> denied = everyone == null ? Set.of() : everyone.getDenied();
        if (access == Access.OPEN) {
            if (denied.contains(Permission.VIEW_CHANNEL)) {
                log.accept(name + " bleibt nur für das Team sichtbar. Freigeben kannst du es in Discord");
            }
            return;
        }
        Set<Permission> wanted = access == Access.TEAM ? SEE : WRITE;
        if (denied.containsAll(wanted)) {
            return;
        }
        channel.upsertPermissionOverride(guild.getSelfMember()).grant(allowed()).complete();
        staff.forEach(role -> channel.upsertPermissionOverride(role).grant(allowed()).complete());
        channel.upsertPermissionOverride(guild.getPublicRole()).deny(wanted).complete();
        log.accept(name + (access == Access.TEAM ? " ist jetzt nur für das Team sichtbar" : " kann jetzt nur das Team beschreiben"));
    }

    private Category category(String key, String name, Access access, boolean adopt) {
        OptionalLong known = settings.object(guild.getIdLong(), key);
        Category category = known.isPresent() ? guild.getCategoryById(known.getAsLong()) : null;
        if (category == null && adopt && !reset) {
            category = guild.getCategoriesByName(name, true).stream().findFirst().orElse(null);
        }
        if (category == null) {
            category = restrict(guild.createCategory(name), access).complete();
            log.accept("Bereich " + name + " angelegt");
        } else {
            protect(category, "Bereich " + name, access);
        }
        settings.remember(guild.getIdLong(), key, category.getIdLong());
        return category;
    }

    private StandardGuildMessageChannel channel(String key, Category category, String name, String topic, Access access, boolean adopt) {
        OptionalLong known = settings.object(guild.getIdLong(), key);
        StandardGuildMessageChannel channel = known.isPresent()
                ? guild.getChannelById(StandardGuildMessageChannel.class, known.getAsLong()) : null;
        if (channel == null && adopt && !reset) {
            channel = category.getTextChannels().stream().filter(c -> same(c, name)).findFirst().orElse(null);
        }
        if (channel == null) {
            channel = restrict(guild.createTextChannel(name, category).setTopic(topic), access).complete();
            log.accept("Kanal " + name + " angelegt");
        } else {
            protect(channel, "Kanal " + name, access);
        }
        settings.remember(guild.getIdLong(), key, channel.getIdLong());
        return channel;
    }

    private void voice(String key, Category category, String name, Access access) {
        OptionalLong known = settings.object(guild.getIdLong(), key);
        VoiceChannel channel = known.isPresent() ? guild.getVoiceChannelById(known.getAsLong()) : null;
        if (channel == null && access != Access.TEAM && !reset) {
            channel = category.getVoiceChannels().stream().filter(c -> c.getName().equalsIgnoreCase(name)).findFirst().orElse(null);
        }
        if (channel == null) {
            channel = restrict(guild.createVoiceChannel(name, category), access).complete();
            log.accept("Sprachkanal " + name + " angelegt");
        } else {
            protect(channel, "Sprachkanal " + name, access);
        }
        settings.remember(guild.getIdLong(), key, channel.getIdLong());
    }

    private static boolean same(GuildChannel channel, String name) {
        return DiscordLayout.normal(DiscordLayout.plain(channel.getName())).equals(DiscordLayout.normal(DiscordLayout.plain(name)));
    }

    private <T extends GuildChannel> ChannelAction<T> restrict(ChannelAction<T> action, Access access) {
        if (access == Access.OPEN) {
            return action;
        }
        action.addPermissionOverride(guild.getPublicRole(), Set.of(), access == Access.TEAM ? SEE : WRITE);
        staff.forEach(role -> action.addPermissionOverride(role, allowed(), Set.of()));
        return action.addPermissionOverride(guild.getSelfMember(), allowed(), Set.of());
    }

    private static Set<Permission> allowed() {
        Set<Permission> allowed = EnumSet.copyOf(TALK);
        allowed.add(Permission.VOICE_CONNECT);
        return allowed;
    }

    /** Schreibt den Text oder ändert die eigene frühere Nachricht. */
    private void message(String key, StandardGuildMessageChannel channel, EmbedBuilder embed, List<Button> buttons) {
        MessageCreateData data = new MessageCreateBuilder().setEmbeds(embed.build()).setAllowedMentions(Set.of())
                .setComponents(buttons.isEmpty() ? List.of() : ActionRow.partitionOf(buttons)).build();
        OptionalLong known = settings.object(guild.getIdLong(), key);
        if (known.isPresent()) {
            try {
                channel.editMessageById(known.getAsLong(),
                        MessageEditBuilder.fromCreateData(data).setContent("").setReplace(true).build()).complete();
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
