package de.leitstellelive.discord;

import de.leitstellelive.core.Sql;
import de.leitstellelive.discord.DiscordSettings.Options;
import de.leitstellelive.discord.DiscordSettings.Topic;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPOutputStream;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.PermissionOverride;
import net.dv8tion.jda.api.entities.SelfUser;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.concrete.Category;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.emoji.Emoji;
import net.dv8tion.jda.api.modals.Modal;
import net.dv8tion.jda.api.requests.restaction.ChannelAction;
import net.dv8tion.jda.api.utils.FileUpload;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Tickets auf Discord: je Ticket ein Kanal, den nur das Mitglied und das Team sehen. */
@Component
public class DiscordTickets {

    /** @param channelId als Text, weil JavaScript so große Zahlen nicht genau darstellt */
    public record Ticket(long id, String guildId, String channelId, String user, String topic, String subject, String claimedBy,
                         Instant createdAt) {
    }

    private record Row(long id, long userId, String user, String topic, String subject, boolean closed) {
    }

    private static final Logger LOG = LoggerFactory.getLogger(DiscordTickets.class);
    private static final DateTimeFormatter STAMP =
            DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").withZone(ZoneId.of("Europe/Berlin"));
    private static final int MAX_MESSAGES = 5000;
    /** Keine Threads, denn sie verschwänden mit dem Kanal, ohne im Verlauf zu stehen. */
    static final Set<Permission> HIDDEN = EnumSet.of(Permission.VIEW_CHANNEL, Permission.CREATE_PUBLIC_THREADS,
            Permission.CREATE_PRIVATE_THREADS, Permission.MESSAGE_SEND_IN_THREADS);

    /** Feld in der ersten Nachricht eines Tickets. Daran erkennt die KI die Beschreibung aus dem Formular. */
    static final String NUMBER = "Ticket";

    /** Offenes Ticket, das noch niemand vom Team übernommen hat. */
    record Unclaimed(long userId, String topic, String subject, int answers) {
    }

    /** Letzter Versuch, einen Kanal umzubenennen. */
    private record Renamed(Instant at) {
    }

    private static final Duration RENAME_PAUSE = Duration.ofMinutes(5);

    private final JdbcClient db;
    private final DiscordSettings settings;
    /** Kanäle, die gerade geschlossen werden. */
    private final Set<Long> closing = ConcurrentHashMap.newKeySet();
    private final Map<Long, Renamed> renamed = new ConcurrentHashMap<>();

    DiscordTickets(JdbcClient db, DiscordSettings settings) {
        this.db = db;
        this.settings = settings;
    }

    public List<Ticket> open() {
        return db.sql("SELECT * FROM discord_tickets WHERE closed_at IS NULL AND channel_id IS NOT NULL ORDER BY id LIMIT 200")
                .query((rs, i) -> new Ticket(rs.getLong("id"), rs.getString("guild_id"), rs.getString("channel_id"),
                        rs.getString("user_name"), rs.getString("topic"), rs.getString("subject"), rs.getString("claimed_by"),
                        Sql.instant(rs, "created_at"))).list();
    }

    boolean isStaff(Member member) {
        if (member == null) {
            return false;
        }
        long guild = member.getGuild().getIdLong();
        return member.hasPermission(Permission.MANAGE_CHANNEL) || DiscordSetup.STAFF.stream()
                .map(key -> settings.object(guild, key)).filter(OptionalLong::isPresent)
                .anyMatch(id -> member.getUnsortedRoles().stream().anyMatch(r -> r.getIdLong() == id.getAsLong()));
    }

    /** Fragen zu einem neuen Ticket. */
    Modal form(Topic topic) {
        return Modal.create("ticket:new:" + DiscordLayout.plain(topic.label()), topic.label()).addComponents(
                Label.of("Betreff", TextInput.create("subject", TextInputStyle.SHORT).setRequiredRange(3, 100).build()),
                Label.of("Beschreibung", topic.hint().isBlank() ? null : topic.hint(),
                        TextInput.create("text", TextInputStyle.PARAGRAPH).setRequiredRange(5, 2000).build())).build();
    }

