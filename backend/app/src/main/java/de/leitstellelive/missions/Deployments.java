package de.leitstellelive.missions;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.NoticeSent;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.geo.Polygons;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.LocationFinder.Location;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.vehicles.StagingAreas;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Vom Team erzeugte Einsätze: für einen Spieler, einen Verbund, eine Region, alle je für sich oder alle gemeinsam, sofort oder geplant. Ein Job
 * bestimmt zum Startzeitpunkt die Empfänger, je Einsatz folgt ein eigener Job. So übersteht auch eine große Lage
 * einen Neustart.
 */
@Service
public class Deployments {

    public enum Audience { PLAYER, PLAYERS, ALLIANCE, REGION, ALL, GLOBAL }

    /** Ort: ein Punkt, zufällig in einem Vieleck oder nahe einer Wache des Empfängers. */
    public enum Place { POINT, AREA, STATION }

    /**
     * @param audienceId Spieler oder Verbund
     * @param region     Vieleck, in dem Empfänger eine Wache haben (nur REGION)
     * @param area       Vieleck, in dem die Einsätze liegen (nur AREA)
     * @param template   Schlüssel einer Vorlage, sonst gilt {@code custom}
     * @param custom     frei definierter Einsatz im Format der Vorlagen
     * @param count      Einsätze je Empfänger
     * @param bonus      Sonderbelohnung in Credits je Einsatz
     * @param special    Kennzeichnung ADMIN oder EVENT, TEST für Testeinsätze ohne Vergütung, HIDDEN für getarnte: Spieler sehen dann nicht,
     *                   dass der Einsatz vom Team kommt
     * @param notice     Text des Banners mit Ton, leer für keinen
     * @param asCall     als Notruf, den der Empfänger erst abfragen muss. Nur mit einer Vorlage, die ein Meldebild hat
     * @param activeOnly nur Spieler, die gerade im Spiel sind (nur REGION und ALL)
     * @param scale      Umfang einer globalen Großschadenslage (nur GLOBAL), 0 = passend zu den aktiven Spielern
     * @param staging    hier entsteht ein neuer Bereitstellungsraum für alle (nur GLOBAL)
     * @param stagingId  stattdessen dieser vorhandene globale (nur GLOBAL), ohne beides gibt es keinen
     * @param audienceIds die ausgewählten Spieler (nur PLAYERS)
     * @param random     statt Vorlage oder {@code custom}: je Empfänger zufällige, möglichst verschiedene Einsätze, die bei ihm entstehen können
     */
    public record Request(Audience audience, Long audienceId, List<LatLon> region, Place place, LatLon point,
                          List<LatLon> area, String template, JsonNode custom, int count, long bonus, String special,
                          String notice, boolean asCall, boolean activeOnly, int scale, Instant at, LatLon staging, Long stagingId, List<Long> audienceIds, boolean random) {
    }

    /** @param items erwartete Einsätze, bei geplanten steht die Zahl erst beim Start fest */
    public record Overview(long id, String title, String target, String createdBy, Instant runAt, String state, String error,
                           JsonNode request, long items, long done, long failed) {
    }

    private record Item(long id, long deploymentId, Long userId, Long allianceId) {
    }

    private static final String HIDDEN = "HIDDEN";
    private static final String START_JOB = "deployment.start";
    private static final String ITEM_JOB = "deployment.item";
    /** So oft sieht eine wartende globale Lage nach, ob sie beginnen kann. */
    private static final Duration WAIT = Duration.ofMinutes(2);
    private static final int MAX_ITEMS = 2000;
    /** Hinweis zu einer globalen Lage: alle, die gerade im Spiel sind. */
    private static final String PRESENT = "SELECT id FROM users WHERE last_seen >= :since AND session_owner_id IS NULL ORDER BY id";
    private static final int AREA_ATTEMPTS = 25;
    /** So viele verschiedene zufällige Einsätze werden probiert, bis einer einen passenden Ort hat. */
    private static final int RANDOM_ATTEMPTS = 5;
    private static final String RANDOM_TITLE = "Zufällige Einsätze";

