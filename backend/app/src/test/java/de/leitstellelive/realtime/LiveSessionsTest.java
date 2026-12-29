package de.leitstellelive.realtime;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import de.leitstellelive.admin.AdminAccess;
import de.leitstellelive.admin.AdminLeft;
import de.leitstellelive.discord.DiscordGate;
import de.leitstellelive.users.IpBlocks;
import de.leitstellelive.users.Role;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.users.UserService;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

/** Trennen von Live-Verbindungen, die nicht mehr mithören dürfen. */
class LiveSessionsTest {

    private final UserService users = mock(UserService.class);
    private final DiscordGate discord = mock(DiscordGate.class);
    private final IpBlocks blocks = mock(IpBlocks.class);
    private final LiveSessions sessions = new LiveSessions(users, discord, blocks);

    private WebSocketSession session(long userId, Map<String, Object> attributes) {
        return session(userId, Role.SUPPORT, attributes);
    }

    private WebSocketSession session(long userId, Role role, Map<String, Object> attributes) {
        WebSocketSession session = mock(WebSocketSession.class);
        var user = new SessionUser(userId, role, 1);
        when(session.getPrincipal()).thenReturn(new UsernamePasswordAuthenticationToken(user, null, List.of()));
        when(session.getAttributes()).thenReturn(attributes);
        sessions.add(session);
        return session;
    }

    private static Map<String, Object> verified(boolean watching, Duration ago) {
        long at = System.currentTimeMillis() - ago.toMillis();
        return watching ? Map.of(LiveSessions.WATCHES_ADMIN, true, AdminAccess.VERIFIED_AT, at)
                : Map.of(AdminAccess.VERIFIED_AT, at);
    }

    @Test
    void aBlockedAddressLosesItsOpenConnectionButNeverTheTeam() throws Exception {
        when(users.sessionVersions(any())).thenReturn(Map.of(1L, 1, 2L, 1, 3L, 1));
        when(blocks.isBlocked("203.0.113.7")).thenReturn(true);
        WebSocketSession blocked = session(1, Role.PLAYER, Map.of(LiveSessions.ADDRESS, "203.0.113.7"));
        WebSocketSession other = session(2, Role.PLAYER, Map.of(LiveSessions.ADDRESS, "203.0.113.8"));
        WebSocketSession team = session(3, Role.SUPPORT, Map.of(LiveSessions.ADDRESS, "203.0.113.7"));
        sessions.closeInvalid();
        verify(blocked).close(CloseStatus.POLICY_VIOLATION);
        verify(other, never()).close(any());
        verify(team, never()).close(any());
    }

    @Test
    void controlRoomClosesWhenTheSecondFactorExpires() throws Exception {
        when(users.sessionVersions(any())).thenReturn(Map.of(1L, 1));
        WebSocketSession expired = session(1, verified(true, Duration.ofHours(13)));
        WebSocketSession fresh = session(1, verified(true, Duration.ofHours(1)));
        WebSocketSession game = session(1, verified(false, Duration.ofHours(13)));
        sessions.closeInvalid();
        verify(expired).close(CloseStatus.POLICY_VIOLATION);
        verify(fresh, never()).close(any());
        verify(game, never()).close(any());
    }

    @Test
    void playersWithoutTheRequiredLinkAreDisconnected() throws Exception {
        when(users.sessionVersions(any())).thenReturn(Map.of(1L, 1, 2L, 1, 3L, 1));
        when(discord.blocked(Set.of(1L, 2L))).thenReturn(Set.of(1L));
        WebSocketSession unlinked = session(1, Role.PLAYER, Map.of());
        WebSocketSession linked = session(2, Role.PLAYER, Map.of());
        WebSocketSession team = session(3, Map.of());
        sessions.closeInvalid();
        verify(unlinked).close(CloseStatus.POLICY_VIOLATION);
        verify(linked, never()).close(any());
        verify(team, never()).close(any());
    }

    @Test
    void leavingClosesOnlyTheOwnControlRoom() throws Exception {
        WebSocketSession own = session(1, verified(true, Duration.ZERO));
        WebSocketSession game = session(1, Map.of());
        WebSocketSession other = session(2, verified(true, Duration.ZERO));
        sessions.adminLeft(new AdminLeft(1));
        verify(own).close(CloseStatus.POLICY_VIOLATION);
        verify(game, never()).close(any());
        verify(other, never()).close(any());
    }
}
