package de.leitstellelive.discord;

import de.leitstellelive.alliances.AllianceBoard;
import de.leitstellelive.alliances.AllianceEventStore;
import de.leitstellelive.alliances.AllianceImages;
import de.leitstellelive.alliances.AllianceService;
import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.alliances.Rank.Right;
import de.leitstellelive.core.Sql;
import de.leitstellelive.discord.DiscordSettings.Alliances;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.PermissionOverride;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.requests.RestAction;
import net.dv8tion.jda.api.requests.restaction.ChannelAction;
import net.dv8tion.jda.api.utils.FileUpload;
import net.dv8tion.jda.api.utils.MarkdownSanitizer;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import net.dv8tion.jda.api.utils.messages.MessageEditData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Jeder Verbund bekommt auf Discord eine eigene Rolle und einen Bereich, den nur seine Mitglieder sehen. Regeln, Mitteilungen,
 * Mitglieder, Kasse, Gebäude, Einsätze und Bewerbungen stehen dort so wie im Spiel. Den Chat führt {@link DiscordAllianceChat}.
 * Alles hier läuft auf dem Arbeitsfaden des Bots, also nie zweimal zugleich.
 */
@Component
class DiscordAlliances {

    /**
     * @param linked  verknüpfte Mitglieder
     * @param present davon auf dem Server mit der Rolle
     * @param since   fehlt ohne eigenen Bereich
     * @param reason  dann der Grund dafür
     */
    public record Area(long id, String name, String tag, int linked, int present, Instant since, String reason) {
    }

    private record Part(long id, String shown, Instant at) {
    }

    private record Info(long id, String name, String tag, String rules, String notice, String motto, long treasury, int tax, int rgb, UUID logo,
                        UUID banner) {
    }

    private record Move(long discordId, Long wanted, String wantedRank) {
    }

    private record Shared(long id, String keyword, String address, boolean major, String owner, Instant at, Instant endsAt, int going, int there,
                          int players, boolean event) {
        boolean busy() {
            return going + there > 0;
        }
    }

    private record Applicant(long id, String name, String message, Instant at) {
    }

    private record Room(String key, String name, String topic) {
    }

