package de.leitstellelive.discord;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Sql;
import de.leitstellelive.discord.DiscordGuard.Sent;
import de.leitstellelive.discord.DiscordGuard.Verdict;
import de.leitstellelive.discord.DiscordSettings.Guard;
import de.leitstellelive.moderation.TextFilter;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Greift bei Verstößen ein und führt Buch über Verwarnungen. Das Team und Ticketkanäle sind ausgenommen. */
@Component
public class DiscordModeration {

    public enum Kind { AUTO, WARN, MUTE, PURGE }

    public record Incident(long id, String userId, String user, Kind kind, String detail, String by, Instant createdAt) {
    }

    private record Words(List<String> list, Pattern pattern) {
    }

    private static final Logger LOG = LoggerFactory.getLogger(DiscordModeration.class);
    private static final Duration NOTICE = Duration.ofSeconds(10);
    private static final int MAX_PURGE = 200;
    /** Länger erlaubt Discord nicht. */
    private static final int MAX_MUTE_MINUTES = 40_320;

    private final JdbcClient db;
    private final DiscordSettings settings;
    private final DiscordTickets tickets;
    private final TextFilter filter;
    private final DiscordGuard guard = new DiscordGuard();
    private volatile Words words = new Words(List.of(), null);

    DiscordModeration(JdbcClient db, DiscordSettings settings, DiscordTickets tickets, TextFilter filter) {
        this.db = db;
        this.settings = settings;
        this.tickets = tickets;
        this.filter = filter;
    }

    public List<Incident> list(int limit) {
        return db.sql("SELECT * FROM discord_incidents ORDER BY id DESC LIMIT :limit").param("limit", limit)
                .query(DiscordModeration::incident).list();
    }

    private static Incident incident(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new Incident(rs.getLong("id"), rs.getString("user_id"), rs.getString("user_name"), Kind.valueOf(rs.getString("kind")),
                rs.getString("detail"), rs.getString("by_name"), Sql.instant(rs, "created_at"));
    }

    /** @return der entfernte Eintrag */
    public Incident remove(long id) {
        return db.sql("DELETE FROM discord_incidents WHERE id = :id RETURNING *").param("id", id).query(DiscordModeration::incident)
                .optional().orElseThrow(() -> ApiException.notFound("Diesen Eintrag gibt es nicht mehr."));
    }

    void cleanup() {
        db.sql("DELETE FROM discord_incidents WHERE created_at < now() - interval '180 days'").update();
    }

    private long record(Guild guild, User user, Kind kind, String detail, String by) {
        return db.sql("INSERT INTO discord_incidents (guild_id, user_id, user_name, kind, detail, by_name) VALUES (:guild, :user, :name, :kind, "
                        + ":detail, :by) RETURNING id").param("guild", guild.getIdLong()).param("user", user.getIdLong()).param("name", user.getName())
                .param("kind", kind.name()).param("detail", detail).param("by", by).query(Long.class).single();
    }

    private boolean badWord(Guard rules, String text) {
        if (!rules.words().equals(words.list)) {
            words = new Words(rules.words(), TextFilter.compile(rules.words()));
        }
        Pattern own = words.pattern;
        return own != null && own.matcher(text).find() || rules.gameWords() && filter.matches(text);
    }

    /** Taugt dieser Text für einen Kanalnamen? */
    boolean clean(String text) {
        return !badWord(settings.options().guard(), text) && !DiscordGuard.invites(text);
    }

    /**
     * Prüft eine neue oder geänderte Nachricht.
     *
     * @return ob sie stehen bleibt
     */
    boolean inspect(Message message, boolean edited) {
        Guard rules = settings.options().guard();
        Member member = message.getMember();
        if (!rules.on() || member == null || tickets.isStaff(member) || member.hasPermission(Permission.MESSAGE_MANAGE)
                || tickets.isTicket(message.getChannel().getIdLong())) {
            return true;
        }
        int mentions = message.getMentions().getUsers().size() + message.getMentions().getRoles().size();
        Sent sent = new Sent(message.getIdLong(), message.getChannel().getIdLong(), member.getIdLong(), message.getContentRaw(), mentions,
                message.getTimeCreated().toInstant());
        Optional<Verdict> verdict = guard.check(rules, sent, edited, text -> badWord(rules, text));
        verdict.ifPresent(v -> act(message, member, rules, v));
        return verdict.isEmpty();
    }

    /** Für Text aus einem Formular, den der Bot selbst im Kanal zeigt. */
    boolean decent(String text) {
        Guard rules = settings.options().guard();
        return !rules.on() || !badWord(rules, text);
    }

