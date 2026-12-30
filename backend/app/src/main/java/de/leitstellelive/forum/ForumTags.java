package de.leitstellelive.forum;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Markierungen der Themen, aufgebaut wie die Tags in Forenkanälen auf Discord: Jeder Bereich hat seine eigenen, einige davon vergibt nur das Team. */
@Service
public class ForumTags {

    /** So viele erlaubt Discord je Kanal. */
    public static final int PER_BOARD = 20;
    /** So viele erlaubt Discord je Beitrag. */
    public static final int PER_TOPIC = 5;
    public static final int NAME = 20;
    /** Genau ein Zeichen, wie man es sieht: Flaggen, Hautfarben und verbundene Emojis bestehen aus mehreren. */
    private static final Pattern SINGLE = Pattern.compile("\\X");
    /** Womit ein Emoji unterhalb der eigentlichen Emoji-Blöcke beginnen kann. Pfeile, Währungen und Zahlen im Kreis sehen ähnlich aus, Discord lehnt sie ab. */
    private static final Pattern OLD = Pattern.compile("[\u00A9\u00AE\u203C\u2049\u2122\u2139\u2194-\u2199\u21A9\u21AA\u231A\u231B\u2328\u23CF\u23E9-\u23F3\u23F8-\u23FA\u24C2"
            + "\u25AA\u25AB\u25B6\u25C0\u25FB-\u25FE\u2600-\u2604\u260E\u2611\u2614\u2615\u2618\u261D\u2620\u2622\u2623\u2626\u262A\u262E\u262F\u2638-\u263A\u2640\u2642"
            + "\u2648-\u2653\u265F\u2660\u2663\u2665\u2666\u2668\u267B\u267E\u267F\u2692-\u2697\u2699\u269B\u269C\u26A0\u26A1\u26A7\u26AA\u26AB\u26B0\u26B1\u26BD\u26BE"
            + "\u26C4\u26C5\u26C8\u26CE\u26CF\u26D1\u26D3\u26D4\u26E9\u26EA\u26F0-\u26F5\u26F7-\u26FA\u26FD\u2702\u2705\u2708-\u270D\u270F\u2712\u2714\u2716\u271D\u2721\u2728"
            + "\u2733\u2734\u2744\u2747\u274C\u274E\u2753-\u2755\u2757\u2763\u2764\u2795-\u2797\u27A1\u27B0\u27BF\u2934\u2935\u2B05-\u2B07\u2B1B\u2B1C\u2B50\u2B55\u3030\u303D"
            + "\u3297\u3299].*");

    /**
     * @param team   vergibt nur das Team
     * @param server das Emoji gehört dem Discord-Server und erscheint nur dort
     */
    public record Tag(long id, String name, String emoji, boolean team, boolean server) {
    }

    /** @param id {@code null} für eine neue */
    public record Draft(Long id, String name, String emoji, boolean team, boolean server) {
    }

    /** Eine Markierung, wie Discord sie kennt. @param emojiId Emoji des Servers, sonst {@code null} */
    public record Remote(Long id, String name, String emoji, Long emojiId, boolean team) {
    }

    /** Eine Markierung auf dem Weg nach Discord. @param row ihre Kennung hier */
    public record Push(long row, Remote tag) {
    }

    private record Row(long id, String name, String emoji, Long emojiId, boolean team, Long remote, boolean gone) {

        Remote there() {
            return new Remote(remote, name, emoji, emojiId, team);
        }
    }

    /** Markierungen des Themas {@code t} als JSON, passt zu {@link #read}. */
    static final String OF_TOPIC = "(SELECT json_agg(json_build_object('id', g.id, 'name', g.name, 'emoji', g.emoji, 'team', g.team_only, 'server', "
            + "g.discord_emoji IS NOT NULL) ORDER BY g.position, g.id) FROM forum_topic_tags tt JOIN forum_tags g ON g.id = tt.tag_id WHERE tt.topic_id = t.id AND NOT g.gone)";

