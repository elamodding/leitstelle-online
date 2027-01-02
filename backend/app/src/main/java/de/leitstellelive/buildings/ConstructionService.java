package de.leitstellelive.buildings;

import de.leitstellelive.core.GameEvents.StaffArrived;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService.Construction;
import de.leitstellelive.buildings.BuildingService.Plan;
import de.leitstellelive.buildings.BuildingService.Work;
import de.leitstellelive.content.Catalog.BuildingType;
import de.leitstellelive.content.Catalog.Extension;
import de.leitstellelive.content.Catalog.Levels;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.BuildingBuilt;
import de.leitstellelive.core.GameEvents.BuildingChanged;
import de.leitstellelive.core.GameEvents.ConstructionFinished;
import de.leitstellelive.core.GameEvents.PurchaseRefunded;
import de.leitstellelive.core.GameEvents.VehicleBought;
import de.leitstellelive.core.GameEvents.StartEquipmentOrdered;
import de.leitstellelive.core.GameEvents.VehicleOrdered;
import de.leitstellelive.core.GameEvents.WorkDone;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.economy.Prices;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.rewards.BoosterService.Kind;
import de.leitstellelive.rewards.BoosterService;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.users.UserService;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Bauen, ausbauen und abreißen. Alles braucht Bauzeit, die sich gegen Credits überspringen lässt. Bezahlt wird bei
 * Baubeginn. Verbundsgebäude nutzen dieselben Abläufe mit der Verbundskasse als {@link Account}.
 */
@Service
public class ConstructionService implements JobHandler {

    /** Konto, das zahlt oder etwas zurückbekommt. */
    public interface Account {
        void book(long amount, String reason, String refType, long buildingId);
    }

    /**
     * Folgen eines Abrisses.
     *
     * @param refund    Erstattung aller Ausgaben für das Gebäude und dort gekaufte Fahrzeuge
     * @param fee       Kosten des Abrisses
     * @param freeUntil bis dahin ist er kostenlos und wird alles erstattet
     */
    public record Demolition(long refund, long fee, Instant freeUntil) {
    }

    /** @param nextAt vorher geht es nicht noch einmal, sonst {@code null} */
    public record Relocation(long fee, Instant freeUntil, Instant nextAt) {
    }

    static final String JOB = "building.construction";
    /** So viele Bauarbeiten laufen in einem Gebäude höchstens gleichzeitig. */
    public static final int PARALLEL = 2;

    private final JdbcClient db;
    private final BuildingService buildings;
    private final Catalog catalog;
    private final EconomyService economy;
    private final Prices prices;
    private final GameSettings settings;
    private final JobService jobs;
    private final BoosterService boosters;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;
    private final UserService users;

    ConstructionService(JdbcClient db, BuildingService buildings, Catalog catalog, EconomyService economy,
                        Prices prices, GameSettings settings, JobService jobs, BoosterService boosters, ApplicationEventPublisher events,
                        TransactionTemplate tx, UserService users) {
        this.db = db;
        this.buildings = buildings;
        this.catalog = catalog;
        this.economy = economy;
        this.prices = prices;
        this.settings = settings;
        this.jobs = jobs;
        this.boosters = boosters;
        this.events = events;
        this.tx = tx;
        this.users = users;
    }

    /**
     * Womit eine neue Wache beginnt.
     *
     * @param extension Erweiterung, die von Anfang an gebaut ist, {@code null} ohne
     */
    public record Start(VehicleType vehicle, String extension) {
    }

    /**
     * @param volunteer    Freiwillige Feuerwehr statt Berufsfeuerwehr, nur bei Gebäudetypen mit dieser Auswahl
     * @param kind         Art der Wache, z. B. Werkfeuerwehr: eine Erweiterung mit {@code atBuild}, {@code null} ohne
     * @param first        prüft und nennt das erste Fahrzeug, das mit der Wache fertig wird, {@code null} ohne
     */
    public Building build(long userId, String typeKey, String name, LatLon position, boolean volunteer, String kind,
                          Function<BuildingType, Start> first) {
        return build(userId, buildings.plan(typeKey, position, false), name, volunteer, kind, first);
    }