    private final JdbcClient db;
    private final Json json;
    private final Catalog catalog;
    private final MissionService service;
    private final MissionGenerator generator;
    private final MissionRepository missions;
    private final GlobalMissions globals;
    private final StagingService staging;
    private final StagingAreas areas;
    private final Memberships memberships;
    private final BuildingService buildings;
    private final LocationFinder locations;
    private final GameSettings settings;
    private final JobService jobs;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    Deployments(JdbcClient db, Json json, Catalog catalog, MissionService service, MissionGenerator generator,
                MissionRepository missions, GlobalMissions globals, StagingService staging, StagingAreas areas, Memberships memberships, BuildingService buildings, LocationFinder locations, GameSettings settings,
                JobService jobs, ApplicationEventPublisher events, TransactionTemplate tx) {
        this.db = db;
        this.json = json;
        this.catalog = catalog;
        this.service = service;
        this.generator = generator;
        this.missions = missions;
        this.globals = globals;
        this.staging = staging;
        this.areas = areas;
        this.memberships = memberships;
        this.buildings = buildings;
        this.locations = locations;
        this.settings = settings;
        this.jobs = jobs;
        this.events = events;
        this.tx = tx;
    }

    /** Prüft die Angaben. Fragt den Routing-Dienst und gehört deshalb vor die Transaktion. */
    public void check(Request r) {
        if (r.asCall && !r.random && (r.template == null || template(r).call() == null)) {
            throw ApiException.badRequest("Als Notruf gehen nur Vorlagen mit einem Meldebild.");
        }
        if (r.asCall && !settings.getBoolean("feature.emergencyCalls")) {
            throw ApiException.conflict("Die Notrufabfrage ist abgeschaltet.");
        }
        if (HIDDEN.equals(r.special)) {
            if (r.audience == Audience.GLOBAL) {
                throw ApiException.badRequest("Eine globale Großschadenslage lässt sich nicht tarnen, sie steht bei allen Spielern.");
            }
            if (r.notice != null && !r.notice.isBlank()) {
                throw ApiException.badRequest("Ein getarnter Einsatz kommt ohne Hinweis, sonst wüssten die Spieler Bescheid.");
            }
        }
        boolean major = r.audience == Audience.ALLIANCE || r.audience == Audience.GLOBAL;
        if (!r.random) {
            template(r);
        } else if (major) {
            throw ApiException.badRequest("Zufällige Einsätze gehen nur an Spieler, eine Großlage braucht eine Vorlage.");
        }
        if (r.asCall && major) {
            throw ApiException.badRequest("Eine Großlage kann nicht als Notruf eingehen.");
        }
        if (major && r.place == Place.STATION) {
            throw ApiException.badRequest("Eine Großlage braucht einen Ort oder ein Gebiet auf der Karte.");
        }
        if (r.place == Place.POINT && (r.point == null || locations.at(r.point).isEmpty())) {
            throw ApiException.badRequest("Hier gibt es keine befahrbare Straße in der Nähe. "
                    + "Einsätze gehen nur innerhalb Deutschlands.");
        }
        if (r.place == Place.AREA && !isPolygon(r.area) || r.audience == Audience.REGION && !isPolygon(r.region)) {
            throw ApiException.badRequest("Ein Gebiet braucht mindestens drei Punkte.");
        }
        if (r.audience == Audience.GLOBAL) {
            if (r.count != 1) {
                throw ApiException.badRequest("Globale Großschadenslagen gehen nur einzeln.");
            }
            globals.requireEnabled();
            if (r.at == null) {
                globals.requireFree();
            }
            if (r.stagingId != null) {
                staging.requireGlobal(r.stagingId);
            }
            return;
        }
        int recipients = recipients(r).size();
        if (recipients == 0) {
            throw ApiException.conflict("Diese Auswahl trifft gerade niemanden.");
        }
        if (recipients * r.count > MAX_ITEMS) {
            throw ApiException.badRequest("Das wären " + recipients * r.count + " Einsätze, höchstens " + MAX_ITEMS
                    + " gehen auf einmal.");
        }
    }

    private static boolean isPolygon(List<LatLon> points) {
        return points != null && points.size() >= 3;
    }

    /** Zahl der Empfänger nach heutigem Stand. */
    public int countRecipients(Request r) {
        return recipients(r).size();
    }

    /** Ort eines neuen Bereitstellungsraums, {@code null} ohne. Fragt den Routing-Dienst und gehört deshalb vor die Transaktion. */
    public Location area(Request r) {
        return r.audience == Audience.GLOBAL && r.stagingId == null && r.staging != null ? staging.place(r.staging) : null;
    }

