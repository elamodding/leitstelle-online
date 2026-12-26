package de.leitstellelive.quests;

import com.fasterxml.jackson.core.type.TypeReference;
import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.QuestsChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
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
import java.time.temporal.ChronoUnit;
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
 * richtet sich danach, was er schon kann: Ohne Rettungsdienst gibt es keine Mission dafür. An Feiertagen kommen eigene dazu.
 */
@Service
public class QuestService {

    public enum Period {
        DAY("Tägliche Mission"), WEEK("Wöchentliche Mission"), MONTH("Monatliche Mission"),
        /** Solange ein Feiertag läuft, siehe {@link Holiday}. */
        HOLIDAY("Mission");

        static final List<Period> REGULAR = List.of(DAY, WEEK, MONTH);

        private final String label;

        Period(String label) {
            this.label = label;
        }

        LocalDate start(LocalDate today) {
            return switch (this) {
                case DAY -> today;
                case WEEK -> today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                case MONTH -> today.withDayOfMonth(1);
                case HOLIDAY -> throw new IllegalStateException();
            };
        }

        LocalDate end(LocalDate start) {
            return switch (this) {
                case DAY -> start.plusDays(1);
                case WEEK -> start.plusWeeks(1);
                case MONTH -> start.plusMonths(1);
                case HOLIDAY -> throw new IllegalStateException();
            };
        }
    }

    public record PlayerQuest(long id, Quest quest, long progress, boolean claimed) {
        private boolean ready() {
            return !claimed && progress >= quest.target();
        }
    }

    /** Zeitraum eines Spielers, beim Feiertag mit dessen Namen. So steht er auch in der Datenbank. */
    private record Slot(Period period, Holiday holiday) {
        private String key() {
            return holiday == null ? period.name() : holiday.name();
        }

        private String label() {
            return holiday == null ? period.label : "Mission zu " + holiday.label();
        }
    }

    /**
     * @param holiday nur bei {@code HOLIDAY}
     * @param endsAt  dann kommen neue
     */
    public record Round(Period period, Holiday holiday, Instant endsAt, List<PlayerQuest> quests, Bonus bonus, boolean bonusPaid) {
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

    private static final ZoneId ZONE = HolidayCalendar.ZONE;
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
    private final HolidayCalendar calendar;
    private final ApplicationEventPublisher events;

    QuestService(JdbcClient db, Json json, GameSettings settings, EconomyService economy, BoosterService boosters, Memberships memberships, HolidayCalendar calendar,
                 ApplicationEventPublisher events) {
        this.db = db;
        this.json = json;
        this.settings = settings;
        this.economy = economy;
        this.boosters = boosters;
        this.memberships = memberships;
        this.calendar = calendar;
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
        return view(userId, renew(userId));
    }

    /** Zeiträume, die der Spieler gerade sieht. */
    private static List<Slot> slots(HolidayCalendar.Current current) {
        Stream<Slot> regular = Period.REGULAR.stream().map(p -> new Slot(p, null));
        // Zuerst der Feiertag, er ist am schnellsten vorbei.
        return (current == null ? regular : Stream.concat(Stream.of(new Slot(Period.HOLIDAY, current.holiday())), regular)).toList();
    }

    private Overview view(long userId, HolidayCalendar.Current current) {
        return new Overview(true, slots(current).stream().map(s -> round(userId, s, current)).toList());
    }

    private Round round(long userId, Slot slot, HolidayCalendar.Current current) {
        return db.sql("SELECT starts, bonus_json, bonus_paid FROM quest_rounds WHERE user_id = :user AND period = :period")
                .param("user", userId).param("period", slot.key())
                .query((rs, i) -> new Round(slot.period, slot.holiday, (slot.holiday != null ? current.run().end().plusDays(1)
                        : slot.period.end(rs.getObject("starts", LocalDate.class))).atStartOfDay(ZONE).toInstant(),
                        quests(userId, slot), json.read(rs.getString("bonus_json"), BONUS), rs.getBoolean("bonus_paid"))).single();
    }

    private List<PlayerQuest> quests(long userId, Slot slot) {
        return db.sql("SELECT id, quest_json, progress, claimed_at IS NOT NULL AS claimed FROM player_quests "
                        + "WHERE user_id = :user AND period = :period ORDER BY id")
                .param("user", userId).param("period", slot.key())
                .query((rs, i) -> new PlayerQuest(rs.getLong("id"), json.read(rs.getString("quest_json"), QUEST), rs.getLong("progress"),
                        rs.getBoolean("claimed"))).list();
    }