    /** Wie oben, der Bauplatz ist schon geprüft. Nur so darf der Aufruf in einer Transaktion stehen, denn das Prüfen fragt den Routing-Dienst. */
    public Building build(long userId, Plan plan, String name, boolean volunteer, String kind, Function<BuildingType, Start> first) {
        if (volunteer) {
            BuildingService.requireVolunteerOption(plan.type());
        }
        Extension special = kind == null ? null : plan.type().extensions().stream().filter(e -> e.atBuild() && e.key().equals(kind)).findFirst()
                .orElseThrow(() -> ApiException.badRequest(plan.type().name() + ": Diese Art gibt es hier nicht."));
        return tx.execute(status -> {
            // Zwei gleichzeitige Bauten dürfen nicht beide als kostenlose erste Wache zählen.
            db.sql("SELECT pg_advisory_xact_lock(7801, CAST(:id AS int))").param("id", userId).query(rs -> { });
            boolean allFirst = buildings.ofUser(userId).isEmpty();
            requireExperience(userId, plan.type(), allFirst);
            int most = plan.type().capacity().maxPerPlayer();
            if (most > 0 && buildings.ofUser(userId).stream().filter(b -> b.typeId() == plan.type().id()).count() >= most) {
                throw ApiException.conflict(plan.type().name() + ": Davon kannst du höchstens " + most + " haben.");
            }
            Start start = first == null ? new Start(null, null) : first.apply(plan.type());
            VehicleType vehicle = start.vehicle();
            long cost = price(userId, plan.type());
            long id = buildings.insert(plan, name, userId, null);
            db.sql("UPDATE buildings SET volunteer = :volunteer WHERE id = :id").param("volunteer", volunteer)
                    .param("id", id).update();
            if (start.extension() != null) {
                db.sql("UPDATE buildings SET extensions_json = jsonb_build_array(:key::text) WHERE id = :id")
                        .param("key", start.extension()).param("id", id).update();
            }
            if (special != null) {
                db.sql("UPDATE buildings SET extensions_json = extensions_json || jsonb_build_array(:key::text) WHERE id = :id")
                        .param("key", special.key()).param("id", id).update();
            }
            // Vor der Buchung, damit der Generator-Job wie im Einsatzablauf vor dem Konto gesperrt wird.
            events.publishEvent(new BuildingChanged(userId, id));
            economy.book(userId, -cost, "Bau: " + name.trim(), "building", id);
            if (special != null) {
                economy.book(userId, -prices.building(special.cost()), "Art der Wache: " + special.name() + ", " + name.trim(), "building", id);
            }
            if (vehicle != null) {
                economy.book(userId, -prices.vehicle(vehicle.cost()), "Fahrzeugkauf: " + vehicle.shortName() + " für "
                        + name.trim(), "vehicle-order", id);
                events.publishEvent(new VehicleBought(userId));
                if (allFirst && !plan.type().capacity().startEquipment().isEmpty()) {
                    events.publishEvent(new StartEquipmentOrdered(userId, id, plan.type().capacity().startEquipment()));
                }
            }
            begin(buildings.find(id).orElseThrow(), Work.BUILDING, null, vehicle,
                    Math.max(plan.type().capacity().buildMinutes(), special == null ? 0 : special.minutes()));
            buildings.requireFirstVehicleAffordable(userId);
            return buildings.find(id).orElseThrow();
        });
    }

    /** So viel kostet dieses Gebäude den Spieler als nächstes. */
    public long price(long userId, BuildingType type) {
        return buildings.ofUser(userId).isEmpty() ? prices.firstBuilding(type) : prices.building(type, stationsOf(userId));
    }

    private void requireExperience(long userId, BuildingType type, boolean first) {
        int required = type.capacity().buildingsNeeded(first);
        long finished = buildings.ofUser(userId).stream().filter(b -> !b.unfinished()).count();
        long missing = required - finished;
        if (missing > 0) {
            throw ApiException.conflict(type.name() + ": Dafür brauchst du zuerst " + required
                    + " eigene fertige Gebäude, es fehlen noch " + missing + ".");
        }
        String needs = type.capacity().needs();
        if (needs != null && buildings.ofUser(userId).stream().noneMatch(b -> !b.unfinished() && catalog.buildingType(b.typeId()).key().equals(needs))) {
            throw ApiException.conflict(type.name() + ": Dafür brauchst du zuerst: " + catalog.buildingTypes().stream()
                    .filter(t -> t.key().equals(needs)).map(BuildingType::name).findFirst().orElse(needs) + ".");
        }
    }

