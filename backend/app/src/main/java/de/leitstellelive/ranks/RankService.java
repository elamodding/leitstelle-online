package de.leitstellelive.ranks;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.WorldChanged;
import de.leitstellelive.users.Role;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ränge der Spieler und Namen der Teamränge. Punkte bringt jede Vergütung aus Einsätzen und Transporten, ausgegebene Credits kosten
 * nie einen Rang.
 */
@Service
public class RankService {

    /**
     * @param id     0 oder {@code null} bei neuen Rängen
     * @param points ab so vielen Punkten
     * @param reward  einmalige Prämie beim ersten Erreichen, in Credits
     * @param discord ob es dafür eine Rolle auf Discord gibt. Sonst trägt man dort die des nächstniedrigeren Rangs mit Rolle
     */
    public record Rank(Long id, String name, String icon, String color, long points, long reward, boolean discord) {
    }

    public record StaffRank(Role role, String name, String color) {

        /** Bereich des Teams, zum Gruppieren in Listen. */
        @JsonProperty
        public String area() {
            return role.area().label();
        }
    }

    /** Diese Buchungen zählen als Punkte. */
    private static final Set<String> EARNED = Set.of("mission", "person");
    private static final int MAX = 100;
    /** Discord erlaubt 250 Rollen für alles zusammen, auch Verbünde und Team brauchen welche. */
    private static final int MAX_ROLES = 60;
    private static final long MAX_POINTS = 1_000_000_000_000L;
    private static final long MAX_REWARD = 100_000_000L;
    private static final String COLOR = "#[0-9A-Fa-f]{6}";

    /** Nummer des Rangs eines Kontos mit dem Tabellennamen {@code u}. */
    public static final String SQL =
            "(SELECT pr.id FROM player_ranks pr WHERE pr.points <= u.rank_points ORDER BY pr.points DESC LIMIT 1)";
    /** Nummer des Rangs, dessen Rolle ein Konto mit dem Tabellennamen {@code u} auf Discord trägt, 0 ohne. */
    public static final String ROLE =
            "coalesce((SELECT pr.id FROM player_ranks pr WHERE pr.discord AND pr.points <= u.rank_points ORDER BY pr.points DESC LIMIT 1), 0)";
    /** Liegt das Konto {@code u} zwischen den Rängen {@code %1$s} und {@code %2$s}? Leere Grenzen sind offen, ein gestrichener Rang trifft niemanden. */
    private static final String BETWEEN = "(%1$s IS NULL OR u.rank_points >= (SELECT rf.points FROM player_ranks rf WHERE rf.id = %1$s)) "
            + "AND (%2$s IS NULL OR EXISTS (SELECT 1 FROM player_ranks rx WHERE rx.id = %2$s) AND NOT EXISTS (SELECT 1 FROM player_ranks rn "
            + "JOIN player_ranks rt ON rt.id = %2$s WHERE rn.points > rt.points AND rn.points <= u.rank_points))";

    /** Der höchste Rang unter {@code %s}, der bleibt, sonst der niedrigste überhaupt. */
    private static final String LOWER = "(SELECT n.id FROM player_ranks n, player_ranks o WHERE o.id = %s AND n.id NOT IN (:gone) "
            + "ORDER BY n.points <= o.points DESC, abs(n.points - o.points) LIMIT 1)";

    private final JdbcClient db;
    private final ApplicationEventPublisher events;

    RankService(JdbcClient db, ApplicationEventPublisher events) {
        this.db = db;
        this.events = events;
    }

    /** Bedingung für Konten mit dem Tabellennamen {@code u}, die Grenzen gehören dazu. */
    public static String between(String from, String to) {
        return BETWEEN.formatted(from, to);
    }

    /** Mindestens eine Grenze, beide vorhanden, und die untere liegt nicht über der oberen. */
    public void requireRange(Long from, Long to) {
        if (from == null && to == null) {
            throw ApiException.badRequest("Wähle, ab oder bis zu welchem Rang es gilt.");
        }
        Map<Long, Long> known = new HashMap<>();
        all().forEach(r -> known.put(r.id, r.points));
        if (from != null && !known.containsKey(from) || to != null && !known.containsKey(to)) {
            throw ApiException.conflict("Diesen Rang gibt es nicht mehr. Lade die Seite neu.");
        }
        if (from != null && to != null && known.get(from) > known.get(to)) {
            throw ApiException.badRequest("Der untere Rang liegt über dem oberen.");
        }
    }

    public static long points(long amount, String refType) {
        return amount > 0 && refType != null && EARNED.contains(refType) ? amount : 0;
    }

    /** Vom niedrigsten zum höchsten. */
    public List<Rank> all() {
        return db.sql("SELECT id, name, icon, color, points, reward, discord FROM player_ranks ORDER BY points").query(Rank.class).list();
    }

