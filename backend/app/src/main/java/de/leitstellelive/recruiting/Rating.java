package de.leitstellelive.recruiting;

import java.util.List;

/**
 * Bewertung einer beschriebenen Aktion.
 *
 * @param strength  0 (bringt nichts) bis 5 (sehr überzeugend)
 * @param reason    Begründung für den Spieler
 * @param questions was für eine faire Bewertung noch fehlt, leer wenn die Beschreibung reicht
 */
record Rating(int strength, String reason, Source source, List<String> questions) {

    static final int MAX_STRENGTH = 5;
    static final int MAX_QUESTIONS = 3;

    enum Source { AI, RULES }

    Rating(int strength, String reason, Source source) {
        this(strength, reason, source, List.of());
    }
}