    /** Zahl der eigenen Gebäude mit Stellplätzen in der Grundausstattung. */
    private int stationsOf(long userId) {
        return (int) buildings.ofUser(userId).stream()
                .filter(b -> catalog.buildingType(b.typeId()).baseSlots() > 0).count();
    }

    @Transactional
    public Building extend(long userId, long buildingId, String key) {
        Building building = own(userId, buildingId);
        buildings.changed(building);
        extend(building, key, account(userId));
        buildings.requireFirstVehicleAffordable(userId);
        return buildings.find(buildingId).orElseThrow();
    }

    @Transactional
    public Building raise(long userId, long buildingId) {
        Building building = own(userId, buildingId);
        buildings.changed(building);
        raise(building, account(userId));
        buildings.requireFirstVehicleAffordable(userId);
        return buildings.find(buildingId).orElseThrow();
    }

    @Transactional
    public Building skip(long userId, long buildingId, long constructionId) {
        Building building = own(userId, buildingId);
        buildings.changed(building);
        // Das allererste Gebäude soll niemanden beim Einstieg aufhalten, in der Übungsstadt gar keines.
        boolean free = users.isPracticing(userId) || building.unfinished() && buildings.ofUser(userId).size() == 1;
        skip(building, constructionId, free, account(userId));
        buildings.requireFirstVehicleAffordable(userId);
        return buildings.find(buildingId).orElseThrow();
    }

    public Demolition demolition(long userId, long buildingId) {
        return demolition(buildings.find(buildingId).filter(b -> b.userId() == userId)
                .orElseThrow(ConstructionService::notFound));
    }

    @Transactional
    public void demolish(long userId, long buildingId, long acceptedFee) {
        demolish(own(userId, buildingId), acceptedFee, account(userId));
        buildings.requireFirstVehicleAffordable(userId, true);
    }

    public Relocation relocation(long userId, long buildingId) {
        return relocation(buildings.find(buildingId).filter(b -> b.userId() == userId)
                .orElseThrow(ConstructionService::notFound));
    }

    public Building relocate(long userId, long buildingId, LatLon position, long acceptedFee) {
        // Der Bauplatz wird vor der Transaktion geprüft, denn das fragt den Routing-Dienst.
        Plan plan = buildings.planMove(buildings.find(buildingId).filter(b -> b.userId() == userId)
                .orElseThrow(ConstructionService::notFound), position);
        return tx.execute(status -> {
            if (users.isPracticing(userId)) {
                throw ApiException.conflict("In der Übungsstadt bleiben die Gebäude, wo sie sind.");
            }
            relocate(own(userId, buildingId), plan, acceptedFee, account(userId));
            buildings.requireFirstVehicleAffordable(userId);
            return buildings.find(buildingId).orElseThrow();
        });
    }

    public Building rename(long userId, long buildingId, String name) {
        return tx.execute(status -> buildings.rename(own(userId, buildingId), name));
    }

    private Building own(long userId, long buildingId) {
        return buildings.lock(buildingId).filter(b -> b.userId() == userId)
                .orElseThrow(ConstructionService::notFound);
    }

    private static ApiException notFound() {
        return ApiException.notFound("Gebäude nicht gefunden.");
    }

    private Account account(long userId) {
        return (amount, reason, refType, id) -> economy.book(userId, amount, reason, refType, id);
    }

    // Ab hier: Das Gebäude ist gesperrt, und der Aufrufer hat das Recht geprüft.

