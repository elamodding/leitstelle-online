package de.leitstellelive.missions;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog.BuildingType;
import de.leitstellelive.content.Catalog.Extension;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.WeatherService;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.DayNight;
import de.leitstellelive.core.GameEvents.BuildingChanged;
import de.leitstellelive.core.GameEvents.SettingsChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.events.EventService;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.quests.HolidayCalendar;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.DoublePredicate;
import java.util.function.Predicate;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Erzeugt Einsätze. Pro aktivem Spieler gibt es genau einen geplanten Job. Er endet, wenn der Spieler
 * inaktiv wird oder pausiert, und wird bei Aktivität neu angelegt.
 */
@Component
public class MissionGenerator implements JobHandler {

    static final String JOB = "mission.generate";
    private static final int ATTEMPTS = 3;
    /** Ein Krankentransport verlangt diesen Wagen. */
    private static final String TRANSPORT = "KTW";
    private static final long FIRST_MISSION_SECONDS = 15;
    /** So lange nach dem letzten Lebenszeichen gilt jemand als gegangen, kurze Verbindungsabbrüche zählen nicht. */
    private static final long AWAY_SECONDS = 120;

    private record Player(double speed, Instant lastSeen, boolean pauseAway) {
    }

    /** @param station Wache, bei der er entsteht @param possible alle Vorlagen, die gerade in Frage kamen */
    private record Pick(MissionTemplate template, Building station, List<MissionTemplate> possible) {
    }

    /**
     * @param perOrg Zahl der eigenen Fahrzeuge je Organisation
     * @param units   einsatzbereite Fahrzeuge mit ihrer Besatzung
     * @param gains   je Funktion oder Menge die Wechsel auf einen abgestellten Anhänger, die mehr davon bringen
     */
    record Fleet(Map<String, Integer> perOrg, List<RequirementRule.Unit> units, PersonCare.Ability ability, Map<String, List<MissionService.Swap>> gains) {

        private static final String WATER_BONUS = "waterBonus";

        /** Wie gut der Fuhrpark reicht, notfalls mit umgehängten Anhängern. Jedes Zugfahrzeug zieht höchstens einen, jeder Anhänger zählt einmal. */
        List<RequirementRule.Status> evaluate(JsonNode requirements, RequirementRules rules) {
            List<RequirementRule.Status> states = rules.evaluate(requirements, units);
            List<String> lacking = new ArrayList<>(states.stream().filter(s -> s.missing() > 0).map(RequirementRule.Status::key).distinct().toList());
            List<String> keys = new ArrayList<>(states.stream().map(RequirementRule.Status::key).distinct().toList());
            if (keys.contains("water")) {
                keys.add(WATER_BONUS);
            }
            if (lacking.contains("water")) {
                // Erst zum Schluss: Schläuche machen aus dem vorhandenen Löschwasser mehr.
                lacking.add(WATER_BONUS);
            }
            lacking.removeIf(key -> !gains.containsKey(key));
            if (lacking.isEmpty()) {
                return states;
            }
            List<RequirementRule.Unit> current = new ArrayList<>(units);
            Set<Integer> changed = new HashSet<>();
            Map<MissionService.Parked, Integer> used = new HashMap<>();
            Predicate<MissionService.Swap> open = s -> !changed.contains(s.index()) && used.getOrDefault(s.trailer(), 0) < s.trailer().count();
            for (String key : lacking) {
                // Zuerst, wer dabei nichts Verlangtes abhängt. Dafür muss nicht jedes Mal der ganze Fuhrpark durchgerechnet werden.
                long rest = !key.equals(WATER_BONUS) ? missingOf(states, key) : missingOf(states, "water") > 0 ? RequirementRules.MAX_WATER_BONUS : 0;
                if (rest == 0) {
                    continue;
                }
                List<MissionService.Swap> swaps = ordered(key, lacking);
                for (MissionService.Swap swap : swaps) {
                    long more = brings(swap.unit(), key) - brings(units.get(swap.index()), key);
                    if (rest > 0 && open.test(swap) && keys.stream().allMatch(k -> brings(swap.unit(), k) >= brings(units.get(swap.index()), k))) {
                        current.set(swap.index(), swap.unit());
                        changed.add(swap.index());
                        used.merge(swap.trailer(), 1, Integer::sum);
                        rest -= more;
                    }
                }
                states = rules.evaluate(requirements, current);
                for (MissionService.Swap swap : swaps) {
                    if (missingOf(states, key) == 0) {
                        break;
                    }
                    if (open.test(swap)) {
                        current.set(swap.index(), swap.unit());
                        List<RequirementRule.Status> now = rules.evaluate(requirements, current);
                        if (missing(now) < missing(states)) {
                            states = now;
                            changed.add(swap.index());
                            used.merge(swap.trailer(), 1, Integer::sum);
                        } else {
                            current.set(swap.index(), units.get(swap.index()));
                        }
                    }
                }
            }
            return states;
        }

