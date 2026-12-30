package de.leitstellelive.forum;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.ForumChanged;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Bereiche des Forums, verwaltet im Admin-Bereich. */
@Service
public class ForumBoards {

    /**
     * @param teamOnly nur das Team eröffnet Themen
     * @param synced   mit einem Forenkanal auf Discord abgeglichen
     * @param channel  dieser Kanal, {@code null}, solange es keinen gibt
     * @param error    warum der Abgleich gerade nicht klappt
     * @param waiting  Themen und Beiträge, die noch nach Discord müssen
     * @param tagRequired ein neues Thema braucht mindestens eine Markierung
     */
    public record Board(long id, String name, String description, boolean teamOnly, boolean synced, String channel, String error, long topics, long posts, long waiting,
                        List<ForumTags.Tag> tags, boolean tagRequired) {
    }

    /**
     * @param channel     vorhandener Forenkanal, leer für einen eigenen des Bots
     * @param tags        Markierungen in ihrer Reihenfolge, {@code null} lässt sie, wie sie sind
     * @param tagRequired {@code null} lässt es, wie es ist
     */
    public record Draft(String name, String description, boolean teamOnly, boolean synced, String channel, List<ForumTags.Draft> tags, Boolean tagRequired, List<ForumTags.Tag> tagsBefore) {
    }

    /** Was auf Discord fehlt. {@code b} ist der Bereich. Einen dort gelöschten ersten Beitrag kann der Bot nicht ersetzen, der zählt nicht. */
    private static final String WAITING = "(SELECT count(*) FROM forum_topics t WHERE t.board_id = b.id AND (t.deleted_at IS NULL AND (t.discord_thread IS NULL OR t.dirty) "
            + "OR t.deleted_at IS NOT NULL AND t.discord_thread IS NOT NULL)) + (SELECT count(*) FROM forum_posts p JOIN forum_topics t ON t.id = p.topic_id "
            + "WHERE t.board_id = b.id AND t.deleted_at IS NULL AND t.discord_thread IS NOT NULL AND (p.deleted_at IS NULL AND (p.discord_message IS NULL OR p.dirty) AND NOT (p.opening AND p.discord_message IS NULL) "
            + "OR p.deleted_at IS NOT NULL AND p.discord_message IS NOT NULL))";

    private final JdbcClient db;
    private final ApplicationEventPublisher events;
    private final ForumTags tags;

    ForumBoards(JdbcClient db, ApplicationEventPublisher events, ForumTags tags) {
        this.db = db;
        this.tags = tags;
        this.events = events;
    }

    public List<Board> list() {
        return db.sql("SELECT b.*, (SELECT count(*) FROM forum_topics t WHERE t.board_id = b.id AND t.deleted_at IS NULL) AS topics, "
                        + "(SELECT count(*) FROM forum_posts p JOIN forum_topics t ON t.id = p.topic_id WHERE t.board_id = b.id AND t.deleted_at IS NULL "
                        + "AND p.deleted_at IS NULL) AS posts, CASE WHEN b.synced THEN " + WAITING + " ELSE 0 END AS waiting FROM forum_boards b ORDER BY b.position, b.id")
                .query((rs, i) -> new Board(rs.getLong("id"), rs.getString("name"), rs.getString("description"), rs.getBoolean("team_only"), rs.getBoolean("synced"),
                        rs.getString("discord_channel"), rs.getString("discord_error"), rs.getLong("topics"), rs.getLong("posts"), rs.getLong("waiting"),
                        tags.ofBoard(rs.getLong("id")), rs.getBoolean("tag_required"))).list();
    }

    public Board get(long id) {
        return list().stream().filter(b -> b.id == id).findFirst().orElseThrow(() -> ApiException.notFound("Diesen Bereich gibt es nicht mehr."));
    }

    private static Draft check(Draft draft) {
        String name = draft.name == null ? "" : draft.name.strip();
        String description = draft.description == null ? "" : draft.description.strip();
        if (name.isEmpty() || name.length() > 60) {
            throw ApiException.badRequest("Der Name eines Bereichs hat 1 bis 60 Zeichen.");
        }
        if (description.length() > 300) {
            throw ApiException.badRequest("Die Beschreibung hat höchstens 300 Zeichen.");
        }
        String channel = draft.channel == null ? "" : draft.channel.strip();
        if (!channel.matches("\\d{0,20}")) {
            throw ApiException.badRequest("Diesen Kanal gibt es nicht.");
        }
        return new Draft(name, description, draft.teamOnly, draft.synced, channel, ForumTags.check(draft.tags), draft.tagRequired, draft.tagsBefore);
    }

    @Transactional
    public Board add(Draft entered) {
        Draft draft = check(entered);
        if (db.sql("SELECT count(*) FROM forum_boards").query(Long.class).single() >= 40) {
            throw ApiException.conflict("Mehr als 40 Bereiche sind nicht möglich.");
        }
        long id = db.sql("INSERT INTO forum_boards (name, description, team_only, synced, position) VALUES (:name, :description, :team, :synced, "
                        + "(SELECT coalesce(max(position), 0) + 1 FROM forum_boards)) RETURNING id").param("name", draft.name).param("description", draft.description)
                .param("team", draft.teamOnly).param("synced", draft.synced).query(Long.class).single();
        assign(id, draft.channel);
        tags.save(id, draft.tags, Boolean.TRUE.equals(draft.tagRequired));
        events.publishEvent(new ForumChanged());
        return get(id);
    }

