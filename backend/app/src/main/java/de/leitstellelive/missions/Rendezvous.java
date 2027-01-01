package de.leitstellelive.missions;

import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.missions.PersonRepository.Person;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import de.leitstellelive.staff.VolunteerCrews;
import de.leitstellelive.vehicles.Journeys;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Wo ein Rettungswagen auf dem Weg in die Klinik am besten auf den Notarzt trifft, der ihm entgegenkommt. */
@Component
class Rendezvous {

    /** So viele Stellen der Strecke kommen infrage, jede kostet eine Abfrage beim Routing-Dienst. */
    private static final int SPOTS = 8;
    /** Kurz vor der Klinik lohnt sich das Umsteigen nicht mehr. */
    private static final double LATEST = 0.9;
    /** So viel später als der Rettungswagen erreicht das Notarztfahrzeug die Klinik. */
    private static final int GAP_MILLIS = 2000;

    /**
     * @param doctor  das Notarztfahrzeug, wie es bei der Planung unterwegs war
     * @param spot    Treffpunkt
     * @param boarded dann ist der Notarzt umgestiegen
     * @param carrier Strecke des Rettungswagens mit dem Halt am Treffpunkt
     * @param follow  Strecke des Notarztfahrzeugs zum Treffpunkt und hinter dem Rettungswagen her
     * @param departs Abfahrt des Notarztfahrzeugs, später als jetzt, wenn die Besatzung noch nicht ausgerückt ist
     */
    record Meeting(Vehicle doctor, LatLon spot, Instant boarded, Route carrier, Route follow, Instant departs) {
    }

    private record Spot(long reached, long waiting, LatLon at) {

        long meeting() {
            return reached + waiting;
        }
    }

    private final VehicleRepository vehicles;
    private final Journeys journeys;
    private final Catalog catalog;
    private final GameSettings settings;
    private final LocationFinder places;
    private final VolunteerCrews crews;

    Rendezvous(VehicleRepository vehicles, Journeys journeys, Catalog catalog, GameSettings settings, LocationFinder places, VolunteerCrews crews) {
        this.crews = crews;
        this.places = places;
        this.vehicles = vehicles;
        this.journeys = journeys;
        this.catalog = catalog;
        this.settings = settings;
    }

    boolean enabled() {
        return settings.getBoolean("transport.rendezvous");
    }

    /** Notarztfahrzeuge dieses Spielers, die noch zum Einsatz unterwegs sind, das nächste zuerst. */
    List<Vehicle> coming(long missionId, long userId) {
        Instant now = Sql.now();
        return vehicles.ofMission(missionId).stream()
                .filter(v -> v.userId() == userId && v.status() == 3 && v.arriveAt() != null && v.departAt() != null && v.route() != null && v.doctorDue() == null
                        && !catalog.vehicleType(v.typeId()).isAirborne() && isDoctor(v)
                        // Auf der Wache fehlen vielleicht noch Ehrenamtliche.
                        && (!v.departAt().isAfter(now) || crews.canLeave(catalog.vehicleType(v.typeId(), v.drone()), v.crew(), v.trainings())))
                .sorted(Comparator.comparing(Vehicle::arriveAt)).toList();
    }

    /** So viele Notärzte hat dieser Spieler den Patienten an der Einsatzstelle schon versprochen. */
    long promised(List<Person> atScene, long userId) {
        return atScene.stream().filter(p -> p.rendezvous() && p.vehicleId() != null)
                .filter(p -> vehicles.find(p.vehicleId()).filter(v -> v.userId() == userId).isPresent()).count();
    }

    boolean doctorAtScene(long missionId) {
        return vehicles.atScene(missionId).stream().anyMatch(v -> v.atScene() && isDoctor(v));
    }

    /** Fährt jemand mit, für den der Notarzt erst unterwegs zusteigt? */
    boolean needed(long missionId, List<Person> aboard) {
        return aboard.stream().anyMatch(Person::rendezvous) && !doctorAtScene(missionId);
    }

    private boolean isDoctor(Vehicle vehicle) {
        return catalog.vehicleType(vehicle.typeId()).hasRole(PersonCare.DOCTOR);
    }

    /**
     * Die Stelle mit der kürzesten Wartezeit, unter gleichen die früheste.
     *
     * @param route Strecke des Rettungswagens, er fährt um {@code now} los
     * @param now   auch in der Zukunft, das Notarztfahrzeug kommt bis dahin auf seiner bisherigen Strecke voran
     * @return leer, wenn das Notarztfahrzeug keine dieser Stellen erreicht
     */
    Optional<Meeting> plan(Vehicle doctor, Route route, Instant now) {
        Catalog.VehicleType type = catalog.typeOf(doctor);
        LatLon from = doctor.positionAt(now);
        long delay = Math.max(0, Duration.between(now, doctor.departAt()).toMillis());
        Spot best = null;
        for (int i = 0; i < SPOTS; i++) {
            long reached = Math.round(route.timeMs() * LATEST * i / (SPOTS - 1));
            LatLon at = route.positionAt(now, now.plusMillis(reached));
            Journeys.TravelTime time = journeys.times(doctor.userId(), List.of(new Journeys.Start(type, from)), at, true).get(0);
            if (time == null) {
                continue;
            }
            Spot spot = new Spot(reached, Math.max(0, delay + time.seconds() * 1000 - reached), at);
            if (best == null || spot.waiting < best.waiting || spot.waiting == best.waiting && spot.meeting() < best.meeting()) {
                best = spot;
            }
        }
        if (best == null) {
            return Optional.empty();
        }
        Spot spot = best;
        return journeys.route(doctor.userId(), type, from, spot.at, true).map(there -> {
            long halt = settings.getLong("transport.rendezvousSeconds") * 1000;
            long ready = Math.max(spot.reached, delay + there.timeMs()) + halt;
            Route rest = route.last(route.timeMs() - spot.reached);
            Route carrier = spot.reached == 0 ? standing(spot.at, route).then(ready, route) : route.first(spot.reached).then(ready - spot.reached, rest);
            return new Meeting(doctor, spot.at, now.plusMillis(ready), carrier, there.then(ready - delay - there.timeMs() + GAP_MILLIS, rest), now.plusMillis(delay));
        });
    }

    /** Der Treffpunkt in Worten. */
    String place(LatLon spot) {
        return places.at(spot).map(LocationFinder.Location::address).filter(a -> !a.startsWith("Straße ohne Namen")).orElse("auf der Strecke");
    }

    private static Route standing(LatLon at, Route next) {
        return new Route(0, 0, new double[][] {{at.lon(), at.lat()}}, new long[] {0}).withEmergency(next.emergency());
    }
}
