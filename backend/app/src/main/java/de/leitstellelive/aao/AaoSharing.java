package de.leitstellelive.aao;

import com.fasterxml.jackson.core.type.TypeReference;
import de.leitstellelive.aao.AaoService.Item;
import de.leitstellelive.aao.AaoService.Kind;
import de.leitstellelive.aao.AaoService.Preset;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.AaoChanged;
import de.leitstellelive.core.GameEvents.AllianceMembersRemoved;
import de.leitstellelive.core.GameEvents.FriendshipEnded;
import de.leitstellelive.core.Json;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.IntStream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Freigegebene AAO-Vorlagen. Andere übernehmen sie als eigene Kopie oder folgen ihr: Dann kommen spätere Änderungen von selbst an,
 * nur Taste, Gruppe und das Verhalten beim Auswählen bleiben ihre eigenen.
 */
@Service
public class AaoSharing {

    /** @param followed der Spieler folgt dieser Vorlage schon */
    public record SharedPreset(long id, String name, String color, List<Item> items, String folder, List<String> words, List<String> orgs,
                               boolean fillUp, long ownerId, String owner, boolean friend, boolean followed) {
    }

    private static final int MAX_SHOWN = 1000;
    private static final TypeReference<List<Item>> ITEMS = new TypeReference<>() {
    };
    private static final String FRIENDS = "EXISTS (SELECT 1 FROM friendships f WHERE f.accepted_at IS NOT NULL "
            + "AND (f.from_id, f.to_id) IN ((p.user_id, %1$s), (%1$s, p.user_id)))";
    /** Ob der Spieler die Vorlage {@code p} sehen darf. */
    private static final String VISIBLE = "(p.user_id <> %1$s AND p.share <> 'none' AND p.source_id IS NULL "
            + "AND EXISTS (SELECT 1 FROM users o WHERE o.id = p.user_id AND o.session_owner_id IS NULL) "
            + "AND (EXISTS (SELECT 1 FROM alliance_members a JOIN alliance_members b ON b.alliance_id = a.alliance_id WHERE a.user_id = p.user_id AND b.user_id = %1$s) "
            + "OR (p.share = 'friends' AND " + FRIENDS + ")))";

    private final JdbcClient db;
    private final Json json;
    private final AaoService aao;
    private final ApplicationEventPublisher events;

    AaoSharing(JdbcClient db, Json json, AaoService aao, ApplicationEventPublisher events) {
        this.db = db;
        this.json = json;
        this.aao = aao;
        this.events = events;
    }

    public List<SharedPreset> visibleTo(long userId) {
        return read(userId, "", List.of(0L));
    }

    private List<SharedPreset> read(long userId, String condition, List<Long> ids) {
        return db.sql("SELECT p.id, p.name, p.color, p.requirements_json, p.folder, p.words, p.orgs, p.fill_up, u.id, u.name, " + FRIENDS.formatted(":user")
                        + ", EXISTS (SELECT 1 FROM aao_presets mine WHERE mine.user_id = :user AND mine.source_id = p.id) "
                        + "FROM aao_presets p JOIN users u ON u.id = p.user_id WHERE " + VISIBLE.formatted(":user") + condition
                        + " ORDER BY lower(u.name), u.id, p.sort, p.id LIMIT " + MAX_SHOWN)
                .param("user", userId).param("ids", ids).query((rs, i) -> new SharedPreset(rs.getLong(1), rs.getString(2), rs.getString(3),
                        withoutStations(json.read(rs.getString(4), ITEMS)), rs.getString(5), List.of((String[]) rs.getArray(6).getArray()),
                        List.of((String[]) rs.getArray(7).getArray()), rs.getBoolean(8), rs.getLong(9), rs.getString(10), rs.getBoolean(11),
                        rs.getBoolean(12))).list();
    }

    /** @param follow spätere Änderungen des Besitzers übernehmen, sonst entsteht eine unabhängige Kopie */
    @Transactional
    public List<Preset> adopt(long userId, List<Long> ids, boolean follow) {
        aao.lock(userId);
        List<Long> wanted = ids.stream().distinct().toList();
        // Ändert der Besitzer die Vorlage gerade, warten wir. Sonst ginge seine Änderung am neuen Eintrag vorbei.
        db.sql("SELECT id FROM aao_presets WHERE id IN (:ids) ORDER BY id FOR SHARE").param("ids", wanted).query(Long.class).list();
        List<SharedPreset> shared = read(userId, " AND p.id IN (:ids)", wanted);
        if (shared.size() != wanted.size()) {
            throw ApiException.notFound("Eine dieser Vorlagen ist nicht mehr freigegeben.");
        }
        List<Preset> own = aao.ofUser(userId);
        List<SharedPreset> fresh = shared.stream().filter(p -> !follow || !p.followed()).toList();
        if (own.size() + fresh.size() > AaoService.MAX_PRESETS) {
            throw ApiException.conflict("Mehr als " + AaoService.MAX_PRESETS + " Vorlagen sind nicht möglich. Du hast noch Platz für "
                    + Math.max(0, AaoService.MAX_PRESETS - own.size()) + ".");
        }
        List<Integer> keys = new ArrayList<>(IntStream.rangeClosed(1, 9).boxed().toList());
        keys.removeAll(own.stream().map(Preset::hotkey).filter(Objects::nonNull).toList());
        for (SharedPreset p : fresh) {
            db.sql("INSERT INTO aao_presets (user_id, name, hotkey, color, requirements_json, folder, words, orgs, fill_up, source_id, sort) "
                            + "VALUES (:user, :name, :hotkey, :color, :items::jsonb, :folder, :words, :orgs, :fillUp, :source, "
                            + "(SELECT coalesce(max(sort), 0) + 1 FROM aao_presets WHERE user_id = :user))")
                    .param("user", userId).param("name", p.name()).param("hotkey", keys.isEmpty() ? null : keys.remove(0)).param("color", p.color())
                    .param("items", json.write(p.items())).param("folder", p.folder()).param("words", p.words().toArray(String[]::new))
                    .param("orgs", p.orgs().toArray(String[]::new)).param("fillUp", p.fillUp()).param("source", follow ? p.id() : null).update();
        }
        events.publishEvent(new AaoChanged(userId));
        return aao.ofUser(userId);
    }

