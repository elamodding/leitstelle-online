package de.leitstellelive.vehicles;

import com.fasterxml.jackson.core.type.TypeReference;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.Extension;
import de.leitstellelive.content.Catalog.Refit;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.ConstructionFinished;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.economy.Prices;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.routing.Route;
import de.leitstellelive.staff.PersonnelService;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Das Feuerwehrtechnische Zentrum rüstet Fahrzeuge der Feuerwehr um, so weit der Spieler will und der Fahrzeugtyp es zulässt. Das Fahrzeug
 * fährt dafür in die Werkstatt, bleibt dort je nach Umfang und fährt wieder heim, die ganze Zeit im Status 6.
 */
@Service
public class RefitService implements JobHandler {

    /**
     * @param base ab Werk, beim Tempo in Prozent
     * @param now  schon so viel Prozent mehr
     * @param max  so viel Prozent mehr sind bei diesem Fahrzeugtyp möglich
     * @param rate Prozent des Fahrzeugpreises für die ersten 10 Prozent mehr
     */
    public record Option(Refit kind, String label, long base, int now, int max, double rate) {
    }

    /**
     * @param startedAt Ankunft in der Werkstatt, bei der Anfahrt die geplante
     * @param driving   noch unterwegs dorthin
     * @param refund    so viel gibt es bei einem Abbruch zurück
     */
    public record Running(Map<Refit, Integer> targets, Instant startedAt, Instant endsAt, String workshop, boolean driving, long refund) {
    }

    /**
     * @param price       Preis des Fahrzeugs, nach dem sich alles richtet
     * @param minutesPer10 Minuten in der Werkstatt je 10 Prozent mehr
     * @param places      Arbeitsplätze in allen eigenen Zentren
     * @param freeAt      wann der nächste frei wird, {@code null} wenn einer frei ist oder es keine gibt
     * @param reason      warum gerade nichts geht, sonst {@code null}
     */
    public record Overview(List<Option> options, long price, long minutesPer10, long minMinutes, long maxMinutes, Running running, int places, int used,
                           Instant freeAt, String reason) {
    }

    private record Row(long vehicleId, long buildingId, Map<Refit, Integer> targets, long cost, Instant startedAt, Instant endsAt) {
    }

    private static final String JOB = "refit.finish";
    private static final String ORG = "fire";
    private static final TypeReference<Map<Refit, Integer>> TARGETS = new TypeReference<>() {
    };

    private final JdbcClient db;
    private final VehicleRepository vehicles;
    private final VehicleService vehicleService;
    private final BuildingService buildings;
    private final PersonnelService personnel;
    private final Catalog catalog;
    private final Prices prices;
    private final EconomyService economy;
    private final GameSettings settings;
    private final JobService jobs;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transactions;
    private final Journeys journeys;
    private final Json json;

    RefitService(JdbcClient db, VehicleRepository vehicles, VehicleService vehicleService, BuildingService buildings, PersonnelService personnel, Catalog catalog,
                 Prices prices, EconomyService economy, GameSettings settings, JobService jobs, ApplicationEventPublisher events, TransactionTemplate transactions,
                 Journeys journeys, Json json) {
        this.journeys = journeys;
        this.json = json;
        this.db = db;
        this.vehicles = vehicles;
        this.vehicleService = vehicleService;
        this.buildings = buildings;
        this.personnel = personnel;
        this.catalog = catalog;
        this.prices = prices;
        this.economy = economy;
        this.settings = settings;
        this.jobs = jobs;
        this.events = events;
        this.transactions = transactions;
    }

