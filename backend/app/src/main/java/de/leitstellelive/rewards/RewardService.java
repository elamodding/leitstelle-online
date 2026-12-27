package de.leitstellelive.rewards;

import de.leitstellelive.alliances.AllianceProjects;
import com.fasterxml.jackson.core.type.TypeReference;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.RewardsChanged;
import de.leitstellelive.core.GameEvents.WorldChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.rewards.BoosterService.Booster;
import de.leitstellelive.rewards.BoosterService.Gift;
import de.leitstellelive.rewards.BoosterService.Kind;
import de.leitstellelive.rewards.BoosterService.Scope;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.LongStream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Tägliche Belohnungen mit Serie und besondere Belohnungen zu festen Zeiten, z. B. an Silvester. */
@Service
public class RewardService {

    /**
     * @param streak  abgeholte Tage in Folge, 0 nach einer Lücke
     * @param day     1 bis 7: heute abgeholter Tag oder der, der als Nächstes ansteht
     * @param claimed heute schon abgeholt
     * @param nextAt  ab dann gibt es die nächste
     * @param credits Credits für jeden der sieben Tage
     */
    public record Daily(boolean enabled, int streak, int day, boolean claimed, Instant nextAt, List<Long> credits) {
    }

    public record Special(long id, String title, String text, Instant startAt, Instant endAt, long credits, List<Gift> boosters) {
    }

    /** Laufende und bald beginnende besondere Belohnung. */
    public record PlayerSpecial(Special reward, boolean claimed) {
    }

    /**
     * @param boosters noch nicht eingesetzt, {@code active} läuft oder ist eingereiht
     * @param projects so viel schneller geht es dauerhaft durch die Projekte des Verbunds
     */
    public record Rewards(Daily daily, List<PlayerSpecial> specials, boolean boostersEnabled, List<Booster> boosters, List<Booster> active,
                          Map<AllianceProjects.Kind, Double> projects) {
    }

    /** Was es gerade gab. */
    public record Claim(long credits, List<Gift> boosters, Rewards rewards) {
    }

    private record Streak(int streak, LocalDate lastDay) {
    }

    static final int DAYS = 7;
    /** So früh kündigt sich eine besondere Belohnung an. */
    private static final Duration PREVIEW = Duration.ofDays(14);
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    /** Wie in der Migration V43. */
    static final Special NEW_YEAR = new Special(0, "Silvester 2027", "Frohes neues Jahr! Danke, dass du in der Silvesternacht Dienst hast.",
            LocalDate.of(2027, 1, 1).atStartOfDay(ZONE).toInstant(), LocalDate.of(2027, 1, 1).atTime(12, 0).atZone(ZONE).toInstant(), 100_000,
            List.of(new Gift(Kind.CREDITS, Scope.PLAYER, 2, 120), new Gift(Kind.SPEED, Scope.PLAYER, 2, 120),
                    new Gift(Kind.WORK, Scope.ALLIANCE, 2, 120)));
    private static final TypeReference<List<Gift>> GIFTS = new TypeReference<>() {
    };

    private final JdbcClient db;
    private final Json json;
    private final GameSettings settings;
    private final EconomyService economy;
    private final BoosterService boosters;
    private final ApplicationEventPublisher events;

    RewardService(JdbcClient db, Json json, GameSettings settings, EconomyService economy, BoosterService boosters,
                  ApplicationEventPublisher events) {
        this.db = db;
        this.json = json;
        this.settings = settings;
        this.economy = economy;
        this.boosters = boosters;
        this.events = events;
    }

    public Rewards of(long userId) {
        return new Rewards(daily(userId), specials(userId), boosters.enabled(), boosters.stock(userId), boosters.active(userId),
                boosters.lasting(userId));
    }

    private Daily daily(long userId) {
        LocalDate today = LocalDate.now(ZONE);
        Streak last = streak(userId);
        boolean claimed = last.lastDay.equals(today);
        int kept = kept(last, today);
        return new Daily(settings.getBoolean("feature.dailyRewards"), kept, dayOf(claimed ? kept : kept + 1), claimed,
                today.plusDays(1).atStartOfDay(ZONE).toInstant(), LongStream.rangeClosed(1, DAYS).map(this::credits).boxed().toList());
    }

    private Streak streak(long userId) {
        return db.sql("SELECT streak, last_day FROM daily_rewards WHERE user_id = :user").param("user", userId)
                .query(Streak.class).optional().orElse(new Streak(0, LocalDate.EPOCH));
    }

    /** Die Serie reißt, sobald ein ganzer Tag fehlt. */
    static int kept(LocalDate lastDay, int streak, LocalDate today) {
        return lastDay.isBefore(today.minusDays(1)) ? 0 : streak;
    }

    private static int kept(Streak last, LocalDate today) {
        return kept(last.lastDay, last.streak, today);
    }

    /** Nach dem siebten Tag geht es wieder beim ersten los. */
    static int dayOf(int streak) {
        return (streak - 1) % DAYS + 1;
    }

    private long credits(long day) {
        return settings.getLong("daily.credits") + (day - 1) * settings.getLong("daily.step");
    }

