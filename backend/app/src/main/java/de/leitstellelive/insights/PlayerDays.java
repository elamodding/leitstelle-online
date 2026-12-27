package de.leitstellelive.insights;

import de.leitstellelive.realtime.Presence;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Merkt sich je Spieler und Tag, wie viele Minuten er verbunden war. Daraus entstehen aktive Spieler, Spielzeit und Rückkehr. */
@Component
@ConditionalOnWebApplication
class PlayerDays {

    static final int STEP = 5;
    private static final int KEEP_DAYS = 800;

    private final JdbcClient db;
    private final Presence presence;

    PlayerDays(JdbcClient db, Presence presence) {
        this.db = db;
        this.presence = presence;
    }

    @Scheduled(cron = "10 */" + STEP + " * * * *")
    void count() {
        count(presence.online());
    }

    void count(Set<Long> online) {
        if (!online.isEmpty()) {
            db.sql("INSERT INTO player_days (user_id, day, minutes) SELECT id, (now() AT TIME ZONE 'Europe/Berlin')::date, " + STEP + " FROM users WHERE id IN (:ids) "
                    + "ON CONFLICT (user_id, day) DO UPDATE SET minutes = player_days.minutes + " + STEP).param("ids", online).update();
        }
    }

    @Scheduled(cron = "0 40 4 * * *")
    void clean() {
        db.sql("DELETE FROM player_days WHERE day < now() - make_interval(days => " + KEEP_DAYS + ")").update();
    }
}
