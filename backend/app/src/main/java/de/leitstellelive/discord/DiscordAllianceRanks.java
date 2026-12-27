package de.leitstellelive.discord;

import de.leitstellelive.discord.DiscordSettings.Pick;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.ErrorResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Rollen für die Ränge innerhalb der Verbünde, mit eigener Überschrift und getrennt von denen des Teams. Heißt ein Rang in mehreren
 * Verbünden gleich, teilen sie sich die Rolle: Discord erlaubt nur 250, und jeder Verbund kann 20 Ränge haben. Rechte haben diese Rollen
 * nie. Wer welche bekommt, regelt {@link DiscordAlliances}.
 */
@Component
class DiscordAllianceRanks {

    static final String PREFIX = "allyrank:";
    static final String AREAS_HEAD = "sep:alliances";
    static final String RANKS_HEAD = "sep:allyranks";
    /** Das Zeichen davor zeigt, dass niemand vom Team dahintersteckt, wie auch immer ein Verbund seine Ränge nennt. */
    private static final String MARK = "🔰 ";
    private static final Logger LOG = LoggerFactory.getLogger(DiscordAllianceRanks.class);
    private static final int MAX = 60;
    private static final int BATCH = 5;

    private record Wanted(String key, String name, String color) {
    }

    private final JdbcClient db;
    private final DiscordSettings settings;
    private final DiscordRanks ranks;

    DiscordAllianceRanks(JdbcClient db, DiscordSettings settings, DiscordRanks ranks) {
        this.db = db;
        this.settings = settings;
        this.ranks = ranks;
    }

    /**
     * Legt fehlende Rollen an, übernimmt Farben und bringt alles unter die Überschriften.
     *
     * @return ob noch welche fehlen
     */
    boolean sync(Guild guild, int maxRoles) {
        Role below = role(guild, DiscordSetup.LEVELS_HEAD);
        if (below == null || !guild.getSelfMember().canInteract(below)) {
            return false;
        }
        List<Wanted> wanted = wanted();
        for (String head : wanted.isEmpty() ? List.<String>of() : List.of(AREAS_HEAD, RANKS_HEAD)) {
            if (ranks.known(guild, head, settings.options().role(head)) == null) {
                create(guild, head, settings.options().role(head));
            }
        }
        int changes = 0;
        int failed = 0;
        boolean more = false;
        for (Wanted rank : wanted) {
            try {
                if (role(guild, PREFIX + rank.key) == null) {
                    renamed(guild, rank, wanted);
                }
                Pick look = new Pick(MARK + rank.name, Math.max(1, Integer.parseInt(rank.color.substring(1), 16)));
                Role role = role(guild, PREFIX + rank.key);
                if (role != null && (DiscordRanks.same(role, look) || !guild.getSelfMember().canInteract(role))
                        || role == null && (guild.getRoles().size() >= maxRoles || available(guild).length >= MAX)) {
                    continue;
                }
                if (++changes > BATCH) {
                    more = true;
                    break;
                }
                if (role != null) {
                    role.getManager().setName(look.name()).setColor(look.color()).complete();
                } else if (ranks.known(guild, PREFIX + rank.key, look) == null) {
                    create(guild, PREFIX + rank.key, look);
                    // Hatte jemand die alte Rolle gelöscht, fehlt sie allen, die sie trugen.
                    db.sql("UPDATE discord_alliance_members SET checked = false WHERE rank_key = :key").param("key", rank.key).update();
                }
            } catch (RuntimeException e) {
                // Einzeln, damit ein Name, den Discord ablehnt, die übrigen nicht aufhält.
                LOG.warn("Rolle für einen Verbandsrang nicht abgeglichen: {}", e.getMessage());
                changes = Math.max(0, changes - 1);
                if (++failed > BATCH) {
                    break;
                }
            }
        }
        arrange(guild, below, wanted);
        return more;
    }

    /** Heißt ein Rang jetzt anders und braucht den alten Namen niemand mehr, behalten alle ihre Rolle und nur deren Name ändert sich. */
    private void renamed(Guild guild, Wanted rank, List<Wanted> wanted) {
        db.sql("SELECT h.rank_key FROM discord_alliance_members h JOIN discord_links l ON l.discord_id = h.discord_id "
                        + "JOIN alliance_members m ON m.user_id = l.user_id AND m.alliance_id = h.alliance_id JOIN alliance_ranks k ON k.id = m.rank_id "
                        + "WHERE lower(k.name) = :key AND h.rank_key <> ALL(:wanted) LIMIT 1").param("key", rank.key)
                .param("wanted", wanted.stream().map(Wanted::key).toArray(String[]::new)).query(String.class).optional()
                .filter(old -> role(guild, PREFIX + old) != null).ifPresent(old -> {
                    settings.forget(guild.getIdLong(), PREFIX + rank.key);
                    settings.rename(guild.getIdLong(), PREFIX + old, PREFIX + rank.key);
                    db.sql("UPDATE discord_alliance_members SET rank_key = :key WHERE rank_key = :old").param("key", rank.key).param("old", old).update();
                });
    }

