package de.leitstellelive.blueprints;

import de.leitstellelive.blueprints.StationPlanner.Draft;
import de.leitstellelive.blueprints.StationPlanner.Item;
import de.leitstellelive.alliances.VehicleGrants;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService.Construction;
import de.leitstellelive.buildings.BuildingService.Work;
import de.leitstellelive.buildings.ConstructionService;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.BuildingType;
import de.leitstellelive.content.Catalog.EquipmentType;
import de.leitstellelive.content.Catalog.Extension;
import de.leitstellelive.content.Catalog.VehicleType;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.OwnListChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.economy.Prices;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.staff.ShiftService;
import de.leitstellelive.users.InboxService;
import de.leitstellelive.users.UserService;
import de.leitstellelive.vehicles.CallsignService;
import de.leitstellelive.vehicles.DutyHours;
import de.leitstellelive.vehicles.EquipmentService;
import de.leitstellelive.vehicles.VehicleService;
import java.sql.Types;
import java.text.NumberFormat;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Baupläne: Eine Wache wächst von selbst, bis alles da ist, was der Spieler bestätigt hat. Jeder Schritt geht den
 * gewöhnlichen Weg, mit Preis, Bauzeit und allen Regeln. Bezahlt wird immer erst der Schritt, der gerade beginnt.
 */
@Service
public class BlueprintService {

    /**
     * Wie ein Fahrzeug nach dem Kauf eingestellt wird.
     *
     * @param duty     {@code null} = rund um die Uhr
     * @param callsign Funkrufname, {@code null} = das Spiel vergibt einen
     */
    record Mark(DutyHours duty, boolean reserve, String callsign) {
        static final Mark NONE = new Mark(null, false, null);
    }

    /**
     * @param left  so viele fehlen noch
     * @param marks Einstellung je Stück in der Reihenfolge des Kaufs, {@code null} ohne besondere
     */
    record Order(String key, int count, int left, List<Mark> marks) {
        /** Einstellung des nächsten Stücks. */
        private Mark next() {
            return marks == null || count - left >= marks.size() ? Mark.NONE : marks.get(count - left);
        }
    }

    record Content(int level, List<String> extensions, List<Order> items) {
        Content with(List<Order> changed) {
            return new Content(level, extensions, changed);
        }
    }

    /**
     * @param keep so viele Credits rührt der Plan nicht an
     * @param note warum es gerade nicht weitergeht
     * @param cost was der Rest noch kostet
     */
    record Blueprint(long id, long userId, long buildingId, boolean paused, long keep, int level, List<String> extensions, List<Order> items, String note, long cost,
                     Instant createdAt) {
        Content content() {
            return new Content(level, extensions, items);
        }
    }

    /**
     * @param extension Erweiterung, die gebaut wird, sonst {@code null}
     * @param level     Ausbaustufe, die gebaut wird, sonst 0
     * @param action    bekommt die Einstellung des Fahrzeugs, das sie kauft
     * @param order     was gekauft wird, sonst {@code null}
     */
    private record Step(String label, long price, Consumer<Mark> action, String extension, int level, Order order) {
        static Step buy(String label, long price, Consumer<Mark> action, Order order) {
            return new Step(label, price, action, null, 0, order);
        }
    }

    private static final Logger log = LoggerFactory.getLogger(BlueprintService.class);
    private static final int PAUSE_SECONDS = 60;
    /** So viele Fahrzeuge kommen höchstens auf einmal, damit ein großer Plan niemanden aufhält. */
    private static final int MOST_AT_ONCE = 10;