        /** Wer mehrere Lücken auf einmal schließt, kommt zuerst. */
        private List<MissionService.Swap> ordered(String key, List<String> lacking) {
            List<MissionService.Swap> swaps = gains.get(key);
            if (lacking.size() == 1 || swaps.size() == 1) {
                return swaps;
            }
            Map<MissionService.Swap, Long> closes = new IdentityHashMap<>();
            swaps.forEach(s -> closes.put(s, lacking.stream().filter(k -> brings(s.unit(), k) > brings(units.get(s.index()), k)).count()));
            return swaps.stream().sorted(Comparator.comparing((MissionService.Swap s) -> closes.get(s)).reversed()).toList();
        }

        private static long missingOf(List<RequirementRule.Status> states, String key) {
            return states.stream().filter(s -> s.key().equals(key)).mapToLong(RequirementRule.Status::missing).sum();
        }

        /** Fahrzeuge mit weniger Auswahl kommen zuerst dran, sonst nähme ihnen eines mit mehr den einzigen passenden Anhänger. */
        static Map<String, List<MissionService.Swap>> gains(MissionService.Ready ready) {
            Map<Integer, Long> choices = ready.swaps().stream().collect(Collectors.groupingBy(MissionService.Swap::index, Collectors.counting()));
            Map<String, List<MissionService.Swap>> result = new HashMap<>();
            ready.swaps().stream().sorted(Comparator.comparing((MissionService.Swap s) -> choices.get(s.index()))).forEach(swap -> {
                RequirementRule.Unit now = ready.units().get(swap.index());
                JsonNode can = swap.unit().type().capabilities();
                Set<String> keys = new TreeSet<>();
                can.fieldNames().forEachRemaining(keys::add);
                can.path("roles").forEach(r -> keys.add(r.asText()));
                keys.stream().filter(key -> brings(swap.unit(), key) > brings(now, key)).forEach(key -> result.computeIfAbsent(key, k -> new ArrayList<>()).add(swap));
            });
            return result;
        }

        /** Funktion oder Menge wie Strom und Pumpenleistung. */
        private static long brings(RequirementRule.Unit unit, String key) {
            return unit.type().hasRole(key) ? 1 : unit.type().capabilities().path(key).asLong();
        }
    }

    private static long missing(List<RequirementRule.Status> states) {
        return states.stream().mapToLong(RequirementRule.Status::missing).sum();
    }

    /** @param vehicles was zählt  @param swapping auch Anhänger, die der Spieler erst umhängen muss. Disponenten hängen nicht um */
    private record Counted(Predicate<Vehicle> vehicles, boolean swapping) {
        static final Counted ALL = new Counted(v -> true, true);
    }

    private final JdbcClient db;
    private final BuildingService buildings;
    private final VehicleRepository vehicles;
    private final MissionRepository missions;
    private final MissionService missionService;
    private final PersonCare care;
    private final RequirementRules rules;
    private final Json json;
    private final LocationFinder locations;
    private final Catalog catalog;
    private final GameSettings settings;
    private final DayNight dayNight;
    private final JobService jobs;
    private final EventService gameEvents;
    private final WeatherService weather;
    private final OwnTemplates ownTemplates;
    private final HolidayCalendar holidays;

