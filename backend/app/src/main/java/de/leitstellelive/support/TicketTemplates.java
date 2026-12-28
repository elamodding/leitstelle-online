package de.leitstellelive.support;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.support.TicketService.Category;
import java.sql.Types;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Fertige Antworten des Teams. {spieler}, {nummer} und {betreff} ersetzt der Admin-Bereich beim Einfügen. */
@Service
public class TicketTemplates {

    /** @param category nur bei diesem Thema vorn, {@code null} passt zu jedem */
    public record Template(long id, String title, Category category, String text) {
    }

    private static final int MOST = 200;

    private final JdbcClient db;

    TicketTemplates(JdbcClient db) {
        this.db = db;
    }

    public List<Template> all() {
        return db.sql("SELECT * FROM ticket_templates ORDER BY lower(title), id").query((rs, i) -> new Template(rs.getLong("id"), rs.getString("title"),
                rs.getString("category") == null ? null : Category.valueOf(rs.getString("category")), rs.getString("text"))).list();
    }

    /** @param id 0 legt eine neue an */
    @Transactional(propagation = Propagation.MANDATORY)
    public long save(long id, String title, Category category, String text) {
        if (id == 0 && db.sql("SELECT count(*) FROM ticket_templates").query(Long.class).single() >= MOST) {
            throw ApiException.conflict("Mehr als " + MOST + " Vorlagen sind nicht möglich.");
        }
        return db.sql(id == 0 ? "INSERT INTO ticket_templates (title, category, text) VALUES (:title, :category, :text) RETURNING id"
                        : "UPDATE ticket_templates SET title = :title, category = :category, text = :text WHERE id = :id RETURNING id").param("id", id)
                .param("title", title.trim()).param("category", category == null ? null : category.name(), Types.VARCHAR).param("text", text.trim())
                .query(Long.class).optional().orElseThrow(TicketTemplates::gone);
    }

    /** @return Titel der gelöschten Vorlage */
    @Transactional(propagation = Propagation.MANDATORY)
    public String delete(long id) {
        return db.sql("DELETE FROM ticket_templates WHERE id = :id RETURNING title").param("id", id).query(String.class).optional().orElseThrow(TicketTemplates::gone);
    }

    private static ApiException gone() {
        return ApiException.notFound("Diese Vorlage gibt es nicht mehr.");
    }
}
