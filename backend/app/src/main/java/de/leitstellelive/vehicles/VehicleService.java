package de.leitstellelive.vehicles;

import de.leitstellelive.alliances.VehicleGrants;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.buildings.ConstructionService;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.BuildingChanged;
import de.leitstellelive.core.GameEvents.PurchaseRefunded;
import de.leitstellelive.core.GameEvents.StateReset;
import de.leitstellelive.core.GameEvents.VehicleBought;
import de.leitstellelive.core.GameEvents.VehicleChanged;
import de.leitstellelive.core.GameEvents.VehicleOrdered;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.economy.Prices;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import de.leitstellelive.staff.PersonnelService;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Kauf, Umbenennen und Rückfahrt von Fahrzeugen. */
@Service
public class VehicleService implements JobHandler, ApplicationRunner {

    /** Berechnet die Rückfahrt eines freigegebenen Fahrzeugs. */
    private static final String BUNDESWEHR = "bundeswehr";
    public static final String RETURN_JOB = "vehicle.return";
    /** Fahrt zum Folgeeinsatz. */
    public static final String NEXT_JOB = "vehicle.next";
    /** Ankunft an Einsatzstelle oder Wache, bearbeitet vom VehicleArrivalHandler. */
    public static final String ARRIVE_JOB = "vehicle.arrive";

    private static final Logger log = LoggerFactory.getLogger(VehicleService.class);

    private final JdbcClient db;
    private final VehicleRepository vehicles;
    private final BuildingService buildings;
    private final Catalog catalog;
    private final EconomyService economy;
    private final StagingAreas staging;
    private final PersonnelService personnel;
    private final Prices prices;
    private final CallsignService callsigns;
    private final Journeys journeys;
    private final Turnout turnout;
    private final EquipmentService equipment;
    private final Resale resale;
    private final GameSettings settings;
    private final JobService jobs;
    private final VehicleGrants grants;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    public VehicleService(JdbcClient db, VehicleRepository vehicles, BuildingService buildings, Catalog catalog,
                          EconomyService economy, PersonnelService personnel, Prices prices, StagingAreas staging,
                          CallsignService callsigns, Journeys journeys, Turnout turnout,
                          EquipmentService equipment, Resale resale, GameSettings settings, JobService jobs,
                          VehicleGrants grants, ApplicationEventPublisher events, TransactionTemplate tx) {
        this.db = db;
        this.vehicles = vehicles;
        this.buildings = buildings;
        this.catalog = catalog;
        this.economy = economy;
        this.personnel = personnel;
        this.staging = staging;
        this.prices = prices;
        this.callsigns = callsigns;
        this.journeys = journeys;
        this.turnout = turnout;
        this.equipment = equipment;
        this.resale = resale;
        this.settings = settings;
        this.jobs = jobs;
        this.grants = grants;
        this.events = events;
        this.tx = tx;
    }

    /** @param airHorn gegen Aufpreis mit Presslufthorn statt E-Horn, nur bei Typen mit dieser Auswahl */
    @Transactional
    public Vehicle buy(long userId, long buildingId, String typeKey, boolean airHorn) {
        VehicleType type = type(typeKey);
        if (!type.active()) {
            throw ApiException.conflict("Dieses Fahrzeug wird nicht mehr angeboten.");
        }
        Vehicle vehicle = add(userId, buildingId, type, Source.PURCHASE);
        return airHorn ? fitAirHorn(userId, vehicle.id()) : vehicle;
    }

    /** Mehrere gleiche Fahrzeuge auf einmal. Reicht Geld oder Platz nicht für alle, wird keins gekauft. */
    @Transactional
    public List<Vehicle> buy(long userId, long buildingId, String typeKey, boolean airHorn, int count) {
        List<Vehicle> result = new java.util.ArrayList<>();
        for (int i = 0; i < count; i++) {
            result.add(buy(userId, buildingId, typeKey, airHorn));
        }
        return result;
    }

    /** Eine Reserve fährt nur, wenn der Spieler sie selbst auswählt. Laufende Einsätze und Folgeeinsätze bleiben. */
    @Transactional
    public Vehicle setReserve(long userId, long vehicleId, boolean reserve) {
        Vehicle known = vehicles.find(vehicleId).filter(v -> v.userId() == userId)
                .orElseThrow(() -> ApiException.notFound("Fahrzeug nicht gefunden."));
        vehicles.lock(known.id());
        vehicles.setReserve(vehicleId, reserve);
        events.publishEvent(new VehicleChanged(userId, vehicleId));
        return vehicles.find(vehicleId).orElseThrow();
    }

