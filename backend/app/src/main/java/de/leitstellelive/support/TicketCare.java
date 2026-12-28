package de.leitstellelive.support;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Erinnert Spieler, auf deren Antwort das Team wartet, und schließt ihre Tickets irgendwann. Räumt alte Bilder weg. */
@Component
@ConditionalOnWebApplication
class TicketCare {

    private static final Logger LOG = LoggerFactory.getLogger(TicketCare.class);

    private final TicketService tickets;
    private final TicketImages images;

    TicketCare(TicketService tickets, TicketImages images) {
        this.tickets = tickets;
        this.images = images;
    }

    @Scheduled(fixedDelay = 600_000, initialDelay = 120_000)
    void run() {
        for (boolean close : new boolean[] {false, true}) {
            for (long id : tickets.waitingFor(close, null)) {
                try {
                    tickets.notice(id, close);
                } catch (RuntimeException e) {
                    LOG.warn("Ticket {} nicht erinnert oder geschlossen: {}", id, e.getMessage());
                }
            }
        }
        images.cleanup();
    }
}
