package de.leitstellelive.discord;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Was Discord dem Spieler gerade bringt. Das Spiel macht damit auf den Server aufmerksam. */
@Component
@ConditionalOnWebApplication
public class DiscordOffers {

    /**
     * @param open   der Spieler kann sein Konto verknüpfen und hat es noch nicht getan
     * @param reward Credits, die ihm das Verknüpfen noch bringt
     * @param invite Link zum Server, leer ohne
     * @param code   der geltende Wochencode, {@code null} ohne
     */
    public record Offer(boolean open, long reward, String invite, WeeklyCodes.Offer code) {
    }

    private final DiscordBot bot;
    private final DiscordSettings settings;
    private final DiscordLinks links;
    private final WeeklyCodes codes;
    private final JdbcClient db;

    DiscordOffers(DiscordBot bot, DiscordSettings settings, DiscordLinks links, WeeklyCodes codes, JdbcClient db) {
        this.bot = bot;
        this.settings = settings;
        this.links = links;
        this.codes = codes;
        this.db = db;
    }

    /** @return {@code null}, wenn es nichts zu zeigen gibt */
    public Offer of(long userId) {
        // Eine geliehene Sitzung gehört niemandem, der sich verknüpfen könnte.
        if (db.sql("SELECT session_owner_id IS NOT NULL FROM users WHERE id = :id").param("id", userId).query(Boolean.class).single()) {
            return null;
        }
        DiscordSettings.Options options = settings.options();
        boolean online = bot.online();
        boolean open = online && options.link().on() && links.ofUser(userId).isEmpty();
        WeeklyCodes.Offer code = codes.offer(options.life().weeklyCode(), userId);
        return open || code != null ? new Offer(open, open ? links.open(userId) : 0, online ? settings.invite() : "", code) : null;
    }
}
