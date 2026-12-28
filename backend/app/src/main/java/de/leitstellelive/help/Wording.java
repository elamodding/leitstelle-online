package de.leitstellelive.help;

import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.BuildingType;
import de.leitstellelive.content.Catalog.Care;
import de.leitstellelive.content.Catalog.Clinic;
import de.leitstellelive.content.Catalog.Control;
import de.leitstellelive.content.Catalog.EquipmentType;
import de.leitstellelive.content.Catalog.Extension;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog.Training;
import de.leitstellelive.content.Organization;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.economy.Prices;
import de.leitstellelive.staff.CourseService;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/** Inhalte des Spiels in Worten, mit den Preisen und Zeiten, die gerade gelten. */
@Component
public class Wording {

    private final Catalog catalog;
    private final Prices prices;
    private final GameSettings settings;

    Wording(Catalog catalog, Prices prices, GameSettings settings) {
        this.catalog = catalog;
        this.prices = prices;
        this.settings = settings;
    }

    public Names names() {
        return new Names(catalog);
    }

    /** Vergütung ohne Zuschläge. */
    public long credits(MissionTemplate template) {
        return Math.round(template.credits() * settings.getDouble("economy.missionCreditsFactor"));
    }

    /** Dauer eines Lehrgangs ohne Booster. */
    public String courseTime(Training training) {
        return minutes(courseMinutes(training));
    }

    public double courseMinutes(Training training) {
        return CourseService.length(training.durationMinutes() * settings.getDouble("trainings.durationFactor")) / 60_000.0;
    }

    /** Was eine Erweiterung kostet und bringt, je Punkt ein Satz. */
    public Stream<String> extension(Extension e, Names names) {
        return Stream.of("Preis " + credits(prices.building(e.cost())), "Bauzeit " + buildTime(e.minutes()), e.slots() > 0 ? "Bringt " + e.slots() + " Stellplätze" : "",
                e.series() == null ? "" : "Steht im Ausbau als Stufe im Block „" + e.series() + "“",
                e.refitPlaces() > 0 ? "Rüstet " + e.refitPlaces() + " Fahrzeug der Feuerwehr zugleich um" : "",
                e.care() == Care.HOSES ? "Eigene Feuerwehreinsätze in der Umgebung gehen schneller" : e.care() == Care.BREATHING ? "Eigene Feuerwehreinsätze in der Umgebung bringen mehr Credits" : "",
                e.clinic() == null ? "" : clinic(e.clinic()), e.control() == null ? "" : control(e.control()),
                e.minBeds() > 0 ? "Braucht mindestens " + e.minBeds() + " Betten im Haus" : "", e.perBuildings() > 1 ? "Geht nur in jedem " + e.perBuildings() + ". eigenen Gebäude dieser Art" : "",
                e.helipad() ? "Landeplatz: Rettungshubschrauber können Patienten herbringen" : "",
                e.atBuild() ? "Nur beim Bau einer neuen Wache wählbar, nicht im Ausbau" : "",
                e.requires().isEmpty() ? "" : "Braucht vorher: " + e.requires().stream().map(names::extension).distinct().collect(Collectors.joining(", ")),
                e.unlocks().isEmpty() ? "" : "Schaltet frei: " + e.unlocks().stream().map(names::goods).distinct().collect(Collectors.joining(", ")));
    }

    private static String clinic(Clinic c) {
        return "Klinikbetrieb: " + Stream.concat(c.stations().entrySet().stream().map(s -> s.getKey().label() + " +" + s.getValue()),
                Stream.of(c.ambulances() > 0 ? c.ambulances() + " Krankenwagen für Verlegungen" : "", c.speed() > 0 ? "Behandlung " + c.speed() + " Prozent schneller" : "",
                        c.walkIns() > 0 ? c.walkIns() + " Prozent mehr Patienten, die von selbst kommen" : "")).filter(t -> !t.isEmpty()).collect(Collectors.joining(", "));
    }

    private static String control(Control c) {
        return "Leitstelle: " + Stream.of(c.desks() > 0 ? c.desks() + " Arbeitsplätze mehr für Disponenten" : "", c.perDay() > 0 ? "jeder Disponent schafft " + c.perDay() + " Einsätze mehr am Tag" : "",
                c.speed() > 0 ? "Pause zwischen zwei Einsätzen " + c.speed() + " Prozent kürzer" : "", c.credits() > 0 ? c.credits() + " Prozentpunkte mehr von den Credits" : "",
                c.training() > 0 ? "Ausbildung " + c.training() + " Prozent kürzer" : "", c.courses() ? "Fachlehrgänge für Disponenten" : "",
                c.turnout() > 0 ? "hauptamtliche Wachen rücken " + c.turnout() + " Prozent schneller aus" : "").filter(t -> !t.isEmpty()).collect(Collectors.joining(", "));
    }

    public static String kind(EquipmentType e) {
        return switch (e.kind()) {
            case TRAILER -> "Anhänger";
            case CONTAINER -> "Abrollbehälter";
            case MODULE -> "Rollcontainer";
        };
    }

    public static String org(String key) {
        return Stream.of(Organization.values()).filter(o -> o.key().equals(key)).map(Organization::label).findFirst().orElse("");
    }

    public static String credits(long amount) {
        return NumberFormat.getInstance(Locale.GERMANY).format(amount) + " Credits";
    }

    /** Bauzeit nach den Einstellungen. */
    public String buildTime(int minutes) {
        return minutes(buildMinutes(minutes));
    }

    public double buildMinutes(int minutes) {
        return Math.min(minutes * settings.getDouble("construction.timeFactor"), settings.getLong("construction.maxHours") * 60);
    }

    public static String minutes(double minutes) {
        return minutes < 60 ? Math.round(minutes) + " Minuten" : NumberFormat.getInstance(Locale.GERMANY).format(Math.round(minutes / 6.0) / 10.0) + " Stunden";
    }

    /** Namen zu Schlüsseln und wo es etwas zu kaufen gibt. */
    public static class Names {

        private final Map<String, String> buildings = new HashMap<>();
        private final Map<String, String> extensions = new HashMap<>();
        private final Map<String, String> goods = new HashMap<>();
        /** Gebäude und Ware, dazu die Erweiterungen, von denen eine nötig ist. */
        private final Map<String, List<String>> unlocking = new HashMap<>();

        Names(Catalog catalog) {
            catalog.vehicleTypes().forEach(v -> goods.put(v.key(), v.shortName()));
            catalog.equipmentTypes().forEach(e -> goods.put(e.key(), e.shortName()));
            for (BuildingType b : catalog.buildingTypes()) {
                buildings.put(b.key(), b.name());
                for (Extension e : b.extensions()) {
                    extensions.put(e.key(), e.name());
                    e.unlocks().forEach(u -> unlocking.computeIfAbsent(b.key() + "|" + u, k -> new ArrayList<>()).add(e.name()));
                }
            }
        }

        public String building(String key) {
            return buildings.getOrDefault(key, key);
        }

        public String extension(String key) {
            return extensions.getOrDefault(key, key);
        }

        public String goods(String key) {
            return goods.getOrDefault(key, key);
        }

        public String places(String key, List<String> allowed) {
            return allowed.isEmpty() ? "" : "Zu kaufen in: " + allowed.stream().map(b -> {
                List<String> needed = unlocking.get(b + "|" + key);
                return building(b) + (needed == null ? "" : " mit Erweiterung " + needed.stream().distinct().collect(Collectors.joining(" oder ")));
            }).collect(Collectors.joining("; "));
        }
    }
}
