package de.leitstellelive.forum;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.ForumChanged;
import de.leitstellelive.core.Sql;
import de.leitstellelive.moderation.ModerationNews;
import de.leitstellelive.moderation.TextFilter;
import de.leitstellelive.users.InboxService;
import de.leitstellelive.users.RateLimiter;
import de.leitstellelive.users.SessionUser;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Schreibt ins Forum, auf der Website wie von Discord aus. Was auf der Website entsteht, bringt {@link ForumChanged} nach Discord. Was von Discord kommt,
 * gilt dort schon als bekannt.
 */
@Service
public class ForumWriter {

    /** Länger dürfen Titel auf Discord nicht sein. */
    public static final int TITLE = 100;
    /** Passt samt Rahmen in eine Nachricht des Bots. */
    public static final int TEXT = 4000;

    /**
     * Verfasser auf Discord.
     *
     * @param userId verknüpftes Spielkonto, {@code null} ohne
     */
    public record Member(Long userId, long discordId, String name) {
    }

    /** @param board {@code null} lässt den Bereich, {@code pinned}, {@code closed} und {@code tags} ebenso */
    public record TopicChange(String title, Long board, Boolean pinned, Boolean closed, List<Long> tags) {
    }

    /** Was sich an einem Thema geändert hat, fürs Audit-Log. */
    record State(long id, String title, long board, boolean pinned, boolean closed, Long userId, List<String> tags) {
    }

    private record Written(long id, long topicId, Long userId, boolean opening, boolean fromDiscord, Instant createdAt, String text, boolean closed, Long message) {
    }

    private final JdbcClient db;
    private final ForumAccess access;
    private final TextFilter filter;
    private final RateLimiter limiter;
    private final InboxService inbox;
    private final ModerationNews news;
    private final ForumSite site;
    private final ForumTags tags;
    private final ApplicationEventPublisher events;

    ForumWriter(JdbcClient db, ForumAccess access, TextFilter filter, RateLimiter limiter, InboxService inbox, ModerationNews news, ForumSite site,
                ForumTags tags, ApplicationEventPublisher events) {
        this.db = db;
        this.access = access;
        this.filter = filter;
        this.limiter = limiter;
        this.inbox = inbox;
        this.news = news;
        this.site = site;
        this.tags = tags;
        this.events = events;
    }

    // ---- Website

    /** @return Kennung des Themas */
    @Transactional
    public long open(SessionUser user, long board, String title, String text, List<Long> marks) {
        boolean moderates = access.moderates(user);
        access.requireWrite(user, moderates);
        boolean teamOnly = db.sql("SELECT team_only FROM forum_boards WHERE id = :id FOR SHARE").param("id", board).query(Boolean.class).optional()
                .orElseThrow(() -> ApiException.notFound("Diesen Bereich gibt es nicht mehr."));
        if (teamOnly && !user.role().isStaff()) {
            throw ApiException.forbidden("Hier eröffnet nur das Team Themen. Antworten darf jeder.");
        }
        String head = title(title);
        String body = text(text);
        if (!moderates) {
            limiter.check("forum-topic:" + user.id(), (int) access.topicsPerDay(), Duration.ofDays(1));
        }
        limitPosts(user, moderates);
        long topic = db.sql("INSERT INTO forum_topics (board_id, user_id, title) VALUES (:board, :user, :title) RETURNING id").param("board", board)
                .param("user", user.id()).param("title", head).query(Long.class).single();
        tags.set(topic, board, marks, moderates, true);
        long post = insert(topic, user.id(), null, null, body, true, null, Sql.now());
        follow(user.id(), topic);
        read(user.id(), topic, post);
        events.publishEvent(new ForumChanged());
        return topic;
    }

    /** @return Kennung des Beitrags */
    @Transactional
    public long reply(SessionUser user, long topic, String text) {
        boolean moderates = access.moderates(user);
        access.requireWrite(user, moderates);
        State now = lock(topic);
        if (now.closed && !moderates) {
            throw ApiException.conflict("Dieses Thema ist geschlossen.");
        }
        String body = text(text);
        limitPosts(user, moderates);
        long post = insert(topic, user.id(), null, null, body, false, null, Sql.now());
        follow(user.id(), topic);
        read(user.id(), topic, post);
        tell(now, user.id(), db.sql("SELECT name FROM users WHERE id = :id").param("id", user.id()).query(String.class).single());
        events.publishEvent(new ForumChanged());
        return post;
    }