    MissionGenerator(JdbcClient db, BuildingService buildings, VehicleRepository vehicles, MissionRepository missions,
                     MissionService missionService, PersonCare care, RequirementRules rules, Json json,
                     LocationFinder locations, Catalog catalog,
                     GameSettings settings, DayNight dayNight, JobService jobs, EventService gameEvents, WeatherService weather,
                     OwnTemplates ownTemplates, HolidayCalendar holidays) {
        this.holidays = holidays;
        this.ownTemplates = ownTemplates;
        this.weather = weather;
        this.db = db;
        this.buildings = buildings;
        this.vehicles = vehicles;
        this.missions = missions;
        this.missionService = missionService;
        this.care = care;
        this.rules = rules;
        this.json = json;
        this.locations = locations;
        this.catalog = catalog;
        this.settings = settings;
        this.dayNight = dayNight;
        this.jobs = jobs;
        this.gameEvents = gameEvents;
    }

    /** Stellt sicher, dass für einen aktiven Spieler Einsätze entstehen. */
    public void ensureRunning(long userId) {
        jobs.scheduleUnique(JOB, userId, earliest(userId));
    }

    @EventListener
    void onBuilding(BuildingChanged event) {
        ensureRunning(event.userId());
    }

    @EventListener
    void onSettings(SettingsChanged event) {
        ensureRunning(event.userId());
        jobs.pullForward(JOB, event.userId(), earliest(event.userId()));
    }

    /**
     * Kurz nach jetzt, aber nie vor Ablauf des regulären Abstands seit dem letzten Lauf. Sonst ließe sich die
     * Einsatzrate durch Pausieren und Tempowechsel erhöhen.
     */
    private Instant earliest(long userId) {
        Instant soon = Sql.now().plusSeconds(FIRST_MISSION_SECONDS);
        return db.sql("SELECT game_speed, last_generated_at FROM users WHERE id = :id AND last_generated_at IS NOT NULL")
                .param("id", userId)
                .query((rs, i) -> Sql.instant(rs, "last_generated_at").plusMillis(Math.round(
                        1000 * interval(userId) / speed(rs.getDouble(1)))))
                .optional().filter(regular -> regular.isAfter(soon)).orElse(soon);
    }

    /** Mittlerer Abstand neuer Einsätze in Sekunden bei einfacher Geschwindigkeit. */
    private double interval(long userId) {
        return settings.getDouble("missions.intervalSeconds") / dayNight.missionsFactor()
                / gameEvents.rateFactor(() -> positions(
                        buildings.ofUser(userId).stream().filter(b -> b.slots() > 0).toList()));
    }

    /** Gewählte Häufigkeit, begrenzt auf die erlaubte. Während der Pause zählt der normale Abstand. */
    private double speed(double chosen) {
        return chosen == 0 ? 1 : Math.min(chosen, settings.getDouble("game.maxSpeed"));
    }

    /** Eigene fertige Gebäude mit Stellplätzen. Nur bei ihnen entstehen Einsätze. */
    public List<Building> generating(long userId) {
        return generating(userId, buildings.usableBy(userId));
    }

    private static List<Building> generating(long userId, List<Building> all) {
        return all.stream().filter(b -> b.userId() == userId && b.slots() > 0).toList();
    }

    /** So viele Einsätze darf jede Wache zugleich haben: ein Grundwert, einer mehr je volle Zahl an Fahrzeugen und die aus Erweiterungen. */
    public Map<Long, Long> limits(List<Building> stations) {
        if (stations.isEmpty()) {
            return Map.of();
        }
        long base = settings.getLong("missions.perStation");
        long step = settings.getLong("missions.vehiclesPerExtra");
        Map<Long, Long> counts = counts("SELECT building_id, count(*) FROM vehicles WHERE building_id IN (:ids) "
                + "GROUP BY building_id", "ids", stations.stream().map(Building::id).toList());
        return stations.stream().collect(Collectors.toMap(Building::id,
                b -> base + (step == 0 ? 0 : counts.getOrDefault(b.id(), 0L) / step) + built(b).mapToLong(Extension::extraMissions).sum()));
    }

    /** So viele Einsätze darf der Spieler insgesamt noch bekommen: Platz bei seinen Wachen, höchstens bis zu seiner eigenen Grenze. */
    long room(long userId, List<Building> stations) {
        return Math.min(limits(stations).values().stream().mapToLong(l -> l).sum(), ownLimit(userId)) - missions.countOpen(userId);
    }

    /** Selbst gewählte Höchstzahl offener Einsätze. Sie gilt für alles, was von selbst entsteht, auch bei Disponenten und Streifen. */
    private long ownLimit(long userId) {
        return db.sql("SELECT max_open FROM users WHERE id = :id AND max_open > 0").param("id", userId).query(Long.class).optional().orElse(Long.MAX_VALUE);
    }

