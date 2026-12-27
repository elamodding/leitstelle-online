package de.leitstellelive.vehicles;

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
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.economy.Prices;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.staff.PersonnelService;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.LongStream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Das Feuerwehrtechnische Zentrum rüstet Fahrzeuge der Feuerwehr in Stufen um. Seine Leute kommen dafür zur Wache: Das Fahrzeug bleibt dort
 * und ist so lange im Status 6.
 */
@Service
public class RefitService implements JobHandler {

    /**
     * @param level  jetzige Stufe
     * @param now    jetziger Wert, beim Tempo in Prozent
     * @param next   Wert nach der nächsten Stufe, {@code null} auf der höchsten
     * @param cost   Preis der nächsten Stufe
     */
    public record Option(Refit kind, String label, int level, int max, long now, Long next, long cost, long minutes) {
    }

    /** @param refund so viel gibt es bei einem Abbruch zurück */
    public record Running(Refit kind, int level, Instant startedAt, Instant endsAt, String workshop, long refund) {
    }

    /**
     * @param places Arbeitsplätze in allen eigenen Zentren
     * @param freeAt wann der nächste frei wird, {@code null} wenn einer frei ist oder es keine gibt
     * @param reason warum gerade nichts geht, sonst {@code null}
     */
    public record Overview(List<Option> options, Running running, int places, int used, Instant freeAt, String reason) {
    }

    private record Row(long vehicleId, long userId, long buildingId, Refit kind, int level, long cost, Instant startedAt, Instant endsAt) {
    }

    private static final String JOB = "refit.finish";
    private static final String ORG = "fire";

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

    RefitService(JdbcClient db, VehicleRepository vehicles, VehicleService vehicleService, BuildingService buildings, PersonnelService personnel, Catalog catalog,
                 Prices prices, EconomyService economy, GameSettings settings, JobService jobs, ApplicationEventPublisher events, TransactionTemplate transactions) {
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
        Running running = rows.stream().filter(r -> r.vehicleId == vehicleId).findFirst().map(r -> new Running(r.kind, r.level, r.startedAt, r.endsAt,
                buildings.find(r.buildingId).map(Building::name).orElse(""), r.cost)).orElse(null);
        String reason = !settings.getBoolean("feature.refits") ? "Das Umrüsten ist derzeit abgeschaltet."
                : places == 0 ? "Dafür brauchst du ein Feuerwehrtechnisches Zentrum mit Fahrzeugwerkstatt."
                : !vehicle.atStation() ? "Das geht nur, wenn das Fahrzeug auf seiner Wache steht."
                : !free ? "Alle Arbeitsplätze in der Werkstatt sind belegt." : null;
        return new Overview(options, running, places, rows.size(),
                free || places == 0 ? null : rows.stream().map(Row::endsAt).min(Comparator.naturalOrder()).orElse(null), reason);
    }

    private Option option(Vehicle vehicle, VehicleType type, Refit kind) {
        int level = vehicle.refits().getOrDefault(kind, 0);
        int max = (int) settings.getLong("refit.levels");
        // Jede weitere Stufe ist aufwendiger als die davor.
        long cost = Math.round(prices.vehicle(type.cost()) * settings.getDouble("refit.costPercent") / 100 * (level + 1));
        return new Option(kind, kind.label(), level, max, catalog.improved(type, kind, level), level >= max ? null : catalog.improved(type, kind, level + 1),
                cost, settings.getLong("refit.minutes") * (level + 1));
    }

    static boolean suits(VehicleType type) {
        return type.org().equals(ORG) && !type.isAirborne();
    }