    /**
     * Zieht neue Missionen, sobald ein Zeitraum vorbei ist. Was geschafft, aber nicht abgeholt war, wird dabei noch gutgeschrieben.
     *
     * @return der laufende Feiertag, wenn es zu ihm Missionen gibt, sonst {@code null}
     */
    private HolidayCalendar.Current renew(long userId) {
        LocalDate today = LocalDate.now(ZONE);
        Map<String, LocalDate> known = new HashMap<>();
        Set<String> settled = new HashSet<>();
        db.sql("SELECT period, starts, settled FROM quest_rounds WHERE user_id = :user").param("user", userId)
                .query(rs -> {
                    known.put(rs.getString(1), rs.getObject(2, LocalDate.class));
                    if (rs.getBoolean(3)) {
                        settled.add(rs.getString(1));
                    }
                });
        Map<Holiday, HolidayPlan> holidays = calendar.plans();
        // Vor den übrigen: Wer am Feiertag noch etwas geschafft hat, soll es sicher bekommen.
        holidays.forEach((holiday, plan) -> {
            LocalDate last = known.get(holiday.name());
            // Ein unterbrochener Feiertag behält seinen Stand bis zu seinem letzten Tag.
            if (last == null) {
                return;
            }
            boolean over = holiday.near(last, plan).end().isBefore(today);
            if (over && !settled.contains(holiday.name())) {
                payOut(userId, new Slot(Period.HOLIDAY, holiday));
            }
            if (over != settled.contains(holiday.name())) {
                db.sql("UPDATE quest_rounds SET settled = :over WHERE user_id = :user AND period = :period").param("over", over)
                        .param("user", userId).param("period", holiday.name()).update();
            }
        });
        QuestPlan plan = null;
        Set<String> able = null;
        for (Period period : Period.REGULAR) {
            Slot slot = new Slot(period, null);
            LocalDate start = period.start(today);
            LocalDate last = known.get(slot.key());
            if (start.equals(last)) {
                continue;
            }
            if (last != null) {
                settle(userId, slot);
            }
            plan = plan == null ? plan() : plan;
            able = able == null ? abilities(userId) : able;
            Track track = plan.track(period);
            long days = period.end(start).toEpochDay() - today.toEpochDay();
            Track scaled = scale(track, (double) days / (period.end(start).toEpochDay() - start.toEpochDay()));
            open(userId, slot, start, scaled.bonus(), draw(scaled, able, limits(plan, days)));
        }
        HolidayCalendar.Current current = HolidayCalendar.current(holidays, today).map(c -> c.visible(holidays, today)).orElse(null);
        if (current == null) {
            return null;
        }
        LocalDate last = known.get(current.holiday().name());
        if (last != null) {
            if (Math.abs(ChronoUnit.DAYS.between(last, current.run().start())) <= SAME_RUN_DAYS) {
                return current;
            }
            Slot old = new Slot(Period.HOLIDAY, current.holiday());
            if (settled.contains(current.holiday().name())) {
                remove(userId, old);
            } else {
                settle(userId, old);
            }
        }
        List<Quest> chosen = festive(current.plan(), able == null ? abilities(userId) : able, current.run().end().toEpochDay() - today.toEpochDay() + 1);
        if (chosen.isEmpty()) {
            return null;
        }
        open(userId, new Slot(Period.HOLIDAY, current.holiday()), current.run().start(), current.plan().quests().bonus(), chosen);
        return current;
    }

    private void settle(long userId, Slot slot) {
        payOut(userId, slot);
        remove(userId, slot);
    }

    private void payOut(long userId, Slot slot) {
        Haul haul = new Haul();
        quests(userId, slot).stream().filter(PlayerQuest::ready).forEach(q -> pay(userId, slot, q, haul));
        payBonus(userId, slot, haul);
        hand(userId, slot, haul, " (nachträglich)");
    }

    private void remove(long userId, Slot slot) {
        db.sql("DELETE FROM quest_rounds WHERE user_id = :user AND period = :period").param("user", userId).param("period", slot.key()).update();
    }

