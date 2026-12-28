package de.leitstellelive.news;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Sql;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Fragen an Pop-ups und was die Spieler geantwortet haben. */
@Service
public class PopupFeedback {

    /** @param low und {@code high} grenzen die Zahl ein, ohne Zahl sind beide 0 */
    public enum Kind {
        STARS(1, 5), FACES(1, 5), SCALE(0, 10), YES_NO(0, 1), CHOICE(0, 0), MULTI(0, 0), TEXT(0, 0);

        final int low;
        final int high;

        Kind(int low, int high) {
            this.low = low;
            this.high = high;
        }

        public boolean rated() {
            return high > 0;
        }

        /** Hat vorgegebene Antworten. */
        public boolean picked() {
            return this == CHOICE || this == MULTI;
        }
    }

    /** @param comment dazu darf etwas geschrieben werden */
    public record Question(String text, Kind kind, List<String> options, boolean comment) {

        static Question of(ResultSet rs) throws SQLException {
            String text = rs.getString("question");
            return text == null ? null : new Question(text, Kind.valueOf(rs.getString("question_kind")),
                    List.of((String[]) rs.getArray("question_options").getArray()), rs.getBoolean("question_comment"));
        }

        /** So steht eine Antwort in Listen und auf Discord. */
        public String say(Integer rating, List<Integer> picks) {
            return switch (kind) {
                case STARS -> "★".repeat(rating) + "☆".repeat(5 - rating) + " (" + rating + " von 5)";
                case FACES -> FACES.get(rating - 1);
                case SCALE -> rating + " von 10";
                case YES_NO -> rating == 1 ? "Ja" : "Nein";
                case CHOICE, MULTI -> picks.stream().map(options::get).collect(Collectors.joining(", "));
                case TEXT -> "";
            };
        }
    }

    public static final List<String> FACES = List.of("😡 Sehr schlecht", "🙁 Schlecht", "😐 Geht so", "🙂 Gut", "😍 Super");

    /** @param said fertige Antwort in Worten, leer bei reinem Text */
    public record Answer(long userId, String name, Integer rating, List<Integer> picks, String said, String text, Instant at) {
    }

    /** @param share Anteil an allen Antworten in Prozent */
    public record Count(String label, long count, int share) {
    }

    /**
     * @param average nur bei Zahlen
     * @param counts  je mögliche Antwort, leer bei reinem Text
     * @param written wie viele etwas geschrieben haben
     * @param found   Treffer der Suche, davon steht eine Seite in {@code answers}
     */
    public record Results(long popupId, Question question, long total, Double average, List<Count> counts, long written, long found, List<Answer> answers) {
    }

    public static final int PAGE = 50;
    private static final int MOST_OPTIONS = 10;

    private final JdbcClient db;

    PopupFeedback(JdbcClient db) {
        this.db = db;
    }

    /** Räumt auf und prüft, was das Team eingegeben hat. */
    static Question checked(Question q) {
        if (q == null) {
            return null;
        }
        String text = q.text == null ? "" : q.text.strip();
        require(!text.isEmpty() && text.length() <= 200, "Die Frage fehlt oder hat mehr als 200 Zeichen.");
        require(q.kind != null, "Wie sollen die Spieler antworten?");
        if (!q.kind.picked()) {
            return new Question(text, q.kind, List.of(), q.comment && q.kind != Kind.TEXT);
        }
        List<String> options = q.options == null ? List.of() : q.options.stream().map(o -> o == null ? "" : o.strip()).filter(o -> !o.isEmpty()).toList();
        require(options.size() >= 2 && options.size() <= MOST_OPTIONS, "Gib 2 bis " + MOST_OPTIONS + " Antworten zur Auswahl.");
        require(options.stream().allMatch(o -> o.length() <= 80), "Eine Antwort darf höchstens 80 Zeichen haben.");
        require(new HashSet<>(options).size() == options.size(), "Eine Antwort steht doppelt da.");
        return new Question(text, q.kind, options, q.comment);
    }