    /** Beginnt den Bau eines Verbundsgebäudes. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void begin(Building building) {
        begin(building, Work.BUILDING, null, null,
                catalog.buildingType(building.typeId()).capacity().buildMinutes());
    }

    /** Baut eine Erweiterung, z. B. eine Fachabteilung oder zusätzliche Betten. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void extend(Building building, String key, Account account) {
        List<Extension> offers = catalog.buildingType(building.typeId()).extensions();
        Extension extension = offers.stream().filter(e -> e.key().equals(key)).findFirst()
                .orElseThrow(() -> ApiException.badRequest("Diese Erweiterung gibt es hier nicht."));
        if (building.extensions().contains(key)) {
            throw ApiException.conflict("Diese Erweiterung ist bereits gebaut.");
        }
        if (building.constructions().stream().anyMatch(c -> key.equals(c.key()))) {
            throw ApiException.conflict("Diese Erweiterung ist schon im Bau.");
        }
        if (extension.atBuild()) {
            throw ApiException.conflict(extension.name() + ": Das wählst du beim Bau einer neuen Wache, nachträglich geht es nicht.");
        }
        if (building.allianceId() != null && extension.station()) {
            throw ApiException.conflict("Fahrzeuge gibt es nur in eigenen Gebäuden, nicht in denen des Verbunds.");
        }
        if (extension.controlCenter() && (building.allianceId() != null || building.volunteer())) {
            throw ApiException.conflict(extension.name() + ": Das geht nur in einer eigenen, hauptamtlich besetzten Wache.");
        }
        requireCapacity(building);
        List<String> missing = offers.stream().filter(e -> extension.requires().contains(e.key())
                && !building.extensions().contains(e.key())).map(Extension::name).toList();
        if (!missing.isEmpty()) {
            throw ApiException.conflict(extension.name() + ": Zuerst brauchst du hier " + String.join(" und ", missing)
                    + ".");
        }
        if (building.beds() < extension.minBeds()) {
            throw ApiException.conflict(extension.name() + ": Dafür braucht das Haus mindestens " + extension.minBeds()
                    + " Betten.");
        }
        // Ohne Gewässer in der Nähe bekäme eine Feuerwache mit Wasserrettung keine Einsätze dafür.
        catalog.buildingTypes().stream().filter(t -> t.key().equals(extension.countsAs()))
                .forEach(t -> buildings.requireTerrain(t, extension.name(), building.position()));
        account.book(-prices.building(extension.cost()), "Erweiterung: " + extension.name() + ", " + building.name(),
                "building", building.id());
        requireShare(building, extension);
        begin(building, Work.EXTENSION, key, null, extension.minutes());
    }

    /**
     * Manche Erweiterungen gibt es nur in jedem x-ten Gebäude eines Typs. Aufruf nach der Buchung: Sie sperrt das Konto,
     * zwei gleichzeitige Bauten in verschiedenen Gebäuden zählen sich deshalb gegenseitig mit.
     */
    private void requireShare(Building building, Extension extension) {
        if (extension.perBuildings() == 0) {
            return;
        }
        List<Building> same = (building.allianceId() == null ? buildings.ofUser(building.userId())
                : buildings.ofAlliance(building.allianceId())).stream().filter(b -> b.typeId() == building.typeId()).toList();
        long finished = same.stream().filter(b -> !b.unfinished()).count();
        long used = same.stream().filter(b -> b.extensions().contains(extension.key())
                || b.constructions().stream().anyMatch(c -> extension.key().equals(c.key()))).count();
        if (used >= finished / extension.perBuildings()) {
            throw ApiException.conflict(extension.name() + ": Das geht nur in jedem " + extension.perBuildings()
                    + ". fertigen Gebäude dieser Art. Du hast " + finished + ", ausgebaut oder im Bau: " + used + ".");
        }
    }

