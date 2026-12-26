package de.leitstellelive.discord;

import de.leitstellelive.users.ResetChannel;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Schickt den Code für ein neues Passwort als Direktnachricht an das verknüpfte Discord-Konto. Wer nur kurz an eine fremde
 * Sitzung kommt, könnte sein eigenes Discord verknüpfen und damit das Konto übernehmen. Deshalb zählt eine Verknüpfung erst
 * nach einigen Tagen, bei Konten ohne Passwort nur zusammen mit der Anmeldung über Discord: Dort fiele ein erstes, fremdes Passwort
 * niemandem auf. Team-Konten brauchen außerdem einen zweiten Faktor.
 */
@Component
@ConditionalOnWebApplication
class DiscordResets implements ResetChannel {

    private static final int SETTLED_DAYS = 7;

    private final DiscordBot bot;
    private final DiscordLinks links;
    private final JdbcClient db;

    DiscordResets(DiscordBot bot, DiscordLinks links, JdbcClient db) {
        this.bot = bot;
        this.links = links;
        this.db = db;
    }

    @Override
    public String key() {
        return "DISCORD";
    }

    @Override
    public boolean available() {
        return bot.online();
    }

    @Override
    public void send(Message message) {
        if (!db.sql("SELECT EXISTS (SELECT 1 FROM discord_links l JOIN users u ON u.id = l.user_id WHERE u.id = :id "
                        + "AND ((u.password_hash <> '' AND l.linked_at < now() - make_interval(days => :days)) OR EXISTS (SELECT 1 FROM external_logins e "
                        + "WHERE e.user_id = u.id AND e.provider = 'DISCORD' AND e.subject = l.discord_id::text)) AND (u.role = 'PLAYER' OR u.totp_secret IS NOT NULL))")
                .param("id", message.userId()).param("days", SETTLED_DAYS).query(Boolean.class).single()) {
            return;
        }
        links.ofUser(message.userId()).ifPresent(link -> bot.tell(Long.parseLong(link.discordId()), "🔑 Dein Code für ein neues Passwort",
                "Für dein Spielkonto **" + link.player() + "** wurde ein neues Passwort angefordert. Gib diesen Code auf der Anmeldeseite "
                        + "unter „Passwort vergessen?“ ein:\n\n**`" + message.code() + "`**\n\nEr gilt " + message.minutes() + " Minuten. "
                        + "Warst du das nicht, musst du nichts tun. Gib den Code niemandem weiter, auch nicht dem Team."));
    }
}
