package de.leitstellelive.admin;

import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.admin.QuestAdminController.BonusRequest;
import de.leitstellelive.admin.QuestAdminController.QuestRequest;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.quests.Holiday;
import de.leitstellelive.quests.HolidayCalendar;
import de.leitstellelive.quests.HolidayPlan;
import de.leitstellelive.quests.QuestPlan.Metric;
import de.leitstellelive.quests.QuestPlan.Track;
import de.leitstellelive.quests.QuestService;
import de.leitstellelive.quests.QuestService.Stats;
import de.leitstellelive.users.SessionUser;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Feiertage und Jahreszeiten: Zeitraum, Gestaltung, Figuren und Missionen. */
@RestController
@RequestMapping("/api/v1/admin/holidays")
@Requires(Permission.BOOSTERS)
public class HolidayAdminController {

    private static final int MAX_DAYS = 150;

    /** Einsatzvorlage, die an dem Feiertag entstehen kann. */
    record Mission(String key, String keyword, String org) {
    }

    /** @param start laufender oder nächster Durchlauf, {@code changed} weicht vom Auslieferungszustand ab */
    record Row(Holiday key, String name, boolean movable, HolidayPlan plan, boolean changed, LocalDate start, LocalDate end, Stats stats,
               List<Mission> missions) {
    }

    /** @param active bestimmt gerade die Gestaltung, sonst {@code null} */
    record Overview(boolean questsEnabled, Holiday active, List<Row> holidays) {
    }

    record PlanRequest(boolean enabled, int from, int to, boolean decoration, boolean falling,
                       @Min(value = 0, message = "Figuren kommen alle 10 bis 3600 Sekunden, 0 schaltet sie ab.")
                       @Max(value = 3600, message = "Figuren kommen alle 10 bis 3600 Sekunden, 0 schaltet sie ab.") int catchSeconds,
                       @NotNull(message = "Der Anteil der Feiertagseinsätze fehlt.")
                       @Min(value = 0, message = "Der Anteil liegt zwischen 0 und 100 Prozent.")
                       @Max(value = 100, message = "Der Anteil liegt zwischen 0 und 100 Prozent.") Integer missionPercent,
                       @NotNull(message = "Die Missionen fehlen.") @Valid HolidayTrack quests) {
    }

    /** Wie {@link QuestAdminController.TrackRequest}, aber auch ohne Missionen. */
    record HolidayTrack(@Min(value = 1, message = "Jeder Spieler bekommt 1 bis 20 Missionen.")
                        @Max(value = 20, message = "Jeder Spieler bekommt 1 bis 20 Missionen.") int count,
                        @NotNull(message = "Der Bonus fehlt.") @Valid BonusRequest bonus,
                        @NotNull(message = "Die Missionen fehlen.") @Size(max = 50, message = "Höchstens 50 Missionen sind möglich.")
                        List<@NotNull(message = "Ungültige Mission.") @Valid QuestRequest> quests) {
    }

    private final HolidayCalendar calendar;
    private final QuestService quests;
    private final AuditService audit;
    private final Catalog catalog;

    HolidayAdminController(HolidayCalendar calendar, QuestService quests, AuditService audit, Catalog catalog) {
        this.catalog = catalog;
        this.calendar = calendar;
        this.quests = quests;
        this.audit = audit;
    }

    @GetMapping
    Overview overview() {
        LocalDate today = LocalDate.now(ZoneId.of("Europe/Berlin"));
        var plans = calendar.plans();
        Holiday active = calendar.phases().stream().filter(p -> !p.startsAt().isAfter(Instant.now())).map(HolidayCalendar.Phase::key)
                .findFirst().orElse(null);
        return new Overview(quests.enabled(), active, plans.entrySet().stream().map(e -> {
            Holiday holiday = e.getKey();
            Holiday.Run run = calendar.next(holiday, e.getValue());
            return new Row(holiday, holiday.label(), holiday.isMovable(), e.getValue(), !e.getValue().equals(holiday.standard()), run.start(), run.end(),
                    run.start().isAfter(today) ? null : quests.stats(holiday, run.start()),
                    catalog.seasonalTemplates(holiday.label()).stream().map(t -> new Mission(t.key(), t.keyword(), t.org())).toList());
        }).toList());
    }

    /** Gestaltung und Zeitraum gelten sofort. Missionen, die ein Spieler schon hat, bleiben bis zum nächsten Mal. */
    @PutMapping("/{holiday}")
    @Requires(Permission.BOOSTERS_EDIT)
    @Transactional
    public Overview save(@AuthenticationPrincipal SessionUser admin, @PathVariable Holiday holiday, @Valid @RequestBody PlanRequest body) {
        if (body.catchSeconds > 0 && body.catchSeconds < 10) {
            throw ApiException.badRequest("Figuren kommen alle 10 bis 3600 Sekunden, 0 schaltet sie ab.");
        }
        long days = days(holiday, body.from, body.to);
        for (QuestRequest quest : body.quests.quests) {
            if (quest.metric() == Metric.DAILIES || quest.metric() == Metric.WEEKLIES) {
                throw ApiException.badRequest("Dieses Ziel passt nicht zu einem Feiertag.");
            }
            if (quest.metric() == Metric.DAYS && quest.target() > days) {
                throw ApiException.badRequest("So viele Tage hat dieser Zeitraum nicht. Möglich sind höchstens " + days + ".");
            }
        }
        HolidayPlan before = calendar.plans().get(holiday);
        HolidayTrack track = body.quests;
        HolidayPlan after = new HolidayPlan(body.enabled, body.from, body.to, body.decoration, body.falling, body.catchSeconds,
                body.missionPercent, new Track(track.count, track.bonus.bonus(), track.quests.stream().map(QuestRequest::quest).toList()));
        calendar.save(holiday, after);
        audit.log(admin, "Feiertag geändert", target(holiday), null, before, after);
        return overview();
    }

    @DeleteMapping("/{holiday}")
    @Requires(Permission.BOOSTERS_EDIT)
    @Transactional
    public Overview restore(@AuthenticationPrincipal SessionUser admin, @PathVariable Holiday holiday) {
        HolidayPlan before = calendar.plans().get(holiday);
        calendar.restore(holiday);
        audit.log(admin, "Feiertag zurückgesetzt", target(holiday), null, before, holiday.standard());
        return overview();
    }

    private static Target target(Holiday holiday) {
        return new Target("holiday", null, holiday.label());
    }

    /** Länge des Zeitraums in Tagen. */
    private static long days(Holiday holiday, int from, int to) {
        long days;
        if (holiday.isMovable()) {
            if (from < -80 || to > 80) {
                throw ApiException.badRequest("Möglich sind bis zu 80 Tage vor und nach Ostern.");
            }
            days = to - from + 1L;
        } else {
            LocalDate start = date(from);
            LocalDate end = date(to);
            days = ChronoUnit.DAYS.between(start, to < from ? end.plusYears(1) : end) + 1;
        }
        if (days < 1 || days > MAX_DAYS) {
            throw ApiException.badRequest("Der letzte Tag muss nach dem ersten liegen, höchstens " + MAX_DAYS + " Tage später.");
        }
        return days;
    }

    private static LocalDate date(int day) {
        try {
            return MonthDay.of(day / 100, day % 100).atYear(2027);
        } catch (DateTimeException e) {
            throw ApiException.badRequest("Diesen Tag gibt es nicht.");
        }
    }
}