    private final JdbcClient db;
    private final Json json;
    private final Catalog catalog;
    private final StationPlanner planner;
    private final BuildingService buildings;
    private final ConstructionService constructions;
    private final VehicleService vehicles;
    private final CallsignService callsigns;
    private final VehicleGrants grants;
    private final EquipmentService equipment;
    private final ShiftService shifts;
    private final Prices prices;
    private final GameSettings settings;
    private final UserService users;
    private final InboxService inbox;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    BlueprintService(JdbcClient db, Json json, Catalog catalog, StationPlanner planner, BuildingService buildings, ConstructionService constructions,
                     VehicleService vehicles, CallsignService callsigns, VehicleGrants grants, EquipmentService equipment, ShiftService shifts, Prices prices, GameSettings settings, UserService users, InboxService inbox,
                     ApplicationEventPublisher events, TransactionTemplate tx) {
        this.db = db;
        this.json = json;
        this.catalog = catalog;
        this.planner = planner;
        this.buildings = buildings;
        this.constructions = constructions;
        this.vehicles = vehicles;
        this.callsigns = callsigns;
        this.grants = grants;
        this.equipment = equipment;
        this.shifts = shifts;
        this.prices = prices;
        this.settings = settings;
        this.users = users;
        this.inbox = inbox;
        this.events = events;
        this.tx = tx;
    }

    void requireOpen() {
        if (!settings.getBoolean("feature.blueprints")) {
            throw ApiException.conflict("Das Übernehmen echter Wachen ist derzeit abgeschaltet.");
        }
    }

    List<Blueprint> of(long userId) {
        return find("user_id = :id", userId);
    }

    private List<Blueprint> find(String where, long id) {
        return db.sql("SELECT id, user_id, building_id, paused, keep, content_json, note, created_at FROM blueprints WHERE " + where + " ORDER BY id")
                .param("id", id).query((rs, i) -> {
                    Content content = json.read(rs.getString("content_json"), Content.class);
                    long buildingId = rs.getLong("building_id");
                    return new Blueprint(rs.getLong("id"), rs.getLong("user_id"), buildingId, rs.getBoolean("paused"), rs.getLong("keep"), content.level,
                            content.extensions, content.items, rs.getString("note"), 0, Sql.instant(rs, "created_at"));
                }).list().stream().map(p -> new Blueprint(p.id, p.userId, p.buildingId, p.paused, p.keep, p.level, p.extensions, p.items, p.note,
                        buildings.find(p.buildingId).map(b -> remaining(p, b)).orElse(0L), p.createdAt)).toList();
    }

    /** Baut die Wache und legt den Plan für alles Weitere an. */
    Building start(long userId, BuildingType type, String name, LatLon position, boolean volunteer, String kind, List<Item> items, List<String> extras, Map<String, List<Mark>> marks,
                   long keep) {
        requireOpen();
        if (users.isPracticing(userId)) {
            throw ApiException.conflict("In der Übungsstadt geht das nicht. Beende zuerst die Übung.");
        }
        Draft draft = planner.draft(userId, type, kind, volunteer, items, extras, position);
        Content content = new Content(draft.level(), draft.extensions(), draft.items().stream().map(i -> new Order(i.key(), i.count(), i.count(), marks(marks.get(i.key()), i.count()))).toList());
        // Vor der Transaktion, denn das fragt den Routing-Dienst.
        BuildingService.Plan site = buildings.plan(type.key(), position, false);
        // Gebäude und Plan entstehen zusammen oder gar nicht.
        return tx.execute(status -> {
            db.sql("SELECT pg_advisory_xact_lock(7803, CAST(:id AS int))").param("id", userId).query(rs -> { });
            requireSpace(userId);
            Building building = constructions.build(userId, site, name, volunteer, kind, null);
            if (content.level > 0 || !content.extensions.isEmpty() || !content.items.isEmpty()) {
                db.sql("INSERT INTO blueprints (user_id, building_id, keep, content_json) VALUES (:user, :building, :keep, CAST(:content AS jsonb))")
                        .param("user", userId).param("building", building.id()).param("keep", keep).param("content", json.write(content)).update();
                changed(userId);
            }
            return building;
        });
    }

