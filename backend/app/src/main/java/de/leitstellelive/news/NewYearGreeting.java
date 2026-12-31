package de.leitstellelive.news;

import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.news.NewsService.Audience;
import de.leitstellelive.news.NewsService.Level;
import de.leitstellelive.news.PopupService.Popup;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Wünscht allen Spielern zum Jahreswechsel im Namen des Teams ein frohes neues Jahr. Das Pop-up entsteht eine Woche vorher,
 * damit das Team den Text noch ändern oder es löschen kann. Auf Discord meldet der Bot denselben Text.
 */
@Component
public class NewYearGreeting {

    static final String ON = "feature.newYear";
    /** Für dieses Jahr gab es das Pop-up schon. Gelöscht kommt es nicht wieder. */
    static final String LAST = "newYear.last";
    private static final ZoneId ZONE = ZoneId.of("Europe/Berlin");
    private static final int DAYS_BEFORE = 7;
    private static final int DAYS_SHOWN = 3;

    private final PopupService popups;
    private final GameSettings settings;
    private final JdbcClient db;
    private final TransactionTemplate tx;
    private final boolean scheduled;

    NewYearGreeting(PopupService popups, GameSettings settings, JdbcClient db, TransactionTemplate tx, @Value("${app.new-year:true}") boolean scheduled) {
        this.popups = popups;
        this.settings = settings;
        this.db = db;
        this.tx = tx;
        this.scheduled = scheduled;
    }

    @Scheduled(fixedDelay = 300_000, initialDelay = 20_000)
    void tick() {
        if (scheduled) {
            run(Instant.now());
        }
    }

    public void run(Instant now) {
        LocalDate today = now.atZone(ZONE).toLocalDate();
        int year = today.plusDays(DAYS_BEFORE).getYear();
        ZonedDateTime start = LocalDate.of(year, 1, 1).atStartOfDay(ZONE);
        // War der Server um Mitternacht aus, kommt der Gruß noch, solange er passt.
        ZonedDateTime end = start.plusDays(DAYS_SHOWN);
        if (now.isBefore(start.minusDays(DAYS_BEFORE).toInstant()) || !now.isBefore(end.toInstant())) {
            return;
        }
        tx.executeWithoutResult(s -> {
            if (!settings.getBoolean(ON)) {
                Optional<Long> planned = db.sql("SELECT id FROM popups WHERE new_year = :year AND start_at > :now").param("year", year).param("now", Sql.ts(now)).query(Long.class).optional();
                planned.ifPresent(id -> {
                    popups.delete(id);
                    settings.set(LAST, year - 1);
                });
            } else if (settings.getLong(LAST) < year && !exists(year)) {
                long id = popups.save(new Popup(0, "Frohes neues Jahr " + year + "!", text(start), Level.INFO, null, null, Audience.ALL, null, null, null, null,
                        start.toInstant(), end.toInstant(), 0, 0, null, 0, null), false);
                db.sql("UPDATE popups SET new_year = :year WHERE id = :id").param("year", year).param("id", id).update();
                settings.set(LAST, year);
            }
        });
    }

    /** Nach einem Zurücksetzen der Einstellungen ist nur der Merker weg. */
    private boolean exists(int year) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM popups WHERE new_year = :year)").param("year", year).query(Boolean.class).single();
    }

    private String text(ZonedDateTime start) {
        String gift = db.sql("SELECT end_at FROM special_rewards WHERE start_at = :start ORDER BY end_at LIMIT 1").param("start", Sql.ts(start.toInstant()))
                .query((rs, i) -> Sql.instant(rs, "end_at").atZone(ZONE)).optional()
                .map(end -> "\n\nIm Spiel liegt unter „Belohnungen“ bis zum " + end.format(DateTimeFormatter.ofPattern("d. MMMM, H:mm", Locale.GERMANY)) + " Uhr ein Geschenk für euch bereit.").orElse("");
        return "Das ganze Team von Leitstelle-Live wünscht euch ein frohes und gesundes neues Jahr. Danke, dass ihr dabei seid!" + gift
                + "\n\nUnd danke an alle, die in der Silvesternacht wirklich im Dienst sind: bei der Feuerwehr, im Rettungsdienst, bei der Polizei, beim THW und in den Leitstellen. Kommt gut ins neue Jahr!"
                + "\n\n**Euer Team**";
    }
}
