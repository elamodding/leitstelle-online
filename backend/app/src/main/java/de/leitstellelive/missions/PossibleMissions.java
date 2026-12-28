package de.leitstellelive.missions;

import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Weather;
import de.leitstellelive.quests.HolidayCalendar;
import de.leitstellelive.users.SessionUser;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Alle Einsätze, die es gibt, mit dem, was dem Spieler dafür noch fehlt. */
@RestController
class PossibleMissions {

    enum Filter { READY, NEAR, ALL }

    /**
     * @param missing leer, wenn der Einsatz schon entstehen kann, sonst je Zeile etwas, das fehlt
     * @param holiday gibt es nur an diesem Feiertag, der gerade läuft, sonst {@code null}
     * @param weather nur bei diesem Wetter, leer = bei jedem
     */
    record Entry(String key, String keyword, String org, String description, long credits, int durationSeconds, int patients, int prisoners,
                 List<String> needs, List<String> missing, List<Weather> weather, String holiday) {
    }

    /** @param ready so viele Einsätze aus der Auswahl von Organisation und Suche können schon entstehen */
    record Page(List<Entry> entries, int total, int ready, int near, int all) {
    }

    /** Mit höchstens so vielen fehlenden Dingen zählt ein Einsatz als „fast geschafft“. */
    private static final int NEAR = 2;
    private static final int PAGE = 40;

    private final Shortfall shortfall;
    private final Catalog catalog;
    private final HolidayCalendar holidays;

    PossibleMissions(Shortfall shortfall, Catalog catalog, HolidayCalendar holidays) {
        this.holidays = holidays;
        this.shortfall = shortfall;
        this.catalog = catalog;
    }

    @GetMapping("/api/v1/missions/possible")
    Page list(@AuthenticationPrincipal SessionUser user, @RequestParam(defaultValue = "READY") Filter filter,
              @RequestParam(required = false) String org, @RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "0") int offset) {
        String text = q.strip().toLowerCase(Locale.GERMAN);
        List<MissionTemplate> festive = holidays.missions().map(m -> catalog.seasonalTemplates(m.season())).orElse(List.of());
        List<MissionTemplate> matching = Stream.concat(festive.stream(), catalog.missionTemplates().stream())
                .filter(t -> org == null || org.isEmpty() || t.org().equals(org))
                .filter(t -> text.isEmpty() || (t.keyword() + " " + t.description()).toLowerCase(Locale.GERMAN).contains(text)).toList();
        List<List<String>> missing = shortfall.of(user.id(), matching);
        List<Map.Entry<MissionTemplate, List<String>>> found = IntStream.range(0, matching.size()).mapToObj(i -> Map.entry(matching.get(i), missing.get(i))).toList();
        List<Map.Entry<MissionTemplate, List<String>>> shown = found.stream().filter(e -> fits(filter, e.getValue().size()))
                .sorted(Comparator.comparing((Map.Entry<MissionTemplate, List<String>> e) -> e.getValue().size())
                        .thenComparing(e -> e.getKey().credits(), Comparator.reverseOrder())
                        .thenComparing(e -> e.getKey().keyword())).toList();
        return new Page(shown.stream().skip(Math.max(0, offset)).limit(PAGE).map(e -> entry(e.getKey(), e.getValue())).toList(), shown.size(),
                count(found, Filter.READY), count(found, Filter.NEAR), found.size());
    }

    private static int count(List<Map.Entry<MissionTemplate, List<String>>> found, Filter filter) {
        return (int) found.stream().filter(e -> fits(filter, e.getValue().size())).count();
    }

    private static boolean fits(Filter filter, int missing) {
        return switch (filter) {
            case READY -> missing == 0;
            case NEAR -> missing > 0 && missing <= NEAR;
            case ALL -> true;
        };
    }

    private Entry entry(MissionTemplate t, List<String> missing) {
        return new Entry(t.key(), t.keyword(), t.org(), t.description(), t.credits(), t.durationSeconds(), t.patients().max(), t.prisoners().max(),
                shortfall.needs(t), missing, t.weather(), catalog.season(t.key()));
    }
}
