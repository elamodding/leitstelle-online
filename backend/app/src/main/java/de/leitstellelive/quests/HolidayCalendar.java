package de.leitstellelive.quests;

import com.fasterxml.jackson.core.type.TypeReference;
import de.leitstellelive.core.GameEvents.WorldChanged;
import de.leitstellelive.core.Json;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Welcher Feiertag wann gilt. Alles beginnt und endet von selbst um Mitternacht. */
@Service
public class HolidayCalendar {

    /** Ein Abschnitt, in dem dieser Feiertag die Gestaltung bestimmt. */
    public record Phase(Holiday key, Instant startsAt, Instant endsAt, boolean decoration, boolean falling, int catchSeconds, int missions) {
    }

    /** Einsätze, die es nur jetzt gibt: {@code percent} aller neuen kommen aus Vorlagen dieser Saison. */
    public record Missions(String season, int percent) {
    }

    record Current(Holiday holiday, HolidayPlan plan, Holiday.Run run) {

        /** Endet mit dem letzten Tag, an dem kein Feiertag mit Vorrang ihn verdeckt. */
        Current visible(Map<Holiday, HolidayPlan> plans, LocalDate today) {
            LocalDate last = run.end();
            while (last.isAfter(today) && current(plans, last).filter(c -> c.holiday == holiday).isEmpty()) {
                last = last.minusDays(1);
            }
            return new Current(holiday, plan, new Holiday.Run(run.start(), last));
        }
    }

    static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    /** So lange kann eine Seite offen bleiben, ohne neu zu laden, und wechselt trotzdem pünktlich. */
    private static final int DAYS_AHEAD = 21;
    private static final TypeReference<HolidayPlan> PLAN = new TypeReference<>() {
    };

    private final JdbcClient db;
    private final Json json;
    private final ApplicationEventPublisher events;

    HolidayCalendar(JdbcClient db, Json json, ApplicationEventPublisher events) {
        this.db = db;
        this.json = json;
        this.events = events;
    }

    /** In der Reihenfolge ihres Vorrangs. */
    public Map<Holiday, HolidayPlan> plans() {
        Map<String, HolidayPlan> own = new HashMap<>();
        db.sql("SELECT holiday, plan_json FROM holiday_plans").query(rs -> {
            own.put(rs.getString(1), json.read(rs.getString(2), PLAN));
        });
        Map<Holiday, HolidayPlan> result = new EnumMap<>(Holiday.class);
        Holiday.all().forEach(h -> result.put(h, own.getOrDefault(h.name(), h.standard())));
        return result;
    }

    static Optional<Current> current(Map<Holiday, HolidayPlan> plans, LocalDate day) {
        return plans.entrySet().stream().filter(e -> e.getValue().enabled())
                .map(e -> new Current(e.getKey(), e.getValue(), e.getKey().at(day, e.getValue()))).filter(c -> c.run != null).findFirst();
    }

    /** Leer, wenn gerade kein Feiertag ist oder er keine eigenen Einsätze haben soll. */
    public Optional<Missions> missions() {
        return current(plans(), LocalDate.now(ZONE)).filter(c -> c.plan.missionPercent() > 0)
                .map(c -> new Missions(c.holiday.label(), c.plan.missionPercent()));
    }

    /** Laufende und in den nächsten Wochen beginnende Abschnitte. */
    public List<Phase> phases() {
        return phases(plans(), LocalDate.now(ZONE));
    }

    static List<Phase> phases(Map<Holiday, HolidayPlan> plans, LocalDate today) {
        List<Phase> result = new ArrayList<>();
        for (int i = 0; i < DAYS_AHEAD; i++) {
            LocalDate day = today.plusDays(i);
            Current current = current(plans, day).orElse(null);
            if (current == null) {
                continue;
            }
            Phase last = result.isEmpty() ? null : result.get(result.size() - 1);
            Instant start = day.atStartOfDay(ZONE).toInstant();
            boolean same = last != null && last.key == current.holiday && last.endsAt.equals(start);
            Phase phase = new Phase(current.holiday, same ? last.startsAt : start, day.plusDays(1).atStartOfDay(ZONE).toInstant(),
                    current.plan.decoration(), current.plan.falling(), current.plan.catchSeconds(), current.plan.quests().hashCode());
            if (same) {
                result.set(result.size() - 1, phase);
            } else {
                result.add(phase);
            }
        }
        return result;
    }

    /** Laufender oder nächster Durchlauf, für die Übersicht des Teams. */
    public Holiday.Run next(Holiday holiday, HolidayPlan plan) {
        LocalDate today = LocalDate.now(ZONE);
        return IntStream.rangeClosed(today.getYear() - 1, today.getYear() + 2).mapToObj(y -> holiday.in(y, plan))
                .filter(r -> !r.end().isBefore(today)).findFirst().orElseThrow();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void save(Holiday holiday, HolidayPlan plan) {
        db.sql("INSERT INTO holiday_plans (holiday, plan_json) VALUES (:holiday, :plan::jsonb) "
                        + "ON CONFLICT (holiday) DO UPDATE SET plan_json = excluded.plan_json")
                .param("holiday", holiday.name()).param("plan", json.write(plan)).update();
        events.publishEvent(new WorldChanged());
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void restore(Holiday holiday) {
        db.sql("DELETE FROM holiday_plans WHERE holiday = :holiday").param("holiday", holiday.name()).update();
        events.publishEvent(new WorldChanged());
    }
}
