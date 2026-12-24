package de.leitstellelive.discord;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Sql;
import de.leitstellelive.statistics.StatisticsService;
import de.leitstellelive.users.PlayerLevel;
import de.leitstellelive.users.RateLimiter;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalLong;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.modals.Modal;
import net.dv8tion.jda.api.requests.ErrorResponse;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Verknüpft Spielkonto und Discord-Konto. Den Code holt der Spieler im angemeldeten Spiel und gibt ihn auf Discord ein, so ist beides
 * bewiesen, ohne dass jemand ein Passwort nennt.
 */
@Component
public class DiscordLinks {

    /** @param level Spielerstufe, siehe {@link PlayerLevel} */
    public record Link(long userId, String player, String discordId, String discordName, String level, Instant linkedAt) {
    }

    public record Code(String code, Instant expiresAt) {
    }

    private record Due(long userId, long discordId, String level) {
    }

    /** Ohne Zeichen, die sich leicht verwechseln lassen. */
    private static final String LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final int LENGTH = 8;
    private static final Duration VALID = Duration.ofMinutes(10);
    private static final int BATCH = 20;
    private static final int RANKING_DAYS = 7;
    private static final String SELECT = "SELECT l.*, u.name AS player, " + PlayerLevel.SQL
            + " AS now_level FROM discord_links l JOIN users u ON u.id = l.user_id ";

    private final JdbcClient db;
    private final DiscordSettings settings;
    private final RateLimiter limiter;
    private final StatisticsService statistics;
    private final SecureRandom random = new SecureRandom();

    DiscordLinks(JdbcClient db, DiscordSettings settings, RateLimiter limiter, StatisticsService statistics) {
        this.db = db;
        this.settings = settings;
        this.limiter = limiter;
        this.statistics = statistics;
    }

    public List<Link> list(int limit) {
        return db.sql(SELECT + "ORDER BY l.linked_at DESC LIMIT :limit").param("limit", limit).query(DiscordLinks::link).list();
    }

    public long count() {
        return db.sql("SELECT count(*) FROM discord_links").query(Long.class).single();
    }

    public Optional<Link> ofUser(long userId) {
        return db.sql(SELECT + "WHERE l.user_id = :id").param("id", userId).query(DiscordLinks::link).optional();
    }

    Optional<Link> ofMember(long discordId) {
        return db.sql(SELECT + "WHERE l.discord_id = :id").param("id", discordId).query(DiscordLinks::link).optional();
    }

    private static Link link(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new Link(rs.getLong("user_id"), rs.getString("player"), rs.getString("discord_id"), rs.getString("discord_name"),
                rs.getString("now_level"), Sql.instant(rs, "linked_at"));
    }