    private void act(Message message, Member member, Guard rules, Verdict verdict) {
        Guild guild = message.getGuild();
        Map<Long, List<String>> byChannel = verdict.messages().stream().collect(Collectors.groupingBy(Sent::channel,
                Collectors.mapping(s -> String.valueOf(s.id()), Collectors.toList())));
        byChannel.forEach((id, messages) -> {
            GuildMessageChannel channel = guild.getChannelById(GuildMessageChannel.class, id);
            if (channel != null && guild.getSelfMember().hasPermission(channel, Permission.MESSAGE_MANAGE)) {
                channel.purgeMessagesById(messages);
            }
        });
        Long pause = strike(guild, member, rules, verdict.reason());
        boolean mute = pause != null && mute(member, rules.timeoutMinutes(), "Automatische Moderation");
        if (pause != null && !mute) {
            db.sql("DELETE FROM discord_incidents WHERE id = :id").param("id", pause).update();
        }
        message.getChannel().sendMessage(member.getAsMention()).setAllowedMentions(Set.of(Message.MentionType.USER))
                .addEmbeds(new EmbedBuilder().setColor(settings.options().rgb()).setDescription("🛡️ **" + verdict.reason() + "**, die Nachricht ist weg."
                        + (mute ? " Du hast jetzt " + rules.timeoutMinutes() + " Minuten Pause." : "")).build())
                .queue(m -> m.delete().queueAfter(NOTICE.toSeconds(), TimeUnit.SECONDS, null, e -> { }),
                        e -> LOG.debug("Hinweis nicht gesendet: {}", e.getMessage()));
        log(guild, "🛡️ " + verdict.reason(), member.getUser(), "Automatisch", mute ? "Pause von " + rules.timeoutMinutes() + " Minuten" : null,
                message.getContentRaw());
    }

    /**
     * Zählt einen Verstoß. Mehrere Nachrichten kommen gleichzeitig an, deshalb trägt genau eine davon die Pause ein.
     *
     * @return Eintrag der Pause, die jetzt fällig ist, sonst {@code null}
     */
    private synchronized Long strike(Guild guild, Member member, Guard rules, String reason) {
        record(guild, member.getUser(), Kind.AUTO, reason, "Automatisch");
        long strikes = strikes(guild, member);
        return rules.strikes() > 0 && strikes >= rules.strikes() ? record(guild, member.getUser(), Kind.MUTE,
                "Pause von " + rules.timeoutMinutes() + " Minuten nach " + strikes + " Verstößen", "Automatisch") : null;
    }

    /** Verstöße seit der letzten Pause, höchstens einen Tag alt. */
    private long strikes(Guild guild, Member member) {
        return db.sql("SELECT count(*) FROM discord_incidents i WHERE guild_id = :guild AND user_id = :user AND kind = 'AUTO' "
                        + "AND created_at > now() - interval '24 hours' AND id > coalesce((SELECT max(id) FROM discord_incidents "
                        + "WHERE guild_id = :guild AND user_id = :user AND kind = 'MUTE'), 0)")
                .param("guild", guild.getIdLong()).param("user", member.getIdLong()).query(Long.class).single();
    }

    private static boolean mute(Member member, int minutes, String reason) {
        Member self = member.getGuild().getSelfMember();
        if (!self.hasPermission(Permission.MODERATE_MEMBERS) || !self.canInteract(member)) {
            return false;
        }
        try {
            member.timeoutFor(Duration.ofMinutes(minutes)).reason(DiscordTickets.cut(reason, 500)).complete();
            return true;
        } catch (RuntimeException e) {
            LOG.warn("Stummschalten nicht möglich: {}", e.getMessage());
            return false;
        }
    }

    private void log(Guild guild, String title, User user, String by, String extra, String text) {
        OptionalLong id = settings.object(guild.getIdLong(), DiscordSetup.MOD_LOG);
        TextChannel channel = id.isPresent() ? guild.getTextChannelById(id.getAsLong()) : null;
        if (channel == null) {
            return;
        }
        EmbedBuilder embed = DiscordEmbeds.of(guild.getJDA().getSelfUser(), settings.options().rgb()).setTitle(DiscordTickets.cut(title, 250))
                .addField("Von", by, true).setTimestamp(Instant.now());
        if (user != null) {
            embed.addField("Mitglied", user.getAsMention() + " (" + user.getName() + ")", true);
        }
        if (extra != null) {
            embed.addField("Folge", extra, true);
        }
        if (text != null && !text.isBlank()) {
            embed.setDescription(DiscordTickets.cut(text, 1000));
        }
        channel.sendMessageEmbeds(embed.build()).setAllowedMentions(Set.of()).queue(null,
                e -> LOG.warn("Protokoll der Moderation nicht geschrieben: {}", e.getMessage()));
    }

    private static Optional<String> refusal(Member staff, Member other, Permission needed) {
        if (!staff.hasPermission(needed)) {
            return Optional.of("Dafür fehlt dir das Recht „" + DiscordRights.label(needed) + "“.");
        }
        return other == null ? Optional.of("Dieses Mitglied ist nicht auf dem Server.")
                : staff.canInteract(other) ? Optional.empty() : Optional.of("Dieses Mitglied steht nicht unter dir.");
    }

