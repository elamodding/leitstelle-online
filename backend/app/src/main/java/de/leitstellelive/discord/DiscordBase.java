package de.leitstellelive.discord;

import de.leitstellelive.discord.DiscordSettings.Options;
import de.leitstellelive.discord.DiscordSettings.Pick;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.requests.GatewayIntent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Rollen, die jeder von selbst hat: „Nicht verknüpft“, die Überschriften und die der Aktivität. Die Überschrift des Teams bekommt nur, wer
 * auch einen Teamrang hat. Dazu die Rolle, die der Bot sich selbst gibt.
 */
@Component
class DiscordBase {

    private static final Logger LOG = LoggerFactory.getLogger(DiscordBase.class);
    /** So oft sieht der Bot alle Mitglieder durch. */
    private static final Duration ROUND = Duration.ofHours(1);
    private static final int BATCH = 5;
    private static final List<String> HEADINGS = List.of("sep:game", DiscordSetup.LEVELS_HEAD, "sep:picks", "sep:pings");

    /** @param roles Schlüssel und Nummer aller Rollen, die der Bot angelegt hat */
    private record Known(Map<String, Long> roles, Set<Long> linked, Map<Long, Integer> levels, List<Integer> steps) {
    }

    private final JdbcClient db;
    private final DiscordSettings settings;
    private final DiscordRanks ranks;
    private final Set<Long> waiting = ConcurrentHashMap.newKeySet();
    private volatile Instant next = Instant.MIN;

    DiscordBase(JdbcClient db, DiscordSettings settings, DiscordRanks ranks) {
        this.db = db;
        this.settings = settings;
        this.ranks = ranks;
    }

    /** Dieses Mitglied beim nächsten Abgleich prüfen. */
    void touch(long discordId) {
        waiting.add(discordId);
    }

    /** @return ob an den Rollen etwas zu ändern ist. Auch was der Bot selbst ändert, kommt als Ereignis hierher zurück. */
    boolean touch(Member member) {
        Guild guild = member.getGuild();
        return !changes(guild, known(guild, settings.options()), member.getIdLong(), ids(member)).isEmpty() && waiting.add(member.getIdLong());
    }

    boolean waiting() {
        return !waiting.isEmpty();
    }

    /** Beim nächsten Abgleich alle Mitglieder prüfen. */
    void restart() {
        next = Instant.MIN;
    }

    /**
     * Greift erst, wenn der Server eingerichtet ist.
     *
     * @param again läuft, sobald die Liste der Mitglieder da ist
     * @return ob noch jemand wartet
     */
    boolean sync(Guild guild, Runnable again) {
        if (role(guild, "sep:game") == null) {
            return false;
        }
        Options options = settings.options();
        create(guild, options);
        crest(guild, options);
        // Ohne diese Freigabe nennt Discord keine Mitglieder. Dann bekommt seine Rollen nur, wer etwas anklickt.
        if (Instant.now().isAfter(next) && guild.getJDA().getGatewayIntents().contains(GatewayIntent.GUILD_MEMBERS)) {
            next = Instant.now().plus(ROUND);
            load(guild, again);
        }
        Known known = known(guild, options);
        Iterator<Long> ids = waiting.iterator();
        for (int i = 0; i < BATCH && ids.hasNext(); i++) {
            long id = ids.next();
            // Vor der Anfrage, damit ein Fehler nicht ewig wiederkehrt.
            ids.remove();
            give(guild, known, id);
        }
        return !waiting.isEmpty();
    }

    private void load(Guild guild, Runnable again) {
        Map<Long, Set<Long>> found = new ConcurrentHashMap<>();
        guild.loadMembers(m -> {
            if (!m.getUser().isBot()) {
                found.put(m.getIdLong(), ids(m));
            }
        }).onSuccess(done -> {
            Known known = known(guild, settings.options());
            found.forEach((id, roles) -> {
                if (!changes(guild, known, id, roles).isEmpty()) {
                    waiting.add(id);
                }
            });
            if (!waiting.isEmpty()) {
                again.run();
            }
        }).onError(e -> LOG.warn("Mitglieder nicht geladen: {}", e.getMessage()));
    }