    private void limitPosts(SessionUser user, boolean moderates) {
        if (!moderates) {
            limiter.check("forum-post:" + user.id(), (int) access.postsPerHour(), Duration.ofHours(1));
            limiter.check("forum-fast:" + user.id(), 6, Duration.ofMinutes(1));
        }
    }

    /** @return der frühere Text, wenn das Team einen fremden Beitrag geändert hat */
    @Transactional
    public Optional<String> edit(SessionUser user, long id, String text) {
        boolean moderates = access.moderates(user);
        access.requireWrite(user, moderates);
        Written post = post(id);
        boolean mine = post.userId != null && post.userId == user.id();
        if (!mine && !moderates) {
            throw ApiException.forbidden("Das ist nicht dein Beitrag.");
        }
        access.requireRankOver(user, post.userId);
        if (post.fromDiscord) {
            throw ApiException.conflict("Dieser Beitrag wurde auf Discord geschrieben und lässt sich nur dort ändern.");
        }
        Duration time = access.editTime();
        if (!moderates && (post.closed || time != null && post.createdAt.isBefore(Instant.now().minus(time)))) {
            throw ApiException.conflict("Dieser Beitrag lässt sich nicht mehr ändern.");
        }
        String body = text(text);
        if (body.equals(post.text)) {
            return Optional.empty();
        }
        db.sql("UPDATE forum_posts SET text = :text, edited_at = now(), dirty = discord_message IS NOT NULL WHERE id = :id").param("text", body)
                .param("id", id).update();
        changed(post.topicId);
        events.publishEvent(new ForumChanged());
        return mine ? Optional.empty() : Optional.of(post.text);
    }

    /** @return der gelöschte Text, wenn es ein fremder Beitrag war */
    @Transactional
    public Optional<String> delete(SessionUser user, long id) {
        boolean moderates = access.moderates(user);
        access.requireWrite(user, moderates);
        Written post = post(id);
        boolean mine = post.userId != null && post.userId == user.id();
        if (!mine && !moderates) {
            throw ApiException.forbidden("Das ist nicht dein Beitrag.");
        }
        access.requireRankOver(user, post.userId);
        if (post.opening) {
            throw ApiException.conflict("Das ist der erste Beitrag. Lösche stattdessen das ganze Thema.");
        }
        remove(post);
        return mine ? Optional.empty() : Optional.of(post.text);
    }

    private void remove(Written post) {
        db.sql("UPDATE forum_posts SET deleted_at = now() WHERE id = :id").param("id", post.id).update();
        settle(post.topicId);
        events.publishEvent(new ForumChanged());
    }

    /** @param opening es war der erste Beitrag, das ganze Thema ist weg */
    public record Deleted(long topic, String title, boolean opening, String text) {
    }

    /**
     * Vom Admin-Bereich aus, dort sind die Rechte schon geprüft. Der erste Beitrag nimmt sein Thema mit.
     *
     * @return leer, wenn der Beitrag schon gelöscht war
     */
    @Transactional
    public Optional<Deleted> deleteByTeam(long id) {
        Optional<Deleted> found = db.sql("SELECT t.id, t.title, p.opening, p.text FROM forum_posts p JOIN forum_topics t ON t.id = p.topic_id "
                        + "WHERE p.id = :id AND p.deleted_at IS NULL AND t.deleted_at IS NULL FOR UPDATE OF t").param("id", id)
                .query((rs, i) -> new Deleted(rs.getLong("id"), rs.getString("title"), rs.getBoolean("opening"), rs.getString("text"))).optional();
        if (found.isEmpty()) {
            return found;
        }
        Written post;
        try {
            post = post(id);
        } catch (ApiException e) {
            return Optional.empty();
        }
        if (post.opening) {
            removeTopic(post.topicId);
        } else {
            remove(post);
        }
        return found;
    }

