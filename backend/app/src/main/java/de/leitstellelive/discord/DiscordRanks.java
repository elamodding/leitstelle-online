package de.leitstellelive.discord;

import java.util.Collection;
import de.leitstellelive.discord.DiscordSettings.Pick;
import de.leitstellelive.ranks.RankService;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.Set;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.ErrorResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Rollen für die Ränge der Spieler und des Teams. Namen und Farben kommen aus dem Spiel. Rechte haben nur Teamränge, welche das
 * sind, regelt {@link DiscordCrew}.
 */
@Component
class DiscordRanks {

    private static final Logger log = LoggerFactory.getLogger(DiscordRanks.class);
    static final String TEAM = "team:";
    static final String PLAYER = "rank:";
    /** Rollen der drei Stufen bis Version 0.25. */
    private static final String OLD = "level:";
    /** Höchstens so viele Änderungen je Abgleich, Discord begrenzt das Anlegen. */
    private static final int BATCH = 10;

    private final JdbcClient db;
    private final DiscordSettings settings;
    private final DiscordCrew crew;
    private final RankService ranks;
    /** Neue Rollen stehen noch unten und sind noch nicht verteilt. */
    private boolean unsorted;
    /** Neue Rollen für einzelne Rechte stehen noch unten. Der Bot verteilt sie nicht. */
    private boolean loose;

    DiscordRanks(JdbcClient db, DiscordSettings settings, DiscordCrew crew, RankService ranks) {
        this.db = db;
        this.settings = settings;
        this.crew = crew;
        this.ranks = ranks;
    }

    /** Teamränge, die höchsten zuerst. */
    Map<String, Pick> team() {
        Map<String, Pick> result = new LinkedHashMap<>();
        List<RankService.StaffRank> all = new ArrayList<>(ranks.staff());
        Collections.reverse(all);
        all.forEach(r -> result.put(TEAM + r.role().name(), new Pick(r.role().area().icon() + " " + r.name(), rgb(r.color()))));
        return result;
    }

    /** Ränge der Spieler, die höchsten zuerst. */
    Map<String, Pick> players() {
        Map<String, Pick> result = new LinkedHashMap<>();
        List<RankService.Rank> all = new ArrayList<>(ranks.all().stream().filter(RankService.Rank::discord).toList());
        Collections.reverse(all);
        all.forEach(r -> result.put(PLAYER + r.id(), new Pick(r.icon() + " " + r.name(), rgb(r.color()))));
        return result;
    }

    String name(long rankId) {
        return ranks.all().stream().filter(r -> r.id() == rankId).map(r -> r.icon() + " " + r.name()).findFirst().orElse("–");
    }

    private static int rgb(String color) {
        // Schwarz heißt bei Discord „keine Farbe“, deshalb ein Hauch daneben.
        return Math.max(1, Integer.parseInt(color.substring(1), 16));
    }

    /** Die Einrichtung hat Rollen angelegt, die noch niemand hat. */
    void added() {
        unsorted = true;
    }

    static boolean isRank(String key) {
        return key.startsWith(TEAM) || key.startsWith(PLAYER);
    }

    /**
     * Legt fehlende Rollen an, übernimmt geänderte Namen und Farben und löscht die Rollen gestrichener Ränge. Greift erst, wenn der
     * Server eingerichtet ist.
     *
     * @return ob alles auf dem neuen Stand ist
     */
    boolean sync(Guild guild) {
        long id = guild.getIdLong();
        Role section = role(guild, "sep:game");
        if (section == null || !guild.getSelfMember().canInteract(section)) {
            return true;
        }
        int changes = 0;
        try {
            changes = grants(guild);
        } catch (RuntimeException e) {
            // Die Ränge warten nicht darauf.
            log.warn("Rollen für einzelne Rechte auf Discord nicht angelegt: {}", e.getMessage());
        }
        if (changes > BATCH) {
            return false;
        }
        Map<String, Pick> wanted = team();
        wanted.putAll(players());
        for (Map.Entry<String, Pick> e : wanted.entrySet()) {
            Role role = known(guild, e.getKey(), e.getValue());
            Pick look = e.getValue();
            if (role != null && (same(role, look) || !guild.getSelfMember().canInteract(role))) {
                continue;
            }
            if (++changes > BATCH) {
                return false;
            }
            if (role == null) {
                role = guild.createRole().setName(look.name()).setColor(look.color()).setHoisted(true).setPermissions(Set.of()).complete();
                settings.remember(id, e.getKey(), role.getIdLong());
                if (role(guild, e.getKey()) == null) {
                    // Ohne den Eintrag in der Bibliothek entstünde dieselbe Rolle immer wieder.
                    throw new IllegalStateException("Die neue Rolle " + look.name() + " ist noch nicht bekannt");
                }
                unsorted = true;
            } else {
                role.getManager().setName(look.name()).setColor(look.color()).complete();
            }
        }
        cleanUp(guild, wanted.keySet());
        if (unsorted || loose || sunk(guild, section) || !sorted(guild)) {
            loose = !arrange(guild, wanted);
        }
        crew.sync(guild);
        if (unsorted) {
            // Erst jetzt gibt es alle Rollen, also bekommen sie beim nächsten Abgleich alle Verknüpften.
            db.sql("UPDATE discord_links SET level = NULL").update();
            unsorted = false;
        }
        return true;
    }