    /** Nimmt ein Fahrzeug der Bundeswehr in die Sofortbereitschaft auf oder heraus. */
    @Transactional
    public Vehicle setStandby(long userId, long vehicleId, boolean standby) {
        Vehicle known = vehicles.find(vehicleId).filter(v -> v.userId() == userId)
                .orElseThrow(() -> ApiException.notFound("Fahrzeug nicht gefunden."));
        Building station = buildings.lock(known.buildingId()).orElseThrow();
        if (!catalog.buildingType(station.typeId()).org().equals(BUNDESWEHR)) {
            throw ApiException.badRequest("Sofortbereitschaft gibt es nur bei der Bundeswehr.");
        }
        long limit = Math.max(settings.getLong("aid.standby"), vehicles.ofBuilding(station.id()).size() / 2);
        if (standby && !known.standby() && vehicles.countStandby(station.id()) >= limit) {
            throw ApiException.conflict("In Sofortbereitschaft können hier höchstens " + limit + " Fahrzeuge sein. Nimm zuerst ein anderes heraus.");
        }
        vehicles.lock(vehicleId);
        vehicles.setStandby(vehicleId, standby);
        events.publishEvent(new VehicleChanged(userId, vehicleId));
        return vehicles.find(vehicleId).orElseThrow();
    }

    /**
     * Koppelt zwei eigene Fahrzeuge fest aneinander, etwa RTW und NEF: Wird eins ausgewählt, kommt das andere mit. Ein
     * Fahrzeug hat höchstens einen Partner, eine frühere Kopplung endet auf beiden Seiten.
     *
     * @param partnerId {@code null} löst die Kopplung
     */
    @Transactional
    public Vehicle pair(long userId, long vehicleId, Long partnerId) {
        if (partnerId != null && partnerId == vehicleId) {
            throw ApiException.badRequest("Ein Fahrzeug lässt sich nicht mit sich selbst koppeln.");
        }
        Set<Long> ids = new TreeSet<>(Set.of(vehicleId));
        if (partnerId != null) {
            ids.add(partnerId);
        }
        Map<Long, Long> before = new TreeMap<>();
        for (Vehicle vehicle : vehicles.findAll(ids)) {
            if (vehicle.userId() == userId) {
                before.put(vehicle.id(), vehicle.partnerId());
            }
        }
        if (!before.keySet().equals(ids)) {
            throw ApiException.notFound("Fahrzeug nicht gefunden.");
        }
        Set<Long> all = new TreeSet<>(ids);
        before.values().stream().filter(Objects::nonNull).forEach(all::add);
        all.forEach(vehicles::lock);
        for (Vehicle vehicle : vehicles.findAll(ids)) {
            if (!Objects.equals(vehicle.partnerId(), before.get(vehicle.id()))) {
                throw ApiException.conflict("Die Kopplung hat sich gerade geändert. Bitte versuche es noch einmal.");
            }
        }
        for (long id : all) {
            vehicles.setPartner(id, partnerId == null || !ids.contains(id) ? null : id == vehicleId ? partnerId : Long.valueOf(vehicleId));
            events.publishEvent(new VehicleChanged(userId, id));
        }
        return vehicles.find(vehicleId).orElseThrow();
    }

    /** Rüstet ein Presslufthorn nach, zum selben Preis wie beim Kauf. */
    @Transactional
    public Vehicle fitAirHorn(long userId, long vehicleId) {
        Vehicle vehicle = vehicles.lock(vehicleId).filter(v -> v.userId() == userId)
                .orElseThrow(() -> ApiException.notFound("Fahrzeug nicht gefunden."));
        requireNotLent(vehicleId);
        if (!catalog.vehicleType(vehicle.typeId()).hornChoice()) {
            throw ApiException.badRequest("Bei diesem Fahrzeug lässt sich das Horn nicht wählen.");
        }
        if (vehicle.airHorn()) {
            throw ApiException.conflict("Dieses Fahrzeug hat schon ein Presslufthorn.");
        }
        vehicles.fitAirHorn(vehicleId);
        economy.book(userId, -settings.getLong("economy.airHornCost"), "Presslufthorn: " + vehicle.callsign(), "vehicle", vehicleId);
        buildings.requireFirstVehicleAffordable(userId);
        events.publishEvent(new VehicleChanged(userId, vehicleId));
        return vehicles.find(vehicleId).orElseThrow();
    }

    /**
     * Prüft das erste Fahrzeug einer neuen Wache. Zur Wahl stehen nur Typen, die dafür vorgesehen sind. Hat die Wache
     * Fachbereiche, bestimmt der gewählte die Auswahl. Seine Erweiterung gibt es nur im ersten Gebäude dieser Art
     * geschenkt, sonst wäre ein Neubau billiger als die Erweiterung.
     */
    public ConstructionService.Start requireStarter(long userId, Catalog.BuildingType station, String areaKey,
                                                    String typeKey) {
        VehicleType type = type(typeKey);
        List<Catalog.StartArea> areas = station.capacity().startAreas();
        Catalog.StartArea area = areas.stream().filter(a -> a.key().equals(areaKey)).findFirst().orElse(null);
        if (area == null && (areaKey != null || !areas.isEmpty())) {
            throw ApiException.badRequest("Bitte wähle einen Fachbereich.");
        }
        String extension = area == null ? null : area.extension();
        boolean offered = area == null ? station.unlocking(typeKey).isEmpty() : area.vehicles().contains(typeKey);
        if (!offered || !type.isStarter() || !type.active() || !type.allowedBuildings().contains(station.key())) {
            throw ApiException.badRequest("Dieses Fahrzeug gibt es nicht als erstes Fahrzeug dieser Wache.");
        }
        if (extension != null) {
            if (station.extensions().stream().noneMatch(e -> e.key().equals(extension))) {
                throw ApiException.badRequest("Diesen Fachbereich gibt es nicht mehr.");
            }
            if (buildings.ofUser(userId).stream().anyMatch(b -> b.typeId() == station.id())) {
                throw ApiException.conflict("Diesen Fachbereich gibt es nur im ersten Gebäude dieser Art dazu. "
                        + "Baue ihn hier später als Erweiterung.");
            }
        }
        requireBasicVehicleFirst(userId, type);
        return new ConstructionService.Start(type, extension);
    }