    /** @param area aus {@link #area} */
    @Transactional
    public long create(long adminId, Request r, Location area) {
        Instant at = r.at == null ? Sql.now() : r.at;
        long id = db.sql("INSERT INTO deployments (created_by, title, request_json, run_at) "
                        + "VALUES (:admin, :title, :request::jsonb, :at) RETURNING id")
                .param("admin", adminId).param("title", r.random ? RANDOM_TITLE : template(r).keyword()).param("request", json.write(r))
                .param("at", Sql.ts(at)).query(Long.class).single();
        jobs.schedule(START_JOB, id, at);
        if (area != null) {
            staging.prepare(id, "Bereitstellungsraum " + template(r).keyword(), area, at);
        } else if (r.audience == Audience.GLOBAL && r.stagingId != null) {
            staging.reuse(id, r.stagingId, at);
        }
        return id;
    }

    @Transactional
    public void cancel(long id) {
        if (db.sql("UPDATE deployments SET state = 'CANCELLED' WHERE id = :id AND state = 'PLANNED'")
                .param("id", id).update() == 0) {
            throw ApiException.conflict("Nur geplante Einsätze lassen sich absagen.");
        }
        staging.cancelled(id);
    }

    public List<Overview> latest() {
        return db.sql("""
                        SELECT d.*, u.name AS admin,
                               CASE d.request_json ->> 'audience'
                                   WHEN 'PLAYER' THEN (SELECT p.name FROM users p
                                       WHERE p.id = (d.request_json ->> 'audienceId')::bigint)
                                   WHEN 'ALLIANCE' THEN (SELECT a.name FROM alliances a
                                       WHERE a.id = (d.request_json ->> 'audienceId')::bigint)
                               END AS target, count(i.id) AS items,
                               count(i.id) FILTER (WHERE i.state = 'DONE') AS done,
                               count(i.id) FILTER (WHERE i.state = 'FAILED') AS failed,
                               coalesce(d.error, min(i.error)) AS problem
                        FROM deployments d LEFT JOIN users u ON u.id = d.created_by
                            LEFT JOIN deployment_items i ON i.deployment_id = d.id
                        GROUP BY d.id, u.name ORDER BY d.state <> 'PLANNED', d.id DESC LIMIT 50""")
                .query((rs, i) -> new Overview(rs.getLong("id"), rs.getString("title"), rs.getString("target"),
                        rs.getString("admin"), Sql.instant(rs, "run_at"), rs.getString("state"), rs.getString("problem"),
                        json.read(rs.getString("request_json"), JsonNode.class), rs.getLong("items"),
                        rs.getLong("done"), rs.getLong("failed"))).list();
    }

    /** Hat der Spieler selbst zu wenig Vorlagen freigeschaltet, dienen alle als Auswahl. */
    private List<MissionTemplate> callOptions(MissionTemplate template, long userId) {
        List<MissionTemplate> options = EmergencyCalls.options(template, generator.possible(userId));
        return options.isEmpty() ? EmergencyCalls.options(template, catalog.missionTemplates()) : options;
    }

    private MissionTemplate template(Request r) {
        if (r.template == null) {
            if (r.custom == null) {
                throw ApiException.badRequest("Wähle eine Vorlage oder beschreibe den Einsatz.");
            }
            return catalog.parseTemplate(r.custom);
        }
        return Stream.concat(catalog.missionTemplates().stream(), catalog.majorTemplates().stream())
                .filter(t -> t.key().equals(r.template)).findFirst()
                .orElseThrow(() -> ApiException.badRequest("Diese Vorlage gibt es nicht oder sie ist nicht aktiv."));
    }

    /** Spieler, bei einem Verbund genau dessen Nummer. */
    private List<Long> recipients(Request r) {
        return switch (r.audience) {
            case PLAYER -> ids("SELECT id FROM users u WHERE id = :id" + stationFilter(r), Map.of("id", target(r)));
            case PLAYERS -> {
                if (r.audienceIds == null || r.audienceIds.isEmpty()) {
                    throw ApiException.badRequest("Wähle mindestens einen Spieler.");
                }
                yield ids("SELECT id FROM users u WHERE session_owner_id IS NULL AND id IN (:ids)" + stationFilter(r) + " ORDER BY id", Map.of("ids", r.audienceIds));
            }
            case ALLIANCE -> ids("SELECT id FROM alliances WHERE id = :id", Map.of("id", target(r)));
            case REGION -> ids("SELECT u.id FROM users u WHERE u.session_owner_id IS NULL AND EXISTS (SELECT 1 FROM buildings b "
                    + "WHERE b.user_id = u.id AND ST_Covers(ST_GeomFromGeoJSON(:region), b.geom::geometry))"
                    + stationFilter(r) + activeFilter(r) + " ORDER BY u.id",
                    Map.of("region", geoJson(r.region), "since", activeSince()));
            case ALL -> ids("SELECT u.id FROM users u WHERE u.session_owner_id IS NULL AND EXISTS (SELECT 1 FROM vehicles v WHERE v.user_id = u.id)"
                    + stationFilter(r) + activeFilter(r) + " ORDER BY u.id", Map.of("since", activeSince()));
            // Ein einziger Einsatz ohne eigenen Empfänger
            case GLOBAL -> List.of(0L);
        };
    }

