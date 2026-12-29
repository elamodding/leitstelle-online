package de.leitstellelive.realtime;

import org.springframework.web.socket.server.support.HttpSessionHandshakeInterceptor;
import org.springframework.security.core.Authentication;
import java.util.List;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.admin.Permission;
import de.leitstellelive.admin.AdminAccess;
import de.leitstellelive.admin.AdminDevices;
import java.util.Map;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;

/**
 * STOMP über WebSocket unter /ws. Die Verbindung nutzt die Anmeldesitzung (Cookie). Spring lässt ohne weitere
 * Angabe nur Verbindungen derselben Herkunft zu, fremde Seiten können also keine Verbindung aufbauen.
 */
@Configuration
@ConditionalOnWebApplication
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    static final String ADMIN_TOPIC = "/topic/admin";
    public static final String PULSE = "pulse";
    private static final Set<String> TOPICS = Set.of("/user/queue/state", "/topic/global");

    private final ThreadPoolTaskScheduler scheduler;
    private final LiveSessions sessions;
    private final AdminAccess access;
    private final AdminDevices devices;

    WebSocketConfig(@Lazy @Qualifier(PULSE) ThreadPoolTaskScheduler scheduler, @Lazy LiveSessions sessions,
                    AdminAccess access, @Lazy AdminDevices devices) {
        this.devices = devices;
        this.scheduler = scheduler;
        this.sessions = sessions;
        this.access = access;
    }

    /** Zeitplaner für Wartungsaufgaben. Manche davon fragen das Routing und warten, wenn es hängt. */
    @Bean
    static ThreadPoolTaskScheduler taskScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(4);
        scheduler.setThreadNamePrefix("zeitplan-");
        return scheduler;
    }

    /** Eigene Threads für Heartbeats, Job-Abfrage und gebündelte Meldungen: Ein hängender Dienst darf den Spielablauf nicht anhalten. */
    @Bean(PULSE)
    static ThreadPoolTaskScheduler pulse() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(4);
        scheduler.setThreadNamePrefix("takt-");
        return scheduler;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        // Übernimmt die Bestätigung des zweiten Faktors aus der Anmeldesitzung.
        registry.addEndpoint("/ws").addInterceptors(
                new HttpSessionHandshakeInterceptor(List.of(AdminAccess.VERIFIED_AT)) {
                    @Override
                    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response, WebSocketHandler handler,
                                                   Map<String, Object> attributes) throws Exception {
                        super.beforeHandshake(request, response, handler, attributes);
                        if (request instanceof ServletServerHttpRequest servlet) {
                            attributes.put(LiveSessions.ADDRESS, servlet.getServletRequest().getRemoteAddr());
                            // Ein abgemeldetes Gerät kommt nicht mehr in den Leitstand.
                            if (attributes.containsKey(AdminAccess.VERIFIED_AT) && !devices.verified(servlet.getServletRequest().getSession(false))) {
                                attributes.remove(AdminAccess.VERIFIED_AT);
                            }
                        }
                        return true;
                    }
                });
    }

    @Override
    public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
        registration.addDecoratorFactory(handler -> new WebSocketHandlerDecorator(handler) {
            @Override
            public void afterConnectionEstablished(WebSocketSession session) throws Exception {
                sessions.add(session);
                super.afterConnectionEstablished(session);
            }

            @Override
            public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
                sessions.remove(session);
                super.afterConnectionClosed(session, status);
            }
        });
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/queue", "/topic")
                .setHeartbeatValue(new long[] {15_000, 15_000}).setTaskScheduler(scheduler);
        registry.setUserDestinationPrefix("/user");
        // Nachrichten einer Verbindung kommen in der Reihenfolge an, in der sie gesendet wurden.
        registry.setPreservePublishOrder(true);
    }

    /** Der Client darf nur lauschen: Aktionen laufen über REST, fremde Kanäle sind gesperrt. */
    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                StompHeaderAccessor accessor = StompHeaderAccessor.wrap(message);
                StompCommand command = accessor.getCommand();
                if (command == StompCommand.SEND
                        || command == StompCommand.SUBSCRIBE && !TOPICS.contains(accessor.getDestination())
                        && !(ADMIN_TOPIC.equals(accessor.getDestination()) && isAdmin(accessor))) {
                    throw new MessagingException(message, "Nicht erlaubt");
                }
                if (command == StompCommand.SUBSCRIBE && ADMIN_TOPIC.equals(accessor.getDestination())) {
                    accessor.getSessionAttributes().put(LiveSessions.WATCHES_ADMIN, true);
                }
                return message;
            }
        });
    }

    private boolean isAdmin(StompHeaderAccessor accessor) {
        return accessor.getUser() instanceof Authentication auth && auth.getPrincipal() instanceof SessionUser user
                && user.role().isStaff() && accessor.getSessionAttributes() != null
                && AdminAccess.isVerified(accessor.getSessionAttributes().get(AdminAccess.VERIFIED_AT))
                && access.may(user.role(), Permission.LIVE_VIEW);
    }
}
