package de.leitstellelive.news;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.WorldChanged;
import de.leitstellelive.core.Sql;
import de.leitstellelive.events.WorldRefresh;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.news.NewsService.Audience;
import de.leitstellelive.news.NewsService.Level;
import de.leitstellelive.news.PopupFeedback.Question;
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
     * @param question Frage dazu, {@code null} ohne
     * @param answers  wie viele geantwortet haben
     * @param average  Durchschnitt bei Sternen, Gesichtern und Skala
     */
    public record Popup(long id, String title, String text, Level level, String button, String link, Audience audience, Long allianceId, String alliance,
                        Long rankFrom, Long rankTo, Instant startAt, Instant endAt, long reach, long read, Question question, long answers, Double average) {
    }

    /**
     * Was ein Spieler davon sieht.
     *
     * @param round steigt, wenn das Team sie allen noch einmal zeigt
     * @param wish  Gruß zum Jahreswechsel
     */
    public record Shown(long id, int round, String title, String text, Level level, String button, String link, Question question, boolean wish) {
    }

    private static final String SELECT = "SELECT n.*, a.name AS alliance, (SELECT count(*) FROM users u WHERE u.session_owner_id IS NULL AND " + NewsService.MEANT + ") AS reach, "
            + "(SELECT count(*) FROM popup_reads r WHERE r.popup_id = n.id) AS read, "
            + "(SELECT count(*) FROM popup_answers w WHERE w.popup_id = n.id) AS answers, "
            + "(SELECT avg(w.rating)::float8 FROM popup_answers w WHERE w.popup_id = n.id AND n.question_kind <> 'YES_NO') AS average FROM popups n LEFT JOIN alliances a ON a.id = n.alliance_id ";

    private final JdbcClient db;
    private final JobService jobs;
    private final RankService ranks;
    private final PopupFeedback feedback;
    private final ApplicationEventPublisher events;

    PopupService(JdbcClient db, JobService jobs, RankService ranks, PopupFeedback feedback, ApplicationEventPublisher events) {
        this.db = db;
        this.jobs = jobs;
        this.ranks = ranks;
        this.feedback = feedback;
        this.events = events;
    }

    /** Was dieser Spieler noch nicht geschlossen hat, das älteste zuerst. */
    public List<Shown> open(long userId) {
        return db.sql("SELECT n.* FROM popups n JOIN users u ON u.id = :user WHERE n.start_at <= now() AND n.end_at > now() "
                        + "AND NOT EXISTS (SELECT 1 FROM popup_reads r WHERE r.popup_id = n.id AND r.user_id = u.id) AND " + NewsService.MEANT + " ORDER BY n.start_at, n.id")
                .param("user", userId).query((rs, i) -> new Shown(rs.getLong("id"), rs.getInt("round"), rs.getString("title"), rs.getString("text"),
                        Level.valueOf(rs.getString("level")), rs.getString("button"), rs.getString("link"), Question.of(rs), rs.getObject("new_year") != null)).list();
    }

    /** Nur wer sie auch gezeigt bekommt, zählt als Leser. */
    @Transactional
    public void read(long userId, long id) {
        if (open(userId).stream().anyMatch(p -> p.id == id)) {
            db.sql("INSERT INTO popup_reads (popup_id, user_id) VALUES (:id, :user) ON CONFLICT DO NOTHING").param("id", id).param("user", userId).update();
        }
    }

    /** Beantwortet die Frage und schließt das Pop-up damit. */
    @Transactional
    public void answer(long userId, long id, Integer rating, List<Integer> picks, String text) {
        // Hält die Frage fest, solange die Antwort dazu eingetragen wird.
        db.sql("SELECT id FROM popups WHERE id = :id FOR SHARE").param("id", id).query(Long.class).optional();
        Shown popup = open(userId).stream().filter(p -> p.id == id && p.question != null).findFirst()
                .orElseThrow(() -> ApiException.conflict("Diese Frage ist nicht mehr offen."));
        feedback.answer(id, userId, popup.question, rating, picks, text);
        read(userId, id);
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
        Question question = PopupFeedback.checked(p.question);
        if (p.id != 0) {
            db.sql("SELECT * FROM popups WHERE id = :id FOR UPDATE").param("id", p.id).query((rs, i) -> Optional.ofNullable(Question.of(rs))).optional()
                    .ifPresent(before -> feedback.requireUnanswered(p.id, before.orElse(null), question));
        }
        var statement = p.id == 0 ? db.sql("""
                        INSERT INTO popups (title, text, level, button, link, audience, alliance_id, rank_from, rank_to, start_at, end_at,
                            question, question_kind, question_options, question_comment)
                        VALUES (:title, :text, :level, :button, :link, :audience, :alliance, :rankFrom, :rankTo, :start, :end,
                            :question, :kind, :options, :comment) RETURNING id""")
                : db.sql("""
                        UPDATE popups SET title = :title, text = :text, level = :level, button = :button, link = :link, audience = :audience,
                            alliance_id = :alliance, rank_from = :rankFrom, rank_to = :rankTo, start_at = :start, end_at = :end,
                            question = :question, question_kind = :kind, question_options = :options, question_comment = :comment
                        WHERE id = :id RETURNING id""").param("id", p.id);
        long id = statement.param("title", p.title).param("text", p.text).param("level", p.level.name())
                .param("button", p.button, Types.VARCHAR).param("link", p.link, Types.VARCHAR).param("audience", p.audience.name())
                .param("alliance", p.audience == Audience.ALLIANCE ? p.allianceId : null, Types.BIGINT)
                .param("rankFrom", p.audience == Audience.LEVEL ? p.rankFrom : null, Types.BIGINT)
                .param("rankTo", p.audience == Audience.LEVEL ? p.rankTo : null, Types.BIGINT)
                .param("start", Sql.ts(p.startAt)).param("end", Sql.ts(p.endAt))
                .param("question", question == null ? null : question.text(), Types.VARCHAR).param("kind", question == null ? null : question.kind().name(), Types.VARCHAR)
                .param("options", question == null ? new String[0] : question.options().toArray(String[]::new)).param("comment", question != null && question.comment())
                .query(Long.class).optional()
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
                Sql.nullableLong(rs, "rank_to"), Sql.instant(rs, "start_at"), Sql.instant(rs, "end_at"), rs.getLong("reach"), rs.getLong("read"),
                Question.of(rs), rs.getLong("answers"), rs.getObject("average", Double.class));
    }
}