    /** Reserve kommt zuletzt, damit sie auch zuerst wegfällt, wenn der Platz nicht für alle reicht. Davor die mit Funkrufnamen, sonst bekäme ihn ein anderes Fahrzeug vom Spiel. */
    private static List<Mark> marks(List<Mark> wanted, int count) {
        if (wanted == null || wanted.stream().allMatch(Mark.NONE::equals)) {
            return null;
        }
        return wanted.stream().sorted(Comparator.comparing(Mark::reserve).thenComparing(m -> m.callsign == null)).limit(count).toList();
    }

    private void requireSpace(long userId) {
        long most = settings.getLong("blueprints.max");
        if (of(userId).size() >= most) {
            throw ApiException.conflict("Mehr als " + most + " Baupläne gehen nicht zugleich. Warte, bis einer fertig ist, brich einen ab oder plane die Wache nur vor.");
        }
    }

    void change(long userId, long id, boolean paused, long keep) {
        tx.executeWithoutResult(status -> {
            if (db.sql("UPDATE blueprints SET paused = :paused, keep = :keep, note = NULL, next_at = now() WHERE id = :id AND user_id = :user")
                    .param("paused", paused).param("keep", keep).param("id", id).param("user", userId).update() == 0) {
                throw notFound();
            }
            changed(userId);
        });
    }

    /** Lässt ein Fahrzeug, eine Ausrüstung, eine Erweiterung oder mit {@code level} die übrigen Ausbaustufen weg, dazu alles, was darauf aufbaut. */
    void skip(long userId, long id, String key) {
        tx.executeWithoutResult(status -> {
            Building building = buildings.find(db.sql("SELECT building_id FROM blueprints WHERE id = :id AND user_id = :user").param("id", id).param("user", userId)
                    .query(Long.class).optional().orElseThrow(BlueprintService::notFound)).orElseThrow(BlueprintService::notFound);
            edit(id, userId, c -> without(c, building, key));
            db.sql("UPDATE blueprints SET note = NULL, next_at = now() WHERE id = :id").param("id", id).update();
            changed(userId);
        });
    }

    /** Ohne den Schritt fehlt manchen Erweiterungen die Voraussetzung und manchen Fahrzeugen die Freischaltung, sie kämen nie. Ob der Platz noch reicht, zeigt sich erst beim Kauf, davor warnt die Oberfläche. */
    private Content without(Content content, Building building, String key) {
        BuildingType type = catalog.buildingType(building.typeId());
        Set<String> there = new HashSet<>(building.extensions());
        building.constructions().stream().map(Construction::key).filter(Objects::nonNull).forEach(there::add);
        List<String> kept = new ArrayList<>(content.extensions);
        kept.remove(key);
        there.addAll(kept);
        boolean again = true;
        while (again) {
            List<String> lost = kept.stream().filter(k -> !building.extensions().contains(k)
                    && type.extensions().stream().anyMatch(e -> e.key().equals(k) && !there.containsAll(e.requires()))).toList();
            kept.removeAll(lost);
            lost.forEach(there::remove);
            again = !lost.isEmpty();
        }
        return new Content("level".equals(key) ? 0 : content.level, List.copyOf(kept),
                content.items.stream().filter(i -> !i.key.equals(key) && (i.left == 0 || type.offers(i.key, there))).toList());
    }

    /** Was schon gebaut und gekauft ist, bleibt. */
    void cancel(long userId, long id) {
        tx.executeWithoutResult(status -> {
            if (db.sql("DELETE FROM blueprints WHERE id = :id AND user_id = :user").param("id", id).param("user", userId).update() == 0) {
                throw notFound();
            }
            changed(userId);
        });
    }

    private Content edit(long id, long userId, UnaryOperator<Content> change) {
        Content old = json.read(db.sql("SELECT content_json FROM blueprints WHERE id = :id AND user_id = :user FOR UPDATE").param("id", id).param("user", userId)
                .query(String.class).optional().orElseThrow(BlueprintService::notFound), Content.class);
        Content changed = change.apply(old);
        db.sql("UPDATE blueprints SET content_json = CAST(:content AS jsonb) WHERE id = :id").param("content", json.write(changed)).param("id", id).update();
        return changed;
    }