    /** Was sich an diesem Fahrzeug verbessern lässt. Ohne Umrüstungen ist die Liste leer. */
    public Overview of(long userId, long vehicleId) {
        Vehicle vehicle = own(userId, vehicleId);
        VehicleType type = catalog.vehicleType(vehicle.typeId(), vehicle.drone());
        List<Option> options = !suits(type) ? List.of() : Arrays.stream(Refit.values()).filter(r -> r.value(type) > 0).map(r -> option(vehicle, type, r)).toList();
        List<Building> workshops = workshops(userId);
        int places = workshops.stream().mapToInt(this::places).sum();
        List<Row> rows = rows("user_id", userId);
        // Je Zentrum zählen nur die eigenen Plätze, frei ist aber, sobald irgendwo einer frei ist.
        boolean free = workshops.stream().anyMatch(w -> rows.stream().filter(r -> r.buildingId == w.id()).count() < places(w));
        Running running = rows.stream().filter(r -> r.vehicleId == vehicleId).findFirst().map(r -> new Running(r.targets, r.startedAt, r.endsAt,
                buildings.find(r.buildingId).map(Building::name).orElse(""), vehicle.arriveAt() != null, r.cost)).orElse(null);
        String reason = !settings.getBoolean("feature.refits") ? "Das Umrüsten ist derzeit abgeschaltet."
                : places == 0 ? "Dafür brauchst du ein Feuerwehrtechnisches Zentrum mit Fahrzeugwerkstatt."
                : !vehicle.atStation() ? "Das geht nur, wenn das Fahrzeug auf seiner Wache steht."
                : !free ? "Alle Arbeitsplätze in der Werkstatt sind belegt." : null;
        return new Overview(options, prices.vehicle(type.cost()), settings.getLong("refit.minutesPer10"), settings.getLong("refit.minMinutes"),
                settings.getLong("refit.maxMinutes"), running, places, rows.size(),
                free || places == 0 ? null : rows.stream().map(Row::endsAt).min(Comparator.naturalOrder()).orElse(null), reason);
    }

    private Option option(Vehicle vehicle, VehicleType type, Refit kind) {
        return new Option(kind, kind.label(), kind.value(type), vehicle.refits().getOrDefault(kind, 0), catalog.mostRefit(type, kind),
                settings.getDouble("refit.cost" + kind.suffix()));
    }

    /** Jedes weitere Prozent ist aufwendiger als das davor. Der Browser rechnet in {@code lib/refit.ts} genauso. */
    static long cost(long price, double rate, int from, int to) {
        return Math.round(price * rate * (to * to - from * from) / 10_000);
    }

    /** So lange steht das Fahrzeug für so viele Prozentpunkte in der Werkstatt. */
    private long minutes(int points) {
        long minutes = Math.round(settings.getLong("refit.minutesPer10") * points / 10.0);
        return Math.min(settings.getLong("refit.maxMinutes"), Math.max(settings.getLong("refit.minMinutes"), minutes));
    }

    static boolean suits(VehicleType type) {
        return type.isRefittable();
    }

    /**
     * Schickt das Fahrzeug in die nächste Werkstatt mit freiem Platz.
     *
     * @param targets so viel Prozent mehr als ab Werk soll es danach sein
     * @param cost    Preis, den der Spieler gesehen und bestätigt hat
     */
    public Overview start(long userId, long vehicleId, Map<Refit, Integer> targets, long cost) {
        if (!settings.getBoolean("feature.refits")) {
            throw ApiException.conflict("Das Umrüsten ist derzeit abgeschaltet.");
        }
        Vehicle known = own(userId, vehicleId);
        requireReady(known);
        Building workshop = workshops(userId).stream().filter(w -> free(w, rows("user_id", userId)))
                .min(Comparator.comparingDouble(w -> Traffic.distance(known.position(), w.position()))).orElseThrow(() -> ApiException.conflict(workshops(userId).isEmpty()
                        ? "Dafür brauchst du ein Feuerwehrtechnisches Zentrum mit Fahrzeugwerkstatt." : "Alle Arbeitsplätze in der Werkstatt sind belegt."));
        boolean here = workshop.id() == known.buildingId();
        // Eine Route zu berechnen dauert, deshalb vor den Sperren.
        Route route = here ? null : journeys.route(userId, catalog.typeOf(known), known.position(), workshop.position(), false)
                .orElseThrow(() -> ApiException.conflict("Von dieser Wache führt keine Straße zu deinem Feuerwehrtechnischen Zentrum."));
        transactions.executeWithoutResult(status -> depart(userId, known, workshop.id(), route, targets, cost));
        return of(userId, vehicleId);
    }

