package de.leitstellelive.discord;

import de.leitstellelive.chat.ChatService;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.users.RateLimiter;
import java.time.Duration;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.modals.Modal;
import net.dv8tion.jda.api.requests.ErrorResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Verbundschat in beide Richtungen. Geflüstertes verlässt das Spiel nicht. */
@Component
class DiscordAllianceChat {

    private record Line(long id, long channel, String author, String text) {
    }

    private record Gone(long id, long channel, long message) {
    }

    private record Room(long alliance, long channel, long read) {
    }

    private static final Logger LOG = LoggerFactory.getLogger(DiscordAllianceChat.class);
    private static final int BATCH = 20;
    private static final int HISTORY = 100;
    private static final int MAX = 500;
    private static final int REMEMBERED = 1000;
    private static final int NOTICE_SECONDS = 15;

    private final JdbcClient db;
    private final DiscordLinks links;
    private final DiscordAlliances alliances;
    private final ChatService chat;
    private final RateLimiter limiter;
    /** Verbünde ohne Lücke im Verlauf. Bei den übrigen darf eine neue Nachricht den Lesestand nicht über die alten hinwegschieben. */
    private final Set<Long> current = ConcurrentHashMap.newKeySet();
    /** Zählt die Unterbrechungen, denn eine kann auch mitten ins Nachholen fallen. */
    private final AtomicInteger breaks = new AtomicInteger();
    /** Vor dem Nachholen schon einzeln angekommen, dort zählen sie nicht noch einmal. */
    private final Set<Long> handled = Collections.synchronizedSet(Collections.newSetFromMap(new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, Boolean> eldest) {
            return size() > REMEMBERED;
        }
    }));

    DiscordAllianceChat(JdbcClient db, DiscordLinks links, DiscordAlliances alliances, ChatService chat, RateLimiter limiter) {
        this.db = db;
        this.links = links;
        this.alliances = alliances;
        this.chat = chat;
        this.limiter = limiter;
    }

    /** Bringt neue und gelöschte Nachrichten aus dem Spiel nach Discord. @return ob noch welche warten */
    boolean sync(Guild guild) {
        String from = " FROM chat_messages c JOIN discord_alliances d ON d.alliance_id = c.alliance_id AND c.id > d.first_chat "
                + "JOIN discord_alliance_parts p ON p.alliance_id = d.alliance_id AND p.key = 'chat' ";
        for (Gone gone : db.sql("SELECT c.id, p.discord_id, c.discord_message" + from + "WHERE c.deleted_by IS NOT NULL AND c.discord_message IS NOT NULL "
                        + "ORDER BY c.id LIMIT :limit").param("limit", BATCH)
                .query((rs, i) -> new Gone(rs.getLong(1), rs.getLong(2), rs.getLong(3))).list()) {
            TextChannel channel = guild.getTextChannelById(gone.channel);
            if (channel != null) {
                delete(channel, gone.message);
            }
            db.sql("UPDATE chat_messages SET discord_message = NULL WHERE id = :id").param("id", gone.id).update();
        }
        // Reihum aus jedem Verbund, sonst hielte ein Kanal, in den der Bot nicht schreiben darf, alle anderen auf.
        List<Line> lines = db.sql("SELECT id, discord_id, name, text FROM (SELECT c.id, p.discord_id, u.name, c.text, "
                        + "row_number() OVER (PARTITION BY c.alliance_id ORDER BY c.id) AS turn" + from + "JOIN users u ON u.id = c.user_id WHERE c.discord_message IS NULL "
                        + "AND c.deleted_by IS NULL AND c.recipient_id IS NULL AND c.created_at > now() - interval '1 day') x ORDER BY turn, id LIMIT :limit")
                .param("limit", BATCH).query((rs, i) -> new Line(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getString(4))).list();
        int sent = 0;
        for (Line line : lines) {
            TextChannel channel = guild.getTextChannelById(line.channel);
            if (channel == null) {
                continue;
            }
            try {
                long id = channel.sendMessage("🎮 **" + DiscordAlliances.plain(line.author) + ":** " + DiscordTickets.cut(line.text, 1800))
                        .setAllowedMentions(Set.of()).complete().getIdLong();
                db.sql("UPDATE chat_messages SET discord_message = :message WHERE id = :id").param("message", id).param("id", line.id).update();
                sent++;
            } catch (RuntimeException e) {
                LOG.warn("Chatnachricht {} nicht auf Discord gezeigt: {}", line.id, e.getMessage());
            }
        }
        return sent > 0 && lines.size() == BATCH;
    }

    private static void delete(TextChannel channel, long message) {
        try {
            channel.deleteMessageById(message).complete();
        } catch (ErrorResponseException e) {
            if (e.getErrorResponse() != ErrorResponse.UNKNOWN_MESSAGE) {
                LOG.warn("Chatnachricht auf Discord nicht gelöscht: {}", e.getMessage());
            }
        }
    }

    Optional<Long> alliance(long channelId) {
        return db.sql("SELECT alliance_id FROM discord_alliance_parts WHERE key = 'chat' AND discord_id = :id").param("id", channelId)
                .query(Long.class).optional();
    }

    /** Eine Nachricht im Kanal geht ins Spiel. Klappt das nicht, erfährt es der Verfasser kurz. */
    void received(long alliance, Message message) {
        boolean gapless = current.contains(alliance);
        if (!gapless) {
            handled.add(message.getIdLong());
        }
        answer(message, take(alliance, message, true));
        if (gapless) {
            read(alliance, message.getIdLong());
        }
    }

    private static void answer(Message message, String refusal) {
        if (refusal != null) {
            message.replyEmbeds(new EmbedBuilder().setColor(DiscordEmbeds.CLOSED).setDescription("Nicht im Spiel angekommen: " + refusal).build())
                    .queue(m -> m.delete().queueAfter(NOTICE_SECONDS, TimeUnit.SECONDS, null, e -> { }),
                            e -> LOG.debug("Hinweis nicht gesendet: {}", e.getMessage()));
        }
    }

    private String take(long alliance, Message message, boolean live) {
        String files = message.getAttachments().stream().map(a -> "📎 Anhang auf Discord: " + a.getFileName()).collect(Collectors.joining("\n"));
        String text = (message.getContentDisplay().strip() + "\n" + files).strip();
        return text.isEmpty() ? null : write(message.getAuthor().getIdLong(), alliance, text, message.getIdLong(), live);
    }

    private void read(long alliance, long message) {
        db.sql("UPDATE discord_alliances SET last_read = greatest(last_read, :message) WHERE alliance_id = :id").param("message", message)
                .param("id", alliance).update();
    }

    /**
     * @param live gerade geschrieben, dann gilt dieselbe Grenze wie im Spiel
     * @return Grund, warum es nicht ging, sonst {@code null}
     */
    private String write(long discordId, long alliance, String text, Long message, boolean live) {
        Optional<DiscordLinks.Link> link = links.ofMember(discordId);
        if (link.isEmpty()) {
            return "Verknüpfe zuerst dein Spielkonto.";
        }
        if (alliances.banned(link.get().userId())) {
            return "Dein Spielkonto ist gesperrt.";
        }
        if (text.length() > MAX) {
            return "Eine Nachricht darf höchstens " + MAX + " Zeichen haben.";
        }
        try {
            if (live) {
                limiter.check("chat:" + link.get().userId(), 20, Duration.ofMinutes(1));
            }
            chat.fromDiscord(link.get().userId(), alliance, text, message);
            return null;
        } catch (ApiException e) {
            return e.getMessage();
        }
    }

    /** Auch ohne die Freigabe für Nachrichtentexte kann jeder schreiben. */
    Modal form() {
        return Modal.create("ally:text", "In den Verbundschat schreiben").addComponents(Label.of("Nachricht", "Sie erscheint hier und im Spiel.",
                TextInput.create("text", TextInputStyle.PARAGRAPH).setRequiredRange(1, MAX).build())).build();
    }

    String submit(long discordId, long channelId, String text) {
        Long alliance = alliance(channelId).orElse(null);
        String refusal = alliance == null ? "Dieser Kanal gehört zu keinem Verbund mehr." : write(discordId, alliance, text.strip(), null, true);
        return refusal == null ? "Gesendet." : refusal;
    }

    /** Auf Discord gelöscht, dann auch im Spiel. */
    void deleted(long message) {
        chat.deletedOnDiscord(message);
    }

    /** Ab jetzt kann etwas fehlen. */
    void lost() {
        breaks.incrementAndGet();
        current.clear();
    }

    /** Holt nach, was ohne Verbindung geschrieben wurde. Was nicht klappt, kommt beim nächsten Mal dran. */
    void missed(Guild guild) {
        int before = breaks.get();
        for (Room room : db.sql("SELECT d.alliance_id, p.discord_id, d.last_read FROM discord_alliances d JOIN discord_alliance_parts p "
                + "ON p.alliance_id = d.alliance_id AND p.key = 'chat' WHERE d.guild_id = :guild").param("guild", guild.getIdLong())
                .query((rs, i) -> new Room(rs.getLong(1), rs.getLong(2), rs.getLong(3))).list()) {
            TextChannel channel = guild.getTextChannelById(room.channel);
            if (channel == null || current.contains(room.alliance)) {
                continue;
            }
            try {
                missed(channel, room);
                current.add(room.alliance);
                if (breaks.get() != before) {
                    current.clear();
                    return;
                }
            } catch (RuntimeException e) {
                LOG.warn("Verbundschat {} nicht nachgeholt: {}", room.alliance, e.getMessage());
            }
        }
    }

    private void missed(TextChannel channel, Room room) {
        long after = Math.max(room.read, channel.getIdLong());
        Set<Long> told = new HashSet<>();
        List<Message> page;
        do {
            page = channel.getHistoryAfter(after, HISTORY).complete().getRetrievedHistory().stream()
                    .sorted(Comparator.comparingLong(Message::getIdLong)).toList();
            page.stream().filter(m -> DiscordBot.person(m) && !handled.contains(m.getIdLong())).forEach(m -> {
                String refusal = take(room.alliance, m, false);
                // Ein Hinweis je Person genügt, auch wenn viel aufgelaufen ist.
                if (refusal != null && told.add(m.getAuthor().getIdLong())) {
                    answer(m, refusal);
                }
            });
            if (!page.isEmpty()) {
                after = page.get(page.size() - 1).getIdLong();
                read(room.alliance, after);
            }
        } while (page.size() == HISTORY);
    }
}