    Modal closing() {
        return Modal.create("ticket:closing", "Ticket schließen").addComponents(Label.of("Abschließende Nachricht",
                "Freiwillig. Sie geht auch als Direktnachricht an das Mitglied.",
                TextInput.create("reason", TextInputStyle.PARAGRAPH).setRequired(false).setMaxLength(1000).build())).build();
    }

    /** @return Antwort für das Mitglied, wenn es kein weiteres Ticket öffnen darf */
    Optional<String> refusal(Guild guild, User user, Options options) {
        if (!options.tickets() || settings.object(guild.getIdLong(), DiscordSetup.TICKETS).isEmpty()) {
            return Optional.of("Tickets sind zurzeit abgeschaltet.");
        }
        return openOf(guild, user) >= options.maxOpen()
                ? Optional.of("Du hast schon " + options.maxOpen() + " offene Tickets. Schreib bitte dort weiter.") : Optional.empty();
    }

    /** Auch die aus dem Spiel, denn Tickets mit verknüpftem Konto stehen dort. */
    private long openOf(Guild guild, User user) {
        return db.sql("SELECT (SELECT count(*) FROM discord_tickets WHERE guild_id = :guild AND user_id = :user AND closed_at IS NULL) "
                        + "+ (SELECT count(*) FROM tickets t JOIN discord_links l ON l.user_id = t.user_id WHERE l.discord_id = :user AND t.state <> 'DONE')")
                .param("guild", guild.getIdLong()).param("user", user.getIdLong()).query(Long.class).single();
    }

    /** Die Zählung und der Eintrag gehören zusammen, sonst öffnen schnelle Klicks zu viele. */
    private synchronized Optional<Long> reserve(Guild guild, User user, Options options, String topic, String subject) {
        if (openOf(guild, user) >= options.maxOpen()) {
            return Optional.empty();
        }
        return Optional.of(db.sql("INSERT INTO discord_tickets (guild_id, user_id, user_name, topic, subject) "
                        + "VALUES (:guild, :user, :name, :topic, :subject) RETURNING id")
                .param("guild", guild.getIdLong()).param("user", user.getIdLong()).param("name", user.getName())
                .param("topic", topic).param("subject", subject).query(Long.class).single());
    }

    /** @return Antwort für das Mitglied */
    String create(Guild guild, Member member, Options options, String topic, String subject, String text) {
        Optional<String> refusal = refusal(guild, member.getUser(), options);
        if (refusal.isPresent()) {
            return refusal.get();
        }
        Category category = guild.getCategoryById(settings.object(guild.getIdLong(), DiscordSetup.TICKETS).orElseThrow());
        if (category == null || category.getChannels().size() >= 50) {
            return "Gerade ist kein Platz für neue Tickets. Bitte versuch es später noch einmal.";
        }
        Optional<Long> reserved = reserve(guild, member.getUser(), options, topic, subject);
        if (reserved.isEmpty()) {
            return "Du hast schon genug offene Tickets.";
        }
        long id = reserved.get();
        TextChannel channel;
        try {
            // Ausdrücklich gesperrt, auch wenn jemand die Rechte des Bereichs geändert hat.
            ChannelAction<TextChannel> action = guild.createTextChannel("🎫┃" + name(id), category).setTopic(topic + ": " + subject)
                    .addPermissionOverride(guild.getPublicRole(), Set.of(), HIDDEN)
                    .addPermissionOverride(member, DiscordSetup.TALK, Set.of())
                    .addPermissionOverride(guild.getSelfMember(), DiscordSetup.TALK, Set.of());
            allowStaff(action, guild);
            channel = action.complete();
        } catch (RuntimeException e) {
            db.sql("DELETE FROM discord_tickets WHERE id = :id").param("id", id).update();
            throw e;
        }
        db.sql("UPDATE discord_tickets SET channel_id = :channel WHERE id = :id").param("channel", channel.getIdLong())
                .param("id", id).update();
        SelfUser bot = guild.getJDA().getSelfUser();
        // Eine Erwähnung benachrichtigt nur außerhalb der Embeds.
        channel.sendMessage(member.getAsMention())
                .setAllowedMentions(Set.of(Message.MentionType.USER))
                .addEmbeds(DiscordEmbeds.text(bot, options.rgb(), options.ticketReply()).build(),
                        new EmbedBuilder().setColor(options.rgb()).setTitle(cut(subject, 250)).setDescription(text)
                                .setAuthor(member.getEffectiveName(), null, member.getEffectiveAvatarUrl())
                                .addField("Thema", topic, true).addField(NUMBER, String.format("#%04d", id), true)
                                .setTimestamp(Instant.now()).build())
                .addComponents(ActionRow.of(Button.success("ticket:claim", "Übernehmen").withEmoji(Emoji.fromUnicode("🙋")),
                        Button.danger("ticket:close", "Schließen").withEmoji(Emoji.fromUnicode("🔒")))).complete();
        report(member, channel, topic, subject);
        return "Dein Ticket ist offen: " + channel.getAsMention();
    }