    private static long target(Request r) {
        if (r.audienceId == null) {
            throw ApiException.badRequest("Wähle einen Empfänger.");
        }
        return r.audienceId;
    }

    private static String stationFilter(Request r) {
        return r.place == Place.STATION ? " AND EXISTS (SELECT 1 FROM buildings s WHERE s.user_id = u.id)" : "";
    }

    private static String activeFilter(Request r) {
        return r.activeOnly ? " AND u.last_seen >= :since" : "";
    }

    private Object activeSince() {
        return Sql.ts(Sql.now().minusSeconds(60 * settings.getLong("missions.activeMinutes")));
    }

    private List<Long> ids(String sql, Map<String, Object> params) {
        return db.sql(sql).params(params).query(Long.class).list();
    }

    /** Geschlossenes Vieleck im GeoJSON-Format. */
    private String geoJson(List<LatLon> points) {
        List<double[]> ring = Stream.concat(points.stream(), Stream.of(points.get(0)))
                .map(p -> new double[] {p.lon(), p.lat()}).toList();
        return json.write(Map.of("type", "Polygon", "coordinates", List.of(ring), "crs",
                Map.of("type", "name", "properties", Map.of("name", "EPSG:4326"))));
    }

    private Optional<Request> request(long id, String state) {
        return db.sql("SELECT request_json FROM deployments WHERE id = :id AND state = :state FOR UPDATE")
                .param("id", id).param("state", state).query(String.class).optional()
                .map(text -> json.read(text, Request.class));
    }

    /** @return dann noch einmal versuchen, sonst {@code null}. Nicht privat, sonst liefe der Aufruf aus dem Job am Transaktions-Proxy vorbei ins Leere. */
    Instant start(long id) {
        return tx.execute(status -> {
            Request r = request(id, "PLANNED").orElse(null);
            if (r == null) {
                return null;
            }
            // Eine geplante Lage oder eine mit Bereitstellungsraum beginnt, sobald die andere vorbei ist.
            if (r.audience == Audience.GLOBAL && globals.isFull() && (r.at != null || areas.ofDeployment(id).isPresent())) {
                return Sql.now().plus(WAIT);
            }
            List<Long> recipients = recipients(r);
            String error = recipients.isEmpty() ? "Zum Startzeitpunkt gab es keine Empfänger."
                    : recipients.size() * r.count > MAX_ITEMS ? "Zu viele Empfänger: " + recipients.size() : null;
            db.sql("UPDATE deployments SET state = :state, error = :error WHERE id = :id")
                    .param("state", error == null ? "STARTED" : "FAILED").param("error", error, Types.VARCHAR)
                    .param("id", id).update();
            if (error != null) {
                staging.cancelled(id);
                return null;
            }
            Instant now = Sql.now();
            boolean alliance = r.audience == Audience.ALLIANCE;
            boolean global = r.audience == Audience.GLOBAL;
            for (long recipient : recipients) {
                for (int i = 0; i < r.count; i++) {
                    long item = db.sql("INSERT INTO deployment_items (deployment_id, user_id, alliance_id) "
                                    + "VALUES (:deployment, :user, :alliance) RETURNING id")
                            .param("deployment", id).param("user", alliance || global ? null : recipient, Types.BIGINT)
                            .param("alliance", alliance ? recipient : null, Types.BIGINT).query(Long.class).single();
                    jobs.schedule(ITEM_JOB, item, now);
                }
            }
            // Bei einer globalen Lage steht erst nach dem Anlegen fest, dass sie wirklich beginnt.
            if (!global && r.notice != null && !r.notice.isBlank()) {
                (alliance ? recipients.stream().flatMap(a -> memberships.memberIds(a).stream())
                        : recipients.stream()).forEach(u -> events.publishEvent(new NoticeSent(u, r.notice.trim())));
            }
            return null;
        });
    }