    @EventListener
    void onOrdered(VehicleOrdered event) {
        personnel.qualify(event.buildingId(), type(event.type()));
        Vehicle vehicle = add(event.userId(), event.buildingId(), type(event.type()), Source.ORDER);
        // Bezahlt ist es seit Baubeginn. Ab jetzt gehört die Buchung zum Fahrzeug.
        db.sql("UPDATE transactions SET ref_type = 'vehicle', ref_id = :vehicle WHERE user_id = :user "
                        + "AND ref_type = 'vehicle-order' AND ref_id = :building").param("vehicle", vehicle.id())
                .param("user", event.userId()).param("building", event.buildingId()).update();
    }

    /** Stellt ein Fahrzeug ohne Bezahlung in die Wache (Admin-Bereich). */
    @Transactional
    public Vehicle grant(long userId, long buildingId, String typeKey) {
        return add(userId, buildingId, type(typeKey), Source.GIFT);
    }

    private VehicleType type(String typeKey) {
        return catalog.vehicleTypes().stream().filter(t -> t.key().equals(typeKey)).findFirst()
                .orElseThrow(() -> ApiException.badRequest("Unbekannter Fahrzeugtyp."));
    }

    /** Woher ein neues Fahrzeug kommt. Bestellungen sind schon geprüft und bezahlt. */
    private enum Source { PURCHASE, GIFT, ORDER }

    private Vehicle add(long userId, long buildingId, VehicleType type, Source source) {
        // Zeilensperre, damit parallele Käufe die Stellplatzgrenze nicht überschreiten.
        db.sql("SELECT id FROM buildings WHERE id = :id AND user_id = :user FOR UPDATE")
                .param("id", buildingId).param("user", userId).query(Long.class).optional()
                .orElseThrow(() -> ApiException.notFound("Wache nicht gefunden."));
        Building building = buildings.find(buildingId).orElseThrow();
        // Inhalte können sich während des Baus ändern, daran darf er nicht hängen bleiben.
        if (source != Source.ORDER) {
            equipment.requireOffered(building, type.key(), type.allowedBuildings(), type.shortName());
        }
        if (source == Source.PURCHASE) {
            requireBasicVehicleFirst(userId, type);
        }
        String callsign = suggestCallsign(userId, building, type);
        long id = vehicles.insert(userId, buildingId, type.id(), callsign, building.position());
        db.sql("UPDATE vehicles SET bought_in = building_id WHERE id = :id").param("id", id).update();
        if (source != Source.ORDER) {
            equipment.requireVehicleRoom(building);
        }
        if (catalog.buildingType(building.typeId()).org().equals(BUNDESWEHR) && vehicles.countStandby(buildingId) < settings.getLong("aid.standby")) {
            vehicles.setStandby(id, true);
        }
        equipment.coupleWaiting(buildingId, vehicles.find(id).orElseThrow());
        personnel.crewNew(id);
        events.publishEvent(new BuildingChanged(userId, buildingId));
        if (source == Source.PURCHASE) {
            grants.redeem(userId, type.key(), prices.vehicle(type.cost()), id);
            economy.book(userId, -prices.vehicle(type.cost()), "Fahrzeugkauf: " + callsign, "vehicle", id);
            events.publishEvent(new VehicleBought(userId));
        }
        events.publishEvent(new VehicleChanged(userId, id));
        return vehicles.find(id).orElseThrow();
    }

    /**
     * Fast jeder Einsatz einer Organisation braucht ihr Grundfahrzeug, und dafür muss das Geld reichen.
     * Ohne diese Regel könnte ein neuer Spieler alle Credits verbrauchen und käme nie zu einem lösbaren Einsatz.
     * Die Einsätze des Ortsverbands des Rettungsdienstes kommen ohne RTW aus, und auch beim THW lässt sich mit einem anderen
     * Fachbereich anfangen. Dort genügt das Grundfahrzeug irgendeiner Organisation.
     */
    private void requireBasicVehicleFirst(long userId, VehicleType type) {
        String basic = missingBasic(userId, type);
        if (basic != null) {
            throw ApiException.conflict("Kaufe zuerst: " + basic + ". Ohne kannst du diese Einsätze nicht abschließen.");
        }
    }

    /** @return Name des Grundfahrzeugs, das der Spieler vor diesem Fahrzeug braucht, sonst {@code null} */
    public String missingBasic(long userId, VehicleType type) {
        String basic = Catalog.BASIC_ROLES.get(type.org());
        boolean any = type.org().equals("thw") || type.callsignGroup().equals("seg");
        if (basic != null && !type.isBasic() && vehicles.ofUser(userId).stream()
                .map(v -> catalog.vehicleType(v.typeId()))
                .noneMatch(v -> v.isBasic() && (v.org().equals(type.org()) || any))) {
            return catalog.role(basic).label();
        }
        return null;
    }