    private void open(long userId, Slot slot, LocalDate start, Bonus bonus, List<Quest> quests) {
        db.sql("INSERT INTO quest_rounds (user_id, period, starts, bonus_json) VALUES (:user, :period, :start, :bonus::jsonb)")
                .param("user", userId).param("period", slot.key()).param("start", start).param("bonus", json.write(bonus)).update();
        for (Quest quest : quests) {
            db.sql("INSERT INTO player_quests (user_id, period, metric, org, target, quest_json) "
                            + "VALUES (:user, :period, :metric, :org, :target, :quest::jsonb)")
                    .param("user", userId).param("period", slot.key()).param("metric", quest.metric().name())
                    .param("org", quest.org(), Types.VARCHAR).param("target", quest.target()).param("quest", json.write(quest)).update();
        }
    }

    /** Am Feiertag haben alle dieselben Ziele, soweit sie zu schaffen sind. */
    static List<Quest> festive(HolidayPlan plan, Set<String> able, long days) {
        return plan.quests().quests().stream().filter(q -> isPossible(q, able) && (q.metric() != Metric.DAYS || q.target() <= days)
                && (q.metric() != Metric.CATCH || plan.catchSeconds() > 0)).limit(plan.quests().count()).toList();
    }

    /** Verschiebt das Team den Beginn weiter, ist es ein neuer Durchlauf. */
    private static final int SAME_RUN_DAYS = 180;
    /** Schneller als mit diesem Anteil der üblichen Zeit taucht keine zweite Figur auf. */
    private static final double SOONEST = 0.6;

