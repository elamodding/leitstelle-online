package de.leitstellelive.missions;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.alliances.AllianceEventStore;
import de.leitstellelive.alliances.AllianceEventStore.Counts;
import de.leitstellelive.alliances.AllianceEventStore.Event;
import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.alliances.Memberships.Membership;
import de.leitstellelive.alliances.Rank.Right;
import de.leitstellelive.alliances.TreasuryService;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.AllianceChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.LocationFinder.Location;
import de.leitstellelive.missions.RequirementRule.Unit;
import de.leitstellelive.moderation.TextFilter;
import de.leitstellelive.routing.LatLon;
import de.leitstellelive.vehicles.VehicleRepository.Vehicle;
import de.leitstellelive.vehicles.VehicleRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Verbandsevents: In einem Umkreis entsteht eine Zeit lang in festen Abständen ein Einsatz für den ganzen Verbund. Die Einsätze gehören
 * wie Großlagen dem Verbund, lassen sich also nicht zurückziehen, und die Vergütung teilen sich die Beteiligten.
 */
@Service
public class AllianceEvents implements JobHandler {

    /** @param radius in Metern */
    public record Plan(String name, LatLon position, int radius, int minutes) {
    }

    public record Entry(Event event, Counts counts) {
    }

    /** @param availableAt fehlt, wenn sofort ein neues starten darf */
    public record Overview(Entry running, List<Entry> past, Instant availableAt) {
    }

    private static final Logger log = LoggerFactory.getLogger(AllianceEvents.class);
    private static final String JOB = "alliance.event";
    private static final int PAST = 10;
    /** So viele Einsätze lang kommt dieselbe Vorlage nicht noch einmal. */
    private static final int WITHOUT_REPEAT = 15;
    private static final int TEMPLATE_ATTEMPTS = 6;
    private static final Duration SWEEP = Duration.ofMinutes(10);
    private static final int MIN_RADIUS = 1000;
    private static final int MIN_MINUTES = 10;
    /** Fahrzeuge von Mitgliedern, die so lange nicht da waren, zählen bei der Auswahl nicht. */
    private static final Duration ACTIVE = Duration.ofDays(7);

    private final AllianceEventStore store;
    private final Memberships memberships;
    private final TreasuryService treasury;
    private final MissionService service;
    private final MissionRepository missions;
    private final VehicleRepository vehicles;
    private final BuildingService buildings;
    private final RequirementRules rules;
    private final LocationFinder locations;
    private final Catalog catalog;
    private final GameSettings settings;
    private final TextFilter filter;
    private final Json json;
    private final JobService jobs;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    AllianceEvents(AllianceEventStore store, Memberships memberships, TreasuryService treasury, MissionService service, MissionRepository missions,
                   VehicleRepository vehicles, BuildingService buildings, RequirementRules rules, LocationFinder locations, Catalog catalog, GameSettings settings, TextFilter filter,
                   Json json, JobService jobs, ApplicationEventPublisher events, TransactionTemplate tx) {
        this.store = store;
        this.memberships = memberships;
        this.treasury = treasury;
        this.service = service;
        this.missions = missions;
        this.vehicles = vehicles;
        this.buildings = buildings;
        this.rules = rules;
        this.locations = locations;
        this.catalog = catalog;
        this.settings = settings;
        this.filter = filter;
        this.json = json;
        this.jobs = jobs;
        this.events = events;
        this.tx = tx;
    }

    public Overview of(long userId) {
        Overview all = ofAlliance(memberships.require(userId).allianceId());
        return new Overview(all.running == null ? null : forMembers(all.running), all.past.stream().map(AllianceEvents::forMembers).toList(), all.availableAt);
    }

    public Overview ofAlliance(long allianceId) {
        return new Overview(store.running(allianceId).map(this::entry).orElse(null), store.past(allianceId, PAST).stream().map(this::entry).toList(),
                store.availableAt(allianceId).orElse(null));
    }

    private static Entry forMembers(Entry entry) {
        return new Entry(entry.event.forMembers(), entry.counts);
    }

    private Entry entry(Event event) {
        return new Entry(event, store.counts(event.id()));
    }

