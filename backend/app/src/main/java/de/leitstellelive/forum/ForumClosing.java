package de.leitstellelive.forum;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.ForumChanged;
import de.leitstellelive.core.Sql;
import de.leitstellelive.forum.ForumWriter.State;
import de.leitstellelive.users.InboxService;
import de.leitstellelive.users.SessionUser;
import java.sql.Types;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ist ein Thema fertig, fragt das Team den Verfasser, ob es geschlossen werden kann. Er bestätigt im Web oder auf Discord. Geschlossen heißt: Lesen geht weiter,
 * schreiben nicht mehr.
 */
@Service
public class ForumClosing {

    private record Topic(State state, String close, Long asker, Long discordUser) {
    }

    private final JdbcClient db;
    private final ForumWriter writer;
    private final ForumAccess access;
    private final ForumLog log;
    private final ForumSite site;
    private final InboxService inbox;
    private final ApplicationEventPublisher events;

    ForumClosing(JdbcClient db, ForumWriter writer, ForumAccess access, ForumLog log, ForumSite site, InboxService inbox, ApplicationEventPublisher events) {
        this.db = db;
        this.writer = writer;
        this.access = access;
        this.log = log;
        this.site = site;
        this.inbox = inbox;
        this.events = events;
    }

    private Topic topic(long id) {
        State state = writer.lock(id);
        return db.sql("SELECT close_state, close_asker, discord_user FROM forum_topics WHERE id = :id").param("id", id)
                .query((rs, i) -> new Topic(state, rs.getString("close_state"), Sql.nullableLong(rs, "close_asker"), Sql.nullableLong(rs, "discord_user"))).single();
    }

    private void requireTeam(SessionUser user) {
        boolean moderates = access.moderates(user);
        access.requireWrite(user, moderates);
        if (!moderates) {
            throw ApiException.forbidden("Das darf nur das Team.");
        }
    }

    // ---- Website

    @Transactional
    public void ask(SessionUser user, long id) {
        requireTeam(user);
        Topic topic = topic(id);
        ask(topic, user.id());
        log.add(user, "Im Forum gefragt, ob das Thema fertig ist", id, topic.state.title(), null, null);
    }

    @Transactional
    public void withdraw(SessionUser user, long id) {
        requireTeam(user);
        Topic topic = asked(id);
        settle(id, "WITHDRAWN");
        log.add(user, "Frage zum Schließen im Forum zurückgezogen", id, topic.state.title(), null, null);
    }

    @Transactional
    public void answer(SessionUser user, long id, boolean close) {
        access.requireRead(user);
        if (user == null || user.owner() != null) {
            throw ApiException.forbidden("Dafür musst du mit deinem Spielkonto angemeldet sein.");
        }
        Topic topic = asked(id);
        if (topic.state.userId() == null || topic.state.userId() != user.id()) {
            throw ApiException.forbidden("Das entscheidet, wer das Thema eröffnet hat.");
        }
        answer(topic, close);
    }

    // ---- Discord

    /** @param by verknüpftes Spielkonto, {@code null} ohne @return Antwort für den, der gefragt hat */
    @Transactional
    public String askOnDiscord(long thread, Long by, String name) {
        Topic topic = topic(find(thread));
        if ("ASKED".equals(topic.close)) {
            // Die alte Nachricht verschwindet, sobald die neue steht.
            db.sql("UPDATE forum_topics SET close_shown = NULL, discord_retry = NULL WHERE id = :id").param("id", topic.state.id()).update();
            events.publishEvent(new ForumChanged());
            return "Der Verfasser ist schon gefragt und hat noch nicht geantwortet. Die Frage kommt noch einmal ans Ende des Beitrags.";
        }
        ask(topic, by);
        log.addDiscord(by, name, "Im Forum gefragt, ob das Thema fertig ist", topic.state.id(), topic.state.title());
        return "Die Frage geht an den Verfasser. Sobald er zustimmt, ist der Beitrag geschlossen. Lesen kann man ihn weiterhin.";
    }