    private static void requireReady(Vehicle vehicle) {
        if (vehicle.refitUntil() != null) {
            throw ApiException.conflict("Dieses Fahrzeug wird schon umgerüstet.");
        }
        if (!vehicle.atStation()) {
            throw ApiException.conflict("Das geht nur, wenn das Fahrzeug auf seiner Wache steht.");
        }
        if (vehicle.restocking()) {
            throw ApiException.conflict("An diesem Fahrzeug wird gerade gearbeitet. Versuche es, wenn es wieder einsatzbereit ist.");
        }
    }

    private boolean free(Building workshop, List<Row> rows) {
        return rows.stream().filter(r -> r.buildingId == workshop.id()).count() < places(workshop);
    }

    private void depart(long userId, Vehicle known, long workshopId, Route route, Map<Refit, Integer> targets, long cost) {
        LongStream.of(known.buildingId(), workshopId).sorted().distinct().forEach(buildings::lock);
        Vehicle vehicle = vehicles.lock(known.id()).filter(v -> v.userId() == userId && v.buildingId() == known.buildingId())
                .orElseThrow(() -> ApiException.conflict("Das Fahrzeug steht nicht mehr auf dieser Wache."));
        requireReady(vehicle);
        if (!vehicle.position().equals(known.position())) {
            throw ApiException.conflict("Die Wache wurde gerade verschoben. Versuch es noch einmal.");
        }
        vehicleService.requireNotLent(vehicle.id());
        // Unter der Sperre noch einmal lesen: Eine Werkstatt kann gerade zurückgebaut oder belegt worden sein.
        if (workshops(userId).stream().noneMatch(w -> w.id() == workshopId && free(w, rows("user_id", userId)))) {
            throw ApiException.conflict("Der Arbeitsplatz in der Werkstatt ist gerade weg. Versuch es noch einmal.");
        }
        VehicleType type = catalog.vehicleType(vehicle.typeId(), vehicle.drone());
        Map<Refit, Integer> wanted = checked(vehicle, type, targets);
        long price = prices.vehicle(type.cost());
        long total = 0;
        int points = 0;
        for (Map.Entry<Refit, Integer> e : wanted.entrySet()) {
            int before = vehicle.refits().getOrDefault(e.getKey(), 0);
            total += cost(price, settings.getDouble("refit.cost" + e.getKey().suffix()), before, e.getValue());
            points += e.getValue() - before;
        }
        if (total != cost) {
            throw ApiException.conflict("Der Preis hat sich geändert. Bitte sieh ihn dir noch einmal an.");
        }
        Instant now = Sql.now();
        Instant arrive = route == null ? now : now.plusMillis(route.timeMs());
        Instant end = arrive.plus(Duration.ofMinutes(minutes(points)));
        db.sql("INSERT INTO refits (vehicle_id, user_id, building_id, targets_json, cost, started_at, ends_at) VALUES (:vehicle, :user, :building, :targets::jsonb, :cost, :start, :end)")
                .param("vehicle", vehicle.id()).param("user", userId).param("building", workshopId).param("targets", json.write(wanted))
                .param("cost", cost).param("start", Sql.ts(arrive)).param("end", Sql.ts(end)).update();
        jobs.replaceUnique(JOB, vehicle.id(), end);
        if (route == null) {
            ready(vehicle);
        } else {
            vehicles.update(vehicle, 6, null, vehicle.position(), route, now, arrive);
            vehicles.setSchoolTrip(vehicle.id(), true, null);
            if (buildings.find(vehicle.buildingId()).orElseThrow().volunteer()) {
                // Ehrenamtliche fahren nicht mit, sonst fehlten sie auf der Wache oder säßen in zwei Fahrzeugen. Die Werkstatt holt es ab.
                vehicles.setCrew(vehicle.id(), 0, Map.of(), 6);
            }
            jobs.schedule(VehicleService.ARRIVE_JOB, vehicle.id(), arrive);
            events.publishEvent(new VehicleChanged(userId, vehicle.id()));
        }
        if (cost > 0) {
            economy.book(userId, -cost, title(wanted) + ": " + vehicle.callsign(), "refit", vehicle.id());
        }
        buildings.requireFirstVehicleAffordable(userId);
    }

