package de.leitstellelive.missions;

import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.missions.MissionRepository.State;
import de.leitstellelive.vehicles.VehicleRepository;
import java.time.Instant;
import java.util.concurrent.ThreadLocalRandom;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Eine Weile nach einem größeren Brand ohne Brandwache steht eine Nachschau an. Kümmert sich niemand darum, erledigt sie sich. */
@Component
class FireChecks implements JobHandler {

    private final FireWatch watch;
    private final MissionService service;
    private final MissionRepository missions;
    private final MissionGenerator generator;
    private final VehicleRepository vehicles;
    private final Catalog catalog;
    private final GameSettings settings;
    private final JobService jobs;
    private final TransactionTemplate tx;

    FireChecks(FireWatch watch, MissionService service, MissionRepository missions, MissionGenerator generator, VehicleRepository vehicles,
               Catalog catalog, GameSettings settings, JobService jobs, TransactionTemplate tx) {
        this.watch = watch;
        this.service = service;
        this.missions = missions;
        this.generator = generator;
        this.vehicles = vehicles;
        this.catalog = catalog;
        this.settings = settings;
        this.jobs = jobs;
        this.tx = tx;
    }

    @Override
    public String type() {
        return FireWatch.CHECK_JOB;
    }

    @Override
    public Instant run(long missionId) {
        Mission fire = missions.find(missionId).orElse(null);
        // Wer nicht spielt, verpasst nichts.
        if (fire == null || !settings.getBoolean(FireWatch.FEATURE) || !generator.isPlaying(fire.userId())) {
            return null;
        }
        tx.executeWithoutResult(status -> {
            long check = service.create(fire.userId(), watch.check(), fire.position(), fire.address());
            missions.followStation(check, missionId);
            missions.setFlares(check, ThreadLocalRandom.current().nextDouble(100) < settings.getDouble("watch.flarePercent"));
            missions.addReport(check, null, "Nachschau nach dem Einsatz „" + fire.keyword() + "“.", Sql.now());
            jobs.replaceUnique(FireWatch.FLARE_JOB, check, Sql.now().plusSeconds(60 * settings.getLong("watch.patienceMinutes")));
        });
        return null;
    }

    /** Die Nachschau hat Glut gefunden, oder es ist zu lange niemand hingefahren. */
    @Component
    static class Flare implements JobHandler {

        private final FireChecks checks;
        private final MissionDevelopment development;

        Flare(FireChecks checks, MissionDevelopment development) {
            this.checks = checks;
            this.development = development;
        }

        @Override
        public String type() {
            return FireWatch.FLARE_JOB;
        }

        @Override
        public Instant run(long missionId) {
            Mission mission = checks.missions.find(missionId).filter(m -> m.state() == State.OPEN).orElse(null);
            if (mission == null) {
                return null;
            }
            if (mission.flares()) {
                development.flareUp(missionId, checks.watch.flare(checks.pumpers(mission.userId())));
                return null;
            }
            checks.service.dropIdle(missionId);
            return null;
        }
    }

    /** Wer nur ein Löschfahrzeug hat, schafft auch das damit. */
    private int pumpers(long userId) {
        return (int) Math.max(1, Math.min(2, vehicles.ofUser(userId).stream().filter(v -> catalog.typeOf(v).hasRole("LF")).count()));
    }
}