    /** @return Stand davor und danach */
    @Transactional
    public List<State> change(SessionUser user, long id, TopicChange change) {
        boolean moderates = access.moderates(user);
        access.requireWrite(user, moderates);
        State before = lock(id);
        boolean mine = before.userId != null && before.userId == user.id();
        if (!moderates && (!mine || before.closed || change.board != null || change.pinned != null || change.closed != null)) {
            throw ApiException.forbidden("Das darf nur das Team.");
        }
        State after = new State(id, change.title == null ? before.title : title(change.title), change.board == null ? before.board : change.board,
                change.pinned == null ? before.pinned : change.pinned, change.closed == null ? before.closed : change.closed, before.userId, before.tags);
        boolean marked = change.tags != null && after.board == before.board && tags.set(id, before.board, change.tags, moderates, false);
        if (after.equals(before) && !marked) {
            return List.of(before, after);
        }
        // Anheften und verschieben ordnet nur, Titel und Sperre greifen in das Thema ein.
        if (!after.title.equals(before.title) || after.closed != before.closed) {
            access.requireRankOver(user, before.userId);
        }
        if (db.sql("SELECT count(*) FROM forum_boards WHERE id = :id").param("id", after.board).query(Long.class).single() == 0) {
            throw ApiException.notFound("Diesen Bereich gibt es nicht mehr.");
        }
        db.sql("UPDATE forum_topics SET title = :title, pinned = :pinned, closed = :closed, dirty = dirty OR discord_thread IS NOT NULL AND (title <> :title "
                        + "OR closed <> :closed OR :marked), marks_dirty = marks_dirty OR discord_thread IS NOT NULL AND :marked, changed_at = now(), "
                        + "close_state = CASE WHEN :closed AND (close_state = 'ASKED' OR close_message IS NOT NULL) THEN 'CLOSED' WHEN NOT :closed AND close_state = 'CLOSED' THEN 'OPEN' ELSE close_state END WHERE id = :id").param("title", after.title).param("pinned", after.pinned)
                .param("closed", after.closed).param("marked", marked).param("id", id).update();
        if (after.board != before.board) {
            move(id, after.board);
        }
        events.publishEvent(new ForumChanged());
        return List.of(before, lock(id));
    }

    /** Auf Discord lässt sich ein Beitrag nicht in einen anderen Kanal verschieben. Dort verschwindet er und entsteht im neuen Kanal noch einmal. */
    private void move(long topic, long board) {
        tags.move(topic, board);
        db.sql("INSERT INTO forum_gone (thread_id) SELECT discord_thread FROM forum_topics WHERE id = :id AND discord_thread IS NOT NULL")
                .param("id", topic).update();
        db.sql("UPDATE forum_posts SET discord_message = NULL, from_discord = false, dirty = false WHERE topic_id = :id").param("id", topic).update();
        db.sql("UPDATE forum_topics SET board_id = :board, discord_thread = NULL, discord_read = 0, discord_retry = NULL, dirty = false, "
                + "close_message = NULL, close_shown = NULL WHERE id = :id").param("board", board).param("id", topic).update();
    }

    /** @return Titel und Verfasser, wenn es ein fremdes Thema war */
    @Transactional
    public Optional<State> deleteTopic(SessionUser user, long id) {
        boolean moderates = access.moderates(user);
        access.requireWrite(user, moderates);
        State topic = lock(id);
        boolean mine = topic.userId != null && topic.userId == user.id();
        if (!mine && !moderates) {
            throw ApiException.forbidden("Das ist nicht dein Thema.");
        }
        access.requireRankOver(user, topic.userId);
        if (!moderates && db.sql("SELECT EXISTS (SELECT 1 FROM forum_posts WHERE topic_id = :id AND deleted_at IS NULL AND user_id IS DISTINCT FROM :user)")
                .param("id", id).param("user", user.id()).query(Boolean.class).single()) {
            throw ApiException.conflict("Darauf haben schon andere geantwortet. Bitte das Team, das Thema zu löschen.");
        }
        removeTopic(id);
        return mine ? Optional.empty() : Optional.of(topic);
    }

    private void removeTopic(long id) {
        db.sql("UPDATE forum_topics SET deleted_at = now(), changed_at = now() WHERE id = :id AND deleted_at IS NULL").param("id", id).update();
        db.sql("UPDATE forum_reports SET resolved_at = now(), resolution = 'DELETED' WHERE resolved_at IS NULL AND post_id IN "
                + "(SELECT id FROM forum_posts WHERE topic_id = :id)").param("id", id).update();
        events.publishEvent(new ForumChanged());
    }

