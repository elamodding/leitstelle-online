package de.leitstellelive.missions;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.OwnListChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.MissionService.AlarmResult;
import de.leitstellelive.missions.MissionService.Busy;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.users.InboxService;
import de.leitstellelive.vehicles.VehicleRepository;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Aufträge mit festem Beginn: Theaterwachen, Sanitätsdienste, Demonstrationen und Krankentransporte. Der Spieler sieht sie vorher,
 * sagt zu oder ab und teilt seine Fahrzeuge ein, auf Wunsch gleich mit einer Ablösung. Zum Beginn fahren sie von selbst los.
 */
@Service
public class MissionPlans implements JobHandler {

    static final String LIST = "plans";
    private static final String JOB = "plan.start";
    private static final String TRANSPORT = "KTW";
    /** So kurz vor dem Beginn kommt nichts Neues mehr, sonst bliebe keine Zeit zum Einteilen. */
    private static final int MIN_LEAD_MINUTES = 20;
    private static final int STEP_MINUTES = 15;
    private static final int PLACE_ATTEMPTS = 3;
    private static final int PLAYERS_PER_RUN = 20;
    private static final int MOST_VEHICLES = 50;
    /** Erst ab dieser Dauer lohnt sich eine Ablösung. */
    static final int RELIEF_MINUTES = 60;
    /** So lange nach dem Beginn darf ein Fahrzeug noch nachkommen, das bis dahin gebunden war. */
    static final Duration PATIENCE = Duration.ofMinutes(30);
    static final int RETRY_SECONDS = 60;
    /** Wer so lange nichts bekam, war weg und findet wieder die volle Auswahl vor. */
    private static final Duration AWAY = Duration.ofHours(6);
    private static final Logger log = LoggerFactory.getLogger(MissionPlans.class);

    /**
     * @param minutes  Dauer einer Absicherung, 0 bei einem Krankentransport
     * @param credits  Vergütung ohne Zuschläge
     * @param needs    was gebraucht wird, noch ohne Fahrzeuge
     * @param shifts   eingeteilte Fahrzeuge der ersten Schicht und der Ablösung
     * @param reliefAt wann die Ablösung losfährt, fehlt bei kurzen Aufträgen
     */
    public record View(long id, String keyword, String description, String org, String address, double lat, double lon, Long buildingId,
                       Instant startsAt, int minutes, long credits, List<RequirementRule.Status> needs, boolean accepted,
                       List<List<Long>> shifts, Instant reliefAt) {
    }

    /**
     * @param mission der Einsatz, sobald der Auftrag begonnen hat
     * @param begunAt wann das war
     * @param going   schon losgeschickt oder vorgemerkt
     * @param waiting noch mit einem Patienten unterwegs, fehlt vor der ersten Alarmierung
     */
    private record Plan(long id, long userId, Long buildingId, String template, LatLon position, String address, Instant startsAt, int minutes,
                        boolean accepted, List<Long> first, List<Long> second, Long mission, Instant begunAt, List<Long> going, List<Long> waiting) {

        Instant reliefAt() {
            return minutes < RELIEF_MINUTES ? null : startsAt.plus(Duration.ofMinutes(minutes / 2));
        }
    }

    private final JdbcClient db;
    private final Catalog catalog;
    private final GameSettings settings;
    private final Json json;
    private final RequirementRules rules;
    private final MissionService service;
    private final MissionRepository missions;
    private final MissionGenerator generator;
    private final MissionReliefs reliefs;
    private final LocationFinder locations;
    private final VehicleRepository vehicles;
    private final JobService jobs;
    private final InboxService inbox;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    MissionPlans(JdbcClient db, Catalog catalog, GameSettings settings, Json json, RequirementRules rules, MissionService service,
                 MissionRepository missions, MissionGenerator generator, MissionReliefs reliefs, LocationFinder locations, VehicleRepository vehicles,
                 JobService jobs, InboxService inbox, ApplicationEventPublisher events, TransactionTemplate tx) {
        this.db = db;
        this.catalog = catalog;
        this.settings = settings;
        this.json = json;
        this.rules = rules;
        this.service = service;
        this.missions = missions;
        this.generator = generator;
        this.reliefs = reliefs;
        this.locations = locations;
        this.vehicles = vehicles;
        this.jobs = jobs;
        this.inbox = inbox;
        this.events = events;
        this.tx = tx;
    }