    String warn(Member staff, Member other, String reason) {
        return refusal(staff, other, Permission.MODERATE_MEMBERS).orElseGet(() -> {
            record(staff.getGuild(), other.getUser(), Kind.WARN, reason, staff.getUser().getName());
            log(staff.getGuild(), "⚠️ Verwarnung", other.getUser(), staff.getAsMention(), null, reason);
            boolean told = tell(other.getUser(), "⚠️ Verwarnung", "Das Team von " + staff.getGuild().getName() + " hat dich verwarnt.\n\n" + reason);
            return other.getAsMention() + " ist verwarnt." + (told ? "" : " Eine Direktnachricht kam nicht an.");
        });
    }

    String mute(Member staff, Member other, int minutes, String reason) {
        return refusal(staff, other, Permission.MODERATE_MEMBERS).orElseGet(() -> {
            int length = Math.min(minutes, MAX_MUTE_MINUTES);
            if (!mute(other, length, reason)) {
                return "Der Bot darf dieses Mitglied nicht stummschalten.";
            }
            record(staff.getGuild(), other.getUser(), Kind.MUTE, length + " Minuten: " + reason, staff.getUser().getName());
            log(staff.getGuild(), "🔇 Stummgeschaltet", other.getUser(), staff.getAsMention(), length + " Minuten", reason);
            tell(other.getUser(), "🔇 Pause", "Du kannst auf " + staff.getGuild().getName() + " " + length + " Minuten nicht schreiben.\n\n" + reason);
            return other.getAsMention() + " hat " + length + " Minuten Pause.";
        });
    }

    String history(Member staff, User other) {
        if (!staff.hasPermission(Permission.MODERATE_MEMBERS)) {
            return refusal(staff, staff, Permission.MODERATE_MEMBERS).orElseThrow();
        }
        List<Incident> found = db.sql("SELECT * FROM discord_incidents WHERE guild_id = :guild AND user_id = :user ORDER BY id DESC LIMIT 15")
                .param("guild", staff.getGuild().getIdLong()).param("user", other.getIdLong()).query(DiscordModeration::incident).list();
        return found.isEmpty() ? "Zu " + other.getAsMention() + " gibt es keine Einträge." : "Einträge zu " + other.getAsMention() + ":\n"
                + found.stream().map(i -> "<t:" + i.createdAt.getEpochSecond() + ":d> " + (i.kind == Kind.WARN ? "⚠️" : i.kind == Kind.MUTE ? "🔇" : "🛡️")
                + " " + DiscordTickets.cut(i.detail, 180) + " (" + i.by + ")").collect(Collectors.joining("\n"));
    }

    String purge(Member staff, GuildMessageChannel channel, int count, User only) {
        if (!staff.hasPermission(channel, Permission.MESSAGE_MANAGE)) {
            return "Dafür fehlt dir das Recht „" + DiscordRights.label(Permission.MESSAGE_MANAGE) + "“.";
        }
        if (tickets.isTicket(channel.getIdLong())) {
            return "In Tickets bleibt der Verlauf vollständig.";
        }
        if (!staff.getGuild().getSelfMember().hasPermission(channel, Permission.MESSAGE_MANAGE)) {
            return "Der Bot darf hier keine Nachrichten löschen.";
        }
        List<Message> found;
        try {
            found = channel.getIterableHistory().takeAsync(only == null ? count : MAX_PURGE).get(30, TimeUnit.SECONDS).stream()
                    .filter(m -> only == null || m.getAuthor().getIdLong() == only.getIdLong()).limit(count).toList();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
            throw new IllegalStateException(e);
        }
        CompletableFuture.allOf(channel.purgeMessages(found).toArray(CompletableFuture[]::new)).join();
        User whose = only == null ? staff.getUser() : only;
        record(staff.getGuild(), whose, Kind.PURGE, found.size() + " Nachrichten in #" + channel.getName() + " gelöscht", staff.getUser().getName());
        log(staff.getGuild(), "🧹 " + found.size() + " Nachrichten gelöscht", only, staff.getAsMention(), "Kanal " + channel.getAsMention(), null);
        return found.size() == 1 ? "Eine Nachricht gelöscht." : found.size() + " Nachrichten gelöscht.";
    }

    /** Wer Direktnachrichten abgeschaltet hat, bekommt keine. */
    private boolean tell(User user, String title, String text) {
        try {
            user.openPrivateChannel().complete().sendMessageEmbeds(DiscordEmbeds.of(user.getJDA().getSelfUser(), settings.options().rgb())
                    .setTitle(title).setDescription(DiscordTickets.cut(text, 4000)).build()).setAllowedMentions(Set.of()).complete();
            return true;
        } catch (RuntimeException e) {
            LOG.debug("Keine Direktnachricht möglich");
            return false;
        }
    }
}
