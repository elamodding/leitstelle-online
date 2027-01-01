package de.leitstellelive.clinics;

import de.leitstellelive.clinics.ClinicPlan.Step;
import de.leitstellelive.content.Catalog.Station;
import de.leitstellelive.core.Json;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Stream;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/** Behandlungswege und Diagnosen ({@code seed/clinic-cases.json}). */
@Component
class ClinicCases {

    /** Fachabteilung für alle, die nach der Behandlung wieder zu Kräften kommen. */
    static final String REHABILITATION = "Rehabilitation";

    /**
     * @param share  Anteil an der ganzen Zeit in der Klinik
     * @param prefer dieser Bereich statt {@code station}, wenn die Klinik ihn hat. Fehlt er, ist das kein Nachteil
     */
    record Part(Station station, int share, String text, Station prefer) {
    }

    /** @param minAge jüngstes Alter, {@code null} = nach der Fachabteilung, ebenso {@code maxAge} */
    record WalkIn(String name, int severity, List<String> departments, int weight, Integer minAge, Integer maxAge, List<Part> steps) {
    }

    /** @param after Krankheitsbilder und Diagnosen, auf die diese Reha folgt */
    private record Follow(String name, List<String> after) {
    }

    /** @param condition Krankheitsbild, nach dem behandelt wird */
    record Rehab(String condition, String name) {
    }

    /** @param paths je Krankheitsbild aus {@code patient-conditions.json}, ebenso {@code rehab} */
    private record File(List<Part> general, Map<String, List<Part>> paths, List<WalkIn> walkIns, Map<String, Follow> rehab) {
    }

    private final File file;

    ClinicCases(Json json) throws IOException {
        try (var in = new ClassPathResource("seed/clinic-cases.json").getInputStream()) {
            file = json.read(new String(in.readAllBytes(), StandardCharsets.UTF_8), File.class);
        }
    }

    /** Wer von selbst kommt. Meist passt er zu den Fachabteilungen, manchmal nicht. */
    WalkIn draw(Collection<String> departments) {
        boolean fitting = ThreadLocalRandom.current().nextInt(100) < 85;
        List<WalkIn> found = file.walkIns.stream().filter(w -> !fitting || w.departments.stream().anyMatch(departments::contains)).toList();
        List<WalkIn> pool = found.isEmpty() ? file.walkIns : found;
        int at = ThreadLocalRandom.current().nextInt(pool.stream().mapToInt(WalkIn::weight).sum());
        for (WalkIn w : pool) {
            at -= w.weight;
            if (at < 0) {
                return w;
            }
        }
        throw new IllegalStateException("Keine Diagnosen");
    }

    /** Behandlungsweg eines Krankheitsbilds oder einer Diagnose. Unbekannte stammen aus einer anderen Version. */
    List<Step> steps(String condition, String diagnosis, long seconds, Set<Station> present) {
        List<Part> parts = condition != null && file.paths.containsKey(condition) ? file.paths.get(condition)
                : file.walkIns.stream().filter(w -> w.name.equals(diagnosis)).map(WalkIn::steps).findFirst().orElse(file.general);
        return spread(parts, seconds, present);
    }

    /** Die passende Reha nach dieser Behandlung. */
    Optional<Rehab> rehab(String condition, String diagnosis) {
        return file.rehab.entrySet().stream().filter(e -> e.getValue().after.contains(condition == null ? diagnosis : condition)).findFirst()
                .map(e -> new Rehab(e.getKey(), e.getValue().name));
    }

    /** Der Weg nach einer Verlegung: Die erste Klinik hat schon untersucht. */
    List<Step> afterTransfer(String condition, String diagnosis, String from, long seconds, Set<Station> present) {
        List<Step> steps = steps(condition, diagnosis, seconds, present);
        // In die Reha kommt niemand durch die Notaufnahme.
        Station first = steps.get(0).station() == Station.REHAB ? Station.REHAB : Station.EMERGENCY;
        return Stream.concat(Stream.of(Step.of(first, "Übernahme aus: " + from, steps.get(0).seconds())), steps.stream().skip(1)).toList();
    }

    private static List<Step> spread(List<Part> parts, long seconds, Set<Station> present) {
        int shares = parts.stream().mapToInt(Part::share).sum();
        return parts.stream().map(p -> Step.of(p.prefer != null && present.contains(p.prefer) ? p.prefer : p.station, p.text, Math.max(1, seconds * p.share / shares))).toList();
    }
}