    /** Offene und zugesagte Aufträge, der nächste zuerst. */
    public List<View> of(long userId) {
        return list("user_id = :id AND mission_id IS NULL ORDER BY starts_at, id", userId).stream().flatMap(p -> catalog.missionTemplate(p.template).map(t -> view(p, t)).stream()).toList();
    }

    private View view(Plan p, MissionTemplate t) {
        return new View(p.id, t.keyword(), t.description(), t.org(), p.address, p.position.lat(), p.position.lon(), p.buildingId, p.startsAt, p.minutes,
                service.reward(credits(t, p.minutes)), rules.evaluate(needs(t), List.of()), p.accepted, List.of(p.first, p.second), p.reliefAt());
    }

    private long credits(MissionTemplate template, int minutes) {
        return template.credits() + service.guardExtra(json.read(template.requirementsJson(), JsonNode.class), minutes);
    }

    /** Alle Anforderungen samt Fahrzeugen für Patienten, die sicher dazugehören. */
    private JsonNode needs(MissionTemplate template) {
        JsonNode requirements = json.read(template.requirementsJson(), JsonNode.class);
        if (!template.patients().certain()) {
            return requirements;
        }
        ArrayNode all = JsonNodeFactory.instance.arrayNode();
        Set<String> roles = new HashSet<>();
        requirements.forEach(r -> {
            all.add(r);
            roles.add(r.path("role").asText());
        });
        PersonCare.careNeeds(template).forEach(r -> {
            if (roles.add(r.path("role").asText())) {
                all.add(r);
            }
        });
        return all;
    }

    /** Sagt zu oder ändert die Einteilung. */
    @Transactional
    public void accept(long userId, long id, Set<Long> first, Set<Long> second) {
        requireFeature();
        // Zuerst der Spieler, damit zwei Zusagen zugleich die Grenze nicht überschreiten.
        db.sql("SELECT id FROM users WHERE id = :id FOR UPDATE").param("id", userId).query(Long.class).single();
        Plan plan = lock(userId, id);
        if (first.isEmpty()) {
            throw ApiException.badRequest("Teile mindestens ein Fahrzeug ein.");
        }
        if (!second.isEmpty() && plan.reliefAt() == null) {
            throw ApiException.badRequest("Dieser Auftrag ist zu kurz für eine Ablösung.");
        }
        if (first.size() > MOST_VEHICLES || second.size() > MOST_VEHICLES) {
            throw ApiException.badRequest("Mehr als " + MOST_VEHICLES + " Fahrzeuge je Schicht gehen nicht.");
        }
        if (!Collections.disjoint(first, second)) {
            throw ApiException.badRequest("Ein Fahrzeug kann nicht sich selbst ablösen.");
        }
        Set<Long> all = new HashSet<>(first);
        all.addAll(second);
        if (vehicles.findAll(all).stream().filter(v -> v.userId() == userId).count() != all.size()) {
            throw ApiException.notFound("Mindestens ein Fahrzeug wurde nicht gefunden.");
        }
        long most = settings.getLong("plans.maxAccepted");
        if (!plan.accepted && db.sql("SELECT count(*) FROM mission_plans WHERE user_id = :user AND accepted AND mission_id IS NULL").param("user", userId).query(Long.class).single() >= most) {
            throw ApiException.conflict("Mehr als " + most + " Aufträge kannst du nicht zugleich zusagen.");
        }
        db.sql("UPDATE mission_plans SET accepted = true, first_shift = :first, second_shift = :second WHERE id = :id")
                .param("first", first.toArray(Long[]::new)).param("second", second.toArray(Long[]::new)).param("id", id).update();
        changed(userId);
    }

    /** Lehnt ab oder sagt wieder ab. Beides kostet nichts. */
    @Transactional
    public void drop(long userId, long id) {
        lock(userId, id);
        remove(id);
        changed(userId);
    }