    public Optional<Rank> of(long userId) {
        return db.sql("SELECT r.id, r.name, r.icon, r.color, r.points, r.reward, r.discord FROM users u JOIN player_ranks r ON r.id = " + SQL
                + " WHERE u.id = :id").param("id", userId).query(Rank.class).optional();
    }

    /** Ränge, die dieses Konto eben zum ersten Mal erreicht hat. Die Zeile des Kontos muss gesperrt sein, sonst gäbe es Prämien doppelt. */
    @Transactional(propagation = Propagation.MANDATORY)
    public List<Rank> claim(long userId) {
        List<Rank> fresh = db.sql("SELECT r.id, r.name, r.icon, r.color, r.points, r.reward, r.discord FROM users u JOIN player_ranks r "
                        + "ON r.points > u.rank_rewarded AND r.points <= u.rank_points WHERE u.id = :id ORDER BY r.points")
                .param("id", userId).query(Rank.class).list();
        db.sql("UPDATE users SET rank_rewarded = rank_points WHERE id = :id AND rank_rewarded < rank_points").param("id", userId).update();
        return fresh;
    }

    /** Wie viele Spieler gerade welchen Rang haben. */
    public Map<Long, Long> players() {
        Map<Long, Long> result = new HashMap<>();
        db.sql("SELECT x.id, count(*) AS players FROM (SELECT " + SQL + " AS id FROM users u WHERE NOT u.social) x GROUP BY x.id")
                .query(rs -> {
                    result.put(rs.getLong(1), rs.getLong(2));
                });
        return result;
    }

    /** Ersetzt die ganze Liste. Ankündigungen und laufende Nachrichten an einen gestrichenen Rang gelten danach für den nächstniedrigeren. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void save(List<Rank> ranks) {
        save(ranks, null);
    }

    /** @param loaded Stand, von dem die Änderung ausgeht. Hat ihn inzwischen jemand geändert, ginge das sonst still verloren. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void save(List<Rank> ranks, List<Rank> loaded) {
        check(ranks);
        db.sql("SELECT id FROM player_ranks FOR UPDATE").query(Long.class).list();
        List<Rank> before = all();
        if (loaded != null && !loaded.equals(before)) {
            throw ApiException.conflict("Die Liste der Ränge hat sich inzwischen geändert. Lade die Seite neu.");
        }
        Set<Long> known = new HashSet<>(before.stream().map(Rank::id).toList());
        Set<Long> kept = new HashSet<>();
        for (Rank rank : ranks) {
            boolean exists = rank.id != null && rank.id != 0;
            if (exists && (!known.contains(rank.id) || !kept.add(rank.id))) {
                throw ApiException.conflict("Die Liste der Ränge hat sich inzwischen geändert. Lade die Seite neu.");
            }
            var statement = exists
                    ? db.sql("UPDATE player_ranks SET name = :name, icon = :icon, color = :color, points = :points, reward = :reward, discord = :discord "
                            + "WHERE id = :id").param("id", rank.id)
                    : db.sql("INSERT INTO player_ranks (name, icon, color, points, reward, discord) VALUES (:name, :icon, :color, :points, :reward, :discord)");
            statement.param("name", rank.name.trim()).param("icon", rank.icon.trim()).param("color", rank.color.toUpperCase(Locale.ROOT))
                    .param("points", rank.points).param("reward", rank.reward).param("discord", rank.discord).update();
        }
        remove(before.stream().map(Rank::id).filter(id -> !kept.contains(id)).toList());
        events.publishEvent(new WorldChanged());
    }

    /** Vorher muss die neue Liste schon da sein, denn Ankündigungen brauchen einen Rang, den es noch gibt. */
    private void remove(List<Long> gone) {
        if (gone.isEmpty()) {
            return;
        }
        for (String table : List.of("announcements", "popups")) {
            for (String column : List.of("rank_from", "rank_to")) {
                db.sql("UPDATE " + table + " a SET " + column + " = " + LOWER.formatted("a." + column) + " WHERE " + column + " IN (:gone)").param("gone", gone).update();
            }
        }
        for (String key : List.of("rankFrom", "rankTo")) {
            String value = "CAST(b.request_json ->> '" + key + "' AS bigint)";
            db.sql("UPDATE bulk_actions b SET request_json = jsonb_set(request_json, '{" + key + "}', to_jsonb(" + LOWER.formatted(value)
                    + ")) WHERE finished_at IS NULL AND " + value + " IN (:gone)").param("gone", gone).update();
        }
        db.sql("DELETE FROM player_ranks WHERE id IN (:gone)").param("gone", gone).update();
    }

