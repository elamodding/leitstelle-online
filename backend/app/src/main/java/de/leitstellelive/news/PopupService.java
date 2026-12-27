package de.leitstellelive.news;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.WorldChanged;
import de.leitstellelive.core.Sql;
import de.leitstellelive.events.WorldRefresh;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.news.NewsService.Audience;
import de.leitstellelive.news.NewsService.Level;
import de.leitstellelive.ranks.RankService;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Nachrichten des Teams, die im Spiel als Fenster aufgehen. Jeder Spieler sieht sie einmal. */
@Service
public class PopupService {

    /**
     * @param button  Aufschrift des Knopfs zum {@code link}, beide fehlen ohne Knopf
     * @param reach   Konten, für die sie gedacht ist
     * @param read    Konten, die sie schon geschlossen haben
     */
    public record Popup(long id, String title, String text, Level level, String button, String link, Audience audience, Long allianceId, String alliance,
                        Long rankFrom, Long rankTo, Instant startAt, Instant endAt, long reach, long read) {
    }

    /**
     * Was ein Spieler davon sieht.
     *
     * @param round steigt, wenn das Team sie allen noch einmal zeigt
     */
    public record Shown(long id, int round, String title, String text, Level level, String button, String link) {
    }

    private static final String SELECT = "SELECT n.*, a.name AS alliance, (SELECT count(*) FROM users u WHERE u.session_owner_id IS NULL AND " + NewsService.MEANT + ") AS reach, "
            + "(SELECT count(*) FROM popup_reads r WHERE r.popup_id = n.id) AS read FROM popups n LEFT JOIN alliances a ON a.id = n.alliance_id ";

    private final JdbcClient db;
    private final JobService jobs;
    private final RankService ranks;
    private final ApplicationEventPublisher events;

    PopupService(JdbcClient db, JobService jobs, RankService ranks, ApplicationEventPublisher events) {
        this.db = db;
        this.jobs = jobs;
        this.ranks = ranks;
        this.events = events;
    }

    /** Was dieser Spieler noch nicht geschlossen hat, das älteste zuerst. */
    public List<Shown> open(long userId) {
        return db.sql("SELECT n.id, n.round, n.title, n.text, n.level, n.button, n.link FROM popups n JOIN users u ON u.id = :user WHERE n.start_at <= now() AND n.end_at > now() "
                        + "AND NOT EXISTS (SELECT 1 FROM popup_reads r WHERE r.popup_id = n.id AND r.user_id = u.id) AND " + NewsService.MEANT + " ORDER BY n.start_at, n.id")
                .param("user", userId).query((rs, i) -> new Shown(rs.getLong(1), rs.getInt(2), rs.getString(3), rs.getString(4), Level.valueOf(rs.getString(5)), rs.getString(6), rs.getString(7))).list();
    }

    /** Nur wer sie auch gezeigt bekommt, zählt als Leser. */
    @Transactional
    public void read(long userId, long id) {
        if (open(userId).stream().anyMatch(p -> p.id == id)) {
            db.sql("INSERT INTO popup_reads (popup_id, user_id) VALUES (:id, :user) ON CONFLICT DO NOTHING").param("id", id).param("user", userId).update();
        }
    }

    public List<Popup> all() {
        return db.sql(SELECT + "ORDER BY n.end_at DESC, n.id DESC LIMIT 100").query(PopupService::popup).list();
    }

    public Optional<Popup> find(long id) {
        return db.sql(SELECT + "WHERE n.id = :id").param("id", id).query(PopupService::popup).optional();
    }

    /**
     * Mit Nummer 0 entsteht eine neue.
     *
     * @param again wer sie schon geschlossen hat, bekommt sie noch einmal
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public long save(Popup p, boolean again) {
        NewsService.requireAudience(db, ranks, p.audience, p.allianceId, p.rankFrom, p.rankTo);
        var statement = p.id == 0 ? db.sql("""
                        INSERT INTO popups (title, text, level, button, link, audience, alliance_id, rank_from, rank_to, start_at, end_at)
                        VALUES (:title, :text, :level, :button, :link, :audience, :alliance, :rankFrom, :rankTo, :start, :end) RETURNING id""")
                : db.sql("""
                        UPDATE popups SET title = :title, text = :text, level = :level, button = :button, link = :link, audience = :audience,
                            alliance_id = :alliance, rank_from = :rankFrom, rank_to = :rankTo, start_at = :start, end_at = :end
                        WHERE id = :id RETURNING id""").param("id", p.id);
        long id = statement.param("title", p.title).param("text", p.text).param("level", p.level.name())
                .param("button", p.button, Types.VARCHAR).param("link", p.link, Types.VARCHAR).param("audience", p.audience.name())
                .param("alliance", p.audience == Audience.ALLIANCE ? p.allianceId : null, Types.BIGINT)
                .param("rankFrom", p.audience == Audience.LEVEL ? p.rankFrom : null, Types.BIGINT)
                .param("rankTo", p.audience == Audience.LEVEL ? p.rankTo : null, Types.BIGINT)
                .param("start", Sql.ts(p.startAt)).param("end", Sql.ts(p.endAt)).query(Long.class).optional()
                .orElseThrow(() -> ApiException.notFound("Dieses Pop-up gibt es nicht mehr."));
        if (again) {
            db.sql("DELETE FROM popup_reads WHERE popup_id = :id").param("id", id).update();
            db.sql("UPDATE popups SET round = round + 1 WHERE id = :id").param("id", id).update();
        }
        jobs.schedule(WorldRefresh.JOB, id, p.startAt);
        jobs.schedule(WorldRefresh.JOB, id, p.endAt);
        events.publishEvent(new WorldChanged());
        return id;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void delete(long id) {
        db.sql("DELETE FROM popups WHERE id = :id").param("id", id).update();
        events.publishEvent(new WorldChanged());
    }

    private static Popup popup(ResultSet rs, int row) throws SQLException {
        return new Popup(rs.getLong("id"), rs.getString("title"), rs.getString("text"), Level.valueOf(rs.getString("level")), rs.getString("button"), rs.getString("link"),
                Audience.valueOf(rs.getString("audience")), Sql.nullableLong(rs, "alliance_id"), rs.getString("alliance"), Sql.nullableLong(rs, "rank_from"),
                Sql.nullableLong(rs, "rank_to"), Sql.instant(rs, "start_at"), Sql.instant(rs, "end_at"), rs.getLong("reach"), rs.getLong("read"));
    }
}
