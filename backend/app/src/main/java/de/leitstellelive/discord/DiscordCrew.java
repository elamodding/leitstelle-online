package de.leitstellelive.discord;

import de.leitstellelive.core.GameSettings;
import de.leitstellelive.users.Role.Area;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.Set;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.PermissionOverride;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.attribute.ICategorizableChannel;
import net.dv8tion.jda.api.entities.channel.attribute.IPermissionContainer;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.middleman.AudioChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.exceptions.InsufficientPermissionException;
import net.dv8tion.jda.api.managers.channel.attribute.IPermissionContainerManager;
import net.dv8tion.jda.api.requests.ErrorResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Welche Teamränge auf Discord Rechte haben. Jeder gehört zu höchstens einer Gruppe, deren Rechte im Admin-Bereich stehen: die Leitung, die
 * Moderation oder der Support. Eigene Rollen haben die Gruppen nicht, alles hängt an den Rollen der Teamränge.
 */
@Component
class DiscordCrew {

    private static final Logger LOG = LoggerFactory.getLogger(DiscordCrew.class);
    static final String ACCESS = "discord.staffAccess";
    static final String LEAD = "lead";
    static final String MOD = "mod";
    static final String SUPPORT = "support";
    /** Alle übrigen Teamränge: Sie sehen die Räume des Teams, haben aber keine weiteren Rechte. */
    static final String TEAM = "team";
    static final List<String> GROUPS = List.of(LEAD, MOD, SUPPORT);
    /** Merkt sich, welche Rolle die Rechte einer Gruppe schon hat: {@code crew:mod:MODERATOR}. */
    private static final String DONE = "crew:";
    /** Eigene Rollen der Gruppen bis Version 0.144. */
    private static final String OLD = "staff:";

    private final JdbcClient db;
    private final DiscordSettings settings;
    private final GameSettings game;

    DiscordCrew(JdbcClient db, DiscordSettings settings, GameSettings game) {
        this.db = db;
        this.settings = settings;
        this.game = game;
    }

    /** Alle Teamränge und ihre Gruppe, die höchsten zuerst. Zum Support gehört, wer im Spiel Tickets lesen darf. */
    Map<de.leitstellelive.users.Role, String> groups() {
        Set<String> readers = game.getBoolean(ACCESS)
                ? new HashSet<>(db.sql("SELECT role FROM role_permissions WHERE permission = 'TICKETS'").query(String.class).list()) : Set.of();
        Map<de.leitstellelive.users.Role, String> result = new LinkedHashMap<>();
        List<de.leitstellelive.users.Role> all = new ArrayList<>(List.of(de.leitstellelive.users.Role.values()));
        Collections.reverse(all);
        for (de.leitstellelive.users.Role role : all) {
            if (role.area() == Area.MANAGEMENT) {
                result.put(role, LEAD);
            } else if (role.area() == Area.MODERATION && role != de.leitstellelive.users.Role.TRIAL_MODERATOR) {
                result.put(role, MOD);
            } else if (role.isStaff()) {
                result.put(role, readers.contains(role.name()) ? SUPPORT : TEAM);
            }
        }
        return result;
    }

    /** @return {@code null}, wenn der Rang keine Rechte hat */
    String group(String rankKey) {
        return groups().entrySet().stream().filter(e -> (DiscordRanks.TEAM + e.getKey().name()).equals(rankKey)).map(Map.Entry::getValue).findFirst().orElse(null);
    }

    /** Die Rollen, die Tickets bearbeiten, die höchsten zuerst. */
    List<Role> roles(Guild guild) {
        return roles(guild, GROUPS);
    }

    List<Role> roles(Guild guild, Collection<String> groups) {
        Map<String, Long> known = settings.objects(guild.getIdLong(), DiscordRanks.TEAM);
        return groups().entrySet().stream().filter(e -> groups.contains(e.getValue())).map(e -> known.get(DiscordRanks.TEAM + e.getKey().name()))
                .filter(Objects::nonNull).map(guild::getRoleById).filter(Objects::nonNull).toList();
    }

    /** Die Rollen, die den Bereich „Protokolle“ sehen: alle mit Tickets und dazu die ganze Moderation, auch Test-Moderatoren. */
    List<Role> readers(Guild guild) {
        Set<Role> readers = new LinkedHashSet<>(roles(guild));
        readers.addAll(moderators(guild));
        return List.copyOf(readers);
    }

    /** Ob dieser Rang den Bereich „Protokolle“ sieht. */
    boolean reads(String rankKey) {
        return GROUPS.contains(group(rankKey)) || moderates(rankKey);
    }

    private List<Role> moderators(Guild guild) {
        return settings.objects(guild.getIdLong(), DiscordRanks.TEAM).entrySet().stream().filter(e -> moderates(e.getKey()))
                .map(e -> guild.getRoleById(e.getValue())).filter(Objects::nonNull).toList();
    }