    /** Meldet dem Team ein neues Ticket. */
    void report(Member member, TextChannel channel, String topic, String subject) {
        log(channel.getGuild()).ifPresent(log -> log.sendMessageEmbeds(DiscordEmbeds.of(channel.getJDA().getSelfUser(), settings.options().rgb())
                .setTitle(cut("🎫 Neues Ticket: " + subject, 250)).addField("Thema", topic, true)
                .addField("Von", member.getAsMention(), true).addField("Kanal", channel.getAsMention(), true)
                .setTimestamp(Instant.now()).build()).setAllowedMentions(Set.of()).queue());
    }

    void allowStaff(ChannelAction<?> action, Guild guild) {
        allowStaff(action, guild, DiscordSetup.TALK);
    }

    void allowStaff(ChannelAction<?> action, Guild guild, Set<Permission> allowed) {
        for (String staff : DiscordSetup.STAFF) {
            OptionalLong role = settings.object(guild.getIdLong(), staff);
            if (role.isPresent() && guild.getRoleById(role.getAsLong()) != null) {
                action.addRolePermissionOverride(role.getAsLong(), allowed, Set.of());
            }
        }
    }

    private Optional<Row> at(long channelId) {
        return find(channelId).filter(t -> !t.closed);
    }

    /** Auch geschlossene Tickets, deren Kanal sich nicht löschen ließ. */
    private Optional<Row> find(long channelId) {
        return db.sql("SELECT * FROM discord_tickets WHERE channel_id = :id").param("id", channelId)
                .query(DiscordTickets::row).optional();
    }

    private static Row row(ResultSet rs, int i) throws SQLException {
        return new Row(rs.getLong("id"), rs.getLong("user_id"), rs.getString("user_name"), rs.getString("topic"),
                rs.getString("subject"), rs.getObject("closed_at") != null);
    }

    /** Auch Kanäle zu Tickets aus dem Spiel. */
    boolean isTicket(long channelId) {
        return find(channelId).isPresent() || db.sql("SELECT EXISTS (SELECT 1 FROM discord_game_tickets WHERE channel_id = :id)")
                .param("id", channelId).query(Boolean.class).single();
    }

    boolean mayClose(Member member, long channelId) {
        return find(channelId).filter(t -> t.userId == member.getIdLong() || isStaff(member)).isPresent();
    }

    String claim(Member member, TextChannel channel) {
        if (!isStaff(member)) {
            return "Das kann nur das Team.";
        }
        if (db.sql("UPDATE discord_tickets SET claimed_by = :name WHERE channel_id = :id AND closed_at IS NULL")
                .param("name", member.getEffectiveName()).param("id", channel.getIdLong()).update() == 0) {
            return "Hier ist kein offenes Ticket.";
        }
        names(channel.getGuild());
        channel.sendMessageEmbeds(new EmbedBuilder().setColor(DiscordEmbeds.GOOD)
                .setDescription("🙋 " + member.getAsMention() + " kümmert sich um dieses Ticket.").build()).setAllowedMentions(Set.of()).queue();
        return "Du hast das Ticket übernommen.";
    }