    /**
     * Legt die Rollen für einzelne Rechte an. Was das Team daran in Discord ändert oder löscht, bleibt so bis zu „Gestaltung und Rechte
     * anwenden“. Eine gleichnamige Rolle ohne das Recht übernimmt der Bot nie, ihre Träger bekämen es sonst ungefragt.
     *
     * @return Zahl der Änderungen, über {@link #BATCH}, wenn noch welche fehlen
     */
    private int grants(Guild guild) {
        if (!settings.options().rightRoles()) {
            return 0;
        }
        long id = guild.getIdLong();
        Map<String, Long> known = settings.objects(id, "");
        int changes = 0;
        if (!known.containsKey(DiscordGrants.HEAD)) {
            Pick look = settings.options().role(DiscordGrants.HEAD);
            changes++;
            if (known(guild, DiscordGrants.HEAD, look) == null) {
                settings.remember(id, DiscordGrants.HEAD, guild.createRole().setName(look.name()).setColor(look.color()).setHoisted(false)
                        .setPermissions(Set.of()).complete().getIdLong());
            }
            loose = true;
        }
        for (Map.Entry<String, Permission> e : DiscordGrants.all().entrySet()) {
            // Mehr, als er selbst darf, kann der Bot nicht vergeben.
            if (known.containsKey(e.getKey()) || guild.getRoles().size() >= DiscordAlliances.MAX_ROLES || !guild.getSelfMember().hasPermission(e.getValue())) {
                continue;
            }
            if (++changes > BATCH) {
                return changes;
            }
            loose = true;
            Role found = DiscordGrants.find(guild, e.getKey());
            if (found != null) {
                settings.remember(id, e.getKey(), found.getIdLong());
                continue;
            }
            Pick look = DiscordGrants.look(e.getKey());
            settings.remember(id, e.getKey(), guild.createRole().setName(look.name()).setColor(look.color()).setHoisted(false)
                    .setPermissions(e.getValue()).complete().getIdLong());
        }
        return changes;
    }

    /** Nach einem Hard-Reset kennt der Bot seine Rollen nicht mehr. Eine gleichnamige ohne Rechte übernimmt er, statt sie doppelt anzulegen. Nur Teamränge nie, denn ihre Träger sähen die Räume des Teams. */
    Role known(Guild guild, String key, Pick look) {
        Role role = role(guild, key);
        if (role != null || key.startsWith(TEAM)) {
            return role;
        }
        Collection<Long> taken = settings.objects(guild.getIdLong(), "").values();
        Role found = guild.getRolesByName(look.name(), false).stream().filter(r -> !r.isManaged() && !taken.contains(r.getIdLong())
                && guild.getSelfMember().canInteract(r) && DiscordSetup.harmless(r, settings)).findFirst().orElse(null);
        if (found != null) {
            settings.remember(guild.getIdLong(), key, found.getIdLong());
            unsorted = true;
        }
        return found;
    }

    static boolean same(Role role, Pick look) {
        return role.getName().equals(look.name()) && color(role) == look.color();
    }

    /** Ohne Farbe liefert die Bibliothek einen Platzhalter, in den Einstellungen steht dafür 0. */
    static int color(Role role) {
        int raw = role.getColors().getPrimaryRaw();
        return raw == Role.DEFAULT_COLOR_RAW ? 0 : raw & 0xFFFFFF;
    }

