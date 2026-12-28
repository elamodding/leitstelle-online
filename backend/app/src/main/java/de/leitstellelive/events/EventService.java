package de.leitstellelive.events;

import com.fasterxml.jackson.core.type.TypeReference;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.EventProgressChanged;
import de.leitstellelive.core.GameEvents.MissionFinished;
import de.leitstellelive.core.GameEvents.WorldChanged;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.ShortCache;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.routing.LatLon;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Events und ihre Wirkung auf Credits, Preise und Einsätze, dazu Fortschritt und Belohnung der Spieler. */
@Service
public class EventService {

    /** Sicht eines Spielers. {@code claimed}: Belohnung schon abgeholt. */
    public record PlayerEvent(GameEvent event, boolean running, int missions, boolean claimed) {
    }

    /** So lange nach dem Ende lässt sich eine erreichte Belohnung noch abholen. */
    private static final Duration CLAIM_TIME = Duration.ofDays(7);
    private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {
    };
    private static final TypeReference<List<LatLon>> POINTS = new TypeReference<>() {
    };

    private final JdbcClient db;
    private final Json json;
    private final EconomyService economy;
    private final JobService jobs;
    private final ApplicationEventPublisher publisher;
    private final ShortCache<List<GameEvent>> cache = new ShortCache<>(this::load);

    EventService(JdbcClient db, Json json, EconomyService economy, JobService jobs,
                 ApplicationEventPublisher publisher) {
        this.db = db;
        this.json = json;
        this.economy = economy;
        this.jobs = jobs;
        this.publisher = publisher;
    }

    public List<GameEvent> running() {
        Instant now = Sql.now();
        return cache.get().stream().filter(e -> e.isRunning(now)).toList();
    }

    public void forget() {
        cache.forget();
    }

    /** Zuschläge gleichzeitiger Events zählen zusammen. */
    public double creditsFactor() {
        return 1 + running().stream().mapToInt(GameEvent::creditsPercent).sum() / 100.0;
    }

    /** Beim Rabatt zählt nur der höchste. */
    public double discountFactor() {
        return 1 - running().stream().mapToInt(GameEvent::discountPercent).max().orElse(0) / 100.0;
    }

    /** @param stations Orte der eigenen Wachen, nur bei Events mit Gebiet nötig */
    public double rateFactor(Supplier<List<LatLon>> stations) {
        List<GameEvent> events = running().stream().filter(e -> e.ratePercent() > 0).toList();
        if (events.isEmpty()) {
            return 1;
        }
        List<LatLon> own = events.stream().anyMatch(e -> e.area() != null) ? stations.get() : List.of();
        return 1 + events.stream().filter(e -> e.area() == null || own.stream().anyMatch(e::covers))
                .mapToInt(GameEvent::ratePercent).sum() / 100.0;
    }

    /**
     * Entscheidet, ob der nächste Einsatz zu den zusätzlichen eines Events mit Gebiet gehört, passend zum Anteil an
     * {@link #rateFactor}. Dann entsteht er nur bei Wachen in diesem Gebiet.
     */
    public Optional<GameEvent> drawArea(List<LatLon> stations) {
        List<GameEvent> events = running().stream().filter(e -> e.ratePercent() > 0
                && (e.area() == null || stations.stream().anyMatch(e::covers))).toList();
        int ticket = ThreadLocalRandom.current().nextInt(100 + events.stream().mapToInt(GameEvent::ratePercent).sum());
        for (GameEvent event : events) {
            ticket -= event.ratePercent();
            if (ticket < 0) {
                return Optional.of(event).filter(e -> e.area() != null);
            }
        }
        return Optional.empty();
    }

    /**
     * So viel häufiger kommt die Vorlage durch Events vor, 0 wenn keines sie nennt.
     *
     * @param stations Wachen, bei denen der Einsatz entstehen könnte
     */
    public int templateFactor(String template, List<LatLon> stations) {
        return running().stream().filter(e -> e.templates().contains(template) && stations.stream().anyMatch(e::covers))
                .mapToInt(GameEvent::templateFactor).max().orElse(0);
    }

    /** Liegt die Wache im Gebiet eines Events, das diese Vorlage nennt? */
    public boolean isBoosted(String template, LatLon station) {
        return running().stream().anyMatch(e -> e.area() != null && e.templates().contains(template)
                && e.covers(station));
    }

    public List<GameEvent> all() {
        return db.sql("SELECT * FROM events ORDER BY end_at DESC, id DESC LIMIT 100").query(this::map).list();
    }

    /** Was jeder wissen darf: begonnene Events und solche, die das Team vorher ankündigt. */
    public List<GameEvent> open() {
        return db.sql("SELECT * FROM events WHERE start_at <= now() OR announced ORDER BY start_at DESC, id DESC LIMIT 500").query(this::map).list();
    }

    public Optional<GameEvent> find(long id) {
        return db.sql("SELECT * FROM events WHERE id = :id").param("id", id).query(this::map).optional();
    }