    private static ApiException notFound() {
        return ApiException.notFound("Diesen Bauplan gibt es nicht mehr.");
    }

    private void changed(long userId) {
        events.publishEvent(new OwnListChanged(userId, "blueprints"));
    }

    /** Bringt alle fälligen Pläne einen Schritt weiter. */
    public synchronized void advance() {
        if (!settings.getBoolean("feature.blueprints") || settings.getBoolean("system.maintenance")) {
            return;
        }
        // Gesperrte Spieler könnten ihren Plan nicht anhalten, er ruht deshalb.
        for (long id : db.sql("SELECT p.id FROM blueprints p JOIN users u ON u.id = p.user_id WHERE NOT p.paused AND p.next_at <= now() "
                + "AND (u.banned_until IS NULL OR u.banned_until < now()) ORDER BY p.next_at LIMIT 100").query(Long.class).list()) {
            try {
                advance(id);
            } catch (RuntimeException e) {
                log.warn("Bauplan {} kommt nicht weiter", id, e);
                db.sql("UPDATE blueprints SET next_at = now() + interval '10 minutes' WHERE id = :id").param("id", id).update();
            }
        }
    }

    private void advance(long id) {
        Blueprint plan = find("id = :id", id).stream().findFirst().orElse(null);
        Building building = plan == null ? null : buildings.find(plan.buildingId).orElse(null);
        if (building == null) {
            return;
        }
        if (building.unfinished() || users.isPracticing(plan.userId)) {
            rest(plan, null, false);
            return;
        }
        if (finished(plan, building)) {
            finish(plan, building);
            return;
        }
        String shortage = null;
        String failure = null;
        int done = 0;
        for (Step step : steps(plan, building)) {
            for (int i = step.order == null ? 1 : step.order.left; i > 0 && shortage == null && done < MOST_AT_ONCE; i--) {
                long grant = step.order != null && vehicle(step.order.key) != null ? grants.granted(plan.userId, step.order.key, step.price) : 0;
                long missing = step.price - grant + plan.keep - funds(plan.userId);
                if (step.price > 0 && missing > 0) {
                    shortage = step.label + ": Es fehlen noch " + NumberFormat.getIntegerInstance(Locale.GERMANY).format(missing) + " Credits.";
                    break;
                }
                if (step.order != null && vehicle(step.order.key) != null && !buildings.hasRoomFor(buildings.find(plan.buildingId).orElse(building), step.order.key)) {
                    failure = failure == null ? "Alle Stellplätze dieser Wache sind belegt." : failure;
                    break;
                }
                try {
                    run(plan, step);
                    done++;
                } catch (ApiException e) {
                    failure = failure == null ? e.getMessage() : failure;
                    break;
                }
            }
        }
        boolean working = done > 0 || !buildings.find(plan.buildingId).map(Building::constructions).orElse(List.of()).isEmpty();
        String stuck = failure == null ? "Was noch fehlt, geht hier nicht mehr. Lass es weg oder brich den Plan ab." : failure;
        rest(plan, shortage != null ? shortage : working ? null : stuck, done > 0);
    }