    /** Fertige Erweiterungen einer Wache. */
    private Stream<Extension> built(Building station) {
        return catalog.buildingType(station.typeId()).extensions().stream().filter(e -> station.extensions().contains(e.key()));
    }

    /**
     * Um so viel weiter weg darf der nächste Einsatz höchstens liegen, mal mehr, mal weniger, sonst lägen fast alle am Rand. Nur für
     * Einsätze der eigenen Organisation: Zu einem Brand mit dem THW müssten sonst auch die Löschfahrzeuge so weit fahren.
     */
    public double extraRadius(Building station, MissionTemplate template) {
        return template.org().equals(catalog.buildingType(station.typeId()).org())
                ? built(station).mapToInt(Extension::extraRadius).sum() * ThreadLocalRandom.current().nextDouble() : 0;
    }

    /** Offene Einsätze je Wache, bei der sie entstanden sind. Laufende Absicherungen zählen wie in {@code countOpen} nicht. */
    public Map<Long, Long> open(long userId) {
        return counts("SELECT building_id, count(*) FROM missions WHERE user_id = :user AND state = 'OPEN' "
                + "AND " + MissionRepository.COUNTED + " AND building_id IS NOT NULL GROUP BY building_id", "user", userId);
    }

    private Map<Long, Long> counts(String sql, String name, Object value) {
        Map<Long, Long> result = new HashMap<>();
        db.sql(sql).param(name, value).query((RowCallbackHandler) rs -> result.put(rs.getLong(1), rs.getLong(2)));
        return result;
    }

    @Override
    public String type() {
        return JOB;
    }

    private Optional<Player> player(long userId) {
        return db.sql("SELECT game_speed, last_seen, pause_away FROM users WHERE id = :id").param("id", userId)
                .query((rs, i) -> new Player(rs.getDouble(1), Sql.instant(rs, "last_seen"), rs.getBoolean(3))).optional();
    }

    /** Ist der Spieler da und nicht in der Pause? Nur dann entstehen Einsätze von selbst. */
    boolean isPlaying(long userId) {
        return player(userId).filter(this::isPlaying).isPresent();
    }

    private boolean isPlaying(Player player) {
        long patience = 60 * settings.getLong("missions.activeMinutes");
        return player.speed > 0 && !player.lastSeen.isBefore(Sql.now().minusSeconds(player.pauseAway ? Math.min(AWAY_SECONDS, patience) : patience));
    }

    @Override
    public Instant run(long userId) {
        Player player = player(userId).filter(this::isPlaying).orElse(null);
        // Krankenhäuser ohne Stellplätze erhöhen weder die Zahl der Einsätze noch ziehen sie welche an.
        List<Building> all = buildings.usableBy(userId);
        List<Building> own = generating(userId, all);
        if (player == null || own.isEmpty()) {
            return null;
        }
        create(userId, all, own, Counted.ALL, Set.of(), random -> random < callShare(userId));
        db.sql("UPDATE users SET last_generated_at = :now WHERE id = :id")
                .param("now", Sql.ts(Sql.now())).param("id", userId).update();
        double seconds = interval(userId) / speed(player.speed)
                * ThreadLocalRandom.current().nextDouble(0.7, 1.3);
        return Sql.now().plusMillis(Math.max(1000, Math.round(seconds * 1000)));
    }

    /** Neuer Einsatz für die Disponenten eines Spielers, der nicht da ist. Notrufe gibt es dabei nicht. Er entsteht bei einer dieser Wachen und passt zu ihren Fahrzeugen. */
    Optional<Long> spawn(long userId, Set<Long> stations, Set<String> orgs) {
        List<Building> all = buildings.usableBy(userId);
        List<Building> own = generating(userId, all).stream().filter(b -> stations.contains(b.id())).toList();
        return own.isEmpty() ? Optional.empty() : create(userId, all, own, new Counted(v -> stations.contains(v.buildingId()) && !v.reserve(), false), orgs, random -> false);
    }