    /**
     * Bis 0.33 hatte jeder THW-Ortsverband eigene Nummern. Von selbst vergebene Funkrufnamen aus dieser Zeit werden einmal
     * umgestellt, erkennbar an der fehlenden Nummer des Ortsverbands. Vom Spieler geänderte bleiben.
     */
    @Override
    public void run(ApplicationArguments args) {
        db.sql("SELECT b.id FROM buildings b WHERE b.radio_number IS NULL AND EXISTS (SELECT 1 FROM vehicles v JOIN vehicle_types t "
                        + "ON t.id = v.type_id WHERE v.building_id = b.id AND t.org = 'thw') ORDER BY b.id").query(Long.class).list()
                .forEach(id -> tx.executeWithoutResult(status -> renameThw(id)));
        // Der Schreitbagger war bis 0.85 ein Anhänger und hatte keinen Funkrufnamen.
        db.sql("SELECT id FROM vehicles WHERE callsign = '' ORDER BY id").query(Long.class).list().forEach(id -> {
            try {
                tx.executeWithoutResult(status -> {
                    Vehicle vehicle = vehicles.find(id).orElseThrow();
                    db.sql("UPDATE vehicles SET callsign = :name, version = version + 1 WHERE id = :id").param("id", id).param("name", suggestCallsign(
                            vehicle.userId(), buildings.find(vehicle.buildingId()).orElseThrow(), catalog.vehicleType(vehicle.typeId()))).update();
                });
            } catch (RuntimeException e) {
                log.warn("Fahrzeug {} hat noch keinen Funkrufnamen, das folgt beim nächsten Start", id, e);
            }
        });
        // Seit 0.75 gelten die Kennzahlen der Bundesländer. Von selbst vergebene Namen ziehen einmal um, eigene bleiben.
        db.sql("SELECT DISTINCT user_id FROM vehicles WHERE callsign_own IS NULL ORDER BY user_id").query(Long.class).list().forEach(id -> {
            // Beides zusammen: Klappt es nicht, ist der Spieler beim nächsten Start noch einmal dran.
            try {
                tx.executeWithoutResult(status -> {
                    markOwnCallsigns(id);
                    renumber(id, false);
                });
            } catch (RuntimeException e) {
                log.warn("Funkrufnamen von Spieler {} nicht umgestellt, das folgt beim nächsten Start", id, e);
            }
        });
        renewCallsigns();
    }

    /** Neue Regeln aus einem Update gelten einmal auch für vorhandene Fahrzeuge, selbst geschriebene Namen bleiben. */
    private void renewCallsigns() {
        db.sql("SELECT user_id FROM callsign_renewals ORDER BY user_id").query(Long.class).list().forEach(id -> {
            try {
                tx.executeWithoutResult(status -> {
                    renumber(id, false);
                    db.sql("DELETE FROM callsign_renewals WHERE user_id = :id").param("id", id).update();
                });
            } catch (RuntimeException e) {
                log.warn("Funkrufnamen von Spieler {} nicht erneuert, das folgt beim nächsten Start", id, e);
            }
        });
    }

    private void markOwnCallsigns(long userId) {
        Set<String> places = Set.copyOf(db.sql("SELECT DISTINCT coalesce(nullif(place, ''), name) FROM buildings WHERE user_id = :user")
                .param("user", userId).query(String.class).list());
        Map<Boolean, List<Long>> own = vehicles.ofUser(userId).stream().collect(Collectors.partitioningBy(
                v -> !CallsignService.givenByGame(v.callsign(), catalog.vehicleType(v.typeId()), places), Collectors.mapping(Vehicle::id, Collectors.toList())));
        own.forEach((chosen, ids) -> {
            if (!ids.isEmpty()) {
                db.sql("UPDATE vehicles SET callsign_own = :own WHERE id IN (:ids) AND callsign_own IS NULL").param("own", chosen).param("ids", ids).update();
            }
        });
    }

