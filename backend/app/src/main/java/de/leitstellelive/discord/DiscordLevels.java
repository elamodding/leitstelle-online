package de.leitstellelive.discord;

import de.leitstellelive.discord.DiscordLife.Levels;
import de.leitstellelive.economy.EconomyService;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.GuildVoiceState;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.entities.channel.concrete.VoiceChannel;
import net.dv8tion.jda.api.utils.MarkdownSanitizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Punkte und Stufen fürs Mitmachen auf Discord, auch ohne Spielkonto. */
@Component
class DiscordLevels {

    private static final Logger LOG = LoggerFactory.getLogger(DiscordLevels.class);
    /** Stufe n beginnt bei 50 · n · (n + 1) Punkten. */
    private static final int STEP = 50;

    private record Row(long id, String name, long xp, int level, long messages, long minutes) {
    }

    private record Step(int before, int after) {
    }

    private final JdbcClient db;
    private final DiscordSettings settings;
    private final DiscordBase base;
    private final EconomyService economy;
    private final TransactionTemplate tx;

    DiscordLevels(JdbcClient db, DiscordSettings settings, DiscordBase base, EconomyService economy, TransactionTemplate tx) {
        this.db = db;
        this.settings = settings;
        this.base = base;
        this.economy = economy;
        this.tx = tx;
    }

    static int level(long xp) {
        return (int) ((Math.sqrt(1 + 4.0 * xp / STEP) - 1) / 2 + 1e-9);
    }

    static long points(int level) {
        return (long) STEP * level * (level + 1);
    }

    void message(Message message) {
        Levels rules = settings.options().life().levels();
        if (!rules.on()) {
            return;
        }
        // Zu schnelle Nachrichten zählen nicht, sonst lohnte sich Spam.
        boolean counts = db.sql("INSERT INTO discord_members (discord_id, name, messages, last_at) VALUES (:id, :name, 1, now()) "
                        + "ON CONFLICT (discord_id) DO UPDATE SET messages = discord_members.messages + 1, name = excluded.name, last_at = now() "
                        + "WHERE discord_members.last_at IS NULL OR discord_members.last_at <= now() - make_interval(secs => :pause)")
                .param("id", message.getAuthor().getIdLong()).param("name", message.getAuthor().getEffectiveName())
                .param("pause", rules.pause()).update() > 0;
        if (counts) {
            award(message.getGuild(), message.getAuthor().getIdLong(), message.getAuthor().getEffectiveName(), rules.message());
        }
    }

    /** Jede Minute: Wer mit anderen spricht, sammelt Punkte. Allein, stumm oder abwesend zählt nicht. */
    void voices(Guild guild) {
        Levels rules = settings.options().life().levels();
        if (!rules.on() || rules.voice() == 0) {
            return;
        }
        // Wie bei Nachrichten zählt nicht, was das Team unter sich spricht. Die Räume der Verbünde zählen, obwohl sie nicht jeder sieht.
        Set<Long> own = new HashSet<>(settings.objects(guild.getIdLong(), DiscordStaffRoom.VOICE).values());
        own.addAll(settings.objects(guild.getIdLong(), "free:").values());
        for (VoiceChannel channel : guild.getVoiceChannels()) {
            if (own.contains(channel.getIdLong()) && !guild.getPublicRole().hasPermission(channel, Permission.VIEW_CHANNEL)) {
                continue;
            }
            if (channel.equals(guild.getAfkChannel()) || channel.getMembers().size() < 2) {
                continue;
            }
            List<Member> talking = channel.getMembers().stream().filter(m -> !m.getUser().isBot()).filter(DiscordLevels::awake).toList();
            if (talking.size() < 2) {
                continue;
            }
            for (Member m : talking) {
                award(guild, m.getIdLong(), m.getUser().getEffectiveName(), rules.voice());
                db.sql("UPDATE discord_members SET voice_minutes = voice_minutes + 1 WHERE discord_id = :id").param("id", m.getIdLong()).update();
            }
        }
    }

    private static boolean awake(Member member) {
        GuildVoiceState state = member.getVoiceState();
        return state != null && !state.isMuted() && !state.isDeafened();
    }

    /** Bucht Punkte und meldet neue Stufen. */
    void award(Guild guild, long id, String name, int points) {
        if (points <= 0 || !settings.options().life().levels().on()) {
            return;
        }
        Step step = tx.execute(s -> {
            Row row = db.sql("INSERT INTO discord_members (discord_id, name, xp, week_xp) VALUES (:id, :name, :points, :points) "
                            + "ON CONFLICT (discord_id) DO UPDATE SET xp = discord_members.xp + :points, week_xp = discord_members.week_xp + :points, "
                            + "name = excluded.name RETURNING *").param("id", id).param("name", name).param("points", points).query(DiscordLevels::row).single();
            int level = level(row.xp);
            if (level <= row.level) {
                return null;
            }
            db.sql("UPDATE discord_members SET level = :level WHERE discord_id = :id").param("level", level).param("id", id).update();
            pay(id, (long) settings.options().life().levels().credits() * (level - row.level), "Discord: Stufe " + level);
            return new Step(row.level, level);
        });
        if (step != null) {
            base.touch(id);
            announce(guild, id, step);
        }
    }