    /** Erzeugt einen Einsatz, wenn eine der Wachen noch einen mehr haben darf. */
    private Optional<Long> create(long userId, List<Building> all, List<Building> own, Counted counts, Set<String> orgs, DoublePredicate asCall) {
        Map<Long, Long> limits = limits(own);
        Map<Long, Long> open = open(userId);
        List<Building> free = own.stream().filter(b -> open.getOrDefault(b.id(), 0L) < limits.get(b.id())).toList();
        // Einsätze ohne bekannte Wache, etwa nach einem Abriss, belegen die freien Plätze.
        long count = missions.countOpen(userId);
        if (count >= ownLimit(userId)) {
            return Optional.empty();
        }
        long unknown = count - open.values().stream().mapToLong(l -> l).sum();
        return unknown < free.stream().mapToLong(b -> limits.get(b.id()) - open.getOrDefault(b.id(), 0L)).sum()
                ? generate(userId, all, own, free, counts, orgs, asCall) : Optional.empty();
    }

    /**
     * @param all alle nutzbaren Gebäude samt denen des Verbunds, sie schalten Vorlagen frei (Krankentransporte brauchen ein Krankenhaus)
     * @param own Gebäude mit Stellplätzen, bei ihnen entstehen Einsätze
     * @param free Teil davon, der noch einen Einsatz mehr haben darf
     * @param counts Fahrzeuge, die den Einsatz schaffen müssen
     * @param orgs nur Einsätze dieser Organisationen, leer = alle
     * @param calls entscheidet über eine Zufallszahl, ob er als Notruf eingeht
     */
    private Optional<Long> generate(long userId, List<Building> all, List<Building> own, List<Building> free, Counted counts, Set<String> orgs, DoublePredicate calls) {
        List<StationProfile> usable = profiles(all);
        // Die zusätzlichen Einsätze eines Events mit Gebiet entstehen nur dort.
        List<Building> around = gameEvents.drawArea(positions(own))
                .map(e -> own.stream().filter(b -> e.covers(b.position())).toList())
                .filter(l -> l.stream().anyMatch(free::contains)).orElse(own);
        boolean strict = around.size() < generating(userId, all).size();
        // Ohne Gewässer in der Nähe gibt es zum Beispiel keinen Bootseinsatz. Dann kommt ein anderer dran.
        // Zuletzt genügt eine Adresse, sonst bekäme eine Flughafenwache ohne Flugplatz in der Nähe nie einen Einsatz.
        // Einmal je Einsatz gewürfelt, sonst drückten Orte, die es hier nicht gibt, den Anteil des Feiertags.
        double roll = ThreadLocalRandom.current().nextDouble(100);
        for (int i = 0; i <= ATTEMPTS; i++) {
            Pick pick = pick(userId, usable, around, strict, free, counts, orgs, roll);
            if (pick == null) {
                return Optional.empty();
            }
            Optional<Long> created = create(userId, pick, calls, i == ATTEMPTS);
            if (created.isPresent()) {
                return created;
            }
        }
        return Optional.empty();
    }

    /**
     * Leer, wenn es bei der gewählten Wache keinen passenden Ort gibt.
     *
     * @param anywhere statt an einem Ort aus der Karte notfalls an einer Adresse
     */
    private Optional<Long> create(long userId, Pick pick, DoublePredicate calls, boolean anywhere) {
        MissionTemplate template = pick.template;
        Building station = pick.station;
        boolean asCall = calls.test(ThreadLocalRandom.current().nextDouble());
        return locations.find(station.position(), settings.getDouble("missions.radiusMeters"), extraRadius(station, template),
                        template.locationTypes(), anywhere)
                .map(l -> missionService.createAt(station.id(), userId, template, l.position(), l.address(),
                        asCall ? EmergencyCalls.options(template, pick.possible) : List.of()));
    }

    /** Anteil der Einsätze, die als Notruf eingehen. */
    private double callShare(long userId) {
        return switch (callMode(userId)) {
            case "ALL" -> 1;
            case "SOME" -> settings.getDouble("calls.share");
            default -> 0;
        };
    }

    /** Bekommt der Spieler überhaupt Notrufe? */
    boolean takesCalls(long userId) {
        return !callMode(userId).equals("NONE");
    }

