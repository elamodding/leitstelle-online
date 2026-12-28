package de.leitstellelive.wiki;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Sql;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Texte des Teams: eigene Anleitungen und Hinweise zu Einträgen, die das Spiel selbst liefert. */
@Service
public class WikiArticles {

    /** Danach baut sich das Wiki neu auf. */
    public record Changed() {
    }

    /** @param subject Pfad des Eintrags, zu dem der Hinweis gehört, {@code null} = eigene Anleitung */
    public record Article(long id, String title, String text, String subject, boolean visible, Instant updatedAt, String updatedBy) {
    }

    public record Draft(String title, String text, String subject, boolean visible) {
    }

    private static final int TITLE = 100;
    private static final int TEXT = 20_000;
    private static final int MOST = 500;
    private static final Pattern SUBJECT = Pattern.compile("(fahrzeuge|gebaeude|ausruestung|lehrgaenge|einsaetze)/[a-z0-9-]{1,80}");
    private static final String SELECT = "SELECT a.*, u.name AS editor FROM wiki_articles a LEFT JOIN users u ON u.id = a.updated_by ";

    private final JdbcClient db;
    private final ApplicationEventPublisher events;

    WikiArticles(JdbcClient db, ApplicationEventPublisher events) {
        this.db = db;
        this.events = events;
    }

    public List<Article> list() {
        return db.sql(SELECT + "ORDER BY a.subject NULLS FIRST, lower(a.title), a.id").query(WikiArticles::read).list();
    }

    List<Article> visible() {
        return list().stream().filter(Article::visible).toList();
    }

    public Article get(long id) {
        return db.sql(SELECT + "WHERE a.id = :id").param("id", id).query(WikiArticles::read).optional()
                .orElseThrow(() -> ApiException.notFound("Diesen Text gibt es nicht mehr."));
    }

    public Article add(long userId, Draft draft) {
        Draft clean = clean(draft);
        if (db.sql("SELECT count(*) FROM wiki_articles").query(Long.class).single() >= MOST) {
            throw ApiException.conflict("Mehr als " + MOST + " Texte fasst das Wiki nicht.");
        }
        long id = db.sql("INSERT INTO wiki_articles (title, text, subject, visible, updated_at, updated_by) VALUES (:title, :text, :subject, :visible, :now, :user) RETURNING id")
                .param("title", clean.title).param("text", clean.text).param("subject", clean.subject, Types.VARCHAR).param("visible", clean.visible)
                .param("now", Sql.ts(Sql.now())).param("user", userId).query(Long.class).single();
        events.publishEvent(new Changed());
        return get(id);
    }

    public Article save(long userId, long id, Draft draft) {
        Draft clean = clean(draft);
        db.sql("UPDATE wiki_articles SET title = :title, text = :text, subject = :subject, visible = :visible, updated_at = :now, updated_by = :user WHERE id = :id")
                .param("title", clean.title).param("text", clean.text).param("subject", clean.subject, Types.VARCHAR).param("visible", clean.visible)
                .param("now", Sql.ts(Sql.now())).param("user", userId).param("id", id).update();
        events.publishEvent(new Changed());
        return get(id);
    }

    public void delete(long id) {
        db.sql("DELETE FROM wiki_articles WHERE id = :id").param("id", id).update();
        events.publishEvent(new Changed());
    }

    private static Draft clean(Draft draft) {
        String title = draft.title == null ? "" : draft.title.strip();
        String text = draft.text == null ? "" : draft.text.strip();
        String subject = draft.subject == null ? "" : draft.subject.strip().toLowerCase(Locale.ROOT).replaceAll("^/+|/+$", "");
        if (title.isEmpty() || title.length() > TITLE) {
            throw ApiException.badRequest("Der Titel braucht 1 bis " + TITLE + " Zeichen.");
        }
        if (text.isEmpty() || text.length() > TEXT) {
            throw ApiException.badRequest("Der Text braucht 1 bis 20.000 Zeichen.");
        }
        if (!subject.isEmpty() && !SUBJECT.matcher(subject).matches()) {
            throw ApiException.badRequest("Wähle einen Eintrag aus der Suche aus.");
        }
        return new Draft(title, text, subject.isEmpty() ? null : subject, draft.visible);
    }

    private static Article read(ResultSet rs, int row) throws SQLException {
        return new Article(rs.getLong("id"), rs.getString("title"), rs.getString("text"), rs.getString("subject"), rs.getBoolean("visible"),
                rs.getTimestamp("updated_at").toInstant(), rs.getString("editor"));
    }
}