    /** Nimmt weitere Mitglieder in ein Ticket auf oder entfernt sie. */
    String share(Member staff, TextChannel channel, Member other, boolean add) {
        Optional<Row> ticket = at(channel.getIdLong());
        if (!isStaff(staff)) {
            return "Das kann nur das Team.";
        }
        if (ticket.isEmpty() || other == null) {
            return ticket.isEmpty() ? "Hier ist kein offenes Ticket." : "Dieses Mitglied ist nicht auf dem Server.";
        }
        if (add) {
            channel.upsertPermissionOverride(other).setAllowed(DiscordSetup.TALK).complete();
            return other.getAsMention() + " kann das Ticket jetzt lesen und mitschreiben.";
        }
        if (other.getIdLong() == ticket.get().userId || other.equals(channel.getGuild().getSelfMember())) {
            return "Dieses Mitglied gehört fest zum Ticket.";
        }
        var override = channel.getPermissionOverride(other);
        if (override != null) {
            override.delete().complete();
        }
        return other.getAsMention() + " ist nicht mehr im Ticket.";
    }

    Optional<Unclaimed> unclaimed(long channelId) {
        return db.sql("SELECT user_id, topic, subject, ai_answers FROM discord_tickets WHERE channel_id = :id AND closed_at IS NULL AND claimed_by IS NULL AND NOT ai_off")
                .param("id", channelId).query((rs, i) -> new Unclaimed(rs.getLong("user_id"), rs.getString("topic"), rs.getString("subject"), rs.getInt("ai_answers")))
                .optional();
    }

    /** Kanal des gerade eröffneten Tickets. */
    Optional<Long> fresh(long guild, long member) {
        return db.sql("SELECT channel_id FROM discord_tickets WHERE guild_id = :guild AND user_id = :member AND closed_at IS NULL AND channel_id IS NOT NULL "
                        + "AND ai_answers = 0 AND created_at > now() - interval '5 minutes' ORDER BY id DESC LIMIT 1")
                .param("guild", guild).param("member", member).query(Long.class).optional();
    }

    /** Ab jetzt antwortet nur noch das Team. */
    void silence(long channelId) {
        db.sql("UPDATE discord_tickets SET ai_off = true WHERE channel_id = :id").param("id", channelId).update();
    }

    /** @return {@code false}, wenn das Team inzwischen übernommen hat */
    boolean answered(long channelId, boolean last) {
        return db.sql("UPDATE discord_tickets SET ai_answers = ai_answers + 1, ai_off = :last WHERE channel_id = :id AND closed_at IS NULL AND claimed_by IS NULL AND NOT ai_off")
                .param("last", last).param("id", channelId).update() > 0;
    }

    /** Speichert den Verlauf im Protokoll und löscht danach den Kanal. Ohne Protokoll bleibt das Ticket offen. */
    String close(Member member, TextChannel channel, String reason, boolean contentAllowed) throws Exception {
        if (!closing.add(channel.getIdLong())) {
            return "Das Ticket wird schon geschlossen.";
        }
        try {
            return finish(member, channel, reason, contentAllowed);
        } finally {
            closing.remove(channel.getIdLong());
        }
    }

    private String finish(Member member, TextChannel channel, String reason, boolean contentAllowed) throws Exception {
        Optional<Row> found = find(channel.getIdLong());
        if (found.isEmpty() || !mayClose(member, channel.getIdLong())) {
            return "Das können nur das Team und wer das Ticket eröffnet hat.";
        }
        Row ticket = found.get();
        if (ticket.closed) {
            // Der Verlauf ist gespeichert, nur das Löschen schlug beim letzten Mal fehl.
            channel.delete().complete();
            return null;
        }
        Optional<TextChannel> log = log(channel.getGuild());
        if (log.isEmpty()) {
            return "Der Kanal für das Protokoll fehlt. Das Team muss den Server im Admin-Bereich neu einrichten.";
        }
        mute(channel, true);
        try {
            save(member, channel, ticket, log.get(), reason, contentAllowed);
        } catch (Exception e) {
            mute(channel, false);
            throw e;
        }
        channel.delete().reason("Ticket geschlossen").complete();
        if (member.getIdLong() != ticket.userId) {
            notifyOwner(channel, ticket, reason);
        }
        return null;
    }

    /** Was während des Speicherns noch geschrieben würde, fehlte im Verlauf. */
    private static void mute(TextChannel channel, boolean mute) {
        for (PermissionOverride override : channel.getPermissionOverrides()) {
            if (override.getIdLong() == channel.getGuild().getSelfMember().getIdLong()
                    || override.getIdLong() == channel.getGuild().getPublicRole().getIdLong()) {
                continue;
            }
            var change = override.getManager();
            (mute ? change.deny(Permission.MESSAGE_SEND) : change.grant(Permission.MESSAGE_SEND)).complete();
        }
    }

