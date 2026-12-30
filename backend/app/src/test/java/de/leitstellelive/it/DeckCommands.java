package de.leitstellelive.it;

import de.leitstellelive.core.GameEvents.DeckCommand;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.context.event.EventListener;

/** Merkt sich die Tasten, die das Stream Deck an ein Fenster geschickt hat. */
class DeckCommands {

    static final List<DeckCommand> SEEN = new CopyOnWriteArrayList<>();

    @EventListener
    void on(DeckCommand e) {
        SEEN.add(e);
    }
}
