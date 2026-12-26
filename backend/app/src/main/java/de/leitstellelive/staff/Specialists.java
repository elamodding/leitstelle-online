package de.leitstellelive.staff;

import de.leitstellelive.content.Catalog.TrainingNeed;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.staff.PersonnelRepository.Member;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Wer eine seltene Ausbildung hat, gehört zuerst auf das Fahrzeug, das ohne sie nicht ausrücken darf: der Zugführer auf den ELW,
 * nicht auf das HLF. Atemschutz zählt nicht als selten.
 */
final class Specialists {

    private Specialists() {
    }

    static boolean isRare(TrainingNeed need) {
        return !need.key().equals(Catalog.BREATHING_APPARATUS);
    }

    static Set<String> rare(Collection<TrainingNeed> needs) {
        return needs.stream().filter(Specialists::isRare).map(TrainingNeed::key).collect(Collectors.toSet());
    }

    /** Zuerst, wer am wenigsten der gesuchten Ausbildungen hat. Bei Gleichstand bleibt die Reihenfolge. */
    static Comparator<Member> leastWanted(Set<String> wanted) {
        return Comparator.comparingLong(m -> m.trainings().stream().filter(wanted::contains).count());
    }

    /** Diese Leute sollen für die genannten Ausbildungen frei bleiben. Wer mehrere hat, wird nur einmal verplant. */
    static Set<Long> reserve(List<Member> pool, List<TrainingNeed> needs) {
        Set<String> wanted = rare(needs);
        List<Member> rest = new ArrayList<>(pool);
        rest.sort(leastWanted(wanted));
        Set<Long> result = new HashSet<>();
        for (TrainingNeed need : needs) {
            if (isRare(need)) {
                List<Member> chosen = rest.stream().filter(m -> m.trainings().contains(need.key())).limit(need.count()).toList();
                rest.removeAll(chosen);
                chosen.forEach(m -> result.add(m.id()));
            }
        }
        return result;
    }
}