    private void cleanUp(Guild guild, Set<String> wanted) {
        Set<String> known = new HashSet<>(settings.objects(guild.getIdLong(), PLAYER).keySet());
        known.addAll(settings.objects(guild.getIdLong(), OLD).keySet());
        for (String key : known) {
            if (wanted.contains(key)) {
                continue;
            }
            Role role = role(guild, key);
            if (role != null && guild.getSelfMember().canInteract(role)) {
                try {
                    role.delete().reason(key.startsWith(OLD) ? "Durch die neuen Ränge ersetzt" : "Rang gestrichen").complete();
                } catch (ErrorResponseException e) {
                    if (e.getErrorResponse() != ErrorResponse.UNKNOWN_ROLE) {
                        throw e;
                    }
                }
            }
            settings.forget(guild.getIdLong(), key);
        }
    }

    /** Steht eine Rolle für ein einzelnes Recht unter den Spielern? Dort wirkt „Bannen“ gegen niemanden. */
    private boolean sunk(Guild guild, Role section) {
        return settings.objects(guild.getIdLong(), DiscordGrants.PREFIX).values().stream().map(guild::getRoleById)
                .anyMatch(r -> r != null && r.getPosition() < section.getPosition());
    }

    private boolean sorted(Guild guild) {
        return sorted(guild, players().keySet()) && sorted(guild, team().keySet());
    }

    /** Stehen diese Ränge noch untereinander in der Reihenfolge des Spiels? */
    private boolean sorted(Guild guild, Set<String> keys) {
        List<Integer> positions = keys.stream().map(key -> role(guild, key)).filter(Objects::nonNull)
                .filter(guild.getSelfMember()::canInteract)
                .map(Role::getPosition).toList();
        return positions.equals(positions.stream().sorted(Comparator.reverseOrder()).toList());
    }

    /**
     * Neue Rollen stehen auf Discord ganz unten. Teamränge gehören über die Überschrift „Leitstelle“, denn wer höher steht, kann
     * dort die Mitglieder darunter moderieren, die Ränge der Spieler unter sie. Die Rollen für einzelne Rechte stehen dazwischen: So
     * wirkt „Bannen“ gegen Spieler, aber nicht gegen das Team.
     */
    private boolean arrange(Guild guild, Map<String, Pick> wanted) {
        List<Role> movable = guild.getRoles().stream().filter(r -> !r.isPublicRole() && guild.getSelfMember().canInteract(r)).toList();
        Set<Long> ranked = new HashSet<>();
        List<Role> team = pick(guild, wanted.keySet(), TEAM, ranked);
        List<Role> players = pick(guild, wanted.keySet(), PLAYER, ranked);
        List<Role> grants = pick(guild, List.of(DiscordGrants.HEAD), DiscordGrants.HEAD, ranked);
        grants.addAll(pick(guild, DiscordGrants.all().keySet(), DiscordGrants.PREFIX, ranked));
        List<Role> order = new ArrayList<>(guild.getRoles().stream().filter(r -> !r.isPublicRole() && !movable.contains(r)).toList());
        long gameHead = settings.object(guild.getIdLong(), "sep:game").orElse(0);
        for (Role role : movable) {
            if (ranked.contains(role.getIdLong())) {
                continue;
            }
            if (role.getIdLong() == gameHead) {
                order.addAll(team);
                order.addAll(grants);
                order.add(role);
                order.addAll(players);
            } else {
                order.add(role);
            }
        }
        movable.stream().filter(r -> !order.contains(r)).forEach(order::add);
        try {
            DiscordSetup.order(guild, order);
            return true;
        } catch (RuntimeException e) {
            log.warn("Reihenfolge der Ränge auf Discord nicht geändert: {}", e.getMessage());
            return false;
        }
    }

    private List<Role> pick(Guild guild, Collection<String> keys, String prefix, Set<Long> ranked) {
        List<Role> result = new ArrayList<>();
        for (String key : keys) {
            Role role = key.startsWith(prefix) ? role(guild, key) : null;
            if (role != null && guild.getSelfMember().canInteract(role)) {
                result.add(role);
                ranked.add(role.getIdLong());
            }
        }
        return result;
    }

    private Role role(Guild guild, String key) {
        OptionalLong id = settings.object(guild.getIdLong(), key);
        return id.isPresent() ? guild.getRoleById(id.getAsLong()) : null;
    }
}