    @Transactional
    public Claim claimDaily(long userId) {
        if (!settings.getBoolean("feature.dailyRewards")) {
            throw ApiException.conflict("Tägliche Belohnungen sind zurzeit abgeschaltet.");
        }
        lock(userId);
        LocalDate today = LocalDate.now(ZONE);
        Streak last = streak(userId);
        if (!last.lastDay.isBefore(today)) {
            throw ApiException.conflict("Die Belohnung für heute hast du schon abgeholt. Morgen gibt es die nächste.");
        }
        int streak = kept(last, today) + 1;
        int day = dayOf(streak);
        db.sql("INSERT INTO daily_rewards (user_id, streak, last_day) VALUES (:user, :streak, :today) "
                        + "ON CONFLICT (user_id) DO UPDATE SET streak = excluded.streak, last_day = excluded.last_day")
                .param("user", userId).param("streak", streak).param("today", today).update();
        List<Gift> gifts = day == DAYS && boosters.enabled() ? List.of(boosters.random(userId)) : List.of();
        return hand(userId, credits(day), gifts, "Tägliche Belohnung, Tag " + day, "daily", null);
    }

    @Transactional
    public Claim claimSpecial(long userId, long id) {
        lock(userId);
        Special special = find(id).orElseThrow(() -> ApiException.notFound("Diese Belohnung gibt es nicht mehr."));
        Instant now = Sql.now();
        if (now.isBefore(special.startAt)) {
            throw ApiException.conflict("Diese Belohnung gibt es noch nicht.");
        }
        if (!now.isBefore(special.endAt)) {
            throw ApiException.conflict("Diese Belohnung ist abgelaufen.");
        }
        if (db.sql("INSERT INTO special_reward_claims (reward_id, user_id) VALUES (:id, :user) ON CONFLICT DO NOTHING")
                .param("id", id).param("user", userId).update() == 0) {
            throw ApiException.conflict("Diese Belohnung hast du schon abgeholt.");
        }
        return hand(userId, special.credits, special.boosters, special.title, "special", id);
    }

    private Claim hand(long userId, long credits, List<Gift> gifts, String reason, String refType, Long refId) {
        gifts.forEach(g -> boosters.give(userId, g, reason));
        if (credits > 0) {
            economy.book(userId, credits, reason, refType, refId);
        }
        events.publishEvent(new RewardsChanged(userId));
        return new Claim(credits, gifts, of(userId));
    }

    private void lock(long userId) {
        db.sql("SELECT id FROM users WHERE id = :id FOR UPDATE").param("id", userId).query(Long.class).single();
    }

    private List<PlayerSpecial> specials(long userId) {
        Instant now = Sql.now();
        return db.sql("SELECT s.*, c.user_id IS NOT NULL AS claimed FROM special_rewards s LEFT JOIN special_reward_claims c "
                        + "ON c.reward_id = s.id AND c.user_id = :user WHERE s.end_at > :now AND s.start_at < :soon ORDER BY s.start_at, s.id")
                .param("user", userId).param("now", Sql.ts(now)).param("soon", Sql.ts(now.plus(PREVIEW)))
                .query((rs, i) -> new PlayerSpecial(map(rs, i), rs.getBoolean("claimed"))).list();
    }

    public List<Special> all() {
        return db.sql("SELECT * FROM special_rewards ORDER BY end_at DESC, id DESC LIMIT 100").query(this::map).list();
    }

    public Optional<Special> find(long id) {
        return db.sql("SELECT * FROM special_rewards WHERE id = :id").param("id", id).query(this::map).optional();
    }

    /** @param special mit Nummer 0 entsteht eine neue */
    @Transactional(propagation = Propagation.MANDATORY)
    public long save(Special special) {
        var statement = special.id == 0
                ? db.sql("INSERT INTO special_rewards (title, text, start_at, end_at, credits, boosters_json) "
                        + "VALUES (:title, :text, :start, :end, :credits, :boosters::jsonb) RETURNING id")
                : db.sql("UPDATE special_rewards SET title = :title, text = :text, start_at = :start, end_at = :end, "
                        + "credits = :credits, boosters_json = :boosters::jsonb WHERE id = :id RETURNING id").param("id", special.id);
        long id = statement.param("title", special.title).param("text", special.text).param("start", Sql.ts(special.startAt))
                .param("end", Sql.ts(special.endAt)).param("credits", special.credits)
                .param("boosters", json.write(special.boosters)).query(Long.class).optional()
                .orElseThrow(() -> ApiException.notFound("Diese Belohnung gibt es nicht mehr."));
        events.publishEvent(new WorldChanged());
        return id;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void delete(long id) {
        db.sql("DELETE FROM special_rewards WHERE id = :id").param("id", id).update();
        events.publishEvent(new WorldChanged());
    }

    /** Auslieferungszustand nach einem Hard-Reset: nur die Silvester-Belohnung aus der Migration, solange sie noch ansteht. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void restore() {
        // Die vorhandene Silvester-Belohnung bleibt dieselbe, sonst ließe sie sich noch einmal abholen.
        Long known = db.sql("SELECT min(id) FROM special_rewards WHERE title = :title").param("title", NEW_YEAR.title)
                .query((rs, row) -> new Long[] {Sql.nullableLong(rs, "min")}).single()[0];
        boolean pending = Sql.now().isBefore(NEW_YEAR.endAt);
        db.sql("DELETE FROM special_rewards WHERE id IS DISTINCT FROM :keep").param("keep", pending ? known : null, Types.BIGINT)
                .update();
        if (pending) {
            save(new Special(known == null ? 0 : known, NEW_YEAR.title, NEW_YEAR.text, NEW_YEAR.startAt, NEW_YEAR.endAt,
                    NEW_YEAR.credits, NEW_YEAR.boosters));
        }
    }

    private Special map(ResultSet rs, int row) throws SQLException {
        return new Special(rs.getLong("id"), rs.getString("title"), rs.getString("text"), Sql.instant(rs, "start_at"),
                Sql.instant(rs, "end_at"), rs.getLong("credits"), json.read(rs.getString("boosters_json"), GIFTS));
    }
}