    /** Ein Schritt ganz oder gar nicht. Wurde der Plan gerade angehalten oder abgebrochen, wird auch nichts gekauft. */
    private void run(Blueprint plan, Step step) {
        tx.executeWithoutResult(status -> {
            // Reihenfolge der Sperren: erst das Gebäude, dann der Plan.
            buildings.lock(plan.buildingId).orElseThrow(BlueprintService::notFound);
            boolean open = db.sql("SELECT NOT paused AND keep = :keep FROM blueprints WHERE id = :id FOR UPDATE").param("keep", plan.keep).param("id", plan.id)
                    .query(Boolean.class).optional().orElse(false);
            Blueprint now = open ? find("id = :id", plan.id).stream().findFirst().orElseThrow(BlueprintService::notFound) : null;
            if (now == null || step.extension != null && !now.extensions.contains(step.extension) || step.level > now.level) {
                throw notFound();
            }
            Mark mark = Mark.NONE;
            if (step.order != null) {
                Mark[] next = new Mark[1];
                edit(plan.id, plan.userId, c -> c.with(c.items.stream().map(i -> {
                    if (!i.key.equals(step.order.key) || i.left == 0 || next[0] != null) {
                        return i;
                    }
                    next[0] = i.next();
                    return new Order(i.key, i.count, i.left - 1, i.marks);
                }).toList()));
                if (next[0] == null) {
                    throw notFound();
                }
                mark = next[0];
            }
            step.action.accept(mark);
        });
    }

    private void rest(Blueprint plan, String note, boolean progress) {
        tx.executeWithoutResult(status -> {
            db.sql("UPDATE blueprints SET note = :note, next_at = now() + make_interval(secs => :pause) WHERE id = :id").param("note", note, Types.VARCHAR)
                    .param("pause", progress ? 5 : PAUSE_SECONDS).param("id", plan.id).update();
            if (progress || !Objects.equals(note, plan.note)) {
                changed(plan.userId);
            }
        });
    }

    private void finish(Blueprint plan, Building building) {
        tx.executeWithoutResult(status -> {
            if (db.sql("DELETE FROM blueprints WHERE id = :id").param("id", plan.id).update() > 0) {
                List<String> taken = callsigns.taken(plan.userId, plan.items.stream().filter(i -> i.marks != null && vehicle(i.key) != null).flatMap(i -> i.marks.stream())
                        .map(Mark::callsign).filter(Objects::nonNull).distinct().toList(), building.id());
                inbox.send(plan.userId, "Wache fertig ausgebaut", building.name() + " ist jetzt vollständig: Alle Ausbauten des Bauplans stehen, alle Fahrzeuge sind da. "
                        + "Schau noch nach, ob für Sonderfahrzeuge Lehrgänge fehlen."
                        + (taken.isEmpty() ? "" : " Diese Funkrufnamen des THW gab es im Spiel schon, die Fahrzeuge haben deshalb einen freien bekommen: " + String.join(", ", taken) + "."));
                changed(plan.userId);
            }
        });
    }

    private boolean finished(Blueprint plan, Building building) {
        return building.level() >= plan.level && building.extensions().containsAll(plan.extensions) && plan.items.stream().allMatch(i -> i.left == 0);
    }