    private void remove(long id) {
        delete(id);
        jobs.cancelUnique(JOB, id);
    }

    private void changed(long userId) {
        events.publishEvent(new OwnListChanged(userId, LIST));
    }

    private void requireFeature() {
        if (!settings.getBoolean("feature.missionPlans")) {
            throw ApiException.conflict("Die Einsatzplanung ist derzeit abgeschaltet.");
        }
    }

    private Plan lock(long userId, long id) {
        return list("id = :id AND mission_id IS NULL FOR UPDATE", id).stream().filter(p -> p.userId == userId).findFirst()
                .orElseThrow(() -> ApiException.notFound("Diesen Auftrag gibt es nicht mehr."));
    }

    private List<Plan> list(String where, long id) {
        return db.sql("SELECT id, user_id, building_id, template_key, ST_Y(geom::geometry) AS lat, ST_X(geom::geometry) AS lon, address, starts_at, minutes, accepted, "
                + "first_shift, second_shift, mission_id, begun_at, going, waiting FROM mission_plans WHERE " + where).param("id", id).query(MissionPlans::map).list();
    }

    private static Plan map(ResultSet rs, int row) throws SQLException {
        return new Plan(rs.getLong("id"), rs.getLong("user_id"), rs.getObject("building_id", Long.class), rs.getString("template_key"), new LatLon(rs.getDouble("lat"), rs.getDouble("lon")),
                rs.getString("address"), Sql.instant(rs, "starts_at"), rs.getInt("minutes"), rs.getBoolean("accepted"), ids(rs, "first_shift"), ids(rs, "second_shift"),
                rs.getObject("mission_id", Long.class), Sql.instant(rs, "begun_at"), ids(rs, "going"), rs.getArray("waiting") == null ? null : ids(rs, "waiting"));
    }

    static List<Long> ids(ResultSet rs, String column) throws SQLException {
        return List.of((Long[]) rs.getArray(column).getArray());
    }

    /** Neue Aufträge für alle, die gerade spielen und nicht genug zur Auswahl haben. */
    void offer() {
        if (!settings.getBoolean("feature.missionPlans") || settings.getLong("plans.offers") == 0) {
            return;
        }
        List<Long> waiting = db.sql("""
                        SELECT u.id FROM users u WHERE u.last_seen > :seen AND u.practice_json IS NULL AND u.session_owner_id IS NULL
                            AND coalesce(u.settings_json ->> 'tutorial', 'false') <> 'true'
                            AND (u.plans_offered_at IS NULL OR u.plans_offered_at < :before)
                            AND (SELECT count(*) FROM mission_plans p WHERE p.user_id = u.id AND NOT p.accepted) < :offers
                            AND EXISTS (SELECT 1 FROM vehicles v WHERE v.user_id = u.id)
                        ORDER BY u.plans_offered_at NULLS FIRST LIMIT :most""")
                .param("seen", Sql.ts(Sql.now().minus(Duration.ofMinutes(settings.getLong("missions.activeMinutes")))))
                .param("before", Sql.ts(Sql.now().minus(Duration.ofMinutes(settings.getLong("plans.everyMinutes")))))
                .param("offers", settings.getLong("plans.offers")).param("most", PLAYERS_PER_RUN).query(Long.class).list();
        for (long userId : waiting) {
            try {
                offer(userId);
            } catch (ApiException e) {
                log.warn("Keine neuen Aufträge für Spieler {}: {}", userId, e.toString());
                if (e.status() == HttpStatus.SERVICE_UNAVAILABLE) {
                    // Das Routing antwortet nicht, für alle anderen würde es genauso lange dauern.
                    return;
                }
            } catch (RuntimeException e) {
                log.warn("Keine neuen Aufträge für Spieler {}: {}", userId, e.toString());
            }
        }
    }

