package de.leitstellelive.staff;

import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.buildings.DutyService;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.GameEvents.BuildingBuilt;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import java.time.Duration;
import java.time.Instant;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Stündliche Gehälter der Berufsfeuerwehren. Betroffen sind nur Gebäudetypen, bei denen der Spieler zwischen
 * Freiwilliger und Berufsfeuerwehr wählt. Wer nicht spielt, zahlt nichts, und das Konto wird nie negativ.
 */
@Service
@Order(2)
public class SalaryService implements JobHandler, ApplicationRunner {

    static final String SALARY_JOB = "staff.salary";
    private static final Duration PERIOD = Duration.ofHours(1);

    private final JdbcClient db;
    private final BuildingService buildings;
    private final Catalog catalog;
    private final EconomyService economy;
    private final GameSettings settings;
    private final JobService jobs;
    private final DutyService duties;
    private final TransactionTemplate tx;

    SalaryService(JdbcClient db, BuildingService buildings, Catalog catalog, EconomyService economy,
                  GameSettings settings, JobService jobs, DutyService duties,
                  TransactionTemplate tx) {
        this.db = db;
        this.buildings = buildings;
        this.catalog = catalog;
        this.economy = economy;
        this.settings = settings;
        this.jobs = jobs;
        this.duties = duties;
        this.tx = tx;
    }

    /** Plant die Zahlung für Wachen aus Versionen ohne Gehälter. */
    @Override
    public void run(ApplicationArguments args) {
        db.sql("SELECT DISTINCT b.user_id FROM buildings b JOIN building_types t ON t.id = b.type_id "
                        + "WHERE b.user_id IS NOT NULL AND NOT b.volunteer "
                        + "AND (t.properties_json->>'volunteerOption')::boolean "
                        + "AND NOT coalesce((t.properties_json->>'freeStaff')::boolean, false)")
                .query(Long.class).list().forEach(this::plan);
    }

    @EventListener
    void onBuilt(BuildingBuilt event) {
        buildings.find(event.buildingId()).filter(this::paid).ifPresent(b -> plan(b.userId()));
    }

    @Transactional
    public Building setVolunteer(long userId, long buildingId, boolean volunteer) {
        Building building = buildings.setVolunteer(userId, buildingId, volunteer);
        if (volunteer) {
            duties.plan(buildingId);
        } else {
            plan(userId);
        }
        return building;
    }

    private void plan(long userId) {
        jobs.scheduleUnique(SALARY_JOB, userId, Sql.now().plus(PERIOD));
    }

    private boolean paid(Building building) {
        var capacity = catalog.buildingType(building.typeId()).capacity();
        return building.allianceId() == null && !building.volunteer() && capacity.volunteerOption() && !capacity.freeStaff();
    }

    @Override
    public String type() {
        return SALARY_JOB;
    }

    @Override
    public Instant run(long userId) {
        return tx.execute(status -> {
            var stations = buildings.ofUser(userId).stream().filter(this::paid).toList();
            if (stations.isEmpty()) {
                return null;
            }
            Instant now = Sql.now();
            int people = stations.stream().mapToInt(Building::personnel).sum();
            // Ohne Fahrzeug verdient niemand etwas und braucht sein Geld noch für das erste.
            long credits = db.sql("SELECT credits FROM users WHERE id = :id AND last_seen >= :since "
                            // Nach einem Absturz läuft der Job noch einmal, die Stunde ist dann schon bezahlt.
                            + "AND NOT EXISTS (SELECT 1 FROM transactions t WHERE t.user_id = users.id "
                            + "AND t.ref_type = 'salary' AND t.created_at > :paid) "
                            + "AND EXISTS (SELECT 1 FROM vehicles v WHERE v.user_id = users.id) FOR UPDATE OF users")
                    .param("id", userId).param("since", Sql.ts(now.minus(PERIOD)))
                    .param("paid", Sql.ts(now.minus(PERIOD.dividedBy(2)))).query(Long.class).optional()
                    .orElse(0L);
            long amount = Math.min(credits, people * settings.getLong("staff.salaryPerHour"));
            if (amount > 0) {
                economy.book(userId, -amount, "Gehälter Hauptamtliche, Personen: " + people, "salary", userId);
            }
            return now.plus(PERIOD);
        });
    }
}