    private final JdbcClient db;
    private final Json json;

    ForumTags(JdbcClient db, Json json) {
        this.db = db;
        this.json = json;
    }

    /** @param value Ergebnis von {@link #OF_TOPIC} */
    List<Tag> read(String value) {
        return value == null ? List.of() : List.of(json.read(value, Tag[].class));
    }

    public List<Tag> ofBoard(long board) {
        return rows(board).stream().filter(r -> !r.gone).map(r -> new Tag(r.id, r.name, r.emoji, r.team, r.emojiId != null)).toList();
    }

    List<Tag> ofTopic(long topic) {
        return read(db.sql("SELECT " + OF_TOPIC + "::text FROM forum_topics t WHERE t.id = :id").param("id", topic).query(String.class).optional().orElse(null));
    }

    private List<Row> rows(long board) {
        return db.sql("SELECT * FROM forum_tags WHERE board_id = :board ORDER BY position, id").param("board", board)
                .query((rs, i) -> new Row(rs.getLong("id"), rs.getString("name"), rs.getString("emoji"), Sql.nullableLong(rs, "discord_emoji"), rs.getBoolean("team_only"),
                        Sql.nullableLong(rs, "discord_tag"), rs.getBoolean("gone"))).list();
    }

    // ---- Themen

    /**
     * Setzt die Markierungen eines Themas.
     *
     * @param wanted     {@code null} für keine
     * @param moderates  sonst bleiben die Markierungen des Teams, wie sie sind
     * @param required   das Thema entsteht gerade, dann gilt die Pflicht des Bereichs. Sonst darf nur ohne bleiben, was schon ohne war
     * @return ob sich etwas geändert hat
     */
    boolean set(long topic, long board, List<Long> wanted, boolean moderates, boolean required) {
        Map<Long, Tag> known = ofBoard(board).stream().collect(Collectors.toMap(Tag::id, Function.identity()));
        Set<Long> before = ofTopic(topic).stream().map(Tag::id).collect(Collectors.toSet());
        Set<Long> after = new LinkedHashSet<>(wanted == null ? List.of() : wanted);
        if (!known.keySet().containsAll(after)) {
            throw ApiException.conflict("Eine dieser Markierungen gibt es nicht mehr. Lade die Seite neu.");
        }
        if (!moderates) {
            if (after.stream().anyMatch(id -> known.get(id).team && !before.contains(id))) {
                throw ApiException.forbidden("Diese Markierung vergibt nur das Team.");
            }
            before.stream().filter(id -> known.containsKey(id) && known.get(id).team).forEach(after::add);
        }
        if (after.size() > PER_TOPIC) {
            throw ApiException.badRequest("Mehr als " + PER_TOPIC + " Markierungen je Thema sind nicht möglich.");
        }
        if ((required || !before.isEmpty()) && after.isEmpty() && known.values().stream().anyMatch(t -> moderates || !t.team)
                && db.sql("SELECT tag_required FROM forum_boards WHERE id = :id").param("id", board).query(Boolean.class).single()) {
            throw ApiException.badRequest("Wähle in diesem Bereich mindestens eine Markierung.");
        }
        return replace(topic, before, after);
    }

    private boolean replace(long topic, Set<Long> before, Set<Long> after) {
        if (before.equals(after)) {
            return false;
        }
        db.sql("DELETE FROM forum_topic_tags WHERE topic_id = :topic").param("topic", topic).update();
        after.forEach(tag -> db.sql("INSERT INTO forum_topic_tags (topic_id, tag_id) VALUES (:topic, :tag)").param("topic", topic).param("tag", tag).update());
        return true;
    }

