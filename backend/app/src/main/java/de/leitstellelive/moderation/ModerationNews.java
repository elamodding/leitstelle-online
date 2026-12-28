package de.leitstellelive.moderation;

import de.leitstellelive.core.GameEvents.ModerationWaiting;
import de.leitstellelive.core.Sql;
import de.leitstellelive.users.Role;
import java.sql.Types;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Merkt sich, was für das Team neu zu prüfen ist, und sagt Bescheid. */
@Service
public class ModerationNews {

    public enum Kind {
        PACK("Neues Grafikpack zur Freigabe", true), PACK_REPORT("Grafikpack gemeldet"), DESIGN_REPORT("Gestaltung gemeldet"),
        SOUND_PACK("Neues Soundpack zur Freigabe", true), SOUND_REPORT("Soundpack gemeldet"),
        MESSAGE_REPORT("Chatnachricht gemeldet"), PROFILE_REPORT("Profil gemeldet"),
        ALLIANCE_IMAGE("Neues Logo oder Banner", true), IMAGE("Neues Bild für die Bildersuche", true),
        OWN_MISSION("Neuer Einsatz eines Spielers zur Freigabe", true), OWN_MISSION_REPORT("Einsatz eines Spielers gemeldet"),
        FORUM_REPORT("Beitrag im Forum gemeldet");

        public final String title;
        /** Eine Einreichung und keine Meldung. */
        public final boolean submitted;

        Kind(String title) {
            this(title, false);
        }

        Kind(String title, boolean submitted) {
            this.title = title;
            this.submitted = submitted;
        }
    }

    /**
     * @param subject Name des Verfassers oder Gemeldeten
     * @param role    seine Rolle
     * @param pack    Name des Grafikpacks, Verbunds oder Einsatzes, {@code null} ohne
     */
    public record Item(long id, Kind kind, long subjectId, String subject, Role role, String pack, Instant at) {

        /** Zum Beispiel „Grafikpack gemeldet: Rote Flotte von Lena“. */
        public String text() {
            return kind.title + ": " + (pack == null ? subject : pack + " von " + subject);
        }
    }

    private static final String SELECT = "SELECT n.*, u.name, u.role FROM moderation_news n JOIN users u ON u.id = n.subject_id ";

    private final JdbcClient db;
    private final ApplicationEventPublisher events;

    ModerationNews(JdbcClient db, ApplicationEventPublisher events) {
        this.db = db;
        this.events = events;
    }

    /** Nach dem Speichern, einmal je offenem Fall. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void add(Kind kind, long subjectId, String pack) {
        db.sql("DELETE FROM moderation_news WHERE created_at < now() - interval '30 days'").update();
        events.publishEvent(new ModerationWaiting(db.sql("INSERT INTO moderation_news (kind, subject_id, pack) VALUES (:kind, :subject, :pack) RETURNING id")
                .param("kind", kind.name()).param("subject", subjectId).param("pack", pack, Types.VARCHAR).query(Long.class).single()));
    }

    /** Rollen, über die jemand mit dieser Rolle entscheiden darf. Nur beim Owner steht niemand darüber. */
    public static List<Role> below(Role viewer) {
        return Arrays.stream(Role.values()).filter(r -> viewer == Role.OWNER || r.ordinal() < viewer.ordinal()).toList();
    }

    /** Einreichungen sieht jeder aus der Moderation, Meldungen nur, wer darüber entscheiden darf. */
    public static boolean concerns(Item item, long viewer, Role role) {
        return item.subjectId != viewer && (item.kind.submitted || below(role).contains(item.role));
    }

    /** @param after nur neuere als dieser Eintrag */
    public List<Item> after(long after) {
        return db.sql(SELECT + "WHERE n.id > :after ORDER BY n.id DESC LIMIT 50").param("after", after).query((rs, i) -> item(rs)).list();
    }

    public List<Item> find(long id) {
        return db.sql(SELECT + "WHERE n.id = :id").param("id", id).query((rs, i) -> item(rs)).list();
    }

    /** Noch nicht auf Discord gemeldet, vom letzten Tag. */
    public List<Item> unposted() {
        return db.sql(SELECT + "WHERE n.created_at > now() - interval '1 day' AND NOT EXISTS (SELECT 1 FROM discord_posts p "
                + "WHERE p.kind = 'moderation' AND p.ref = n.id::text) ORDER BY n.id LIMIT 10").query((rs, i) -> item(rs)).list();
    }

    private static Item item(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Item(rs.getLong("id"), Kind.valueOf(rs.getString("kind")), rs.getLong("subject_id"), rs.getString("name"),
                Role.valueOf(rs.getString("role")), rs.getString("pack"), Sql.instant(rs, "created_at"));
    }
}
