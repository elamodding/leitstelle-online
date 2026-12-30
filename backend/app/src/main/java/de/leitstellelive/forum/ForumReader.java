package de.leitstellelive.forum;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Sql;
import de.leitstellelive.users.Role;
import de.leitstellelive.users.SessionUser;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Alles, was man im Forum lesen kann. Gelöschtes kommt nirgends vor. */
@Service
public class ForumReader {

    public static final int TOPICS = 25;
    public static final int POSTS = 20;
    private static final int LATEST = 8;
    private static final int FOUND = 40;

    /**
     * @param id       Spieler, {@code null} bei Verfassern ohne Spielkonto
     * @param team     gehört zum Team
     * @param alliance Kürzel des Verbunds, {@code null} ohne
     * @param discord  schreibt auf Discord, ohne ein Spielkonto verknüpft zu haben
     */
    public record Author(Long id, String name, boolean team, String alliance, boolean discord) {
    }

    /** @param unread Themen mit neuen Beiträgen, ohne Anmeldung 0 */
    public record Board(long id, String name, String description, boolean teamOnly, long topics, long posts, long unread, Topic latest, List<ForumTags.Tag> tags,
                        boolean tagRequired) {
    }

    /**
     * @param replies    Antworten ohne den ersten Beitrag
     * @param lastPost   neuester Beitrag
     * @param lastAuthor von ihm
     */
    public record Topic(long id, long boardId, String board, String title, Author author, Instant createdAt, boolean pinned, boolean closed,
                        long replies, long lastPost, Author lastAuthor, Instant lastAt, boolean unread, List<ForumTags.Tag> tags) {
    }

    /**
     * @param deleted nur beim ersten Beitrag, denn das Thema bleibt trotzdem stehen
     * @param link    Nachricht auf Discord, {@code null} ohne Abgleich
     * @param mine    vom angemeldeten Spieler
     * @param edit    der angemeldete Spieler darf ihn ändern
     */
    public record Post(long id, Author author, String text, Instant createdAt, Instant editedAt, boolean opening, boolean fromDiscord, boolean deleted,
                       String link, boolean mine, boolean edit, long posts) {
    }

    /** Das Team fragt, ob das Thema geschlossen werden kann. @param by wer gefragt hat, nur fürs Team und nur mit Spielkonto */
    public record Closing(Instant at, String by) {
    }

    /**
     * @param closing nur für den Verfasser und das Team, solange die Frage offen ist
     * @param marks   Markierungen, die es im Bereich gibt
     */
    public record TopicPage(Topic topic, boolean following, List<Post> posts, int page, int pages, long version, Closing closing, List<ForumTags.Tag> marks) {
    }

    /** @param count so viele Themen passen zur gewählten Markierung, ohne Auswahl alle */
    public record BoardPage(Board board, List<Topic> topics, long count, int page, int pages, long version) {
    }

    public record Home(List<Board> boards, List<Topic> latest, long topics, long posts, long version) {
    }

    /** @param text Ausschnitt rund um die Fundstelle */
    public record Hit(long postId, long topicId, String title, String board, Author author, Instant at, String text) {
    }

    /** Wo ein Beitrag steht. */
    public record Place(long id, long topicId, int page) {
    }

    private static final String AUTHOR = "%1$s.user_id AS %1$s_user, %1$s.discord_user AS %1$s_discord, %1$s.discord_name AS %1$s_shown, "
            + "%1$su.name AS %1$s_name, %1$su.role AS %1$s_role, %1$sa.tag AS %1$s_tag";
    private static final String JOIN = " LEFT JOIN users %1$su ON %1$su.id = %1$s.user_id LEFT JOIN alliance_members %1$sm ON %1$sm.user_id = %1$s.user_id "
            + "LEFT JOIN alliances %1$sa ON %1$sa.id = %1$sm.alliance_id ";
    private static final String TOPIC = "SELECT t.*, " + ForumTags.OF_TOPIC + "::text AS tags, b.name AS board, l.id AS last_post, l.created_at AS last_created, "
            + "(SELECT count(*) FROM forum_posts c WHERE c.topic_id = t.id AND c.deleted_at IS NULL AND NOT c.opening) AS replies, "
            + "CAST(:user AS bigint) IS NOT NULL AND t.last_at > (SELECT coalesce(forum_read_at, created_at) FROM users WHERE id = :user) "
            + "AND coalesce(l.id, 0) > coalesce((SELECT post_id FROM forum_reads r WHERE r.user_id = :user AND r.topic_id = t.id), 0) AS unread, "
            + AUTHOR.formatted("t") + ", " + AUTHOR.formatted("l") + " FROM forum_topics t JOIN forum_boards b ON b.id = t.board_id "
            + "LEFT JOIN LATERAL (SELECT * FROM forum_posts x WHERE x.topic_id = t.id AND x.deleted_at IS NULL ORDER BY x.id DESC LIMIT 1) l ON true"
            + JOIN.formatted("t") + JOIN.formatted("l") + "WHERE t.deleted_at IS NULL ";