    /** Wer schon geantwortet hat, meinte die alte Auswahl. */
    void requireUnanswered(long popupId, Question before, Question after) {
        boolean same = before != null && after != null && before.kind == after.kind && before.options.equals(after.options);
        if (before != null && !same && db.sql("SELECT EXISTS (SELECT 1 FROM popup_answers WHERE popup_id = :id)").param("id", popupId).query(Boolean.class).single()) {
            throw ApiException.conflict("Es gibt schon Antworten. Die Art der Frage und die Auswahl bleiben deshalb, für eine andere Frage lege ein neues Pop-up an.");
        }
    }

    /** Antwortet jemand noch einmal, weil das Team das Pop-up erneut zeigt, gilt die neue Antwort. */
    void answer(long popupId, long userId, Question q, Integer rating, List<Integer> picks, String text) {
        List<Integer> chosen = picks == null ? List.of() : picks.stream().distinct().sorted().toList();
        String written = text == null || text.isBlank() || !q.comment && q.kind != Kind.TEXT ? null : text.strip();
        require(!q.kind.rated() || rating != null && rating >= q.kind.low && rating <= q.kind.high, "Wähle zuerst eine Antwort aus.");
        require(!q.kind.picked() || !chosen.isEmpty() && (q.kind == Kind.MULTI || chosen.size() == 1)
                && chosen.stream().allMatch(i -> i >= 0 && i < q.options.size()), "Wähle zuerst eine Antwort aus.");
        require(q.kind != Kind.TEXT || written != null, "Schreibe zuerst eine Antwort.");
        db.sql("""
                        INSERT INTO popup_answers (popup_id, user_id, rating, picks, text) VALUES (:popup, :user, :rating, CAST(:picks AS integer[]), :text)
                        ON CONFLICT (popup_id, user_id) DO UPDATE SET rating = excluded.rating, picks = excluded.picks, text = excluded.text,
                            created_at = now(), logged = false""")
                .param("popup", popupId).param("user", userId).param("rating", q.kind.rated() ? rating : null, Types.SMALLINT)
                .param("picks", q.kind.picked() ? chosen.stream().map(String::valueOf).collect(Collectors.joining(",", "{", "}")) : "{}")
                .param("text", written, Types.VARCHAR).update();
    }

    /**
     * @param q     Suche nach Spieler oder Geschriebenem
     * @param value nur diese Zahl oder diese Auswahl, {@code null} für alle
     */
    @Transactional(readOnly = true)
    public Results results(long popupId, String q, Integer value, boolean written, int page) {
        Question question = question(popupId);
        long total = db.sql("SELECT count(*) FROM popup_answers WHERE popup_id = :id").param("id", popupId).query(Long.class).single();
        String where = " FROM popup_answers a JOIN users u ON u.id = a.user_id WHERE a.popup_id = :id AND (:q = '' OR strpos(lower(u.name || ' ' || coalesce(a.text, '')), :q) > 0) "
                + "AND (CAST(:value AS integer) IS NULL OR a.rating = CAST(:value AS integer) OR CAST(:value AS integer) = ANY(a.picks)) AND (NOT :written OR a.text IS NOT NULL)";
        String search = q == null ? "" : q.strip().toLowerCase();
        long found = db.sql("SELECT count(*)" + where).param("id", popupId).param("q", search).param("value", value, Types.INTEGER).param("written", written).query(Long.class).single();
        List<Answer> answers = db.sql("SELECT a.*, u.name" + where + " ORDER BY a.created_at DESC, a.user_id LIMIT :limit OFFSET :offset").param("id", popupId).param("q", search)
                .param("value", value, Types.INTEGER).param("written", written).param("limit", PAGE).param("offset", (long) PAGE * Math.max(0, page))
                .query((rs, i) -> read(rs, question)).list();
        return new Results(popupId, question, total, average(popupId, question), counts(popupId, question, total),
                db.sql("SELECT count(text) FROM popup_answers WHERE popup_id = :id").param("id", popupId).query(Long.class).single(), found, answers);
    }