    @Transactional
    public Board save(long id, Draft entered) {
        Draft draft = check(entered);
        Board before = get(id);
        // Wie überall kommen die Themen vor dem Bereich.
        db.sql("SELECT id FROM forum_topics WHERE board_id = :board ORDER BY id FOR UPDATE").param("board", id).query(Long.class).list();
        db.sql("UPDATE forum_boards SET name = :name, description = :description, team_only = :team, synced = :synced, discord_error = NULL, "
                        + "discord_resumed = discord_resumed OR NOT synced AND :synced, discord_stale = discord_stale OR name <> :name OR description <> :description OR team_only <> :team WHERE id = :id")
                .param("name", draft.name).param("description", draft.description).param("team", draft.teamOnly).param("synced", draft.synced).param("id", id).update();
        if (draft.tags != null && draft.tagsBefore != null && !tags.still(id, draft.tagsBefore)) {
            throw ApiException.conflict("Die Markierungen haben sich inzwischen geändert. Lade die Seite neu.");
        }
        if (!draft.channel.isEmpty() && !draft.channel.equals(before.channel)) {
            unlink(id);
            assign(id, draft.channel);
        }
        tags.save(id, draft.tags, draft.tagRequired == null ? before.tagRequired : draft.tagRequired);
        db.sql("UPDATE forum_topics SET discord_retry = NULL WHERE board_id = :id").param("id", id).update();
        events.publishEvent(new ForumChanged());
        return get(id);
    }

    private void assign(long id, String channel) {
        if (channel.isEmpty()) {
            return;
        }
        long wanted = Long.parseLong(channel);
        if (db.sql("SELECT EXISTS (SELECT 1 FROM forum_boards WHERE discord_channel = :channel AND id <> :id)").param("channel", wanted).param("id", id)
                .query(Boolean.class).single()) {
            throw ApiException.conflict("Dieser Kanal gehört schon zu einem anderen Bereich.");
        }
        db.sql("UPDATE forum_boards SET discord_channel = :channel WHERE id = :id").param("channel", wanted).param("id", id).update();
    }

    /** Vergisst den Kanal auf Discord. Danach gelten alle Themen dort als noch nicht geschrieben. */
    @Transactional
    public void unlink(Long board) {
        String mine = board == null ? "true" : "board_id = " + board;
        // Wie überall kommt das Thema vor seinen Beiträgen.
        db.sql("SELECT id FROM forum_topics WHERE " + mine + " ORDER BY id FOR UPDATE").query(Long.class).list();
        db.sql("UPDATE forum_posts SET discord_message = NULL, from_discord = false, dirty = false WHERE topic_id IN (SELECT id FROM forum_topics WHERE " + mine + ")").update();
        db.sql("UPDATE forum_topics SET discord_thread = NULL, discord_read = 0, discord_retry = NULL, dirty = false, close_message = NULL, close_shown = NULL WHERE " + mine).update();
        tags.unlink(board);
        db.sql("UPDATE forum_boards SET discord_channel = NULL, discord_own = false, discord_stale = false WHERE " + (board == null ? "true" : "id = " + board)).update();
    }

    /** Der Kanal wurde auf Discord gelöscht. Das Forum auf der Website bleibt, wie es ist. */
    @Transactional
    public void channelDeleted(long channel) {
        db.sql("SELECT id FROM forum_boards WHERE discord_channel = :channel").param("channel", channel).query(Long.class).optional().ifPresent(id -> {
            unlink(id);
            db.sql("UPDATE forum_boards SET synced = false, discord_error = 'Der Kanal wurde auf Discord gelöscht. Schalte den Abgleich wieder ein, dann legt der Bot ihn neu an.' "
                    + "WHERE id = :id").param("id", id).update();
        });
    }

    @Transactional
    public void order(List<Long> ids) {
        if (ids == null || !java.util.Set.copyOf(ids).equals(java.util.Set.copyOf(db.sql("SELECT id FROM forum_boards").query(Long.class).list()))) {
            throw ApiException.conflict("Die Bereiche haben sich geändert. Lade die Seite neu.");
        }
        for (int i = 0; i < ids.size(); i++) {
            db.sql("UPDATE forum_boards SET position = :position WHERE id = :id").param("position", i + 1).param("id", ids.get(i)).update();
        }
    }

    /** Mit allen Themen darin, außer sie ziehen vorher um. Der Kanal auf Discord bleibt stehen. */
    @Transactional
    public Board delete(long id, Long into) {
        Board board = get(id);
        if (into != null) {
            if (into == id) {
                throw ApiException.badRequest("Wähle einen anderen Bereich.");
            }
            get(into);
            unlink(id);
            db.sql("SELECT id FROM forum_topics WHERE board_id = :id ORDER BY id").param("id", id).query(Long.class).list().forEach(topic -> tags.move(topic, into));
            db.sql("UPDATE forum_topics SET board_id = :into, changed_at = now() WHERE board_id = :id").param("into", into).param("id", id).update();
        }
        db.sql("DELETE FROM forum_boards WHERE id = :id").param("id", id).update();
        events.publishEvent(new ForumChanged());
        return board;
    }
}