    private static boolean moderates(String rankKey) {
        return Arrays.stream(de.leitstellelive.users.Role.values()).filter(r -> r.area() == Area.MODERATION)
                .anyMatch(r -> (DiscordRanks.TEAM + r.name()).equals(rankKey));
    }

    /** Die Rollen aller Teamränge, die höchsten zuerst. */
    List<Role> team(Guild guild) {
        return roles(guild, groups().values());
    }

    /** Gehört zum Team, mit welchem Rang auch immer. */
    boolean member(Member member) {
        return member != null && (member.hasPermission(Permission.MANAGE_CHANNEL) || team(member.getGuild()).stream().anyMatch(member.getUnsortedRoles()::contains));
    }

    /** Darf Tickets bearbeiten. */
    boolean contains(Member member) {
        return roles(member.getGuild()).stream().anyMatch(member.getUnsortedRoles()::contains);
    }

    /** Erwähnt alle Rollen einer Gruppe, leer ohne passende Rolle. */
    String mention(Guild guild, String group) {
        return String.join(" ", roles(guild, List.of(group)).stream().map(Role::getAsMention).toList());
    }

    /**
     * Gibt neu hinzugekommenen Rängen die Rechte ihrer Gruppe und nimmt sie denen, die nicht mehr dazugehören. Die alten Rollen „Leitung“,
     * „Moderation“ und „Support“ geben dabei ihre Rechte weiter und verschwinden. Was jemand danach in Discord selbst ändert, bleibt.
     */
    void sync(Guild guild) {
        hand(guild);
        open(guild);
    }

    /** Fehlt einem Teamrang der Zugang zu den Räumen des Teams, bekommt er ihn. Eine ausdrückliche Einstellung in Discord bleibt. */
    private void open(Guild guild) {
        Map<String, Long> known = settings.objects(guild.getIdLong(), "");
        let(guild, known, rooms(), team(guild));
        List<Role> desk = roles(guild);
        let(guild, known, List.of(DiscordSetup.TICKETS), desk);
        let(guild, known, DiscordSetup.LOGS, readers(guild));
        // Auch in Kanälen, die jemand selbst bei den Protokollen angelegt hat.
        Category logs = known.containsKey(DiscordSetup.LOG_AREA) ? guild.getCategoryById(known.get(DiscordSetup.LOG_AREA)) : null;
        if (logs != null) {
            List<Role> moderators = moderators(guild);
            logs.getChannels().forEach(channel -> let(guild, (IPermissionContainer) channel, moderators));
        }
        // Auch in den offenen Tickets, falls jemand die alten Rollen selbst gelöscht hat.
        Category tickets = known.containsKey(DiscordSetup.TICKETS) ? guild.getCategoryById(known.get(DiscordSetup.TICKETS)) : null;
        if (tickets != null) {
            tickets.getChannels().forEach(channel -> let(guild, (IPermissionContainer) channel, desk));
        }
    }

    /** Schlüssel aller Bereiche und Kanäle, in die jeder Teamrang kommt. */
    private Set<String> rooms() {
        Set<String> rooms = new HashSet<>(List.of(DiscordStaffRoom.AREA));
        DiscordStaffRoom.PLACES.forEach(p -> rooms.add(p.key()));
        for (DiscordLayout.Section section : DiscordLayout.parse(settings.options().layout()).sections()) {
            String area = DiscordLayout.plain(section.name());
            if (section.access() == DiscordLayout.Access.TEAM) {
                rooms.add("section:" + area);
            }
            section.channels().stream().filter(c -> c.access() == DiscordLayout.Access.TEAM).forEach(c -> rooms.add(DiscordSetup.key(area, c)));
        }
        return rooms;
    }

    private void let(Guild guild, Map<String, Long> known, Collection<String> keys, List<Role> roles) {
        for (String key : keys) {
            if (known.containsKey(key) && guild.getGuildChannelById(known.get(key)) instanceof IPermissionContainer channel) {
                let(guild, channel, roles);
            }
        }
    }

    private void let(Guild guild, IPermissionContainer channel, List<Role> roles) {
        List<Role> missing = roles.stream().filter(r -> channel.getPermissionOverride(r) == null).toList();
        if (missing.isEmpty() || !editable(guild, channel)) {
            return;
        }
        attempt(channel, () -> {
            IPermissionContainerManager<?, ?> manager = channel.getManager();
            for (Role role : missing) {
                manager = manager.putRolePermissionOverride(role.getIdLong(), DiscordSetup.allowed(), Set.of());
            }
            manager.complete();
        });
    }

