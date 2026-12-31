package de.leitstellelive.players;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.medals.MedalService;
import de.leitstellelive.players.FriendService.Friend;
import de.leitstellelive.realtime.Presence;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.Role;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Profile anderer Spieler, eigene Auszeichnungen und die Freundesliste. */
@RestController
@RequestMapping("/api/v1")
@ConditionalOnWebApplication
class CardController {

    /** @param online {@code null}, wenn der Spieler das nicht zeigt @param medals leer, wenn Auszeichnungen abgeschaltet sind */
    record Card(long id, String name, long points, Role staff, Instant since, Boolean online, Long allianceId, String alliance, String allianceTag, long missions,
                long buildings, long vehicles, List<MedalService.Earned> medals) {
    }

    record NameRequest(@NotBlank(message = "Der Name fehlt.") @Size(max = 60, message = "Der Name ist zu lang.") String name) {
    }

    private final JdbcClient db;
    private final GameSettings settings;
    private final MedalService medals;
    private final FriendService friends;
    private final Presence presence;
    private final RateLimiter limiter;

    CardController(JdbcClient db, GameSettings settings, MedalService medals, FriendService friends, Presence presence, RateLimiter limiter) {
        this.db = db;
        this.settings = settings;
        this.medals = medals;
        this.friends = friends;
        this.presence = presence;
        this.limiter = limiter;
    }

    @GetMapping("/players/{id}")
    Card card(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        limiter.check("card:" + user.id(), 60, Duration.ofMinutes(1));
        boolean tags = settings.getBoolean("feature.staffTags");
        List<MedalService.Earned> earned = medals.enabled() ? medals.of(id) : List.of();
        // Temporäre Sitzungen sind keine Spieler, für andere gibt es sie nicht.
        return db.sql("""
                        SELECT u.id, u.name, u.rank_points, u.role, u.created_at, coalesce((u.settings_json ->> 'showOnline')::boolean, true) AS visible, a.id AS alliance_id,
                               a.name AS alliance, a.tag, (SELECT count(*) FROM buildings b WHERE b.user_id = u.id) AS buildings,
                               (SELECT count(*) FROM vehicles v WHERE v.user_id = u.id) AS vehicles, (SELECT count(*) FROM missions x WHERE x.user_id = u.id AND x.state = 'DONE'
                                AND NOT x.major AND coalesce(x.special, '') NOT IN ('TEST', 'EXERCISE'))
                                + (SELECT coalesce(sum(d.done), 0) FROM archived_days d WHERE d.user_id = u.id) AS missions
                        FROM users u LEFT JOIN alliance_members m ON m.user_id = u.id LEFT JOIN alliances a ON a.id = m.alliance_id
                        WHERE u.id = :id AND (u.session_owner_id IS NULL OR u.id = :self)""").param("id", id).param("self", user.id())
                .query((rs, i) -> new Card(rs.getLong("id"), rs.getString("name"), rs.getLong("rank_points"), Role.visible(rs.getString("role"), tags),
                        Sql.instant(rs, "created_at"), rs.getBoolean("visible") || id == user.id() ? presence.online().contains(id) : null, Sql.nullableLong(rs, "alliance_id"),
                        rs.getString("alliance"), rs.getString("tag"), rs.getLong("missions"), rs.getLong("buildings"), rs.getLong("vehicles"), earned)).optional()
                .orElseThrow(() -> ApiException.notFound("Diesen Spieler gibt es nicht."));
    }

    /** Alle Auszeichnungen mit dem eigenen Stand. */
    @GetMapping("/medals")
    List<MedalService.Progress> medals(@AuthenticationPrincipal SessionUser user) {
        if (!medals.enabled()) {
            throw ApiException.notFound("Auszeichnungen sind derzeit abgeschaltet.");
        }
        limiter.check("medals:" + user.id(), 10, Duration.ofMinutes(1));
        return medals.progress(user.id());
    }

    @GetMapping("/friends")
    List<Friend> friends(@AuthenticationPrincipal SessionUser user) {
        return friends.of(user.id());
    }

    @PostMapping("/friends")
    List<Friend> ask(@AuthenticationPrincipal SessionUser user, @Valid @RequestBody NameRequest body) {
        limit(user);
        friends.ask(user.id(), body.name);
        return friends.of(user.id());
    }

    @PostMapping("/friends/{id}")
    List<Friend> ask(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        limit(user);
        friends.ask(user.id(), id);
        return friends.of(user.id());
    }

    @DeleteMapping("/friends/{id}")
    List<Friend> remove(@AuthenticationPrincipal SessionUser user, @PathVariable long id) {
        friends.remove(user.id(), id);
        return friends.of(user.id());
    }

    private void limit(SessionUser user) {
        limiter.check("friends:" + user.id(), 20, Duration.ofMinutes(10));
    }
}
