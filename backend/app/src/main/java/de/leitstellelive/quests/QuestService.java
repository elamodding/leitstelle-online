package de.leitstellelive.quests;

import com.fasterxml.jackson.core.type.TypeReference;
import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.QuestsChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.quests.QuestPlan.Bonus;
import de.leitstellelive.quests.QuestPlan.Metric;
import de.leitstellelive.quests.QuestPlan.Quest;
import de.leitstellelive.quests.QuestPlan.Track;
import de.leitstellelive.rewards.BoosterService;
import de.leitstellelive.rewards.BoosterService.Gift;
import java.sql.Types;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Tägliche, wöchentliche und monatliche Missionen. Die Auswahl eines Spielers entsteht, sobald er sie ansieht oder etwas dafür leistet, und
 * richtet sich danach, was er schon kann: Ohne Rettungsdienst gibt es keine Mission dafür.
 */
@Service
public class QuestService {

    public enum Period {
        DAY("Tägliche Mission"), WEEK("Wöchentliche Mission"), MONTH("Monatliche Mission");

        private final String label;

        Period(String label) {
            this.label = label;
        }

        LocalDate start(LocalDate today) {
            return switch (this) {
                case DAY -> today;
                case WEEK -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                case MONTH -> today.withDayOfMonth(1);
            };
        }

        LocalDate end(LocalDate start) {
            return switch (this) {
                case DAY -> start.plusDays(1);
                case WEEK -> start.plusWeeks(1);
                case MONTH -> start.plusMonths(1);
            };
        }
    }

    public record PlayerQuest(long id, Quest quest, long progress, boolean claimed) {
        private boolean ready() {
            return !claimed && progress >= quest.target();
        }
    }

    /** @param endsAt dann kommen neue */
    public record Round(Period period, Instant endsAt, List<PlayerQuest> quests, Bonus bonus, boolean bonusPaid) {
    }

    public record Overview(boolean enabled, List<Round> rounds) {
    }

    /** Was es gerade gab. */
    public record Claim(long credits, List<Gift> boosters, Overview quests) {
    }

    private static final class Haul {
        private long credits;
        private final List<Gift> boosters = new ArrayList<>();
    }

    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final TypeReference<QuestPlan> PLAN = new TypeReference<>() {
    };
    private static final TypeReference<Quest> QUEST = new TypeReference<>() {
    };
    private static final TypeReference<Bonus> BONUS = new TypeReference<>() {
    };

    private final JdbcClient db;
    private final Json json;
    private final GameSettings settings;
    private final EconomyService economy;
    private final BoosterService boosters;
    private final Memberships memberships;
    private final ApplicationEventPublisher events;

    QuestService(JdbcClient db, Json json, GameSettings settings, EconomyService economy, BoosterService boosters, Memberships memberships,
                 ApplicationEventPublisher events) {
        this.db = db;
        this.json = json;
        this.settings = settings;
        this.economy = economy;
        this.boosters = boosters;
        this.memberships = memberships;
        this.events = events;
    }

    public boolean enabled() {
        return settings.getBoolean("feature.quests");
    }

    /** Sperrt den Spieler. In der Übungsstadt und in temporären Sitzungen gibt es keine Missionen. */
    private boolean lock(long userId) {
        return enabled() && db.sql("SELECT practice_json IS NULL AND session_owner_id IS NULL FROM users WHERE id = :id FOR NO KEY UPDATE").param("id", userId)
                .query(Boolean.class).optional().orElse(false);
    }

    @Transactional
    public Overview of(long userId) {
        if (!lock(userId)) {
            return new Overview(false, List.of());
        }
        renew(userId);
        return view(userId);
    }

    private Overview view(long userId) {
        return new Overview(true, Stream.of(Period.values()).map(p -> round(userId, p)).toList());
    }

    private Round round(long userId, Period period) {
        return db.sql("SELECT starts, bonus_json, bonus_paid FROM quest_rounds WHERE user_id = :user AND period = :period")
                .param("user", userId).param("period", period.name())
                .query((rs, i) -> new Round(period, period.end(rs.getObject("starts", LocalDate.class)).atStartOfDay(ZONE).toInstant(),
                        quests(userId, period), json.read(rs.getString("bonus_json"), BONUS), rs.getBoolean("bonus_paid"))).single();
    }

