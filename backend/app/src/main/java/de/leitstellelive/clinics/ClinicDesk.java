package de.leitstellelive.clinics;

import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.alliances.Memberships.Membership;
import de.leitstellelive.alliances.Rank.Right;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.clinics.ClinicPlan.Step;
import de.leitstellelive.clinics.ClinicService.Need;
import de.leitstellelive.content.Catalog.Station;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Anmeldung einer Klinik: Der Rettungsdienst kündigt schwere Fälle an, und die Klinik kann sich eine Zeit lang abmelden. */
@Service
public class ClinicDesk {

    /** Die Klinik möchte bis dahin keine weiteren Notfälle. */
    public record Closure(Instant until, String reason) {
    }

    /** @param free bei der Ankunft ist voraussichtlich ein Platz frei */
    public record Room(String label, boolean free) {
    }

    /** Was bei der Anmeldung herauskam. @param room {@code null}, wenn kein besonderer Bereich nötig ist oder die Klinik ihn nicht hat */
    public record Announced(Room room, boolean forced) {
    }

    /** @param severity 1 = rot bis 3 = grün, {@code null} ohne Einstufung */
    public record Arriving(String condition, Integer severity) {
    }

    static final String FEATURE = "feature.preannounce";
    /** Diese Bereiche bereiten sich auf einen Patienten vor. */
    private static final Set<Station> PREPARED = Set.of(Station.SHOCK, Station.CATH, Station.STROKE);
    static final List<String> REASONS = List.of("Notaufnahme überlastet", "CT ausgefallen", "Keine Intensivplätze frei", "Störung der Technik", "Zu viele Notfälle zugleich");
    private static final Set<Integer> MINUTES = Set.of(30, 60, 120);

    private final JdbcClient db;
    private final GameSettings settings;
    private final BuildingService buildings;
    private final Memberships memberships;
    private final ClinicService clinics;
    private final ClinicCases cases;

    ClinicDesk(JdbcClient db, GameSettings settings, BuildingService buildings, Memberships memberships, ClinicService clinics, ClinicCases cases) {
        this.db = db;
        this.settings = settings;
        this.buildings = buildings;
        this.memberships = memberships;
        this.clinics = clinics;
        this.cases = cases;
    }

    boolean enabled() {
        return settings.getBoolean(FEATURE) && settings.getBoolean(ClinicService.FEATURE);
    }

    /** Die abgemeldeten unter diesen Kliniken. */
    public Map<Long, Closure> closures(Collection<Long> ids) {
        Map<Long, Closure> result = new HashMap<>();
        if (!ids.isEmpty() && enabled()) {
            db.sql("SELECT building_id, closed_until, closed_reason FROM clinics WHERE building_id IN (:ids) AND closed_until > now()").param("ids", ids)
                    .query((RowCallbackHandler) rs -> result.put(rs.getLong(1), new Closure(Sql.instant(rs, "closed_until"), rs.getString(3))));
        }
        return result;
    }

    /** Ist für alle, die einen besonderen Bereich brauchen, einer bereit? Leer, wenn es keinen solchen Patienten oder den Bereich dort nicht gibt. */
    public Optional<Room> room(Building clinic, List<Arriving> patients, Instant arrive) {
        List<Need> needs = patients.stream().flatMap(p -> needed(clinic, p).stream()).toList();
        if (needs.isEmpty()) {
            return Optional.empty();
        }
        int busy = clinics.ready(clinic, needs, arrive).indexOf(false);
        return Optional.of(new Room(needs.get(Math.max(0, busy)).station().label(), busy < 0));
    }

    private Optional<Need> needed(Building clinic, Arriving patient) {
        if (!enabled() || patient.condition == null || patient.severity == null || patient.severity == 3) {
            return Optional.empty();
        }
        return cases.steps(patient.condition, null, 60).stream().map(Step::station).filter(PREPARED::contains).findFirst()
                .filter(s -> clinics.equipment(clinic).stations().getOrDefault(s, 0) > 0).map(s -> new Need(patient.condition, s));
    }

    /** Meldet einen Patienten an, der gerade losfährt. Ab dann hält die Klinik ihm den Platz frei. Nur mit gesperrtem Gebäude. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Announced announce(Building clinic, long personId, Arriving patient, Instant arrive) {
        Need need = needed(clinic, patient).orElse(null);
        boolean forced = closures(List.of(clinic.id())).containsKey(clinic.id());
        boolean ready = need != null && !forced && clinics.ready(clinic, List.of(need), arrive).get(0);
        db.sql("UPDATE mission_persons SET announced_station = :station, announced_for = :arrive, forced = :forced, escort_id = NULL WHERE id = :id")
                .param("station", ready ? need.station().name() : null, Types.VARCHAR).param("arrive", Sql.ts(arrive)).param("forced", forced).param("id", personId).update();
        if (ready) {
            clinics.replan(clinic, Sql.now());
        }
        return new Announced(need == null ? null : new Room(need.station().label(), ready), forced);
    }

    /** Dieses Fahrzeug begleitet die Patienten und bleibt so lange in der Klinik wie sie. */
    public void escorted(List<Long> persons, long vehicleId) {
        db.sql("UPDATE mission_persons SET escort_id = :vehicle WHERE id IN (:ids)").param("vehicle", vehicleId).param("ids", persons).update();
    }

