package de.leitstellelive.help;

import java.util.List;

/** Liefert Wissen über das Spiel, so wie es gerade eingestellt ist. */
public interface KnowledgeSource {

    List<Piece> pieces();

    /** Was bei jeder Frage dabei sein muss, weil es andere Aussagen aufhebt. Leer, wenn es so etwas nicht gibt. */
    default String always() {
        return "";
    }
}