    /** Baut die nächste Ausbaustufe. Es geht nur eine nach der anderen. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void raise(Building building, Account account) {
        Levels levels = catalog.buildingType(building.typeId()).capacity().levels();
        if (levels == null) {
            throw ApiException.badRequest("Dieses Gebäude hat keine Ausbaustufen.");
        }
        if (building.constructions().stream().anyMatch(c -> c.kind() == Work.LEVEL)) {
            throw ApiException.conflict("Die nächste Ausbaustufe ist schon im Bau.");
        }
        int next = building.level() + 1;
        if (next > levels.max()) {
            throw ApiException.conflict("Die höchste Ausbaustufe ist erreicht.");
        }
        requireCapacity(building);
        account.book(-prices.building(levels.cost() * next), "Ausbaustufe " + next + ": " + building.name(),
                "building", building.id());
        begin(building, Work.LEVEL, null, null, levels.minutes() * next);
    }

    private static void requireCapacity(Building building) {
        building.requireFinished();
        if (building.constructions().size() >= PARALLEL) {
            throw ApiException.conflict("Hier laufen schon " + PARALLEL + " Bauarbeiten. Warte, bis eine fertig ist.");
        }
    }

    private void begin(Building building, Work kind, String key, VehicleType vehicle, int minutes) {
        Instant now = Sql.now();
        long seconds = Math.min(Math.round(minutes * 60 * settings.getDouble("construction.timeFactor")),
                settings.getLong("construction.maxHours") * 3600);
        double pace = pace(building);
        seconds = Math.round(seconds / pace);
        Instant endsAt = now.plusSeconds(seconds);
        long id = db.sql("INSERT INTO constructions (building_id, kind, key, vehicle_type_id, started_at, ends_at, pace) "
                        + "VALUES (:building, :kind, :key, :vehicle, :start, :end, :pace) RETURNING id")
                .param("building", building.id()).param("kind", kind.name()).param("key", key, Types.VARCHAR)
                .param("vehicle", vehicle == null ? null : vehicle.id(), Types.BIGINT).param("start", Sql.ts(now))
                .param("end", Sql.ts(endsAt)).param("pace", pace).query(Long.class).single();
        if (endsAt.isAfter(now)) {
            jobs.schedule(JOB, id, endsAt);
        } else {
            finish(building, new Construction(id, kind, key, vehicle == null ? null : vehicle.key(), now, endsAt));
        }
    }

    private double pace(Building building) {
        return building.allianceId() == null ? boosters.factor(building.userId(), Kind.BUILD)
                : boosters.allianceFactor(building.allianceId(), Kind.BUILD);
    }

    /** Ein Booster beginnt: Die Restzeit laufender Bauarbeiten schrumpft. Jede bekommt das nur einmal, auch bei mehreren nacheinander. */
    void applyBooster(long boosterId) {
        BoosterService.Booster booster = boosters.running(boosterId).orElse(null);
        if (booster == null) {
            return;
        }
        List<Building> sites = new ArrayList<>();
        boosters.reached(booster).forEach(id -> sites.addAll(buildings.ofUser(id)));
        if (booster.allianceId() != null) {
            sites.addAll(buildings.ofAlliance(booster.allianceId()));
        }
        sites.stream().filter(b -> !b.constructions().isEmpty()).map(Building::id).sorted()
                .forEach(id -> tx.executeWithoutResult(status -> buildings.lock(id).ifPresent(this::hurry)));
    }

    private void hurry(Building building) {
        double pace = pace(building);
        Instant now = Sql.now();
        Map<Long, Instant> ends = new TreeMap<>();
        db.sql("SELECT id, ends_at, pace FROM constructions WHERE building_id = :id AND pace < :pace AND ends_at > :now")
                .param("id", building.id()).param("pace", pace).param("now", Sql.ts(now)).query(rs -> {
                    long left = Duration.between(now, Sql.instant(rs, "ends_at")).toMillis();
                    ends.put(rs.getLong("id"), now.plusMillis(Math.round(left * rs.getDouble("pace") / pace)));
                });
        ends.forEach((id, end) -> {
            db.sql("UPDATE constructions SET ends_at = :end, pace = :pace WHERE id = :id").param("end", Sql.ts(end)).param("pace", pace)
                    .param("id", id).update();
            // Der Job für das alte Ende findet den Bau dann nicht mehr.
            jobs.schedule(JOB, id, end);
        });
        if (!ends.isEmpty()) {
            buildings.changed(building);
        }
    }

    @Component
    static class BoosterHandler implements JobHandler {

        private final ConstructionService constructions;

        BoosterHandler(ConstructionService constructions) {
            this.constructions = constructions;
        }

        @Override
        public String type() {
            return BoosterService.BUILD_JOB;
        }

        @Override
        public Instant run(long boosterId) {
            constructions.applyBooster(boosterId);
            return null;
        }
    }

