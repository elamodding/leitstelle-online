package de.leitstellelive.recruiting;

/**
 * Bewertung einer beschriebenen Aktion.
 *
 * @param strength 0 (bringt nichts) bis 5 (sehr überzeugend)
 * @param reason   Begründung für den Spieler
 */
record Rating(int strength, String reason, Source source) {

    static final int MAX_STRENGTH = 5;

    enum Source { AI, RULES }
}
