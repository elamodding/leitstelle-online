package de.leitstellelive.clinics;

import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.alliances.Rank.Right;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.clinics.ClinicPlan.Step;
import de.leitstellelive.clinics.ClinicService.Case;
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

    /** Ist für diesen Patienten bei der Ankunft alles bereit? Leer, wenn er keinen besonderen Bereich braucht oder es ihn dort nicht gibt. */
    public Optional<Room> room(Building clinic, String condition, Integer severity, Instant arrive) {
        return needed(clinic, condition, severity).map(s -> new Room(s.label(), free(clinic, s, arrive)));
    }

    private Optional<Station> needed(Building clinic, String condition, Integer severity) {
        if (!enabled() || condition == null || severity == null || severity == 3) {
            return Optional.empty();
        }
        return cases.steps(condition, null, 60).stream().map(Step::station).filter(PREPARED::contains).findFirst()
                .filter(s -> clinics.equipment(clinic).stations().getOrDefault(s, 0) > 0);
    }

    private boolean free(Building clinic, Station station, Instant arrive) {
        List<Case> present = db.sql("SELECT * FROM clinic_cases WHERE building_id = :id AND state = 'STAY'").param("id", clinic.id()).query(clinics::map).list();
        long busy = present.stream().flatMap(c -> c.steps().stream()).filter(s -> s.room() == station && s.begun(arrive) && s.end().isAfter(arrive)).count();
        long coming = db.sql("SELECT count(*) FROM mission_persons WHERE building_id = :id AND announced_station = :station AND state IN ('TRANSPORT', 'HANDOVER')")
                .param("id", clinic.id()).param("station", station.name()).query(Long.class).single();
        return busy + coming < clinics.equipment(clinic).stations().getOrDefault(station, 0);
    }

    /** Meldet einen Patienten an, der gerade losfährt. Nur mit gesperrtem Gebäude. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Announced announce(Building clinic, long personId, String condition, Integer severity, Instant arrive) {
        Station station = needed(clinic, condition, severity).orElse(null);
        boolean forced = closures(List.of(clinic.id())).containsKey(clinic.id());
        boolean ready = station != null && !forced && free(clinic, station, arrive);
        db.sql("UPDATE mission_persons SET announced_station = :station, forced = :forced WHERE id = :id").param("station", ready ? station.name() : null, Types.VARCHAR)
                .param("forced", forced).param("id", personId).update();
        return new Announced(station == null ? null : new Room(station.label(), ready), forced);
    }

    /** Dauer der Übergabe in Prozent: kürzer, wenn alles bereitsteht, länger in einer abgemeldeten Klinik. */
    public long handoverPercent(List<Long> persons) {
        record Row(boolean ready, boolean forced) {
        }
        List<Row> rows = db.sql("SELECT announced_station IS NOT NULL, forced FROM mission_persons WHERE id IN (:ids)").param("ids", persons)
                .query((rs, i) -> new Row(rs.getBoolean(1), rs.getBoolean(2))).list();
        return rows.stream().anyMatch(Row::forced) ? settings.getLong("announce.forcedPercent") : rows.stream().allMatch(Row::ready) ? settings.getLong("announce.handoverPercent") : 100;
    }

    /** Aufschlag in Prozent für einen Patienten, für den alles bereitstand. */
    public int bonus(long personId) {
        return db.sql("SELECT announced_station IS NOT NULL FROM mission_persons WHERE id = :id").param("id", personId).query(Boolean.class).optional().orElse(false)
                ? (int) settings.getLong("announce.bonusPercent") : 0;
    }

    /** Darf der Spieler diese Klinik ab- und anmelden? Beim Verbund alle, die dort bauen dürfen. */
    boolean mayClose(long userId, Building clinic) {
        return clinic.allianceId() == null ? clinic.userId() == userId
                : memberships.of(userId).filter(m -> m.allianceId() == clinic.allianceId() && m.rank().has(Right.FINANCE)).isPresent();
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
        if (!mayClose(userId, clinic)) {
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