    /** Stellt einen Bau gegen Credits sofort fertig. Der Preis richtet sich nach der Restzeit. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void skip(Building building, long constructionId, boolean free, Account account) {
        Construction construction = building.constructions().stream().filter(c -> c.id() == constructionId).findFirst()
                .orElseThrow(() -> ApiException.conflict("Dieser Bau ist schon fertig."));
        long seconds = Math.max(0, Duration.between(Sql.now(), construction.endsAt()).toSeconds());
        long price = free ? 0 : (seconds + 59) / 60 * settings.getLong("construction.skipPerMinute");
        if (price > 0) {
            account.book(-price, "Bauzeit übersprungen: " + building.name(), "building", building.id());
        }
        finish(building, construction);
    }

    private void finish(Building building, Construction construction) {
        db.sql("DELETE FROM constructions WHERE id = :id").param("id", construction.id()).update();
        switch (construction.kind()) {
            case EXTENSION -> {
                db.sql("UPDATE buildings SET extensions_json = extensions_json || to_jsonb(:key::text) "
                                + "WHERE id = :id AND NOT jsonb_exists(extensions_json, :key)")
                        .param("key", construction.key()).param("id", building.id()).update();
                Extension extension = catalog.buildingType(building.typeId()).extensions().stream()
                        .filter(e -> e.key().equals(construction.key())).findFirst().orElse(null);
                if (extension != null) {
                    settle(building, extension);
                }
            }
            case LEVEL -> db.sql("UPDATE buildings SET level = level + 1 WHERE id = :id").param("id", building.id())
                    .update();
            case BUILDING -> {
                if (building.allianceId() == null) {
                    events.publishEvent(new BuildingBuilt(building.userId(), building.id()));
                    catalog.buildingType(building.typeId()).extensions().stream()
                            .filter(e -> e.atBuild() && building.extensions().contains(e.key())).forEach(e -> settle(building, e));
                    if (construction.vehicle() != null) {
                        events.publishEvent(new VehicleOrdered(building.userId(), building.id(),
                                construction.vehicle()));
                    }
                }
            }
        }
        if (building.allianceId() == null) {
            events.publishEvent(new WorkDone(building.userId()));
        }
        buildings.changed(building);
    }

    /** Was eine fertige Erweiterung über ihren Eintrag am Gebäude hinaus mitbringt. */
    private void settle(Building building, Extension extension) {
        if ((extension.staff() > 0 || !extension.trained().isEmpty()) && building.allianceId() == null) {
            events.publishEvent(new StaffArrived(building.id(), extension.staff(),
                    extension.trained().stream().collect(Collectors.toMap(Catalog.TrainingNeed::key, Catalog.TrainingNeed::count, Math::max))));
        }
        if (extension.specialization() != null) {
            // Die erste Spezialisierung gilt sofort, zwischen mehreren wählt der Spieler selbst.
            db.sql("UPDATE buildings SET specialization = coalesce(specialization, :key) WHERE id = :id")
                    .param("key", extension.key()).param("id", building.id()).update();
        }
    }

    public Demolition demolition(Building building) {
        Instant built = db.sql("SELECT created_at FROM buildings WHERE id = :id").param("id", building.id())
                .query((rs, i) -> Sql.instant(rs, "created_at")).single();
        Instant freeUntil = built.plus(Duration.ofHours(settings.getLong("demolition.refundHours")));
        if (freeUntil.isAfter(Sql.now())) {
            return new Demolition(Math.max(0, paid(building, built)), 0, freeUntil);
        }
        long price = prices.building(catalog.buildingType(building.typeId()).cost());
        // Den Landeplatz haben viele Krankenhäuser geschenkt bekommen, er verteuert den Abriss deshalb nicht.
        int stages = 1 + building.level() + (int) catalog.buildingType(building.typeId()).extensions().stream()
                .filter(e -> building.extensions().contains(e.key()) && !e.helipad()).count();
        return new Demolition(0, price * settings.getLong("demolition.feePercent") * stages / 100, freeUntil);
    }