    private void save(Member member, TextChannel channel, Row ticket, TextChannel log, String reason, boolean contentAllowed)
            throws Exception {
        List<Message> messages = new ArrayList<>(channel.getIterableHistory().takeAsync(MAX_MESSAGES).get());
        Collections.reverse(messages);
        EmbedBuilder summary = DiscordEmbeds.of(channel.getJDA().getSelfUser(), DiscordEmbeds.CLOSED)
                .setTitle(cut("🔒 Ticket " + ticket.id + " geschlossen: " + ticket.subject, 250)).setTimestamp(Instant.now())
                .addField("Thema", ticket.topic, true).addField("Von", "<@" + ticket.userId + "> (" + ticket.user + ")", true)
                .addField("Geschlossen von", member.getAsMention(), true);
        if (!reason.isBlank()) {
            summary.setDescription(reason);
        }
        byte[] text = transcript(ticket, messages, contentAllowed).getBytes(StandardCharsets.UTF_8);
        boolean large = text.length > channel.getGuild().getMaxFileSize() / 2;
        log.sendMessageEmbeds(summary.build()).setAllowedMentions(Set.of()).addFiles(FileUpload.fromData(
                large ? gzip(text) : text, name(ticket.id) + (large ? ".txt.gz" : ".txt"))).complete();
        db.sql("UPDATE discord_tickets SET closed_at = now(), closed_by = :by WHERE id = :id")
                .param("by", member.getEffectiveName()).param("id", ticket.id).update();
    }