    /** @param price Betrag, den der Spieler gesehen hat. Hat er sich geändert, muss er noch einmal zustimmen */
    public void start(long userId, Plan plan, long price) {
        requireEnabled();
        filter.requireClean(plan.name);
        long allianceId = memberships.require(userId, Right.EVENTS).allianceId();
        requirePlace(plan);
        tx.executeWithoutResult(status -> {
            memberships.lockAlliance(allianceId);
            Membership member = memberships.holdWith(userId, Right.EVENTS);
            if (member.allianceId() != allianceId) {
                throw ApiException.conflict("Du hast den Verbund gewechselt.");
            }
            long minMembers = settings.getLong("alliance.eventMinMembers");
            if (memberships.memberIds(allianceId).size() < minMembers) {
                throw ApiException.conflict("Für ein Event braucht der Verbund mindestens " + minMembers + " Mitglieder.");
            }
            if (store.availableAt(allianceId).isPresent()) {
                throw ApiException.conflict("Seit dem letzten Event ist noch nicht genug Zeit vergangen.");
            }
            long cost = plan.minutes * settings.getLong("alliance.eventCostPerMinute");
            if (cost != price) {
                throw ApiException.conflict("Der Preis hat sich gerade geändert. Bitte prüfe ihn noch einmal.");
            }
            begin(allianceId, userId, false, plan, cost);
            if (cost > 0) {
                treasury.book(allianceId, userId, -cost, "Verbandsevent: " + plan.name.strip());
            }
        });
    }

    /** Das Team startet kostenlos, auch ohne Wartezeit und für kleine Verbünde. */
    public void startByTeam(long allianceId, long adminId, Plan plan) {
        requireEnabled();
        requirePlace(plan);
        tx.executeWithoutResult(status -> {
            memberships.lockAlliance(allianceId);
            if (memberships.memberIds(allianceId).isEmpty()) {
                throw ApiException.notFound("Diesen Verbund gibt es nicht mehr.");
            }
            begin(allianceId, adminId, true, plan, 0);
        });
    }

    private void requireEnabled() {
        if (!settings.getBoolean("feature.allianceEvents")) {
            throw ApiException.forbidden("Verbandsevents sind zurzeit abgeschaltet.");
        }
    }

    private void requirePlace(Plan plan) {
        long maxMinutes = settings.getLong("alliance.eventMaxMinutes");
        if (plan.minutes < MIN_MINUTES || plan.minutes > maxMinutes) {
            throw ApiException.badRequest("Ein Event dauert " + MIN_MINUTES + " bis " + maxMinutes + " Minuten.");
        }
        long maxKm = settings.getLong("alliance.eventMaxRadiusKm");
        if (plan.radius < MIN_RADIUS || plan.radius > maxKm * 1000) {
            throw ApiException.badRequest("Der Umkreis muss zwischen 1 und " + maxKm + " km liegen.");
        }
        if (locations.at(plan.position).isEmpty()) {
            throw ApiException.badRequest("Hier gibt es keine befahrbare Straße in der Nähe. Events gehen nur innerhalb Deutschlands.");
        }
    }

    private void begin(long allianceId, Long userId, boolean byTeam, Plan plan, long cost) {
        if (store.running(allianceId).isPresent()) {
            throw ApiException.conflict("Es läuft schon ein Event.");
        }
        Instant now = Sql.now();
        long id = store.insert(allianceId, userId, byTeam, plan.name.strip(), plan.position.lat(), plan.position.lon(), plan.radius, cost, now,
                now.plus(Duration.ofMinutes(plan.minutes)));
        jobs.scheduleUnique(JOB, id, now);
        events.publishEvent(new AllianceChanged(allianceId));
    }

    /** Beendet das laufende Event vorzeitig. Was schon entstanden ist, lässt sich noch abarbeiten. */
    public void stop(long userId) {
        long allianceId = memberships.require(userId, Right.EVENTS).allianceId();
        stopFor(allianceId);
    }

    /** @return das beendete Event */
    public Event stopFor(long allianceId) {
        return tx.execute(status -> {
            Event event = store.running(allianceId).filter(e -> store.end(e.id(), Sql.now()))
                    .orElseThrow(() -> ApiException.conflict("Es läuft kein Event."));
            events.publishEvent(new AllianceChanged(allianceId));
            return event;
        });
    }

    @Override
    public String type() {
        return JOB;
    }

    @Override
    public Instant run(long id) {
        Event event = store.find(id).orElse(null);
        if (event == null) {
            return null;
        }
        Instant now = Sql.now();
        if (event.endedAt() == null) {
            // Abschalten beendet auch laufende.
            if (event.endsAt().isAfter(now) && settings.getBoolean("feature.allianceEvents")) {
                try {
                    spawn(event);
                } catch (RuntimeException e) {
                    // Etwa der Routing-Dienst: Das Event läuft weiter, der nächste Einsatz kommt im nächsten Takt.
                    log.warn("Verbandsevent {}: Einsatz fällt aus", id, e);
                }
                Instant next = now.plusSeconds(settings.getLong("alliance.eventIntervalSeconds"));
                return next.isBefore(event.endsAt()) ? next : event.endsAt();
            }
            // Nach einem Stillstand des Servers zählt das geplante Ende.
            Instant over = event.endsAt().isBefore(now) ? event.endsAt() : now;
            tx.executeWithoutResult(status -> {
                if (store.end(id, over)) {
                    events.publishEvent(new AllianceChanged(event.allianceId()));
                }
            });
        }
        Instant sweep = (event.endedAt() == null ? now : event.endedAt()).plus(Duration.ofMinutes(settings.getLong("alliance.eventLeftoverMinutes")));
        if (sweep.isAfter(now)) {
            return sweep;
        }
        boolean busy = false;
        for (long mission : missions.openOfEvent(id)) {
            busy |= service.dropIdle(mission);
        }
        return busy ? now.plus(SWEEP) : null;
    }