    /**
     * @param user  verknüpftes Spielkonto, {@code null} ohne
     * @param staff gehört zum Team, das darf die Frage auch selbst beantworten
     */
    @Transactional
    public String answerOnDiscord(long thread, long member, Long user, String name, boolean staff, boolean close) {
        Topic topic = asked(find(thread));
        boolean mine = topic.discordUser != null && topic.discordUser == member || user != null && user.equals(topic.state.userId());
        if (!mine && !staff) {
            throw ApiException.forbidden("Das entscheidet, wer den Beitrag eröffnet hat.");
        }
        if (mine) {
            answer(topic, close);
            return close ? "Danke! Der Beitrag ist jetzt geschlossen, lesen kann man ihn weiterhin." : "Alles klar, der Beitrag bleibt offen. Schreib am besten dazu, was noch fehlt.";
        }
        if (close) {
            close(topic.state.id());
        } else {
            settle(topic.state.id(), "WITHDRAWN");
        }
        log.addDiscord(user, name, close ? "Thema im Forum geschlossen, ohne auf den Verfasser zu warten" : "Frage zum Schließen im Forum zurückgezogen", topic.state.id(),
                topic.state.title());
        return close ? "Der Beitrag ist geschlossen, ohne dass der Verfasser geantwortet hat." : "Die Frage ist zurückgezogen, der Beitrag bleibt offen.";
    }

    private long find(long thread) {
        return db.sql("SELECT id FROM forum_topics WHERE discord_thread = :id AND deleted_at IS NULL").param("id", thread).query(Long.class).optional()
                .orElseThrow(() -> ApiException.notFound("Das geht nur in einem Beitrag, der auch im Forum auf der Website steht."));
    }

    // ---- Gemeinsames

    private Topic asked(long id) {
        Topic topic = topic(id);
        if (!"ASKED".equals(topic.close)) {
            throw ApiException.conflict("Diese Frage ist schon beantwortet oder zurückgezogen.");
        }
        return topic;
    }

    private void ask(Topic topic, Long by) {
        State state = topic.state;
        if (state.closed()) {
            throw ApiException.conflict("Dieses Thema ist schon geschlossen.");
        }
        if ("ASKED".equals(topic.close)) {
            throw ApiException.conflict("Der Verfasser ist schon gefragt und hat noch nicht geantwortet.");
        }
        if (state.userId() == null && topic.discordUser == null) {
            throw ApiException.conflict("Das Konto des Verfassers gibt es nicht mehr. Schließe das Thema selbst.");
        }
        if (state.userId() == null && !(access.options().discord() && db.sql("SELECT b.synced AND t.discord_thread IS NOT NULL FROM forum_topics t JOIN forum_boards b "
                + "ON b.id = t.board_id WHERE t.id = :id").param("id", state.id()).query(Boolean.class).single())) {
            throw ApiException.conflict("Der Verfasser schreibt nur auf Discord, und dieser Bereich wird gerade nicht abgeglichen. Schließe das Thema selbst.");
        }
        db.sql("UPDATE forum_topics SET close_state = 'ASKED', close_at = now(), close_asker = :by, close_shown = NULL, discord_retry = NULL, changed_at = now() "
                + "WHERE id = :id").param("by", by, Types.BIGINT).param("id", state.id()).update();
        if (state.userId() != null) {
            inbox.send(state.userId(), "Ist dein Thema im Forum erledigt?", "Das Team fragt, ob „" + state.title() + "“ geschlossen werden kann. Dann schreiben Spieler dort nichts mehr, "
                    + "lesen kann man es weiterhin. Öffne das Thema und wähle „Thema schließen“ oder „Noch offen“." + link(state.id()));
        }
        events.publishEvent(new ForumChanged());
    }

    private void answer(Topic topic, boolean close) {
        if (close) {
            close(topic.state.id());
        } else {
            settle(topic.state.id(), "OPEN");
        }
        if (topic.asker != null && !topic.asker.equals(topic.state.userId())) {
            inbox.send(topic.asker, close ? "Thema im Forum geschlossen" : "Thema im Forum bleibt offen", "„" + topic.state.title() + "“: Der Verfasser "
                    + (close ? "hat bestätigt, dass es erledigt ist." : "sagt, dass noch etwas offen ist.") + link(topic.state.id()));
        }
    }

    private String link(long topic) {
        return site.link("/thema/" + topic).map(u -> "\n\n" + u).orElse("");
    }

    private void close(long id) {
        db.sql("UPDATE forum_topics SET closed = true, dirty = dirty OR discord_thread IS NOT NULL WHERE id = :id").param("id", id).update();
        settle(id, "CLOSED");
    }

    private void settle(long id, String state) {
        db.sql("UPDATE forum_topics SET close_state = :state, discord_retry = NULL, changed_at = now() WHERE id = :id").param("state", state).param("id", id).update();
        events.publishEvent(new ForumChanged());
    }
}