    /** @param cost Preis, den der Spieler gesehen und bestätigt hat */
    @Transactional
    public Overview start(long userId, long vehicleId, Refit kind, long cost) {
        if (!settings.getBoolean("feature.refits")) {
            throw ApiException.conflict("Das Umrüsten ist derzeit abgeschaltet.");
        }
        Vehicle known = own(userId, vehicleId);
        List<Building> workshops = workshops(userId);
        if (workshops.isEmpty()) {
            throw ApiException.conflict("Dafür brauchst du ein Feuerwehrtechnisches Zentrum mit Fahrzeugwerkstatt.");
        }
        LongStream.concat(LongStream.of(known.buildingId()), workshops.stream().mapToLong(Building::id)).sorted().distinct().forEach(buildings::lock);
        Vehicle vehicle = vehicles.lock(vehicleId).filter(v -> v.userId() == userId && v.buildingId() == known.buildingId())
                .orElseThrow(() -> ApiException.conflict("Das Fahrzeug steht nicht mehr auf dieser Wache."));
        if (!vehicle.atStation()) {
            throw ApiException.conflict("Das geht nur, wenn das Fahrzeug auf seiner Wache steht.");
        }
        if (vehicle.refitUntil() != null) {
            throw ApiException.conflict("Dieses Fahrzeug wird schon umgerüstet.");
        }
        vehicleService.requireNotLent(vehicleId);
        VehicleType type = catalog.vehicleType(vehicle.typeId(), vehicle.drone());
        if (!suits(type) || kind.value(type) == 0) {
            throw ApiException.badRequest("Das lässt sich an diesem Fahrzeug nicht umrüsten.");
        }
        Option option = option(vehicle, type, kind);
        if (option.next == null) {
            throw ApiException.conflict("Mehr geht bei diesem Fahrzeug nicht.");
        }
        if (option.cost != cost) {
            throw ApiException.conflict("Der Preis hat sich geändert. Bitte sieh ihn dir noch einmal an.");
        }
        // Unter der Sperre noch einmal lesen: Eine Werkstatt kann gerade zurückgebaut worden sein.
        List<Row> rows = rows("user_id", userId);
        Building workshop = workshops(userId).stream().filter(w -> rows.stream().filter(r -> r.buildingId == w.id()).count() < places(w)).findFirst()
                .orElseThrow(() -> ApiException.conflict("Alle Arbeitsplätze in der Werkstatt sind belegt."));
        Instant now = Sql.now();
        Instant end = now.plus(Duration.ofMinutes(option.minutes));
        db.sql("INSERT INTO refits (vehicle_id, user_id, building_id, kind, level, cost, started_at, ends_at) VALUES (:vehicle, :user, :building, :kind, :level, :cost, :now, :end)")
                .param("vehicle", vehicleId).param("user", userId).param("building", workshop.id()).param("kind", kind.name()).param("level", option.level + 1)
                .param("cost", cost).param("now", Sql.ts(now)).param("end", Sql.ts(end)).update();
        jobs.replaceUnique(JOB, vehicleId, end);
        ready(vehicle);
        if (cost > 0) {
            economy.book(userId, -cost, title(kind, option.level + 1) + ": " + vehicle.callsign(), "refit", vehicleId);
        }
        buildings.requireFirstVehicleAffordable(userId);
        return of(userId, vehicleId);
    }

    /** Bricht die Arbeit ab, das Geld gibt es ganz zurück. */
    @Transactional
    public Overview cancel(long userId, long vehicleId) {
        Vehicle vehicle = lock(own(userId, vehicleId));
        // Bis zur Sperre kann es im Verbund verkauft worden sein.
        own(userId, vehicleId);
        Row row = rows("vehicle_id", vehicleId).stream().findFirst().orElseThrow(() -> ApiException.conflict("Dieses Fahrzeug wird gerade nicht umgerüstet."));
        delete(vehicleId);
        finished(vehicle);
        if (row.cost > 0) {
            economy.book(userId, row.cost, "Abgebrochen: " + title(row.kind, row.level) + ", " + vehicle.callsign(), "refit", vehicleId);
        }
        return of(userId, vehicleId);
    }

    /** Setzt die Stufen ohne Bezahlung (Admin-Bereich). Eine laufende Umrüstung endet ohne Erstattung. */
    @Transactional
    public Vehicle set(long vehicleId, Map<Refit, Integer> levels) {
        Vehicle vehicle = lock(vehicles.find(vehicleId).orElseThrow(() -> ApiException.notFound("Fahrzeug nicht gefunden.")));
        VehicleType type = catalog.vehicleType(vehicle.typeId(), vehicle.drone());
        Map<Refit, Integer> result = new EnumMap<>(Refit.class);
        levels.forEach((kind, level) -> {
            if (level == null || level < 0 || level > settings.getLong("refit.levels")) {
                throw ApiException.badRequest("Diese Stufe gibt es nicht.");
            }
            if (level > 0 && (!suits(type) || kind.value(type) == 0)) {
                throw ApiException.badRequest(kind.label() + " lässt sich an diesem Fahrzeug nicht umrüsten.");
            }
            if (level > 0) {
                result.put(kind, level);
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
            Map<Refit, Integer> refits = new EnumMap<>(Refit.class);
            refits.putAll(vehicle.refits());
            refits.put(row.kind, row.level);
            delete(vehicleId);
            vehicles.setRefits(vehicleId, refits);
            finished(vehicle);
            events.publishEvent(new ConstructionFinished(vehicle.userId(), vehicle.buildingId(), vehicle.callsign(), title(row.kind, row.level)));
            return null;
        });
    }

    /** Status 2 oder 6, je nachdem, ob noch daran gearbeitet wird. */
    private void ready(Vehicle vehicle) {
        personnel.refresh(vehicle.id());
        events.publishEvent(new VehicleChanged(vehicle.userId(), vehicle.id()));
    }

    /** Während der Arbeit hat es niemand neu besetzt, vielleicht ist inzwischen jemand Passendes frei. */
    private void finished(Vehicle vehicle) {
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

    private static String title(Refit kind, int level) {
        return "Umrüstung " + kind.label() + ", Stufe " + level;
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
        return db.sql("SELECT vehicle_id, user_id, building_id, kind, level, cost, started_at, ends_at FROM refits WHERE " + column + " = :id ORDER BY ends_at").param("id", id)
                .query((rs, i) -> new Row(rs.getLong("vehicle_id"), rs.getLong("user_id"), rs.getLong("building_id"), Refit.valueOf(rs.getString("kind")), rs.getInt("level"),
                        rs.getLong("cost"), Sql.instant(rs, "started_at"), Sql.instant(rs, "ends_at"))).list();
    }
}
