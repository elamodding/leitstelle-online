package de.leitstellelive.vehicles;

import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.util.Collection;
import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Ein Fahrzeug, das einen Notarzt braucht, darf auf Wunsch des Spielers auch nur mit einem Notfallsanitäter ausrücken. Es holt
 * dann gegen Credits einen Notarzt im nächsten Krankenhaus ab. Zurück auf der Wache ist er wieder weg.
 */
@Component
public class DoctorPickup {

    public static final String DOCTOR = "notarzt";
    public static final String PARAMEDIC = "notfallsanitaeter";
    /** So viele Krankenhäuser in der Nähe werden über die Straße verglichen. */
    private static final int CANDIDATES = 3;
    private static final int RADIUS_METERS = 80_000;
    /** Näher steht das Fahrzeug schon am Krankenhaus. */
    private static final double HERE_METERS = 60;

    /**
     * @param route  über das Krankenhaus zum Ziel, mit dem Halt dort
     * @param doctor Millisekunden nach der Abfahrt, zu denen der Notarzt einsteigt
     */
    public record Detour(Route route, long doctor) {
    }

    private final JdbcClient db;
    private final BuildingService buildings;
    private final Catalog catalog;
    private final Journeys journeys;
    private final EconomyService economy;
    private final GameSettings settings;

    DoctorPickup(JdbcClient db, BuildingService buildings, Catalog catalog, Journeys journeys, EconomyService economy,
                 GameSettings settings) {
        this.db = db;
        this.buildings = buildings;
        this.catalog = catalog;
        this.journeys = journeys;
        this.economy = economy;
        this.settings = settings;
    }

    /** Kommt die Abholung für diesen Fahrzeugtyp in Frage? Ein Hubschrauber bringt seinen Notarzt immer mit. */
    public static boolean suits(VehicleType type) {
        return !type.isAirborne() && type.requiredTrainings().stream().anyMatch(n -> n.key().equals(DOCTOR));
    }

    /** Reicht diese Besatzung, wenn der Notarzt unterwegs zusteigt? Ein Platz muss für ihn frei sein. */
    public static boolean ready(Vehicle vehicle, VehicleType type, int crew, Map<String, Integer> trainings) {
        return vehicle.doctorPickup() && suits(type) && crew < type.maxCrew() && trainings.getOrDefault(PARAMEDIC, 0) > 0
                && trainings.getOrDefault(DOCTOR, 0) == 0
                && type.requiredTrainings().stream().filter(n -> !n.key().equals(DOCTOR))
                .allMatch(n -> trainings.getOrDefault(n.key(), 0) >= n.count());
    }

    /** Muss es bei der nächsten Fahrt zu einem Einsatz erst ins Krankenhaus? */
    public boolean needed(Vehicle vehicle) {
        return ready(vehicle, catalog.vehicleType(vehicle.typeId()), vehicle.crew(), vehicle.trainings());
    }

    /** Weg über das am schnellsten erreichbare Krankenhaus. Leer, wenn es in der Nähe keines gibt. */
    public Optional<Detour> route(Vehicle vehicle, LatLon start, LatLon target, boolean lights) {
        VehicleType type = catalog.typeOf(vehicle);
        long halt = settings.getLong("transport.doctorSeconds") * 1000;
        return hospitals(vehicle.userId(), start).flatMap(h -> leg(vehicle.userId(), type, start, h, lights).stream().map(r -> Map.entry(h, r)))
                .min(Comparator.comparingLong(e -> e.getValue().timeMs()))
                .flatMap(e -> journeys.route(vehicle.userId(), type, e.getKey(), target, lights)
                        .map(r -> new Detour(e.getValue().then(halt, r), e.getValue().timeMs() + halt)));
    }

    private Optional<Route> leg(long userId, VehicleType type, LatLon start, LatLon hospital, boolean lights) {
        if (Route.straight(start, hospital, 1).distance() < HERE_METERS) {
            double[] here = {start.lon(), start.lat()};
            return Optional.of(new Route(0, 0, new double[][] {here}, new long[] {0}).withEmergency(lights));
        }
        return journeys.route(userId, type, start, hospital, lights);
    }

    /** Eigene Krankenhäuser, die des Verbunds und die echten aus den Kartendaten, die nächsten zuerst. */
    private Stream<LatLon> hospitals(long userId, LatLon start) {
        var real = db.sql("SELECT ST_Y(geom::geometry), ST_X(geom::geometry) FROM terrain WHERE kind = 'HOSPITAL' "
                        + "AND ST_DWithin(geom, ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography, :radius) "
                        + "ORDER BY geom <-> ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography LIMIT " + CANDIDATES)
                .param("lat", start.lat()).param("lon", start.lon()).param("radius", RADIUS_METERS)
                .query((rs, i) -> new LatLon(rs.getDouble(1), rs.getDouble(2))).list();
        return Stream.concat(real.stream(), buildings.usableBy(userId).stream().filter(b -> b.beds() > 0).map(b -> b.position()))
                .map(p -> Map.entry(p, Route.straight(start, p, 1).distance())).filter(e -> e.getValue() <= RADIUS_METERS)
                .sorted(Map.Entry.comparingByValue()).limit(CANDIDATES).map(Map.Entry::getKey);
    }

    public long cost() {
        return settings.getLong("economy.doctorCost");
    }

    /** Wie {@link #affordable}, aber ohne Sperre. Vor den Sperren der Wachen darf niemand das Konto festhalten, sonst verklemmt es sich. */
    public boolean seemsAffordable(long userId, Collection<Long> vehicleIds) {
        return affordable(userId, vehicleIds, "");
    }

    /**
     * Reichen die Credits für diese Abholungen und die, die schon unterwegs sind? Sperrt das Konto bis zum Ende einer
     * laufenden Transaktion.
     */
    public boolean affordable(long userId, Collection<Long> vehicleIds) {
        return affordable(userId, vehicleIds, " FOR UPDATE");
    }

    private boolean affordable(long userId, Collection<Long> vehicleIds, String lock) {
        long credits = db.sql("SELECT " + EconomyService.FUNDS + " FROM users WHERE id = :id" + lock).param("id", userId).query(Long.class).single();
        long others = db.sql("SELECT count(*) FROM vehicles WHERE user_id = :id AND doctor_due IS NOT NULL AND status = 3 AND id NOT IN (:ids)")
                .param("id", userId).param("ids", vehicleIds).query(Long.class).single();
        return cost() == 0 || credits >= cost() * (vehicleIds.size() + others);
    }

    /** Bezahlt den Notarzt. Wer inzwischen weniger hat, zahlt nur das, denn das Fahrzeug steht schon am Krankenhaus. */
    public void pay(Vehicle vehicle) {
        long credits = db.sql("SELECT " + EconomyService.FUNDS + " FROM users WHERE id = :id FOR UPDATE").param("id", vehicle.userId())
                .query(Long.class).single();
        long amount = Math.min(credits, cost());
        if (amount > 0) {
            economy.book(vehicle.userId(), -amount, "Notarzt vom Krankenhaus: " + vehicle.callsign(), "doctor", vehicle.id());
        }
    }
}
