package de.leitstellelive.forum;

import de.leitstellelive.forum.ForumWriter.State;
import de.leitstellelive.users.SessionUser;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Ändern und Löschen im Forum. Greift das Team in etwas ein, das nicht von ihm selbst stammt, wird es festgehalten. */
@Service
public class ForumTeam {

    private record Place(long topic, String title) {
    }

    private final ForumWriter writer;
    private final ForumLog log;
    private final JdbcClient db;
    private final ForumAccess access;

    ForumTeam(ForumWriter writer, ForumLog log, JdbcClient db, ForumAccess access) {
        this.access = access;
        this.writer = writer;
        this.log = log;
        this.db = db;
    }

    @Transactional
    public void edit(SessionUser user, long post, String text) {
        writer.edit(user, post, text).ifPresent(before -> log(user, "Beitrag im Forum geändert", post, before, text.strip()));
    }

    @Transactional
    public void delete(SessionUser user, long post) {
        writer.delete(user, post).ifPresent(before -> log(user, "Beitrag im Forum gelöscht", post, before, null));
    }

    private void log(SessionUser user, String action, long post, String before, String after) {
        Place place = db.sql("SELECT t.id, t.title FROM forum_posts p JOIN forum_topics t ON t.id = p.topic_id WHERE p.id = :id").param("id", post)
                .query((rs, i) -> new Place(rs.getLong("id"), rs.getString("title"))).single();
        log.add(user, action, place.topic, place.title, before, after);
    }

    @Transactional
    public void change(SessionUser user, long topic, ForumWriter.TopicChange change) {
        List<State> states = writer.change(user, topic, change);
        State before = states.get(0);
        State after = states.get(1);
        boolean moderated = access.moderates(user);
        boolean mine = before.userId() != null && before.userId() == user.id();
        if (!before.equals(after) && (!mine || before.board() != after.board() || before.pinned() != after.pinned() || before.closed() != after.closed()
                || moderated && !before.tags().equals(after.tags()))) {
            log.add(user, "Thema im Forum geändert", topic, after.title(), before, after);
        }
    }

    @Transactional
    public void deleteTopic(SessionUser user, long topic) {
        writer.deleteTopic(user, topic).ifPresent(before -> log.add(user, "Thema im Forum gelöscht", topic, before.title(), before, null));
    }
}