    /** Neuer Code für das eigene Konto, ein früherer gilt nicht mehr. */
    public Code code(long userId) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < LENGTH; i++) {
            text.append(LETTERS.charAt(random.nextInt(LETTERS.length())));
        }
        Instant until = Sql.now().plus(VALID);
        db.sql("INSERT INTO discord_link_codes (user_id, code, expires_at) VALUES (:user, :code, :until) "
                        + "ON CONFLICT (user_id) DO UPDATE SET code = excluded.code, expires_at = excluded.expires_at")
                .param("user", userId).param("code", text.toString()).param("until", Sql.ts(until)).update();
        return new Code(text.toString(), until);
    }

    public boolean unlink(long userId) {
        return db.sql("DELETE FROM discord_links WHERE user_id = :id").param("id", userId).update() > 0;
    }

    void forgetCodes() {
        db.sql("DELETE FROM discord_link_codes WHERE expires_at < now()").update();
    }

    /** Beim nächsten Abgleich bekommen alle ihre Rollen neu, zum Beispiel nach dem Leeren des Servers. */
    void refresh() {
        db.sql("UPDATE discord_links SET level = NULL").update();
    }

    void refresh(long discordId) {
        db.sql("UPDATE discord_links SET level = NULL WHERE discord_id = :id").param("id", discordId).update();
    }

    Modal form() {
        return Modal.create("link:code", "Spielkonto verknüpfen").addComponents(Label.of("Code aus dem Spiel",
                "Im Spiel auf deinen Namen klicken, dann „Discord“.",
                TextInput.create("code", TextInputStyle.SHORT).setRequiredRange(LENGTH, LENGTH + 4).build())).build();
    }

    /** @return Antwort für das Mitglied */
    @Transactional
    public String redeem(long discordId, String discordName, String entered) {
        if (!settings.options().link().on()) {
            return "Das Verknüpfen ist zurzeit abgeschaltet.";
        }
        limiter.check("discord-link:" + discordId, 10, Duration.ofMinutes(30));
        Optional<Long> user = db.sql("DELETE FROM discord_link_codes WHERE code = :code AND expires_at > now() RETURNING user_id")
                .param("code", entered.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "")).query(Long.class).optional();
        if (user.isEmpty()) {
            return "Dieser Code stimmt nicht oder ist abgelaufen. Hol dir im Spiel einen neuen.";
        }
        db.sql("DELETE FROM discord_links WHERE discord_id = :discord OR user_id = :user").param("discord", discordId)
                .param("user", user.get()).update();
        db.sql("INSERT INTO discord_links (user_id, discord_id, discord_name) VALUES (:user, :discord, :name)")
                .param("user", user.get()).param("discord", discordId).param("name", discordName).update();
        return "Verknüpft mit dem Spielkonto **" + ofUser(user.get()).orElseThrow().player + "**. Deine Rollen kommen gleich.";
    }

    /** Vergibt die Rollen für Verknüpfte, deren Stufe sich geändert hat, und nimmt sie denen, deren Verknüpfung weg ist. */
    void sync(Guild guild) {
        for (long id : db.sql("SELECT discord_id FROM discord_leftovers WHERE kind = 'MEMBER' LIMIT :limit").param("limit", BATCH)
                .query(Long.class).list()) {
            // Wer inzwischen neu verknüpft ist, bekommt gleich die passenden Rollen.
            if (ofMember(id).isEmpty()) {
                strip(guild, id);
            }
            db.sql("DELETE FROM discord_leftovers WHERE kind = 'MEMBER' AND discord_id = :id").param("id", id).update();
        }
        if (role(guild, DiscordSetup.LINKED).isEmpty()) {
            return;
        }
        db.sql("SELECT * FROM (SELECT l.user_id, l.discord_id, l.level, " + PlayerLevel.SQL + " AS now_level FROM discord_links l "
                        + "JOIN users u ON u.id = l.user_id) x WHERE level IS DISTINCT FROM now_level LIMIT :limit").param("limit", BATCH)
                .query((rs, i) -> new Due(rs.getLong("user_id"), rs.getLong("discord_id"), rs.getString("now_level"))).list()
                .forEach(due -> {
                    try {
                        give(guild, guild.retrieveMemberById(due.discordId).complete(), due.level);
                    } catch (ErrorResponseException e) {
                        // Wer nicht auf dem Server ist, bekommt die Rollen beim Beitritt.
                        if (e.getErrorResponse() != ErrorResponse.UNKNOWN_MEMBER && e.getErrorResponse() != ErrorResponse.UNKNOWN_USER) {
                            throw e;
                        }
                    }
                    db.sql("UPDATE discord_links SET level = :level WHERE user_id = :user").param("level", due.level)
                            .param("user", due.userId).update();
                });
    }

    private void give(Guild guild, Member member, String level) {
        for (PlayerLevel each : PlayerLevel.values()) {
            set(guild, member, DiscordSetup.LEVEL + each.name(), each.name().equals(level));
        }
        set(guild, member, DiscordSetup.LINKED, level != null);
        set(guild, member, "sep:game", level != null);
    }

    private void strip(Guild guild, long discordId) {
        try {
            give(guild, guild.retrieveMemberById(discordId).complete(), null);
        } catch (ErrorResponseException e) {
            // Wer nicht mehr auf dem Server ist, hat auch keine Rollen.
            if (e.getErrorResponse() != ErrorResponse.UNKNOWN_MEMBER && e.getErrorResponse() != ErrorResponse.UNKNOWN_USER) {
                throw e;
            }
        }
    }

    private void set(Guild guild, Member member, String key, boolean wanted) {
        role(guild, key).filter(role -> member.getUnsortedRoles().contains(role) != wanted).ifPresent(role ->
                (wanted ? guild.addRoleToMember(member, role) : guild.removeRoleFromMember(member, role)).complete());
    }

    private Optional<Role> role(Guild guild, String key) {
        OptionalLong id = settings.object(guild.getIdLong(), key);
        return id.isPresent() ? Optional.ofNullable(guild.getRoleById(id.getAsLong())) : Optional.empty();
    }

    /** Kurzes Profil für den Befehl {@code /profil}. */
    void profile(EmbedBuilder embed, long discordId) {
        Link link = ofMember(discordId).orElseThrow(() ->
                ApiException.notFound("Dein Discord-Konto ist noch mit keinem Spielkonto verknüpft."));
        long buildings = count("buildings", link.userId);
        long vehicles = count("vehicles", link.userId);
        embed.setTitle("🪪 " + link.player).addField("🏅 Stufe", PlayerLevel.valueOf(link.level).label(), true)
                .addField("🏢 Gebäude", String.valueOf(buildings), true).addField("🚒 Fahrzeuge", String.valueOf(vehicles), true);
        statistics.top(RANKING_DAYS).stream().filter(r -> r.userId() == link.userId).findFirst().ifPresent(r -> embed.addField(
                "📈 Letzte 7 Tage", "Platz " + r.rank() + " mit " + r.missions() + " Einsätzen", false));
    }

    private long count(String table, long userId) {
        return db.sql("SELECT count(*) FROM " + table + " WHERE user_id = :id").param("id", userId).query(Long.class).single();
    }

    /** Die zehn Besten der letzten Tage. */
    String ranking() {
        StringBuilder text = new StringBuilder();
        List<StatisticsService.Rank> top = statistics.top(RANKING_DAYS).stream().limit(10).toList();
        for (StatisticsService.Rank r : top) {
            text.append(r.rank() == 1 ? "🥇" : r.rank() == 2 ? "🥈" : r.rank() == 3 ? "🥉" : "**" + r.rank() + ".**").append(' ')
                    .append(net.dv8tion.jda.api.utils.MarkdownSanitizer.escape(r.name())).append(" · ").append(r.missions())
                    .append(r.missions() == 1 ? " Einsatz\n" : " Einsätze\n");
        }
        return top.isEmpty() ? "In den letzten 7 Tagen hat noch niemand einen Einsatz beendet." : text.toString();
    }
}