    private final JdbcClient db;
    private final ForumAccess access;
    private final ForumTags tags;

    ForumReader(JdbcClient db, ForumAccess access, ForumTags tags) {
        this.tags = tags;
        this.db = db;
        this.access = access;
    }

    private static Long id(SessionUser user) {
        return user == null ? null : user.id();
    }

    /** Steigt mit jeder sichtbaren Änderung, der Browser fragt sie immer wieder ab. */
    public long version(Long topic) {
        return db.sql("SELECT coalesce(max(changed_at), 'epoch') AS at FROM forum_topics WHERE CAST(:topic AS bigint) IS NULL OR id = :topic")
                .param("topic", topic, Types.BIGINT).query((rs, i) -> Sql.instant(rs, "at").toEpochMilli()).single();
    }

    @Transactional(readOnly = true)
    public Home home(SessionUser user) {
        long version = version(null);
        return new Home(db.sql("SELECT id FROM forum_boards ORDER BY position, id").query(Long.class).list().stream().map(b -> board(b, user)).toList(),
                topics("ORDER BY t.last_at DESC LIMIT " + LATEST, user, null, 0),
                db.sql("SELECT count(*) FROM forum_topics WHERE deleted_at IS NULL").query(Long.class).single(),
                db.sql("SELECT count(*) FROM forum_posts p JOIN forum_topics t ON t.id = p.topic_id WHERE p.deleted_at IS NULL AND t.deleted_at IS NULL")
                        .query(Long.class).single(), version);
    }

    private Board board(long id, SessionUser user) {
        Topic latest = topics("AND t.board_id = :board ORDER BY t.last_at DESC LIMIT 1", user, id, 0).stream().findFirst().orElse(null);
        return db.sql("""
                        SELECT b.*, (SELECT count(*) FROM forum_topics t WHERE t.board_id = b.id AND t.deleted_at IS NULL) AS topics,
                            (SELECT count(*) FROM forum_posts p JOIN forum_topics t ON t.id = p.topic_id
                             WHERE t.board_id = b.id AND t.deleted_at IS NULL AND p.deleted_at IS NULL) AS posts,
                            (SELECT count(*) FROM forum_topics t JOIN users u ON u.id = :user LEFT JOIN forum_reads r ON r.topic_id = t.id AND r.user_id = u.id
                             WHERE t.board_id = b.id AND t.deleted_at IS NULL AND t.last_at > coalesce(u.forum_read_at, u.created_at)
                               AND coalesce((SELECT max(id) FROM forum_posts p WHERE p.topic_id = t.id AND p.deleted_at IS NULL), 0) > coalesce(r.post_id, 0)) AS unread
                        FROM forum_boards b WHERE b.id = :id""").param("id", id).param("user", id(user), Types.BIGINT)
                .query((rs, i) -> new Board(id, rs.getString("name"), rs.getString("description"), rs.getBoolean("team_only"), rs.getLong("topics"),
                        rs.getLong("posts"), rs.getLong("unread"), latest, tags.ofBoard(id), rs.getBoolean("tag_required"))).optional()
                .orElseThrow(() -> ApiException.notFound("Diesen Bereich gibt es nicht mehr."));
    }

    private List<Topic> topics(String rest, SessionUser user, Long board, int offset) {
        return topics(rest, user, board, offset, null);
    }

    private List<Topic> topics(String rest, SessionUser user, Long board, int offset, Long tag) {
        boolean names = access.options().discordNames();
        return db.sql(TOPIC + rest).param("user", id(user), Types.BIGINT).param("board", board, Types.BIGINT).param("offset", offset).param("tag", tag, Types.BIGINT)
                .query((rs, i) -> topic(rs, names)).list();
    }

    private Topic topic(ResultSet rs, boolean names) throws SQLException {
        Instant last = Sql.instant(rs, "last_created");
        return new Topic(rs.getLong("id"), rs.getLong("board_id"), rs.getString("board"), rs.getString("title"), author(rs, "t", names),
                Sql.instant(rs, "created_at"), rs.getBoolean("pinned"), rs.getBoolean("closed"), rs.getLong("replies"), rs.getLong("last_post"),
                last == null ? null : author(rs, "l", names), Sql.instant(rs, "last_at"), rs.getBoolean("unread"),
                tags.read(rs.getString("tags")));
    }

