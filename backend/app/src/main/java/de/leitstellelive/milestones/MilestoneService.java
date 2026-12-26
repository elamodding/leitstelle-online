package de.leitstellelive.milestones;

import com.fasterxml.jackson.core.type.TypeReference;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.realtime.Presence;
import de.leitstellelive.rewards.BoosterService.Gift;
import de.leitstellelive.rewards.BoosterService.Kind;
import de.leitstellelive.rewards.BoosterService.Scope;
import de.leitstellelive.rewards.RewardService;
import de.leitstellelive.rewards.RewardService.Special;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Meilensteine der Gemeinschaft. Ist einer erreicht, können alle Spieler eine Belohnung abholen, und der Discord-Bot bedankt sich in
 * den Ankündigungen. Jede Zahl zählt nur beim ersten Mal.
 */
@Service
@ConditionalOnWebApplication
public class MilestoneService {

    /** Was gezählt wird: Spieler, die gleichzeitig online sind, oder registrierte Spieler. */
    public enum Type { ONLINE, PLAYERS }

    public record Stage(int count, long credits, List<Gift> boosters) {
    }

    /** @param title höchstens 60 Zeichen mit eingesetzter Zahl. Platzhalter in beiden Texten: {@code {anzahl}} */
    public record Track(String title, String text, List<Stage> stages) {
    }

    /**
     * @param days    so lange lässt sich die Belohnung abholen
     * @param discord der Bot bedankt sich in den Ankündigungen
     */
    public record Plan(int days, boolean discord, Track online, Track players) {
        Track track(Type type) {
            return type == Type.ONLINE ? online : players;
        }
    }

    /** @param skipped zusammen mit einem höheren erreicht, deshalb ohne Belohnung */
    public record Reached(long id, Type kind, int count, Instant reachedAt, boolean skipped, Long rewardId, long claims) {
    }

    private static final TypeReference<Plan> PLAN = new TypeReference<>() {
    };

    /** Auslieferungszustand. */
    static final Plan DEFAULT = new Plan(7, true,
            new Track("{anzahl} Spieler gleichzeitig",
                    "Zum ersten Mal waren {anzahl} Spieler gleichzeitig im Dienst. Danke, dass ihr die Leitstelle so lebendig macht!", List.of(
                    stage(10, 10_000, 60, Kind.CREDITS),
                    stage(15, 15_000, 60, Kind.SPEED),
                    stage(20, 20_000, 60, Kind.CREDITS, Kind.WORK),
                    stage(25, 30_000, 120, Kind.CREDITS),
                    stage(30, 40_000, 120, Kind.CREDITS, Kind.BUILD),
                    stage(40, 50_000, 120, Kind.CREDITS, Kind.SPEED),
                    stage(50, 75_000, 180, Kind.CREDITS, Kind.WORK),
                    stage(75, 100_000, 180, Kind.CREDITS, Kind.WORK, Kind.BUILD),
                    stage(100, 150_000, 240, Kind.CREDITS, Kind.WORK, Kind.BUILD),
                    stage(150, 200_000, 360, Kind.CREDITS, Kind.WORK, Kind.BUILD),
                    stage(200, 300_000, 480, Kind.CREDITS, Kind.WORK, Kind.TRAINING),
                    stage(300, 400_000, 720, Kind.CREDITS, Kind.WORK, Kind.BUILD),
                    stage(500, 600_000, 1440, Kind.CREDITS, Kind.WORK, Kind.BUILD),
                    stage(750, 800_000, 1440, Kind.CREDITS, Kind.WORK, Kind.BUILD, Kind.TRAINING),
                    stage(1000, 1_000_000, 2880, Kind.CREDITS, Kind.WORK, Kind.BUILD, Kind.TRAINING))),
            new Track("{anzahl} Registrierungen",
                    "{anzahl} Spieler haben sich schon bei Leitstelle-Live registriert. Danke an jeden Einzelnen von euch!", List.of(
                    stage(25, 15_000, 60, Kind.CREDITS),
                    stage(50, 25_000, 120, Kind.CREDITS),
                    stage(75, 35_000, 120, Kind.CREDITS, Kind.WORK),
                    stage(100, 50_000, 180, Kind.CREDITS, Kind.BUILD),
                    stage(150, 65_000, 180, Kind.CREDITS, Kind.SPEED),
                    stage(200, 80_000, 240, Kind.CREDITS, Kind.WORK),
                    stage(250, 100_000, 240, Kind.CREDITS, Kind.BUILD),
                    stage(300, 120_000, 300, Kind.CREDITS, Kind.WORK),
                    stage(400, 150_000, 360, Kind.CREDITS, Kind.TRAINING),
                    stage(500, 200_000, 480, Kind.CREDITS, Kind.WORK, Kind.BUILD),
                    stage(750, 300_000, 720, Kind.CREDITS, Kind.WORK, Kind.BUILD),
                    stage(1000, 400_000, 1440, Kind.CREDITS, Kind.WORK, Kind.BUILD),
                    stage(1500, 500_000, 1440, Kind.CREDITS, Kind.WORK, Kind.TRAINING),
                    stage(2000, 600_000, 1440, Kind.CREDITS, Kind.WORK, Kind.BUILD, Kind.TRAINING),
                    stage(2500, 750_000, 2160, Kind.CREDITS, Kind.WORK, Kind.BUILD, Kind.TRAINING),
                    stage(5000, 1_500_000, 2880, Kind.CREDITS, Kind.WORK, Kind.BUILD, Kind.TRAINING),
                    stage(10_000, 3_000_000, 5760, Kind.CREDITS, Kind.WORK, Kind.BUILD, Kind.TRAINING))));