    /** Nur was wirklich mehr wird, geordnet. */
    private Map<Refit, Integer> checked(Vehicle vehicle, VehicleType type, Map<Refit, Integer> targets) {
        Map<Refit, Integer> result = new EnumMap<>(Refit.class);
        targets.forEach((kind, percent) -> {
            int now = vehicle.refits().getOrDefault(kind, 0);
            if (percent == null || percent == now) {
                return;
            }
            if (!suits(type) || kind.value(type) == 0) {
                throw ApiException.badRequest(kind.label() + " lässt sich an diesem Fahrzeug nicht umrüsten.");
            }
            if (percent < now) {
                throw ApiException.badRequest(kind.label() + ": Zurückbauen geht nicht.");
            }
            if (percent > catalog.mostRefit(type, kind)) {
                throw ApiException.badRequest(kind.label() + ": Bei diesem Fahrzeug gehen höchstens " + catalog.mostRefit(type, kind) + " Prozent mehr.");
            }
            result.put(kind, percent);
        });
        if (result.isEmpty()) {
            throw ApiException.badRequest("Stell zuerst ein, was sich ändern soll.");
        }
        return result;
    }

    /**
     * Das Fahrzeug ist an der Werkstatt, ab jetzt läuft die Arbeit.
     *
     * @return ob es überhaupt dorthin wollte
     */
    public boolean arrive(Vehicle known) {
        return Boolean.TRUE.equals(transactions.execute(status -> {
            Vehicle vehicle = vehicles.lock(known.id()).orElseThrow();
            Row row = rows("vehicle_id", vehicle.id()).stream().findFirst().orElse(null);
            if (row == null) {
                return false;
            }
            if (vehicle.arriveAt() == null || vehicle.arriveAt().isAfter(Sql.now())) {
                return true;
            }
            vehicles.update(vehicle, 6, null, vehicle.positionAt(vehicle.arriveAt()), null, null, null);
            Instant now = Sql.now();
            Instant end = now.plus(Duration.between(row.startedAt, row.endsAt));
            db.sql("UPDATE refits SET started_at = :now, ends_at = :end WHERE vehicle_id = :id").param("now", Sql.ts(now)).param("end", Sql.ts(end))
                    .param("id", vehicle.id()).update();
            jobs.replaceUnique(JOB, vehicle.id(), end);
            events.publishEvent(new VehicleChanged(vehicle.userId(), vehicle.id()));
            return true;
        }));
    }

    /** Bricht die Arbeit ab, auch schon auf der Anfahrt. Das Geld gibt es ganz zurück, das Fahrzeug fährt heim. */
    @Transactional
    public Overview cancel(long userId, long vehicleId) {
        Vehicle vehicle = lock(own(userId, vehicleId));
        // Bis zur Sperre kann es im Verbund verkauft worden sein.
        own(userId, vehicleId);
        Row row = rows("vehicle_id", vehicleId).stream().findFirst().orElseThrow(() -> ApiException.conflict("Dieses Fahrzeug wird gerade nicht umgerüstet."));
        delete(vehicleId);
        finished(vehicle);
        if (row.cost > 0) {
            economy.book(userId, row.cost, "Abgebrochen: " + title(row.targets) + ", " + vehicle.callsign(), "refit", vehicleId);
        }
        return of(userId, vehicleId);
    }

    /** Setzt die Prozente ohne Bezahlung (Admin-Bereich). Eine laufende Umrüstung endet ohne Erstattung. */
    @Transactional
    public Vehicle set(long vehicleId, Map<Refit, Integer> percents) {
        Vehicle vehicle = lock(vehicles.find(vehicleId).orElseThrow(() -> ApiException.notFound("Fahrzeug nicht gefunden.")));
        VehicleType type = catalog.vehicleType(vehicle.typeId(), vehicle.drone());
        Map<Refit, Integer> result = new EnumMap<>(Refit.class);
        percents.forEach((kind, percent) -> {
            if (percent == null || percent < 0) {
                throw ApiException.badRequest("Weniger als ab Werk geht nicht.");
            }
            if (percent > 0) {
                int most = suits(type) ? catalog.mostRefit(type, kind) : 0;
                if (percent > Math.max(most, vehicle.refits().getOrDefault(kind, 0))) {
                    throw ApiException.badRequest(most == 0 ? kind.label() + " lässt sich an diesem Fahrzeug nicht umrüsten."
                            : kind.label() + ": Bei diesem Fahrzeug gehen höchstens " + most + " Prozent mehr.");
                }
                result.put(kind, percent);
            }
        });
        delete(vehicleId);
        vehicles.setRefits(vehicleId, result);
        finished(vehicle);
        return vehicles.find(vehicleId).orElseThrow();
    }

