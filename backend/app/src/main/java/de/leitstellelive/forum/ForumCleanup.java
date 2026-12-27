package de.leitstellelive.forum;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Gelöschtes verschwindet nach 30 Tagen endgültig. So lange kann das Team bei Beschwerden noch nachsehen. */
@Component
@ConditionalOnWebApplication
class ForumCleanup {

    private final JdbcClient db;

    ForumCleanup(JdbcClient db) {
        this.db = db;
    }

    @Scheduled(cron = "0 41 4 * * *", zone = "Europe/Berlin")
    void clean() {
        db.sql("DELETE FROM forum_topics WHERE deleted_at < now() - interval '30 days'").update();
        db.sql("DELETE FROM forum_posts WHERE deleted_at < now() - interval '30 days' AND NOT opening").update();
        db.sql("UPDATE forum_posts SET text = '' WHERE deleted_at < now() - interval '30 days' AND opening AND text <> ''").update();
    }
}