    private final JdbcClient db;
    private final Json json;
    private final GameSettings settings;
    private final RewardService rewards;
    private final Presence presence;
    private final TransactionTemplate tx;

    MilestoneService(JdbcClient db, Json json, GameSettings settings, RewardService rewards, Presence presence, TransactionTemplate tx) {
        this.db = db;
        this.json = json;
        this.settings = settings;
        this.rewards = rewards;
        this.presence = presence;
        this.tx = tx;
    }

    private static Stage stage(int count, long credits, int minutes, Kind... kinds) {
        return new Stage(count, credits, List.of(kinds).stream().map(k -> new Gift(k, Scope.PLAYER, 2, minutes)).toList());
    }

    public boolean enabled() {
        return settings.getBoolean("feature.milestones");
    }

    /** So viele sind es gerade. */
    public long current(Type type) {
        return type == Type.ONLINE ? presence.onlineCount()
                : db.sql("SELECT count(*) FROM users WHERE role = 'PLAYER' AND NOT social").query(Long.class).single();
    }

    @Scheduled(fixedDelayString = "${app.milestones-pause:20000}", initialDelayString = "${app.milestones-pause:20000}")
    void look() {
        if (enabled()) {
            for (Type type : Type.values()) {
                reach(type, current(type));
            }
        }
    }

    /**
     * Feiert den höchsten neu erreichten Meilenstein. Niedrigere, die im selben Moment oder schon früher überschritten waren, gelten
     * als übersprungen: Nach einem Update oder neuen Stufen käme sonst eine Flut von Nachrichten.
     */
    public void reach(Type type, long value) {
        Plan plan = plan();
        int best = db.sql("SELECT coalesce(max(count), 0) FROM milestones WHERE kind = :kind").param("kind", type.name())
                .query(Integer.class).single();
        List<Stage> due = plan.track(type).stages.stream().filter(s -> s.count <= value && s.count > best)
                .sorted(Comparator.comparingInt(Stage::count).reversed()).toList();
        if (due.isEmpty()) {
            return;
        }
        tx.executeWithoutResult(status -> {
            for (Stage stage : due) {
                boolean first = stage == due.get(0);
                boolean fresh = db.sql("INSERT INTO milestones (kind, count, skipped) VALUES (:kind, :count, :skipped) ON CONFLICT DO NOTHING")
                        .param("kind", type.name()).param("count", stage.count).param("skipped", !first).update() > 0;
                if (fresh && first) {
                    celebrate(type, stage, plan);
                }
            }
        });
    }

    private void celebrate(Type type, Stage stage, Plan plan) {
        Track track = plan.track(type);
        Instant now = Sql.now();
        long reward = rewards.save(new Special(0, fill(track.title, stage.count), fill(track.text, stage.count), now,
                now.plus(Duration.ofDays(plan.days)), stage.credits, stage.boosters));
        db.sql("UPDATE milestones SET reward_id = :reward WHERE kind = :kind AND count = :count").param("reward", reward)
                .param("kind", type.name()).param("count", stage.count).update();
    }

    public static String fill(String text, int count) {
        return text.replace("{anzahl}", String.format(Locale.GERMANY, "%,d", count));
    }

    public List<Reached> reached() {
        return db.sql("SELECT m.*, (SELECT count(*) FROM special_reward_claims c WHERE c.reward_id = m.reward_id) AS claims FROM milestones m "
                        + "ORDER BY reached_at DESC, count DESC")
                .query((rs, i) -> new Reached(rs.getLong("id"), Type.valueOf(rs.getString("kind")), rs.getInt("count"),
                        Sql.instant(rs, "reached_at"), rs.getBoolean("skipped"), Sql.nullableLong(rs, "reward_id"), rs.getLong("claims"))).list();
    }

    public Plan plan() {
        return db.sql("SELECT plan_json FROM milestone_plan").query(String.class).optional().map(p -> json.read(p, PLAN)).orElse(DEFAULT);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void save(Plan plan) {
        db.sql("INSERT INTO milestone_plan (plan_json) VALUES (:plan::jsonb) ON CONFLICT (id) DO UPDATE SET plan_json = excluded.plan_json")
                .param("plan", json.write(plan)).update();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void restore() {
        db.sql("DELETE FROM milestone_plan").update();
    }
}