    /** Das Thema zieht in einen anderen Bereich um. Gleichnamige Markierungen behält es. */
    void move(long topic, long board) {
        Set<String> names = ofTopic(topic).stream().map(t -> fold(t.name)).collect(Collectors.toSet());
        Set<Long> after = new LinkedHashSet<>();
        Set<String> used = new HashSet<>();
        ofBoard(board).stream().filter(t -> names.contains(fold(t.name)) && used.add(fold(t.name))).forEach(t -> after.add(t.id));
        replace(topic, Set.of(-1L), after);
    }

    /** Übernimmt die Markierungen eines Beitrags von Discord. Was Discord noch gar nicht kennt, bleibt. */
    boolean fromDiscord(long topic, long board, List<Long> remote) {
        Set<Long> before = ofTopic(topic).stream().map(Tag::id).collect(Collectors.toSet());
        Set<Long> after = rows(board).stream().filter(r -> !r.gone && (r.remote == null ? before.contains(r.id) : remote.contains(r.remote))).map(Row::id)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        return replace(topic, before, after);
    }

    /** Ob das Web alle diese Tags eines Kanals schon kennt. */
    boolean known(long board, List<Long> remote) {
        return rows(board).stream().map(Row::remote).collect(Collectors.toSet()).containsAll(remote);
    }

    /**
     * Der Beitrag hatte auf Discord schon Tags, bevor das Web sie kannte. Sie kommen zu denen dazu, die im Web gewählt sind.
     *
     * @throws IllegalStateException die Tags des Kanals sind noch nicht abgeglichen
     */
    @Transactional
    public void join(long topic, long board, List<Long> remote) {
        db.sql("SELECT id FROM forum_topics WHERE id = :id FOR UPDATE").param("id", topic).query(Long.class).single();
        if (!known(board, remote)) {
            throw new IllegalStateException("Die Markierungen des Kanals sind noch nicht abgeglichen.");
        }
        Set<Long> before = ofTopic(topic).stream().map(Tag::id).collect(Collectors.toSet());
        Set<Long> after = new LinkedHashSet<>(before);
        rows(board).stream().filter(r -> !r.gone && r.remote != null && remote.contains(r.remote) && after.size() < PER_TOPIC).forEach(r -> after.add(r.id));
        replace(topic, before, after);
        db.sql("UPDATE forum_topics SET marks_read = true, changed_at = now() WHERE id = :id").param("id", topic).update();
    }

    /** Die Markierungen eines Themas, die es auch auf Discord gibt, mit ihrer Kennung dort. */
    public List<Long> remotes(long topic) {
        return db.sql("SELECT g.discord_tag FROM forum_topic_tags tt JOIN forum_tags g ON g.id = tt.tag_id WHERE tt.topic_id = :id AND NOT g.gone AND g.discord_tag IS NOT NULL "
                + "ORDER BY g.position, g.id LIMIT " + PER_TOPIC).param("id", topic).query(Long.class).list();
    }

    // ---- Bereiche

    static String fold(String name) {
        return name.strip().toLowerCase(Locale.GERMAN);
    }

    /** @param drafts {@code null} lässt alles, wie es ist */
    static List<Draft> check(List<Draft> drafts) {
        if (drafts == null) {
            return null;
        }
        if (drafts.size() > PER_BOARD) {
            throw ApiException.badRequest("Mehr als " + PER_BOARD + " Markierungen je Bereich sind nicht möglich.");
        }
        Set<String> names = new HashSet<>();
        List<Draft> result = new ArrayList<>();
        for (Draft draft : drafts) {
            String name = draft.name == null ? "" : draft.name.strip().replaceAll("\\s+", " ");
            String emoji = draft.emoji == null ? "" : draft.emoji.strip();
            if (name.isEmpty() || name.length() > NAME) {
                throw ApiException.badRequest("Der Name einer Markierung hat 1 bis " + NAME + " Zeichen.");
            }
            if (!names.add(fold(name))) {
                throw ApiException.badRequest("Die Markierung „" + name + "“ gibt es doppelt.");
            }
            if (!emoji.isEmpty() && !emoji(emoji)) {
                throw ApiException.badRequest("Das Emoji von „" + name + "“ ist keins. Gib genau ein Emoji ein oder lass das Feld leer.");
            }
            result.add(new Draft(draft.id, name, emoji, draft.team, draft.server && emoji.isEmpty()));
        }
        return result;
    }