    /** Alles, was jetzt an der Reihe wäre: ein erstes Fahrzeug, damit Einsätze kommen, dann Bauarbeiten, dann der Rest. */
    private List<Step> steps(Blueprint plan, Building building) {
        BuildingType type = catalog.buildingType(building.typeId());
        List<Step> works = new ArrayList<>();
        int free = ConstructionService.PARALLEL - building.constructions().size();
        for (Extension e : type.extensions()) {
            if (works.size() < free && plan.extensions.contains(e.key()) && !building.extensions().contains(e.key()) && building.extensions().containsAll(e.requires())
                    && building.constructions().stream().noneMatch(c -> e.key().equals(c.key()))) {
                works.add(new Step(e.name(), prices.building(e.cost()), mark -> constructions.extend(plan.userId, building.id(), e.key()), e.key(), 0, null));
            }
        }
        if (works.size() < free && building.level() < plan.level && type.capacity().levels() != null && building.constructions().stream().noneMatch(c -> c.kind() == Work.LEVEL)) {
            works.add(new Step("Ausbaustufe " + (building.level() + 1), prices.building(type.capacity().levels().cost() * (building.level() + 1)),
                    mark -> constructions.raise(plan.userId, building.id()), null, building.level() + 1, null));
        }
        List<Step> goods = new ArrayList<>();
        for (Order order : plan.items) {
            if (order.left == 0 || !type.offers(order.key, building.extensions())) {
                continue;
            }
            VehicleType vehicle = vehicle(order.key);
            EquipmentType thing = thing(order.key);
            if (vehicle != null) {
                goods.add(Step.buy(vehicle.shortName(), prices.vehicle(vehicle.cost()), mark -> buy(plan.userId, building.id(), order.key, mark), order));
            } else if (thing != null) {
                goods.add(Step.buy(thing.shortName(), prices.vehicle(thing.cost()), mark -> equipment.buy(plan.userId, building.id(), order.key), order));
            }
        }
        List<Step> result = new ArrayList<>();
        if (!goods.isEmpty() && plan.items.stream().allMatch(i -> i.left == i.count)) {
            Step first = goods.remove(0);
            result.add(Step.buy(first.label, first.price, first.action, new Order(first.order.key, 1, 1, null)));
            if (first.order.left > 1) {
                goods.add(0, Step.buy(first.label, first.price, first.action, new Order(first.order.key, first.order.count, first.order.left - 1, null)));
            }
        }
        result.addAll(works);
        result.addAll(goods);
        return result;
    }

    private void buy(long userId, long buildingId, String key, Mark mark) {
        if (mark.callsign != null) {
            // Vor dem Kauf, in derselben Reihenfolge wie beim Kauf eines Fahrzeugs des THW.
            callsigns.lock(mark.callsign);
        }
        long id = vehicles.buy(userId, buildingId, key, false).id();
        if (mark.duty != null) {
            shifts.set(userId, id, mark.duty, ShiftService.Scope.VEHICLE);
        }
        if (mark.reserve) {
            vehicles.setReserve(userId, id, true);
        }
        if (mark.callsign != null) {
            vehicles.renameIfFree(userId, id, mark.callsign);
        }
    }

    /** Welche Funkrufnamen des Plans schon vergeben sind. Ihre Fahrzeuge bekommen dann einen freien vom Spiel. */
    List<String> taken(long userId, Map<String, List<Mark>> marks) {
        return callsigns.taken(userId, marks.entrySet().stream().filter(e -> vehicle(e.getKey()) != null).flatMap(e -> e.getValue().stream())
                .map(Mark::callsign).filter(Objects::nonNull).distinct().toList(), null);
    }

    private long remaining(Blueprint plan, Building building) {
        BuildingType type = catalog.buildingType(building.typeId());
        long cost = type.extensions().stream().filter(e -> plan.extensions.contains(e.key()) && !building.extensions().contains(e.key())
                && building.constructions().stream().noneMatch(c -> e.key().equals(c.key()))).mapToLong(e -> prices.building(e.cost())).sum();
        int level = building.level() + (int) building.constructions().stream().filter(c -> c.kind() == Work.LEVEL).count();
        for (int i = level + 1; i <= plan.level && type.capacity().levels() != null; i++) {
            cost += prices.building(type.capacity().levels().cost() * i);
        }
        for (Order order : plan.items) {
            VehicleType vehicle = vehicle(order.key);
            EquipmentType thing = thing(order.key);
            cost += order.left * prices.vehicle(vehicle != null ? vehicle.cost() : thing != null ? thing.cost() : 0);
        }
        return cost;
    }

    private VehicleType vehicle(String key) {
        return catalog.vehicleTypes().stream().filter(v -> v.key().equals(key)).findFirst().orElse(null);
    }

    private EquipmentType thing(String key) {
        return catalog.equipmentTypes().stream().filter(e -> e.key().equals(key)).findFirst().orElse(null);
    }

    private long funds(long userId) {
        return db.sql("SELECT " + EconomyService.FUNDS + " FROM users WHERE id = :id").param("id", userId).query(Long.class).single();
    }
}