    /** Beim ersten Mal und nach langer Pause kommen alle auf einmal, sonst einer. Ablehnen bringt also nichts schneller. */
    public void offer(long userId) {
        boolean fresh = db.sql("SELECT plans_offered_at IS NULL OR plans_offered_at < :away FROM users WHERE id = :id").param("away", Sql.ts(Sql.now().minus(AWAY)))
                .param("id", userId).query(Boolean.class).single();
        // Zuerst merken: Wer nichts bekommen kann, ist sonst jede Minute wieder dran.
        db.sql("UPDATE users SET plans_offered_at = :now WHERE id = :id").param("now", Sql.ts(Sql.now())).param("id", userId).update();
        List<Plan> known = list("user_id = :id", userId);
        long open = known.stream().filter(p -> !p.accepted).count();
        long wanted = settings.getLong("plans.offers") - open;
        List<Building> stations = generator.generating(userId);
        Set<String> taken = known.stream().map(p -> p.template).collect(Collectors.toCollection(HashSet::new));
        // Nur aus dem Katalog: Eigene Einsätze der Spieler haben kein festes Gegenstück, das bis zum Beginn bleibt.
        List<MissionTemplate> suitable = new ArrayList<>(generator.possible(userId).stream().filter(t -> t.id() != 0 && isPlannable(t) && !taken.contains(t.key())).toList());
        Collections.shuffle(suitable);
        boolean any = false;
        for (long i = fresh ? wanted : Math.min(1, wanted); i > 0; i--) {
            // Abwechselnd nach Art, sonst gingen die wenigen Krankentransporte unter.
            boolean transport = ThreadLocalRandom.current().nextInt(3) == 0;
            Optional<MissionTemplate> next = suitable.stream().filter(t -> isTransport(t) == transport).findFirst().or(() -> suitable.stream().findFirst());
            if (next.isEmpty()) {
                break;
            }
            suitable.remove(next.get());
            any |= create(userId, next.get(), stations);
        }
        if (any) {
            changed(userId);
        }
    }

    static boolean isPlannable(MissionTemplate template) {
        return template.procedure() == Catalog.Procedure.GUARD || isTransport(template);
    }

    private static boolean isTransport(MissionTemplate template) {
        return template.procedure() == null && template.patients().certain() && TRANSPORT.equals(template.patients().role());
    }

    private boolean create(long userId, MissionTemplate template, List<Building> stations) {
        List<Building> near = generator.fitting(template, stations);
        if (near.isEmpty()) {
            return false;
        }
        ThreadLocalRandom random = ThreadLocalRandom.current();
        Building station = near.get(random.nextInt(near.size()));
        Optional<LocationFinder.Location> place = Optional.empty();
        for (int i = 1; i <= PLACE_ATTEMPTS && place.isEmpty(); i++) {
            place = locations.find(station.position(), settings.getDouble("missions.radiusMeters"), 0, template.locationTypes(), i == PLACE_ATTEMPTS);
        }
        if (place.isEmpty()) {
            return false;
        }
        long longest = Math.max(MIN_LEAD_MINUTES + STEP_MINUTES, 60 * settings.getLong("plans.leadHours"));
        // Auf die Viertelstunde, so liest es sich wie ein Dienstplan.
        long quarter = Duration.ofMinutes(STEP_MINUTES).toSeconds();
        long start = Sql.now().plus(Duration.ofMinutes(random.nextLong(MIN_LEAD_MINUTES, longest + 1))).getEpochSecond();
        Instant startsAt = Instant.ofEpochSecond((start + quarter - 1) / quarter * quarter);
        int minutes = isTransport(template) ? 0 : minutes(random);
        LatLon at = place.get().position();
        String address = place.get().address();
        tx.executeWithoutResult(status -> {
            long id = db.sql("INSERT INTO mission_plans (user_id, building_id, template_key, geom, address, starts_at, minutes) VALUES (:user, :building, :template, "
                            + "ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography, :address, :start, :minutes) RETURNING id")
                    .param("user", userId).param("building", station.id()).param("template", template.key()).param("lon", at.lon()).param("lat", at.lat())
                    .param("address", address).param("start", Sql.ts(startsAt)).param("minutes", minutes).query(Long.class).single();
            jobs.scheduleUnique(JOB, id, startsAt);
        });
        return true;
    }

