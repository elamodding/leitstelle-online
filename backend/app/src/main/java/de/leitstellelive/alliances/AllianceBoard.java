package de.leitstellelive.alliances;

import de.leitstellelive.alliances.Memberships.Membership;
import de.leitstellelive.alliances.Rank.Right;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.BoardChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.users.InboxService;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Termine, Umfragen und Forum eines Verbunds. */
@Component
public class AllianceBoard implements JobHandler {

    public enum Answer { YES, MAYBE, NO }

    /** @param mine eigene Antwort, fehlt ohne */
    public record Appointment(long id, String title, String text, Instant startsAt, int minutes, Long authorId, String author, List<String> yes,
                              List<String> maybe, List<String> no, Answer mine) {
        public Instant endsAt() {
            return startsAt.plus(Duration.ofMinutes(minutes));
        }
    }

    public record Option(String text, int votes, boolean mine) {
    }

    /** @param voters so viele haben abgestimmt */
    public record Poll(long id, String question, boolean multiple, Instant endsAt, boolean open, Long authorId, String author, List<Option> options, int voters) {
    }

    public record Topic(long id, String title, boolean pinned, boolean closed, String author, int posts, Instant postedAt, String lastAuthor, boolean unread) {
    }

    /** @param mine selbst geschrieben */
    public record Post(long id, Long authorId, String author, String text, Instant createdAt, Instant editedAt, boolean mine) {
    }

    public record Thread(Topic topic, List<Post> posts) {
    }

    /** @param open so viele Termine und Umfragen warten noch auf eine Antwort, dazu ungelesene Themen */
    public record View(List<Appointment> dates, List<Poll> polls, List<Topic> topics, int open) {
    }

    private static final String REMIND_JOB = "alliance.date";
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final Duration REMIND = Duration.ofMinutes(30);
    private static final Duration KEPT = Duration.ofDays(14);
    private static final int MAX_DATES = 50;
    private static final int MAX_POLLS = 20;
    private static final int MAX_TOPICS = 200;
    private static final int MAX_POSTS = 500;
    private static final int MAX_OPTIONS = 10;
    private static final String TOPIC = "SELECT t.*, u.name AS author, (SELECT count(*) FROM alliance_posts p WHERE p.topic_id = t.id) AS posts, "
            + "(SELECT v.name FROM alliance_posts p LEFT JOIN users v ON v.id = p.user_id WHERE p.topic_id = t.id ORDER BY p.id DESC LIMIT 1) AS last_author, "
            + "NOT EXISTS (SELECT 1 FROM alliance_topic_reads r WHERE r.topic_id = t.id AND r.user_id = :user AND r.read_at >= t.posted_at) AS unread "
            + "FROM alliance_topics t LEFT JOIN users u ON u.id = t.user_id ";

    private final JdbcClient db;
    private final Memberships memberships;
    private final GameSettings settings;
    private final JobService jobs;
    private final InboxService inbox;
    private final ApplicationEventPublisher events;

    AllianceBoard(JdbcClient db, Memberships memberships, GameSettings settings, JobService jobs, InboxService inbox, ApplicationEventPublisher events) {
        this.db = db;
        this.memberships = memberships;
        this.settings = settings;
        this.jobs = jobs;
        this.inbox = inbox;
        this.events = events;
    }

    public boolean enabled() {
        return settings.getBoolean("feature.allianceBoard");
    }