    /** Der Spieler hat eine Figur angeklickt. Zu schnell hintereinander zählt nur einmal. */
    @Transactional
    public Overview catchFigure(long userId) {
        if (!lock(userId)) {
            throw ApiException.conflict("Missionen sind zurzeit abgeschaltet.");
        }
        HolidayCalendar.Current current = renew(userId);
        if (current == null || current.plan().catchSeconds() == 0) {
            throw ApiException.conflict("Der Feiertag ist schon vorbei.");
        }
        Instant now = Sql.now();
        String period = current.holiday().name();
        if (db.sql("UPDATE quest_rounds SET caught_at = :now WHERE user_id = :user AND period = :period AND (caught_at IS NULL OR caught_at <= :before)")
                .param("now", Sql.ts(now)).param("before", Sql.ts(now.minusMillis(Math.round(current.plan().catchSeconds() * 1000 * SOONEST))))
                .param("user", userId).param("period", period).update() == 1
                && db.sql("UPDATE player_quests SET progress = progress + 1 WHERE user_id = :user AND period = :period AND metric = 'CATCH' AND progress < target")
                .param("user", userId).param("period", period).update() > 0) {
            events.publishEvent(new QuestsChanged(userId));
        }
        return view(userId, current);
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

    /** Vergangene Feiertage zählen nicht weiter. */
    private static final String RUNNING = " AND period NOT IN (SELECT period FROM quest_rounds WHERE user_id = :user AND settled)";

    private int add(long userId, Count count) {
        if (count.amount < 0) {
            // Nach einer Erstattung zählt auch Geschafftes nicht mehr, solange es nicht abgeholt ist.
            return db.sql("UPDATE player_quests q SET progress = greatest(0, progress + :amount) WHERE user_id = :user AND metric = :metric "
                            + "AND claimed_at IS NULL AND progress > 0 AND EXISTS (SELECT 1 FROM quest_rounds r "
                            + "WHERE r.user_id = q.user_id AND r.period = q.period AND NOT r.settled AND (CAST(:since AS date) IS NULL OR r.starts <= :since))")
                    .param("since", count.since == null ? null : LocalDate.ofInstant(count.since, ZONE), Types.DATE)
                    .param("user", userId).param("metric", count.metric.name()).param("amount", count.amount).update();
        }
        return db.sql("UPDATE player_quests SET progress = least(target, progress + :amount) WHERE user_id = :user AND metric = :metric "
                        + "AND (org IS NULL OR org = :org) AND progress < target" + RUNNING)
                .param("user", userId).param("metric", count.metric.name()).param("org", count.org, Types.VARCHAR).param("amount", count.amount).update()
                + (count.metric != Metric.MISSIONS ? 0
                : db.sql("UPDATE player_quests SET progress = progress + 1, last_day = :today WHERE user_id = :user AND metric = 'DAYS' "
                        + "AND last_day IS DISTINCT FROM :today AND progress < target" + RUNNING)
                .param("user", userId).param("today", LocalDate.now(ZONE)).update());
    }

    /** @param id {@code null} holt alles ab, was bereitliegt */
    @Transactional
    public Claim claim(long userId, Long id) {
        if (!lock(userId)) {
            throw ApiException.conflict("Missionen sind zurzeit abgeschaltet.");
        }
        HolidayCalendar.Current current = renew(userId);
        Haul all = new Haul();
        boolean found = false;
        // Abgeholte tägliche Missionen können eine wöchentliche oder monatliche fertig machen.
        for (Slot slot : slots(current)) {
            List<PlayerQuest> mine = quests(userId, slot).stream().filter(q -> id == null || q.id == id).toList();
            if (id != null && mine.stream().anyMatch(q -> !q.ready())) {
                throw ApiException.conflict(mine.get(0).claimed ? "Diese Belohnung hast du schon abgeholt." : "Diese Mission ist noch nicht geschafft.");
            }
            Haul haul = new Haul();
            for (PlayerQuest quest : mine.stream().filter(PlayerQuest::ready).toList()) {
                found = true;
                pay(userId, slot, quest, haul);
            }
            payBonus(userId, slot, haul);
            hand(userId, slot, haul, "");
            all.credits += haul.credits;
            all.boosters.addAll(haul.boosters);
        }
        if (!found) {
            throw ApiException.conflict("Gerade liegt keine Belohnung bereit.");
        }
        events.publishEvent(new QuestsChanged(userId));
        return new Claim(all.credits, all.boosters, view(userId, current));
    }

    private void pay(long userId, Slot slot, PlayerQuest quest, Haul haul) {
        db.sql("UPDATE player_quests SET claimed_at = now() WHERE id = :id").param("id", quest.id).update();
        haul.credits += quest.quest.credits();
        haul.boosters.addAll(quest.quest.boosters());
        if (slot.period == Period.DAY || slot.period == Period.WEEK) {
            add(userId, new Count(slot.period == Period.DAY ? Metric.DAILIES : Metric.WEEKLIES, null, 1, null));
        }
    }

    /** Sind alle Missionen des Zeitraums abgeholt, gibt es etwas obendrauf. */
    private void payBonus(long userId, Slot slot, Haul haul) {
        if (db.sql("UPDATE quest_rounds r SET bonus_paid = true WHERE user_id = :user AND period = :period AND NOT bonus_paid "
                        + "AND EXISTS (SELECT 1 FROM player_quests q WHERE q.user_id = r.user_id AND q.period = r.period) "
                        + "AND NOT EXISTS (SELECT 1 FROM player_quests q WHERE q.user_id = r.user_id AND q.period = r.period AND q.claimed_at IS NULL)")
                .param("user", userId).param("period", slot.key()).update() == 0) {
            return;
        }
        Bonus bonus = json.read(db.sql("SELECT bonus_json FROM quest_rounds WHERE user_id = :user AND period = :period").param("user", userId)
                .param("period", slot.key()).query(String.class).single(), BONUS);
        haul.credits += bonus.credits();
        haul.boosters.addAll(bonus.boosters());
        if (bonus.random()) {
            haul.boosters.add(boosters.random(userId));
        }
    }

    private void hand(long userId, Slot slot, Haul haul, String note) {
        haul.boosters.forEach(gift -> boosters.give(userId, gift, slot.label()));
        if (haul.credits > 0) {
            economy.book(userId, haul.credits, slot.label() + note, "quest", null);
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
        return Period.REGULAR.stream().map(p -> stats(new Slot(p, null), p.start(today))).toList();
    }

    /** Zahlen des laufenden Durchlaufs. */
    public Stats stats(Holiday holiday, LocalDate start) {
        return stats(new Slot(Period.HOLIDAY, holiday), start);
    }

    private Stats stats(Slot slot, LocalDate start) {
        return db.sql("SELECT count(DISTINCT r.user_id), count(q.id), count(q.id) FILTER (WHERE q.progress >= q.target), "
                        + "count(q.claimed_at) FROM quest_rounds r LEFT JOIN player_quests q USING (user_id, period) WHERE r.period = :period AND r.starts >= :start")
                .param("period", slot.key()).param("start", start)
                .query((rs, i) -> new Stats(slot.period, rs.getLong(1), rs.getLong(2), rs.getLong(3), rs.getLong(4))).single();
    }
}