    /** Discord lehnt sonst die ganze Liste ab. */
    static boolean emoji(String text) {
        int first = text.codePointAt(0);
        return text.length() <= 32 && SINGLE.matcher(text).matches() && (text.indexOf('\u20E3') > 0 || OLD.matcher(text).matches() || first >= 0x1F000 && first <= 0x1FAFF);
    }

    /** @param drafts geprüft, in der gewünschten Reihenfolge */
    @Transactional
    public void save(long board, List<Draft> drafts, boolean required) {
        // Wie überall kommt das Thema zuerst, sonst warten zwei Änderungen aufeinander.
        db.sql("SELECT id FROM forum_topics WHERE board_id = :board ORDER BY id FOR UPDATE").param("board", board).query(Long.class).list();
        List<Row> rows = rows(board).stream().filter(r -> !r.gone).toList();
        boolean changed = db.sql("UPDATE forum_boards SET tag_required = :required WHERE id = :id AND tag_required <> :required").param("required", required).param("id", board).update() > 0;
        if (drafts != null) {
            Map<Long, Row> known = rows.stream().collect(Collectors.toMap(Row::id, Function.identity()));
            Set<Long> kept = drafts.stream().map(Draft::id).filter(Objects::nonNull).collect(Collectors.toSet());
            if (!known.keySet().containsAll(kept)) {
                throw ApiException.conflict("Die Markierungen haben sich inzwischen geändert. Lade die Seite neu.");
            }
            List<Tag> before = ofBoard(board);
            for (Row row : rows) {
                if (!kept.contains(row.id)) {
                    remove(row.id, row.remote != null);
                }
            }
            for (int i = 0; i < drafts.size(); i++) {
                Draft draft = drafts.get(i);
                Row row = draft.id == null ? null : known.get(draft.id);
                Long server = row != null && draft.server ? row.emojiId : null;
                write(board, row == null ? null : row.id, new Remote(row == null ? null : row.remote, draft.name, draft.emoji, server, draft.team), i + 1);
            }
            changed |= !before.equals(ofBoard(board));
        }
        if (changed) {
            db.sql("UPDATE forum_boards SET tags_stale = true WHERE id = :id").param("id", board).update();
            touch(board);
        }
    }

    /** Die Seiten im Browser laden neu. */
    private void touch(long board) {
        db.sql("UPDATE forum_topics SET changed_at = now() WHERE id IN (SELECT id FROM forum_topics WHERE board_id = :board AND deleted_at IS NULL ORDER BY last_at DESC LIMIT 1) "
                + "OR id IN (SELECT tt.topic_id FROM forum_topic_tags tt JOIN forum_tags g ON g.id = tt.tag_id WHERE g.board_id = :board)").param("board", board).update();
    }

    private void remove(long id, boolean onDiscord) {
        db.sql("DELETE FROM forum_topic_tags WHERE tag_id = :id").param("id", id).update();
        db.sql(onDiscord ? "UPDATE forum_tags SET gone = true WHERE id = :id" : "DELETE FROM forum_tags WHERE id = :id").param("id", id).update();
    }

    private void write(long board, Long id, Remote tag, int position) {
        db.sql(id == null ? "INSERT INTO forum_tags (board_id, name, emoji, discord_emoji, team_only, position, discord_tag) VALUES (:board, :name, :emoji, :server, :team, :position, :tag)"
                        : "UPDATE forum_tags SET name = :name, emoji = :emoji, discord_emoji = :server, team_only = :team, position = :position, discord_tag = :tag WHERE id = :id AND board_id = :board")
                .param("board", board).param("id", id, Types.BIGINT).param("name", tag.name).param("emoji", tag.emoji).param("server", tag.emojiId, Types.BIGINT)
                .param("team", tag.team).param("position", position).param("tag", tag.id, Types.BIGINT).update();
    }

