package de.leitstellelive.discord;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.users.IdentityProvider;
import de.leitstellelive.users.LoginSettings;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.stereotype.Component;

/** Registrieren und Anmelden mit Discord. Nutzt dieselbe Anwendung und dieselbe Rückkehradresse wie das Verknüpfen. */
@Component
@ConditionalOnWebApplication
class DiscordIdentity implements IdentityProvider {

    private final DiscordLogin login;
    private final DiscordLinks links;
    private final DiscordBot bot;
    private final LoginSettings settings;

    DiscordIdentity(DiscordLogin login, DiscordLinks links, DiscordBot bot, LoginSettings settings) {
        this.login = login;
        this.links = links;
        this.bot = bot;
        this.settings = settings;
    }

    @Override
    public String key() {
        return "DISCORD";
    }

    @Override
    public String label() {
        return "Discord";
    }

    @Override
    public boolean ready() {
        return settings.current().discord() && login.ready();
    }

    @Override
    public String page(String nonce) {
        return login.page(nonce);
    }

    @Override
    public Optional<Identity> identify(String code) {
        return login.account(code).map(a -> new Identity(key(), String.valueOf(a.id()), a.name(), null));
    }

    /**
     * Eine Verknüpfung allein öffnet das Konto nicht: Dafür fragt das Spiel kein Passwort ab, sie könnte also aus fremder Hand stammen.
     * Ein zweites Konto soll daraus aber auch nicht entstehen.
     */
    @Override
    public void checkNew(Identity identity) {
        if (links.ofMember(Long.parseLong(identity.subject())).isPresent()) {
            throw ApiException.conflict("Dein Discord-Konto ist schon mit einem Spielkonto verknüpft. Melde dich dort mit deinem Passwort an und "
                    + "füge Discord in den Einstellungen unter „Konto“ für die Anmeldung hinzu.");
        }
    }

    /** Wer schon auf dem Server ist, ist gleich verknüpft. Die anderen führt das Spiel nach dem Beitritt dorthin. */
    @Override
    public void registered(long userId, Identity identity) {
        long discordId = Long.parseLong(identity.subject());
        if (links.on() && bot.isMember(discordId)) {
            links.link(userId, discordId, identity.name());
            bot.linked(discordId);
        }
    }
}
