package de.leitstellelive.missions;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.alliances.AllianceService;
import de.leitstellelive.alliances.Memberships.Membership;
import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.alliances.Rank.Right;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.chat.ChatService;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.AllianceChanged;
import de.leitstellelive.core.GameEvents.AllianceMembersRemoved;
import de.leitstellelive.core.GameEvents.MissionShared;
import de.leitstellelive.core.GameEvents.MissionWithdrawn;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.missions.LocationFinder.Location;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.missions.MissionRepository.State;
import de.leitstellelive.moderation.TextFilter;
import de.leitstellelive.routing.LatLon;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** Gemeinsame Einsätze: Freigabe für den Verbund, Großlagen und Aufräumen nach einem Austritt. */
@Service
public class SharedMissions {

    /** Großlage zur Auswahl, {@code requirements} mit Bestand 0. */
    public record MajorTemplate(String key, String keyword, String description, String org, long credits,
                                int durationSeconds, List<RequirementRule.Status> requirements, Catalog.Site site) {
    }

    private static final Duration SHARE_PAUSE = Duration.ofMinutes(1);

    private final MissionService service;
    private final MissionRepository missions;
    private final PersonCare care;
    private final Memberships memberships;
    private final AllianceService alliances;
    private final ChatService chat;
    private final BuildingService buildings;
    private final RequirementRules rules;
    private final LocationFinder locations;
    private final Catalog catalog;
    private final GameSettings settings;
    private final Json json;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;
    private final TextFilter filter;

    SharedMissions(MissionService service, MissionRepository missions, PersonCare care, Memberships memberships,
                   AllianceService alliances, ChatService chat, BuildingService buildings, RequirementRules rules,
                   LocationFinder locations, Catalog catalog, GameSettings settings, Json json, ApplicationEventPublisher events,
                   TransactionTemplate tx, TextFilter filter) {
        this.service = service;
        this.missions = missions;
        this.care = care;
        this.memberships = memberships;
        this.alliances = alliances;
        this.chat = chat;
        this.buildings = buildings;
        this.rules = rules;
        this.locations = locations;
        this.catalog = catalog;
        this.settings = settings;
        this.json = json;
        this.events = events;
        this.tx = tx;
        this.filter = filter;
    }

    /** Gibt einen eigenen Einsatz für den Verbund frei. */
    @Transactional
    public void share(long userId, long missionId) {
        Membership member = memberships.hold(userId)
                .orElseThrow(() -> ApiException.conflict("Du gehörst keinem Verbund an."));
        Mission mission = missions.lock(missionId).filter(m -> m.userId() == userId && !m.major())
                .orElseThrow(() -> ApiException.notFound("Einsatz nicht gefunden."));
        if (mission.state() != State.OPEN) {
            throw ApiException.conflict("Dieser Einsatz ist bereits beendet.");
        }
        if (mission.unpaid()) {
            throw ApiException.conflict("Übungen und Probeläufe lassen sich nicht freigeben.");
        }
        EmergencyCalls.requireClassified(mission);
        if (mission.allianceId() == null) {
            // Jede Freigabe meldet sich bei allen Mitgliedern.
            if (missions.sharedChangedAt(missionId).filter(at -> at.plus(SHARE_PAUSE).isAfter(Sql.now())).isPresent()) {
                throw ApiException.conflict("Du hast die Freigabe gerade erst zurückgenommen. Warte einen Moment.");
            }
            missions.setAlliance(missionId, member.allianceId());
            events.publishEvent(new MissionShared(userId, missionId, member.allianceId()));
        }
    }

    /** Stellt einen freigegebenen Einsatz wieder privat. Fahrzeuge anderer rücken ein. */
    @Transactional
    public void unshare(long userId, long missionId) {
        memberships.hold(userId);
        Mission mission = missions.lock(missionId).filter(m -> m.userId() == userId && !m.major())
                .orElseThrow(() -> ApiException.notFound("Einsatz nicht gefunden."));
        if (mission.state() != State.OPEN) {
            throw ApiException.conflict("Dieser Einsatz ist bereits beendet.");
        }
        if (mission.allianceId() != null) {
            if (service.isOwedToOthers(mission)) {
                throw ApiException.conflict("Andere haben hier schon geholfen und bekommen dafür ihren Anteil. Der Einsatz bleibt deshalb freigegeben.");
            }
            Instant now = Sql.now();
            withdraw(mission, now);
            service.evaluate(missionId, now);
        }
    }

    /** Beendet die Freigabe eines gesperrten Einsatzes und schickt fremde Fahrzeuge zurück. */
    private void withdraw(Mission mission, Instant now) {
        if (mission.allianceId() != null) {
            missions.setAlliance(mission.id(), null);
            events.publishEvent(new MissionWithdrawn(mission.allianceId(), mission.id()));
        }
        // Vor dem Einrücken, denn dabei verlieren fremde Fahrzeuge die Bindung an ihre Person.
        care.dropImpossibleTransports(mission.userId(), mission.id());
        service.release(mission.id(), now, v -> v.userId() != mission.userId());
    }

