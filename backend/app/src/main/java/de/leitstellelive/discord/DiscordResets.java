package de.leitstellelive.discord;

import de.leitstellelive.users.ResetChannel;
import org.springframework.stereotype.Component;

/** Schickt den Code für ein neues Passwort als Direktnachricht an das verknüpfte Discord-Konto. */
@Component
class DiscordResets implements ResetChannel {

    private final DiscordBot bot;
    private final DiscordLinks links;

    DiscordResets(DiscordBot bot, DiscordLinks links) {
        this.bot = bot;
        this.links = links;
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
        links.ofUser(message.userId()).ifPresent(link -> bot.tell(Long.parseLong(link.discordId()), "🔑 Dein Code für ein neues Passwort",
                "Für dein Spielkonto **" + link.player() + "** wurde ein neues Passwort angefordert. Gib diesen Code auf der Anmeldeseite "
                        + "unter „Passwort vergessen?“ ein:\n\n**`" + message.code() + "`**\n\nEr gilt " + message.minutes() + " Minuten. "
                        + "Warst du das nicht, musst du nichts tun. Gib den Code niemandem weiter, auch nicht dem Team."));
    }
}