    private static Author author(ResultSet rs, String prefix, boolean names) throws SQLException {
        Long user = Sql.nullableLong(rs, prefix + "_user");
        if (user != null) {
            return new Author(user, rs.getString(prefix + "_name"), Role.valueOf(rs.getString(prefix + "_role")).isStaff(), rs.getString(prefix + "_tag"), false);
        }
        String shown = rs.getString(prefix + "_shown");
        return shown == null ? new Author(null, "Gelöschtes Konto", false, null, false)
                : new Author(null, names ? shown : "Mitglied auf Discord", false, null, true);
    }

    /** @param tag nur Themen mit dieser Markierung, {@code null} für alle */
    @Transactional(readOnly = true)
    public BoardPage topics(long board, int page, Long tag, SessionUser user) {
        long version = version(null);
        Board found = board(board, user);
        String marked = tag == null ? "" : "AND EXISTS (SELECT 1 FROM forum_topic_tags x WHERE x.topic_id = t.id AND x.tag_id = :tag) ";
        long count = tag == null ? found.topics : db.sql("SELECT count(*) FROM forum_topics t WHERE t.board_id = :board AND t.deleted_at IS NULL " + marked)
                .param("board", board).param("tag", tag).query(Long.class).single();
        int pages = pages(count, TOPICS);
        int now = Math.min(Math.max(1, page), pages);
        return new BoardPage(found, topics("AND t.board_id = :board " + marked + "ORDER BY t.pinned DESC, t.last_at DESC, t.id DESC LIMIT " + TOPICS + " OFFSET :offset",
                user, board, (now - 1) * TOPICS, tag), count, now, pages, version);
    }

    private static int pages(long rows, int size) {
        return (int) Math.max(1, (rows + size - 1) / size);
    }

    public Topic topic(long id, SessionUser user) {
        boolean names = access.options().discordNames();
        return db.sql(TOPIC + "AND t.id = :id").param("user", id(user), Types.BIGINT).param("id", id).query((rs, i) -> topic(rs, names)).optional()
                .orElseThrow(() -> ApiException.notFound("Dieses Thema gibt es nicht mehr."));
    }

    /** @param page Seite, 0 für die mit dem ersten ungelesenen Beitrag */
    @Transactional(readOnly = true)
    public TopicPage topic(long id, int page, SessionUser user) {
        long version = version(id);
        Topic topic = topic(id, user);
        // Der erste Beitrag zählt immer mit, auch gelöscht steht dort noch ein Hinweis.
        int pages = pages(topic.replies + 1, POSTS);
        int wanted = page > 0 || user == null ? page : db.sql("SELECT count(*) FROM forum_posts p WHERE p.topic_id = :topic AND (p.deleted_at IS NULL OR p.opening) "
                        + "AND p.id <= coalesce((SELECT post_id FROM forum_reads WHERE topic_id = :topic AND user_id = :user), 0)")
                .param("topic", id).param("user", user.id()).query(Integer.class).single() / POSTS + 1;
        int now = Math.min(Math.max(1, wanted), pages);
        ForumAccess.Options options = access.options();
        boolean writes = user != null && user.owner() == null;
        java.time.Duration time = access.editTime();
        Instant editable = time == null ? Instant.EPOCH : Instant.now().minus(time);
        String server = db.sql("SELECT guild_id FROM discord_settings WHERE guild_id IS NOT NULL").query(String.class).optional().orElse(null);
        boolean moderates = access.moderates(user);
        List<Post> posts = db.sql("SELECT p.*, t.discord_thread, (SELECT count(*) FROM forum_posts c JOIN forum_topics ct ON ct.id = c.topic_id "
                        + "WHERE c.user_id = p.user_id AND c.deleted_at IS NULL AND ct.deleted_at IS NULL) AS written, " + AUTHOR.formatted("p")
                        + " FROM forum_posts p JOIN forum_topics t ON t.id = p.topic_id" + JOIN.formatted("p")
                        + "WHERE p.topic_id = :topic AND (p.deleted_at IS NULL OR p.opening) ORDER BY p.opening DESC, p.id LIMIT " + POSTS + " OFFSET :offset")
                .param("topic", id).param("offset", (now - 1) * POSTS).query((rs, i) -> {
                    boolean deleted = Sql.instant(rs, "deleted_at") != null;
                    boolean mine = writes && user.id() == rs.getLong("user_id");
                    boolean discord = rs.getBoolean("from_discord");
                    String thread = rs.getString("discord_thread");
                    String message = rs.getString("discord_message");
                    return new Post(rs.getLong("id"), author(rs, "p", options.discordNames()), deleted ? "" : rs.getString("text"), Sql.instant(rs, "created_at"),
                            Sql.instant(rs, "edited_at"), rs.getBoolean("opening"), discord, deleted,
                            server == null || thread == null || message == null || !options.discord() ? null
                                    : "https://discord.com/channels/" + server + "/" + thread + "/" + message, mine,
                            !deleted && !discord && (moderates || mine && !topic.closed && Sql.instant(rs, "created_at").isAfter(editable)), rs.getLong("written"));
                }).list();
        return new TopicPage(topic, user != null && db.sql("SELECT EXISTS (SELECT 1 FROM forum_follows WHERE user_id = :user AND topic_id = :topic)")
                .param("user", user.id()).param("topic", id).query(Boolean.class).single(), posts, now, pages, version, closing(topic, user, moderates), tags.ofBoard(topic.boardId));
    }