    private static final Logger LOG = LoggerFactory.getLogger(DiscordAlliances.class);
    private static final String ROLE = "role";
    private static final String CATEGORY = "category";
    static final String CHAT = "chat";
    private static final String RULES = "rules";
    private static final String NEWS = "news";
    private static final String OVERVIEW = "overview";
    private static final String MISSIONS = "missions";
    private static final String EVENTS = "event";
    private static final String BOARD = "board";
    private static final String REQUESTS = "requests";
    private static final String VOICE = "voice";
    private static final String VOICE_ROOM = "🔊 Funkraum";
    private static final List<Room> ROOMS = List.of(new Room(RULES, "📜┃verbundsregeln", "Die Regeln des Verbunds, wie sie im Spiel stehen."),
            new Room(NEWS, "📢┃mitteilungen", "Mitteilungen der Leitung aus dem Spiel."),
            new Room(CHAT, "💬┃verbundschat", "Derselbe Chat wie im Spiel. Was hier steht, erscheint auch dort, und umgekehrt."),
            new Room(OVERVIEW, "📊┃verbundsdaten", "Mitglieder, Kasse, Gebäude und Lehrgänge."),
            new Room(MISSIONS, "🚨┃verbundseinsätze", "Alle offenen Einsätze eures Verbunds auf einen Blick."),
            new Room(BOARD, "📅┃termine-und-umfragen", "Termine, Umfragen und die neuesten Themen aus dem Forum. Zusagen und abstimmen geht hier und im Spiel."),
            new Room(REQUESTS, "📨┃bewerbungen", "Sieht nur, wer im Verbund Bewerbungen bearbeiten darf."));
    private static final Set<Permission> READ = EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_HISTORY);
    private static final Set<Permission> SPEAK = EnumSet.of(Permission.VIEW_CHANNEL, Permission.VOICE_CONNECT);
    /** Höchstens so viele Nachrichten je Durchgang, damit Tickets und Rollen nicht warten müssen. */
    private static final int BUDGET = 15;
    private static final int BATCH = 20;
    private static final int CREATE = 2;
    /** So viel Text je Abschnitt der Übersicht, eine Nachricht fasst 4096 Zeichen. */
    private static final int SECTION = 1900;
    /** Discord nimmt nur wenige Änderungen an, und bei einer Großlage fährt alle paar Sekunden ein Fahrzeug los. */
    private static final Duration BUNDLE = Duration.ofSeconds(10);
    private static final int OPEN_REQUESTS = 30;
    /** Discord erlaubt 500 Kanäle und 250 Rollen, etwas Luft bleibt für den übrigen Server. */
    private static final int MAX_CHANNELS = 480;
    static final int MAX_ROLES = 235;
    private static final int SPARE = 40;
    private static final Duration EMPTY = Duration.ofDays(7);
    /** So lange muss ein Bereich leer sein, bevor er einem anderen weicht. */
    private static final Duration GRACE = Duration.ofHours(1);
    private static final Duration RETRY = Duration.ofHours(1);
    /** Die Kasse ändert sich mit jedem Einsatz. */
    private static final Duration CALM = Duration.ofMinutes(5);
    /** Eine Mitteilung, die kurz darauf noch einmal geändert wird, bleibt dieselbe Nachricht. */
    private static final Duration CORRECTION = Duration.ofMinutes(10);
    private static final String AREA = "(SELECT d.alliance_id FROM discord_alliances d)";

    private final JdbcClient db;
    private final DiscordSettings settings;
    private final DiscordIcons icons;
    private final DiscordLinks links;
    private final AllianceImages images;
    private final AllianceService alliances;
    private final Memberships memberships;
    private final GameAddress address;
    /** Verbünde, von denen gerade zu wenige auf dem Server sind, und wann der Bot wieder nachsieht. */
    private final Map<Long, Instant> asleep = new ConcurrentHashMap<>();
    /** Mitglieder, bei denen Discord gerade einen Fehler meldet, damit sie die übrigen nicht aufhalten. */
    private final Map<Long, Instant> stuck = new ConcurrentHashMap<>();
    /** Seit Beginn der laufenden Prüfung gekommen oder gegangen, dann stimmt ihr Ergebnis vielleicht nicht mehr. */
    private final Set<Long> moved = ConcurrentHashMap.newKeySet();
    /** Rollen und Bereiche, deren neuer Name noch bei Discord wartet. */
    private final Set<Long> renaming = ConcurrentHashMap.newKeySet();
    private final AllianceBoard boards;
    private final AllianceEventStore allianceEvents;
    private final DiscordAllianceRanks ranks;
    private final DiscordBase base;
    private int budget;
    private boolean progress;
    /** Warum ein Verbund noch keinen Bereich hat, für das Admin-Panel. */
    private final Map<Long, String> reasons = new ConcurrentHashMap<>();
    private volatile String crowded;

    DiscordAlliances(JdbcClient db, DiscordSettings settings, DiscordIcons icons, DiscordLinks links, AllianceImages images, AllianceService alliances,
                     Memberships memberships, GameAddress address, AllianceEventStore allianceEvents, DiscordAllianceRanks ranks, DiscordBase base, AllianceBoard boards) {
        this.boards = boards;
        this.base = base;
        this.ranks = ranks;
        this.allianceEvents = allianceEvents;
        this.db = db;
        this.settings = settings;
        this.icons = icons;
        this.links = links;
        this.images = images;
        this.alliances = alliances;
        this.memberships = memberships;
        this.address = address;
    }

    /**
     * Bringt die Bereiche auf den Stand des Spiels.
     *
     * @param changed nur bei diesen Verbünden den Inhalt prüfen, {@code null} bei allen
     * @return ob noch etwas wartet
     */
    boolean sync(Guild guild, Set<Long> changed) {
        if (db.sql("DELETE FROM discord_alliances WHERE guild_id <> :guild").param("guild", guild.getIdLong()).update() > 0) {
            db.sql("DELETE FROM discord_alliance_members").update();
        }
        budget = BUDGET;
        progress = false;
        Alliances rules = settings.options().alliances();
        if (!rules.on()) {
            List<Long> left = ids("");
            int before = left.size();
            for (long id : left) {
                attempt(id, () -> remove(guild, id));
                if (before - ids("").size() >= CREATE) {
                    break;
                }
            }
            boolean waiting = members(guild);
            attempt(0, () -> ranks.cleanUp(guild));
            return progress && (waiting || left.size() > CREATE);
        }
        // Erst nach dem Einrichten des Servers.
        if (settings.object(guild.getIdLong(), DiscordSetup.LINKED).isEmpty()) {
            return false;
        }
        for (long id : ids("WHERE " + (rules.atOnce() ? "" : "empty_since < :empty OR ") + "NOT EXISTS (SELECT 1 FROM alliances a WHERE a.id = alliance_id)")) {
            attempt(id, () -> remove(guild, id));
        }
        Set<Long> fresh = new HashSet<>();
        boolean more = create(guild, rules, fresh);
        try {
            more |= ranks.sync(guild, MAX_ROLES);
        } catch (RuntimeException e) {
            LOG.warn("Rollen der Verbandsränge nicht abgeglichen: {}", e.getMessage());
        }
        more |= members(guild);
        attempt(0, () -> ranks.cleanUp(guild));
        db.sql("UPDATE discord_alliances d SET empty_since = CASE WHEN EXISTS (SELECT 1 FROM discord_alliance_members m "
                + "WHERE m.alliance_id = d.alliance_id AND m.present) THEN NULL ELSE coalesce(empty_since, now()) END").update();
        for (long id : ids("")) {
            if (changed == null || changed.contains(id) || fresh.contains(id)) {
                attempt(id, () -> update(guild, id));
            }
        }
        // Ohne Fortschritt erst im nächsten Takt, sonst liefe ein dauerhafter Fehler im Kreis.
        return progress && (more || budget <= 0);
    }

    private List<Long> ids(String where) {
        return db.sql("SELECT alliance_id FROM discord_alliances " + where + " ORDER BY created_at, alliance_id")
                .param("empty", Sql.ts(Instant.now().minus(EMPTY))).query(Long.class).list();
    }

    private static void attempt(long alliance, Runnable work) {
        try {
            work.run();
        } catch (RuntimeException e) {
            LOG.warn("Bereich des Verbunds {} auf Discord nicht abgeglichen: {}", alliance, e.getMessage());
        }
    }

    // ---- Anlegen und Löschen

    /** @param fresh nimmt die Verbünde auf, die gerade ihren Bereich bekommen haben */
    private boolean create(Guild guild, Alliances rules, Set<Long> fresh) {
        record Waiting(long id, int linked) {
        }
        List<Waiting> waiting = db.sql("SELECT m.alliance_id, count(l.user_id) FROM alliance_members m LEFT JOIN discord_links l ON l.user_id = m.user_id "
                        + "WHERE m.alliance_id NOT IN " + AREA + " GROUP BY m.alliance_id HAVING count(l.user_id) >= :min OR :once "
                        + "ORDER BY count(l.user_id) DESC, m.alliance_id DESC")
                .param("min", rules.minMembers()).param("once", rules.atOnce()).query((rs, i) -> new Waiting(rs.getLong(1), rs.getInt(2))).list();
        crowded = null;
        reasons.keySet().retainAll(waiting.stream().map(Waiting::id).toList());
        for (Waiting next : waiting) {
            long id = next.id;
            if (fresh.size() == CREATE) {
                return true;
            }
            if (asleep.getOrDefault(id, Instant.MIN).isAfter(Instant.now())) {
                continue;
            }
            try {
                boolean there = next.linked >= rules.minMembers() && enough(guild, id, rules.minMembers());
                if (!there && !rules.atOnce()) {
                    asleep.put(id, Instant.now().plus(RETRY));
                    reasons.put(id, "Zu wenige verknüpfte Mitglieder sind auf dem Server");
                    continue;
                }
                String limit = limit(guild, rules, there);
                if (limit != null && there) {
                    // Ein Bereich, den länger niemand sieht, macht Platz für einen Verbund mit Mitgliedern auf dem Server.
                    Optional<Long> empty = db.sql("SELECT alliance_id FROM discord_alliances WHERE empty_since < :since ORDER BY empty_since, alliance_id")
                            .param("since", Sql.ts(Instant.now().minus(GRACE))).query(Long.class).list().stream()
                            .filter(e -> !enough(guild, e, 1)).findFirst();
                    if (empty.isPresent()) {
                        remove(guild, empty.get());
                        limit = limit(guild, rules, true);
                    }
                }
                if (limit != null) {
                    crowded = limit;
                    if (there || next.linked < rules.minMembers()) {
                        return false;
                    }
                    // Die übrigen haben höchstens gleich viele verknüpfte Mitglieder, aber vielleicht jemanden auf dem Server.
                    // Wer dazukommt, wird sofort bedient, sonst muss niemand jede Minute nach denselben Leuten fragen.
                    asleep.put(id, Instant.now().plus(RETRY));
                    reasons.put(id, limit);
                    continue;
                }
                build(guild, info(id).orElseThrow());
                reasons.remove(id);
                fresh.add(id);
            } catch (RuntimeException e) {
                asleep.put(id, Instant.now().plus(CALM));
                reasons.put(id, "Discord hat es abgelehnt: " + e.getMessage());
                LOG.warn("Bereich für den Verbund {} nicht angelegt: {}", id, e.getMessage());
            }
        }
        return false;
    }

    /** @return was gerade im Weg steht, {@code null}, wenn noch Platz ist. Ohne Mitglieder auf dem Server bleibt mehr Luft für Tickets */
    private String limit(Guild guild, Alliances rules, boolean there) {
        int channels = guild.getChannels().size();
        int roles = guild.getRoles().size();
        if (ids("").size() >= rules.max()) {
            return "Die eingestellte Höchstzahl von " + rules.max() + " Bereichen ist erreicht";
        }
        if (channels + ROOMS.size() + 2 > (there ? MAX_CHANNELS : MAX_CHANNELS - SPARE)) {
            return "Der Server hat schon " + channels + " Kanäle, Discord erlaubt 500";
        }
        return roles >= MAX_ROLES ? "Der Server hat schon " + roles + " Rollen, Discord erlaubt 250" : null;
    }

    private String reason(Alliances rules, long alliance) {
        String full = crowded;
        return !rules.on() ? "Bereiche sind abgeschaltet" : reasons.containsKey(alliance) ? reasons.get(alliance)
                : full != null ? full : rules.atOnce() ? "Wird gerade angelegt" : "Zu wenige verknüpfte Mitglieder";
    }

    /** Verknüpft heißt nicht, dass jemand noch auf dem Server ist. */
    private boolean enough(Guild guild, long alliance, int min) {
        int found = 0;
        for (long member : db.sql("SELECT l.discord_id FROM discord_links l JOIN alliance_members m ON m.user_id = l.user_id "
                + "WHERE m.alliance_id = :id ORDER BY l.linked_at DESC").param("id", alliance).query(Long.class).list()) {
            if (member(guild, member).isPresent() && ++found >= min) {
                return true;
            }
        }
        return false;
    }

    /** Das Team hat etwas umgestellt, dann gelten alte Gründe vielleicht nicht mehr. */
    void changed() {
        asleep.clear();
        reasons.clear();
    }

    /** Jemand ist dazugekommen oder hat ein Konto verknüpft, dann lohnt das Nachsehen gleich. */
    void joined(long discordId) {
        asleep.clear();
        stuck.remove(discordId);
        moved.add(discordId);
        db.sql("UPDATE discord_alliance_members SET checked = false WHERE discord_id = :id").param("id", discordId).update();
    }

    /** Ohne Verbindung hat niemand gemeldet, wer gegangen oder gekommen ist und wem jemand die Rolle genommen hat. */
    void reconnected() {
        asleep.clear();
        stuck.clear();
        // Auch wer gerade geprüft wird, denn das Ergebnis stammt noch von der alten Verbindung.
        moved.addAll(db.sql("SELECT discord_id FROM discord_alliance_members").query(Long.class).list());
        db.sql("UPDATE discord_alliance_members SET checked = false").update();
    }

    void left(long discordId) {
        moved.add(discordId);
        db.sql("UPDATE discord_alliance_members SET present = false WHERE discord_id = :id").param("id", discordId).update();
    }

    private void build(Guild guild, Info info) {
        orphans(guild, info);
        db.sql("INSERT INTO discord_alliances (alliance_id, guild_id, first_chat) VALUES (:id, :guild, "
                + "(SELECT coalesce(max(id), 0) FROM chat_messages))").param("id", info.id).param("guild", guild.getIdLong()).update();
        Role role = guild.createRole().setName(roleName(info)).setColor(info.rgb).setPermissions(Set.of()).complete();
        save(info.id, ROLE, role.getIdLong(), roleName(info) + info.rgb);
        Category category = guild.createCategory(categoryName(info)).addPermissionOverride(guild.getPublicRole(), Set.of(), closed())
                .addPermissionOverride(guild.getSelfMember(), DiscordSetup.TALK, Set.of())
                .addPermissionOverride(role, SPEAK, Set.of()).complete();
        save(info.id, CATEGORY, category.getIdLong(), categoryName(info));
        progress = true;
    }

    private static Set<Permission> closed() {
        Set<Permission> result = EnumSet.copyOf(DiscordTickets.HIDDEN);
        result.add(Permission.VOICE_CONNECT);
        result.add(Permission.MESSAGE_SEND);
        return result;
    }

    /** Reste aus einer Zeit, die der Bot vergessen hat, etwa nach einem Hard-Reset. Nur, wenn alles darin von ihm stammt. */
    private void orphans(Guild guild, Info info) {
        Set<String> own = ROOMS.stream().map(Room::name).collect(Collectors.toSet());
        for (Category category : guild.getCategoriesByName(categoryName(info), false)) {
            if (!known(category.getIdLong()) && category.getChannels().stream().allMatch(c -> own.contains(c.getName())
                    || c.getType() == ChannelType.VOICE && c.getName().equals(VOICE_ROOM))) {
                category.getChannels().forEach(c -> c.delete().complete());
                category.delete().complete();
            }
        }
        for (Role role : guild.getRolesByName(roleName(info), false)) {
            if (!known(role.getIdLong()) && role.getPermissionsRaw() == 0 && guild.getSelfMember().canInteract(role)) {
                role.delete().complete();
            }
        }
    }

    private boolean known(long discordId) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM discord_alliance_parts WHERE discord_id = :id)").param("id", discordId).query(Boolean.class).single();
    }

    private void remove(Guild guild, long alliance) {
        Map<String, Part> parts = parts(alliance);
        List<String> channels = new ArrayList<>(ROOMS.stream().map(Room::key).toList());
        channels.add(VOICE);
        channels.add(CATEGORY);
        for (String key : channels) {
            GuildChannel channel = parts.containsKey(key) ? guild.getGuildChannelById(parts.get(key).id) : null;
            if (channel != null) {
                quietly(() -> channel.delete().reason("Bereich eines Verbunds nicht mehr gebraucht").complete());
            }
        }
        Role role = parts.containsKey(ROLE) ? guild.getRoleById(parts.get(ROLE).id) : null;
        if (role != null) {
            quietly(() -> role.delete().reason("Verbund nicht mehr auf Discord").complete());
        }
        // Wer dabei war, trägt noch die Rolle seines Rangs, die auch anderen Verbünden gehören kann. Die nimmt members().
        db.sql("UPDATE discord_alliance_members SET checked = false WHERE alliance_id = :id").param("id", alliance).update();
        db.sql("DELETE FROM discord_alliances WHERE alliance_id = :id").param("id", alliance).update();
        progress = true;
    }

    /** Was es schon nicht mehr gibt, muss niemand löschen. */
    private static void quietly(Runnable work) {
        try {
            work.run();
        } catch (ErrorResponseException e) {
            if (!Set.of(ErrorResponse.UNKNOWN_CHANNEL, ErrorResponse.UNKNOWN_ROLE, ErrorResponse.UNKNOWN_MESSAGE).contains(e.getErrorResponse())) {
                throw e;
            }
        }
    }

    /** Ein von Hand gelöschter Kanal entsteht beim nächsten Abgleich neu. */
    void channelDeleted(long channelId) {
        db.sql("SELECT alliance_id, key FROM discord_alliance_parts WHERE discord_id = :id").param("id", channelId)
                .query((rs, i) -> Map.entry(rs.getLong(1), rs.getString(2))).list().forEach(e -> forget(e.getKey(), e.getValue()));
    }

    // ---- Rollen

    /** Vergibt und nimmt die Rollen der Verbünde. @return ob noch jemand wartet */
    private boolean members(Guild guild) {
        stuck.values().removeIf(Instant.now()::isAfter);
        List<Move> moves = db.sql("""
                WITH want AS (SELECT l.discord_id, m.alliance_id, CASE WHEN lower(k.name) = ANY(:ranks) THEN lower(k.name) END AS rank_key
                              FROM discord_links l JOIN alliance_members m ON m.user_id = l.user_id
                              JOIN discord_alliances d ON d.alliance_id = m.alliance_id JOIN alliance_ranks k ON k.id = m.rank_id)
                SELECT coalesce(w.discord_id, h.discord_id) AS discord_id, w.alliance_id AS wanted, w.rank_key AS wanted_rank
                FROM want w FULL JOIN discord_alliance_members h ON h.discord_id = w.discord_id
                WHERE (w.alliance_id IS DISTINCT FROM h.alliance_id OR w.rank_key IS DISTINCT FROM h.rank_key OR NOT h.checked) AND coalesce(w.discord_id, h.discord_id) <> ALL(:stuck)
                ORDER BY 1 LIMIT :limit""").param("limit", BATCH).param("stuck", stuck.keySet().toArray(Long[]::new))
                .param("ranks", ranks.available(guild))
                .query((rs, i) -> new Move(rs.getLong(1), Sql.nullableLong(rs, "wanted"), rs.getString("wanted_rank"))).list();
        for (Move move : moves) {
            try {
                move(guild, move);
                progress = true;
            } catch (RuntimeException e) {
                stuck.put(move.discordId, Instant.now().plus(CALM));
                LOG.warn("Rolle eines Verbunds nicht vergeben: {}", e.getMessage());
            }
        }
        return moves.size() == BATCH;
    }

    private void move(Guild guild, Move move) {
        moved.remove(move.discordId);
        Optional<Member> member = member(guild, move.discordId);
        member.ifPresent(m -> {
            Set<Role> right = roles(guild, move.wanted, move.wantedRank);
            carried(guild, m).filter(r -> !right.contains(r) && guild.getSelfMember().canInteract(r))
                    .forEach(r -> guild.removeRoleFromMember(m, r).complete());
            right.stream().filter(r -> guild.getSelfMember().canInteract(r) && !m.getUnsortedRoles().contains(r))
                    .forEach(r -> guild.addRoleToMember(m, r).complete());
            // Die Überschriften hängen daran, ob jemand einen Rang trägt.
            base.touch(move.discordId);
        });
        if (move.wanted == null) {
            db.sql("DELETE FROM discord_alliance_members WHERE discord_id = :id").param("id", move.discordId).update();
        } else {
            db.sql("INSERT INTO discord_alliance_members (discord_id, alliance_id, present, rank_key) VALUES (:id, :alliance, :present, :rank) ON CONFLICT (discord_id) "
                            + "DO UPDATE SET alliance_id = excluded.alliance_id, present = excluded.present, rank_key = excluded.rank_key, checked = true")
                    .param("rank", move.wantedRank).param("id", move.discordId).param("alliance", move.wanted).param("present", member.isPresent()).update();
            if (moved.remove(move.discordId)) {
                db.sql("UPDATE discord_alliance_members SET checked = false WHERE discord_id = :id").param("id", move.discordId).update();
            }
        }
    }

    /** Rollen, die zu einem Verbund und einem Rang gehören. Eine Rolle, der jemand Rechte gegeben hat, vergibt der Bot nicht. */
    private Set<Role> roles(Guild guild, Long alliance, String rank) {
        Set<Role> result = new HashSet<>();
        role(guild, alliance).ifPresent(result::add);
        if (rank != null) {
            Optional.ofNullable(ranks.role(guild, DiscordAllianceRanks.PREFIX + rank)).filter(r -> DiscordSetup.harmless(r, settings))
                    .ifPresent(result::add);
        }
        return result;
    }

    /** Alle Rollen von Verbünden und Rängen, die jemand trägt. */
    private Stream<Role> carried(Guild guild, Member member) {
        Set<Long> all = new HashSet<>(settings.objects(guild.getIdLong(), DiscordAllianceRanks.PREFIX).values());
        all.addAll(db.sql("SELECT discord_id FROM discord_alliance_parts WHERE key = 'role'").query(Long.class).list());
        return List.copyOf(member.getUnsortedRoles()).stream().filter(r -> all.contains(r.getIdLong()));
    }

    /**
     * Hat jemand von Hand eine dieser Rollen vergeben oder genommen, sieht der nächste Abgleich nach.
     *
     * @return ob etwas nicht stimmt
     */
    boolean strayed(Member member) {
        Set<Role> right = db.sql("SELECT alliance_id, rank_key FROM discord_alliance_members WHERE discord_id = :id").param("id", member.getIdLong())
                .query((rs, i) -> roles(member.getGuild(), rs.getLong(1), rs.getString(2))).optional().orElse(Set.of());
        if (carried(member.getGuild(), member).collect(Collectors.toSet()).equals(right)) {
            return false;
        }
        db.sql("INSERT INTO discord_alliance_members (discord_id, alliance_id, present, checked) VALUES (:id, 0, true, false) "
                + "ON CONFLICT (discord_id) DO UPDATE SET checked = false").param("id", member.getIdLong()).update();
        return true;
    }

    private static Optional<Member> member(Guild guild, long id) {
        try {
            return Optional.of(guild.retrieveMemberById(id).complete());
        } catch (ErrorResponseException e) {
            if (e.getErrorResponse() == ErrorResponse.UNKNOWN_MEMBER || e.getErrorResponse() == ErrorResponse.UNKNOWN_USER) {
                return Optional.empty();
            }
            throw e;
        }
    }

    private Optional<Role> role(Guild guild, Long alliance) {
        return alliance == null ? Optional.empty() : part(alliance, ROLE).map(p -> guild.getRoleById(p.id));
    }

    // ---- Inhalt

    private void update(Guild guild, long alliance) {
        Info info = info(alliance).orElse(null);
        if (info == null) {
            return;
        }
        Role role = role(guild, alliance).orElse(null);
        Category category = part(alliance, CATEGORY).map(p -> guild.getCategoryById(p.id)).orElse(null);
        if (role == null || category == null) {
            // Ohne eines von beiden stimmen die Rechte der Kanäle nicht mehr, der nächste Abgleich fängt von vorn an.
            remove(guild, alliance);
            return;
        }
        look(role, category, info);
        Map<String, TextChannel> rooms = new LinkedHashMap<>();
        for (Room room : ROOMS) {
            rooms.put(room.key, text(guild, category, role, info.id, room));
        }
        // Wer etwas nicht mehr sehen darf, wartet nicht auf den übrigen Inhalt.
        attempt(alliance, () -> access(rooms.get(REQUESTS), info.id));
        if (part(alliance, VOICE).map(p -> guild.getVoiceChannelById(p.id)).isEmpty()) {
            save(alliance, VOICE, guild.createVoiceChannel(VOICE_ROOM, category).addPermissionOverride(guild.getPublicRole(), Set.of(), closed())
                    .addPermissionOverride(guild.getSelfMember(), SPEAK, Set.of()).addPermissionOverride(role, SPEAK, Set.of()).complete().getIdLong(), "");
        }
        // Einzeln, damit ein Text, den Discord ablehnt, die übrigen nicht aufhält.
        List.<Runnable>of(() -> rules(rooms.get(RULES), info), () -> news(rooms.get(NEWS), info, role), () -> chat(rooms.get(CHAT), info),
                () -> roster(rooms.get(OVERVIEW), info), () -> treasury(rooms.get(OVERVIEW), info), () -> buildings(rooms.get(OVERVIEW), info),
                () -> events(rooms.get(MISSIONS), info), () -> missions(rooms.get(MISSIONS), info), () -> board(rooms.get(BOARD), info), () -> requests(rooms.get(REQUESTS), info)).forEach(part -> attempt(alliance, () -> {
            int left = budget;
            try {
                part.run();
            } catch (RuntimeException e) {
                // Was Discord immer wieder ablehnt, soll den übrigen Verbünden nichts wegnehmen.
                budget = left;
                throw e;
            }
        }));
    }

    /** Umbenennen erlaubt Discord nur selten, deshalb wartet hier niemand auf die Antwort. */
    private void look(Role role, Category category, Info info) {
        String wanted = roleName(info) + info.rgb;
        if (part(info.id, ROLE).filter(p -> p.shown.equals(wanted)).isEmpty() && role.getGuild().getSelfMember().canInteract(role)) {
            rename(role.getManager().setName(roleName(info)).setColor(info.rgb), role.getIdLong(), wanted);
        }
        if (part(info.id, CATEGORY).filter(p -> p.shown.equals(categoryName(info))).isEmpty()) {
            rename(category.getManager().setName(categoryName(info)), category.getIdLong(), categoryName(info));
        }
    }

    private void rename(RestAction<Void> change, long id, String wanted) {
        if (!renaming.add(id)) {
            return;
        }
        change.queue(done -> {
            renaming.remove(id);
            db.sql("UPDATE discord_alliance_parts SET shown = :shown WHERE discord_id = :id").param("shown", wanted).param("id", id).update();
        }, e -> {
            LOG.warn("Name eines Verbunds auf Discord nicht geändert: {}", e.getMessage());
            renaming.remove(id);
        });
    }

    /** Das Zeichen davor zeigt, dass niemand vom Team dahintersteckt, wie auch immer sich ein Verbund nennt. */
    private static String roleName(Info info) {
        return DiscordTickets.cut("🤝 " + info.tag + " · " + info.name, 100);
    }

    private static String categoryName(Info info) {
        return DiscordTickets.cut("🤝 " + info.tag + " · " + info.name, 100);
    }

    private TextChannel text(Guild guild, Category category, Role role, long alliance, Room room) {
        TextChannel channel = part(alliance, room.key).map(p -> guild.getTextChannelById(p.id)).orElse(null);
        if (channel != null) {
            return channel;
        }
        forget(alliance, room.key);
        ChannelAction<TextChannel> action = guild.createTextChannel(room.name, category).setTopic(room.topic)
                .addPermissionOverride(guild.getPublicRole(), Set.of(), closed()).addPermissionOverride(guild.getSelfMember(), DiscordSetup.TALK, Set.of());
        if (!room.key.equals(REQUESTS)) {
            action = action.addPermissionOverride(role, room.key.equals(CHAT) ? DiscordSetup.TALK : READ, Set.of());
        }
        channel = action.complete();
        save(alliance, room.key, channel.getIdLong(), "");
        progress = true;
        return channel;
    }

    private void rules(TextChannel channel, Info info) {
        show(channel, info.id, RULES + ":text", info.rules + info.name + info.tag + info.motto + info.rgb + info.logo + info.banner, Duration.ZERO,
                () -> pictured(info, embed(channel, info, "📜 Regeln von " + plain(info.name))
                        .setDescription((info.motto.isBlank() ? "" : "*" + plain(info.motto) + "*\n\n") + (info.rules.isBlank()
                                ? "Der Verbund hat noch keine Regeln festgelegt. Die Leitung trägt sie im Spiel unter „Verbund“ ein."
                                : DiscordTickets.cut(info.rules, 4096 - 130))), true, null));
    }

    private void news(TextChannel channel, Info info, Role role) {
        String key = NEWS + ":last";
        Optional<Part> before = part(info.id, key);
        String state = print(info.notice);
        if (before.filter(p -> p.shown.equals(state)).isPresent()) {
            return;
        }
        if (info.notice.isBlank()) {
            save(info.id, key, before.map(Part::id).orElse(0L), state);
            return;
        }
        boolean fresh = before.isPresent() && (before.get().id == 0 || before.get().at.isBefore(Instant.now().minus(CORRECTION)));
        if (fresh && budget > 0) {
            forget(info.id, key);
        }
        // Beim Anlegen steht die Mitteilung schon länger im Spiel, das ist keine Nachricht wert.
        show(channel, info.id, key, info.notice, Duration.ZERO, () -> pictured(info, embed(channel, info, "📢 Mitteilung der Leitung")
                .setDescription(DiscordTickets.cut(info.notice, 3900)).setTimestamp(Instant.now()), false, fresh ? role.getAsMention() : null));
    }

    private void chat(TextChannel channel, Info info) {
        show(channel, info.id, CHAT + ":intro", info.name + info.rgb + info.logo, Duration.ZERO, () -> pictured(info,
                embed(channel, info, "💬 Chat von " + plain(info.name)).setDescription("Hier schreibt ihr mit allen, die gerade im Spiel sind. Was du hier "
                        + "schreibst, erscheint dort im Verbundschat, und umgekehrt.\n\nKommt sie nicht im Spiel an, nimm den Knopf.\n\nHöchstens 500 Zeichen je Nachricht. "
                        + "Nachträgliche Änderungen übernimmt das Spiel nicht. Löschst du eine Nachricht, verschwindet sie auf beiden Seiten."), false, null,
                Button.primary("ally:write", "💬 Schreiben")));
    }

    private void roster(TextChannel channel, Info info) {
        Map<String, List<String>> ranks = new LinkedHashMap<>();
        db.sql("SELECT k.name, u.name, l.discord_id FROM alliance_members m JOIN users u ON u.id = m.user_id JOIN alliance_ranks k ON k.id = m.rank_id "
                + "LEFT JOIN discord_links l ON l.user_id = u.id WHERE m.alliance_id = :id ORDER BY k.position, lower(u.name)").param("id", info.id)
                .query(rs -> {
                    ranks.computeIfAbsent(rs.getString(1), k -> new ArrayList<>())
                            .add(plain(rs.getString(2)) + (rs.getObject(3) == null ? "" : " <@" + rs.getLong(3) + ">"));
                });
        String text = ranks.entrySet().stream().map(e -> "**" + plain(e.getKey()) + "** (" + e.getValue().size() + ")\n" + String.join(", ", e.getValue()))
                .collect(Collectors.joining("\n\n"));
        int all = ranks.values().stream().mapToInt(List::size).sum();
        show(channel, info.id, OVERVIEW + ":members", text + info.rgb, Duration.ZERO, () -> message(embed(channel, info, "👥 Mitglieder (" + all + ")")
                .setDescription(DiscordTickets.cut(text, 4000)), null));
    }

    private void treasury(TextChannel channel, Info info) {
        List<String> lines = db.sql("SELECT t.amount, t.reason, u.name, t.created_at FROM alliance_transactions t LEFT JOIN users u ON u.id = t.user_id "
                + "WHERE t.alliance_id = :id ORDER BY t.id DESC LIMIT 10").param("id", info.id).query((rs, i) -> "`" + (rs.getLong(1) > 0 ? "+" : "")
                        + number(rs.getLong(1)) + "` " + plain(rs.getString(2)) + (rs.getString(3) == null ? "" : ", " + plain(rs.getString(3)))
                        + " · <t:" + Sql.instant(rs, "created_at").getEpochSecond() + ":d>").list();
        String text = "**" + number(info.treasury) + " Credits** in der Kasse, Abgabe " + info.tax + " %\n\n"
                + (lines.isEmpty() ? "Noch keine Buchungen." : "**Letzte Buchungen**\n" + String.join("\n", lines));
        show(channel, info.id, OVERVIEW + ":treasury", text + info.rgb, CALM, () -> message(embed(channel, info, "💰 Kasse")
                .setDescription(DiscordTickets.cut(text, 4000)), null));
    }

    private void buildings(TextChannel channel, Info info) {
        List<String> owned = db.sql("SELECT b.name, t.name FROM buildings b JOIN building_types t ON t.id = b.type_id WHERE b.alliance_id = :id "
                + "ORDER BY t.name, lower(b.name) LIMIT 40").param("id", info.id)
                .query((rs, i) -> "• " + plain(rs.getString(1)) + " (" + plain(rs.getString(2)) + ")").list();
        List<String> courses = db.sql("SELECT t.name, b.name, c.starts_at, c.ends_at FROM courses c JOIN buildings b ON b.id = c.building_id "
                + "JOIN trainings t ON t.id = c.training_id WHERE b.alliance_id = :id AND c.ends_at > now() ORDER BY c.ends_at, c.id LIMIT 20").param("id", info.id)
                .query((rs, i) -> "• " + plain(rs.getString(1)) + " in " + plain(rs.getString(2)) + ", bis <t:" + Sql.instant(rs, "ends_at").getEpochSecond()
                        + ":f>").list().stream().distinct().toList();
        String text = "**Gebäude**\n" + (owned.isEmpty() ? "Der Verbund hat noch keine eigenen Gebäude." : String.join("\n", owned))
                + "\n\n**Laufende Lehrgänge**\n" + (courses.isEmpty() ? "Gerade keine." : String.join("\n", courses));
        show(channel, info.id, OVERVIEW + ":buildings", text + info.rgb, Duration.ZERO, () -> message(embed(channel, info, "🏫 Gebäude und Lehrgänge")
                .setDescription(DiscordTickets.cut(text, 4000)), null));
    }

    /** Je Verbandsevent eine Nachricht, die mit dem Ende das Ergebnis zeigt. */
    private void events(TextChannel channel, Info info) {
        Set<String> known = parts(info.id, EVENTS + ":").keySet();
        List<AllianceEventStore.Event> shown = new ArrayList<>(allianceEvents.running(info.id).stream().toList());
        // Auch die Zahlen der zuletzt beendeten ändern sich noch, solange Einsätze offen sind.
        allianceEvents.past(info.id, 3).stream().filter(e -> known.contains(EVENTS + ":" + e.id())).forEach(shown::add);
        // Von älteren Events bleibt keine Nachricht stehen.
        Set<String> wanted = shown.stream().map(e -> EVENTS + ":" + e.id()).collect(Collectors.toSet());
        parts(info.id, EVENTS + ":").forEach((key, part) -> {
            if (!wanted.contains(key) && budget-- > 0) {
                quietly(() -> channel.deleteMessageById(part.id).complete());
                forget(info.id, key);
                progress = true;
            }
        });
        for (AllianceEventStore.Event event : shown) {
            AllianceEventStore.Counts counts = allianceEvents.counts(event.id());
            boolean over = event.endedAt() != null;
            String numbers = counts.done() + " von " + counts.missions() + " geschafft, " + number(counts.credits()) + " Credits verdient";
            show(channel, info.id, EVENTS + ":" + event.id(), over + numbers, over ? Duration.ZERO : Duration.ofMinutes(5), () -> message(embed(channel, info,
                    DiscordTickets.cut("⚡ Verbandsevent: " + plain(event.name()), 250))
                    .setDescription(over ? "Das Event ist zu Ende. Danke an alle, die mitgeholfen haben!"
                            : "In einem Umkreis von " + Math.round(event.radius() / 1000.0) + " km entstehen laufend Einsätze für euch alle, bis <t:"
                            + event.endsAt().getEpochSecond() + ":t> (<t:" + event.endsAt().getEpochSecond() + ":R>).")
                    .addField("Einsätze", numbers, true)
                    .addField("Gestartet von", event.byTeam() || event.starter() == null ? "Team" : plain(event.starter()), true)
                    .setTimestamp(event.startedAt()), null, over ? null : play()));
        }
    }

    /** Je Termin und Umfrage eine Nachricht mit Knöpfen, dazu die neuesten Themen des Forums. */
    private void board(TextChannel channel, Info info) {
        if (!boards.enabled()) {
            return;
        }
        Instant now = Instant.now();
        Map<String, Part> known = parts(info.id, BOARD + ":");
        Set<String> kept = new HashSet<>(Set.of(BOARD + ":forum"));
        for (AllianceBoard.Appointment date : boards.dates(info.id, 0)) {
            String key = BOARD + ":d" + date.id();
            kept.add(key);
            boolean over = date.endsAt().isBefore(now);
            if (over && !known.containsKey(key)) {
                continue;
            }
            long start = date.startsAt().getEpochSecond();
            show(channel, info.id, key, over + date.title() + date.text() + start + date.yes() + date.maybe() + date.no(), Duration.ZERO, () -> message(embed(channel, info,
                    "📅 " + plain(date.title())).setDescription((over ? "Der Termin ist vorbei." : "<t:" + start + ":F> (<t:" + start + ":R>)")
                    + (date.text().isBlank() ? "" : "\n\n" + DiscordTickets.cut(plain(date.text()), 1900)))
                    .addField("✅ Dabei (" + date.yes().size() + ")", people(date.yes()), true).addField("❔ Vielleicht (" + date.maybe().size() + ")", people(date.maybe()), true)
                    .addField("❌ Nicht dabei (" + date.no().size() + ")", people(date.no()), true), null, over ? new Button[0] : new Button[] {
                    Button.success("ally:date:" + date.id() + ":YES", "Ich bin dabei"), Button.secondary("ally:date:" + date.id() + ":MAYBE", "Vielleicht"),
                    Button.danger("ally:date:" + date.id() + ":NO", "Ich kann nicht")}));
        }
        for (AllianceBoard.Poll poll : boards.polls(info.id, 0)) {
            String key = BOARD + ":p" + poll.id();
            kept.add(key);
            if (!poll.open() && !known.containsKey(key)) {
                continue;
            }
            String result = java.util.stream.IntStream.range(0, poll.options().size()).mapToObj(n -> {
                AllianceBoard.Option option = poll.options().get(n);
                int share = poll.voters() == 0 ? 0 : Math.round(option.votes() * 100f / poll.voters());
                return "**" + (n + 1) + ". " + plain(option.text()) + "**\n`" + "█".repeat(share / 10) + "░".repeat(10 - share / 10) + "` " + share + " % (" + option.votes() + ")";
            }).collect(Collectors.joining("\n"));
            Button[] buttons = !poll.open() ? new Button[0] : java.util.stream.IntStream.range(0, poll.options().size()).mapToObj(n -> Button.secondary(
                    "ally:vote:" + poll.id() + ":" + n, (n + 1) + ". " + poll.options().get(n).text())).toArray(Button[]::new);
            show(channel, info.id, key, poll.open() + poll.question() + result + poll.endsAt(), Duration.ZERO, () -> message(embed(channel, info, "📊 " + plain(poll.question()))
                    .setDescription(result + "\n\n" + (poll.open() ? "Läuft bis <t:" + poll.endsAt().getEpochSecond() + ":f>. "
                            + (poll.multiple() ? "Du kannst mehrere Antworten wählen." : "Eine Antwort je Mitglied.") : "Die Umfrage ist beendet.")), null, buttons));
        }
        List<AllianceBoard.Topic> topics = boards.topics(info.id, 0);
        String list = topics.stream().limit(10).map(t -> (t.pinned() ? "📌 " : "• ") + "**" + plain(t.title()) + "** · " + (t.posts() == 1 ? "1 Beitrag" : t.posts() + " Beiträge")
                + ", zuletzt " + (t.lastAuthor() == null ? "" : "von " + plain(t.lastAuthor()) + " ") + "<t:" + t.postedAt().getEpochSecond() + ":R>").collect(Collectors.joining("\n"));
        if (!topics.isEmpty() || known.containsKey(BOARD + ":forum")) {
            show(channel, info.id, BOARD + ":forum", list, Duration.ofMinutes(1), () -> message(embed(channel, info, "🗂️ Forum: neueste Themen")
                    .setDescription(list.isEmpty() ? "Noch keine Themen." : DiscordTickets.cut(list, 4000)), null, play()));
        }
        for (Map.Entry<String, Part> e : known.entrySet()) {
            if (kept.contains(e.getKey()) || budget <= 0) {
                continue;
            }
            // Was nur alt ist, bleibt stehen. Was gelöscht wurde, verschwindet auch hier.
            long id = Long.parseLong(e.getKey().substring(BOARD.length() + 2));
            if (!boards.exists(e.getKey().charAt(BOARD.length() + 1) == 'd', id)) {
                budget--;
                quietly(() -> channel.deleteMessageById(e.getValue().id).complete());
                progress = true;
            }
            forget(info.id, e.getKey());
        }
    }

    private static String people(List<String> names) {
        return names.isEmpty() ? "–" : DiscordTickets.cut(names.stream().map(DiscordAlliances::plain).collect(Collectors.joining(", ")), 1000);
    }

    /** Knopf unter einem Termin oder einer Umfrage. @param id zum Beispiel {@code ally:date:12:YES} */
    String respond(long discordId, long channelId, String id) {
        Long alliance = db.sql("SELECT alliance_id FROM discord_alliance_parts WHERE key = :key AND discord_id = :id").param("key", BOARD)
                .param("id", channelId).query(Long.class).optional().orElse(null);
        Long user = links.ofMember(discordId).map(DiscordLinks.Link::userId).orElse(null);
        if (alliance == null || user == null || memberships.of(user).filter(m -> m.allianceId() == alliance).isEmpty() || banned(user)) {
            return "Das kannst du in diesem Verbund nicht.";
        }
        String[] parts = id.split(":");
        long item = Long.parseLong(parts[2]);
        if (parts[1].equals("date")) {
            AllianceBoard.Answer answer = AllianceBoard.Answer.valueOf(parts[3]);
            boards.answer(user, item, answer);
            return switch (answer) {
                case YES -> "Schön, du bist dabei!";
                case MAYBE -> "Gemerkt: Du kommst vielleicht.";
                case NO -> "Schade, vielleicht beim nächsten Mal.";
            };
        }
        return boards.toggle(user, item, Integer.parseInt(parts[3])) ? "Deine Stimme ist gezählt." : "Deine Stimme ist zurückgenommen.";
    }

    /** Alle freigegebenen Einsätze in einer einzigen Nachricht, die sich selbst aktualisiert. Was fertig ist, fällt heraus. */
    private void missions(TextChannel channel, Info info) {
        String list = MISSIONS + ":list";
        // Früher hatte jeder Einsatz eine eigene Nachricht.
        parts(info.id, MISSIONS + ":").forEach((key, part) -> {
            if (!key.equals(list) && budget-- > 0) {
                quietly(() -> channel.deleteMessageById(part.id).complete());
                forget(info.id, key);
                progress = true;
            }
        });
        List<Shared> all = db.sql("""
                SELECT m.id, CASE WHEN m.call_state IN ('RINGING', 'CLASSIFIED') THEN 'Notruf, noch nicht geklärt' ELSE m.keyword END AS keyword, m.address,
                    m.major, u.name, m.created_at, m.work_ends_at, m.alliance_event_id IS NOT NULL AS event, count(v.id) FILTER (WHERE v.status = 3) AS going,
                    count(v.id) FILTER (WHERE v.status <> 3) AS there, count(DISTINCT v.user_id) AS players
                FROM missions m JOIN users u ON u.id = m.user_id LEFT JOIN vehicles v ON v.current_mission_id = m.id
                WHERE m.alliance_id = :id AND m.state = 'OPEN' GROUP BY m.id, u.name ORDER BY m.major DESC, m.id DESC""").param("id", info.id)
                .query((rs, i) -> new Shared(rs.getLong("id"), rs.getString("keyword"), rs.getString("address"), rs.getBoolean("major"), rs.getString("name"),
                        Sql.instant(rs, "created_at"), Sql.instant(rs, "work_ends_at"), rs.getInt("going"), rs.getInt("there"), rs.getInt("players"),
                        rs.getBoolean("event"))).list();
        // Während eines Events kommt jede Minute einer dazu, dafür reicht die Zahl.
        List<Shared> own = all.stream().filter(m -> !m.event).toList();
        List<Shared> open = own.stream().filter(m -> !m.busy()).toList();
        List<Shared> busy = own.stream().filter(Shared::busy).toList();
        long event = all.stream().filter(m -> m.event && !m.busy()).count();
        String text = section("🔴 Offen", open, "Gerade wartet kein Einsatz auf Hilfe.") + "\n\n" + section("🟡 In Bearbeitung", busy, "Gerade ist niemand unterwegs.")
                + (event == 0 ? "" : "\n\n⚡ Dazu " + (event == 1 ? "wartet ein Einsatz" : "warten " + event + " Einsätze") + " aus dem Verbandsevent.");
        // Kam danach eine Nachricht zu einem Event, rückt die Übersicht wieder ganz nach unten.
        long newest = parts(info.id, EVENTS + ":").values().stream().mapToLong(Part::id).max().orElse(0);
        part(info.id, list).filter(p -> p.id < newest && budget-- > 0).ifPresent(p -> {
            quietly(() -> channel.deleteMessageById(p.id).complete());
            forget(info.id, list);
        });
        int color = !open.isEmpty() ? DiscordEmbeds.OPEN : !busy.isEmpty() ? DiscordEmbeds.BUSY : DiscordEmbeds.GOOD;
        show(channel, info.id, list, text, BUNDLE, () -> message(embed(channel, info, "🚨 Verbandseinsätze").setColor(color).setDescription(text)
                .setFooter("Aktualisiert sich von selbst, fertige Einsätze verschwinden").setTimestamp(Instant.now()), null, play()));
    }

    /** Eine Überschrift mit Anzahl und so vielen Einsätzen, wie Platz haben. Die übrigen stehen als Zahl darunter. */
    private static String section(String title, List<Shared> missions, String none) {
        StringBuilder text = new StringBuilder("### ").append(title).append(" (").append(missions.size()).append(")\n");
        if (missions.isEmpty()) {
            return text.append(none).toString();
        }
        int shown = 0;
        for (Shared mission : missions) {
            String line = line(mission);
            if (text.length() + line.length() > SECTION) {
                break;
            }
            text.append(line);
            shown++;
        }
        int more = missions.size() - shown;
        return text.append(more == 0 ? "" : "… und " + (more == 1 ? "ein weiterer" : more + " weitere") + " im Spiel").toString().strip();
    }

    private static String line(Shared m) {
        String facts = m.busy() ? Stream.of(m.there == 0 ? null : m.there + " vor Ort", m.going == 0 ? null : m.going + " auf Anfahrt",
                        m.players < 2 ? null : m.players + " Spieler", m.endsAt == null ? null : "fertig <t:" + m.endsAt.getEpochSecond() + ":R>")
                .filter(java.util.Objects::nonNull).collect(Collectors.joining(" · "))
                : "von " + plain(m.owner) + " · seit <t:" + m.at.getEpochSecond() + ":R>";
        return (m.major ? "🔥 " : "• ") + "**" + plain(DiscordTickets.cut(m.keyword, 100)) + "**\n" + plain(DiscordTickets.cut(m.address, 120)) + "\n-# " + facts + "\n";
    }

    private Button play() {
        return address.known().map(url -> Button.link(url, "Im Spiel öffnen")).orElse(null);
    }

    private void requests(TextChannel channel, Info info) {
        List<Applicant> open = db.sql("SELECT u.id, u.name, r.message, r.created_at FROM alliance_requests r JOIN users u ON u.id = r.user_id "
                        + "WHERE r.alliance_id = :id AND r.kind = 'APPLICATION' ORDER BY r.created_at LIMIT :limit").param("id", info.id)
                .param("limit", OPEN_REQUESTS).query((rs, i) -> new Applicant(rs.getLong(1), rs.getString(2), rs.getString(3), Sql.instant(rs, "created_at"))).list();
        Set<String> wanted = open.stream().map(a -> REQUESTS + ":" + a.id).collect(Collectors.toSet());
        parts(info.id, REQUESTS + ":").forEach((key, part) -> {
            if (!wanted.contains(key) && budget-- > 0) {
                quietly(() -> channel.deleteMessageById(part.id).complete());
                forget(info.id, key);
                progress = true;
            }
        });
        for (Applicant a : open) {
            show(channel, info.id, REQUESTS + ":" + a.id, a.message + a.at, Duration.ZERO, () -> message(embed(channel, info,
                    "📨 Bewerbung von " + plain(a.name)).setDescription(a.message.isBlank() ? "Ohne Text." : DiscordTickets.cut(plain(a.message), 3900))
                    .setTimestamp(a.at), null, Button.success("ally:yes:" + a.id, "Annehmen"), Button.danger("ally:no:" + a.id, "Ablehnen")));
        }
    }

    /** Bewerbungen sieht nur, wer sie im Spiel bearbeiten darf. */
    private void access(TextChannel channel, long alliance) {
        Set<Long> wanted = new TreeSet<>(db.sql("SELECT h.discord_id FROM discord_alliance_members h JOIN discord_links l ON l.discord_id = h.discord_id "
                + "JOIN alliance_members m ON m.user_id = l.user_id AND m.alliance_id = h.alliance_id JOIN alliance_ranks k ON k.id = m.rank_id "
                + "WHERE h.alliance_id = :id AND h.present AND (k.kind = 'LEADER' OR 'MEMBERS' = ANY(k.rights))").param("id", alliance).query(Long.class).list());
        Part part = part(alliance, REQUESTS).orElseThrow();
        String state = wanted.toString();
        if (part.shown.equals(state)) {
            return;
        }
        long self = channel.getGuild().getSelfMember().getIdLong();
        Set<Long> held = new HashSet<>();
        for (PermissionOverride override : channel.getMemberPermissionOverrides()) {
            if (override.getIdLong() != self && !wanted.contains(override.getIdLong())) {
                override.delete().complete();
            } else {
                held.add(override.getIdLong());
            }
        }
        wanted.stream().filter(id -> !held.contains(id)).forEach(id -> member(channel.getGuild(), id)
                .ifPresent(m -> channel.upsertPermissionOverride(m).setAllowed(READ).complete()));
        save(alliance, REQUESTS, channel.getIdLong(), state);
    }

    /** Knopf unter einer Bewerbung. */
    String decide(long discordId, long channelId, long applicant, boolean accept) {
        Long alliance = db.sql("SELECT alliance_id FROM discord_alliance_parts WHERE key = :key AND discord_id = :id").param("key", REQUESTS)
                .param("id", channelId).query(Long.class).optional().orElse(null);
        Long user = links.ofMember(discordId).map(DiscordLinks.Link::userId).orElse(null);
        if (alliance == null || user == null || memberships.of(user).filter(m -> m.allianceId() == alliance && m.rank().has(Right.MEMBERS)).isEmpty()
                || banned(user)) {
            return "Das kannst du in diesem Verbund nicht.";
        }
        if (accept) {
            alliances.accept(user, applicant);
            return "Angenommen, willkommen im Verbund!";
        }
        alliances.reject(user, applicant);
        return "Die Bewerbung ist abgelehnt.";
    }

    boolean banned(long user) {
        return db.sql("SELECT coalesce(banned_until > now(), false) FROM users WHERE id = :id").param("id", user).query(Boolean.class).single();
    }

    // ---- Auskunft

    /** Link in den Chat des eigenen Verbunds, leer ohne eigenen Bereich oder ohne Zugang. */
    Optional<String> url(long userId) {
        return db.sql("SELECT d.guild_id, p.discord_id FROM alliance_members m JOIN discord_links l ON l.user_id = m.user_id "
                        + "JOIN discord_alliance_members h ON h.discord_id = l.discord_id AND h.alliance_id = m.alliance_id AND h.present "
                        + "JOIN discord_alliances d ON d.alliance_id = m.alliance_id JOIN discord_alliance_parts p ON p.alliance_id = d.alliance_id AND p.key = :key "
                        + "WHERE m.user_id = :user").param("key", CHAT).param("user", userId)
                .query((rs, i) -> "https://discord.com/channels/" + rs.getLong(1) + "/" + rs.getLong(2)).optional();
    }

    /** Verbünde mit eigenem Bereich und solche, die einen bekommen könnten. */
    List<Area> areas(int limit) {
        Alliances rules = settings.options().alliances();
        return db.sql("SELECT * FROM (SELECT a.id, a.name, a.tag, (SELECT count(*) FROM alliance_members m JOIN discord_links l ON l.user_id = m.user_id "
                        + "WHERE m.alliance_id = a.id) AS linked, (SELECT count(*) FROM discord_alliance_members h WHERE h.alliance_id = a.id AND h.present) "
                        + "AS present, d.created_at AS since FROM alliances a LEFT JOIN discord_alliances d ON d.alliance_id = a.id) x "
                        + "ORDER BY since IS NULL, linked DESC, lower(name) LIMIT :limit").param("limit", limit)
                .query((rs, i) -> new Area(rs.getLong("id"), rs.getString("name"), rs.getString("tag"), rs.getInt("linked"), rs.getInt("present"),
                        Sql.instant(rs, "since"), rs.getObject("since") != null ? null : reason(rules, rs.getLong("id")))).list();
    }

    // ---- Nachrichten

    /** Schickt die Nachricht oder ändert die vorhandene, sobald sich {@code state} ändert. */
    private void show(TextChannel channel, long alliance, String key, String state, Duration pause, Supplier<MessageCreateData> content) {
        // Der Vergleich in news() kennt nur den Text.
        String print = print(key.startsWith(NEWS) ? state : state + icons.mark(channel.getGuild()));
        Part part = part(alliance, key).orElse(null);
        if (part != null && (part.shown.equals(print) || part.at.plus(pause).isAfter(Instant.now())) || budget-- <= 0) {
            return;
        }
        long id = part == null ? 0 : part.id;
        if (id != 0) {
            try {
                channel.editMessageById(id, MessageEditData.fromCreateData(content.get())).complete();
            } catch (ErrorResponseException e) {
                if (e.getErrorResponse() != ErrorResponse.UNKNOWN_MESSAGE) {
                    throw e;
                }
                id = 0;
            }
        }
        if (id == 0) {
            id = channel.sendMessage(content.get()).complete().getIdLong();
        }
        save(alliance, key, id, print);
        progress = true;
    }

    private static String print(String text) {
        return UUID.nameUUIDFromBytes(text.getBytes(StandardCharsets.UTF_8)).toString();
    }

    private static EmbedBuilder embed(TextChannel channel, Info info, String title) {
        return DiscordEmbeds.of(channel.getJDA().getSelfUser(), info.rgb).setTitle(DiscordTickets.cut(title, 250));
    }

    private static MessageCreateData message(EmbedBuilder embed, String mention, Button... buttons) {
        MessageCreateBuilder result = new MessageCreateBuilder().addEmbeds(embed.build())
                .setAllowedMentions(mention == null ? Set.of() : Set.of(Message.MentionType.ROLE));
        if (mention != null) {
            result.setContent(mention);
        }
        List<Button> shown = java.util.Arrays.stream(buttons).filter(java.util.Objects::nonNull).toList();
        // Discord nimmt fünf Knöpfe je Reihe.
        for (int i = 0; i < shown.size(); i += 5) {
            result.addComponents(ActionRow.of(shown.subList(i, Math.min(i + 5, shown.size()))));
        }
        return result.build();
    }

    /** Mit Logo und auf Wunsch Banner. Die Bilder hängen an der Nachricht, denn Discord erreicht das Spiel nicht immer. */
    private MessageCreateData pictured(Info info, EmbedBuilder embed, boolean banner, String mention, Button... buttons) {
        List<FileUpload> files = new ArrayList<>();
        attach(files, info.logo, "logo").ifPresent(embed::setThumbnail);
        if (banner) {
            attach(files, info.banner, "banner").ifPresent(embed::setImage);
        }
        return MessageCreateBuilder.from(message(embed, mention, buttons)).addFiles(files).build();
    }

    private Optional<String> attach(List<FileUpload> files, UUID image, String name) {
        return image == null ? Optional.empty() : images.file(image).map(file -> {
            String full = name + "." + file.mediaType().substring(file.mediaType().indexOf('/') + 1);
            files.add(FileUpload.fromData(file.data(), full));
            return "attachment://" + full;
        });
    }

    /** Ohne Wirkung auf die Darstellung, auch keine Links mit falscher Aufschrift. */
    static String plain(String text) {
        // Stünde davor schon ein Backslash, höbe er den eigenen wieder auf.
        return MarkdownSanitizer.escape(text).replaceAll("(\\\\*)\\[", "$1$1\\\\[");
    }

    private static String number(long value) {
        return String.format(Locale.GERMANY, "%,d", value);
    }

    // ---- Gemerktes

    private Optional<Info> info(long alliance) {
        return db.sql("SELECT a.*, (SELECT i.id FROM alliance_images i WHERE i.alliance_id = a.id AND i.kind = 'LOGO') AS logo, "
                        + "(SELECT i.id FROM alliance_images i WHERE i.alliance_id = a.id AND i.kind = 'BANNER') AS banner FROM alliances a WHERE a.id = :id")
                .param("id", alliance).query((rs, i) -> new Info(rs.getLong("id"), rs.getString("name"), rs.getString("tag"), rs.getString("rules"),
                        rs.getString("notice"), rs.getString("motto"), rs.getLong("treasury"), rs.getInt("tax_percent"),
                        // Schwarz heißt bei Discord „keine Farbe“.
                        Math.max(1, Integer.parseInt(rs.getString("color").substring(1), 16)), rs.getObject("logo", UUID.class),
                        rs.getObject("banner", UUID.class))).optional();
    }

    Optional<Long> channel(long alliance, String key) {
        return part(alliance, key).map(Part::id);
    }

    private Optional<Part> part(long alliance, String key) {
        return db.sql("SELECT * FROM discord_alliance_parts WHERE alliance_id = :id AND key = :key").param("id", alliance).param("key", key)
                .query(DiscordAlliances::part).optional();
    }

    private Map<String, Part> parts(long alliance) {
        return parts(alliance, "");
    }

    private Map<String, Part> parts(long alliance, String prefix) {
        Map<String, Part> result = new LinkedHashMap<>();
        db.sql("SELECT * FROM discord_alliance_parts WHERE alliance_id = :id AND starts_with(key, :prefix) ORDER BY key").param("id", alliance)
                .param("prefix", prefix).query(rs -> {
                    result.put(rs.getString("key"), part(rs, 0));
                });
        return result;
    }

    private static Part part(ResultSet rs, int row) throws SQLException {
        return new Part(rs.getLong("discord_id"), rs.getString("shown"), Sql.instant(rs, "changed_at"));
    }

    private void save(long alliance, String key, long id, String shown) {
        db.sql("INSERT INTO discord_alliance_parts (alliance_id, key, discord_id, shown) VALUES (:alliance, :key, :id, :shown) "
                        + "ON CONFLICT (alliance_id, key) DO UPDATE SET discord_id = excluded.discord_id, shown = excluded.shown, changed_at = now()")
                .param("alliance", alliance).param("key", key).param("id", id).param("shown", shown).update();
    }

    /** Mit einem Kanal sind auch seine Nachrichten weg. */
    private void forget(long alliance, String key) {
        db.sql("DELETE FROM discord_alliance_parts WHERE alliance_id = :id AND (key = :key OR starts_with(key, :key || ':'))")
                .param("id", alliance).param("key", key).update();
    }
}