    private void give(Guild guild, Known known, long id) {
        Member member;
        try {
            member = guild.retrieveMemberById(id).useCache(false).complete();
        } catch (ErrorResponseException e) {
            // Wer nicht auf dem Server ist, bekommt die Rollen beim Beitritt.
            if (e.getErrorResponse() != ErrorResponse.UNKNOWN_MEMBER && e.getErrorResponse() != ErrorResponse.UNKNOWN_USER) {
                throw e;
            }
            return;
        }
        Map<Role, Boolean> changes = member.getUser().isBot() ? Map.of() : changes(guild, known, id, ids(member));
        if (!changes.isEmpty()) {
            guild.modifyMemberRoles(member, changes.keySet().stream().filter(changes::get).toList(),
                    changes.keySet().stream().filter(r -> !changes.get(r)).toList()).complete();
        }
    }

    private static Set<Long> ids(Member member) {
        return member.getUnsortedRoles().stream().map(Role::getIdLong).collect(Collectors.toSet());
    }

    /** Welche Rollen dazukommen ({@code true}) oder wegfallen. */
    private static Map<Role, Boolean> changes(Guild guild, Known known, long id, Set<Long> has) {
        Map<String, Boolean> wanted = new HashMap<>();
        HEADINGS.forEach(key -> wanted.put(key, true));
        wanted.put(DiscordSetup.UNLINKED, !known.linked.contains(id));
        wanted.put("sep:team", known.roles.entrySet().stream().anyMatch(e -> e.getKey().startsWith(DiscordRanks.TEAM) && has.contains(e.getValue())));
        wanted.put(DiscordGrants.HEAD, known.roles.entrySet().stream().anyMatch(e -> e.getKey().startsWith(DiscordGrants.PREFIX) && has.contains(e.getValue())));
        boolean allied = known.roles.entrySet().stream().anyMatch(e -> e.getKey().startsWith(DiscordAllianceRanks.PREFIX) && has.contains(e.getValue()));
        wanted.put(DiscordAllianceRanks.AREAS_HEAD, allied);
        wanted.put(DiscordAllianceRanks.RANKS_HEAD, allied);
        int level = known.levels.getOrDefault(id, 0);
        int reached = known.steps.stream().filter(s -> s <= level).max(Comparator.naturalOrder()).orElse(0);
        known.roles.keySet().stream().filter(k -> k.startsWith(DiscordLife.LEVEL_ROLE))
                .forEach(k -> wanted.put(k, k.equals(DiscordLife.LEVEL_ROLE + reached)));
        Map<Role, Boolean> result = new HashMap<>();
        wanted.forEach((key, on) -> {
            Long roleId = known.roles.get(key);
            Role role = roleId == null || has.contains(roleId) == on ? null : guild.getRoleById(roleId);
            if (role != null && guild.getSelfMember().canInteract(role)) {
                result.put(role, on);
            }
        });
        return result;
    }

    private Known known(Guild guild, Options options) {
        Map<Long, Integer> levels = new HashMap<>();
        db.sql("SELECT discord_id, level FROM discord_members WHERE level > 0").query(rs -> {
            levels.put(rs.getLong(1), rs.getInt(2));
        });
        return new Known(settings.objects(guild.getIdLong(), ""), new HashSet<>(db.sql("SELECT discord_id FROM discord_links").query(Long.class).list()),
                options.life().levels().on() ? levels : Map.of(), options.life().levels().rewards().stream().map(DiscordLife.Reward::level).toList());
    }

    /** Rollen für Stufen, die höchste zuerst. */
    static Map<String, Pick> steps(Options options) {
        Map<String, Pick> result = new java.util.LinkedHashMap<>();
        options.life().levels().rewards().stream().sorted(Comparator.comparingInt(DiscordLife.Reward::level).reversed())
                .forEach(r -> result.put(r.key(), r.look()));
        return result;
    }