    /** Alles wie ausgeliefert. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void restore() {
        Map<Long, Long> known = all().stream().collect(Collectors.toMap(Rank::points, Rank::id));
        db.sql("SELECT default_player_ranks()").query((rs, i) -> 0).list();
        List<Rank> fresh = all().stream().filter(r -> !known.containsValue(r.id)).toList();
        db.sql("DELETE FROM player_ranks WHERE id IN (:ids)").param("ids", fresh.stream().map(Rank::id).toList()).update();
        // Ein Rang mit derselben Schwelle behält seine Nummer, damit Zielgruppen und Rollen auf Discord weiter passen. Den Rest regelt remove.
        List<Rank> wanted = new ArrayList<>();
        for (Rank r : fresh) {
            wanted.add(new Rank(known.get(r.points), r.name, r.icon, r.color, r.points, r.reward, r.discord));
        }
        save(wanted);
    }

    private static void check(List<Rank> ranks) {
        if (ranks.size() < 2 || ranks.size() > MAX) {
            throw ApiException.badRequest("Es gibt 2 bis " + MAX + " Ränge.");
        }
        if (ranks.stream().filter(Rank::discord).count() > MAX_ROLES) {
            throw ApiException.badRequest("Höchstens " + MAX_ROLES + " Ränge haben eine Rolle auf Discord.");
        }
        Set<String> names = new HashSet<>();
        Set<Long> points = new HashSet<>();
        for (Rank r : ranks) {
            requireText(r.name, 40, "Jeder Rang hat einen Namen mit höchstens 40 Zeichen.");
            requireText(r.icon, 8, "Jeder Rang hat ein Symbol, am besten ein einzelnes Emoji.");
            requireColor(r.color);
            if (!names.add(r.name.trim().toLowerCase(Locale.GERMAN))) {
                throw ApiException.badRequest("Den Rang „" + r.name.trim() + "“ gibt es doppelt.");
            }
            if (r.points < 0 || r.points > MAX_POINTS || !points.add(r.points)) {
                throw ApiException.badRequest("Jeder Rang braucht eine eigene Punktzahl, „" + r.name.trim() + "“ passt nicht.");
            }
            if (r.reward < 0 || r.reward > MAX_REWARD) {
                throw ApiException.badRequest("Die Prämie von „" + r.name.trim() + "“ ist zu hoch oder negativ.");
            }
        }
        if (!points.contains(0L)) {
            throw ApiException.badRequest("Der erste Rang beginnt bei 0 Punkten.");
        }
    }

    private static void requireText(String text, int max, String message) {
        if (text == null || text.isBlank() || text.trim().length() > max || text.chars().anyMatch(Character::isISOControl)) {
            throw ApiException.badRequest(message);
        }
    }

    private static void requireColor(String color) {
        if (color == null || !color.matches(COLOR)) {
            throw ApiException.badRequest("Die Farbe sieht so aus: #E3141B.");
        }
    }

    /** Teamränge mit den Namen und Farben dieses Servers, von unten nach oben, ohne den Spieler. */
    public List<StaffRank> staff() {
        Map<Role, StaffRank> own = new EnumMap<>(Role.class);
        db.sql("SELECT role, name, color FROM staff_ranks").query(StaffRank.class).list().forEach(r -> own.put(r.role, r));
        List<StaffRank> result = new ArrayList<>();
        for (Role role : Role.values()) {
            if (role.isStaff()) {
                result.add(own.getOrDefault(role, new StaffRank(role, role.label(), role.color())));
            }
        }
        return result;
    }

    public StaffRank staff(Role role) {
        return staff().stream().filter(r -> r.role == role).findFirst()
                .orElseThrow(() -> ApiException.badRequest("Dieser Rang gehört nicht zum Team."));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public StaffRank saveStaff(Role role, String name, String color) {
        requireText(name, 40, "Der Name hat 1 bis 40 Zeichen.");
        requireColor(color);
        staff(role);
        if (staff().stream().anyMatch(r -> r.role != role && r.name.equalsIgnoreCase(name.trim()))) {
            throw ApiException.conflict("Einen Teamrang mit diesem Namen gibt es schon.");
        }
        StaffRank value = new StaffRank(role, name.trim(), color.toUpperCase(Locale.ROOT));
        if (value.name.equals(role.label()) && value.color.equals(role.color())) {
            db.sql("DELETE FROM staff_ranks WHERE role = :role").param("role", role.name()).update();
        } else {
            db.sql("INSERT INTO staff_ranks (role, name, color) VALUES (:role, :name, :color) "
                            + "ON CONFLICT (role) DO UPDATE SET name = excluded.name, color = excluded.color")
                    .param("role", role.name()).param("name", value.name).param("color", value.color).update();
        }
        events.publishEvent(new WorldChanged());
        return value;
    }
}