    private int minutes(ThreadLocalRandom random) {
        long shortest = settings.getLong("plans.minMinutes");
        long longest = Math.max(shortest, settings.getLong("plans.maxMinutes"));
        long steps = (longest - shortest) / STEP_MINUTES;
        return (int) (shortest + STEP_MINUTES * random.nextLong(steps + 1));
    }

    @Override
    public String type() {
        return JOB;
    }

    /**
     * Der Auftrag beginnt. Ohne Zusage verfällt er. Der Plan bleibt stehen, bis alle Fahrzeuge unterwegs sind: Bricht der Lauf ab, macht der
     * nächste dort weiter.
     */
    @Override
    public Instant run(long id) {
        Plan known = find(id);
        if (known == null) {
            return null;
        }
        Plan plan = known.mission != null ? known : tx.execute(status -> begin(id));
        return plan == null ? null : depart(plan);
    }

    private Plan find(long id) {
        return list("id = :id", id).stream().findFirst().orElse(null);
    }

    /** Legt den Einsatz an und merkt ihn im Plan. */
    private Plan begin(long id) {
        // Wache vor Spieler, wie beim Abriss und beim Löschen eines Kontos.
        db.sql("SELECT b.id FROM buildings b JOIN mission_plans p ON p.building_id = b.id WHERE p.id = :id FOR UPDATE OF b").param("id", id).query(Long.class).optional();
        db.sql("SELECT u.id FROM users u JOIN mission_plans p ON p.user_id = u.id WHERE p.id = :id FOR UPDATE OF u").param("id", id).query(Long.class).optional();
        Plan plan = list("id = :id FOR UPDATE", id).stream().findFirst().orElse(null);
        if (plan == null || plan.mission != null) {
            return plan;
        }
        changed(plan.userId);
        MissionTemplate template = catalog.missionTemplate(plan.template).orElse(null);
        if (!plan.accepted || template == null) {
            delete(id);
            return null;
        }
        long mission = service.create(plan.userId, template, plan.position, plan.address);
        if (plan.buildingId != null) {
            missions.setStation(mission, plan.buildingId);
        }
        if (plan.minutes > 0) {
            missions.bind(mission, 60 * plan.minutes, service.reward(credits(template, plan.minutes)));
        }
        db.sql("UPDATE mission_plans SET mission_id = :mission, begun_at = :now WHERE id = :id").param("mission", mission).param("now", Sql.ts(Sql.now()))
                .param("id", id).update();
        return find(id);
    }

    /**
     * Schickt die erste Schicht los. Wer gerade einen Patienten fährt, wird jede Minute neu gefragt, bis {@link #PATIENCE} um ist.
     *
     * @return wann es weitergeht, {@code null}, wenn alles erledigt ist
     */
    private Instant depart(Plan plan) {
        long mission = plan.mission;
        Set<Long> going = new LinkedHashSet<>(plan.going);
        List<Vehicle> wanted = new ArrayList<>();
        for (Vehicle vehicle : vehicles.findAll(plan.waiting == null ? plan.first : plan.waiting)) {
            if (belongs(vehicle, mission)) {
                going.add(vehicle.id());
            } else if (vehicle.userId() == plan.userId && !going.contains(vehicle.id())) {
                wanted.add(vehicle);
            }
        }
        Set<Long> waiting = new LinkedHashSet<>();
        boolean open = missions.find(mission).filter(m -> m.state() == MissionRepository.State.OPEN).isPresent();
        boolean patient = Sql.now().isBefore(plan.begunAt.plus(PATIENCE));
        if (open && !wanted.isEmpty()) {
            try {
                AlarmResult result = service.alarm(plan.userId, mission, ids(wanted), Busy.FOLLOW_UP, false);
                going.addAll(result.alarmed());
                going.addAll(result.queued());
            } catch (ApiException e) {
                if (e.status().is5xxServerError() && patient) {
                    // Routing-Dienst gestört: Der nächste Lauf versucht es noch einmal.
                    return Sql.now().plusSeconds(RETRY_SECONDS);
                }
                log.info("Geplanter Einsatz {} ohne Fahrzeuge: {}", mission, e.getMessage());
            }
            if (patient) {
                vehicles.findAll(ids(wanted)).stream().filter(v -> !going.contains(v.id()) && isTransporting(v)).forEach(v -> waiting.add(v.id()));
            }
        }
        db.sql("UPDATE mission_plans SET going = :going, waiting = :waiting WHERE id = :id").param("going", going.toArray(Long[]::new))
                .param("waiting", waiting.toArray(Long[]::new)).param("id", plan.id).update();
        boolean queued = vehicles.findAll(going).stream().anyMatch(v -> v.nextMissionIds().contains(mission));
        if (open && patient && (!waiting.isEmpty() || queued)) {
            return Sql.now().plusSeconds(RETRY_SECONDS);
        }
        tx.executeWithoutResult(status -> finish(plan, going));
        return null;
    }