    private static byte[] gzip(byte[] data) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream zip = new GZIPOutputStream(out)) {
            zip.write(data);
        }
        return out.toByteArray();
    }

    /** Wer Direktnachrichten abgeschaltet hat, bekommt keine. */
    private static void notifyOwner(TextChannel channel, Row ticket, String reason) {
        farewell(channel, ticket.userId, ticket.subject, reason);
    }

    static void farewell(TextChannel channel, long user, String subject, String reason) {
        try {
            String text = "Dein Ticket „" + subject + "“ auf " + channel.getGuild().getName() + " ist geschlossen.";
            channel.getJDA().openPrivateChannelById(user).complete()
                    .sendMessageEmbeds(DiscordEmbeds.of(channel.getJDA().getSelfUser(), DiscordEmbeds.CLOSED)
                            .setTitle("🔒 Ticket geschlossen").setDescription(reason.isBlank() ? text : text + "\n\n" + reason)
                            .build()).setAllowedMentions(Set.of()).complete();
        } catch (RuntimeException e) {
            LOG.debug("Keine Direktnachricht möglich");
        }
    }

    static String transcript(Row ticket, List<Message> messages, boolean contentAllowed) {
        StringBuilder text = new StringBuilder("Ticket " + ticket.id + ", " + ticket.topic + ": " + ticket.subject + "\nVon "
                + ticket.user + "\n");
        if (!contentAllowed) {
            text.append("Hinweis: Dem Bot fehlt der „Message Content Intent“, deshalb fehlen Texte der Mitglieder.\n");
        }
        if (messages.size() == MAX_MESSAGES) {
            text.append("Hinweis: Nur die letzten ").append(MAX_MESSAGES).append(" Nachrichten.\n");
        }
        for (Message m : messages) {
            text.append("\n[").append(STAMP.format(m.getTimeCreated())).append("] ").append(m.getAuthor().getName()).append(": ")
                    .append(m.getContentDisplay());
            m.getEmbeds().stream().filter(e -> e.getDescription() != null)
                    .forEach(e -> text.append("\n    ").append(e.getDescription().replace("\n", "\n    ")));
            m.getAttachments().forEach(a -> text.append("\n    Anhang: ").append(a.getFileName()));
        }
        return text.append('\n').toString();
    }

    void channelDeleted(long channelId) {
        db.sql("UPDATE discord_tickets SET closed_at = now(), closed_by = 'Kanal gelöscht' WHERE channel_id = :id "
                + "AND closed_at IS NULL").param("id", channelId).update();
    }

    /** Gleicht nach einem Neustart ab, welche Kanäle es noch gibt. */
    void reconcile(Guild guild) {
        open().stream().filter(t -> t.guildId.equals(guild.getId()) && guild.getTextChannelById(t.channelId) == null)
                .forEach(t -> channelDeleted(Long.parseLong(t.channelId)));
        db.sql("SELECT channel_id FROM discord_tickets WHERE guild_id = :guild AND closed_at IS NOT NULL "
                        + "AND channel_id IS NOT NULL").param("guild", guild.getIdLong()).query(Long.class).list().stream()
                .map(guild::getTextChannelById).filter(Objects::nonNull)
                .forEach(c -> c.delete().queue(null, e -> LOG.warn("Ticketkanal nicht gelöscht: {}", e.getMessage())));
    }

    /** Vergisst abgebrochene und alte Tickets. */
    void cleanup() {
        db.sql("DELETE FROM discord_tickets WHERE channel_id IS NULL AND created_at < now() - interval '10 minutes' "
                + "OR closed_at < now() - interval '90 days'").update();
    }

    private Optional<TextChannel> log(Guild guild) {
        OptionalLong id = settings.object(guild.getIdLong(), DiscordSetup.LOG);
        return id.isPresent() ? Optional.ofNullable(guild.getTextChannelById(id.getAsLong())) : Optional.empty();
    }

    /** Kanalname, nach dem Übernehmen mit dem Namen des Zuständigen davor. */
    private static String label(String icon, String kind, long id, String admin) {
        String name = admin == null ? "" : admin.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]+", "-").replaceAll("^-|-$", "");
        return icon + "┃" + (name.isEmpty() ? "" : name.substring(0, name.offsetByCodePoints(0, Math.min(30, name.codePointCount(0, name.length())))) + "-") + kind + String.format("-%04d", id);
    }

    /**
     * Bringt die Namen aller Ticketkanäle auf den Stand: Ist ein Ticket übernommen, steht der Name des Zuständigen vorn.
     * Discord erlaubt je Kanal nur zwei Umbenennungen in zehn Minuten, deshalb wartet eine weitere bis zu einem späteren Abgleich.
     */
    void names(Guild guild) {
        db.sql("""
                SELECT channel_id, '🎫' AS icon, 'ticket' AS kind, id, claimed_by AS admin FROM discord_tickets WHERE guild_id = :guild AND closed_at IS NULL AND channel_id IS NOT NULL
                UNION ALL
                SELECT g.channel_id, '🎮', 'spiel', t.id, CASE WHEN t.state = 'IN_PROGRESS' THEN coalesce(u.name, g.claimed_by) END FROM discord_game_tickets g JOIN tickets t ON t.id = g.ticket_id
                    LEFT JOIN users u ON u.id = t.assignee_id WHERE g.guild_id = :guild AND g.channel_id IS NOT NULL AND t.state <> 'DONE'""")
                .param("guild", guild.getIdLong()).query((rs, i) -> Map.entry(rs.getLong("channel_id"),
                        label(rs.getString("icon"), rs.getString("kind"), rs.getLong("id"), rs.getString("admin")))).list().forEach(e -> rename(guild.getTextChannelById(e.getKey()), e.getValue()));
    }

    private void rename(TextChannel channel, String wanted) {
        if (channel == null || channel.getName().equals(wanted)) {
            return;
        }
        Renamed last = renamed.get(channel.getIdLong());
        if (last != null && last.at.isAfter(Instant.now().minus(RENAME_PAUSE))) {
            return;
        }
        renamed.values().removeIf(r -> r.at.isBefore(Instant.now().minus(RENAME_PAUSE)));
        renamed.put(channel.getIdLong(), new Renamed(Instant.now()));
        channel.getManager().setName(wanted).timeout(30, TimeUnit.SECONDS).queue(null, e -> LOG.debug("Ticketkanal nicht umbenannt: {}", e.getMessage()));
    }

    private static String name(long id) {
        return String.format("ticket-%04d", id);
    }

    static String cut(String text, int max) {
        return text.length() <= max ? text : text.substring(0, max - 1) + "…";
    }
}
