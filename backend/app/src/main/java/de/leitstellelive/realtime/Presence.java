package de.leitstellelive.realtime;

import de.leitstellelive.missions.MissionGenerator;
import de.leitstellelive.users.UserService;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.simp.user.SimpUser;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionConnectedEvent;

/** Hält „zuletzt gesehen“ für verbundene Spieler aktuell und startet deren Einsatzgenerierung. */
@Component
@ConditionalOnWebApplication
public class Presence {

    private final SimpUserRegistry registry;
    private final UserService users;
    private final MissionGenerator generator;

    Presence(SimpUserRegistry registry, UserService users, MissionGenerator generator) {
        this.registry = registry;
        this.users = users;
        this.generator = generator;
    }

    public int onlineCount() {
        return online().size();
    }

    /** Wer gerade verbunden ist, ohne Social-Media-Konten. */
    public Set<Long> online() {
        Set<Long> ids = registry.getUsers().stream().map(SimpUser::getName).map(Long::valueOf).collect(Collectors.toSet());
        ids.removeAll(users.social(ids));
        return ids;
    }

    /** Offene Verbindungen, mehrere Browserfenster eines Spielers zählen einzeln. */
    public int connectionCount() {
        return registry.getUsers().stream().mapToInt(u -> u.getSessions().size()).sum();
    }

    @EventListener
    void onConnect(SessionConnectedEvent event) {
        if (event.getUser() != null) {
            markActive(List.of(Long.valueOf(event.getUser().getName())));
        }
    }

    @Scheduled(fixedDelay = 60_000)
    void refresh() {
        markActive(registry.getUsers().stream().map(SimpUser::getName).map(Long::valueOf).toList());
    }

    private void markActive(List<Long> ids) {
        users.touch(ids);
        ids.forEach(generator::ensureRunning);
    }
}