    // ---- Abgleich mit Discord

    /** Ob Discord schon dasselbe zeigt. */
    public boolean same(long board, List<Remote> there, boolean required) {
        return rows(board).stream().noneMatch(Row::gone) && rows(board).stream().map(Row::there).toList().equals(there)
                && db.sql("SELECT tag_required FROM forum_boards WHERE id = :id").param("id", board).query(Boolean.class).single() == required;
    }

    /**
     * Führt beide Listen zusammen. Hat das Team im Web etwas geändert, gilt das, und auf Discord Neues kommt dazu. Sonst gilt Discord.
     *
     * @return die Liste, die nach Discord muss, {@code null}, wenn dort schon alles stimmt
     */
    @Transactional
    public List<Push> merge(long board, List<Remote> there, boolean required) {
        db.sql("SELECT id FROM forum_topics WHERE board_id = :board ORDER BY id FOR UPDATE").param("board", board).query(Long.class).list();
        boolean stale = db.sql("SELECT tags_stale FROM forum_boards WHERE id = :id FOR UPDATE").param("id", board).query(Boolean.class).single();
        List<Row> rows = rows(board);
        if (required && rows.stream().allMatch(r -> r.remote == null)) {
            // Zum ersten Mal verbunden, dann behält der Kanal seine Pflicht.
            db.sql("UPDATE forum_boards SET tag_required = true WHERE id = :id").param("id", board).update();
        }
        Set<Long> remotes = there.stream().map(Remote::id).collect(Collectors.toSet());
        // Auf Discord gelöscht.
        rows.stream().filter(r -> r.remote != null && !remotes.contains(r.remote)).forEach(r -> remove(r.id, false));
        Map<Long, Row> known = rows.stream().filter(r -> r.remote != null).collect(Collectors.toMap(Row::remote, Function.identity(), (a, b) -> a));
        Map<String, Row> fresh = rows.stream().filter(r -> r.remote == null).collect(Collectors.toMap(r -> fold(r.name), Function.identity(), (a, b) -> a));
        int end = rows.size();
        for (int i = 0; i < there.size(); i++) {
            Remote tag = there.get(i);
            Row row = known.get(tag.id);
            if (row == null) {
                Row twin = fresh.remove(fold(tag.name));
                if (twin != null) {
                    // Gleicher Name auf beiden Seiten ist dieselbe Markierung.
                    db.sql("UPDATE forum_tags SET discord_tag = :tag WHERE id = :id").param("tag", tag.id).param("id", twin.id).update();
                    dirty(twin.id);
                    if (!stale) {
                        write(board, twin.id, tag, i + 1);
                    }
                } else {
                    // Ist die Liste voll, weicht, was bisher nur im Web steht.
                    if (rows(board).stream().filter(r -> !r.gone).count() >= PER_BOARD) {
                        fresh.values().stream().max(java.util.Comparator.comparingInt(rows::indexOf)).ifPresent(last -> {
                            fresh.remove(fold(last.name));
                            remove(last.id, false);
                        });
                    }
                    write(board, null, tag, stale ? ++end : i + 1);
                }
            } else if (!stale && !row.gone && (!row.there().equals(tag) || rows.indexOf(row) != i)) {
                write(board, row.id, tag, i + 1);
            }
        }
        if (!stale) {
            db.sql("UPDATE forum_boards SET tag_required = :required WHERE id = :id").param("required", required).param("id", board).update();
            // Bleibt im Web etwas übrig, das Discord nicht kennt, muss es dorthin.
            stale = rows(board).stream().anyMatch(r -> r.remote == null || r.gone);
            if (stale) {
                db.sql("UPDATE forum_boards SET tags_stale = true WHERE id = :id").param("id", board).update();
            }
        }
        if (!rows.equals(rows(board))) {
            touch(board);
        }
        return stale ? rows(board).stream().filter(r -> !r.gone).map(r -> new Push(r.id, r.there())).toList() : null;
    }