    /** Ohne „Administrator“ vergibt der Bot nur Rechte, die er in dem Kanal selbst hat. Ein Kanal, in dem das nicht reicht, hält die anderen nicht auf. */
    private static boolean attempt(IPermissionContainer channel, Runnable change) {
        try {
            change.run();
            return true;
        } catch (InsufficientPermissionException e) {
            LOG.warn("Rechte im Discord-Kanal {} nicht geändert, dem Bot fehlt dort {}", channel.getName(), e.getPermission().getName());
            return false;
        }
    }

    private static boolean editable(Guild guild, IPermissionContainer channel) {
        boolean can = guild.getSelfMember().hasPermission(channel, Permission.VIEW_CHANNEL, Permission.MANAGE_CHANNEL, Permission.MANAGE_PERMISSIONS)
                && (!(channel instanceof AudioChannel) || guild.getSelfMember().hasPermission(channel, Permission.VOICE_CONNECT));
        if (!can) {
            LOG.warn("Rechte im Discord-Kanal {} nicht geändert, dort fehlen dem Bot die Rechte", channel.getName());
        }
        return can;
    }

    private void hand(Guild guild) {
        long id = guild.getIdLong();
        Map<String, Long> done = settings.objects(id, DONE);
        Map<String, Role> wanted = new LinkedHashMap<>();
        // Ränge, deren Rolle über der des Bots steht. An ihnen kann er nichts ändern, also bleibt auch sein Merker, bis er es wieder kann.
        Set<String> beyond = new HashSet<>();
        groups().forEach((rank, group) -> {
            OptionalLong role = settings.object(id, DiscordRanks.TEAM + rank.name());
            Role found = GROUPS.contains(group) && role.isPresent() ? guild.getRoleById(role.getAsLong()) : null;
            if (found != null && guild.getSelfMember().canInteract(found)) {
                wanted.put(DONE + group + ":" + rank.name(), found);
            } else if (found != null) {
                beyond.add(group);
            }
        });
        wanted.keySet().forEach(key -> beyond.remove(part(key)));
        Map<String, Role> added = new LinkedHashMap<>(wanted);
        added.entrySet().removeIf(e -> Objects.equals(done.get(e.getKey()), e.getValue().getIdLong()));
        Map<String, Role> old = new HashMap<>();
        settings.objects(id, OLD).forEach((key, role) -> {
            if (guild.getRoleById(role) != null) {
                old.put(key.substring(OLD.length()), guild.getRoleById(role));
            } else {
                settings.forget(id, key);
            }
        });
        Set<String> gone = new HashSet<>(done.keySet());
        gone.removeAll(wanted.keySet());
        gone.removeIf(key -> guild.getRoleById(done.get(key)) != null && !guild.getSelfMember().canInteract(guild.getRoleById(done.get(key))));
        // Ohne neue Träger bliebe niemandem ein Recht, also erst löschen, wenn es die Ränge gibt.
        if (wanted.isEmpty() || added.isEmpty() && gone.isEmpty() && old.values().stream().noneMatch(guild.getSelfMember()::canInteract)) {
            return;
        }
        Set<Long> keep = new HashSet<>();
        wanted.values().forEach(r -> keep.add(r.getIdLong()));
        List<Role> leaving = gone.stream().map(key -> guild.getRoleById(done.get(key))).filter(r -> r != null && !keep.contains(r.getIdLong())).toList();
        added.forEach((key, role) -> allow(guild, role, old.get(part(key)), part(key)));
        for (Role role : leaving) {
            if (role.getPermissionsRaw() != 0) {
                role.getManager().setPermissions(Set.of()).complete();
            }
        }
        // Solange eine alte Rolle da ist, holt jeder Abgleich nach, was in einem gesperrten Kanal noch fehlt.
        Map<String, Role> heirs = old.isEmpty() ? added : wanted;
        // In den Räumen des Teams bleibt auch, wer keine Tickets mehr bearbeitet, solange er noch einen Teamrang hat.
        Set<Long> rooms = new HashSet<>();
        Map<String, Long> known = settings.objects(id, "");
        rooms().stream().map(known::get).filter(Objects::nonNull).forEach(rooms::add);
        List<Role> outside = leaving.stream().filter(r -> !team(guild).contains(r)).toList();
        // Test-Moderatoren behalten die Protokolle, auch wenn sie keine Tickets mehr bearbeiten.
        List<Role> strangers = leaving.stream().filter(r -> !readers(guild).contains(r)).toList();
        Long area = known.get(DiscordSetup.LOG_AREA);
        Set<Long> logs = new HashSet<>();
        DiscordSetup.LOGS.stream().map(known::get).filter(Objects::nonNull).forEach(logs::add);
        boolean complete = true;
        for (GuildChannel channel : guild.getChannels()) {
            boolean log = logs.contains(channel.getIdLong()) || area != null && channel instanceof ICategorizableChannel c && c.getParentCategoryIdLong() == area;
            List<Role> out = rooms.contains(channel.getIdLong()) ? outside : log ? strangers : leaving;
            complete &= !(channel instanceof IPermissionContainer container) || move(guild, container, heirs, out, old, done);
        }
        added.forEach((key, role) -> settings.remember(id, key, role.getIdLong()));
        if (!complete) {
            // Ein Kanal ist für den Bot gesperrt. Die alten Rollen bleiben, sonst wäre das Team dort ausgesperrt, und der nächste Abgleich versucht es neu.
            return;
        }
        gone.forEach(key -> settings.forget(id, key));
        old.forEach((group, role) -> {
            if (!beyond.contains(group)) {
                retire(guild, group, role);
            }
        });
    }