    /** Schreibt einem verknüpften Konto Credits gut. Braucht eine laufende Transaktion. */
    boolean pay(long discordId, long credits, String reason) {
        Optional<Long> user = db.sql("SELECT user_id FROM discord_links WHERE discord_id = :id").param("id", discordId).query(Long.class).optional();
        if (credits <= 0 || user.isEmpty()) {
            return false;
        }
        economy.book(user.get(), credits, reason, "discord", null);
        return true;
    }

    private void announce(Guild guild, long id, Step step) {
        Levels rules = settings.options().life().levels();
        if (!rules.announce()) {
            return;
        }
        String roles = rules.rewards().stream().filter(r -> r.level() > step.before && r.level() <= step.after).map(r -> r.look().name())
                .reduce((a, b) -> b).map(r -> "\nNeue Rolle: **" + r + "**").orElse("");
        settings.channel(guild, DiscordSetup.HALL).ifPresent(channel -> channel.sendMessage("<@" + id + ">")
                .setAllowedMentions(Set.of(Message.MentionType.USER))
                .addEmbeds(new EmbedBuilder().setColor(settings.options().rgb()).setDescription("⬆️ <@" + id + "> ist jetzt **Stufe " + step.after + "**!" + roles).build())
                .queue(null, e -> LOG.warn("Aufstieg nicht gemeldet: {}", e.getMessage())));
    }

    void card(EmbedBuilder embed, User user) {
        Row row = db.sql("SELECT * FROM discord_members WHERE discord_id = :id").param("id", user.getIdLong()).query(DiscordLevels::row).optional()
                .orElse(new Row(user.getIdLong(), user.getEffectiveName(), 0, 0, 0, 0));
        long place = db.sql("SELECT count(*) + 1 FROM discord_members WHERE xp > :xp").param("xp", row.xp).query(Long.class).single();
        int level = level(row.xp);
        long from = points(level);
        long to = points(level + 1);
        int full = (int) ((row.xp - from) * 12 / (to - from));
        embed.setTitle("🏅 " + MarkdownSanitizer.escape(user.getEffectiveName())).setThumbnail(user.getEffectiveAvatarUrl())
                .setDescription("**Stufe " + level + "** · Platz " + place + "\n`" + "█".repeat(full) + "░".repeat(12 - full) + "`\nNoch "
                        + (to - row.xp) + " Punkte bis Stufe " + (level + 1))
                .addField("⭐ Punkte", String.valueOf(row.xp), true).addField("💬 Gezählte Nachrichten", String.valueOf(row.messages), true)
                .addField("🎙️ Im Gespräch", row.minutes / 60 + " h " + row.minutes % 60 + " min", true);
    }

    /** @param week nur die laufende Woche */
    String top(boolean week, int count) {
        String column = week ? "week_xp" : "xp";
        List<Row> rows = db.sql("SELECT * FROM discord_members WHERE " + column + " > 0 ORDER BY " + column + " DESC, discord_id LIMIT :count")
                .param("count", count).query((rs, i) -> new Row(rs.getLong("discord_id"), rs.getString("name"), rs.getLong(column), rs.getInt("level"), 0, 0)).list();
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            text.append(i == 0 ? "🥇" : i == 1 ? "🥈" : i == 2 ? "🥉" : "**" + (i + 1) + ".**").append(' ').append(MarkdownSanitizer.escape(r.name))
                    .append(" · ").append(r.xp).append(" Punkte · Stufe ").append(r.level).append('\n');
        }
        return text.toString();
    }

    /** Beides in einem Schritt, damit keine Woche doppelt oder gar nicht zählt. */
    void newWeek(String week) {
        db.sql("""
                WITH post AS (INSERT INTO discord_posts (kind, ref) VALUES ('week', :week) ON CONFLICT DO NOTHING RETURNING ref)
                UPDATE discord_members SET week_xp = 0 WHERE week_xp > 0 AND EXISTS (SELECT 1 FROM post)""").param("week", week).update();
    }

    private static Row row(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new Row(rs.getLong("discord_id"), rs.getString("name"), rs.getLong("xp"), rs.getInt("level"), rs.getLong("messages"), rs.getLong("voice_minutes"));
    }
}
