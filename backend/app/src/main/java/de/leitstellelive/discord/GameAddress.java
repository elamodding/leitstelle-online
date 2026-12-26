package de.leitstellelive.discord;

import de.leitstellelive.users.SiteAddress;
import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.system.ServerInfo;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.springframework.stereotype.Component;

/** Unter welcher Adresse Spieler das Spiel erreichen, für Links in Nachrichten. */
@Component
class GameAddress implements SiteAddress {

    private static final Duration KEEP = Duration.ofHours(1);

    private final DiscordSettings settings;
    private final ServerInfo info;
    private volatile String found;
    private volatile Instant next = Instant.EPOCH;

    GameAddress(DiscordSettings settings, ServerInfo info) {
        this.settings = settings;
        this.info = info;
    }

    /** Die eingetragene Adresse, sonst die Domain des Servers. Leer, wenn es keine gibt. */
    synchronized Optional<String> url() {
        String typed = settings.options().gameUrl();
        if (!typed.isEmpty()) {
            return Optional.of(typed);
        }
        // Der Server braucht für eine Antwort bis zu acht Sekunden, deshalb nicht bei jeder Nachricht fragen.
        if (!Instant.now().isBefore(next)) {
            next = Instant.now().plus(KEEP);
            try {
                found = of(info.server());
            } catch (ApiException e) {
                // Dann gilt weiter, was zuletzt bekannt war.
            }
        }
        return Optional.ofNullable(found);
    }

    /** Wie {@link #url()}, wartet aber nie: Ist die Domain noch nicht bekannt, fragt es im Hintergrund danach. */
    @Override
    public Optional<String> known() {
        String typed = settings.options().gameUrl();
        if (!typed.isEmpty()) {
            return Optional.of(typed);
        }
        if (!Instant.now().isBefore(next)) {
            CompletableFuture.runAsync(this::url);
        }
        return Optional.ofNullable(found);
    }

    /** Hinter einem eigenen Port steht ein anderer Webserver, der die Domain mit TLS bedient. */
    static String of(JsonNode server) {
        String domain = server.path("domain").asText();
        return domain.isEmpty() || domain.equals("keine") ? null
                : (server.path("tls").asBoolean() || server.path("port").asInt(80) != 80 ? "https://" : "http://") + domain;
    }
}