    /**
     * Vergibt die Funkrufnamen neu, zum Beispiel nach einem Wechsel des Bundeslands. Die des THW bleiben, sie sind im ganzen
     * Spiel einmalig, ebenso die von verliehenen Fahrzeugen.
     *
     * @param all auch selbst geschriebene Namen ersetzen
     * @return Zahl der geänderten Namen
     */
    public int renumber(long userId, boolean all) {
        return tx.execute(status -> {
            // Zwei gleichzeitige Durchgänge bekämen sonst dieselben Nummern.
            db.sql("SELECT id FROM buildings WHERE user_id = :user ORDER BY id FOR UPDATE").param("user", userId).query(Long.class).list();
            db.sql("SELECT id FROM vehicles WHERE user_id = :user ORDER BY id FOR UPDATE").param("user", userId).query(Long.class).list();
            Set<Long> fixed = Set.copyOf(db.sql("SELECT v.id FROM vehicles v WHERE v.user_id = :user AND ((NOT :all AND v.callsign_own IS NOT FALSE) "
                            + "OR EXISTS (SELECT 1 FROM vehicle_loans l WHERE l.vehicle_id = v.id))")
                    .param("user", userId).param("all", all).query(Long.class).list());
            Map<Long, Station> stations = new HashMap<>();
            List<Vehicle> fresh = new ArrayList<>();
            Set<String> used = new HashSet<>();
            for (Vehicle v : vehicles.ofUser(userId)) {
                if (fixed.contains(v.id()) || stations.computeIfAbsent(v.buildingId(), id -> station(userId, buildings.find(id).orElseThrow()))
                        .naming.shared(catalog.vehicleType(v.typeId()))) {
                    used.add(v.callsign());
                } else {
                    fresh.add(v);
                }
            }
            fresh.sort(Comparator.comparingLong(Vehicle::buildingId).thenComparingLong(Vehicle::id));
            int changed = 0;
            for (Vehicle v : fresh) {
                Station at = stations.get(v.buildingId());
                String name = callsigns.suggest(at.naming, userId, v.buildingId(), catalog.vehicleType(v.typeId()), at.place, at.number, used);
                used.add(name);
                changed += db.sql("UPDATE vehicles SET callsign = :name, callsign_own = false, version = version + 1 WHERE id = :id AND callsign <> :name")
                        .param("name", name).param("id", v.id()).update();
            }
            if (changed > 0) {
                events.publishEvent(new StateReset(userId));
            }
            return changed;
        });
    }

    /**
     * Vergibt die von selbst vergebenen Namen aller Spieler neu, nachdem das Team die Regeln geändert hat. Jeder Spieler hat seine
     * eigene Transaktion, sonst blieben die Fahrzeuge aller bis zum Schluss gesperrt. Darum nie aus einer Transaktion aufrufen.
     */
    public int renumberAll() {
        int changed = 0;
        for (long id : db.sql("SELECT DISTINCT user_id FROM vehicles ORDER BY user_id").query(Long.class).list()) {
            try {
                changed += renumber(id, false);
            } catch (RuntimeException e) {
                log.warn("Funkrufnamen von Spieler {} nicht neu vergeben", id, e);
            }
        }
        return changed;
    }

    private void renameThw(long buildingId) {
        Building building = buildings.lock(buildingId).orElse(null);
        if (building == null) {
            return;
        }
        for (Vehicle v : vehicles.ofBuilding(buildingId)) {
            VehicleType type = catalog.vehicleType(v.typeId());
            if (type.callsignGroup().equals("thw") && v.callsign().matches("Heros .+ \\d+/\\d+-\\d+")) {
                db.sql("UPDATE vehicles SET callsign = :name, version = version + 1 WHERE id = :id")
                        .param("name", suggestCallsign(v.userId(), building, type)).param("id", v.id()).update();
            }
        }
        db.sql("UPDATE buildings SET radio_number = 1 WHERE id = :id AND radio_number IS NULL").param("id", buildingId).update();
    }

    /** @param number die wievielte Wache ihrer Organisation an diesem Ort */
    private record Station(CallsignService.Naming naming, String place, long number) {
    }

    private Station station(long userId, Building building) {
        String place = building.place().isEmpty() ? building.name() : building.place();
        // Schulen, Krankenhäuser und Leitstellen haben keine eigene Nummer im Funk.
        long number = db.sql("SELECT count(*) FROM buildings b JOIN building_types t ON t.id = b.type_id WHERE b.user_id = :user AND b.id <= :id "
                        + "AND coalesce(nullif(b.place, ''), b.name) = :place AND jsonb_exists(t.properties_json, 'personnel') "
                        + "AND t.org = (SELECT o.org FROM building_types o WHERE o.id = :type)")
                .param("user", userId).param("id", building.id()).param("place", place).param("type", building.typeId()).query(Long.class).single();
        return new Station(callsigns.naming(userId, building.position()), place, Math.max(1, number));
    }

    /** Nach dem Schema des Bundeslands oder dem, das der Spieler gewählt hat. */
    private String suggestCallsign(long userId, Building building, VehicleType type) {
        Station at = station(userId, building);
        Set<String> used = Set.copyOf(db.sql("SELECT DISTINCT callsign FROM vehicles WHERE user_id = :user").param("user", userId).query(String.class).list());
        return callsigns.suggest(at.naming, userId, building.id(), type, at.place, at.number, used);
    }

    public record MissionEntry(long missionId, String keyword, String address, Instant alarmedAt, String state) {
    }

    /** Die letzten Einsätze eines Fahrzeugs, neueste zuerst. */
    public List<MissionEntry> history(long userId, long vehicleId) {
        return db.sql("""
                        SELECT m.id, CASE WHEN m.state = 'OPEN' AND m.call_state = 'CLASSIFIED'
                                THEN m.call_json #>> '{chosen,keyword}' ELSE m.keyword END, m.address, mv.alarmed_at, m.state
                        FROM mission_vehicles mv JOIN missions m ON m.id = mv.mission_id
                            JOIN vehicles v ON v.id = mv.vehicle_id
                        WHERE mv.vehicle_id = :id AND v.user_id = :user AND mv.user_id = :user ORDER BY mv.alarmed_at DESC LIMIT 20""")
                .param("id", vehicleId).param("user", userId).query((rs, i) -> new MissionEntry(rs.getLong(1),
                        rs.getString(2), rs.getString(3), Sql.instant(rs, "alarmed_at"), rs.getString(5))).list();
    }

