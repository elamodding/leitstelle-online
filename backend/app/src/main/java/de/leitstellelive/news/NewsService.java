package de.leitstellelive.news;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.WorldChanged;
import de.leitstellelive.core.Sql;
import de.leitstellelive.events.WorldRefresh;
import de.leitstellelive.jobs.JobService;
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

/** Ankündigungen als Banner und Neuigkeiten. */
@Service
public class NewsService {

    public enum Level { INFO, WARNING }

    public enum Audience { ALL, ALLIANCE, LEVEL }

    public record Announcement(long id, String text, Level level, Audience audience, Long allianceId, String alliance,
                               Long rankFrom, Long rankTo, Instant startAt, Instant endAt) {
    }

    /** Was ein Spieler davon sieht. */
    public record Banner(long id, String text, Level level) {
    }

    /**
     * @param publishedAt {@code null} bei Entwürfen
     * @param onSite      steht auch auf der News-Website, @param pinned dort ganz oben
     * @param imageAt     Stand des Titelbilds, {@code null} ohne Bild
     */
    public record Article(long id, String title, String text, String author, Instant publishedAt, Instant updatedAt, boolean onSite, boolean pinned, Instant imageAt) {
    }

    public record Picture(String mediaType, byte[] data) {
    }

    private static final String ARTICLES = "SELECT n.*, i.updated_at AS image_at FROM news n LEFT JOIN news_images i ON i.news_id = n.id ";

    /** Ist das Konto {@code u} gemeint? {@code n} ist die Ankündigung oder das Pop-up. */
    static final String MEANT = "(n.audience = 'ALL' OR n.audience = 'ALLIANCE' AND n.alliance_id = (SELECT m.alliance_id FROM alliance_members m WHERE m.user_id = u.id) "
            + "OR n.audience = 'LEVEL' AND " + RankService.between("n.rank_from", "n.rank_to") + ")";
    private static final String SELECT =
            "SELECT n.*, a.name AS alliance FROM announcements n LEFT JOIN alliances a ON a.id = n.alliance_id ";

    private final JdbcClient db;
    private final JobService jobs;
    private final RankService ranks;
    private final ApplicationEventPublisher events;

    NewsService(JdbcClient db, JobService jobs, RankService ranks, ApplicationEventPublisher events) {
        this.db = db;
        this.jobs = jobs;
        this.ranks = ranks;
        this.events = events;
    }

    /** Laufende Ankündigungen für diesen Spieler, Warnungen zuerst. */
    public List<Banner> banners(long userId) {
        return db.sql("SELECT n.id, n.text, n.level FROM announcements n JOIN users u ON u.id = :user "
                        + "WHERE n.start_at <= now() AND n.end_at > now() AND " + MEANT + " ORDER BY n.level DESC, n.start_at, n.id")
                .param("user", userId).query((rs, i) -> new Banner(rs.getLong(1), rs.getString(2),
                        Level.valueOf(rs.getString(3)))).list();
    }

    public List<Announcement> announcements() {
        return db.sql(SELECT + "ORDER BY n.end_at DESC, n.id DESC LIMIT 100").query(NewsService::announcement).list();
    }

    public Optional<Announcement> announcement(long id) {
        return db.sql(SELECT + "WHERE n.id = :id").param("id", id).query(NewsService::announcement).optional();
    }

    /** Mit Nummer 0 entsteht eine neue. */
    @Transactional(propagation = Propagation.MANDATORY)
    public long save(Announcement a) {
        requireAudience(db, ranks, a.audience, a.allianceId, a.rankFrom, a.rankTo);
        var statement = a.id == 0 ? db.sql("""
                        INSERT INTO announcements (text, level, audience, alliance_id, rank_from, rank_to, start_at, end_at)
                        VALUES (:text, :level, :audience, :alliance, :rankFrom, :rankTo, :start, :end) RETURNING id""")
                : db.sql("""
                        UPDATE announcements SET text = :text, level = :level, audience = :audience,
                            alliance_id = :alliance, rank_from = :rankFrom, rank_to = :rankTo, start_at = :start, end_at = :end
                        WHERE id = :id RETURNING id""").param("id", a.id);
        long id = statement.param("text", a.text).param("level", a.level.name()).param("audience", a.audience.name())
                .param("alliance", a.audience == Audience.ALLIANCE ? a.allianceId : null, Types.BIGINT)
                .param("rankFrom", a.audience == Audience.LEVEL ? a.rankFrom : null, Types.BIGINT)
                .param("rankTo", a.audience == Audience.LEVEL ? a.rankTo : null, Types.BIGINT)
                .param("start", Sql.ts(a.startAt)).param("end", Sql.ts(a.endAt)).query(Long.class).optional()
                .orElseThrow(() -> ApiException.notFound("Diese Ankündigung gibt es nicht mehr."));
        jobs.schedule(WorldRefresh.JOB, id, a.startAt);
        jobs.schedule(WorldRefresh.JOB, id, a.endAt);
        events.publishEvent(new WorldChanged());
        return id;
    }