    void createMission(long itemId) {
        Item item = db.sql("SELECT id, deployment_id, user_id, alliance_id FROM deployment_items "
                        + "WHERE id = :id AND state = 'PENDING'").param("id", itemId)
                .query((rs, i) -> new Item(rs.getLong(1), rs.getLong(2), Sql.nullableLong(rs, "user_id"),
                        Sql.nullableLong(rs, "alliance_id"))).optional().orElse(null);
        if (item == null) {
            return;
        }
        Request r = json.read(db.sql("SELECT request_json FROM deployments WHERE id = :id")
                .param("id", item.deploymentId).query(String.class).single(), Request.class);
        if (r.random) {
            createRandom(item, r);
            return;
        }
        MissionTemplate template;
        try {
            template = template(r);
        } catch (ApiException e) {
            fail(item, e.getMessage());
            return;
        }
        Location location = locate(r, item, template, true).orElse(null);
        if (location == null) {
            fail(item, "Es wurde kein passender Ort gefunden.");
            return;
        }
        create(item, r, template, location);
    }

    /**
     * Jeder Eintrag nimmt aus derselben gemischten Liste einen anderen Einsatz, deshalb wiederholt sich keiner, solange es genug gibt.
     * Findet sich dafür kein Ort, etwa kein See in der Nähe, kommen die dran, die kein anderer Eintrag nimmt.
     */
    private void createRandom(Item item, Request r) {
        List<MissionTemplate> possible = new ArrayList<>(generator.spawnable(item.userId));
        if (possible.isEmpty()) {
            fail(item, "Mit seinen Wachen und Fahrzeugen kann beim Spieler gerade kein Einsatz entstehen.");
            return;
        }
        Collections.shuffle(possible, new Random(31 * item.deploymentId + item.userId));
        int rank = db.sql("SELECT count(*) FROM deployment_items WHERE deployment_id = :deployment AND user_id = :user AND id < :id")
                .param("deployment", item.deploymentId).param("user", item.userId).param("id", item.id).query(Integer.class).single();
        List<MissionTemplate> choice = IntStream.iterate(rank % possible.size(), i -> i < possible.size(), i -> i + r.count)
                .limit(RANDOM_ATTEMPTS).mapToObj(possible::get).toList();
        MissionTemplate template = null;
        Location location = null;
        // Zuletzt genügt eine Adresse in der Nähe.
        for (boolean anywhere : new boolean[] {false, true}) {
            for (int i = 0; i < choice.size() && location == null; i++) {
                template = choice.get(i);
                location = locate(r, item, template, anywhere).orElse(null);
            }
        }
        if (location == null) {
            fail(item, "Es wurde kein passender Ort gefunden.");
            return;
        }
        create(item, r, template, location);
    }

    private void create(Item item, Request r, MissionTemplate template, Location location) {
        boolean global = r.audience == Audience.GLOBAL;
        List<MissionTemplate> options = r.asCall && template.call() != null && item.allianceId == null && !global && generator.takesCalls(item.userId)
                ? callOptions(template, item.userId) : List.of();
        try {
            create(item, r, template, location, options);
        } catch (ApiException e) {
            // Etwa wenn inzwischen eine andere globale Lage begonnen hat.
            fail(item, e.getMessage());
        }
    }