    private List<PlayerQuest> quests(long userId, Period period) {
        return db.sql("SELECT id, quest_json, progress, claimed_at IS NOT NULL AS claimed FROM player_quests "
                        + "WHERE user_id = :user AND period = :period ORDER BY id")
                .param("user", userId).param("period", period.name())
                .query((rs, i) -> new PlayerQuest(rs.getLong("id"), json.read(rs.getString("quest_json"), QUEST), rs.getLong("progress"),
                        rs.getBoolean("claimed"))).list();
    }

    /** Zieht neue Missionen, sobald ein Zeitraum vorbei ist. Was geschafft, aber nicht abgeholt war, wird dabei noch gutgeschrieben. */
    private void renew(long userId) {
        LocalDate today = LocalDate.now(ZONE);
        Map<String, LocalDate> known = new HashMap<>();
        db.sql("SELECT period, starts FROM quest_rounds WHERE user_id = :user").param("user", userId)
                .query(rs -> {
                    known.put(rs.getString(1), rs.getObject(2, LocalDate.class));
                });
        QuestPlan plan = null;
        Set<String> able = null;
        for (Period period : Period.values()) {
            LocalDate start = period.start(today);
            LocalDate last = known.get(period.name());
            if (start.equals(last)) {
                continue;
            }
            if (last != null) {
                Haul haul = new Haul();
                quests(userId, period).stream().filter(PlayerQuest::ready).forEach(q -> pay(userId, period, q, haul));
                payBonus(userId, period, haul);
                hand(userId, period, haul, " (nachträglich)");
                db.sql("DELETE FROM quest_rounds WHERE user_id = :user AND period = :period").param("user", userId).param("period", period.name())
                        .update();
            }
            plan = plan == null ? plan() : plan;
            able = able == null ? abilities(userId) : able;
            Track track = plan.track(period);
            long days = period.end(start).toEpochDay() - today.toEpochDay();
            Track scaled = scale(track, (double) days / (period.end(start).toEpochDay() - start.toEpochDay()));
            db.sql("INSERT INTO quest_rounds (user_id, period, starts, bonus_json) VALUES (:user, :period, :start, :bonus::jsonb)")
                    .param("user", userId).param("period", period.name()).param("start", start).param("bonus", json.write(scaled.bonus())).update();
            for (Quest quest : draw(scaled, able, limits(plan, days))) {
                db.sql("INSERT INTO player_quests (user_id, period, metric, org, target, quest_json) "
                                + "VALUES (:user, :period, :metric, :org, :target, :quest::jsonb)")
                        .param("user", userId).param("period", period.name()).param("metric", quest.metric().name())
                        .param("org", quest.org(), Types.VARCHAR).param("target", quest.target()).param("quest", json.write(quest)).update();
            }
        }
    }

    /**
     * Wer erst spät im Zeitraum dazukommt, bekommt kleinere Ziele und entsprechend weniger Credits. Missionen mit eigenem Text bleiben,
     * weil die Anzahl darin stehen kann.
     */
    static Track scale(Track track, double share) {
        if (share > 0.7) {
            return track;
        }
        Bonus full = track.bonus();
        // Booster lassen sich nicht teilen. Für wenige Tage gibt es deshalb nur die Credits.
        boolean few = share < 0.35 && full.credits() > 0;
        Bonus bonus = new Bonus(scaled(full.credits(), share), full.random() && !few, few ? List.of() : full.boosters());
        return new Track(track.count(), bonus, track.quests().stream().map(q -> q.title() != null || q.target() == 1 ? q
                : new Quest(null, q.metric(), q.org(), round(q.target() * share, q.target() >= 1000 ? 500 : q.target() * share >= 20 ? 5 : 1),
                        scaled(q.credits(), share), q.boosters())).toList());
    }

    /** Durch das Runden wird es nie mehr als vorgesehen. */
    private static long scaled(long credits, double share) {
        return credits == 0 ? 0 : Math.min(credits, round(credits * share, 500));
    }

    private static long round(double value, long step) {
        return Math.max(1, Math.round(value / step)) * step;
    }

    /** Was sich an den Tagen bemisst, muss in den übrigen noch zu schaffen sein. */
    private static Map<Metric, Long> limits(QuestPlan plan, long days) {
        return Map.of(Metric.DAYS, days, Metric.DAILIES, days * plan.daily().count(), Metric.WEEKLIES, (days + 6) / 7 * plan.weekly().count());
    }

