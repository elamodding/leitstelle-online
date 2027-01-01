package de.leitstellelive.players;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.FriendsChanged;
import de.leitstellelive.core.GameEvents.FriendshipEnded;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.realtime.Presence;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Freundesliste, unabhängig vom Verbund. */
@Service
@ConditionalOnWebApplication
public class FriendService {

    public enum State { FRIEND, INCOMING, OUTGOING }

    /** @param online   {@code null}, wenn der Spieler nicht zeigt, ob er im Spiel ist @param lastSeen ebenso */
    public record Friend(long userId, String name, long points, String alliance, State state, Boolean online, Instant lastSeen, Instant since) {
    }

    private static final int MAX = 200;
    private static final int MAX_REQUESTS = 30;

    private final JdbcClient db;
    private final GameSettings settings;
    private final Presence presence;
    private final ApplicationEventPublisher events;

    FriendService(JdbcClient db, GameSettings settings, Presence presence, ApplicationEventPublisher events) {
        this.db = db;
        this.settings = settings;
        this.presence = presence;
        this.events = events;
    }

    /** Erst Anfragen, dann Freunde, wer online ist zuerst. */
    public List<Friend> of(long userId) {
        Set<Long> online = presence.online();
        return db.sql("""
                        SELECT u.id, u.name, u.rank_points, a.tag, f.from_id = :user AS mine, f.accepted_at, f.created_at, u.last_seen,
                               coalesce((u.settings_json ->> 'showOnline')::boolean, true) AS visible
                        FROM friendships f JOIN users u ON u.id = CASE WHEN f.from_id = :user THEN f.to_id ELSE f.from_id END
                            LEFT JOIN alliance_members m ON m.user_id = u.id LEFT JOIN alliances a ON a.id = m.alliance_id
                        WHERE :user IN (f.from_id, f.to_id) ORDER BY lower(u.name)""")
                .param("user", userId).query((rs, i) -> {
                    State state = rs.getTimestamp("accepted_at") != null ? State.FRIEND : rs.getBoolean("mine") ? State.OUTGOING : State.INCOMING;
                    // Eine offene Anfrage verrät noch nichts.
                    boolean shown = state == State.FRIEND && rs.getBoolean("visible");
                    return new Friend(rs.getLong("id"), rs.getString("name"), rs.getLong("rank_points"), rs.getString("tag"), state,
                            shown ? online.contains(rs.getLong("id")) : null, shown ? Sql.instant(rs, "last_seen") : null,
                            Sql.instant(rs, state == State.FRIEND ? "accepted_at" : "created_at"));
                }).list().stream().sorted(java.util.Comparator.comparing((Friend f) -> f.state != State.INCOMING).thenComparing(f -> !Boolean.TRUE.equals(f.online))).toList();
    }

    @Transactional
    public void ask(long userId, String name) {
        ask(userId, db.sql("SELECT id FROM users WHERE lower(name) = lower(:name) AND session_owner_id IS NULL").param("name", name.strip()).query(Long.class).optional()
                .orElseThrow(FriendService::unknown));
    }

    /** Hat der andere schon gefragt, sind beide danach Freunde. */
    @Transactional
    public void ask(long userId, long other) {
        if (!settings.getBoolean("feature.friends")) {
            throw ApiException.conflict("Die Freundesliste ist derzeit abgeschaltet.");
        }
        if (db.sql("SELECT session_owner_id IS NOT NULL FROM users WHERE id = :id").param("id", userId).query(Boolean.class).single()) {
            throw ApiException.conflict("In einer temporären Sitzung gibt es keine Freundschaftsanfragen.");
        }
        if (other == userId) {
            throw ApiException.badRequest("Du bist schon dein eigener Freund.");
        }
        record Pair(boolean mine, boolean accepted) {
        }
        Pair pair = db.sql("SELECT from_id = :user, accepted_at IS NOT NULL FROM friendships WHERE (from_id, to_id) IN ((:user, :other), (:other, :user)) FOR UPDATE")
                .param("user", userId).param("other", other).query((rs, i) -> new Pair(rs.getBoolean(1), rs.getBoolean(2))).optional().orElse(null);
        if (pair != null) {
            if (!pair.mine && !pair.accepted) {
                accept(userId, other);
                return;
            }
            throw ApiException.conflict(pair.accepted ? "Ihr seid schon befreundet." : "Deine Anfrage ist noch offen.");
        }
        // Wer jemanden im Chat ignoriert, will auch keine Anfragen von ihm. Der Fragende erfährt das nicht.
        Boolean ignored = db.sql("SELECT EXISTS (SELECT 1 FROM ignored_players i WHERE i.user_id = u.id AND i.ignored_id = :user) FROM users u "
                        + "WHERE u.id = :other AND u.session_owner_id IS NULL").param("user", userId).param("other", other).query(Boolean.class).optional()
                .orElseThrow(FriendService::unknown);
        requireRoom(userId);
        if (db.sql("SELECT count(*) FROM friendships WHERE from_id = :user AND accepted_at IS NULL").param("user", userId).query(Integer.class).single() >= MAX_REQUESTS) {
            throw ApiException.conflict("Du hast schon " + MAX_REQUESTS + " offene Anfragen. Warte erst auf Antworten.");
        }
        if (ignored) {
            throw ApiException.conflict("Dieser Spieler nimmt keine Anfragen an.");
        }
        try {
            db.sql("INSERT INTO friendships (from_id, to_id) VALUES (:user, :other)").param("user", userId).param("other", other).update();
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("Ihr habt euch gerade gegenseitig gefragt. Nimm die Anfrage einfach an.");
        }
        changed(userId, other, db.sql("SELECT name FROM users WHERE id = :id").param("id", userId).query(String.class).single());
    }

    @Transactional
    public void accept(long userId, long other) {
        requireRoom(userId);
        requireRoom(other);
        if (db.sql("UPDATE friendships SET accepted_at = now() WHERE from_id = :other AND to_id = :user AND accepted_at IS NULL").param("user", userId)
                .param("other", other).update() == 0) {
            throw ApiException.notFound("Diese Anfrage gibt es nicht mehr.");
        }
        changed(userId, other, null);
    }

    /** Beendet eine Freundschaft, lehnt ab oder zieht die eigene Anfrage zurück. */
    @Transactional
    public void remove(long userId, long other) {
        if (db.sql("DELETE FROM friendships WHERE (from_id, to_id) IN ((:user, :other), (:other, :user))").param("user", userId).param("other", other).update() > 0) {
            changed(userId, other, null);
            events.publishEvent(new FriendshipEnded(Set.of(userId, other)));
        }
    }

    private void requireRoom(long userId) {
        if (db.sql("SELECT count(*) FROM friendships WHERE :user IN (from_id, to_id) AND accepted_at IS NOT NULL").param("user", userId).query(Integer.class).single() >= MAX) {
            throw ApiException.conflict("Mehr als " + MAX + " Freunde passen nicht auf eine Liste.");
        }
    }

    private void changed(long userId, long other, String request) {
        events.publishEvent(new FriendsChanged(userId, null));
        events.publishEvent(new FriendsChanged(other, request));
    }

    private static ApiException unknown() {
        return ApiException.notFound("Diesen Spieler gibt es nicht.");
    }
}