    @Transactional
    public void follow(SessionUser user, long topic, boolean on) {
        access.requireRead(user);
        lock(topic);
        if (on) {
            follow(user.id(), topic);
        } else {
            db.sql("DELETE FROM forum_follows WHERE user_id = :user AND topic_id = :topic").param("user", user.id()).param("topic", topic).update();
        }
    }

    private void follow(long user, long topic) {
        db.sql("INSERT INTO forum_follows (user_id, topic_id) VALUES (:user, :topic) ON CONFLICT DO NOTHING").param("user", user).param("topic", topic).update();
    }

    /** Bis zu diesem Beitrag gelesen. */
    @Transactional
    public void read(SessionUser user, long topic, long post) {
        access.requireRead(user);
        if (db.sql("SELECT EXISTS (SELECT 1 FROM forum_posts WHERE id = :post AND topic_id = :topic)").param("post", post).param("topic", topic)
                .query(Boolean.class).single()) {
            read(user.id(), topic, post);
        }
    }

    private void read(long user, long topic, long post) {
        db.sql("INSERT INTO forum_reads (user_id, topic_id, post_id) VALUES (:user, :topic, :post) ON CONFLICT (user_id, topic_id) "
                + "DO UPDATE SET post_id = greatest(forum_reads.post_id, excluded.post_id)").param("user", user).param("topic", topic).param("post", post).update();
        db.sql("UPDATE forum_follows SET told = false WHERE user_id = :user AND topic_id = :topic AND told").param("user", user).param("topic", topic).update();
    }

    @Transactional
    public void readAll(SessionUser user) {
        access.requireRead(user);
        db.sql("UPDATE users SET forum_read_at = now() WHERE id = :id").param("id", user.id()).update();
        db.sql("UPDATE forum_follows SET told = false WHERE user_id = :id AND told").param("id", user.id()).update();
    }

    @Transactional
    public void report(SessionUser user, long id, String reason) {
        access.requireRead(user);
        if (user.owner() != null) {
            throw ApiException.forbidden("Aus einer temporären Sitzung heraus geht das nicht.");
        }
        String why = reason == null ? "" : reason.strip();
        if (why.isEmpty() || why.length() > 500) {
            throw ApiException.badRequest("Beschreibe mit höchstens 500 Zeichen, worum es geht.");
        }
        limiter.check("forum-report:" + user.id(), 10, Duration.ofHours(1));
        Written post = post(id);
        if (post.userId != null && post.userId == user.id()) {
            throw ApiException.badRequest("Deinen eigenen Beitrag kannst du nicht melden.");
        }
        boolean known = db.sql("SELECT EXISTS (SELECT 1 FROM forum_reports WHERE post_id = :id AND resolved_at IS NULL)").param("id", id).query(Boolean.class).single();
        int added = db.sql("INSERT INTO forum_reports (post_id, user_id, reason) VALUES (:id, :user, :reason) ON CONFLICT (post_id, user_id) DO UPDATE "
                        + "SET reason = excluded.reason, created_at = now(), resolved_at = NULL, resolution = NULL WHERE forum_reports.resolved_at IS NOT NULL").param("id", id)
                .param("user", user.id()).param("reason", why).update();
        // Wer nur auf Discord schreibt, hat kein Konto, auf das der Hinweis zeigen könnte. In der Liste der Meldungen steht der Beitrag trotzdem.
        if (added > 0 && !known && post.userId != null) {
            news.add(ModerationNews.Kind.FORUM_REPORT, post.userId, null);
        }
    }

    /** Vor dem Löschen eines Kontos: Die Beiträge bleiben ohne Namen stehen, auch auf Discord. */
    @Transactional
    public void forget(long user) {
        // Wie überall kommt das Thema vor seinen Beiträgen.
        db.sql("SELECT id FROM forum_topics WHERE user_id = :id OR id IN (SELECT topic_id FROM forum_posts WHERE user_id = :id) ORDER BY id FOR UPDATE")
                .param("id", user).query(Long.class).list();
        db.sql("UPDATE forum_posts SET discord_user = NULL, discord_name = NULL WHERE user_id = :id").param("id", user).update();
        db.sql("UPDATE forum_topics SET discord_user = NULL, discord_name = NULL, changed_at = now() WHERE user_id = :id").param("id", user).update();
        renamed(user);
    }