    /** Legt an, was seit der letzten Einrichtung dazugekommen ist. */
    private void create(Guild guild, Options options) {
        Map<String, Pick> wanted = new java.util.LinkedHashMap<>();
        wanted.put(DiscordSetup.UNLINKED, options.role(DiscordSetup.UNLINKED));
        wanted.put(DiscordSetup.LEVELS_HEAD, options.role(DiscordSetup.LEVELS_HEAD));
        Map<String, Pick> steps = steps(options);
        if (options.life().levels().on()) {
            wanted.putAll(steps);
            cleanUp(guild, steps);
        }
        List<Role> fresh = new ArrayList<>();
        wanted.forEach((key, look) -> {
            Role role = ranks.known(guild, key, look);
            if (role == null) {
                role = guild.createRole().setName(look.name()).setColor(look.color()).setHoisted(false).setPermissions(Set.of()).complete();
                settings.remember(guild.getIdLong(), key, role.getIdLong());
                fresh.add(role);
            } else if (steps.containsKey(key) && !DiscordRanks.same(role, look) && guild.getSelfMember().canInteract(role)) {
                role.getManager().setName(look.name()).setColor(look.color()).complete();
            }
        });
        Role linked = role(guild, DiscordSetup.LINKED);
        if (!fresh.isEmpty() && linked != null) {
            // Auch die schon vorhandenen, damit eine neue Stufe zwischen den anderen steht.
            move(guild, wanted.keySet().stream().map(key -> role(guild, key)).filter(r -> r != null && guild.getSelfMember().canInteract(r)).toList(), linked);
            restart();
        }
    }

    private void cleanUp(Guild guild, Map<String, Pick> steps) {
        settings.objects(guild.getIdLong(), DiscordLife.LEVEL_ROLE).forEach((key, id) -> {
            Role role = guild.getRoleById(id);
            if (!steps.containsKey(key) && (role == null || guild.getSelfMember().canInteract(role))) {
                if (role != null) {
                    role.delete().reason("Stufe gestrichen").complete();
                }
                settings.forget(guild.getIdLong(), key);
            }
        });
    }

    /** Die eigene Rolle mit allen Rechten. Vergeben kann der Bot nur, was er selbst schon darf, und nur unter seiner höchsten Rolle. */
    private void crest(Guild guild, Options options) {
        Member self = guild.getSelfMember();
        if (!self.hasPermission(Permission.ADMINISTRATOR)) {
            return;
        }
        Pick look = options.role(DiscordSetup.BOT);
        Role role = role(guild, DiscordSetup.BOT);
        if (role == null) {
            // Nach einem Hard-Reset hat er sie noch, weiß aber nichts mehr davon.
            role = self.getUnsortedRoles().stream().filter(r -> !r.isManaged() && r.getName().equals(look.name())).findFirst().orElse(null);
            if (role == null) {
                role = guild.createRole().setName(look.name()).setColor(look.color()).setHoisted(true)
                        .setPermissions(Permission.ADMINISTRATOR).complete();
                move(guild, List.of(role), null);
            }
            settings.remember(guild.getIdLong(), DiscordSetup.BOT, role.getIdLong());
        }
        if (!self.getUnsortedRoles().contains(role) && self.canInteract(role)) {
            guild.addRoleToMember(self, role).complete();
        }
    }

    /** @param above {@code null} für ganz oben, so weit der Bot kommt */
    private static void move(Guild guild, Collection<Role> roles, Role above) {
        Set<Long> moving = roles.stream().map(Role::getIdLong).collect(Collectors.toSet());
        List<Role> order = new ArrayList<>(guild.getRoles().stream().filter(r -> !r.isPublicRole() && !moving.contains(r.getIdLong())).toList());
        int index = above == null ? (int) order.stream().filter(r -> !guild.getSelfMember().canInteract(r)).count() : order.indexOf(above) + 1;
        order.addAll(index, roles);
        try {
            DiscordSetup.order(guild, order);
        } catch (RuntimeException e) {
            LOG.warn("Reihenfolge der Rollen auf Discord nicht geändert: {}", e.getMessage());
        }
    }

    private Role role(Guild guild, String key) {
        OptionalLong id = settings.object(guild.getIdLong(), key);
        return id.isPresent() ? guild.getRoleById(id.getAsLong()) : null;
    }
}