    @Override
    public String type() {
        return JOB;
    }

    @Override
    public Instant run(long vehicleId) {
        return transactions.execute(status -> {
            Vehicle known = vehicles.find(vehicleId).orElse(null);
            if (known == null) {
                return null;
            }
            Vehicle vehicle = lock(known);
            Row row = rows("vehicle_id", vehicleId).stream().findFirst().orElse(null);
            if (row == null) {
                // Die Werkstatt gibt es nicht mehr, das Fahrzeug soll trotzdem wieder fahren.
                finished(vehicle);
                return null;
            }
            if (row.endsAt.isAfter(Sql.now())) {
                return row.endsAt;
            }
            if (vehicle.arriveAt() != null) {
                // Die Ankunft verspätet sich, sie setzt das Ende neu.
                return Sql.now().plusSeconds(60);
            }
            Map<Refit, Integer> refits = new EnumMap<>(Refit.class);
            refits.putAll(vehicle.refits());
            row.targets.forEach((kind, percent) -> refits.merge(kind, percent, Math::max));
            delete(vehicleId);
            vehicles.setRefits(vehicleId, refits);
            finished(vehicle);
            events.publishEvent(new ConstructionFinished(vehicle.userId(), vehicle.buildingId(), vehicle.callsign(), title(row.targets)));
            return null;
        });
    }

    /** Status 2 oder 6, je nachdem, ob noch daran gearbeitet wird. */
    private void ready(Vehicle vehicle) {
        personnel.refresh(vehicle.id());
        events.publishEvent(new VehicleChanged(vehicle.userId(), vehicle.id()));
    }

    /** Fährt heim. Steht es schon auf der Wache, hat es während der Arbeit niemand neu besetzt, vielleicht ist inzwischen jemand Passendes frei. */
    private void finished(Vehicle vehicle) {
        if (vehicle.schoolTrip()) {
            if (vehicle.courseId() == null) {
                vehicleService.leaveSchool(vehicle.id(), Sql.now(), 0);
            }
            return;
        }
        ready(vehicle);
        personnel.crewWaiting(vehicle.buildingId());
    }

    private Vehicle lock(Vehicle known) {
        buildings.lock(known.buildingId());
        return vehicles.lock(known.id()).orElseThrow(() -> ApiException.notFound("Fahrzeug nicht gefunden."));
    }

    private void delete(long vehicleId) {
        db.sql("DELETE FROM refits WHERE vehicle_id = :id").param("id", vehicleId).update();
        jobs.cancelUnique(JOB, vehicleId);
    }

    private static String title(Map<Refit, Integer> targets) {
        return "Umrüstung " + targets.entrySet().stream().map(e -> e.getKey().label() + " +" + e.getValue() + " %").collect(Collectors.joining(", "));
    }

    private Vehicle own(long userId, long vehicleId) {
        return vehicles.find(vehicleId).filter(v -> v.userId() == userId).orElseThrow(() -> ApiException.notFound("Fahrzeug nicht gefunden."));
    }

    private List<Building> workshops(long userId) {
        return buildings.ofUser(userId).stream().filter(b -> places(b) > 0).toList();
    }

    private int places(Building building) {
        return building.unfinished() ? 0 : catalog.buildingType(building.typeId()).extensions().stream().filter(e -> building.extensions().contains(e.key()))
                .mapToInt(Extension::refitPlaces).sum();
    }

    /** @param column nur feste Namen aus dieser Klasse */
    private List<Row> rows(String column, long id) {
        return db.sql("SELECT vehicle_id, building_id, targets_json, cost, started_at, ends_at FROM refits WHERE " + column + " = :id ORDER BY ends_at").param("id", id)
                .query((rs, i) -> new Row(rs.getLong("vehicle_id"), rs.getLong("building_id"), json.read(rs.getString("targets_json"), TARGETS),
                        rs.getLong("cost"), Sql.instant(rs, "started_at"), Sql.instant(rs, "ends_at"))).list();
    }
}
