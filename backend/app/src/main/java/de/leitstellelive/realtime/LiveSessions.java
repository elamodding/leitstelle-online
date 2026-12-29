package de.leitstellelive.realtime;

import de.leitstellelive.admin.AdminAccess;
import de.leitstellelive.admin.AdminLeft;
import de.leitstellelive.discord.DiscordGate;
import de.leitstellelive.users.IpBlocks;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.users.UserService;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

/**
 * Offene Live-Verbindungen. Trennt sie, wenn das Konto gesperrt ist oder Passwort bzw. Rolle seit der Anmeldung
 * geändert wurden (Gegenstück zum SessionCheckFilter, der nur bei HTTP-Anfragen greift), oder die Adresse gesperrt ist. Auch wer sein
 * Discord-Konto löst, obwohl es Pflicht ist, wird getrennt. Regelmäßig geprüft
 * statt per Ereignis, weil die Kommandozeile das Passwort in einem eigenen Prozess ändert.
 */
@Component
@ConditionalOnWebApplication
class LiveSessions {

    /** Merkmal einer Verbindung, die den Admin-Kanal abonniert hat. */
    static final String WATCHES_ADMIN = "watchesAdmin";
    /** Adresse, von der die Verbindung kam. */
    static final String ADDRESS = "address";

    private static final Logger log = LoggerFactory.getLogger(LiveSessions.class);

    private final Set<WebSocketSession> sessions = ConcurrentHashMap.newKeySet();
    private final UserService users;
    private final DiscordGate discord;
    private final IpBlocks blocks;

    LiveSessions(UserService users, DiscordGate discord, IpBlocks blocks) {
        this.blocks = blocks;
        this.users = users;
        this.discord = discord;
    }

    void add(WebSocketSession session) {
        sessions.add(session);
    }

    void remove(WebSocketSession session) {
        sessions.remove(session);
    }

    @Scheduled(fixedDelay = 10_000, scheduler = WebSocketConfig.PULSE)
    void closeInvalid() {
        Map<WebSocketSession, SessionUser> open = new HashMap<>();
        for (WebSocketSession session : sessions) {
            if (session.getPrincipal() instanceof Authentication auth
                    && auth.getPrincipal() instanceof SessionUser user) {
                open.put(session, user);
            }
        }
        Map<Long, Integer> valid = users.sessionVersions(
                open.values().stream().map(SessionUser::id).collect(Collectors.toSet()));
        Set<Long> unlinked = discord.blocked(open.values().stream().filter(u -> !u.role().isStaff())
                .map(SessionUser::id).collect(Collectors.toSet()));
        open.forEach((session, user) -> {
            if (!Integer.valueOf(user.version()).equals(valid.get(user.id())) || isExpiredAdmin(session)
                    || unlinked.contains(user.id()) || !user.role().isStaff() && session.getAttributes().get(ADDRESS) instanceof String ip && blocks.isBlocked(ip)) {
                close(session);
            }
        });
    }

    /** Andere offene Leitstände derselben Person verbinden sich neu, solange ihre Sitzung bestätigt ist. */
    @TransactionalEventListener(fallbackExecution = true)
    void adminLeft(AdminLeft event) {
        for (WebSocketSession session : sessions) {
            if (session.getAttributes().containsKey(WATCHES_ADMIN)
                    && session.getPrincipal() instanceof Authentication auth
                    && auth.getPrincipal() instanceof SessionUser user && user.id() == event.userId()) {
                close(session);
            }
        }
    }

    /** Der zweite Faktor gilt nur begrenzt, ein offener Leitstand endet mit ihm. */
    private static boolean isExpiredAdmin(WebSocketSession session) {
        return session.getAttributes().containsKey(WATCHES_ADMIN)
                && !AdminAccess.isVerified(session.getAttributes().get(AdminAccess.VERIFIED_AT));
    }

    private void close(WebSocketSession session) {
        try {
            session.close(CloseStatus.POLICY_VIOLATION);
        } catch (IOException e) {
            log.debug("Live-Verbindung ließ sich nicht sauber schließen: {}", e.getMessage());
        }
    }
}