    /**
     * Die Funktion muss auf dem Server eingeschaltet und vom Spieler gewünscht sein. Während der Einführung für neue
     * Spieler gibt es noch keine Notrufe.
     */
    private String callMode(long userId) {
        if (!settings.getBoolean("feature.emergencyCalls")) {
            return "NONE";
        }
        return db.sql("SELECT CASE WHEN settings_json ->> 'tutorial' = 'true' THEN 'NONE' "
                        + "ELSE coalesce(settings_json ->> 'calls', 'SOME') END FROM users WHERE id = :id")
                .param("id", userId).query(String.class).optional().orElse("NONE");
    }

    /** Vorlagen, die der Spieler ohne Events bekommen kann. */
    public List<MissionTemplate> possible(long userId) {
        List<StationProfile> usable = profiles(buildings.usableBy(userId));
        Fleet fleet = fleet(userId, Counted.ALL);
        return Stream.concat(catalog.missionTemplates().stream(), ownTemplates.of(userId).stream()).filter(t -> isPossible(t, usable, fleet)).toList();
    }

    /** Vorlagen, die gerade wirklich entstehen könnten: Fuhrpark, eine passende eigene Wache und das Wetter dort stimmen. */
    List<MissionTemplate> spawnable(long userId) {
        List<Station> stations = stations(generating(userId));
        Instant now = Sql.now();
        return possible(userId).stream().filter(t -> weight(t) > 0
                && near(t, stations).stream().anyMatch(b -> weather.suits(t, b.position(), now))).toList();
    }

    /** Die Gebäude, an denen das Wetter gerade zur Vorlage passt. */
    List<Building> inSuitableWeather(MissionTemplate template, List<Building> candidates) {
        Instant now = Sql.now();
        return candidates.stream().filter(b -> weather.suits(template, b.position(), now)).toList();
    }

    /** Eigene Gebäude und die des Verbunds mit allem, wofür sie zählen. */
    List<StationProfile> usable(long userId) {
        return profiles(buildings.usableBy(userId));
    }

    Fleet fleet(long userId) {
        return fleet(userId, Counted.ALL);
    }

    /** Vorlagen, die zurzeit bei dieser eigenen Wache entstehen können. */
    public List<MissionTemplate> possibleAt(long userId, Building building) {
        List<Station> stations = stations(generating(userId));
        return possible(userId).stream()
                .filter(t -> near(t, stations).stream().anyMatch(b -> b.id() == building.id())).toList();
    }

    /** Es entsteht nur, was der eigene Fuhrpark zusammen schafft. Zum Beispiel genug Wasser, auf alle Fahrzeuge verteilt. */
    private boolean isPossible(MissionTemplate template, List<StationProfile> usable, Fleet fleet) {
        return StationProfile.isUnlocked(template.unlock(), usable, fleet.perOrg.getOrDefault(template.org(), 0))
                && care.canHandle(fleet.ability, template)
                && missing(fleet.evaluate(json.read(template.requirementsJson(), JsonNode.class), rules)) == 0;
    }

