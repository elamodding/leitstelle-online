package de.leitstellelive.discord;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.chat.ChatService;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Sql;
import de.leitstellelive.forum.ForumAccess;
import de.leitstellelive.forum.ForumBoards;
import de.leitstellelive.forum.ForumSite;
import de.leitstellelive.forum.ForumTags;
import de.leitstellelive.forum.ForumWriter;
import de.leitstellelive.forum.ForumWriter.Member;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.ForumChannel;
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel;
import net.dv8tion.jda.api.entities.channel.forums.ForumTagSnowflake;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.requests.restaction.ChannelAction;
import net.dv8tion.jda.api.requests.restaction.ForumPostAction;
import net.dv8tion.jda.api.utils.messages.MessageCreateBuilder;
import net.dv8tion.jda.api.utils.messages.MessageCreateData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Gleicht das Forum der Website mit Forenkanälen auf Discord ab, in beide Richtungen. Ein Bereich ist dort ein Forenkanal, ein Thema ein Beitrag darin und jede
 * Antwort eine Nachricht. Alles läuft nacheinander im Arbeiter des Bots, dadurch überholt keine Änderung eine andere.
 */
@Component
public class DiscordForum {

    /** @param name ohne Raute */
    public record Channel(String id, String name) {
    }

    /**
     * @param online   der Bot ist mit einem Server verbunden
     * @param readable er darf Nachrichtentexte lesen, sonst kommt von Discord nichts auf die Website
     * @param ready    der Server ist eingerichtet, erst dann legt der Bot selbst Kanäle an
     * @param channels alle Forenkanäle des Servers
     */
    public record Status(boolean online, boolean readable, boolean ready, String server, List<Channel> channels) {
    }

    private record Board(long id, String name, String description, boolean teamOnly, Long channel, boolean own, boolean stale, boolean resumed) {
    }

    /** Diesen Kanal oder Beitrag kennt Discord nicht mehr. */
    static final class UnknownChannel extends RuntimeException {
        UnknownChannel() {
            super("Den Kanal gibt es auf Discord nicht mehr.", null, false, false);
        }
    }

    /** Diese Nachricht kennt Discord nicht mehr. */
    static final class UnknownMessage extends RuntimeException {
        UnknownMessage() {
            super("Die Nachricht gibt es auf Discord nicht mehr.", null, false, false);
        }
    }

    /** Ruft Discord ohne die Bibliothek auf, etwa für archivierte Beiträge, die sie nicht kennt. Wirft {@link UnknownChannel}, wenn es den Kanal nicht mehr gibt. */
    interface Wire {

        /** @return der Kanal nach der Änderung */
        JsonNode patch(long channel, Map<String, ?> body);

        JsonNode get(long channel);
    }

    /** @param read bis zu dieser Nachricht gelesen */
    private record Known(long id, long thread, long read, Instant last) {
    }

    private record Topic(long id, String title, boolean closed, long board, long post, String text, String author, boolean gone) {
    }

    private record Post(long id, long topic, long channel, long thread, String author, String text, Long message, boolean opening) {
    }

    private static final Logger LOG = LoggerFactory.getLogger(DiscordForum.class);
    static final String CATEGORY = "category:forum";
    static final String CLOSE = "forum:close";
    static final String KEEP = "forum:keep";
    /** Eigenschaft eines Forenkanals: Ein Beitrag braucht mindestens eine Markierung. */
    private static final int REQUIRE_TAG = 1 << 4;
    private static final int BATCH = 10;
    private static final int THREADS = 15;
    private static final int HISTORY = 100;
    private static final int NOTICE_SECONDS = 20;
    private static final int WAIT_SECONDS = 15;
    private static final Duration PAUSE = Duration.ofMinutes(10);
    /** So lange zurück sucht das Nachholen auch nach geänderten und gelöschten Nachrichten. */
    private static final Duration RECENT = Duration.ofDays(3);
    private static final int EMBED = 4000;
    /** Bereiche, die gerade abgeglichen werden dürfen. */
    private static final String SYNCED = " JOIN forum_boards b ON b.id = t.board_id AND b.synced AND b.discord_channel IS NOT NULL ";
    private static final String DUE = " (t.discord_retry IS NULL OR t.discord_retry < now()) ";
    private static final String AUTHOR = "coalesce((SELECT name FROM users WHERE id = p.user_id), p.discord_name, 'Gelöschtes Konto') AS author ";

    private final JdbcClient db;
    private final DiscordSettings settings;
    private final DiscordCrew crew;
    private final DiscordLinks links;
    private final DiscordAlliances alliances;
    private final ChatService chat;
    private final ForumAccess access;
    private final ForumBoards boards;
    private final ForumWriter writer;
    private final ForumSite site;
    private final ForumTags tags;
    /** Kanäle ohne Lücke. In den übrigen wartet eine neue Nachricht aufs Nachholen, sonst käme sie vor den älteren. */
    private final Set<Long> current = ConcurrentHashMap.newKeySet();
    private final AtomicInteger breaks = new AtomicInteger();
    /** In diesem Durchgang schon eingelesene Beiträge mit ihrer damals letzten Nachricht, denn er geht über mehrere Schritte. */
    private final Map<Long, Long> checked = new HashMap<>();
    /** Bereiche, deren Kanal sich gerade nicht anlegen oder ändern lässt, mit dem Zeitpunkt des nächsten Versuchs. */
    private final Map<Long, Instant> paused = new HashMap<>();
    /** In diesem Durchgang nicht übernommen, etwa weil der Verfasser gesperrt ist. */
    private final Set<Long> refused = new HashSet<>();
    /** Forenkanäle, deren Markierungen sich geändert haben. Danach stimmen womöglich auch die ihrer Beiträge nicht mehr. */
    private final Set<Long> retagged = ConcurrentHashMap.newKeySet();
    private volatile Status status = new Status(false, false, false, null, List.of());