    /** Fertige Bauarbeiten, die der Spieler beauftragt hat. Eine Erweiterung, mit der die Wache begann, gehört nicht dazu. */
    private int works(Building building) {
        if (building.constructions().stream().anyMatch(c -> c.kind() == Work.BUILDING)) {
            return 0;
        }
        int ordered = db.sql("SELECT count(*) FILTER (WHERE reason LIKE 'Erweiterung: %') - count(*) FILTER (WHERE reason LIKE 'Bau abgebrochen: %') "
                        + "FROM transactions WHERE user_id = :user AND ref_type = 'building' AND ref_id = :id")
                .param("user", building.userId()).param("id", building.id()).query(Integer.class).single();
        int running = (int) building.constructions().stream().filter(c -> c.kind() == Work.EXTENSION).count();
        return 1 + building.level() + Math.max(0, ordered - running);
    }

    /** Wann die Fahrzeuge bezahlt wurden, die hier noch stehen oder bestellt sind. Geschenkte gehören nicht dazu. */
    private List<Instant> purchases(Building building) {
        return db.sql("SELECT t.created_at FROM transactions t WHERE t.user_id = :user AND (t.ref_type = 'vehicle-order' AND t.ref_id = :id "
                        + "OR t.ref_type = 'vehicle' AND t.reason LIKE 'Fahrzeugkauf: %' AND t.ref_id IN "
                        + "(SELECT v.id FROM vehicles v WHERE v.building_id = :id AND v.bought_in = :id))")
                .param("user", building.userId()).param("id", building.id()).query((rs, i) -> Sql.instant(rs, "created_at")).list();
    }

    /** Fahrzeuge und Ausrüstung zählen nur, wenn sie hier gekauft wurden und noch hier stehen. */
    private long paid(Building building, Instant built) {
        return db.sql(building.allianceId() != null
                        ? "SELECT coalesce(-sum(amount), 0)::bigint FROM alliance_transactions WHERE building_id = :id"
                        : """
                        SELECT coalesce(-sum(t.amount), 0)::bigint FROM transactions t WHERE t.user_id = :user
                            AND (t.ref_type IN ('building', 'vehicle-order') AND t.ref_id = :id
                                OR t.ref_type = 'vehicle' AND t.created_at >= :built AND t.ref_id IN (
                                    SELECT v.id FROM vehicles v WHERE v.building_id = :id AND v.bought_in = :id)
                                OR t.ref_type = 'equipment' AND t.created_at >= :built AND t.ref_id IN (
                                    SELECT e.id FROM equipment e WHERE e.building_id = :id AND e.bought_in = :id))""")
                .param("id", building.id()).param("user", building.userId()).param("built", Sql.ts(built))
                .query(Long.class).single();
    }

    /**
     * Was das Verschieben kostet: anfangs nichts, denn wer sich beim Platzieren vertan hat, soll nicht dafür zahlen.
     *
     * @param nextAt vorher geht es nicht noch einmal, {@code null} wenn es sofort geht
     */
    public Relocation relocation(Building building) {
        return db.sql("SELECT created_at, moved_at FROM buildings WHERE id = :id").param("id", building.id()).query((rs, i) -> {
            Instant freeUntil = Sql.instant(rs, "created_at").plus(Duration.ofHours(settings.getLong("relocation.freeHours")));
            if (freeUntil.isAfter(Sql.now())) {
                return new Relocation(0, freeUntil, null);
            }
            Instant moved = Sql.instant(rs, "moved_at");
            Instant next = moved == null ? null : moved.plus(Duration.ofHours(settings.getLong("relocation.waitHours")));
            long price = prices.building(catalog.buildingType(building.typeId()).cost());
            return new Relocation(price * settings.getLong("relocation.feePercent") / 100, freeUntil,
                    next != null && next.isAfter(Sql.now()) ? next : null);
        }).single();
    }