    /** Möglichst verschiedene Ziele, und höchstens ein Drittel für eine einzelne Organisation. */
    static List<Quest> draw(Track track, Set<String> able, Map<Metric, Long> limits) {
        List<Quest> pool = new ArrayList<>(track.quests().stream().filter(q -> isPossible(q, able) && q.target() <= limits.getOrDefault(q.metric(), Long.MAX_VALUE)).toList());
        Collections.shuffle(pool);
        List<Quest> result = new ArrayList<>();
        Set<String> used = new HashSet<>();
        int special = Math.max(1, track.count() / 3);
        for (Quest quest : pool) {
            if (result.size() < track.count() && (quest.org() == null || special > 0) && used.add(quest.metric() + ":" + quest.org())) {
                result.add(quest);
                special -= quest.org() == null ? 0 : 1;
            }
        }
        // Eine kleine Auswahl des Teams oder ein neuer Spieler: dann lieber ähnliche Ziele als zu wenige.
        pool.stream().filter(q -> !result.contains(q)).limit(Math.max(0, track.count() - result.size())).toList().forEach(result::add);
        return result;
    }

    private static boolean isPossible(Quest quest, Set<String> able) {
        if (quest.org() != null && !able.contains(quest.org())) {
            return false;
        }
        return switch (quest.metric()) {
            case HELPED, SHARED, MAJORS -> able.contains("ALLIANCE");
            case CALLS -> able.contains("CALLS");
            case TRAINED, BIG -> able.contains("FLEET");
            default -> true;
        };
    }

    /** Organisationen mit eigenen Fahrzeugen, dazu {@code ALLIANCE}, {@code CALLS} und {@code FLEET}. */
    private Set<String> abilities(long userId) {
        Set<String> result = new HashSet<>(db.sql("SELECT DISTINCT t.org FROM vehicles v JOIN vehicle_types t ON t.id = v.type_id WHERE v.user_id = :user")
                .param("user", userId).query(String.class).list());
        if (memberships.of(userId).isPresent()) {
            result.add("ALLIANCE");
        }
        if (settings.getBoolean("feature.emergencyCalls") && db.sql("SELECT coalesce(settings_json ->> 'calls', 'SOME') <> 'NONE' FROM users WHERE id = :user")
                .param("user", userId).query(Boolean.class).single()) {
            result.add("CALLS");
        }
        // Lehrgänge und Einsätze mit vier Fahrzeugen kommen erst, wenn es so viele gibt.
        if (db.sql("SELECT EXISTS (SELECT 1 FROM vehicles WHERE user_id = :user OFFSET 3)").param("user", userId).query(Boolean.class).single()) {
            result.add("FLEET");
        }
        return result;
    }

    /**
     * Was seit dem letzten Mal passiert ist.
     *
     * @param org   {@code null}: keiner Organisation zugeordnet
     * @param since bei Erstattungen der Kauf, denn er zählt nur in Zeiträumen nicht mehr, in denen er gezählt hat. {@code null}: in allen
     */
    record Count(Metric metric, String org, long amount, Instant since) {
    }

    /** Verbucht Fortschritt in allen Zeiträumen. Aufgerufen gesammelt aus {@link QuestCounter}. */
    @Transactional
    void count(long userId, Collection<Count> counts) {
        if (!lock(userId)) {
            return;
        }
        renew(userId);
        if (counts.stream().mapToInt(c -> add(userId, c)).sum() > 0) {
            events.publishEvent(new QuestsChanged(userId));
        }
    }

    private int add(long userId, Count count) {
        if (count.amount < 0) {
            // Nach einer Erstattung zählt auch Geschafftes nicht mehr, solange es nicht abgeholt ist.
            return db.sql("UPDATE player_quests q SET progress = greatest(0, progress + :amount) WHERE user_id = :user AND metric = :metric "
                            + "AND claimed_at IS NULL AND progress > 0 AND EXISTS (SELECT 1 FROM quest_rounds r "
                            + "WHERE r.user_id = q.user_id AND r.period = q.period AND (CAST(:since AS date) IS NULL OR r.starts <= :since))")
                    .param("since", count.since == null ? null : LocalDate.ofInstant(count.since, ZONE), Types.DATE)
                    .param("user", userId).param("metric", count.metric.name()).param("amount", count.amount).update();
        }
        return db.sql("UPDATE player_quests SET progress = least(target, progress + :amount) WHERE user_id = :user AND metric = :metric "
                        + "AND (org IS NULL OR org = :org) AND progress < target")
                .param("user", userId).param("metric", count.metric.name()).param("org", count.org, Types.VARCHAR).param("amount", count.amount).update()
                + (count.metric != Metric.MISSIONS ? 0
                : db.sql("UPDATE player_quests SET progress = progress + 1, last_day = :today WHERE user_id = :user AND metric = 'DAYS' "
                        + "AND last_day IS DISTINCT FROM :today AND progress < target")
                .param("user", userId).param("today", LocalDate.now(ZONE)).update());
    }