    DiscordForum(JdbcClient db, DiscordSettings settings, DiscordCrew crew, DiscordLinks links, DiscordAlliances alliances, ChatService chat, ForumAccess access, ForumBoards boards,
                 ForumWriter writer, ForumSite site, ForumTags tags) {
        this.db = db;
        this.settings = settings;
        this.crew = crew;
        this.links = links;
        this.alliances = alliances;
        this.chat = chat;
        this.access = access;
        this.boards = boards;
        this.writer = writer;
        this.site = site;
        this.tags = tags;
    }

    public Status status() {
        return status;
    }

    void offline() {
        status = new Status(false, false, false, null, List.of());
        lost();
    }

    void seen(Guild guild, boolean readable) {
        status = new Status(true, readable, ready(guild), guild.getName(), guild.getForumChannels().stream().map(c -> new Channel(c.getId(), c.getName())).toList());
    }

    private boolean ready(Guild guild) {
        return settings.object(guild.getIdLong(), "text:welcome").isPresent();
    }

    /** Ab jetzt kann etwas fehlen. */
    void lost() {
        breaks.incrementAndGet();
        current.clear();
    }

    /**
     * Ein Schritt des Abgleichs.
     *
     * @param readable der Bot darf Nachrichtentexte lesen
     * @param wire     für alles, was die Bibliothek nicht anbietet
     * @return ob noch etwas wartet
     */
    boolean sync(Guild guild, boolean readable, Wire wire) {
        seen(guild, readable);
        if (!access.options().discord()) {
            current.clear();
            return false;
        }
        channels(guild, wire);
        // Ein ausgeschalteter Bereich hat danach eine Lücke.
        current.retainAll(synced().stream().map(Board::channel).filter(java.util.Objects::nonNull).toList());
        boolean more = readable && missed(guild, wire);
        return gone(guild, wire) | topics(guild) | posts(guild, wire) | changes(guild, wire) | closings(guild, wire) | more;
    }

    // ---- Kanäle

    private List<Board> synced() {
        return db.sql("SELECT * FROM forum_boards WHERE synced ORDER BY position, id").query((rs, i) -> new Board(rs.getLong("id"), rs.getString("name"),
                rs.getString("description"), rs.getBoolean("team_only"), Sql.nullableLong(rs, "discord_channel"), rs.getBoolean("discord_own"), rs.getBoolean("discord_stale"),
                rs.getBoolean("discord_resumed"))).list();
    }

    private void channels(Guild guild, Wire wire) {
        paused.values().removeIf(at -> at.isBefore(Instant.now()));
        for (Board board : synced()) {
            if (paused.containsKey(board.id)) {
                continue;
            }
            ForumChannel channel = board.channel == null ? null : guild.getForumChannelById(board.channel);
            try {
                if (channel == null) {
                    if (board.channel != null) {
                        // Anderer Server gewählt oder ohne Verbindung gelöscht.
                        boards.unlink(board.id);
                    }
                    if (ready(guild)) {
                        tags(board.id, create(guild, board), wire);
                    }
                    continue;
                }
                if (board.own && board.stale) {
                    channel.getManager().setName(name(board)).setTopic(board.description).timeout(WAIT_SECONDS, TimeUnit.SECONDS).complete();
                    rights(guild, channel, board);
                    db.sql("UPDATE forum_boards SET discord_stale = false WHERE id = :id").param("id", board.id).update();
                }
                if (!tags.same(board.id, channel.getAvailableTags().stream().map(DiscordForum::remote).toList(), channel.isTagRequired())) {
                    tags(board.id, board.channel, wire);
                }
                if (retagged.remove(board.channel)) {
                    guild.getThreadChannels().stream().filter(t -> t.getParentChannel().getIdLong() == board.channel).forEach(this::threadChanged);
                }
            } catch (RuntimeException e) {
                LOG.warn("Forenkanal für {} nicht angelegt oder geändert: {}", board.name, e.getMessage());
                // Kanäle lassen sich nur zweimal in zehn Minuten umbenennen. Ohne Pause stünde der Bot so lange still.
                paused.put(board.id, Instant.now().plus(PAUSE));
                problem(board.id, "Der Kanal ließ sich nicht anlegen oder ändern, der Bot versucht es in einigen Minuten wieder: " + reason(e));
            }
        }
    }

    // ---- Markierungen

    private static ForumTags.Remote remote(net.dv8tion.jda.api.entities.channel.forums.ForumTag tag) {
        var emoji = tag.getEmoji();
        boolean own = emoji != null && emoji.getType() == net.dv8tion.jda.api.entities.emoji.Emoji.Type.CUSTOM;
        return new ForumTags.Remote(tag.getIdLong(), tag.getName(), emoji == null || own ? "" : emoji.getName(), own ? (Long) emoji.asCustom().getIdLong() : null, tag.isModerated());
    }

    private static List<ForumTags.Remote> remotes(JsonNode channel) {
        List<ForumTags.Remote> result = new ArrayList<>();
        for (JsonNode tag : channel.path("available_tags")) {
            Long emoji = tag.hasNonNull("emoji_id") ? tag.get("emoji_id").asLong() : null;
            result.add(new ForumTags.Remote(tag.get("id").asLong(), tag.get("name").asText(), emoji != null || !tag.hasNonNull("emoji_name") ? "" : tag.get("emoji_name").asText(),
                    emoji, tag.path("moderated").asBoolean()));
        }
        return result;
    }

    private static boolean required(JsonNode channel) {
        return (channel.path("flags").asInt() & REQUIRE_TAG) != 0;
    }