    /** Gibt es den Termin oder die Umfrage noch? */
    public boolean exists(boolean date, long id) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM " + (date ? "alliance_dates" : "alliance_polls") + " WHERE id = :id)").param("id", id).query(Boolean.class).single();
    }

    // ---- Lesen

    @Transactional(readOnly = true)
    public View of(long userId) {
        Membership me = memberships.require(userId);
        if (!enabled()) {
            return new View(List.of(), List.of(), List.of(), 0);
        }
        List<Appointment> dates = dates(me.allianceId(), userId);
        List<Poll> polls = polls(me.allianceId(), userId);
        List<Topic> topics = topics(me.allianceId(), userId);
        Instant now = Sql.now();
        long open = dates.stream().filter(d -> d.mine == null && d.endsAt().isAfter(now)).count()
                + polls.stream().filter(p -> p.open && p.options.stream().noneMatch(Option::mine)).count() + topics.stream().filter(Topic::unread).count();
        return new View(dates, polls, topics, (int) open);
    }

    /** Kommende und die der letzten zwei Wochen, nach Beginn. */
    public List<Appointment> dates(long allianceId, long userId) {
        return db.sql("SELECT d.*, u.name AS author, " + names("YES") + " AS yes, " + names("MAYBE") + " AS maybe, " + names("NO") + " AS no, "
                        + "(SELECT answer FROM alliance_date_answers a WHERE a.date_id = d.id AND a.user_id = :user) AS mine "
                        + "FROM alliance_dates d LEFT JOIN users u ON u.id = d.user_id WHERE d.alliance_id = :id AND d.starts_at > :since ORDER BY d.starts_at, d.id")
                .param("id", allianceId).param("user", userId).param("since", Sql.ts(Sql.now().minus(KEPT)))
                .query((rs, i) -> new Appointment(rs.getLong("id"), rs.getString("title"), rs.getString("text"), Sql.instant(rs, "starts_at"), rs.getInt("minutes"),
                        Sql.nullableLong(rs, "user_id"), rs.getString("author"), strings(rs.getArray("yes")), strings(rs.getArray("maybe")), strings(rs.getArray("no")),
                        rs.getString("mine") == null ? null : Answer.valueOf(rs.getString("mine")))).list();
    }

    /** Nur wer noch im Verbund ist, zählt. */
    private static String names(String answer) {
        return "ARRAY(SELECT v.name FROM alliance_date_answers a JOIN users v ON v.id = a.user_id JOIN alliance_members m ON m.user_id = a.user_id AND "
                + "m.alliance_id = d.alliance_id WHERE a.date_id = d.id AND a.answer = '" + answer + "' ORDER BY lower(v.name))";
    }

    private static List<String> strings(java.sql.Array array) throws java.sql.SQLException {
        return List.of((String[]) array.getArray());
    }

    /** Laufende und die der letzten zwei Wochen, neueste zuerst. */
    public List<Poll> polls(long allianceId, long userId) {
        Instant now = Sql.now();
        return db.sql("""
                        SELECT p.*, u.name AS author, (SELECT count(DISTINCT user_id) FROM alliance_poll_votes v WHERE v.poll_id = p.id) AS voters,
                               ARRAY(SELECT (SELECT count(*) FROM alliance_poll_votes v WHERE v.poll_id = p.id AND v.choice = n) FROM generate_series(0, cardinality(p.options) - 1) n
                                     ORDER BY n) AS votes,
                               ARRAY(SELECT v.choice::int FROM alliance_poll_votes v WHERE v.poll_id = p.id AND v.user_id = :user) AS mine
                        FROM alliance_polls p LEFT JOIN users u ON u.id = p.user_id WHERE p.alliance_id = :id AND p.ends_at > :since ORDER BY p.ends_at > :now DESC, p.id DESC""")
                .param("id", allianceId).param("user", userId).param("since", Sql.ts(now.minus(KEPT))).param("now", Sql.ts(now))
                .query((rs, i) -> {
                    List<String> texts = strings(rs.getArray("options"));
                    Long[] votes = (Long[]) rs.getArray("votes").getArray();
                    List<Integer> mine = List.of((Integer[]) rs.getArray("mine").getArray());
                    return new Poll(rs.getLong("id"), rs.getString("question"), rs.getBoolean("multiple"), Sql.instant(rs, "ends_at"),
                            Sql.instant(rs, "ends_at").isAfter(now), Sql.nullableLong(rs, "user_id"), rs.getString("author"),
                            java.util.stream.IntStream.range(0, texts.size()).mapToObj(n -> new Option(texts.get(n), votes[n].intValue(), mine.contains(n))).toList(),
                            rs.getInt("voters"));
                }).list();
    }

    public List<Topic> topics(long allianceId, long userId) {
        return db.sql(TOPIC + "WHERE t.alliance_id = :id ORDER BY t.pinned DESC, t.posted_at DESC, t.id DESC").param("id", allianceId)
                .param("user", userId).query(AllianceBoard::topic).list();
    }

    private static Topic topic(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new Topic(rs.getLong("id"), rs.getString("title"), rs.getBoolean("pinned"), rs.getBoolean("closed"), rs.getString("author"), rs.getInt("posts"),
                Sql.instant(rs, "posted_at"), rs.getString("last_author"), rs.getBoolean("unread"));
    }

    /** Ein Thema mit seinen Beiträgen, danach gilt es als gelesen. */
    @Transactional
    public Thread open(long userId, long topicId) {
        Topic topic = requireTopic(memberships.require(userId).allianceId(), userId, topicId);
        db.sql("INSERT INTO alliance_topic_reads (topic_id, user_id, read_at) VALUES (:topic, :user, :at) "
                        + "ON CONFLICT (topic_id, user_id) DO UPDATE SET read_at = greatest(alliance_topic_reads.read_at, excluded.read_at)")
                .param("topic", topicId).param("user", userId).param("at", Sql.ts(topic.postedAt())).update();
        return new Thread(topic, posts(topicId, userId));
    }

    public List<Post> posts(long topicId, long userId) {
        return db.sql("SELECT p.*, u.name AS author FROM alliance_posts p LEFT JOIN users u ON u.id = p.user_id WHERE p.topic_id = :id ORDER BY p.id")
                .param("id", topicId).query((rs, i) -> new Post(rs.getLong("id"), Sql.nullableLong(rs, "user_id"), rs.getString("author"), rs.getString("text"),
                        Sql.instant(rs, "created_at"), Sql.instant(rs, "edited_at"), Objects.equals(Sql.nullableLong(rs, "user_id"), userId))).list();
    }

    private Topic requireTopic(long allianceId, long userId, long topicId) {
        return db.sql(TOPIC + "WHERE t.id = :id AND t.alliance_id = :alliance").param("id", topicId).param("alliance", allianceId).param("user", userId)
                .query(AllianceBoard::topic).optional().orElseThrow(() -> ApiException.notFound("Dieses Thema gibt es nicht mehr."));
    }

    // ---- Termine

    @Transactional
    public void addDate(long userId, String title, String text, Instant startsAt, int minutes) {
        long alliance = writer(userId, Right.BOARD);
        Instant now = Sql.now();
        if (startsAt.isBefore(now) || startsAt.isAfter(now.plus(Duration.ofDays(366)))) {
            throw ApiException.badRequest("Der Termin muss in der Zukunft liegen, höchstens ein Jahr voraus.");
        }
        requireRoom("alliance_dates", "starts_at > now()", alliance, MAX_DATES, "So viele kommende Termine passen nicht in den Kalender.");
        long id = db.sql("INSERT INTO alliance_dates (alliance_id, user_id, title, text, starts_at, minutes) VALUES (:alliance, :user, :title, :text, :start, :minutes) RETURNING id")
                .param("alliance", alliance).param("user", userId).param("title", title.strip()).param("text", text.strip()).param("start", Sql.ts(startsAt))
                .param("minutes", minutes).query(Long.class).single();
        db.sql("INSERT INTO alliance_date_answers (date_id, user_id, answer) VALUES (:id, :user, 'YES')").param("id", id).param("user", userId).update();
        if (startsAt.minus(REMIND).isAfter(now)) {
            jobs.scheduleUnique(REMIND_JOB, id, startsAt.minus(REMIND));
        }
        changed(alliance);
    }

    @Transactional
    public void answer(long userId, long dateId, Answer answer) {
        long alliance = memberships.hold(userId).orElseThrow(Memberships::noAlliance).allianceId();
        if (db.sql("SELECT 1 FROM alliance_dates WHERE id = :id AND alliance_id = :alliance AND starts_at + minutes * interval '1 minute' > now() FOR KEY SHARE")
                .param("id", dateId).param("alliance", alliance).query(Integer.class).optional().isEmpty()) {
            throw ApiException.notFound("Diesen Termin gibt es nicht mehr.");
        }
        db.sql("INSERT INTO alliance_date_answers (date_id, user_id, answer) VALUES (:id, :user, :answer) "
                        + "ON CONFLICT (date_id, user_id) DO UPDATE SET answer = excluded.answer")
                .param("id", dateId).param("user", userId).param("answer", answer.name()).update();
        changed(alliance);
    }

    @Transactional
    public void removeDate(long userId, long id) {
        remove(userId, "alliance_dates", id);
    }

    @Override
    public String type() {
        return REMIND_JOB;
    }

    /** Erinnert alle, die zugesagt haben oder vielleicht kommen. */
    @Override
    @Transactional
    public Instant run(long refId) {
        db.sql("SELECT a.user_id, d.title, d.starts_at FROM alliance_date_answers a JOIN alliance_dates d ON d.id = a.date_id "
                        + "JOIN alliance_members m ON m.user_id = a.user_id AND m.alliance_id = d.alliance_id WHERE d.id = :id AND a.answer <> 'NO' AND d.starts_at > now()")
                .param("id", refId).query((rs, i) -> {
                    inbox.send(rs.getLong(1), "Termin im Verbund: " + rs.getString(2), "Um " + DateTimeFormatter.ofPattern("HH:mm").withZone(ZONE)
                            .format(Sql.instant(rs, "starts_at")) + " Uhr geht es los.");
                    return i;
                }).list();
        db.sql("SELECT alliance_id FROM alliance_dates WHERE id = :id").param("id", refId).query(Long.class).optional().ifPresent(this::changed);
        return null;
    }

    // ---- Umfragen

    @Transactional
    public void addPoll(long userId, String question, List<String> options, boolean multiple, int hours) {
        long alliance = writer(userId, Right.BOARD);
        List<String> texts = options.stream().map(String::strip).filter(o -> !o.isEmpty()).toList();
        if (texts.size() < 2 || texts.size() > MAX_OPTIONS || texts.stream().map(o -> o.toLowerCase(Locale.ROOT)).distinct().count() < texts.size()) {
            throw ApiException.badRequest("Eine Umfrage braucht 2 bis " + MAX_OPTIONS + " verschiedene Antworten.");
        }
        requireRoom("alliance_polls", "ends_at > now()", alliance, MAX_POLLS, "Es laufen schon " + MAX_POLLS + " Umfragen.");
        db.sql("INSERT INTO alliance_polls (alliance_id, user_id, question, options, multiple, ends_at) VALUES (:alliance, :user, :question, :options, :multiple, :end)")
                .param("alliance", alliance).param("user", userId).param("question", question.strip()).param("options", texts.toArray(String[]::new))
                .param("multiple", multiple).param("end", Sql.ts(Sql.now().plus(Duration.ofHours(hours)))).update();
        changed(alliance);
    }

    /** Ersetzt die eigene Stimme, eine leere Auswahl zieht sie zurück. */
    @Transactional
    public void vote(long userId, long pollId, List<Integer> choices) {
        long alliance = memberships.hold(userId).orElseThrow(Memberships::noAlliance).allianceId();
        record Rules(boolean multiple, int options) {
        }
        Rules rules = db.sql("SELECT multiple, cardinality(options) FROM alliance_polls WHERE id = :id AND alliance_id = :alliance AND ends_at > now() FOR UPDATE")
                .param("id", pollId).param("alliance", alliance).query((rs, i) -> new Rules(rs.getBoolean(1), rs.getInt(2))).optional()
                .orElseThrow(() -> ApiException.conflict("Diese Umfrage ist beendet."));
        TreeSet<Integer> wanted = new TreeSet<>(choices);
        if (!rules.multiple && wanted.size() > 1 || !wanted.isEmpty() && (wanted.first() < 0 || wanted.last() >= rules.options)) {
            throw ApiException.badRequest("Diese Auswahl gibt es nicht.");
        }
        db.sql("DELETE FROM alliance_poll_votes WHERE poll_id = :id AND user_id = :user").param("id", pollId).param("user", userId).update();
        wanted.forEach(choice -> db.sql("INSERT INTO alliance_poll_votes (poll_id, user_id, choice) VALUES (:id, :user, :choice)").param("id", pollId)
                .param("user", userId).param("choice", choice).update());
        changed(alliance);
    }

    /** Knopf auf Discord: nimmt eine Antwort dazu oder wieder weg. @return ob sie jetzt gewählt ist */
    @Transactional
    public boolean toggle(long userId, long pollId, int choice) {
        List<Integer> mine = db.sql("SELECT choice FROM alliance_poll_votes WHERE poll_id = :id AND user_id = :user").param("id", pollId).param("user", userId)
                .query(Integer.class).list();
        boolean chosen = !mine.contains(choice);
        boolean multiple = db.sql("SELECT multiple FROM alliance_polls WHERE id = :id").param("id", pollId).query(Boolean.class).optional().orElse(false);
        TreeSet<Integer> wanted = new TreeSet<>(multiple ? mine : List.of());
        if (chosen) {
            wanted.add(choice);
        } else {
            wanted.remove(choice);
        }
        vote(userId, pollId, List.copyOf(wanted));
        return chosen;
    }

    @Transactional
    public void endPoll(long userId, long id) {
        Membership me = memberships.holdWith(userId, Right.BOARD);
        if (db.sql("UPDATE alliance_polls SET ends_at = now() WHERE id = :id AND alliance_id = :alliance AND ends_at > now()").param("id", id)
                .param("alliance", me.allianceId()).update() == 0) {
            throw ApiException.notFound("Diese Umfrage läuft nicht mehr.");
        }
        changed(me.allianceId());
    }

    @Transactional
    public void removePoll(long userId, long id) {
        remove(userId, "alliance_polls", id);
    }

    // ---- Forum

    @Transactional
    public Thread addTopic(long userId, String title, String text) {
        long alliance = writer(userId, null);
        requireRoom("alliance_topics", "true", alliance, MAX_TOPICS, "Das Forum ist voll. Löscht zuerst alte Themen.");
        long id = db.sql("INSERT INTO alliance_topics (alliance_id, user_id, title) VALUES (:alliance, :user, :title) RETURNING id").param("alliance", alliance)
                .param("user", userId).param("title", title.strip()).query(Long.class).single();
        post(id, userId, text);
        changed(alliance);
        return open(userId, id);
    }

    @Transactional
    public Thread reply(long userId, long topicId, String text) {
        long alliance = writer(userId, null);
        Topic topic = requireTopic(alliance, userId, topicId);
        if (topic.closed) {
            throw ApiException.conflict("Dieses Thema ist geschlossen.");
        }
        if (topic.posts >= MAX_POSTS) {
            throw ApiException.conflict("Dieses Thema ist voll. Beginne ein neues.");
        }
        post(topicId, userId, text);
        changed(alliance);
        return open(userId, topicId);
    }

    private void post(long topicId, long userId, String text) {
        Instant now = Sql.now();
        db.sql("INSERT INTO alliance_posts (topic_id, user_id, text, created_at) VALUES (:topic, :user, :text, :now)").param("topic", topicId)
                .param("user", userId).param("text", text.strip()).param("now", Sql.ts(now)).update();
        db.sql("UPDATE alliance_topics SET posted_at = :now WHERE id = :topic").param("now", Sql.ts(now)).param("topic", topicId).update();
    }

    /** Nur den eigenen Beitrag. */
    @Transactional
    public Thread edit(long userId, long postId, String text) {
        long alliance = writer(userId, null);
        long topic = db.sql("UPDATE alliance_posts p SET text = :text, edited_at = now() FROM alliance_topics t WHERE p.id = :id AND p.user_id = :user "
                        + "AND t.id = p.topic_id AND t.alliance_id = :alliance AND NOT t.closed RETURNING t.id").param("text", text.strip()).param("id", postId)
                .param("user", userId).param("alliance", alliance).query(Long.class).optional()
                .orElseThrow(() -> ApiException.forbidden("Diesen Beitrag kannst du nicht ändern."));
        changed(alliance);
        return open(userId, topic);
    }

    /** Den eigenen Beitrag oder, mit dem Recht für den Chat, jeden. Mit dem letzten verschwindet das Thema. */
    @Transactional
    public Optional<Thread> removePost(long userId, long postId) {
        Membership me = memberships.hold(userId).orElseThrow(Memberships::noAlliance);
        long topic = db.sql("DELETE FROM alliance_posts p USING alliance_topics t WHERE p.id = :id AND t.id = p.topic_id AND t.alliance_id = :alliance "
                        + "AND (p.user_id = :user OR :all) RETURNING t.id").param("id", postId).param("alliance", me.allianceId()).param("user", userId)
                .param("all", me.rank().has(Right.CHAT)).query(Long.class).optional()
                .orElseThrow(() -> ApiException.forbidden("Diesen Beitrag kannst du nicht löschen."));
        boolean gone = dropEmpty(topic);
        changed(me.allianceId());
        return gone ? Optional.empty() : Optional.of(open(userId, topic));
    }

    private boolean dropEmpty(long topic) {
        return db.sql("DELETE FROM alliance_topics t WHERE id = :id AND NOT EXISTS (SELECT 1 FROM alliance_posts p WHERE p.topic_id = t.id)")
                .param("id", topic).update() > 0;
    }

    /** Oben anheften oder schließen. */
    @Transactional
    public Thread mark(long userId, long topicId, boolean pinned, boolean closed) {
        long alliance = memberships.holdWith(userId, Right.BOARD).allianceId();
        requireTopic(alliance, userId, topicId);
        db.sql("UPDATE alliance_topics SET pinned = :pinned, closed = :closed WHERE id = :id").param("pinned", pinned).param("closed", closed)
                .param("id", topicId).update();
        changed(alliance);
        return open(userId, topicId);
    }

    @Transactional
    public void removeTopic(long userId, long id) {
        remove(userId, "alliance_topics", id);
    }

    // ---- Team

    public View ofAlliance(long allianceId) {
        return new View(dates(allianceId, 0), polls(allianceId, 0), topics(allianceId, 0), 0);
    }

    public List<Post> postsFor(long allianceId, long topicId) {
        requireTopic(allianceId, 0, topicId);
        return posts(topicId, 0);
    }

    /**
     * Löscht einen Beitrag, ein Thema, einen Termin oder eine Umfrage.
     *
     * @return der gelöschte Text für das Protokoll
     */
    @Transactional
    public String removeAsTeam(long allianceId, String kind, long id) {
        String sql = switch (kind) {
            case "dates" -> "DELETE FROM alliance_dates WHERE id = :id AND alliance_id = :alliance RETURNING title || ': ' || text, 0";
            case "polls" -> "DELETE FROM alliance_polls WHERE id = :id AND alliance_id = :alliance RETURNING question, 0";
            case "topics" -> "DELETE FROM alliance_topics WHERE id = :id AND alliance_id = :alliance RETURNING title, 0";
            case "posts" -> "DELETE FROM alliance_posts p USING alliance_topics t WHERE p.id = :id AND t.id = p.topic_id AND t.alliance_id = :alliance RETURNING p.text, t.id";
            default -> throw ApiException.notFound("Das gibt es nicht.");
        };
        Map.Entry<String, Long> removed = db.sql(sql).param("id", id).param("alliance", allianceId).query((rs, i) -> {
            return Map.entry(rs.getString(1), rs.getLong(2));
        }).optional().orElseThrow(() -> ApiException.notFound("Das gibt es nicht mehr."));
        dropEmpty(removed.getValue());
        changed(allianceId);
        return removed.getKey();
    }

    // ---- Gemeinsames

    /** Wer im Chat stummgeschaltet ist, schreibt auch hier nicht. */
    private long writer(long userId, Right right) {
        if (!enabled()) {
            throw ApiException.conflict("Termine, Umfragen und Forum sind derzeit abgeschaltet.");
        }
        Membership me = right == null ? memberships.hold(userId).orElseThrow(Memberships::noAlliance) : memberships.holdWith(userId, right);
        if (db.sql("SELECT coalesce(muted_until > now(), false) FROM users WHERE id = :id").param("id", userId).query(Boolean.class).single()) {
            throw ApiException.forbidden("Du bist zurzeit stummgeschaltet.");
        }
        return me.allianceId();
    }

    private void requireRoom(String table, String where, long alliance, int max, String full) {
        if (db.sql("SELECT count(*) FROM " + table + " WHERE alliance_id = :id AND " + where).param("id", alliance).query(Integer.class).single() >= max) {
            throw ApiException.conflict(full);
        }
    }

    private void remove(long userId, String table, long id) {
        long alliance = memberships.holdWith(userId, Right.BOARD).allianceId();
        if (db.sql("DELETE FROM " + table + " WHERE id = :id AND alliance_id = :alliance").param("id", id).param("alliance", alliance).update() == 0) {
            throw ApiException.notFound("Das gibt es nicht mehr.");
        }
        changed(alliance);
    }

    private void changed(long allianceId) {
        events.publishEvent(new BoardChanged(allianceId));
    }
}