    public Double average(long popupId, Question question) {
        return !question.kind.rated() || question.kind == Kind.YES_NO ? null
                : db.sql("SELECT avg(rating)::float8 FROM popup_answers WHERE popup_id = :id").param("id", popupId).query(Double.class).optional().orElse(null);
    }

    public List<Count> counts(long popupId, Question question, long total) {
        if (question.kind == Kind.TEXT) {
            return List.of();
        }
        var found = db.sql("SELECT v, count(*) FROM popup_answers a, LATERAL unnest(CASE WHEN a.rating IS NULL THEN a.picks ELSE ARRAY[a.rating::integer] END) v WHERE a.popup_id = :id GROUP BY v")
                .param("id", popupId).query((rs, i) -> List.of(rs.getLong(1), rs.getLong(2))).list().stream().collect(Collectors.toMap(r -> r.get(0).intValue(), r -> r.get(1)));
        List<Count> result = new ArrayList<>();
        IntStream.rangeClosed(question.kind.low, question.kind.picked() ? question.options.size() - 1 : question.kind.high).forEach(value -> {
            long count = found.getOrDefault(value, 0L);
            result.add(new Count(label(question, value), count, total == 0 ? 0 : (int) Math.round(count * 100.0 / total)));
        });
        return result;
    }

    private static String label(Question q, int value) {
        return switch (q.kind) {
            case STARS -> value + (value == 1 ? " Stern" : " Sterne");
            case SCALE -> String.valueOf(value);
            default -> q.say(value, List.of(value));
        };
    }

    /** Pop-ups mit Antworten, die noch nicht auf Discord stehen. Was der Bot eine Woche lang nicht melden konnte, holt er nicht nach. */
    public List<Long> waiting() {
        return db.sql("SELECT popup_id FROM popup_answers WHERE NOT logged AND created_at > now() - interval '7 days' GROUP BY popup_id ORDER BY min(created_at) LIMIT 5")
                .query(Long.class).list();
    }

    /** Höchstens so viele auf einmal, die ältesten zuerst. Sie gelten damit als gemeldet. */
    @Transactional
    public List<Answer> takeForLog(long popupId, int most) {
        Question question = question(popupId);
        return db.sql("""
                        WITH taken AS (UPDATE popup_answers SET logged = true WHERE popup_id = :id AND user_id IN (SELECT user_id FROM popup_answers
                            WHERE popup_id = :id AND NOT logged AND created_at > now() - interval '7 days' ORDER BY created_at LIMIT :most FOR UPDATE) RETURNING *)
                        SELECT t.*, u.name FROM taken t JOIN users u ON u.id = t.user_id ORDER BY t.created_at, t.user_id""")
                .param("id", popupId).param("most", most).query((rs, i) -> read(rs, question)).list();
    }

    /** Die Meldung ging nicht hinaus. */
    public void putBack(long popupId, List<Long> users) {
        db.sql("UPDATE popup_answers SET logged = false WHERE popup_id = :id AND user_id IN (:users)").param("id", popupId).param("users", users).update();
    }

    public Question question(long popupId) {
        return db.sql("SELECT * FROM popups WHERE id = :id AND question IS NOT NULL").param("id", popupId).query((rs, i) -> Question.of(rs)).optional()
                .orElseThrow(() -> ApiException.notFound("Dieses Pop-up hat keine Frage."));
    }

    private static Answer read(ResultSet rs, Question q) throws SQLException {
        Integer rating = rs.getObject("rating") == null ? null : rs.getInt("rating");
        List<Integer> picks = Arrays.asList((Integer[]) rs.getArray("picks").getArray());
        return new Answer(rs.getLong("user_id"), rs.getString("name"), rating, picks, q.say(rating, picks), rs.getString("text"), Sql.instant(rs, "created_at"));
    }

    private static void require(boolean ok, String message) {
        if (!ok) {
            throw ApiException.badRequest(message);
        }
    }
}