    /** Gleicht die Markierungen eines Bereichs ab. Dafür zählt nur, was Discord jetzt antwortet: Die Bibliothek erfährt Änderungen erst etwas später. */
    private void tags(long board, long channel, Wire wire) {
        JsonNode now = wire.get(channel);
        List<ForumTags.Push> push = tags.merge(board, remotes(now), required(now));
        if (push == null) {
            return;
        }
        boolean required = tags.required(board);
        List<Map<String, Object>> list = new ArrayList<>();
        for (ForumTags.Push one : push) {
            Map<String, Object> tag = new LinkedHashMap<>();
            if (one.tag().id() != null) {
                tag.put("id", one.tag().id().toString());
            }
            tag.put("name", one.tag().name());
            tag.put("moderated", one.tag().team());
            tag.put("emoji_id", one.tag().emojiId() == null ? null : one.tag().emojiId().toString());
            tag.put("emoji_name", one.tag().emoji().isEmpty() ? null : one.tag().emoji());
            list.add(tag);
        }
        int flags = now.path("flags").asInt();
        JsonNode after = wire.patch(channel, Map.of("available_tags", list, "flags", required ? flags | REQUIRE_TAG : flags & ~REQUIRE_TAG));
        tags.sent(board, push, required, remotes(after));
    }

    /** Jemand hat die Markierungen eines Forenkanals geändert. */
    void tagsChanged(long channel) {
        retagged.add(channel);
    }

    private static List<Long> marks(ThreadChannel thread) {
        return thread.getAppliedTags().stream().map(ForumTagSnowflake::getIdLong).toList();
    }

    private static String name(Board board) {
        return DiscordLayout.normal("💬┃" + board.name);
    }

