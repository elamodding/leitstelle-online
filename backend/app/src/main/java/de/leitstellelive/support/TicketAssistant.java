package de.leitstellelive.support;

import de.leitstellelive.support.TicketHelper.Line;
import de.leitstellelive.support.TicketHelper.Reply;
import de.leitstellelive.support.TicketService.Kind;
import de.leitstellelive.support.TicketService.Message;
import de.leitstellelive.support.TicketService.Ticket;
import jakarta.annotation.PreDestroy;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Lässt die KI in Tickets antworten, solange sie niemand vom Team übernommen hat. */
@Component
@ConditionalOnWebApplication
class TicketAssistant {

    private static final Logger LOG = LoggerFactory.getLogger(TicketAssistant.class);
    private static final int THREADS = 3;

    private final TicketService tickets;
    private final TicketHelper helper;
    /** Tickets, zu denen gerade eine Antwort entsteht. */
    private final Set<Long> busy = ConcurrentHashMap.newKeySet();
    private final ExecutorService worker = Executors.newFixedThreadPool(THREADS, r -> {
        Thread thread = new Thread(r, "ticket-ki");
        thread.setDaemon(true);
        return thread;
    });

    TicketAssistant(TicketService tickets, TicketHelper helper) {
        this.tickets = tickets;
        this.helper = helper;
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }

    @Scheduled(fixedDelayString = "${app.ticket-ai-pause:3000}", initialDelayString = "${app.ticket-ai-pause:3000}")
    void check() {
        if (busy.size() >= THREADS || !helper.active()) {
            return;
        }
        for (long id : tickets.waitingForAi(THREADS + busy.size())) {
            if (busy.size() < THREADS && busy.add(id)) {
                worker.execute(() -> {
                    try {
                        answer(id);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } catch (RuntimeException e) {
                        LOG.warn("KI-Antwort in Ticket {} nicht möglich", id, e);
                    } finally {
                        busy.remove(id);
                    }
                });
            }
        }
    }

    private void answer(long id) throws InterruptedException {
        Ticket ticket = tickets.find(id).orElse(null);
        List<Message> messages = tickets.messages(id).stream().filter(m -> m.kind() == Kind.PLAYER || m.kind() == Kind.AI).toList();
        if (ticket == null || messages.isEmpty() || messages.get(messages.size() - 1).kind() != Kind.PLAYER) {
            return;
        }
        Message last = messages.get(messages.size() - 1);
        // Schließen darf nur, wer das Ticket eröffnet hat.
        boolean own = last.authorId() != null && last.authorId() == ticket.userId();
        try {
            Optional<Reply> reply = messages.stream().filter(m -> m.kind() == Kind.AI).count() >= helper.most() ? Optional.empty()
                    : helper.ask(TicketService.PLAYER + ticket.userId(), own, ticket.category().label(), ticket.subject(),
                            messages.stream().map(m -> new Line(m.kind() == Kind.AI, m.images().isEmpty() ? m.text()
                                    : (m.text() + "\n[Der Spieler hat " + m.images().size() + " Bild(er) angehängt. Du kannst sie nicht sehen, das Team schon.]").strip())).toList());
            tickets.fromAi(id, last.id(), reply.orElse(null));
        } catch (RuntimeException e) {
            // Sonst fragte sie alle paar Sekunden erneut nach.
            tickets.fromAi(id, last.id(), null);
            throw e;
        }
    }
}