    private Closing closing(Topic topic, SessionUser user, boolean moderates) {
        if (user == null || !moderates && !(topic.author.id != null && topic.author.id == user.id())) {
            return null;
        }
        return db.sql("SELECT t.close_at, u.name FROM forum_topics t LEFT JOIN users u ON u.id = t.close_asker WHERE t.id = :id AND t.close_state = 'ASKED'").param("id", topic.id)
                .query((rs, i) -> new Closing(Sql.instant(rs, "close_at"), moderates ? rs.getString("name") : null)).optional().orElse(null);
    }

    public Place place(long post) {
        return db.sql("SELECT p.topic_id, (SELECT count(*) FROM forum_posts x WHERE x.topic_id = p.topic_id AND x.id < p.id AND (x.deleted_at IS NULL OR x.opening)) AS before "
                        + "FROM forum_posts p JOIN forum_topics t ON t.id = p.topic_id WHERE p.id = :id AND t.deleted_at IS NULL AND p.deleted_at IS NULL").param("id", post)
                .query((rs, i) -> new Place(post, rs.getLong("topic_id"), rs.getInt("before") / POSTS + 1)).optional()
                .orElseThrow(() -> ApiException.notFound("Diesen Beitrag gibt es nicht mehr."));
    }

    /** Sucht in Titeln und Beiträgen, das Neueste zuerst. */
    public List<Hit> search(String text) {
        String words = text == null ? "" : text.strip();
        if (words.length() < 2 || words.length() > 100) {
            throw ApiException.badRequest("Gib 2 bis 100 Zeichen ein.");
        }
        boolean names = access.options().discordNames();
        String like = "%" + words.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        return db.sql("SELECT p.id, p.topic_id, p.text, p.created_at, t.title, b.name AS board, " + AUTHOR.formatted("p")
                        + " FROM forum_posts p JOIN forum_topics t ON t.id = p.topic_id JOIN forum_boards b ON b.id = t.board_id" + JOIN.formatted("p")
                        + "WHERE p.deleted_at IS NULL AND t.deleted_at IS NULL AND (to_tsvector('german', p.text) @@ websearch_to_tsquery('german', :words) "
                        + "OR p.opening AND (to_tsvector('german', t.title) @@ websearch_to_tsquery('german', :words) OR t.title ILIKE :like)) "
                        + "ORDER BY p.id DESC LIMIT " + FOUND)
                .param("words", words).param("like", like)
                .query((rs, i) -> new Hit(rs.getLong("id"), rs.getLong("topic_id"), rs.getString("title"), rs.getString("board"), author(rs, "p", names),
                        Sql.instant(rs, "created_at"), excerpt(rs.getString("text"), words))).list();
    }

    static String excerpt(String text, String words) {
        String flat = text.replaceAll("(?m)^(#{1,3}|>|-|\\*|\\d+\\.) |\\*\\*|__|~~|\\|\\||`", "").replaceAll("\\s+", " ").strip();
        int at = Optional.of(flat.toLowerCase(java.util.Locale.GERMAN).indexOf(words.toLowerCase(java.util.Locale.GERMAN).split(" ")[0])).filter(i -> i > 60).orElse(0);
        int from = at == 0 ? 0 : flat.indexOf(' ', at - 60) + 1;
        int to = Math.min(flat.length(), from + 220);
        return (from > 0 ? "… " : "") + flat.substring(from, to) + (to < flat.length() ? " …" : "");
    }

    /** @param at letzte Änderung, bei Bereichen {@code null} */
    record Entry(long id, String name, Instant at) {
    }

    /** Nur was die Sitemap braucht. */
    List<Entry> boardNames() {
        return db.sql("SELECT id, name FROM forum_boards ORDER BY position, id").query((rs, i) -> new Entry(rs.getLong("id"), rs.getString("name"), null)).list();
    }

    /** Fürs Verzeichnis der Suchmaschinen: Thema und letzte Änderung. */
    List<Entry> newest(int limit) {
        return db.sql("SELECT id, title, last_at FROM forum_topics WHERE deleted_at IS NULL ORDER BY last_at DESC LIMIT :limit").param("limit", limit)
                .query((rs, i) -> new Entry(rs.getLong("id"), rs.getString("title"), Sql.instant(rs, "last_at"))).list();
    }
}