    /** Dauer der Übergabe in Prozent: kürzer, wenn alles bereitsteht, länger in einer abgemeldeten Klinik. */
    public long handoverPercent(List<Long> persons) {
        return percent("id IN (:value)", persons);
    }

    public long escortPercent(long vehicleId) {
        return percent("escort_id = :value AND state IN ('TRANSPORT', 'HANDOVER')", vehicleId);
    }

    /** @param where nie eine Eingabe */
    private long percent(String where, Object value) {
        record Row(Long building, boolean ready, boolean forced, Arriving patient) {
        }
        List<Row> rows = db.sql("SELECT building_id, announced_station IS NOT NULL AS ready, forced, condition_key, severity FROM mission_persons WHERE " + where).param("value", value)
                .query((rs, i) -> new Row(Sql.nullableLong(rs, "building_id"), rs.getBoolean("ready"), rs.getBoolean("forced"),
                        new Arriving(rs.getString("condition_key"), rs.getObject("severity", Integer.class)))).list();
        if (rows.stream().anyMatch(Row::forced)) {
            return settings.getLong("announce.forcedPercent");
        }
        if (rows.stream().noneMatch(Row::ready)) {
            return 100;
        }
        // Wer keinen besonderen Bereich braucht, hält die anderen nicht auf.
        Building clinic = buildings.find(rows.get(0).building).orElse(null);
        return clinic != null && rows.stream().allMatch(r -> r.ready || needed(clinic, r.patient).isEmpty()) ? settings.getLong("announce.handoverPercent") : 100;
    }

    /** Aufschlag in Prozent für einen Patienten, für den alles bereitstand. */
    public int bonus(long personId) {
        return db.sql("SELECT announced_station IS NOT NULL FROM mission_persons WHERE id = :id").param("id", personId).query(Boolean.class).optional().orElse(false)
                ? (int) settings.getLong("announce.bonusPercent") : 0;
    }

    /** Diese Kliniken darf der Spieler ab- und anmelden. Beim Verbund dürfen es alle, die dort bauen dürfen. */
    Set<Long> closable(long userId, List<Building> found) {
        if (!enabled()) {
            return Set.of();
        }
        Long alliance = memberships.of(userId).filter(m -> m.rank().has(Right.FINANCE)).map(Membership::allianceId).orElse(null);
        return found.stream().filter(b -> b.allianceId() == null ? b.userId() == userId : b.allianceId().equals(alliance)).map(Building::id).collect(Collectors.toSet());
    }

    /** @param minutes {@code null} meldet die Klinik wieder an */
    @Transactional
    public void close(long userId, long buildingId, Integer minutes) {
        if (!enabled()) {
            throw ApiException.conflict("Abmelden lassen sich Kliniken zurzeit nicht.");
        }
        if (minutes != null && !MINUTES.contains(minutes)) {
            throw ApiException.badRequest("Abmelden geht für 30, 60 oder 120 Minuten.");
        }
        if (buildings.usableBy(userId).stream().noneMatch(b -> b.id() == buildingId && b.beds() > 0)) {
            throw ApiException.notFound("Diese Klinik gibt es nicht.");
        }
        Building clinic = buildings.lock(buildingId).orElseThrow(() -> ApiException.notFound("Diese Klinik gibt es nicht."));
        if (closable(userId, List.of(clinic)).isEmpty()) {
            throw ApiException.forbidden("Dafür fehlt dir im Verbund das Recht.");
        }
        close(clinic, minutes == null ? null : new Closure(Sql.now().plus(Duration.ofMinutes(minutes)), "Von Hand abgemeldet"));
    }

    /** Nur mit gesperrtem Gebäude. */
    void close(Building clinic, Closure closure) {
        db.sql("INSERT INTO clinics (building_id, closed_until, closed_reason) VALUES (:id, :until, :reason) "
                        + "ON CONFLICT (building_id) DO UPDATE SET closed_until = excluded.closed_until, closed_reason = excluded.closed_reason")
                .param("id", clinic.id()).param("until", closure == null ? null : Sql.ts(closure.until), Types.TIMESTAMP_WITH_TIMEZONE)
                .param("reason", closure == null ? null : closure.reason, Types.VARCHAR).update();
        clinics.changed(clinic, false);
    }
}