    /** Verlegt ein Fahrzeug samt Besatzung auf eine andere eigene Wache. Es fährt oder fliegt dorthin. */
    @Transactional
    public Vehicle relocate(long userId, long vehicleId, long targetId) {
        Vehicle known = vehicles.find(vehicleId).filter(v -> v.userId() == userId)
                .orElseThrow(() -> ApiException.notFound("Fahrzeug nicht gefunden."));
        if (known.buildingId() == targetId) {
            throw ApiException.badRequest("Das Fahrzeug steht schon auf dieser Wache.");
        }
        // Immer in derselben Reihenfolge sperren, sonst blockieren sich gegenläufige Verlegungen.
        buildings.lock(Math.min(known.buildingId(), targetId));
        buildings.lock(Math.max(known.buildingId(), targetId));
        Vehicle vehicle = vehicles.lock(vehicleId).orElseThrow();
        Building target = buildings.find(targetId).filter(b -> b.userId() == userId)
                .orElseThrow(() -> ApiException.notFound("Wache nicht gefunden."));
        if (vehicle.buildingId() != known.buildingId() || vehicle.status() != 2 || !vehicle.atStation()) {
            throw ApiException.conflict("Verlegen geht nur einsatzbereit auf der Wache (Status 2).");
        }
        requireNotLent(vehicleId);
        VehicleType type = catalog.vehicleType(vehicle.typeId());
        equipment.requireOffered(target, type.key(), type.allowedBuildings(), type.shortName());
        Instant now = Sql.now();
        // Auch zum Verlegen muss die Besatzung erst ausrücken, sonst ließe sich damit die Ausrückzeit umgehen.
        Turnout.Delay delay = turnout.roll(List.of(vehicle), now).get(vehicleId);
        turnout.attend(known.buildingId(), now, delay, vehicle.crew());
        personnel.moveCrew(vehicleId, target);
        if (delay == null) {
            release(vehicle, now);
        } else {
            Instant depart = now.plus(delay.untilDeparture());
            vehicles.update(vehicle, 1, null, vehicle.positionAt(now), null, depart, null);
            jobs.replaceUnique(RETURN_JOB, vehicleId, depart);
            events.publishEvent(new VehicleChanged(userId, vehicleId));
        }
        vehicles.setBuilding(vehicleId, targetId);
        equipment.moveWith(vehicle, target);
        equipment.requireRoom(buildings.find(targetId).orElseThrow());
        if (buildings.find(known.buildingId()).orElseThrow().volunteer()) {
            // Ehrenamtliche ziehen nicht mit um, das Fahrzeug wird nur überführt.
            vehicles.setCrew(vehicleId, 0, Map.of(), 1);
        }
        events.publishEvent(new BuildingChanged(userId, known.buildingId()));
        events.publishEvent(new BuildingChanged(userId, targetId));
        return vehicles.find(vehicleId).orElseThrow();
    }

    /** Was der Spieler für dieses Fahrzeug bekäme. */
    public Resale.Offer resale(long userId, long vehicleId) {
        return offer(vehicles.find(vehicleId).filter(v -> v.userId() == userId)
                .orElseThrow(() -> ApiException.notFound("Fahrzeug nicht gefunden.")));
    }

    private Resale.Offer offer(Vehicle vehicle) {
        return resale.offer(vehicle.userId(), "vehicle", vehicle.id(), priceToday(vehicle));
    }

    long priceToday(Vehicle vehicle) {
        return prices.vehicle(catalog.vehicleType(vehicle.typeId()).cost()) + (vehicle.airHorn() ? settings.getLong("economy.airHornCost") : 0);
    }

    /** Geliehenes gehört einem anderen Spieler. Verkaufen, verlegen und umbauen darf es nur er. */
    public void requireNotLent(long vehicleId) {
        if (db.sql("SELECT EXISTS (SELECT 1 FROM vehicle_loans WHERE vehicle_id = :id)").param("id", vehicleId).query(Boolean.class).single()) {
            throw ApiException.conflict("Dieses Fahrzeug ist nur geliehen.");
        }
    }

    /**
     * Verkauft ein Fahrzeug, das auf seiner Wache steht. Die Besatzung und die Ausrüstung bleiben dort.
     *
     * @param price Betrag, den der Spieler gesehen und bestätigt hat
     */
    @Transactional
    public void sell(long userId, long vehicleId, long price) {
        Vehicle vehicle = lockToGiveAway(userId, vehicleId, "Verkaufen", "Verkaufe es");
        Resale.Offer offer = offer(vehicle);
        db.sql("DELETE FROM vehicles WHERE id = :id").param("id", vehicleId).update();
        equipment.coupleAgain(vehicle.buildingId());
        personnel.crewWaiting(vehicle.buildingId());
        // Vor dem Konto: Der Generator sperrt seinen Job, siehe ConstructionService.
        events.publishEvent(new BuildingChanged(userId, vehicle.buildingId()));
        resale.pay(userId, offer, price, vehicle.callsign(), vehicle.buildingId());
        buildings.requireFirstVehicleAffordable(userId);
        if (offer.boughtAt() != null) {
            events.publishEvent(new PurchaseRefunded(userId, 0, List.of(offer.boughtAt())));
        }
        events.publishEvent(new StateReset(userId));
    }