    /** Die Gruppe aus einem Schlüssel wie {@code crew:mod:MODERATOR}. */
    private static String part(String key) {
        return key.split(":")[1];
    }

    private void allow(Guild guild, Role role, Role before, String group) {
        Set<Permission> rights = before != null ? DiscordRights.permissions() : DiscordRights.of(settings.options().rights().getOrDefault(group, List.of()));
        if (before != null) {
            // „Administrator“ und andere Rechte über den Server gehen nicht von einer alten Rolle auf gleich mehrere Ränge über.
            rights.retainAll(before.getPermissions());
        }
        // Mehr, als er selbst darf, kann der Bot nicht vergeben.
        rights.retainAll(guild.getSelfMember().getPermissions());
        if (!role.getPermissions().equals(rights)) {
            role.getManager().setPermissions(rights).complete();
        }
    }

    /**
     * Ein Kanal behandelt die neuen Ränge wie bisher die Rolle ihrer Gruppe. Wer geht, verliert den Zugang, eine Sperre von Hand bleibt.
     *
     * @return {@code false}, wenn der Kanal eine Änderung bräuchte, der Bot sie aber nicht vornehmen darf
     */
    private boolean move(Guild guild, IPermissionContainer channel, Map<String, Role> added, List<Role> leaving, Map<String, Role> old, Map<String, Long> done) {
        Map<Role, PermissionOverride> copies = new LinkedHashMap<>();
        added.forEach((key, role) -> {
            PermissionOverride model = model(guild, channel, part(key), old, done);
            if (model != null && channel.getPermissionOverride(role) == null) {
                copies.put(role, model);
            }
        });
        List<Role> closed = leaving.stream().filter(r -> channel.getPermissionOverride(r) != null && channel.getPermissionOverride(r).getAllowedRaw() != 0).toList();
        if (copies.isEmpty() && closed.isEmpty()) {
            return true;
        }
        if (!editable(guild, channel)) {
            return false;
        }
        return attempt(channel, () -> {
            IPermissionContainerManager<?, ?> manager = channel.getManager();
            for (Map.Entry<Role, PermissionOverride> e : copies.entrySet()) {
                manager = manager.putRolePermissionOverride(e.getKey().getIdLong(), e.getValue().getAllowed(), e.getValue().getDenied());
            }
            for (Role role : closed) {
                manager = manager.removePermissionOverride(role.getIdLong());
            }
            manager.complete();
        });
    }

    /**
     * Woran sich ein neuer Rang orientiert. Gibt es in seiner Gruppe noch keinen, gilt der Support, der am wenigsten darf. Was nur für einen
     * einzelnen Rang eingestellt ist, geht nicht auf andere über.
     */
    private static PermissionOverride model(Guild guild, IPermissionContainer channel, String group, Map<String, Role> old, Map<String, Long> done) {
        Role before = old.getOrDefault(group, old.get(SUPPORT));
        if (before != null) {
            return channel.getPermissionOverride(before);
        }
        for (String from : List.of(group, SUPPORT)) {
            List<Role> roles = done.entrySet().stream().filter(e -> part(e.getKey()).equals(from)).map(e -> guild.getRoleById(e.getValue()))
                    .filter(Objects::nonNull).toList();
            if (!roles.isEmpty()) {
                PermissionOverride first = channel.getPermissionOverride(roles.get(0));
                return first != null && roles.stream().map(channel::getPermissionOverride).allMatch(o -> o != null
                        && o.getAllowedRaw() == first.getAllowedRaw() && o.getDeniedRaw() == first.getDeniedRaw()) ? first : null;
            }
        }
        return null;
    }

    private void retire(Guild guild, String group, Role role) {
        if (!guild.getSelfMember().canInteract(role)) {
            LOG.warn("Die Discord-Rolle {} steht über der des Bots und bleibt deshalb", role.getName());
            return;
        }
        try {
            role.delete().reason("Die Rechte haben jetzt die Teamränge").complete();
        } catch (ErrorResponseException e) {
            if (e.getErrorResponse() != ErrorResponse.UNKNOWN_ROLE) {
                throw e;
            }
        }
        settings.forget(guild.getIdLong(), OLD + group);
    }
}