    /** @param event mit Nummer 0 entsteht ein neues */
    @Transactional(propagation = Propagation.MANDATORY)
    public long save(GameEvent event) {
        var statement = event.id() == 0 ? db.sql("""
                        INSERT INTO events (name, description, theme, start_at, end_at, credits_percent, discount_percent,
                            rate_percent, templates_json, template_factor, area_json, goal, reward_credits, announced)
                        VALUES (:name, :description, :theme, :start, :end, :credits, :discount, :rate, :templates::jsonb,
                            :factor, :area::jsonb, :goal, :reward, :announced) RETURNING id""")
                : db.sql("""
                        UPDATE events SET name = :name, description = :description, theme = :theme, start_at = :start,
                            end_at = :end, credits_percent = :credits, discount_percent = :discount,
                            rate_percent = :rate, templates_json = :templates::jsonb, template_factor = :factor,
                            area_json = :area::jsonb, goal = :goal, reward_credits = :reward, announced = :announced
                        WHERE id = :id RETURNING id""").param("id", event.id());
        long id = statement.param("name", event.name()).param("description", event.description())
                .param("theme", event.theme().name()).param("start", Sql.ts(event.startAt()))
                .param("end", Sql.ts(event.endAt())).param("credits", event.creditsPercent())
                .param("discount", event.discountPercent()).param("rate", event.ratePercent())
                .param("templates", json.write(event.templates())).param("factor", event.templateFactor())
                .param("area", event.area() == null ? null : json.write(event.area()), Types.VARCHAR)
                .param("goal", event.goal()).param("reward", event.rewardCredits()).param("announced", event.announced()).query(Long.class).optional()
                .orElseThrow(() -> ApiException.notFound("Dieses Event gibt es nicht mehr."));
        jobs.schedule(WorldRefresh.JOB, id, event.startAt());
        jobs.schedule(WorldRefresh.JOB, id, event.endAt());
        changed();
        return id;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void delete(long id) {
        db.sql("DELETE FROM events WHERE id = :id").param("id", id).update();
        changed();
    }

    private void changed() {
        forget();
        publisher.publishEvent(new WorldChanged());
    }

    /** Laufende Events und beendete, deren Belohnung noch abzuholen ist. */
    public List<PlayerEvent> of(long userId) {
        Instant now = Sql.now();
        return db.sql("""
                        SELECT e.*, coalesce(p.missions, 0) AS missions, p.claimed_at IS NOT NULL AS claimed
                        FROM events e LEFT JOIN event_progress p ON p.event_id = e.id AND p.user_id = :user
                        WHERE e.start_at <= :now AND (e.end_at > :now OR e.end_at > :since AND e.goal > 0
                            AND p.missions >= e.goal AND p.claimed_at IS NULL)
                        ORDER BY e.end_at, e.id""")
                .param("user", userId).param("now", Sql.ts(now)).param("since", Sql.ts(now.minus(CLAIM_TIME)))
                .query((rs, i) -> {
                    GameEvent event = map(rs, i);
                    return new PlayerEvent(event, event.isRunning(now), rs.getInt("missions"),
                            rs.getBoolean("claimed"));
                }).list();
    }

    /** Zählt abgeschlossene Einsätze mit Vergütung für laufende Events mit Belohnung. */
    @EventListener
    void onFinished(MissionFinished finished) {
        List<GameEvent> events = running().stream().filter(e -> e.goal() > 0).toList();
        if (!finished.success() || events.isEmpty()) {
            return;
        }
        for (long userId : new TreeSet<>(finished.credits().keySet())) {
            if (finished.credits().get(userId) <= 0) {
                continue;
            }
            for (GameEvent event : events) {
                // Ein gerade gelöschtes Event zählt nicht mehr.
                db.sql("INSERT INTO event_progress (event_id, user_id, missions) "
                                + "SELECT id, :user, 1 FROM events WHERE id = :event "
                                + "ON CONFLICT (event_id, user_id) DO UPDATE SET missions = event_progress.missions + 1")
                        .param("event", event.id()).param("user", userId).update();
            }
            publisher.publishEvent(new EventProgressChanged(userId));
        }
    }

    @Transactional
    public void claim(long userId, long eventId) {
        db.sql("SELECT id FROM users WHERE id = :id FOR UPDATE").param("id", userId).query(Long.class).single();
        PlayerEvent mine = of(userId).stream().filter(e -> e.event().id() == eventId).findFirst()
                .orElseThrow(() -> ApiException.notFound("Dieses Event ist vorbei."));
        GameEvent event = mine.event();
        if (event.goal() == 0 || mine.missions() < event.goal()) {
            throw ApiException.conflict("Du hast das Ziel noch nicht erreicht.");
        }
        if (mine.claimed()) {
            throw ApiException.conflict("Diese Belohnung hast du schon abgeholt.");
        }
        db.sql("UPDATE event_progress SET claimed_at = now() WHERE event_id = :event AND user_id = :user")
                .param("event", eventId).param("user", userId).update();
        if (event.rewardCredits() > 0) {
            economy.book(userId, event.rewardCredits(), "Event-Belohnung: " + event.name(), "event", eventId);
        }
        publisher.publishEvent(new EventProgressChanged(userId));
    }

    private GameEvent map(ResultSet rs, int row) throws SQLException {
        return new GameEvent(rs.getLong("id"), rs.getString("name"), rs.getString("description"),
                GameEvent.Theme.valueOf(rs.getString("theme")), Sql.instant(rs, "start_at"), Sql.instant(rs, "end_at"),
                rs.getInt("credits_percent"), rs.getInt("discount_percent"), rs.getInt("rate_percent"),
                json.read(rs.getString("templates_json"), STRINGS), rs.getInt("template_factor"),
                json.read(rs.getString("area_json"), POINTS), rs.getInt("goal"), rs.getLong("reward_credits"), rs.getBoolean("announced"));
    }

    private List<GameEvent> load() {
        return db.sql("SELECT * FROM events WHERE end_at > now() ORDER BY start_at, id").query(this::map).list();
    }
}