    /** @param id {@code null} holt alles ab, was bereitliegt */
    @Transactional
    public Claim claim(long userId, Long id) {
        if (!lock(userId)) {
            throw ApiException.conflict("Missionen sind zurzeit abgeschaltet.");
        }
        renew(userId);
        Haul all = new Haul();
        boolean found = false;
        // Abgeholte tägliche Missionen können eine wöchentliche oder monatliche fertig machen.
        for (Period period : Period.values()) {
            List<PlayerQuest> mine = quests(userId, period).stream().filter(q -> id == null || q.id == id).toList();
            if (id != null && mine.stream().anyMatch(q -> !q.ready())) {
                throw ApiException.conflict(mine.get(0).claimed ? "Diese Belohnung hast du schon abgeholt." : "Diese Mission ist noch nicht geschafft.");
            }
            Haul haul = new Haul();
            for (PlayerQuest quest : mine.stream().filter(PlayerQuest::ready).toList()) {
                found = true;
                pay(userId, period, quest, haul);
            }
            payBonus(userId, period, haul);
            hand(userId, period, haul, "");
            all.credits += haul.credits;
            all.boosters.addAll(haul.boosters);
        }
        if (!found) {
            throw ApiException.conflict("Gerade liegt keine Belohnung bereit.");
        }
        events.publishEvent(new QuestsChanged(userId));
        return new Claim(all.credits, all.boosters, view(userId));
    }

    private void pay(long userId, Period period, PlayerQuest quest, Haul haul) {
        db.sql("UPDATE player_quests SET claimed_at = now() WHERE id = :id").param("id", quest.id).update();
        haul.credits += quest.quest.credits();
        haul.boosters.addAll(quest.quest.boosters());
        if (period != Period.MONTH) {
            add(userId, new Count(period == Period.DAY ? Metric.DAILIES : Metric.WEEKLIES, null, 1, null));
        }
    }

    /** Sind alle Missionen des Zeitraums abgeholt, gibt es etwas obendrauf. */
    private void payBonus(long userId, Period period, Haul haul) {
        if (db.sql("UPDATE quest_rounds r SET bonus_paid = true WHERE user_id = :user AND period = :period AND NOT bonus_paid "
                        + "AND EXISTS (SELECT 1 FROM player_quests q WHERE q.user_id = r.user_id AND q.period = r.period) "
                        + "AND NOT EXISTS (SELECT 1 FROM player_quests q WHERE q.user_id = r.user_id AND q.period = r.period AND q.claimed_at IS NULL)")
                .param("user", userId).param("period", period.name()).update() == 0) {
            return;
        }
        Bonus bonus = round(userId, period).bonus;
        haul.credits += bonus.credits();
        haul.boosters.addAll(bonus.boosters());
        if (bonus.random()) {
            haul.boosters.add(boosters.random(userId));
        }
    }

    private void hand(long userId, Period period, Haul haul, String note) {
        haul.boosters.forEach(gift -> boosters.give(userId, gift, period.label));
        if (haul.credits > 0) {
            economy.book(userId, haul.credits, period.label + note, "quest", null);
        }
    }

    public QuestPlan plan() {
        return db.sql("SELECT plan_json FROM quest_plan").query(String.class).optional().map(p -> json.read(p, PLAN)).orElse(QuestPlan.DEFAULT);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void save(QuestPlan plan) {
        db.sql("INSERT INTO quest_plan (plan_json) VALUES (:plan::jsonb) ON CONFLICT (id) DO UPDATE SET plan_json = excluded.plan_json")
                .param("plan", json.write(plan)).update();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void restore() {
        db.sql("DELETE FROM quest_plan").update();
    }

    /** Wie oft eine laufende Mission geschafft und abgeholt ist, für das Team. */
    public record Stats(Period period, long players, long quests, long done, long claimed) {
    }

    public List<Stats> stats() {
        LocalDate today = LocalDate.now(ZONE);
        return Stream.of(Period.values()).map(p -> db.sql("SELECT count(DISTINCT r.user_id), count(q.id), count(q.id) FILTER (WHERE q.progress >= q.target), "
                        + "count(q.claimed_at) FROM quest_rounds r LEFT JOIN player_quests q USING (user_id, period) WHERE r.period = :period AND r.starts = :start")
                .param("period", p.name()).param("start", p.start(today))
                .query((rs, i) -> new Stats(p, rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4))).single()).toList();
    }
}