    /** Sperrt Gebäude und Fahrzeug, wenn es gleich verschwinden darf. */
    private Vehicle lockToGiveAway(long userId, long vehicleId, String what, String doIt) {
        Vehicle known = vehicles.find(vehicleId).filter(v -> v.userId() == userId)
                .orElseThrow(() -> ApiException.notFound("Fahrzeug nicht gefunden."));
        buildings.lock(known.buildingId());
        Vehicle vehicle = vehicles.lock(vehicleId).filter(v -> v.buildingId() == known.buildingId())
                .orElseThrow(() -> ApiException.conflict("Das Fahrzeug steht nicht mehr auf dieser Wache."));
        if (!vehicle.atStation()) {
            throw ApiException.conflict(what + " geht nur, wenn das Fahrzeug auf der Wache steht.");
        }
        requireNotLent(vehicleId);
        if (vehicle.refitUntil() != null) {
            throw ApiException.conflict("Das Fahrzeug wird gerade umgerüstet. Warte, bis es fertig ist, oder brich die Umrüstung ab.");
        }
        if (vehicles.countsElsewhere(vehicleId)) {
            throw ApiException.conflict("Das Fahrzeug hat jemanden aus einem laufenden Einsatz abtransportiert und zählt dort noch mit. "
                    + doIt + ", wenn der Einsatz beendet ist.");
        }
        return vehicle;
    }

    /**
     * Stellt ein langsames Fahrzeug auf einen Tieflader. Danach ist es ein Anhänger derselben Wache, den ein Lkw zieht. Das kostet
     * nichts, das bisher Bezahlte zählt beim Verkauf weiter.
     */
    @Transactional
    public Building loadOnTrailer(long userId, long vehicleId) {
        // Alle Fahrzeuge der Wache in fester Reihenfolge, sonst könnten sich das Umstellen und ein Alarm gegenseitig blockieren.
        vehicles.find(vehicleId).filter(v -> v.userId() == userId).ifPresent(v -> {
            buildings.lock(v.buildingId());
            db.sql("SELECT id FROM vehicles WHERE building_id = :id ORDER BY id FOR UPDATE").param("id", v.buildingId()).query(Long.class).list();
        });
        Vehicle vehicle = lockToGiveAway(userId, vehicleId, "Verladen", "Verlade es");
        VehicleType type = catalog.vehicleType(vehicle.typeId());
        Catalog.EquipmentType trailer = catalog.trailerFor(type.key())
                .orElseThrow(() -> ApiException.badRequest("Für dieses Fahrzeug gibt es keinen Tieflader."));
        Long boughtIn = db.sql("SELECT bought_in FROM vehicles WHERE id = :id").param("id", vehicleId).query((rs, i) -> rs.getObject(1, Long.class)).list().get(0);
        db.sql("DELETE FROM vehicles WHERE id = :id").param("id", vehicleId).update();
        EquipmentService.Placed placed = equipment.place(userId, vehicle.buildingId(), trailer);
        // Sonst gäbe es beim Abriss der Wache Geld für ein Fahrzeug zurück, das gar nicht hier gekauft wurde.
        // Der leere Tieflader behält seine Angabe nur, wenn beide auf derselben Wache gekauft wurden.
        if (!placed.merged() || boughtIn == null) {
            db.sql("UPDATE equipment SET bought_in = :building WHERE id = :id").param("building", boughtIn, java.sql.Types.BIGINT).param("id", placed.id()).update();
        }
        // Was vor einem Verkauf an ein Mitglied bezahlt wurde, zählt nicht mehr, siehe Resale.
        db.sql("UPDATE transactions SET ref_type = 'equipment', ref_id = :new WHERE user_id = :user AND ref_type = 'vehicle' AND ref_id = :old "
                        + "AND id > coalesce((SELECT max(id) FROM transactions WHERE user_id = :user AND ref_type = 'trade' AND ref_id = :old), 0)")
                .param("new", placed.id()).param("user", userId).param("old", vehicleId).update();
        if (placed.vehicleId() != null) {
            // Wer den Stapler gefahren hat, steigt in den Lkw, damit vor Ort jemand mit der Ausbildung dabei ist.
            personnel.crewNew(placed.vehicleId());
        }
        personnel.crewWaiting(vehicle.buildingId());
        events.publishEvent(new StateReset(userId));
        return buildings.find(vehicle.buildingId()).orElseThrow();
    }

    /** Löscht ein Fahrzeug auf seiner Wache, die Besatzung bleibt dort (Admin-Bereich). */
    @Transactional
    public void remove(long vehicleId) {
        Vehicle known = vehicles.find(vehicleId).orElseThrow(() -> ApiException.notFound("Fahrzeug nicht gefunden."));
        buildings.lock(known.buildingId());
        Vehicle vehicle = vehicles.lock(vehicleId).orElseThrow();
        if (!vehicle.atStation()) {
            throw ApiException.conflict("Das Fahrzeug ist unterwegs. Setze es zuerst auf die Wache zurück.");
        }
        db.sql("DELETE FROM vehicles WHERE id = :id").param("id", vehicleId).update();
        events.publishEvent(new StateReset(vehicle.userId()));
    }