    /** Der Name steht auf Discord in der Nachricht und ändert sich dort nicht von selbst. */
    @Transactional
    public void renamed(long user) {
        if (db.sql("UPDATE forum_posts SET dirty = true WHERE user_id = :id AND NOT from_discord AND discord_message IS NOT NULL AND deleted_at IS NULL")
                .param("id", user).update() > 0) {
            events.publishEvent(new ForumChanged());
        }
    }

    // ---- Discord

    /** Ob es dieses Thema schon gibt, auch gelöscht oder umgezogen. */
    public boolean knows(long thread) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM forum_topics WHERE discord_thread = :id) OR EXISTS (SELECT 1 FROM forum_gone WHERE thread_id = :id)").param("id", thread).query(Boolean.class).single();
    }

    /** Ein neues Thema auf Discord. Kommt dieselbe Nachricht zweimal, zählt sie einmal. */
    @Transactional
    public void openOnDiscord(long board, long thread, String title, boolean closed, List<Long> marks, Member author, String text, Instant at) {
        once(thread);
        if (knows(thread)) {
            return;
        }
        String head = title.isBlank() ? "Ohne Titel" : cut(title.strip(), TITLE);
        long topic = db.sql("INSERT INTO forum_topics (board_id, user_id, discord_user, discord_name, title, closed, discord_thread, discord_read, created_at) "
                        + "VALUES (:board, :user, :discord, :name, :title, :closed, :thread, :thread, :at) RETURNING id").param("board", board)
                .param("user", author.userId, Types.BIGINT).param("discord", author.discordId).param("name", author.name).param("title", filter.mask(head))
                .param("closed", closed).param("thread", thread).param("at", Sql.ts(at)).query(Long.class).single();
        tags.fromDiscord(topic, board, marks);
        read(lock(topic), marks);
        insert(topic, author.userId, author.discordId, author.name, filter.mask(text), true, thread, at);
        if (author.userId != null) {
            follow(author.userId, topic);
        }
    }

    @Transactional
    public void replyOnDiscord(long thread, long message, Member author, String text, Instant at) {
        once(message);
        if (db.sql("SELECT EXISTS (SELECT 1 FROM forum_posts WHERE discord_message = :id)")
                .param("id", message).query(Boolean.class).single()) {
            return;
        }
        Optional<Long> topic = db.sql("SELECT id FROM forum_topics WHERE discord_thread = :id AND deleted_at IS NULL FOR UPDATE").param("id", thread)
                .query(Long.class).optional();
        if (topic.isEmpty()) {
            return;
        }
        State now = lock(topic.get());
        long post = insert(now.id, author.userId, author.discordId, author.name, filter.mask(text), false, message, at);
        if (author.userId != null) {
            follow(author.userId, now.id);
            read(author.userId, now.id, post);
        }
        // Beim Einlesen alter Beiträge bekommt niemand Post.
        if (at.isBefore(Instant.now().minus(Duration.ofDays(1)))) {
            return;
        }
        tell(now, author.userId, author.userId != null
                ? db.sql("SELECT name FROM users WHERE id = :id").param("id", author.userId).query(String.class).single()
                : access.options().discordNames() ? author.name : "Jemand auf Discord");
    }

    /** Nachholen und eine neue Nachricht können sich überschneiden. */
    private void once(long message) {
        db.sql("SELECT pg_advisory_xact_lock(:id)").param("id", message).query(rs -> { });
    }

    @Transactional
    public void editedOnDiscord(long message, String text) {
        String body = filter.mask(text);
        lockOf(message);
        db.sql("UPDATE forum_posts SET text = :text, edited_at = now() WHERE discord_message = :id AND from_discord AND deleted_at IS NULL AND text <> :text RETURNING topic_id")
                .param("text", body).param("id", message).query(Long.class).optional().ifPresent(this::changed);
    }

    /** Auch eine Nachricht des Bots, dann ist der Beitrag von der Website gemeint. */
    @Transactional
    public void deletedOnDiscord(long message) {
        lockOf(message);
        db.sql("UPDATE forum_posts SET deleted_at = now(), discord_message = NULL, dirty = false WHERE discord_message = :id AND deleted_at IS NULL RETURNING topic_id")
                .param("id", message).query(Long.class).optional().ifPresent(this::settle);
    }

    /** Sperrt das Thema dieser Nachricht, bevor sich ihr Beitrag ändert. */
    private void lockOf(long message) {
        db.sql("SELECT id FROM forum_topics WHERE id = (SELECT topic_id FROM forum_posts WHERE discord_message = :id) FOR UPDATE").param("id", message)
                .query(Long.class).optional();
    }

    /** Während der Abgleich aus war, wurde die Nachricht auf Discord gelöscht. Der Beitrag bleibt und kommt dort noch einmal an. */
    @Transactional
    public void missingOnDiscord(long message) {
        lockOf(message);
        db.sql("UPDATE forum_posts SET discord_message = NULL, from_discord = false, dirty = false WHERE discord_message = :id AND deleted_at IS NULL")
                .param("id", message).update();
    }

    /** Wie {@link #missingOnDiscord}, für das ganze Thema. */
    @Transactional
    public void threadMissing(long thread) {
        db.sql("SELECT id FROM forum_topics WHERE discord_thread = :id AND deleted_at IS NULL FOR UPDATE").param("id", thread).query(Long.class).optional().ifPresent(topic -> {
            db.sql("UPDATE forum_posts SET discord_message = NULL, from_discord = false, dirty = false WHERE topic_id = :id").param("id", topic).update();
            db.sql("UPDATE forum_topics SET discord_thread = NULL, discord_read = 0, discord_retry = NULL, dirty = false, "
                    + "close_message = NULL, close_shown = NULL WHERE id = :id").param("id", topic).update();
        });
    }

    @Transactional
    public void threadDeleted(long thread) {
        db.sql("UPDATE forum_topics SET deleted_at = now(), changed_at = now(), discord_thread = NULL WHERE discord_thread = :id AND deleted_at IS NULL")
                .param("id", thread).update();
    }

    /** Titel, Sperre oder Markierungen auf Discord geändert. Wartet dasselbe Thema noch auf eine Änderung von der Website, gilt die. */
    @Transactional
    public void threadChanged(long thread, String title, boolean closed, List<Long> marks) {
        Optional<Long> found = db.sql("SELECT id FROM forum_topics WHERE discord_thread = :id AND deleted_at IS NULL FOR UPDATE").param("id", thread)
                .query(Long.class).optional();
        if (found.isEmpty()) {
            return;
        }
        State now = lock(found.get());
        if (!db.sql("SELECT marks_dirty FROM forum_topics WHERE id = :id").param("id", now.id).query(Boolean.class).single()) {
            if (tags.fromDiscord(now.id, now.board, marks)) {
                changed(now.id);
            }
            read(now, marks);
        }
        if (db.sql("UPDATE forum_topics SET title = :title, closed = :closed, changed_at = now(), close_state = CASE WHEN :closed AND (close_state = 'ASKED' OR close_message IS NOT NULL) THEN 'CLOSED' WHEN NOT :closed AND close_state = 'CLOSED' THEN 'OPEN' "
                        + "ELSE close_state END WHERE id = :id AND NOT dirty AND (title <> :title OR closed <> :closed)").param("title", filter.mask(cut(title.strip(), TITLE)))
                .param("closed", closed).param("id", now.id).update() > 0 && closed) {
            // Eine offene Frage nach dem Schließen ist damit beantwortet.
            events.publishEvent(new ForumChanged());
        }
    }

    /** Kennt das Web alle Tags dieses Beitrags, darf es sie ab jetzt überschreiben. */
    private void read(State topic, List<Long> marks) {
        if (tags.known(topic.board, marks)) {
            db.sql("UPDATE forum_topics SET marks_read = true WHERE id = :id AND NOT marks_read").param("id", topic.id).update();
        }
    }

    /** Jemand hat auf Discord die Frage mit den Knöpfen gelöscht. Dann ist sie zurückgezogen. */
    @Transactional
    public void questionDeleted(long message) {
        if (db.sql("UPDATE forum_topics SET close_shown = 'WITHDRAWN', close_state = 'WITHDRAWN', close_message = NULL, changed_at = now() "
                + "WHERE close_message = :id AND close_state = 'ASKED' AND close_shown = 'ASKED'").param("id", message).update() > 0) {
            events.publishEvent(new ForumChanged());
        }
    }

    // ---- Gemeinsames

    private long insert(long topic, Long user, Long discord, String name, String text, boolean opening, Long message, Instant at) {
        long id = db.sql("INSERT INTO forum_posts (topic_id, user_id, discord_user, discord_name, from_discord, opening, text, discord_message, created_at) "
                        + "VALUES (:topic, :user, :discord, :name, :from, :opening, :text, :message, :at) RETURNING id").param("topic", topic)
                .param("user", user, Types.BIGINT).param("discord", discord, Types.BIGINT).param("name", name, Types.VARCHAR).param("from", discord != null)
                .param("opening", opening).param("text", text).param("message", message, Types.BIGINT).param("at", Sql.ts(at)).query(Long.class).single();
        settle(topic);
        return id;
    }

    /** Zeitpunkt des neuesten Beitrags neu bestimmen. */
    private void settle(long topic) {
        db.sql("UPDATE forum_topics SET last_at = coalesce((SELECT max(created_at) FROM forum_posts WHERE topic_id = :id AND deleted_at IS NULL), created_at), "
                + "changed_at = now() WHERE id = :id").param("id", topic).update();
    }

    private void changed(long topic) {
        db.sql("UPDATE forum_topics SET changed_at = now() WHERE id = :id").param("id", topic).update();
    }

    State lock(long topic) {
        return db.sql("SELECT * FROM forum_topics WHERE id = :id AND deleted_at IS NULL FOR UPDATE").param("id", topic)
                .query((rs, i) -> new State(topic, rs.getString("title"), rs.getLong("board_id"), rs.getBoolean("pinned"), rs.getBoolean("closed"),
                        Sql.nullableLong(rs, "user_id"), tags.ofTopic(topic).stream().map(ForumTags.Tag::name).toList())).optional().orElseThrow(() -> ApiException.notFound("Dieses Thema gibt es nicht mehr."));
    }

    private Written post(long id) {
        long topic = db.sql("SELECT topic_id FROM forum_posts WHERE id = :id").param("id", id).query(Long.class).optional().orElseThrow(ForumWriter::gone);
        lock(topic);
        return db.sql("SELECT p.*, t.closed FROM forum_posts p JOIN forum_topics t ON t.id = p.topic_id WHERE p.id = :id AND p.deleted_at IS NULL").param("id", id)
                .query((rs, i) -> new Written(id, topic, Sql.nullableLong(rs, "user_id"), rs.getBoolean("opening"), rs.getBoolean("from_discord"),
                        Sql.instant(rs, "created_at"), rs.getString("text"), rs.getBoolean("closed"), Sql.nullableLong(rs, "discord_message"))).optional()
                .orElseThrow(ForumWriter::gone);
    }

    private static ApiException gone() {
        return ApiException.notFound("Diesen Beitrag gibt es nicht mehr.");
    }

    /** Einmal je Thema, bis der Empfänger wieder hineingeschaut hat. */
    private void tell(State topic, Long author, String name) {
        String where = site.link("/thema/" + topic.id).map(u -> "\n\n" + u).orElse("");
        db.sql("UPDATE forum_follows SET told = true WHERE topic_id = :topic AND NOT told AND user_id IS DISTINCT FROM :author RETURNING user_id")
                .param("topic", topic.id).param("author", author, Types.BIGINT).query(Long.class).list()
                .forEach(user -> inbox.send(user, "Neue Antwort im Forum", name + " hat in „" + topic.title + "“ geantwortet." + where));
    }

    private String title(String value) {
        String title = value == null ? "" : value.strip().replaceAll("\\s+", " ");
        if (title.length() < 3 || title.length() > TITLE) {
            throw ApiException.badRequest("Der Titel braucht 3 bis " + TITLE + " Zeichen.");
        }
        return filter.mask(title);
    }

    private String text(String value) {
        String text = value == null ? "" : value.strip();
        if (text.length() < 2 || text.length() > TEXT) {
            throw ApiException.badRequest("Der Beitrag braucht 2 bis " + TEXT + " Zeichen.");
        }
        return filter.mask(text);
    }

    static String cut(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }
}
