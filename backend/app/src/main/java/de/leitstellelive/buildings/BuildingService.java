package de.leitstellelive.buildings;

import com.fasterxml.jackson.core.type.TypeReference;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.AllianceBuildingChanged;
import de.leitstellelive.core.GameEvents.BuildingBuilt;
import de.leitstellelive.core.GameEvents.BuildingChanged;
import de.leitstellelive.core.GameEvents.BuildingRemoved;
import de.leitstellelive.core.GameEvents.StaffingChanged;
import de.leitstellelive.core.GameEvents.StateReset;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.economy.Prices;
import de.leitstellelive.geo.PlaceService;
import de.leitstellelive.geo.PlayArea;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.routing.Route;
import de.leitstellelive.routing.RoutingClient;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BuildingService {

    /**
     * @param userId     Besitzer, 0 bei Verbundsgebäuden
     * @param allianceId Verbund, dem es gehört, sonst {@code null}
     * @param slots    Stellplätze für Fahrzeuge, Erweiterungen eingerechnet (wie auch beds, cells, departments)
     * @param occupied belegte Betten oder Zellen, bereits angemeldete Transporte eingerechnet
     * @param courses  laufende und angemeldete Lehrgänge einer Schule
     * @param sharedRooms so viele Lehrsäle darf der Verbund belegen, nur bei Schulen einzelner Spieler
     * @param courseFee Gebühr je Teilnehmer aus dem Verbund
     * @param volunteer Freiwillige Feuerwehr oder ehrenamtlicher THW-Ortsverband: kein Gehalt, dafür rücken die Fahrzeuge später aus
     * @param staffingLockedUntil bis dahin bleibt es bei Freiwilliger oder Berufsfeuerwehr, sonst {@code null}
     * @param campaign laufende Personalwerbung, sonst {@code null}
     * @param duty     gerade ist Dienst, bei einer Freiwilligen Feuerwehr sind also schon Leute auf der Wache
     * @param muster   laufende Anfahrt der Einsatzkräfte zur Wache, sonst {@code null}
     * @param level    Ausbaustufe, beginnt bei 0
     * @param bonuses  Aufschlag in Prozent auf die Vergütung von Patienten, je Fachabteilung
     * @param equipment Anhänger, Abrollbehälter und Rollcontainer dieser Wache
     * @param specialization Erweiterung, die die Wache auf bestimmte Einsätze beschränkt, sonst {@code null}
     * @param control  Leitstelle mit ihren Disponenten, sonst {@code null}
     * @param centerId Leitstelle, die der Spieler dieser Wache gegeben hat, sonst {@code null}. Zuständig ist dann {@link Centers}
     * @param constructions laufende Bauarbeiten. Ein neues Gebäude hat bis zum Ende seines Baus keine Ausstattung
     */
    public record Building(long id, long userId, long typeId, String name, String place, double lat, double lon,
                           int level, int slots, List<String> extensions, int beds, int cells,
                           List<String> departments, int occupied, int personnel, int personnelCapacity, int classrooms,
                           int seats, List<Course> courses, Long allianceId, boolean volunteer,
                           Instant staffingLockedUntil, Campaign campaign, boolean duty, Muster muster,
                           List<Construction> constructions, Map<String, Integer> bonuses, List<Equipment> equipment,
                           String specialization, Control control, int sharedRooms, long courseFee,
                           Long centerId) {
        public LatLon position() {
            return new LatLon(lat, lon);
        }

        /** Das Gebäude selbst wird noch gebaut. */
        public boolean unfinished() {
            return constructions.stream().anyMatch(c -> c.kind == Work.BUILDING);
        }

        void requireFinished() {
            if (unfinished()) {
                throw ApiException.conflict("Dieses Gebäude ist noch im Bau.");
            }
        }
    }

    /**
     * @param kind  ILS oder IRLS
     * @param gear  Ausstattung durch Erweiterungen
     * @param rules Vorgaben des Spielers
     */
    public record Control(String kind, List<Dispatcher> dispatchers, Catalog.Control gear, Rules rules) {
    }

    /** AWAY = nur, wenn der Spieler nicht da ist. ANSWER = sonst nur Sprechwünsche. ALWAYS = sonst auch Einsätze, die liegen bleiben. */
    public enum Mode { AWAY, ANSWER, ALWAYS }

    /**
     * Was eine Leitstelle übernimmt.
     *
     * @param waitMinutes so lange lässt sie dem Spieler bei {@link Mode#ALWAYS} Zeit, selbst zu alarmieren
     * @param orgs        nur Einsätze dieser Organisationen, leer = alle
     * @param reserve     so viele einsatzbereite Fahrzeuge bleiben auf jeder Wache zurück
     * @param maxKm       weiter fährt niemand von seiner Wache, 0 = beliebig
     * @param minCredits  Einsätze mit weniger bleiben liegen
     * @param newMissions sind keine da, dürfen neue entstehen
     * @param cover       leere Wachen mit einem Fahrzeug aus der Nachbarschaft besetzen
     */
    public record Rules(Mode mode, int waitMinutes, Set<String> orgs, int reserve, int maxKm, long minCredits, boolean newMissions, boolean cover) {
        public static final Rules DEFAULT = new Rules(Mode.AWAY, 5, Set.of(), 0, 0, 0, true, false);

        public Rules {
            mode = mode == null ? Mode.AWAY : mode;
            orgs = orgs == null ? Set.of() : new TreeSet<>(orgs);
        }
    }

    /** Arbeitszeit eines Disponenten nach deutscher Zeit. */
    public enum Shift {
        ALWAYS(0, 24), EARLY(6, 14), LATE(14, 22), NIGHT(22, 6);

        private final int from;
        private final int to;

        Shift(int from, int to) {
            this.from = from;
            this.to = to;
        }

        public boolean covers(int hour) {
            return from < to ? hour >= from && hour < to : hour >= from || hour < to;
        }

        public int from() {
            return from;
        }
    }

    /**
     * @param trainedAt Ende der Ausbildung
     * @param handled   so viele Einsätze hat er am Tag {@code day} übernommen
     * @param experience so viele Einsätze hat er insgesamt übernommen
     * @param focus     Organisation, für die er einen Fachlehrgang hat oder gerade macht
     * @param focusUntil Ende des Fachlehrgangs, {@code null} = keiner oder lange vorbei
     * @param lead      Schichtleiter
     */
    public record Dispatcher(long id, String name, Instant hiredAt, Instant trainedAt, LocalDate day, int handled, int experience, String focus,
                             Instant focusUntil, Shift shift, boolean lead) {
    }

    /**
     * @param vehicleId Fahrzeug, auf das sie verladen ist, sonst {@code null}
     * @param dropped   steht an einer Einsatzstelle, selbst oder auf einem abgesetzten Abrollbehälter
     */
    public record Equipment(long id, long typeId, Long vehicleId, boolean dropped) {
    }

    public enum Work { BUILDING, LEVEL, EXTENSION }

    /**
     * @param key     Schlüssel der Erweiterung, sonst {@code null}
     * @param vehicle Schlüssel des mitbestellten ersten Fahrzeugs, sonst {@code null}
     */
    public record Construction(long id, Work kind, String key, String vehicle, Instant startedAt, Instant endsAt) {
    }

    public record Course(long id, String training, Long userId, int participants, Instant startsAt, Instant endsAt,
                         boolean shared, long price) {
    }

    /**
     * Personalwerbung.
     *
     * @param kind    PAID (Werbung gegen Credits) oder PUBLIC (Öffentlichkeitsarbeit einer Freiwilligen Feuerwehr)
     * @param reason  Begründung der Bewertung, nur bei PUBLIC
     * @param ratedBy AI oder RULES, nur bei PUBLIC
     * @param joined  so viele Personen sind bisher dazugekommen
     */
    public record Campaign(long id, String kind, int strength, int days, String reason, String ratedBy, int joined,
                           Instant startedAt, Instant endsAt) {
    }

    /**
     * Anfahrt der Freiwilligen nach einem Alarm.
     *
     * @param readyAt    dann rücken die Fahrzeuge aus
     * @param responders Einsatzkräfte mit ihrem Weg zur Wache
     */
    public record Muster(Instant alarmedAt, Instant readyAt, List<Responder> responders) {
    }

    public record Responder(Route route, Instant departAt, Instant arriveAt) {
    }

    /** Weiter darf eine Wache nicht von der nächsten Straße entfernt sein. */
    private static final double MAX_ROAD_DISTANCE = 300;
    private static final String SELECT = """
            SELECT b.id, b.user_id, b.alliance_id, b.type_id, b.name, b.place, ST_Y(b.geom::geometry) AS lat,
                   ST_X(b.geom::geometry) AS lon, b.level, b.extensions_json, b.specialization, b.bonus_slots, b.volunteer,
                   b.volunteer_changed_at, b.shared_rooms, b.course_fee, b.duty_seed, b.muster_json, b.control_kind, b.control_rules, b.center_id,
                   (SELECT jsonb_build_object('id', c.id, 'kind', c.kind, 'strength', c.strength, 'days', c.days,
                        'reason', c.reason, 'ratedBy', c.rated_by, 'joined', c.joined, 'startedAt', c.started_at,
                        'endsAt', c.ends_at)
                    FROM campaigns c WHERE c.building_id = b.id AND c.state = 'RUNNING') AS campaign,
                   (SELECT count(*) FROM mission_persons p WHERE p.building_id = b.id
                    AND p.state IN ('TRANSPORT', 'HANDOVER', 'ADMITTED')) AS occupied,
                   (SELECT count(*) FROM personnel p WHERE p.building_id = b.id) AS personnel,
                   (SELECT coalesce(jsonb_agg(jsonb_build_object('id', c.id, 'training', t.key, 'userId', c.user_id,
                        'startsAt', c.starts_at, 'endsAt', c.ends_at, 'shared', c.shared, 'price', c.cost + c.fee,
                        'participants', (SELECT count(*) FROM personnel p WHERE p.course_id = c.id))
                        ORDER BY c.ends_at, c.id), '[]')
                    FROM courses c JOIN trainings t ON t.id = c.training_id WHERE c.building_id = b.id) AS courses,
                   (SELECT coalesce(jsonb_agg(jsonb_build_object('id', c.id, 'kind', c.kind, 'key', c.key,
                        'vehicle', v.key, 'startedAt', c.started_at, 'endsAt', c.ends_at) ORDER BY c.ends_at, c.id), '[]')
                    FROM constructions c LEFT JOIN vehicle_types v ON v.id = c.vehicle_type_id
                    WHERE c.building_id = b.id) AS constructions,
                   (SELECT coalesce(jsonb_agg(jsonb_build_object('id', d.id, 'name', d.name, 'hiredAt', d.hired_at,
                        'trainedAt', d.trained_at, 'day', d.shift_day, 'handled', d.handled, 'experience', d.experience,
                        'focus', d.focus, 'focusUntil', d.focus_until, 'shift', d.shift, 'lead', d.lead) ORDER BY d.id), '[]')
                    FROM dispatchers d WHERE d.building_id = b.id) AS dispatchers,
                   (SELECT coalesce(jsonb_agg(jsonb_build_object('id', e.id, 'typeId', e.type_id, 'vehicleId',
                        e.vehicle_id, 'dropped', e.container_id IS NOT NULL OR EXISTS (SELECT 1 FROM dropped_containers x
                        WHERE x.equipment_id = e.id)) ORDER BY e.id), '[]')
                    FROM equipment e WHERE e.building_id = b.id) AS equipment
            FROM buildings b
            """;

    private static final TypeReference<List<String>> STRINGS = new TypeReference<>() {
    };

    private static final TypeReference<List<Route>> ROUTES = new TypeReference<>() {
    };

    private static final TypeReference<List<Construction>> CONSTRUCTIONS = new TypeReference<>() {
    };

    private static final TypeReference<List<Equipment>> EQUIPMENT = new TypeReference<>() {
    };

    private static final TypeReference<List<Course>> COURSES = new TypeReference<>() {
    };

    private static final TypeReference<List<Dispatcher>> DISPATCHERS = new TypeReference<>() {
    };

    private final JdbcClient db;
    private final Catalog catalog;
    private final Json json;
    private final PlayArea area;
    private final PlaceService places;
    private final RoutingClient routing;
    private final Prices prices;
    private final GameSettings settings;
    private final ApplicationEventPublisher events;

    public BuildingService(JdbcClient db, Catalog catalog, Json json, PlayArea area, PlaceService places,
                           RoutingClient routing, Prices prices, GameSettings settings,
                           ApplicationEventPublisher events) {
        this.db = db;
        this.catalog = catalog;
        this.json = json;
        this.area = area;
        this.places = places;
        this.routing = routing;
        this.prices = prices;
        this.settings = settings;
        this.events = events;
    }

    /** Geprüfter Bauplatz für einen Gebäudetyp. */
    public record Plan(Catalog.BuildingType type, LatLon position, String place) {
    }

    /** Prüft Typ und Bauplatz. Fragt den Routing-Dienst und gehört deshalb vor die Transaktion. */
    public Plan plan(String typeKey, LatLon position, boolean alliance) {
        Catalog.BuildingType type = catalog.buildingTypes().stream()
                .filter(t -> t.key().equals(typeKey) && t.active() && t.capacity().buildableBy(alliance)).findFirst()
                .orElseThrow(() -> ApiException.badRequest("Dieses Gebäude kannst du hier nicht bauen."));
        return plan(type, position);
    }

    /** Neuer Bauplatz für ein vorhandenes Gebäude, wie {@link #plan(String, LatLon, boolean)} vor der Transaktion. */
    public Plan planMove(Building building, LatLon position) {
        return plan(catalog.buildingType(building.typeId()), position);
    }

    /** Bauplatz für eine globale Schule des Teams, ebenfalls vor der Transaktion. */
    public Plan planSchool(String typeKey, LatLon position) {
        return plan(catalog.buildingTypes().stream().filter(t -> t.key().equals(typeKey) && t.capacity().classrooms() > 0).findFirst()
                .orElseThrow(() -> ApiException.badRequest("Bitte wähle eine Schule als Gebäudetyp.")), position);
    }

    /** Eine stehende Schule derselben Art am selben Platz braucht keine neue Prüfung. */
    public Optional<Plan> keepSchool(String typeKey, long typeId, LatLon position, String place) {
        Catalog.BuildingType type = catalog.buildingType(typeId);
        return type.key().equals(typeKey) ? Optional.of(new Plan(type, position, place)) : Optional.empty();
    }

    private Plan plan(Catalog.BuildingType type, LatLon position) {
        if (!area.contains(position)) {
            throw ApiException.badRequest("Hier kannst du nicht bauen: Die Stelle liegt außerhalb des Spielgebiets.");
        }
        var road = routing.snap(position);
        if (road.isEmpty() || road.get().distance() > MAX_ROAD_DISTANCE) {
            throw ApiException.badRequest("Hier gibt es keine befahrbare Straße in der Nähe.");
        }
        requireTerrain(type, type.name(), position);
        return new Plan(type, position, places.nearestPlace(position).orElse(""));
    }

    /** @param name was gebaut werden soll: das Gebäude selbst oder eine Erweiterung, mit der eine Wache wie {@code type} zählt */
    public void requireTerrain(Catalog.BuildingType type, String name, LatLon position) {
        String terrain = type.capacity().terrain();
        if (terrain == null || !places.terrainNear(terrain, position, PlaceService.TERRAIN_DISTANCE, 1).isEmpty()) {
            return;
        }
        if (!places.hasTerrain()) {
            throw ApiException.conflict("Auf diesem Server fehlen noch die Geländedaten für dieses Gebäude. "
                    + "Bitte wende dich an das Team.");
        }
        throw ApiException.badRequest(name + ": Im Umkreis von " + PlaceService.TERRAIN_DISTANCE / 1000 + " km "
                + switch (terrain) {
                    case "WATER" -> "gibt es kein größeres Gewässer.";
                    case "MOUNTAIN" -> "gibt es keine Berge oder Felsen.";
                    default -> "liegt keine Meeresküste.";
                });
    }

    /** Legt das Gebäude für einen Spieler oder einen Verbund an. Bezahlen, Bauzeit und Ereignisse übernimmt der Aufrufer. */
    public long insert(Plan plan, String name, Long userId, Long allianceId) {
        return db.sql("""
                        INSERT INTO buildings (user_id, alliance_id, type_id, name, place, geom, staffed)
                        VALUES (:user, :alliance, :type, :name, :place,
                                ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography, :alliance IS NOT NULL)
                        RETURNING id""")
                .param("user", userId, Types.BIGINT).param("alliance", allianceId, Types.BIGINT)
                .param("type", plan.type.id()).param("name", name.trim()).param("place", plan.place)
                .param("lat", plan.position.lat()).param("lon", plan.position.lon()).query(Long.class).single();
    }

    static void requireVolunteerOption(Catalog.BuildingType type) {
        if (!type.capacity().volunteerOption()) {
            throw ApiException.badRequest(type.name() + ": Hier gibt es keine ehrenamtliche Besetzung.");
        }
    }

    /** Wechselt zwischen ehrenamtlicher und hauptamtlicher Besetzung. Alle Fahrzeuge müssen auf der Wache stehen. */
    @Transactional
    public Building setVolunteer(long userId, long buildingId, boolean volunteer) {
        Building building = lock(buildingId).filter(b -> b.userId() == userId)
                .orElseThrow(() -> ApiException.notFound("Wache nicht gefunden."));
        requireVolunteerOption(catalog.buildingType(building.typeId()));
        building.requireFinished();
        if (building.volunteer() == volunteer) {
            return building;
        }
        if (volunteer) {
            centerIn(building).ifPresent(e -> {
                throw ApiException.conflict(e.name() + ": Die Disponenten hier arbeiten hauptamtlich, das geht nur mit einer hauptamtlich besetzten Wache.");
            });
        }
        if (building.staffingLockedUntil() != null) {
            throw ApiException.conflict("Du hast hier erst vor Kurzem gewechselt. Das geht nur alle "
                    + settings.getLong("volunteer.switchHours") + " Stunden.");
        }
        if (building.campaign() != null) {
            throw ApiException.conflict("Warte mit dem Wechsel, bis die laufende Personalwerbung beendet ist.");
        }
        if (db.sql("SELECT CASE WHEN school_trip OR staging_id IS NOT NULL THEN 0 ELSE status END FROM vehicles WHERE building_id = :id ORDER BY id FOR UPDATE").param("id", buildingId)
                .query(Integer.class).list().stream().anyMatch(s -> s != 2 && s != 6)) {
            throw ApiException.conflict("Dafür müssen alle Fahrzeuge auf der Wache stehen.");
        }
        db.sql("UPDATE buildings SET volunteer = :volunteer, volunteer_changed_at = :now WHERE id = :id")
                .param("volunteer", volunteer).param("now", Sql.ts(Sql.now())).param("id", buildingId).update();
        events.publishEvent(new StaffingChanged(buildingId, volunteer));
        events.publishEvent(new BuildingChanged(userId, buildingId));
        return find(buildingId).orElseThrow();
    }

    /** Erweiterung, die diese Wache zur Leitstelle macht, auch wenn sie noch im Bau ist. */
    Optional<Catalog.Extension> centerIn(Building building) {
        return catalog.buildingType(building.typeId()).extensions().stream().filter(Catalog.Extension::controlCenter)
                .filter(e -> building.extensions().contains(e.key())
                        || building.constructions().stream().anyMatch(c -> e.key().equals(c.key()))).findFirst();
    }

    /** Integrierte Leitstelle (ILS) oder Integrierte Regionalleitstelle (IRLS), nur eine Bezeichnung. */
    @Transactional
    public Building setControlKind(long userId, long buildingId, String kind) {
        Building building = lock(buildingId).filter(b -> b.userId() == userId && b.control() != null)
                .orElseThrow(() -> ApiException.notFound("Leitstelle nicht gefunden."));
        db.sql("UPDATE buildings SET control_kind = :kind WHERE id = :id").param("kind", kind).param("id", buildingId).update();
        changed(building);
        return find(buildingId).orElseThrow();
    }

    /** Vorgaben, was die Leitstelle übernimmt. */
    @Transactional
    public Building setRules(long userId, long buildingId, Rules rules) {
        Building building = lock(buildingId).filter(b -> b.userId() == userId && b.control() != null)
                .orElseThrow(() -> ApiException.notFound("Leitstelle nicht gefunden."));
        db.sql("UPDATE buildings SET control_rules = :rules::jsonb WHERE id = :id").param("rules", json.write(rules)).param("id", buildingId).update();
        changed(building);
        return find(buildingId).orElseThrow();
    }

    /** So viele Disponenten haben hier Platz. */
    public long desks(Building center) {
        return settings.getLong("dispatch.maxPerCenter") + center.control().gear().desks();
    }

    /**
     * Ordnet Wachen einer Leitstelle zu.
     *
     * @param centerId {@code null}: wieder die nächste
     */
    @Transactional
    public List<Building> assignCenter(long userId, Set<Long> stations, Long centerId) {
        // Alle vorab in fester Reihenfolge sperren, wie beim Alarmieren. Sonst warteten zwei Aufrufe aufeinander.
        TreeSet<Long> locked = new TreeSet<>(stations);
        if (centerId != null) {
            locked.add(centerId);
        }
        db.sql("SELECT id FROM buildings WHERE user_id = :user AND id IN (:ids) ORDER BY id FOR UPDATE").param("user", userId)
                .param("ids", locked.isEmpty() ? Set.of(0L) : locked).query(Long.class).list();
        List<Building> own = ofUser(userId);
        if (centerId != null && Centers.of(own).stream().noneMatch(c -> c.id() == centerId)) {
            throw ApiException.notFound("Leitstelle nicht gefunden.");
        }
        if (!own.stream().map(Building::id).collect(Collectors.toSet()).containsAll(stations)) {
            throw ApiException.notFound("Wache nicht gefunden.");
        }
        List<Building> before = own.stream().filter(b -> stations.contains(b.id()) && !Objects.equals(b.centerId(), centerId)).toList();
        before.forEach(b -> db.sql("UPDATE buildings SET center_id = :center WHERE id = :id")
                .param("center", centerId, Types.BIGINT).param("id", b.id()).update());
        before.forEach(this::changed);
        return ofUser(userId).stream().filter(b -> stations.contains(b.id())).toList();
    }

    /** Benennt ein Gebäude um. Der Aufrufer hat das Recht geprüft. */
    @Transactional
    public Building rename(Building building, String name) {
        db.sql("UPDATE buildings SET name = :name WHERE id = :id").param("name", name.strip()).param("id", building.id()).update();
        changed(building);
        return find(building.id()).orElseThrow();
    }

    /** Legt ein Gebäude ohne Bezahlung an (Admin-Bereich). */
    @Transactional
    public Building grant(Plan plan, String name, Long userId, Long allianceId) {
        long id = insert(plan, name, userId, allianceId);
        if (userId != null) {
            events.publishEvent(new BuildingBuilt(userId, id));
        }
        Building building = find(id).orElseThrow();
        changed(building);
        return building;
    }

    /**
     * Setzt Name, Ausbaustufe und Erweiterungen ohne Bezahlung (Admin-Bereich). Vorhandene Fahrzeuge und Personen
     * müssen danach noch Platz haben.
     */
    @Transactional
    public Building configure(long id, String name, int level, Set<String> extensions) {
        Building before = require(id);
        List<String> known = catalog.buildingType(before.typeId()).extensions().stream()
                .map(Catalog.Extension::key).toList();
        if (!known.containsAll(extensions)) {
            throw ApiException.badRequest("Diese Erweiterung gibt es hier nicht.");
        }
        db.sql("UPDATE buildings SET name = :name, level = :level, extensions_json = :extensions::jsonb, "
                        + "specialization = CASE WHEN jsonb_exists(:extensions::jsonb, specialization) "
                        + "THEN specialization END WHERE id = :id")
                .param("name", name.trim()).param("level", level)
                .param("extensions", json.write(known.stream().filter(extensions::contains).toList()))
                .param("id", id).update();
        Building after = find(id).orElseThrow();
        if (!hasRoom(after) && hasRoom(before) || !hasStorage(after) && hasStorage(before)
                || after.personnel() > after.personnelCapacity()
                && after.personnelCapacity() < before.personnelCapacity()
                || after.occupied() > after.beds() + after.cells()) {
            throw ApiException.conflict("Dafür sind noch zu viele Fahrzeuge oder Personen in diesem Gebäude.");
        }
        if (after.control() == null && before.control() != null && !before.control().dispatchers().isEmpty()) {
            throw ApiException.conflict("In dieser Leitstelle arbeiten noch Disponenten.");
        }
        if (lacksDesks(before, after)) {
            throw ApiException.conflict("In dieser Leitstelle arbeiten mehr Disponenten, als danach Platz hätten.");
        }
        if (after.control() != null && before.control() == null) {
            if (after.allianceId() != null || after.volunteer()) {
                throw ApiException.conflict("Eine Leitstelle gibt es nur in einer eigenen, hauptamtlich besetzten Wache.");
            }
        }
        changed(after);
        return after;
    }

    /** Fielen Arbeitsplätze weg, an denen noch jemand sitzt? */
    boolean lacksDesks(Building before, Building after) {
        return before.control() != null && after.control() != null && after.control().gear().desks() < before.control().gear().desks()
                && after.control().dispatchers().size() > desks(after);
    }

    /** Haben alle Fahrzeuge, Anhänger und Abrollbehälter dieser Wache einen Platz? */
    public boolean hasRoom(Building building) {
        return hasRoom(building, true);
    }

    /** Haben alle Fahrzeuge einen Platz? Überzählige Anhänger aus früheren Versionen stören dabei nicht. */
    public boolean hasVehicleRoom(Building building) {
        return hasRoom(building, false);
    }

    /** Ob auf der Wache noch Platz für ein weiteres Fahrzeug dieses Typs ist, ohne etwas einzufügen. */
    public boolean hasRoomFor(Building building, String vehicleKey) {
        return hasRoom(building, false, vehicleKey);
    }

    private boolean hasRoom(Building building, boolean strict) {
        return hasRoom(building, strict, null);
    }

    private boolean hasRoom(Building building, boolean strict, String more) {
        List<String> parked = new ArrayList<>(db.sql("SELECT t.key FROM vehicles v JOIN vehicle_types t ON t.id = v.type_id "
                        // Der Stellplatz eines verliehenen Fahrzeugs bleibt für seine Rückkehr frei.
                        + "WHERE v.building_id = :id OR v.id IN (SELECT l.vehicle_id FROM vehicle_loans l WHERE l.home_id = :id)")
                .param("id", building.id()).query(String.class).list());
        if (more != null) {
            parked.add(more);
        }
        return Parking.fits(building.slots(), built(building).filter(Catalog.Extension::flexible).mapToInt(Catalog.Extension::slots).sum(), built(building).flatMap(e -> e.bays().stream()).toList(),
                parked,
                equipmentTypes(building).filter(catalog.buildingType(building.typeId())::needsBay)
                        .map(Catalog.EquipmentType::key).toList(), strict);
    }

    /** Passen alle Rollcontainer dieser Wache in ihr Lager? */
    public boolean hasStorage(Building building) {
        return equipmentTypes(building).filter(t -> t.kind() == Catalog.EquipmentKind.MODULE)
                .mapToInt(Catalog.EquipmentType::size).sum() <= built(building).mapToInt(Catalog.Extension::storage).sum();
    }

    private Stream<Catalog.EquipmentType> equipmentTypes(Building building) {
        return building.equipment().stream().map(e -> catalog.equipmentType(e.typeId()));
    }

    private Stream<Catalog.Extension> built(Building building) {
        return building.unfinished() ? Stream.empty() : catalog.buildingType(building.typeId()).extensions().stream()
                .filter(e -> building.extensions().contains(e.key()));
    }

    /**
     * Beschränkt die Einsätze einer Wache auf eine Spezialisierung.
     *
     * @param key gebaute Erweiterung, {@code null} hebt die Beschränkung auf
     */
    @Transactional
    public Building specialize(long userId, long buildingId, String key) {
        Building building = lock(buildingId).filter(b -> b.userId() == userId)
                .orElseThrow(() -> ApiException.notFound("Wache nicht gefunden."));
        if (key != null && built(building).noneMatch(e -> e.key().equals(key) && e.specialization() != null)) {
            throw ApiException.badRequest("Diese Spezialisierung hat die Wache nicht.");
        }
        db.sql("UPDATE buildings SET specialization = :key WHERE id = :id").param("key", key, Types.VARCHAR)
                .param("id", buildingId).update();
        changed(building);
        return find(buildingId).orElseThrow();
    }

    /** Verlegt ein Gebäude. Fahrzeuge auf der Wache ziehen mit, die anderen kehren zum neuen Ort zurück. */
    @Transactional
    public Building move(long id, Plan plan) {
        require(id);
        db.sql("UPDATE buildings SET geom = ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography, place = :place, "
                        + "homes_json = NULL, muster_json = NULL WHERE id = :id")
                .param("lat", plan.position.lat()).param("lon", plan.position.lon()).param("place", plan.place)
                .param("id", id).update();
        db.sql("UPDATE vehicles v SET geom = b.geom, version = v.version + 1 FROM buildings b "
                        + "WHERE b.id = :id AND v.building_id = b.id AND v.status IN (2, 6) AND NOT v.school_trip AND v.staging_id IS NULL").param("id", id).update();
        Building after = find(id).orElseThrow();
        reset(after);
        changed(after);
        return after;
    }

    /** Löscht ein Gebäude samt Fahrzeugen und Personal. Niemand darf von dort oder dorthin unterwegs sein. */
    @Transactional
    public void delete(long id) {
        Building building = require(id);
        requireIdle(id);
        db.sql("DELETE FROM buildings WHERE id = :id").param("id", id).update();
        reset(building);
        if (building.allianceId() == null) {
            events.publishEvent(new BuildingRemoved(building.userId(), id));
        }
    }

    /** Sperrt die Fahrzeuge und stellt sicher, dass niemand von dort oder dorthin unterwegs ist. */
    void requireIdle(long id) {
        boolean busy = db.sql("SELECT CASE WHEN school_trip OR staging_id IS NOT NULL THEN 0 ELSE status END FROM vehicles WHERE building_id = :id ORDER BY id FOR UPDATE")
                .param("id", id).query(Integer.class).list().stream().anyMatch(s -> s != 2 && s != 6);
        if (busy) {
            throw ApiException.conflict("Fahrzeuge dieses Gebäudes sind noch unterwegs. Hole sie zuerst zurück.");
        }
        if (db.sql("SELECT EXISTS (SELECT 1 FROM vehicle_loans l JOIN vehicles v ON v.id = l.vehicle_id WHERE :id IN (l.home_id, v.building_id))").param("id", id)
                .query(Boolean.class).single()) {
            throw ApiException.conflict("Von hier ist ein Fahrzeug verliehen, oder hier steht ein geliehenes. Beende zuerst den Verleih.");
        }
        if (db.sql("SELECT EXISTS (SELECT 1 FROM refits r JOIN vehicles v ON v.id = r.vehicle_id WHERE :id IN (r.building_id, v.building_id))").param("id", id)
                .query(Boolean.class).single()) {
            throw ApiException.conflict("Hier wird gerade ein Fahrzeug umgerüstet. Warte, bis es fertig ist, oder brich die Umrüstung ab.");
        }
        if (db.sql("SELECT EXISTS (SELECT 1 FROM personnel p JOIN vehicles v ON v.id = p.trip_vehicle_id WHERE p.building_id = :id AND v.building_id <> :id)").param("id", id)
                .query(Boolean.class).single()) {
            throw ApiException.conflict("Hierher ist gerade Personal von einer anderen Wache unterwegs. Warte, bis es angekommen ist.");
        }
        if (db.sql("SELECT EXISTS (SELECT 1 FROM mission_persons WHERE building_id = :id "
                + "AND state IN ('TRANSPORT', 'HANDOVER'))").param("id", id).query(Boolean.class).single()) {
            throw ApiException.conflict("Es sind noch Transporte dorthin unterwegs.");
        }
    }

    /** Verschwundene und verlegte Gebäude kennt der Client nur nach dem Neuladen richtig. */
    private void reset(Building building) {
        (building.allianceId() == null ? List.of(building.userId())
                : db.sql("SELECT user_id FROM alliance_members WHERE alliance_id = :id")
                .param("id", building.allianceId()).query(Long.class).list())
                .forEach(id -> events.publishEvent(new StateReset(id)));
    }

    private Building require(long id) {
        return lock(id).orElseThrow(() -> ApiException.notFound("Gebäude nicht gefunden."));
    }

    /** Meldet eine Änderung an den Besitzer, also an einen Spieler oder an den ganzen Verbund. */
    public void changed(Building building) {
        events.publishEvent(building.allianceId() == null ? new BuildingChanged(building.userId(), building.id())
                : new AllianceBuildingChanged(building.allianceId(), building.id()));
    }

    /** Sperrt die Verbundsgebäude und stellt sicher, dass niemand mehr dorthin unterwegs ist. */
    public void requireNoArrivals(long allianceId) {
        db.sql("SELECT id FROM buildings WHERE alliance_id = :id ORDER BY id FOR UPDATE").param("id", allianceId)
                .query(Long.class).list();
        if (db.sql("SELECT EXISTS (SELECT 1 FROM mission_persons p JOIN buildings b ON b.id = p.building_id "
                        + "WHERE b.alliance_id = :id AND p.state IN ('TRANSPORT', 'HANDOVER'))")
                .param("id", allianceId).query(Boolean.class).single()) {
            throw ApiException.conflict("Es sind noch Transporte zu Verbundsgebäuden unterwegs. "
                    + "Versuche es in ein paar Minuten noch einmal.");
        }
    }

    /**
     * Ohne Fahrzeug gibt es keine Einnahmen. Bis zum ersten Grundfahrzeug muss
     * deshalb nach jeder Ausgabe eine Wache dafür stehen und das Geld dafür übrig sein. Aufruf nach der Buchung, die
     * das Konto bis zum Ende der Transaktion sperrt.
     */
    public void requireFirstVehicleAffordable(long userId) {
        requireFirstVehicleAffordable(userId, false);
    }

    /** @param demolished nach einem Abriss darf die Wache fehlen, wenn das Geld für einen neuen Anfang reicht */
    void requireFirstVehicleAffordable(long userId, boolean demolished) {
        List<Long> fleet = db.sql("SELECT type_id FROM vehicles WHERE user_id = :user "
                        + "UNION SELECT c.vehicle_type_id FROM constructions c JOIN buildings b ON b.id = c.building_id "
                        + "WHERE b.user_id = :user AND c.vehicle_type_id IS NOT NULL").param("user", userId)
                .query(Long.class).list();
        if (fleet.stream().anyMatch(type -> catalog.vehicleType(type).isBasic())) {
            return;
        }
        long credits = db.sql("SELECT " + EconomyService.FUNDS + " FROM users WHERE id = :user").param("user", userId)
                .query(Long.class).single();
        // Eine Wache im Bau zählt mit, sie hat nur noch keine Stellplätze.
        List<Building> own = ofUser(userId);
        List<Catalog.BuildingType> stations = own.stream().filter(b -> b.slots() > 0 || b.unfinished())
                .map(b -> catalog.buildingType(b.typeId())).filter(t -> t.baseSlots() > 0).toList();
        if (cheapestBasicVehicle(stations) <= credits) {
            return;
        }
        if (demolished) {
            int count = (int) own.stream().filter(b -> catalog.buildingType(b.typeId()).baseSlots() > 0).count();
            if (catalog.buildingTypes().stream().filter(t -> t.active() && t.baseSlots() > 0
                            && t.capacity().buildableBy(false) && t.capacity().buildingsNeeded(own.isEmpty()) <= own.size())
                    .anyMatch(t -> (own.isEmpty() ? prices.firstBuilding(t) : prices.building(t, count)) + cheapestBasicVehicle(List.of(t)) <= credits)) {
                return;
            }
            throw ApiException.conflict("Danach reichen deine Credits nicht für eine neue Wache mit einem ersten "
                    + "Fahrzeug, und du könntest nicht weiterspielen.");
        }
        throw ApiException.conflict("Dann könntest du dir kein erstes Fahrzeug mehr leisten. Baue zuerst eine "
                + "Wache deiner Organisation und kaufe dort ein Fahrzeug.");
    }

    /** So hoch, dass es niemand zahlen kann, wenn auf keine dieser Wachen ein Grundfahrzeug passt. */
    private long cheapestBasicVehicle(List<Catalog.BuildingType> stations) {
        return catalog.vehicleTypes().stream().filter(v -> v.active() && v.isBasic()
                        && stations.stream().anyMatch(s -> v.allowedBuildings().contains(s.key())
                                && s.unlocking(v.key()).isEmpty()))
                .mapToLong(v -> prices.vehicle(v.cost())).min().orElse(Long.MAX_VALUE / 2);
    }

    /** Sperrt die Gebäudezeile bis zum Ende der Transaktion und liest danach den aktuellen Stand. */
    public Optional<Building> lock(long id) {
        db.sql("SELECT id FROM buildings WHERE id = :id FOR UPDATE").param("id", id).query(Long.class).optional();
        return find(id);
    }

    public Optional<Building> find(long id) {
        return db.sql(SELECT + "WHERE b.id = :id").param("id", id).query(this::map).optional();
    }

    public List<Building> ofUser(long userId) {
        return db.sql(SELECT + "WHERE b.user_id = :user ORDER BY b.id").param("user", userId)
                .query(this::map).list();
    }

    /** Gebäude des Spielers und seines Verbunds, auch im Bau. */
    public List<Building> visibleTo(long userId) {
        return db.sql(SELECT + "WHERE b.user_id = :user OR b.alliance_id = (SELECT m.alliance_id "
                        + "FROM alliance_members m WHERE m.user_id = :user) ORDER BY b.id").param("user", userId)
                .query(this::map).list();
    }

    /** Davon die fertigen: Nur sie zählen für Einsätze, Transporte und Lehrgänge. */
    public List<Building> usableBy(long userId) {
        return visibleTo(userId).stream().filter(b -> !b.unfinished()).toList();
    }

    /** Laufende und kommende Dienste einer Wache mit Ehrenamtlichen. */
    public List<DutyPlan.Duty> duties(long userId, long buildingId) {
        return db.sql("SELECT duty_seed FROM buildings WHERE id = :id AND user_id = :user AND volunteer")
                .param("id", buildingId).param("user", userId).query(Long.class).optional()
                .map(seed -> DutyPlan.upcoming(seed, Sql.now()))
                .orElseThrow(() -> ApiException.notFound("Diese Wache hat keinen Dienstplan."));
    }

    /** Was die anderen Mitglieder eines Verbunds von einem Gebäude sehen. */
    public record MemberBuilding(long id, long userId, long typeId, String name, double lat, double lon) {
        public static MemberBuilding of(Building building) {
            return new MemberBuilding(building.id(), building.userId(), building.typeId(), building.name(),
                    building.lat(), building.lon());
        }
    }

    /** Fertige Gebäude der anderen Mitglieder. */
    public List<MemberBuilding> ofComrades(long userId) {
        return db.sql("""
                        SELECT b.id, b.user_id, b.type_id, b.name, ST_Y(b.geom::geometry) AS lat, ST_X(b.geom::geometry) AS lon
                        FROM alliance_members me JOIN alliance_members m ON m.alliance_id = me.alliance_id
                            JOIN buildings b ON b.user_id = m.user_id
                        WHERE me.user_id = :user AND m.user_id <> :user AND NOT EXISTS (SELECT 1 FROM constructions c
                            WHERE c.building_id = b.id AND c.kind = 'BUILDING') ORDER BY b.id""")
                .param("user", userId).query((rs, i) -> new MemberBuilding(rs.getLong(1), rs.getLong(2), rs.getLong(3),
                        rs.getString(4), rs.getDouble(5), rs.getDouble(6))).list();
    }

    /** Fertiges Krankenhaus, an dem Hubschrauber mit Patienten landen können. */
    public boolean canLand(Building building) {
        return building.beds() > 0 && catalog.buildingType(building.typeId()).landing(building.extensions());
    }

    public List<Building> ofAlliance(long allianceId) {
        return db.sql(SELECT + "WHERE b.alliance_id = :id ORDER BY b.id").param("id", allianceId)
                .query(this::map).list();
    }

    private Building map(ResultSet rs, int row) throws SQLException {
        Catalog.BuildingType type = catalog.buildingType(rs.getLong("type_id"));
        int level = rs.getInt("level");
        List<String> keys = json.read(rs.getString("extensions_json"), STRINGS);
        List<Construction> constructions = json.read(rs.getString("constructions"), CONSTRUCTIONS);
        // 0 bis zur Fertigstellung: Damit ist ein Gebäude im Bau überall im Spiel noch nicht nutzbar.
        int ready = constructions.stream().anyMatch(c -> c.kind == Work.BUILDING) ? 0 : 1;
        boolean station = type.baseSlots() > 0;
        // Ohne Stellplätze vervielfacht die Stufe die Grundausstattung, das geht nur im Admin-Bereich.
        int factor = station ? ready : ready * (1 + level);
        Catalog.Levels levels = type.capacity().levels();
        var built = type.extensions().stream().filter(e -> ready > 0 && keys.contains(e.key())).toList();
        return new Building(rs.getLong("id"), rs.getLong("user_id"), rs.getLong("type_id"), rs.getString("name"),
                rs.getString("place"),
                rs.getDouble("lat"), rs.getDouble("lon"), level,
                ready * ((station ? type.baseSlots() + level : 0) + rs.getInt("bonus_slots"))
                        + built.stream().mapToInt(Catalog.Extension::slots).sum(), keys,
                type.capacity().beds() * factor + built.stream().mapToInt(Catalog.Extension::beds).sum(),
                type.capacity().cells() * factor + built.stream().mapToInt(Catalog.Extension::cells).sum(),
                Stream.concat(type.capacity().departments().stream().filter(d -> ready > 0),
                        built.stream().flatMap(e -> e.departments().stream())).distinct().toList(),
                rs.getInt("occupied"), rs.getInt("personnel"),
                type.capacity().personnel() * factor + (levels == null ? 0 : levels.personnel() * level * ready)
                        + built.stream().mapToInt(Catalog.Extension::personnel).sum(),
                type.capacity().classrooms() * factor + built.stream().mapToInt(Catalog.Extension::classrooms).sum(),
                type.capacity().seats(), json.read(rs.getString("courses"), COURSES),
                Sql.nullableLong(rs, "alliance_id"), rs.getBoolean("volunteer"), staffingLock(rs),
                rs.getString("campaign") == null ? null : json.read(rs.getString("campaign"), Campaign.class),
                rs.getBoolean("volunteer") && DutyPlan.onDuty(rs.getLong("duty_seed"), Sql.now()), muster(rs),
                constructions, ready == 0 ? Map.of() : bonuses(type, built),
                json.read(rs.getString("equipment"), EQUIPMENT), rs.getString("specialization"),
                !type.capacity().controlCenter() && built.stream().noneMatch(Catalog.Extension::controlCenter) ? null : new Control(Optional.ofNullable(rs.getString("control_kind")).orElse("ILS"),
                        json.read(rs.getString("dispatchers"), DISPATCHERS), built.stream().map(Catalog.Extension::control).filter(Objects::nonNull)
                        .reduce(Catalog.Control.NONE, Catalog.Control::plus),
                        Optional.ofNullable(rs.getString("control_rules")).map(r -> json.read(r, Rules.class)).orElse(Rules.DEFAULT)),
                rs.getInt("shared_rooms"), rs.getLong("course_fee"), Sql.nullableLong(rs, "center_id"));
    }

    private static Map<String, Integer> bonuses(Catalog.BuildingType type, List<Catalog.Extension> built) {
        Map<String, Integer> result = new TreeMap<>();
        if (type.capacity().bonus() > 0) {
            type.capacity().departments().forEach(d -> result.put(d, type.capacity().bonus()));
        }
        built.stream().filter(e -> e.bonus() > 0)
                .forEach(e -> e.departments().forEach(d -> result.merge(d, e.bonus(), Math::max)));
        return result;
    }

    private Muster muster(ResultSet rs) throws SQLException {
        String stored = rs.getString("muster_json");
        Muster muster = stored == null ? null : json.read(stored, Muster.class);
        return muster == null || !muster.readyAt.isAfter(Sql.now()) ? null : muster;
    }

    /** Anfahrtswege der Freiwilligen, {@code null} wenn sie noch nicht berechnet sind. */
    public List<Route> homes(long id) {
        return db.sql("SELECT homes_json::text FROM buildings WHERE id = :id").param("id", id)
                .query((rs, i) -> Optional.ofNullable(rs.getString(1))).optional().flatMap(h -> h)
                .map(h -> json.read(h, ROUTES)).orElse(null);
    }

    /** @param position für diesen Ort sind sie berechnet. Ist die Wache inzwischen umgezogen, gelten sie nicht. */
    public void setHomes(long id, LatLon position, List<Route> homes) {
        db.sql("UPDATE buildings SET homes_json = :homes::jsonb WHERE id = :id AND homes_json IS NULL "
                        + "AND ST_Y(geom::geometry) = :lat AND ST_X(geom::geometry) = :lon")
                .param("lat", position.lat()).param("lon", position.lon()).param("homes", json.write(homes)).param("id", id).update();
    }

    /** Das Gebäude muss gesperrt sein. */
    public void setMuster(Building building, Muster muster) {
        db.sql("UPDATE buildings SET muster_json = :muster::jsonb WHERE id = :id")
                .param("muster", muster == null ? null : json.write(muster), Types.VARCHAR)
                .param("id", building.id()).update();
        changed(building);
    }

    private Instant staffingLock(ResultSet rs) throws SQLException {
        Instant changed = Sql.instant(rs, "volunteer_changed_at");
        Instant until = changed == null ? null
                : changed.plus(Duration.ofHours(settings.getLong("volunteer.switchHours")));
        return until == null || until.isBefore(Sql.now()) ? null : until;
    }
}