    @Transactional
    public Vehicle rename(long userId, long vehicleId, String callsign) {
        requireNotLent(vehicleId);
        callsigns.requireFree(vehicleId, callsign.trim());
        if (!vehicles.rename(vehicleId, userId, callsign.trim())) {
            throw ApiException.notFound("Fahrzeug nicht gefunden.");
        }
        events.publishEvent(new VehicleChanged(userId, vehicleId));
        return vehicles.find(vehicleId).orElseThrow();
    }

    /** Wie {@link #rename}, lässt aber den bisherigen Namen, wenn es den neuen schon gibt und das nicht sein darf. */
    @Transactional
    public void renameIfFree(long userId, long vehicleId, String callsign) {
        if (callsigns.free(vehicleId, callsign)) {
            rename(userId, vehicleId, callsign);
        }
    }

    /**
     * Gibt ein Fahrzeug an seiner aktuellen Position frei (Status 1). Die Route zur Wache oder zum
     * Folgeeinsatz berechnet ein Job,
     * damit ein Ausfall des Routing-Dienstes nie den Einsatzabschluss blockiert. Bis dahin steht es.
     */
    @Transactional
    public void release(Vehicle vehicle, Instant now) {
        release(vehicle, now, 0);
    }

    /**
     * @param before so viele Fahrzeuge fahren vorher los, eins nach dem anderen
     * @return ob es sich anstellen musste. Wer schon fährt oder ausrückt, hält dafür nicht an
     */
    @Transactional
    public boolean release(Vehicle vehicle, Instant now, int before) {
        boolean waits = vehicle.arriveAt() == null;
        boolean home = vehicle.nextMissionIds().isEmpty();
        vehicles.update(vehicle, 1, null, vehicle.positionAt(now), null, null, null);
        // Ein älterer Termin darf es nicht heimschicken, wenn inzwischen ein Folgeeinsatz wartet.
        jobs.cancelUnique(home ? NEXT_JOB : RETURN_JOB, vehicle.id());
        jobs.replaceUnique(home ? RETURN_JOB : NEXT_JOB, vehicle.id(), now.plusSeconds(waits ? before * settings.getLong("speed.departGap") : 0));
        events.publishEvent(new VehicleChanged(vehicle.userId(), vehicle.id()));
        return waits;
    }

    /** Der Lehrgang ist vorbei oder abgesagt. Das Fahrzeug bleibt im Status 6, bis alle wieder auf der Wache sind. */
    @Transactional
    public void leaveSchool(long vehicleId, Instant now, int before) {
        Vehicle vehicle = vehicles.lock(vehicleId).orElseThrow();
        vehicles.update(vehicle, 6, null, vehicle.positionAt(now), null, null, null);
        vehicles.setSchoolTrip(vehicleId, true, null);
        jobs.replaceUnique(RETURN_JOB, vehicleId, now.plusSeconds(before * settings.getLong("speed.departGap")));
        events.publishEvent(new VehicleChanged(vehicle.userId(), vehicleId));
    }

    @Override
    public String type() {
        return RETURN_JOB;
    }

    @Override
    public Instant run(long vehicleId) {
        Vehicle vehicle = vehicles.find(vehicleId).orElse(null);
        boolean fromSchool = vehicle != null && vehicle.schoolTrip() && vehicle.courseId() == null;
        if (vehicle == null || vehicle.status() != 1 && !fromSchool || vehicle.missionId() != null || vehicle.arriveAt() != null) {
            return null;
        }
        LatLon home = vehicle.stagingId() != null ? staging.position(vehicle.stagingId())
                : buildings.find(vehicle.buildingId()).orElseThrow().position();
        // Rückfahrt ohne Sonderrechte.
        Optional<Route> route = journeys.route(vehicle.userId(), catalog.typeOf(vehicle),
                new LatLon(vehicle.lat(), vehicle.lon()), home, false);
        tx.executeWithoutResult(status -> {
            if (route.isEmpty()) {
                log.warn("Keine Straßenverbindung für die Rückfahrt von Fahrzeug {}, setze es ans Ziel", vehicleId);
                if (fromSchool) {
                    personnel.backFromSchool(vehicleId);
                    jobs.schedule("vehicle.restock", vehicleId, Sql.now());
                    return;
                }
                vehicles.update(vehicle, 2, null, home, null, null, null);
                // Im Bereitstellungsraum bleibt die Besatzung an Bord.
                personnel.refresh(vehicleId);
                if (vehicle.restock() != null) {
                    jobs.schedule("vehicle.restock", vehicleId, Sql.now());
                }
            } else {
                Instant depart = Sql.now();
                Instant arrive = depart.plusMillis(route.get().timeMs());
                vehicles.update(vehicle, vehicle.status(), null, new LatLon(vehicle.lat(), vehicle.lon()), route.get(),
                        depart, arrive);
                jobs.schedule(ARRIVE_JOB, vehicleId, arrive);
            }
            events.publishEvent(new VehicleChanged(vehicle.userId(), vehicleId));
        });
        return null;
    }
}