    private void spawn(Event event) {
        if (missions.openOfEvent(event.id()).size() >= settings.getLong("alliance.eventMaxOpen")) {
            return;
        }
        LatLon center = new LatLon(event.lat(), event.lon());
        ThreadLocalRandom random = ThreadLocalRandom.current();
        for (MissionTemplate template : choices(event)) {
            Optional<Location> place = locations.find(center, event.radius(), template.locationTypes().get(random.nextInt(template.locationTypes().size())))
                    .filter(l -> LocationFinder.distance(center, l.position()) <= event.radius());
            if (place.isPresent()) {
                create(event.id(), template, place.get());
                return;
            }
        }
    }

    /** Ausgeloste Vorlagen, die der Verbund mit seinen Fahrzeugen schafft. Kann er keine, sind es die kleinsten. */
    private List<MissionTemplate> choices(Event event) {
        List<Vehicle> fleet = vehicles.ofAlliance(event.allianceId(), Sql.now().minus(ACTIVE)).stream().filter(v -> !v.offDuty()).toList();
        Map<String, Integer> perOrg = new HashMap<>();
        fleet.forEach(v -> perOrg.merge(catalog.vehicleType(v.typeId()).org(), 1, Integer::sum));
        List<StationProfile> usable = profiles(event.allianceId());
        List<Unit> units = service.dependable(fleet);
        Set<Long> recent = new HashSet<>(missions.recentTemplates(event.id(), WITHOUT_REPEAT));
        List<MissionTemplate> suited = catalog.missionTemplates().stream().filter(t -> !t.locationTypes().isEmpty()
                && StationProfile.isUnlocked(t.unlock(), usable, perOrg.getOrDefault(t.org(), 0)) && rules.covers(requirements(t), units)
                && rules.covers(PersonCare.careNeeds(t), units)).toList();
        if (suited.isEmpty()) {
            suited = catalog.missionTemplates().stream().filter(t -> !t.locationTypes().isEmpty())
                    .sorted(Comparator.comparingLong(MissionTemplate::credits)).limit(20).toList();
        }
        List<MissionTemplate> fresh = suited.stream().filter(t -> !recent.contains(t.id())).toList();
        List<MissionTemplate> pool = new ArrayList<>(fresh.isEmpty() ? suited : fresh);
        List<MissionTemplate> drawn = new ArrayList<>();
        while (!pool.isEmpty() && drawn.size() < TEMPLATE_ATTEMPTS) {
            int ticket = ThreadLocalRandom.current().nextInt(Math.max(1, pool.stream().mapToInt(MissionTemplate::weight).sum()));
            int index = 0;
            while (index < pool.size() - 1 && (ticket -= pool.get(index).weight()) >= 0) {
                index++;
            }
            drawn.add(pool.remove(index));
        }
        return Collections.unmodifiableList(drawn);
    }

    /** Alle Gebäude der Mitglieder. Krankenhäuser nur, wenn sie dem Verbund gehören, denn nur dorthin gehen Patienten eines Events. */
    private List<StationProfile> profiles(long allianceId) {
        return Stream.concat(buildings.ofAlliance(allianceId).stream(),
                        memberships.memberIds(allianceId).stream().flatMap(id -> buildings.ofUser(id).stream()).filter(b -> b.beds() == 0 && b.allianceId() == null))
                .map(b -> StationProfile.of(b, catalog)).toList();
    }

    private JsonNode requirements(MissionTemplate template) {
        return json.read(template.requirementsJson(), JsonNode.class);
    }

    private void create(long eventId, MissionTemplate template, Location place) {
        tx.executeWithoutResult(status -> {
            Event found = store.find(eventId).orElse(null);
            if (found == null) {
                return;
            }
            // Erst der Verbund, dann das Event: So sperrt auch, wer eines startet oder den Verbund auflöst.
            memberships.lockAlliance(found.allianceId());
            Event event = store.lockRunning(eventId).orElse(null);
            Long owner = event == null ? null : memberships.owner(event.allianceId(), event.starterId()).orElse(null);
            if (owner == null) {
                return;
            }
            long id = service.createMajor(owner, event.allianceId(), template, place.position(), place.address());
            missions.markEvent(id, eventId, service.reward(template.credits()) * settings.getLong("alliance.eventBonusPercent") / 100);
        });
    }
}