    /** Je Wache die Anhänger, die dort ohne Zugfahrzeug stehen. */
    private Map<Long, List<MissionService.Parked>> parked(long userId) {
        Map<Long, List<MissionService.Parked>> result = new HashMap<>();
        db.sql("SELECT e.building_id, e.type_id, count(*) FROM equipment e JOIN equipment_types t ON t.id = e.type_id WHERE e.user_id = :user AND e.vehicle_id IS NULL AND t.kind = 'TRAILER' "
                        + "GROUP BY e.building_id, e.type_id ORDER BY e.type_id")
                .param("user", userId).query((RowCallbackHandler) rs -> result.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>()).add(new MissionService.Parked(rs.getLong(1), rs.getLong(2), rs.getInt(3))));
        return result;
    }

    private List<StationProfile> profiles(List<Building> list) {
        return list.stream().map(b -> StationProfile.of(b, catalog)).toList();
    }

    /** Freigeschaltet wird nach allen Fahrzeugen, schaffen müssen es die mitgezählten. */
    private Fleet fleet(long userId, Counted counts) {
        List<Vehicle> own = vehicles.ofUser(userId);
        Map<String, Integer> perOrg = new HashMap<>();
        own.forEach(v -> perOrg.merge(catalog.vehicleType(v.typeId()).org(), 1, Integer::sum));
        MissionService.Ready ready = missionService.ready(own.stream().filter(v -> !v.offDuty()).filter(counts.vehicles).toList(), counts.swapping ? parked(userId) : Map.of());
        PersonCare.Ability ability = care.ability(userId, counts.vehicles);
        Set<String> roles = new HashSet<>(ability.roles());
        ready.swaps().forEach(s -> s.unit().type().capabilities().path("roles").forEach(r -> roles.add(r.asText())));
        return new Fleet(perOrg, ready.units(), new PersonCare.Ability(roles, ability.trainings(), ability.cells()), Fleet.gains(ready));
    }

    private static List<LatLon> positions(List<Building> list) {
        return list.stream().map(Building::position).toList();
    }

    /** Wache mit dem, wofür sie bei der Auswahl zählt. */
    private record Station(Building building, StationProfile profile) {
    }

    private List<Station> stations(List<Building> list) {
        return list.stream().map(b -> new Station(b, StationProfile.generating(b, catalog))).toList();
    }

    /** Wachen, bei denen Einsätze dieser Vorlage entstehen. Leer, wenn sich alle auf andere spezialisiert haben. */
    public List<Building> fitting(MissionTemplate template, List<Building> list) {
        return near(template, stations(list));
    }

    /** Wachen, die die Vorlage verlangt. Verlangt sie nur andere Gebäude, passen alle ohne Spezialisierung. */
    private List<Building> near(MissionTemplate template, List<Station> stations) {
        List<Station> near = stations.stream().filter(s -> suits(s, template)).toList();
        // Einsätze am Ufer oder im Gebirge entstehen bei der Wache, die dort liegen muss, nicht bei der Rettungswache.
        Set<String> special = catalog.buildingTypes().stream().filter(t -> t.capacity().terrain() != null
                        && template.locationTypes().contains(t.capacity().terrain())).map(BuildingType::key)
                .collect(Collectors.toSet());
        List<Station> preferred = near.stream().filter(s -> s.profile.types().stream().anyMatch(special::contains)).toList();
        List<Station> result = !preferred.isEmpty() ? preferred : !near.isEmpty() ? near
                : stations.stream().filter(s -> s.building.specialization() == null).toList();
        return result.stream().map(Station::building).toList();
    }

    private boolean fits(MissionTemplate template, List<Station> stations) {
        return template.unlock().path("buildings").isEmpty() && template.unlock().path("anyBuildings").isEmpty() && template.unlock().path("extensions").isEmpty()
                || stations.stream().anyMatch(s -> suits(s, template));
    }

    /**
     * Steht die verlangte Erweiterung an einem Gebäude ohne Stellplätze wie dem Krankenhaus, entsteht der Einsatz bei
     * der Wache, die die Vorlage außerdem nennt.
     */
    private boolean suits(Station station, MissionTemplate template) {
        JsonNode unlock = template.unlock();
        List<String> extensions = StreamSupport.stream(unlock.path("extensions").spliterator(), false).map(JsonNode::asText).toList();
        List<BuildingType> garages = catalog.buildingTypes().stream().filter(t -> t.baseSlots() > 0).toList();
        boolean elsewhere = !extensions.isEmpty() && garages.stream().noneMatch(t -> t.extensions().stream().anyMatch(e -> extensions.contains(e.key())))
                && garages.stream().anyMatch(t -> StationProfile.isNamed(unlock, t.key()));
        return elsewhere ? station.profile.isNamed(unlock) && station.building.slots() > 0
                : station.profile.suits(unlock);
    }

    /**
     * @param usable   alle nutzbaren Gebäude, sie schalten Vorlagen frei
     * @param around   Wachen, bei denen der Einsatz entstehen darf
     * @param strict   nur Vorlagen, zu denen eine dieser Wachen passt
     * @param free     nur Vorlagen, für die eine dieser Wachen in Frage kommt
     * @param counts   Fahrzeuge, die den Einsatz schaffen müssen
     * @param roll     0 bis 100, unter dem Anteil des Feiertags wird es ein Feiertagseinsatz
     */
    private Pick pick(long userId, List<StationProfile> usable, List<Building> around, boolean strict,
                      List<Building> free, Counted counts, Set<String> orgs, double roll) {
        List<Station> stations = stations(around);
        Fleet fleet = fleet(userId, counts);
        Map<String, Integer> boost = new HashMap<>();
        Stream.concat(catalog.missionTemplates().stream(), catalog.seasonalTemplates().stream()).forEach(t -> {
            int factor = gameEvents.templateFactor(t.key(), positions(near(t, stations)));
            if (factor > 0) {
                boost.put(t.key(), factor);
            }
        });
        // Saisonale Vorlagen kommen nur vor, solange ein Event sie nennt oder ihr Feiertag läuft.
        HolidayCalendar.Missions holiday = holidays.missions().orElse(null);
        Set<String> festive = holiday == null ? Set.of()
                : catalog.seasonalTemplates(holiday.season()).stream().map(MissionTemplate::key).collect(Collectors.toSet());
        List<MissionTemplate> unlocked = new ArrayList<>();
        Map<Building, Map<MissionTemplate, Double>> perStation = new LinkedHashMap<>();
        Instant now = Sql.now();
        Stream.of(catalog.missionTemplates().stream(), ownTemplates.of(userId).stream(), catalog.seasonalTemplates().stream().filter(t -> boost.containsKey(t.key()) || festive.contains(t.key())))
                .flatMap(s -> s).filter(t -> weight(t) > 0 && (orgs.isEmpty() || orgs.contains(t.org())) && isPossible(t, usable, fleet) && (!strict || fits(t, stations))).forEach(t -> {
                    List<Building> near = near(t, stations).stream().filter(free::contains).filter(b -> weather.suits(t, b.position(), now)).toList();
                    if (!near.isEmpty()) {
                        unlocked.add(t);
                    }
                    near.forEach(b -> perStation.computeIfAbsent(b, k -> new LinkedHashMap<>()).put(t, weight(t)
                            * (boost.containsKey(t.key()) && gameEvents.isBoosted(t.key(), b.position()) ? boost.get(t.key()) : 1)));
                });
        // Der Feiertag bekommt genau seinen Anteil, egal wie viele gewöhnliche Vorlagen es gibt und was ein Event nennt.
        // Passt nur eine der beiden Sorten zum Fuhrpark, kommt immer sie.
        if (!festive.isEmpty()) {
            Set<Boolean> kinds = perStation.values().stream().flatMap(m -> m.keySet().stream()).map(t -> festive.contains(t.key())).collect(Collectors.toSet());
            boolean special = kinds.contains(true) && (kinds.size() == 1 || roll < holiday.percent());
            perStation.values().forEach(m -> m.keySet().removeIf(t -> special != festive.contains(t.key())));
            perStation.values().removeIf(Map::isEmpty);
        }
        // Erst die Wache, dann der Einsatz: Sonst bekämen Wachen mit vielen verschiedenen Einsätzen fast alle. Wo ein Event
        // etwas häufiger macht, entsteht entsprechend mehr.
        Map<Building, Double> shares = new LinkedHashMap<>();
        perStation.forEach((station, templates) -> shares.put(station, templates.values().stream().mapToDouble(w -> w).sum()
                / templates.keySet().stream().mapToDouble(this::weight).sum()));
        Building station = draw(shares);
        MissionTemplate template = station == null ? null : draw(perStation.get(station));
        return template == null ? null : new Pick(template, station, unlocked);
    }

    /** Häufigkeit nach Wetter und Art. Krankentransporte und Absicherungen gehören zum Alltag, Einsätze aus der Galerie will man auch sehen. */
    private double weight(MissionTemplate template) {
        double kind = template.procedure() == Catalog.Procedure.GUARD ? settings.getDouble("guard.missionFactor")
                : TRANSPORT.equals(template.patients().role()) ? settings.getDouble("transport.missionFactor") : 1;
        double wanted = template.id() == 0 ? settings.getDouble("ownMissions.missionFactor") : 1;
        return template.weight() * weather.missionFactor(template) * kind * wanted;
    }

    /** Zieht nach Gewicht, {@code null} ohne Auswahl. */
    private static <T> T draw(Map<T, Double> weights) {
        double total = weights.values().stream().mapToDouble(w -> w).sum();
        if (!(total > 0)) {
            return null;
        }
        double ticket = ThreadLocalRandom.current().nextDouble(total);
        T last = null;
        for (Map.Entry<T, Double> entry : weights.entrySet()) {
            last = entry.getKey();
            ticket -= entry.getValue();
            if (ticket < 0) {
                break;
            }
        }
        return last;
    }
}