    /** Rückmeldung für den Einsatzverlauf, auf Wunsch auch für den Verbundschat. */
    @Transactional
    public void report(long userId, long missionId, String text, boolean toChat) {
        if (missions.find(missionId).filter(Mission::global).isPresent()) {
            // Diesen Verlauf lesen alle Spieler, nicht nur Bekannte aus dem Verbund.
            chat.requireNotMuted(userId);
        }
        service.report(userId, missionId, filter.mask(text));
        if (toChat) {
            chat.sendReport(userId, missionId, missions.find(missionId).orElseThrow().knownKeyword(), text);
        }
    }

    public List<MajorTemplate> majorTemplates() {
        return catalog.majorTemplates().stream().map(t -> new MajorTemplate(t.key(), t.keyword(), t.description(),
                t.org(), service.reward(t.credits()), t.durationSeconds(),
                rules.evaluate(json.read(t.requirementsJson(), JsonNode.class), List.of()), t.site())).toList();
    }

    /** Startet eine Großlage an der gewählten Stelle. Ist die Vorlage an einen Ort gebunden, liegt sie immer dort. */
    public long startMajor(long userId, String key, LatLon position) {
        if (!settings.getBoolean("feature.majorMissions")) {
            throw ApiException.forbidden("Großlagen sind zurzeit abgeschaltet.");
        }
        MissionTemplate template = catalog.majorTemplates().stream().filter(t -> t.key().equals(key)).findFirst()
                .orElseThrow(() -> ApiException.badRequest("Diese Großlage gibt es nicht."));
        long allianceId = memberships.require(userId, Right.MAJOR).allianceId();
        Location location = template.site() != null ? locations.at(template.site(), template.locationTypes()).orElseThrow(() -> ApiException.conflict(
                "Für diese Großlage ließ sich gerade keine befahrbare Stelle finden. Versuche es noch einmal."))
                : locations.at(position).orElseThrow(() -> ApiException.badRequest(
                "Hier gibt es keine befahrbare Straße in der Nähe. Großlagen gehen nur innerhalb Deutschlands."));
        return tx.execute(status -> {
            memberships.lockAlliance(allianceId);
            if (memberships.holdWith(userId, Right.MAJOR).allianceId() != allianceId) {
                throw ApiException.conflict("Du hast den Verbund gewechselt.");
            }
            long minMembers = settings.getLong("alliance.majorMinMembers");
            if (memberships.memberIds(allianceId).size() < minMembers) {
                throw ApiException.conflict("Für eine Großlage braucht der Verbund mindestens " + minMembers
                        + " Mitglieder.");
            }
            if (missions.countOpenMajors(allianceId) >= settings.getLong("alliance.maxMajors")) {
                throw ApiException.conflict("Es läuft schon eine Großlage.");
            }
            if (alliances.majorAvailableAt(allianceId).isPresent()) {
                throw ApiException.conflict("Seit der letzten Großlage ist noch nicht genug Zeit vergangen.");
            }
            long id = service.createMajor(userId, allianceId, template, location.position(), location.address());
            events.publishEvent(new AllianceChanged(allianceId));
            return id;
        });
    }

    /** Beendet eine festgefahrene Großlage oder einen Einsatz eines Verbandsevents ohne Vergütung. */
    @Transactional
    public void abortMajor(long userId, long missionId) {
        boolean event = missions.find(missionId).filter(Mission::isAllianceEvent).isPresent();
        long allianceId = memberships.holdWith(userId, event ? Right.EVENTS : Right.MAJOR).allianceId();
        Mission mission = missions.lock(missionId)
                .filter(m -> m.major() && Long.valueOf(allianceId).equals(m.allianceId()))
                .orElseThrow(() -> ApiException.notFound("Einsatz nicht gefunden."));
        if (mission.state() != State.OPEN) {
            throw ApiException.conflict("Dieser Einsatz ist bereits beendet.");
        }
        service.abort(mission, Sql.now());
    }

    /**
     * Wer den Verbund verlässt, nimmt seine Einsätze und Fahrzeuge mit: Fremde Fahrzeuge rücken aus seinen Einsätzen
     * ein, seine eigenen aus denen des Verbunds. Mit dem Verbund enden auch seine Großlagen.
     * Vor allen anderen: Wer danach in die Kasse bucht, hält sie bis zum Ende der Transaktion gesperrt.
     */
    @EventListener
    @Order(0)
    void onRemoved(AllianceMembersRemoved e) {
        Instant now = Sql.now();
        if (e.dissolved()) {
            missions.detachClosed(e.allianceId());
        }
        List<Long> ids = missions.affectedByLeaving(e.allianceId(), e.userIds(), e.dissolved());
        // Erst alle sperren, aufsteigend wie bei der Alarmierung.
        List<Mission> locked = ids.stream().map(id -> missions.lock(id).orElseThrow())
                .filter(m -> m.state() == State.OPEN).toList();
        if (e.dissolved()) {
            buildings.requireNoArrivals(e.allianceId());
        }
        for (Mission mission : locked) {
            if (mission.major() && e.dissolved()) {
                service.abort(mission, now);
                continue;
            }
            if (!mission.major() && e.userIds().contains(mission.userId())) {
                withdraw(mission, now);
            } else {
                service.release(mission.id(), now, v -> e.userIds().contains(v.userId()));
            }
            service.evaluate(mission.id(), now);
        }
    }
}