    private void create(Guild guild, String key, Pick look) {
        Role role = guild.createRole().setName(look.name()).setColor(look.color()).setHoisted(false).setPermissions(Set.of()).complete();
        settings.remember(guild.getIdLong(), key, role.getIdLong());
    }

    /** Ränge, die gerade jemand mit verknüpftem Konto trägt, die häufigsten zuerst. */
    private List<Wanted> wanted() {
        return db.sql("""
                SELECT lower(k.name) AS key, min(k.name) AS name, mode() WITHIN GROUP (ORDER BY k.color) AS color
                FROM discord_links l JOIN alliance_members m ON m.user_id = l.user_id JOIN discord_alliances d ON d.alliance_id = m.alliance_id
                    JOIN alliance_ranks k ON k.id = m.rank_id LEFT JOIN discord_alliance_members h ON h.discord_id = l.discord_id
                WHERE coalesce(h.present, true) GROUP BY lower(k.name) ORDER BY count(*) DESC, lower(k.name) LIMIT :max""").param("max", MAX)
                .query((rs, i) -> new Wanted(rs.getString(1), rs.getString(2), rs.getString(3))).list();
    }

    /** Schlüssel der Ränge, deren Rolle es gibt. */
    String[] available(Guild guild) {
        return settings.objects(guild.getIdLong(), PREFIX).entrySet().stream().filter(e -> guild.getRoleById(e.getValue()) != null)
                .map(e -> e.getKey().substring(PREFIX.length())).toArray(String[]::new);
    }

    Role role(Guild guild, String key) {
        OptionalLong id = settings.object(guild.getIdLong(), key);
        return id.isPresent() ? guild.getRoleById(id.getAsLong()) : null;
    }

    /** Löscht Rollen, die niemand mehr trägt und die auch keiner mehr bekommt. */
    void cleanUp(Guild guild) {
        Set<String> used = new HashSet<>(db.sql("SELECT DISTINCT rank_key FROM discord_alliance_members WHERE present AND rank_key IS NOT NULL")
                .query(String.class).list());
        wanted().forEach(w -> used.add(w.key));
        settings.objects(guild.getIdLong(), PREFIX).forEach((key, id) -> {
            Role role = guild.getRoleById(id);
            if (used.contains(key.substring(PREFIX.length())) || role != null && !guild.getSelfMember().canInteract(role)) {
                return;
            }
            if (role != null) {
                try {
                    role.delete().reason("Rang in keinem Verbund mehr vergeben").complete();
                } catch (ErrorResponseException e) {
                    if (e.getErrorResponse() != ErrorResponse.UNKNOWN_ROLE) {
                        throw e;
                    }
                }
            }
            settings.forget(guild.getIdLong(), key);
        });
    }

    /** Verbünde und ihre Ränge stehen je unter ihrer Überschrift, zusammen vor denen der Aktivität. */
    private void arrange(Guild guild, Role below, List<Wanted> wanted) {
        Map<Long, Role> section = new LinkedHashMap<>();
        add(section, guild, role(guild, AREAS_HEAD));
        db.sql("SELECT p.discord_id FROM discord_alliance_parts p JOIN discord_alliances d USING (alliance_id) WHERE p.key = 'role' ORDER BY d.created_at, d.alliance_id")
                .query(Long.class).list().forEach(id -> add(section, guild, guild.getRoleById(id)));
        add(section, guild, role(guild, RANKS_HEAD));
        wanted.stream().map(Wanted::key).sorted().forEach(key -> add(section, guild, role(guild, PREFIX + key)));
        List<Role> now = guild.getRoles().stream().filter(r -> !r.isPublicRole()).toList();
        int start = now.indexOf(below) - section.size();
        List<Role> block = List.copyOf(section.values());
        if (block.isEmpty() || start >= 0 && now.subList(start, start + block.size()).equals(block)) {
            return;
        }
        List<Role> order = new ArrayList<>(now.stream().filter(r -> !section.containsKey(r.getIdLong())).toList());
        order.addAll(order.indexOf(below), block);
        try {
            DiscordSetup.order(guild, order);
        } catch (RuntimeException e) {
            LOG.warn("Reihenfolge der Verbandsränge auf Discord nicht geändert: {}", e.getMessage());
        }
    }

    private static void add(Map<Long, Role> section, Guild guild, Role role) {
        if (role != null && guild.getSelfMember().canInteract(role)) {
            section.put(role.getIdLong(), role);
        }
    }
}