    /** Zuschlag, Ablösung und Nachricht, zusammen mit dem Ende des Plans. */
    private void finish(Plan plan, Set<Long> going) {
        boolean open = missions.lock(plan.mission).filter(m -> m.state() == MissionRepository.State.OPEN).isPresent();
        if (delete(plan.id) == 0) {
            return;
        }
        List<Vehicle> units = vehicles.findAll(going);
        // Vorgemerkte zählen nicht: Sonst ließe sich dasselbe Fahrzeug für mehrere Aufträge zugleich einteilen.
        List<Vehicle> gone = units.stream().filter(v -> !v.nextMissionIds().contains(plan.mission)).toList();
        MissionTemplate template = catalog.missionTemplate(plan.template).orElse(null);
        if (open && template != null && !gone.isEmpty() && rules.covers(needs(template), service.dependable(gone))) {
            long bonus = Math.round(service.reward(credits(template, plan.minutes)) * settings.getLong("plans.bonusPercent") / 100.0);
            if (bonus > 0) {
                missions.addBonus(plan.mission, bonus);
                service.report(plan.mission, "Einsatzplanung: Alles Nötige war eingeteilt. Dafür gibt es " + bonus + " Credits zusätzlich.");
            }
        }
        Set<Long> second = existing(plan.userId, plan.second);
        Set<Long> first = units.stream().filter(v -> belongs(v, plan.mission)).map(Vehicle::id).collect(Collectors.toCollection(LinkedHashSet::new));
        if (open && !second.isEmpty() && !first.isEmpty()) {
            reliefs.add(plan.userId, plan.mission, first, second, plan.reliefAt());
        }
        if (open && !going.containsAll(plan.first)) {
            String keyword = template == null ? "Auftrag" : template.keyword();
            inbox.send(plan.userId, "Geplanter Einsatz: Fahrzeuge fehlen", "„" + keyword + "“ (" + plan.address + ") hat begonnen, aber "
                    + missing(plan.first, going) + " Schick bitte Ersatz.");
        }
    }

    private int delete(long id) {
        return db.sql("DELETE FROM mission_plans WHERE id = :id").param("id", id).update();
    }

    /** Gehört zu diesem Einsatz oder fährt ihn als Nächstes an. */
    static boolean belongs(Vehicle vehicle, long mission) {
        return vehicle.missionId() != null && vehicle.missionId() == mission || vehicle.nextMissionIds().contains(mission);
    }

    /** Beim Patienten, auf der Fahrt zum Krankenhaus oder dort. Danach ist es von selbst wieder frei. */
    static boolean isTransporting(Vehicle vehicle) {
        return vehicle.status() == 5 || vehicle.status() == 7 || vehicle.status() == 8;
    }

    static Set<Long> ids(Collection<Vehicle> list) {
        return list.stream().map(Vehicle::id).collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private String missing(List<Long> wanted, Collection<Long> going) {
        List<Long> absent = wanted.stream().filter(id -> !going.contains(id)).toList();
        List<String> names = vehicles.findAll(absent).stream().map(Vehicle::callsign).sorted().toList();
        return names.isEmpty() ? absent.size() + " eingeteilte Fahrzeuge gibt es nicht mehr." : "nicht losfahren konnten: " + String.join(", ", names) + ".";
    }

    private Set<Long> existing(long userId, Collection<Long> ids) {
        return vehicles.findAll(ids).stream().filter(v -> v.userId() == userId).map(Vehicle::id).collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