    /** Verschiebt ein Gebäude mit allem, was dazugehört. Alle Fahrzeuge müssen da sein, sonst wäre es eine Abkürzung zum Einsatz. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void relocate(Building building, Plan plan, long acceptedFee, Account account) {
        buildings.requireIdle(building.id());
        if (!building.courses().isEmpty()) {
            throw ApiException.conflict("Hier läuft noch ein Lehrgang. Warte, bis er vorbei ist.");
        }
        Relocation offer = relocation(building);
        if (offer.nextAt() != null) {
            throw ApiException.conflict("Du hast dieses Gebäude erst vor Kurzem verschoben. Das geht nur alle "
                    + settings.getLong("relocation.waitHours") + " Stunden.");
        }
        if (offer.fee() > acceptedFee) {
            throw ApiException.conflict("Das Verschieben kostet jetzt " + offer.fee() + " Credits. Bitte bestätige es neu.");
        }
        // Eine Wasserrettung braucht auch am neuen Ort ein Gewässer.
        Set<String> parts = new HashSet<>(building.extensions());
        building.constructions().forEach(c -> parts.add(c.key()));
        plan.type().extensions().stream().filter(e -> parts.contains(e.key()))
                .forEach(e -> catalog.buildingTypes().stream().filter(t -> t.key().equals(e.countsAs()))
                        .forEach(t -> buildings.requireTerrain(t, e.name(), plan.position())));
        db.sql("UPDATE buildings SET moved_at = :now WHERE id = :id").param("now", Sql.ts(Sql.now())).param("id", building.id()).update();
        buildings.move(building.id(), plan);
        if (offer.fee() > 0) {
            account.book(-offer.fee(), "Verschoben: " + building.name(), "relocation", building.id());
        }
    }

    /** Fahrzeuge und Personal gehen mit. Niemand darf von dort oder dorthin unterwegs sein. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void demolish(Building building, long acceptedFee, Account account) {
        buildings.requireIdle(building.id());
        if (!building.courses().isEmpty()) {
            throw ApiException.conflict("Hier läuft noch ein Lehrgang. Warte, bis er vorbei ist.");
        }
        Demolition result = demolition(building);
        if (result.freeUntil().isAfter(Sql.now()) && db.sql("SELECT EXISTS (SELECT 1 FROM personnel "
                + "WHERE starter_of = :id AND building_id <> :id)").param("id", building.id())
                .query(Boolean.class).single()) {
            throw ApiException.conflict("Grundpersonal dieser Wache arbeitet inzwischen woanders. Hole es zurück, "
                    + "sonst gibt es keine volle Erstattung.");
        }
        if (result.fee() > acceptedFee) {
            throw ApiException.conflict("Der Abriss kostet jetzt " + result.fee() + " Credits. Bitte bestätige ihn neu.");
        }
        // Auch eine kostenlose Wache zählt nicht mehr, obwohl es für sie nichts zurückgibt.
        if (result.freeUntil().isAfter(Sql.now()) && building.allianceId() == null) {
            events.publishEvent(new PurchaseRefunded(building.userId(), works(building), purchases(building)));
        }
        buildings.delete(building.id());
        if (result.refund() > 0) {
            account.book(result.refund(), "Erstattung nach Abriss: " + building.name(), "refund", building.id());
        } else if (result.fee() > 0) {
            account.book(-result.fee(), "Abriss: " + building.name(), "demolition", building.id());
        }
    }

    @Override
    public String type() {
        return JOB;
    }

    @Override
    public Instant run(long constructionId) {
        return tx.execute(status -> {
            Building building = db.sql("SELECT building_id FROM constructions WHERE id = :id")
                    .param("id", constructionId).query(Long.class).optional().flatMap(buildings::lock).orElse(null);
            // Erst unter der Sperre des Gebäudes gilt der Stand. Übersprungen oder abgerissen: nichts zu tun.
            Construction construction = building == null ? null : building.constructions().stream()
                    .filter(c -> c.id() == constructionId).findFirst().orElse(null);
            if (construction == null) {
                return null;
            }
            finish(building, construction);
            if (building.allianceId() == null) {
                events.publishEvent(new ConstructionFinished(building.userId(), building.id(), building.name(),
                        title(building, construction)));
            }
            return null;
        });
    }

    private String title(Building building, Construction construction) {
        return switch (construction.kind()) {
            case BUILDING -> null;
            case LEVEL -> "Ausbaustufe " + (building.level() + 1);
            case EXTENSION -> catalog.buildingType(building.typeId()).extensions().stream()
                    .filter(e -> e.key().equals(construction.key())).findFirst().map(Extension::name)
                    .orElse(construction.key());
        };
    }
}
