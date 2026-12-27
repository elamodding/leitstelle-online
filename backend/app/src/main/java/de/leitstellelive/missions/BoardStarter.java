package de.leitstellelive.missions;

import de.leitstellelive.core.GameEvents.SettingsChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

/** Einsätze, die beim Einschalten oder nach einem Update schon laufen, bekommen ihre Lagetafel sofort. */
@Component
@ConditionalOnWebApplication
class BoardStarter implements ApplicationRunner {

    private final JdbcClient db;
    private final MissionBoards boards;
    private final MissionRepository missions;
    private final GameSettings settings;
    private final TransactionTemplate tx;

    BoardStarter(JdbcClient db, MissionBoards boards, MissionRepository missions, GameSettings settings, TransactionTemplate tx) {
        this.db = db;
        this.boards = boards;
        this.missions = missions;
        this.settings = settings;
        this.tx = tx;
    }

    @Override
    public void run(ApplicationArguments args) {
        catchUp();
    }

    @TransactionalEventListener(fallbackExecution = true)
    void on(SettingsChanged event) {
        catchUp();
    }

    private void catchUp() {
        if (!settings.getBoolean("feature.missionBoards")) {
            return;
        }
        db.sql("SELECT m.id FROM missions m WHERE m.state = 'OPEN' AND (m.guard OR m.major) AND NOT EXISTS (SELECT 1 FROM mission_boards b WHERE b.mission_id = m.id) "
                        + "AND EXISTS (SELECT 1 FROM vehicles v WHERE v.current_mission_id = m.id) ORDER BY m.id").query(Long.class).list()
                .forEach(id -> tx.executeWithoutResult(status -> missions.lock(id).ifPresent(m -> boards.refresh(m, Sql.now()))));
    }
}
