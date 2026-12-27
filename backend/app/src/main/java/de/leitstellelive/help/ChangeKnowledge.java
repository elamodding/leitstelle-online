package de.leitstellelive.help;

import de.leitstellelive.help.Piece.Source;
import de.leitstellelive.system.Changelog;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/** Die Änderungen der letzten Versionen. Neueres zählt mehr, denn es kann Älteres aufheben. */
@Component
class ChangeKnowledge implements KnowledgeSource {

    private static final int VERSIONS = 30;

    @Override
    public List<Piece> pieces() {
        List<Changelog.Section> versions = Changelog.read().stream().limit(VERSIONS).toList();
        List<Piece> result = new ArrayList<>();
        for (int i = 0; i < versions.size(); i++) {
            double weight = 0.8 - 0.3 * i / VERSIONS;
            for (String point : ("\n" + versions.get(i).text()).split("\\n- ")) {
                String text = point.replaceAll("(?m)^#+ .*$", "").replaceAll("\\s+", " ").strip();
                if (!text.isEmpty()) {
                    result.add(new Piece(Source.CHANGE, "Neu in Version " + versions.get(i).version(), text, weight));
                }
            }
        }
        return result;
    }
}