    /** Wer sehen kann, was der Spieler freigibt. */
    public List<Long> audience(long userId) {
        return db.sql("SELECT b.user_id FROM alliance_members a JOIN alliance_members b ON b.alliance_id = a.alliance_id WHERE a.user_id = :user AND b.user_id <> :user "
                        + "UNION SELECT CASE WHEN from_id = :user THEN to_id ELSE from_id END FROM friendships WHERE accepted_at IS NOT NULL AND :user IN (from_id, to_id)")
                .param("user", userId).query(Long.class).list();
    }

    /** Gibt den neuen Stand an alle weiter, die der Vorlage folgen. Wer sie nicht mehr sehen darf, behält seinen Stand als eigene Vorlage. */
    static List<Long> passOn(JdbcClient db, Json json, long id, List<Item> items) {
        lockFollowers(db, id);
        List<Long> changed = new ArrayList<>(db.sql("UPDATE aao_presets c SET name = p.name, color = p.color, requirements_json = :items::jsonb, words = p.words, orgs = p.orgs "
                        + "FROM aao_presets p WHERE p.id = :id AND c.source_id = p.id AND " + VISIBLE.formatted("c.user_id") + " RETURNING c.user_id")
                .param("items", json.write(withoutStations(items))).param("id", id).query(Long.class).list());
        changed.addAll(db.sql("UPDATE aao_presets c SET source_id = NULL FROM aao_presets p WHERE p.id = :id AND c.source_id = p.id AND NOT " + VISIBLE.formatted("c.user_id")
                + " RETURNING c.user_id").param("id", id).query(Long.class).list());
        return changed;
    }

    /** Überall in derselben Reihenfolge, sonst warten zwei Änderungen aufeinander. @return die Spieler, die der Vorlage folgen */
    static List<Long> lockFollowers(JdbcClient db, long id) {
        return db.sql("SELECT user_id FROM aao_presets WHERE source_id = :id ORDER BY id FOR UPDATE").param("id", id).query(Long.class).list();
    }

    @EventListener
    void on(AllianceMembersRemoved e) {
        detach(e.userIds());
    }

    @EventListener
    void on(FriendshipEnded e) {
        detach(e.userIds());
    }

    /** Wer eine Vorlage nicht mehr sehen darf, behält seinen Stand als eigene. */
    private void detach(Set<Long> users) {
        // Immer in derselben Reihenfolge sperren, sonst warten zwei Austritte aufeinander.
        if (db.sql("SELECT c.id FROM aao_presets c JOIN aao_presets p ON p.id = c.source_id WHERE c.user_id IN (:users) OR p.user_id IN (:users) ORDER BY c.id FOR UPDATE OF c")
                .param("users", users).query(Long.class).list().isEmpty()) {
            return;
        }
        db.sql("UPDATE aao_presets c SET source_id = NULL FROM aao_presets p WHERE c.source_id = p.id AND (c.user_id IN (:users) OR p.user_id IN (:users)) AND NOT "
                        + VISIBLE.formatted("c.user_id") + " RETURNING c.user_id").param("users", users).query(Long.class).list().stream().distinct()
                .forEach(u -> events.publishEvent(new AaoChanged(u)));
    }

    /** Vor dem Löschen eines Kontos. @return wer seinen Vorlagen gefolgt ist */
    public static List<Long> release(JdbcClient db, long owner) {
        AaoService.lock(db, owner);
        db.sql("SELECT c.id FROM aao_presets c JOIN aao_presets p ON p.id = c.source_id WHERE p.user_id = :owner ORDER BY c.id FOR UPDATE OF c")
                .param("owner", owner).query(Long.class).list();
        return db.sql("UPDATE aao_presets c SET source_id = NULL FROM aao_presets p WHERE c.source_id = p.id AND p.user_id = :owner RETURNING c.user_id")
                .param("owner", owner).query(Long.class).list().stream().distinct().toList();
    }

    /** Die Wachen des Besitzers haben andere nicht. Was sich nur darin unterschied, wird zusammengezählt. */
    static List<Item> withoutStations(List<Item> items) {
        Map<Set<Kind>, Item> result = new LinkedHashMap<>();
        for (Item item : items) {
            result.merge(Set.copyOf(item.kinds()), new Item(item.kind(), item.key(), item.count(), item.or(), null),
                    (a, b) -> new Item(a.kind(), a.key(), Math.min(50, a.count() + b.count()), a.or(), null));
        }
        return List.copyOf(result.values());
    }
}