    private long create(Guild guild, Board board) {
        OptionalLong known = settings.object(guild.getIdLong(), CATEGORY);
        Category category = known.isPresent() ? guild.getCategoryById(known.getAsLong()) : null;
        if (category == null) {
            category = guild.createCategory(settings.current().options().category("💬 Forum")).complete();
            settings.remember(guild.getIdLong(), CATEGORY, category.getIdLong());
        }
        ChannelAction<ForumChannel> action = guild.createForumChannel(name(board), category).setTopic(board.description)
                .addPermissionOverride(guild.getSelfMember(), EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_SEND_IN_THREADS), Set.of());
        if (board.teamOnly) {
            action = action.addPermissionOverride(guild.getPublicRole(), Set.of(), Set.of(Permission.MESSAGE_SEND));
            for (var role : crew.roles(guild)) {
                action = action.addPermissionOverride(role, Set.of(Permission.MESSAGE_SEND), Set.of());
            }
        }
        long id = action.complete().getIdLong();
        db.sql("UPDATE forum_boards SET discord_channel = :channel, discord_own = true, discord_stale = false, discord_error = NULL WHERE id = :id")
                .param("channel", id).param("id", board.id).update();
        return id;
    }

    private void rights(Guild guild, ForumChannel channel, Board board) {
        if (board.teamOnly) {
            channel.upsertPermissionOverride(guild.getPublicRole()).deny(Permission.MESSAGE_SEND).complete();
            crew.roles(guild).forEach(r -> channel.upsertPermissionOverride(r).grant(Permission.MESSAGE_SEND).complete());
        } else if (channel.getPermissionOverride(guild.getPublicRole()) != null) {
            channel.upsertPermissionOverride(guild.getPublicRole()).clear(Permission.MESSAGE_SEND).complete();
        }
    }

    /** @param rebuilding der Server wird gerade neu aufgebaut, dann entstehen die Kanäle danach von selbst neu */
    void channelDeleted(long channel, boolean rebuilding) {
        current.remove(channel);
        db.sql("SELECT id FROM forum_boards WHERE discord_channel = :id").param("id", channel).query(Long.class).optional().ifPresent(board -> {
            if (rebuilding) {
                boards.unlink(board);
            } else {
                boards.channelDeleted(channel);
            }
        });
    }

    private void problem(long board, String text) {
        db.sql("UPDATE forum_boards SET discord_error = :text WHERE id = :id").param("text", DiscordTickets.cut(text, 400)).param("id", board).update();
    }

    private static String reason(RuntimeException e) {
        return e instanceof ErrorResponseException r ? r.getMeaning() : e.getMessage();
    }

    // ---- Website nach Discord

    /** Gelöschte und umgezogene Themen und gelöschte Beiträge verschwinden auf Discord. */
    private boolean gone(Guild guild, Wire wire) {
        List<Long> moved = db.sql("SELECT thread_id FROM forum_gone WHERE retry_at IS NULL OR retry_at < now() LIMIT :limit").param("limit", BATCH).query(Long.class).list();
        for (long thread : moved) {
            db.sql(delete(guild, thread, wire) ? "DELETE FROM forum_gone WHERE thread_id = :id"
                    : "UPDATE forum_gone SET retry_at = now() + interval '10 minutes' WHERE thread_id = :id").param("id", thread).update();
        }
        List<Known> topics = db.sql("SELECT t.* FROM forum_topics t" + SYNCED + "WHERE t.deleted_at IS NOT NULL AND t.discord_thread IS NOT NULL AND" + DUE
                + "ORDER BY t.id LIMIT :limit").param("limit", BATCH).query(DiscordForum::known).list();
        for (Known topic : topics) {
            if (delete(guild, topic.thread, wire)) {
                db.sql("UPDATE forum_topics SET discord_thread = NULL WHERE id = :id").param("id", topic.id).update();
            } else {
                later(topic.id);
            }
        }
        List<Post> posts = select("p.deleted_at IS NOT NULL AND p.discord_message IS NOT NULL");
        for (Post post : posts) {
            attempt(post.topic, post.id, () -> {
                ThreadChannel thread = open(guild, post.channel, post.thread, wire);
                if (thread != null) {
                    ignoring(ErrorResponse.UNKNOWN_MESSAGE, () -> thread.deleteMessageById(post.message).complete());
                }
                db.sql("UPDATE forum_posts SET discord_message = NULL, dirty = false WHERE id = :id").param("id", post.id).update();
            });
        }
        return moved.size() == BATCH || topics.size() == BATCH || posts.size() == BATCH;
    }

    /** @return ob es den Beitrag auf Discord jetzt nicht mehr gibt */
    private boolean delete(Guild guild, long thread, Wire wire) {
        try {
            // Auch archivierte Beiträge, die die Bibliothek nicht kennt.
            ThreadChannel known = guild.getThreadChannelById(thread);
            if (known != null) {
                known.delete().complete();
                return true;
            }
            for (ForumChannel channel : guild.getForumChannels()) {
                ThreadChannel old = archived(channel, thread);
                if (old != null) {
                    old.delete().complete();
                    return true;
                }
            }
            return !exists(thread, wire);
        } catch (ErrorResponseException e) {
            if (e.getErrorResponse() == ErrorResponse.UNKNOWN_CHANNEL) {
                return true;
            }
            LOG.warn("Thema auf Discord nicht gelöscht: {}", e.getMessage());
        } catch (RuntimeException e) {
            LOG.warn("Thema auf Discord nicht gelöscht: {}", e.getMessage());
        }
        return false;
    }

    private static void ignoring(ErrorResponse expected, Runnable work) {
        try {
            work.run();
        } catch (ErrorResponseException e) {
            if (e.getErrorResponse() != expected) {
                throw e;
            }
        }
    }

    private static ThreadChannel archived(ForumChannel channel, long id) {
        for (ThreadChannel thread : channel.retrieveArchivedPublicThreadChannels()) {
            if (thread.getIdLong() == id) {
                return thread;
            }
        }
        return null;
    }

    /** Fragt einen Beitrag einzeln ab, den keine Liste nennt. Listen sind manchmal unvollständig, erst diese Antwort zählt. Er ist danach nicht mehr archiviert. */
    private static boolean exists(long thread, Wire wire) {
        try {
            wire.patch(thread, Map.of("archived", false));
            return true;
        } catch (UnknownChannel e) {
            return false;
        }
    }

    /** Der Beitrag auf Discord, wieder geöffnet, falls er archiviert war. {@code null}, wenn es ihn nicht mehr gibt. */
    private static ThreadChannel open(Guild guild, long channel, long id, Wire wire) {
        ThreadChannel thread = guild.getThreadChannelById(id);
        if (thread == null) {
            ForumChannel forum = guild.getForumChannelById(channel);
            if (forum == null) {
                throw new IllegalStateException("Den Kanal gibt es auf Discord nicht.");
            }
            thread = archived(forum, id);
            if (thread == null && exists(id, wire)) {
                throw new IllegalStateException("Discord nennt den Beitrag gerade nicht.");
            }
        }
        if (thread != null && thread.isArchived()) {
            wire.patch(id, Map.of("archived", false));
        }
        return thread;
    }

    /** Neue Themen. */
    private boolean topics(Guild guild) {
        List<Topic> topics = db.sql("SELECT t.*, p.id AS post, p.text, p.deleted_at IS NOT NULL AS gone, " + AUTHOR + "FROM forum_topics t" + SYNCED
                        + "JOIN forum_posts p ON p.topic_id = t.id AND p.opening WHERE t.deleted_at IS NULL AND t.discord_thread IS NULL AND" + DUE
                        + "ORDER BY t.id LIMIT :limit").param("limit", BATCH)
                .query((rs, i) -> new Topic(rs.getLong("id"), rs.getString("title"), rs.getBoolean("closed"), rs.getLong("board_id"), rs.getLong("post"), rs.getString("text"),
                        rs.getString("author"), rs.getBoolean("gone"))).list();
        for (Topic topic : topics) {
            attempt(topic.id, null, () -> {
                long id = db.sql("SELECT discord_channel FROM forum_boards WHERE id = :id").param("id", topic.board).query(Long.class).single();
                ForumChannel channel = guild.getForumChannelById(id);
                if (channel == null) {
                    throw new IllegalStateException("Den Kanal gibt es auf Discord nicht.");
                }
                ForumPostAction action = channel.createForumPost(topic.title, MessageCreateData.fromEmbeds(
                        embed(guild, topic.id, topic.post, topic.author, topic.gone ? "*Der erste Beitrag wurde gelöscht.*" : topic.text)));
                List<Long> marks = tags.remotes(topic.id);
                if (marks.isEmpty() && channel.isTagRequired()) {
                    // Ein älteres Thema ohne Markierung nimmt Discord nur mit einer an. Sie gilt dann auch im Web.
                    var some = channel.getAvailableTags().stream().min(Comparator.comparing(net.dv8tion.jda.api.entities.channel.forums.ForumTag::isModerated));
                    if (some.isPresent()) {
                        tags.join(topic.id, topic.board, List.of(some.get().getIdLong()));
                        marks = tags.remotes(topic.id);
                    }
                }
                List<Long> chosen = marks;
                if (!chosen.isEmpty()) {
                    action = action.setTags(chosen.stream().map(ForumTagSnowflake::fromId).toList());
                }
                ThreadChannel thread = action.complete().getThreadChannel();
                // Was sich während der Übertragung geändert hat, bleibt vorgemerkt.
                if (db.sql("UPDATE forum_topics t SET discord_thread = :thread, discord_read = :thread, dirty = t.closed OR t.title <> :title OR :marked, marks_dirty = :marked, marks_read = true FROM forum_boards b "
                                + "WHERE t.id = :id AND t.board_id = :board AND t.discord_thread IS NULL AND b.id = t.board_id AND b.discord_channel = :channel")
                        .param("thread", thread.getIdLong()).param("title", topic.title)
                        .param("marked", !chosen.equals(tags.remotes(topic.id))).param("id", topic.id).param("board", topic.board).param("channel", id).update() == 0) {
                    // Inzwischen umgezogen, dann entsteht es im neuen Kanal.
                    thread.delete().complete();
                    return;
                }
                if (!topic.gone) {
                    db.sql("UPDATE forum_posts SET discord_message = :message, dirty = text <> :text WHERE id = :id").param("message", thread.getIdLong())
                            .param("text", topic.text).param("id", topic.post).update();
                }
            });
        }
        return topics.size() == BATCH;
    }

    /** Neue und geänderte Beiträge. */
    private boolean posts(Guild guild, Wire wire) {
        List<Post> posts = select("p.deleted_at IS NULL AND (p.discord_message IS NULL OR p.dirty)");
        Set<Long> stuck = new HashSet<>();
        for (Post post : posts) {
            // Scheitert einer, warten die folgenden desselben Themas, damit die Reihenfolge stimmt.
            if (!stuck.contains(post.topic) && !attempt(post.topic, post.id, () -> {
                ThreadChannel thread = open(guild, post.channel, post.thread, wire);
                if (thread == null) {
                    vanished(post.topic, post.thread);
                    return;
                }
                MessageEmbed embed = embed(guild, post.topic, post.id, post.author, post.text);
                if (post.message == null) {
                    long id = thread.sendMessageEmbeds(embed).setAllowedMentions(Set.of()).complete().getIdLong();
                    // Ist das Thema inzwischen umgezogen, verschwindet der alte Beitrag samt dieser Nachricht.
                    db.sql("UPDATE forum_posts SET discord_message = :message, dirty = text <> :text WHERE id = :id AND EXISTS (SELECT 1 FROM forum_topics "
                                    + "WHERE id = topic_id AND discord_thread = :thread)").param("message", id).param("text", post.text).param("id", post.id)
                            .param("thread", post.thread).update();
                } else {
                    ignoring(ErrorResponse.UNKNOWN_MESSAGE, () -> thread.editMessageEmbedsById(post.message, embed).complete());
                    // Hat jemand inzwischen noch einmal geändert, bleibt der Beitrag vorgemerkt.
                    db.sql("UPDATE forum_posts SET dirty = false WHERE id = :id AND text = :text").param("id", post.id).param("text", post.text).update();
                }
            })) {
                stuck.add(post.topic);
            }
        }
        return posts.size() == BATCH && stuck.size() < BATCH;
    }

    /** Den Beitrag gibt es auf Discord nicht mehr. Verschwand er vielleicht, während der Abgleich aus war, bleibt das Thema und entsteht dort neu. */
    private void vanished(long topic, long thread) {
        if (db.sql("SELECT b.discord_resumed FROM forum_boards b JOIN forum_topics t ON t.board_id = b.id WHERE t.id = :id").param("id", topic).query(Boolean.class).single()) {
            writer.threadMissing(thread);
        } else {
            writer.threadDeleted(thread);
        }
    }

    /** Titel, Sperre und Markierungen. */
    private boolean changes(Guild guild, Wire wire) {
        record Change(long id, long board, long thread, String title, boolean closed, boolean marked, boolean read) {
        }
        List<Change> changes = db.sql("SELECT t.* FROM forum_topics t" + SYNCED + "WHERE t.deleted_at IS NULL AND t.dirty AND t.discord_thread IS NOT NULL AND" + DUE
                + "ORDER BY t.id LIMIT :limit").param("limit", BATCH)
                .query((rs, i) -> new Change(rs.getLong("id"), rs.getLong("board_id"), rs.getLong("discord_thread"), rs.getString("title"), rs.getBoolean("closed"),
                        rs.getBoolean("marks_dirty"), rs.getBoolean("marks_read"))).list();
        for (Change change : changes) {
            attempt(change.id, null, () -> {
                Map<String, Object> body = new HashMap<>(Map.of("name", change.title, "locked", change.closed, "archived", false));
                List<Long> marks;
                try {
                    if (change.marked && !change.read) {
                        List<Long> there = new ArrayList<>();
                        JsonNode post = wire.get(change.thread);
                        post.path("applied_tags").forEach(t -> there.add(t.asLong()));
                        // Ein gelöschter Tag kann noch am Beitrag hängen.
                        there.retainAll(remotes(wire.get(post.get("parent_id").asLong())).stream().map(ForumTags.Remote::id).toList());
                        tags.join(change.id, change.board, there);
                    }
                    marks = tags.remotes(change.id);
                    // Nur wenn sie im Web jemand geändert hat, sonst verschwänden Tags, die das Web noch nicht kennt.
                    if (change.marked && (!marks.isEmpty() || !tags.required(change.board))) {
                        body.put("applied_tags", marks.stream().map(String::valueOf).toList());
                    }
                    wire.patch(change.thread, body);
                } catch (UnknownChannel e) {
                    vanished(change.id, change.thread);
                    return;
                }
                if (marks.equals(tags.remotes(change.id))) {
                    db.sql("UPDATE forum_topics SET dirty = false, marks_dirty = false WHERE id = :id AND title = :title AND closed = :closed AND marks_dirty = :marked "
                            + "AND discord_thread = :thread").param("marked", change.marked).param("id", change.id)
                            .param("thread", change.thread).param("title", change.title).param("closed", change.closed).update();
                }
            });
        }
        return changes.size() == BATCH;
    }

    /** Die Frage, ob ein Beitrag geschlossen werden kann: mit Knöpfen, solange sie offen ist, danach mit dem Ergebnis. */
    private boolean closings(Guild guild, Wire wire) {
        record Asked(long id, long channel, long thread, String state, Long message, Long author) {
        }
        List<Asked> list = db.sql("SELECT t.*, b.discord_channel, coalesce(t.discord_user, l.discord_id) AS author FROM forum_topics t" + SYNCED
                        + "LEFT JOIN discord_links l ON l.user_id = t.user_id WHERE t.deleted_at IS NULL AND t.discord_thread IS NOT NULL AND t.close_state IS NOT NULL "
                        + "AND t.close_state IS DISTINCT FROM t.close_shown AND" + DUE + "ORDER BY t.id LIMIT :limit").param("limit", BATCH)
                .query((rs, i) -> new Asked(rs.getLong("id"), rs.getLong("discord_channel"), rs.getLong("discord_thread"), rs.getString("close_state"),
                        Sql.nullableLong(rs, "close_message"), Sql.nullableLong(rs, "author"))).list();
        for (Asked asked : list) {
            attempt(asked.id, null, () -> {
                Long message = asked.message;
                boolean open = asked.state.equals("ASKED");
                if (open || message != null) {
                    ThreadChannel thread = open(guild, asked.channel, asked.thread, wire);
                    if (thread == null) {
                        vanished(asked.id, asked.thread);
                        return;
                    }
                    EmbedBuilder embed = DiscordEmbeds.of(guild.getJDA().getSelfUser(), settings.current().options().rgb()).setDescription(closing(asked.state));
                    if (open) {
                        MessageCreateBuilder question = new MessageCreateBuilder().setEmbeds(embed.setTitle("Ist dein Beitrag fertig?").build())
                                .setComponents(ActionRow.of(Button.success(CLOSE, "Ja, schließen"), Button.secondary(KEEP, "Noch offen")));
                        if (asked.author != null) {
                            question.setContent("<@" + asked.author + ">").setAllowedMentions(Set.of()).mentionUsers(asked.author);
                        }
                        message = thread.sendMessage(question.build()).complete().getIdLong();
                    } else {
                        long old = message;
                        ignoring(ErrorResponse.UNKNOWN_MESSAGE, () -> thread.editMessageEmbedsById(old, embed.build()).setComponents(List.of()).complete());
                    }
                }
                // Kam die Antwort schon währenddessen, zeigt der nächste Durchgang sie.
                boolean kept = db.sql("UPDATE forum_topics SET close_shown = :state, close_message = :message WHERE id = :id AND discord_thread = :thread AND close_message IS NOT DISTINCT FROM :before")
                        .param("state", asked.state).param("message", message, Types.BIGINT).param("id", asked.id).param("thread", asked.thread)
                        .param("before", asked.message, Types.BIGINT).update() > 0;
                if (kept && open && asked.message != null) {
                    // Noch einmal gefragt, dann stehen die Knöpfe nur unter der neuen Nachricht.
                    ThreadChannel thread = open(guild, asked.channel, asked.thread, wire);
                    if (thread != null) {
                        ignoring(ErrorResponse.UNKNOWN_MESSAGE, () -> thread.deleteMessageById(asked.message).complete());
                    }
                }
            });
        }
        return list.size() == BATCH;
    }

    private static String closing(String state) {
        return switch (state) {
            case "ASKED" -> "Das Team hält diesen Beitrag für erledigt. Können wir ihn schließen? Dann schreiben Spieler hier nichts mehr, lesen kann man ihn weiterhin.\n\n"
                    + "Antworten kann, wer den Beitrag eröffnet hat, hier oder auf der Website.";
            case "CLOSED" -> "🔒 Dieser Beitrag ist geschlossen. Lesen kann man ihn weiterhin.";
            case "OPEN" -> "Hier ist noch etwas offen, der Beitrag ist geöffnet.";
            default -> "Das Team hat die Frage zurückgezogen, der Beitrag bleibt geöffnet.";
        };
    }

    private List<Post> select(String which) {
        return db.sql("SELECT p.*, t.discord_thread, b.discord_channel, " + AUTHOR + "FROM forum_posts p JOIN forum_topics t ON t.id = p.topic_id" + SYNCED
                        + "WHERE t.deleted_at IS NULL AND t.discord_thread IS NOT NULL AND NOT (p.from_discord AND p.discord_message IS NOT NULL AND p.deleted_at IS NULL) AND " + which
                        + " AND NOT (p.opening AND p.discord_message IS NULL) AND" + DUE + "ORDER BY p.id LIMIT :limit").param("limit", BATCH)
                .query((rs, i) -> new Post(rs.getLong("id"), rs.getLong("topic_id"), rs.getLong("discord_channel"), rs.getLong("discord_thread"), rs.getString("author"),
                        rs.getString("text"), Sql.nullableLong(rs, "discord_message"), rs.getBoolean("opening"))).list();
    }

    private boolean attempt(long topic, Long post, Runnable work) {
        try {
            work.run();
            db.sql("UPDATE forum_boards SET discord_error = NULL WHERE discord_error IS NOT NULL AND id = (SELECT board_id FROM forum_topics WHERE id = :id)").param("id", topic).update();
            return true;
        } catch (RuntimeException e) {
            LOG.warn("Thema {} (Beitrag {}) nicht nach Discord gebracht: {}", topic, post, e.getMessage());
            later(topic);
            db.sql("SELECT board_id FROM forum_topics WHERE id = :id").param("id", topic).query(Long.class).optional()
                    .ifPresent(b -> problem(b, "Ein Beitrag kam nicht auf Discord an, der Bot versucht es weiter: " + reason(e)));
            return false;
        }
    }

    private void later(long topic) {
        db.sql("UPDATE forum_topics SET discord_retry = now() + interval '10 minutes' WHERE id = :id").param("id", topic).update();
    }

    private MessageEmbed embed(Guild guild, long topic, long post, String author, String text) {
        return DiscordEmbeds.of(guild.getJDA().getSelfUser(), settings.current().options().rgb()).setAuthor(DiscordTickets.cut(author, 200),
                        site.link("/thema/" + topic + "?beitrag=" + post).orElse(null)).setDescription(DiscordTickets.cut(text, EMBED))
                .setFooter("Im Forum auf der Website geschrieben").build();
    }

    // ---- Discord zur Website

    /** Ob dieser Kanal ein Beitrag in einem abgeglichenen Forenkanal ist. */
    boolean here(ThreadChannel thread) {
        return thread.getParentChannel() instanceof ForumChannel && board(thread.getParentChannel().getIdLong()) != null;
    }

    private Long board(long channel) {
        return !access.options().discord() ? null
                : db.sql("SELECT id FROM forum_boards WHERE discord_channel = :id AND synced").param("id", channel).query(Long.class).optional().orElse(null);
    }

    /** Gerade geschrieben. */
    void received(ThreadChannel thread, Message message) {
        Long board = board(thread.getParentChannel().getIdLong());
        // Mit Lücke bringt das Nachholen sie mit.
        if (board == null || !current.contains(thread.getParentChannel().getIdLong())) {
            return;
        }
        if (!writer.knows(thread.getIdLong())) {
            if (thread.getOwnerIdLong() == thread.getGuild().getSelfMember().getIdLong()) {
                return;
            }
            if (message.getIdLong() == thread.getIdLong()) {
                answer(message, start(board, thread, message));
            } else {
                synced().stream().filter(b -> b.id == board).findFirst().ifPresent(b -> fill(b, thread, null));
            }
            return;
        }
        answer(message, take(thread.getIdLong(), message));
        read(thread.getIdLong(), message.getIdLong());
    }

    private static void answer(Message message, String refusal) {
        if (refusal != null) {
            message.replyEmbeds(new EmbedBuilder().setColor(DiscordEmbeds.CLOSED).setDescription("Nicht auf der Website angekommen: " + refusal).build())
                    .queue(m -> m.delete().queueAfter(NOTICE_SECONDS, TimeUnit.SECONDS, null, e -> { }), e -> LOG.debug("Hinweis nicht gesendet: {}", e.getMessage()));
        }
    }

    /** @return Grund, warum es nicht ging, sonst {@code null} */
    private String start(long board, ThreadChannel thread, Message message) {
        String text = text(message);
        String refusal = refusal(message);
        if (refusal == null && !mayOpen(board, thread, message)) {
            refusal = "Hier eröffnet nur das Team Themen. Antworten darf jeder.";
        }
        if (refusal == null) {
            writer.openOnDiscord(board, thread.getIdLong(), thread.getName(), thread.isLocked(), marks(thread), member(message), text.isEmpty() ? "*(ohne Text)*" : text,
                    message.getTimeCreated().toInstant());
        }
        return refusal;
    }

    /** In Bereichen des Teams reicht das Recht im Kanal nicht: Einen selbst gewählten Kanal richtet der Bot nicht ein. */
    private boolean mayOpen(long board, ThreadChannel thread, Message message) {
        if (!db.sql("SELECT team_only FROM forum_boards WHERE id = :id").param("id", board).query(Boolean.class).single()) {
            return true;
        }
        // Fehlt die erste Nachricht, zählt trotzdem, wer den Beitrag eröffnet hat.
        long opener = message.getIdLong() == thread.getIdLong() ? message.getAuthor().getIdLong() : thread.getOwnerIdLong();
        Optional<Long> user = links.ofMember(opener).map(DiscordLinks.Link::userId);
        if (user.isPresent() && db.sql("SELECT role <> 'PLAYER' FROM users WHERE id = :id").param("id", user.get()).query(Boolean.class).optional().orElse(false)) {
            return true;
        }
        try {
            Set<Long> ranks = crew.roles(thread.getGuild()).stream().map(net.dv8tion.jda.api.entities.Role::getIdLong).collect(Collectors.toSet());
            return thread.getGuild().retrieveMemberById(opener).complete().getUnsortedRoles().stream().anyMatch(r -> ranks.contains(r.getIdLong()));
        } catch (ErrorResponseException e) {
            // Hat den Server verlassen.
            return false;
        }
    }

    private String take(long thread, Message message) {
        String text = text(message);
        String refusal = text.isEmpty() ? null : refusal(message);
        if (!text.isEmpty() && refusal == null) {
            writer.replyOnDiscord(thread, message.getIdLong(), member(message), text, message.getTimeCreated().toInstant());
        }
        return refusal;
    }

    private String refusal(Message message) {
        DiscordLinks.Link link = links.ofMember(message.getAuthor().getIdLong()).orElse(null);
        if (link == null) {
            return null;
        }
        if (alliances.banned(link.userId())) {
            return "Dein Spielkonto ist gesperrt.";
        }
        try {
            chat.requireNotMuted(link.userId());
            return null;
        } catch (ApiException e) {
            return e.getMessage();
        }
    }

    private Member member(Message message) {
        String name = message.getMember() == null ? message.getAuthor().getEffectiveName() : message.getMember().getEffectiveName();
        return new Member(links.ofMember(message.getAuthor().getIdLong()).map(DiscordLinks.Link::userId).orElse(null), message.getAuthor().getIdLong(), DiscordTickets.cut(name, 60));
    }

    private static String text(Message message) {
        String files = message.getAttachments().stream().map(a -> "📎 " + a.getFileName() + " (auf Discord)").collect(Collectors.joining("\n"));
        return (message.getContentDisplay().strip() + "\n\n" + files).strip();
    }

    void edited(Message message) {
        String text = text(message);
        if (!text.isEmpty() && synced(message.getIdLong()) && refusal(message) == null) {
            writer.editedOnDiscord(message.getIdLong(), text);
        }
    }

    void deleted(Collection<Long> messages) {
        messages.stream().filter(this::synced).forEach(writer::deletedOnDiscord);
        messages.forEach(writer::questionDeleted);
    }

    /** Ob diese Nachricht zu einem Bereich gehört, der gerade abgeglichen wird. */
    private boolean synced(long message) {
        return access.options().discord() && db.sql("SELECT EXISTS (SELECT 1 FROM forum_posts p JOIN forum_topics t ON t.id = p.topic_id JOIN forum_boards b "
                + "ON b.id = t.board_id WHERE p.discord_message = :id AND b.synced)").param("id", message).query(Boolean.class).single();
    }

    /** Ein Beitrag wurde gelöscht. Verschwindet der ganze Kanal, bleiben die Themen auf der Website. */
    void threadDeleted(Guild guild, long parent, long thread) {
        if (guild.getForumChannelById(parent) != null && board(parent) != null) {
            writer.threadDeleted(thread);
        }
    }

    /** Titel, Sperre oder Markierungen auf Discord geändert. */
    void threadChanged(ThreadChannel thread) {
        if (here(thread)) {
            writer.threadChanged(thread.getIdLong(), thread.getName(), thread.isLocked(), marks(thread));
        }
    }

    private void read(long thread, long message) {
        db.sql("UPDATE forum_topics SET discord_read = greatest(discord_read, :message) WHERE discord_thread = :thread").param("message", message).param("thread", thread).update();
    }

    private static Known known(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new Known(rs.getLong("id"), rs.getLong("discord_thread"), rs.getLong("discord_read"), Sql.instant(rs, "last_at"));
    }

    /**
     * Holt nach, was ohne Verbindung geschah, und liest einen neu gewählten Kanal ein.
     *
     * @return ob noch Beiträge warten
     */
    private boolean missed(Guild guild, Wire wire) {
        int seen = breaks.get();
        List<ThreadChannel> active = null;
        int done = 0;
        for (Board board : synced()) {
            ForumChannel channel = board.channel == null || current.contains(board.channel) ? null : guild.getForumChannelById(board.channel);
            if (channel == null) {
                continue;
            }
            try {
                active = active == null ? guild.retrieveActiveThreads().complete() : active;
                Map<Long, ThreadChannel> threads = new LinkedHashMap<>();
                active.stream().filter(t -> t.getParentChannel().getIdLong() == channel.getIdLong()).forEach(t -> threads.put(t.getIdLong(), t));
                channel.retrieveArchivedPublicThreadChannels().forEach(t -> threads.putIfAbsent(t.getIdLong(), t));
                Map<Long, Known> topics = new HashMap<>();
                db.sql("SELECT * FROM forum_topics WHERE board_id = :board AND discord_thread IS NOT NULL AND deleted_at IS NULL").param("board", board.id)
                        .query(DiscordForum::known).list().forEach(t -> topics.put(t.thread, t));
                topics.keySet().stream().filter(t -> !threads.containsKey(t) && !exists(t, wire))
                        .forEach(board.resumed ? writer::threadMissing : writer::threadDeleted);
                List<ThreadChannel> order = new ArrayList<>(threads.values());
                order.sort(Comparator.comparingLong(ThreadChannel::getIdLong));
                for (ThreadChannel thread : order) {
                    Known topic = topics.get(thread.getIdLong());
                    if (topic == null && (thread.getOwnerIdLong() == guild.getSelfMember().getIdLong() || refused.contains(thread.getIdLong())
                            || writer.knows(thread.getIdLong()))) {
                        continue;
                    }
                    long latest = thread.getLatestMessageIdLong();
                    Long before = checked.get(thread.getIdLong());
                    if (before != null && latest <= before) {
                        continue;
                    }
                    boolean recent = topic != null && before == null && topic.last.isAfter(Instant.now().minus(RECENT));
                    if (topic != null) {
                        writer.threadChanged(topic.thread, thread.getName(), thread.isLocked(), marks(thread));
                    }
                    if (topic == null || recent || latest > topic.read) {
                        if (done++ >= THREADS) {
                            return true;
                        }
                        // Die letzte Nachricht kann gelöscht sein oder vom Bot stammen, dann bliebe der gelesene Stand sonst dahinter.
                        fill(board, thread, topic);
                        if (!refused.contains(thread.getIdLong())) {
                            read(thread.getIdLong(), latest);
                        }
                        checked.put(thread.getIdLong(), latest);
                    }
                }
                checked.clear();
                refused.clear();
                current.add(channel.getIdLong());
                if (board.resumed) {
                    db.sql("UPDATE forum_boards SET discord_resumed = false WHERE id = :id").param("id", board.id).update();
                }
            } catch (RuntimeException e) {
                LOG.warn("Forenkanal {} nicht nachgeholt: {}", channel.getName(), e.getMessage());
                problem(board.id, "Beiträge von Discord ließen sich nicht lesen: " + reason(e));
            }
        }
        if (breaks.get() != seen) {
            current.clear();
        }
        return false;
    }

    /** Liest einen Beitrag ab dem letzten Stand ein. @param topic {@code null}, wenn es ihn auf der Website noch nicht gibt */
    private void fill(Board board, ThreadChannel thread, Known topic) {
        long id = thread.getIdLong();
        long after = topic == null ? id - 1 : topic.read;
        List<Message> page;
        do {
            page = thread.getHistoryAfter(after, HISTORY).complete().getRetrievedHistory().stream().sorted(Comparator.comparingLong(Message::getIdLong)).toList();
            for (Message message : page) {
                after = message.getIdLong();
                if (!DiscordBot.person(message)) {
                    continue;
                }
                if (after != id && !writer.knows(id)) {
                    // Den ersten Beitrag hat jemand auf Discord gelöscht, das Thema gibt es dort trotzdem.
                    if (!mayOpen(board.id, thread, message)) {
                        refused.add(id);
                        return;
                    }
                    writer.openOnDiscord(board.id, id, thread.getName(), thread.isLocked(), marks(thread), member(message), "*(gelöscht)*", thread.getTimeCreated().toInstant());
                    writer.deletedOnDiscord(id);
                }
                if (writer.knows(id)) {
                    take(id, message);
                } else if (start(board.id, thread, message) != null) {
                    // Sein Verfasser ist gesperrt, dann bleibt auch das Thema draußen.
                    refused.add(id);
                    return;
                }
            }
            read(id, after);
        } while (page.size() == HISTORY);
        if (topic != null) {
            compare(thread, topic, board.resumed);
        }
    }

    /** Vergleicht die letzten Nachrichten mit den Beiträgen: Was fehlt, wurde gelöscht. @param resumed der Abgleich war aus, dann bleibt es auf der Website */
    private void compare(ThreadChannel thread, Known topic, boolean resumed) {
        List<Message> last = thread.getHistory().retrievePast(HISTORY).complete();
        long from = last.size() < HISTORY ? 0 : last.stream().mapToLong(Message::getIdLong).min().orElse(0);
        Map<Long, Message> there = last.stream().collect(Collectors.toMap(Message::getIdLong, m -> m));
        db.sql("SELECT discord_message FROM forum_posts WHERE topic_id = :topic AND deleted_at IS NULL AND discord_message BETWEEN :from AND :to")
                .param("topic", topic.id).param("from", from).param("to", topic.read, Types.BIGINT).query(Long.class).list().forEach(id -> {
                    Message message = there.get(id);
                    if (message == null && resumed) {
                        writer.missingOnDiscord(id);
                    } else if (message == null) {
                        writer.deletedOnDiscord(id);
                    } else if (message.isEdited() && DiscordBot.person(message)) {
                        edited(message);
                    }
                });
    }
}