    private void create(Item item, Request r, MissionTemplate template, Location location, List<MissionTemplate> options) {
        tx.executeWithoutResult(status -> {
            // Sperrt den Eintrag, damit ein doppelt ausgeführter Job keinen zweiten Einsatz erzeugt.
            if (db.sql("UPDATE deployment_items SET state = 'DONE' WHERE id = :id AND state = 'PENDING'")
                    .param("id", item.id).update() == 0) {
                return;
            }
            long missionId;
            if (r.audience == Audience.GLOBAL) {
                Long starter = db.sql("SELECT created_by FROM deployments WHERE id = :id").param("id", item.deploymentId)
                        .query(Long.class).optional().orElse(null);
                if (starter == null) {
                    throw ApiException.conflict("Das Konto, das die Lage geplant hat, gibt es nicht mehr.");
                }
                missionId = globals.create(starter, r.scale == 0 ? globals.suggestedScale() : r.scale, template, location);
                staging.started(item.deploymentId, missionId);
                if (r.notice != null && !r.notice.isBlank()) {
                    ids(PRESENT, Map.of("since", activeSince()))
                            .forEach(u -> events.publishEvent(new NoticeSent(u, r.notice.trim())));
                }
            } else if (item.allianceId == null) {
                missionId = service.create(item.userId, template, location.position(), location.address(),
                        options);
            } else {
                memberships.lockAlliance(item.allianceId);
                Long leader = db.sql("SELECT user_id FROM alliance_members WHERE alliance_id = :id AND leader")
                        .param("id", item.allianceId).query(Long.class).optional().orElse(null);
                if (leader == null) {
                    // Der Verbund wurde gerade aufgelöst.
                    return;
                }
                missionId = service.createMajor(leader, item.allianceId, template, location.position(),
                        location.address());
            }
            if (HIDDEN.equals(r.special)) {
                missions.disguise(missionId, r.bonus);
            } else {
                missions.markSpecial(missionId, r.special, r.bonus);
            }
            db.sql("UPDATE deployment_items SET mission_id = :mission WHERE id = :id").param("mission", missionId)
                    .param("id", item.id).update();
        });
    }

    private void fail(Item item, String error) {
        tx.executeWithoutResult(status -> {
            db.sql("UPDATE deployment_items SET state = 'FAILED', error = :error WHERE id = :id").param("error", error)
                    .param("id", item.id).update();
            staging.cancelled(item.deploymentId);
        });
    }

    /** @param anywhere nahe einer Wache notfalls an einer Adresse statt an einem Ort, der zur Vorlage passt */
    private Optional<Location> locate(Request r, Item item, MissionTemplate template, boolean anywhere) {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        return switch (r.place) {
            case POINT -> locations.at(r.point);
            case AREA -> Stream.generate(() -> randomPoint(r.area)).limit(AREA_ATTEMPTS)
                    .map(locations::at).flatMap(Optional::stream).findFirst();
            case STATION -> {
                Map<Boolean, List<Building>> own = buildings.ofUser(item.userId).stream()
                        .collect(Collectors.partitioningBy(b -> b.slots() > 0));
                List<Building> all = own.get(true).isEmpty() ? own.get(false) : own.get(true);
                List<Building> suited = generator.fitting(template, all);
                // Was das Team ausdrücklich verlangt, entsteht auch bei spezialisierten Wachen.
                List<Building> near = suited.isEmpty() ? all : suited;
                List<Building> matching = generator.inSuitableWeather(template, near);
                List<Building> stations = matching.isEmpty() ? near : matching;
                yield stations.isEmpty() ? Optional.empty()
                        : locations.find(stations.get(random.nextInt(stations.size())).position(),
                        settings.getDouble("missions.radiusMeters"), 0,
                        template.locationTypes(), anywhere);
            }
        };
    }

    /** Zufälliger Punkt im Vieleck: im umschließenden Rechteck würfeln, bis einer drin liegt. */
    static LatLon randomPoint(List<LatLon> polygon) {
        var lat = polygon.stream().mapToDouble(LatLon::lat).summaryStatistics();
        var lon = polygon.stream().mapToDouble(LatLon::lon).summaryStatistics();
        ThreadLocalRandom random = ThreadLocalRandom.current();
        LatLon point = polygon.get(0);
        for (int i = 0; i < 200; i++) {
            point = new LatLon(lat.getMin() + random.nextDouble() * (lat.getMax() - lat.getMin()),
                    lon.getMin() + random.nextDouble() * (lon.getMax() - lon.getMin()));
            if (Polygons.contains(polygon, point)) {
                return point;
            }
        }
        return point;
    }

    @Component
    static class StartHandler implements JobHandler {

        private final Deployments deployments;

        StartHandler(Deployments deployments) {
            this.deployments = deployments;
        }

        @Override
        public String type() {
            return START_JOB;
        }

        @Override
        public Instant run(long id) {
            return deployments.start(id);
        }
    }

    @Component
    static class ItemHandler implements JobHandler {

        private final Deployments deployments;

        ItemHandler(Deployments deployments) {
            this.deployments = deployments;
        }

        @Override
        public String type() {
            return ITEM_JOB;
        }

        @Override
        public Instant run(long id) {
            deployments.createMission(id);
            return null;
        }
    }
}