    public boolean required(long board) {
        return db.sql("SELECT tag_required FROM forum_boards WHERE id = :id").param("id", board).query(Boolean.class).single();
    }

    /** Discord hat die Liste angenommen. @param sent was hinging @param there was Discord jetzt zeigt, neue Markierungen haben dort ihre Kennung */
    @Transactional
    public void sent(long board, List<Push> sent, boolean required, List<Remote> there) {
        db.sql("SELECT id FROM forum_topics WHERE board_id = :board ORDER BY id FOR UPDATE").param("board", board).query(Long.class).list();
        Set<Long> old = sent.stream().map(p -> p.tag.id).filter(Objects::nonNull).collect(Collectors.toSet());
        for (Remote tag : there) {
            if (!old.contains(tag.id)) {
                sent.stream().filter(p -> p.tag.id == null && p.tag.name.equals(tag.name)).findFirst()
                        .flatMap(p -> db.sql("UPDATE forum_tags SET discord_tag = :tag WHERE id = :id AND discord_tag IS NULL RETURNING id").param("tag", tag.id)
                                .param("id", p.row).query(Long.class).optional()).ifPresent(this::dirty);
            }
        }
        db.sql("DELETE FROM forum_tags WHERE board_id = :board AND gone AND discord_tag <> ALL (:there)").param("board", board)
                .param("there", there.stream().map(Remote::id).toArray(Long[]::new)).update();
        // Hat das Team inzwischen noch einmal geändert, bleibt die Liste vorgemerkt.
        List<Row> now = rows(board).stream().filter(r -> !r.gone).toList();
        boolean unchanged = now.size() == sent.size() && required(board) == required;
        for (int i = 0; unchanged && i < now.size(); i++) {
            Row row = now.get(i);
            Remote then = sent.get(i).tag;
            unchanged = row.id == sent.get(i).row && row.name.equals(then.name) && row.emoji.equals(then.emoji)
                    && Objects.equals(row.emojiId, then.emojiId) && row.team == then.team;
        }
        if (unchanged) {
            // Discord schreibt manches Emoji anders. Ohne diese Fassung schickte jeder Abgleich die Liste noch einmal.
            for (int i = 0; i < now.size() && now.size() == there.size(); i++) {
                write(board, now.get(i).id, there.get(i), i + 1);
            }
            db.sql("UPDATE forum_boards SET tags_stale = false, discord_error = NULL WHERE id = :id").param("id", board).update();
        }
    }

    /** Die Themen mit dieser Markierung konnten sie auf Discord bisher nicht zeigen. */
    private void dirty(long tag) {
        db.sql("UPDATE forum_topics SET dirty = true, marks_dirty = true WHERE discord_thread IS NOT NULL AND deleted_at IS NULL AND id IN (SELECT topic_id FROM forum_topic_tags WHERE tag_id = :tag)")
                .param("tag", tag).update();
    }

    /** Ob die Markierungen des Bereichs noch so sind, wie sie jemand beim Bearbeiten vor sich hatte. */
    boolean still(long board, List<Tag> seen) {
        return seen.equals(ofBoard(board));
    }

    /** Der Kanal auf Discord ist ein anderer oder weg. @param board {@code null} für alle */
    void unlink(Long board) {
        String mine = board == null ? "true" : "board_id = " + board;
        db.sql("DELETE FROM forum_tags WHERE gone AND " + mine).update();
        db.sql("UPDATE forum_tags SET discord_tag = NULL, discord_emoji = NULL WHERE " + mine).update();
        db.sql("UPDATE forum_boards b SET tags_stale = tag_required OR EXISTS (SELECT 1 FROM forum_tags g WHERE g.board_id = b.id) WHERE " + (board == null ? "true" : "id = " + board)).update();
    }
}