    static void requireAudience(JdbcClient db, RankService ranks, Audience audience, Long allianceId, Long rankFrom, Long rankTo) {
        if (audience == Audience.ALLIANCE && db.sql("SELECT count(*) FROM alliances WHERE id = :id").param("id", allianceId, Types.BIGINT).query(Long.class).single() == 0) {
            throw ApiException.badRequest("Wähle einen Verbund.");
        }
        if (audience == Audience.LEVEL) {
            ranks.requireRange(rankFrom, rankTo);
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteAnnouncement(long id) {
        db.sql("DELETE FROM announcements WHERE id = :id").param("id", id).update();
        events.publishEvent(new WorldChanged());
    }

    /** Veröffentlichte Artikel, neueste zuerst. */
    public List<Article> published() {
        return db.sql(ARTICLES + "WHERE n.published_at IS NOT NULL ORDER BY n.published_at DESC, n.id DESC LIMIT 30")
                .query(NewsService::article).list();
    }

    /** Was die News-Website davon zeigt, neueste zuerst. */
    public List<Article> onSite() {
        return db.sql(ARTICLES + "WHERE n.published_at IS NOT NULL AND n.on_site ORDER BY n.published_at DESC, n.id DESC LIMIT 1000").query(NewsService::article).list();
    }

    public Optional<Picture> picture(long id) {
        return db.sql("SELECT media_type, data FROM news_images WHERE news_id = :id").param("id", id).query((rs, i) -> new Picture(rs.getString(1), rs.getBytes(2))).optional();
    }

    /** @param picture {@code null} nimmt das Bild weg */
    @Transactional(propagation = Propagation.MANDATORY)
    public void savePicture(long id, Picture picture) {
        db.sql("DELETE FROM news_images WHERE news_id = :id").param("id", id).update();
        if (picture != null) {
            db.sql("INSERT INTO news_images (news_id, media_type, data) VALUES (:id, :type, :data)").param("id", id).param("type", picture.mediaType).param("data", picture.data).update();
        }
        if (article(id).filter(a -> a.publishedAt() != null).isPresent()) {
            events.publishEvent(new WorldChanged());
        }
    }

    /** Zeitpunkt der letzten Veröffentlichung, daran erkennt der Client Ungelesenes. */
    public Optional<Instant> latest() {
        return db.sql("SELECT max(published_at) AS at FROM news")
                .query((rs, i) -> Optional.ofNullable(Sql.instant(rs, "at"))).single();
    }

    public List<Article> articles() {
        return db.sql(ARTICLES + "ORDER BY n.published_at DESC NULLS FIRST, n.id DESC LIMIT 200")
                .query(NewsService::article).list();
    }

    public Optional<Article> article(long id) {
        return db.sql(ARTICLES + "WHERE n.id = :id").param("id", id).query(NewsService::article).optional();
    }

    /** Beim ersten Veröffentlichen zählt der Zeitpunkt, spätere Korrekturen lassen ihn stehen. */
    @Transactional(propagation = Propagation.MANDATORY)
    public long saveArticle(long id, String title, String text, String author, boolean publish, boolean onSite, boolean pinned) {
        var statement = id == 0 ? db.sql("INSERT INTO news (title, text, on_site, pinned, author, published_at) VALUES (:title, :text, :onSite, :pinned, "
                        + ":author, CASE WHEN :publish THEN now() END) RETURNING id").param("author", author)
                : db.sql("UPDATE news SET title = :title, text = :text, on_site = :onSite, pinned = :pinned, "
                        + "updated_at = CASE WHEN title <> :title OR text <> :text THEN now() ELSE updated_at END, "
                        + "published_at = CASE WHEN :publish THEN coalesce(published_at, now()) END "
                        + "WHERE id = :id RETURNING id").param("id", id);
        long saved = statement.param("title", title).param("text", text).param("publish", publish).param("onSite", onSite).param("pinned", pinned).query(Long.class)
                .optional().orElseThrow(() -> ApiException.notFound("Diesen Artikel gibt es nicht mehr."));
        events.publishEvent(new WorldChanged());
        return saved;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteArticle(long id) {
        db.sql("DELETE FROM news WHERE id = :id").param("id", id).update();
        events.publishEvent(new WorldChanged());
    }

    private static Announcement announcement(ResultSet rs, int row) throws SQLException {
        return new Announcement(rs.getLong("id"), rs.getString("text"), Level.valueOf(rs.getString("level")),
                Audience.valueOf(rs.getString("audience")), Sql.nullableLong(rs, "alliance_id"),
                rs.getString("alliance"), Sql.nullableLong(rs, "rank_from"), Sql.nullableLong(rs, "rank_to"),
                Sql.instant(rs, "start_at"), Sql.instant(rs, "end_at"));
    }

    private static Article article(ResultSet rs, int row) throws SQLException {
        return new Article(rs.getLong("id"), rs.getString("title"), rs.getString("text"), rs.getString("author"),
                Sql.instant(rs, "published_at"), Sql.instant(rs, "updated_at"), rs.getBoolean("on_site"), rs.getBoolean("pinned"), Sql.instant(rs, "image_at"));
    }
}
