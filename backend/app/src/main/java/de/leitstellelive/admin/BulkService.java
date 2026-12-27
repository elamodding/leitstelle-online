package de.leitstellelive.admin;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
import de.leitstellelive.missions.MissionControl;
import de.leitstellelive.staff.PersonnelService;
import de.leitstellelive.users.InboxService;
import de.leitstellelive.ranks.RankService;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Aktionen für viele Spieler oder Einsätze auf einmal. Ein Job bearbeitet sie der Reihe nach, je Spieler oder Einsatz in einer eigenen
 * Transaktion samt Fortschritt. Nach einem Neustart geht es beim nächsten weiter, niemand wird doppelt bedacht.
 */
@Service
public class BulkService implements JobHandler {

    public enum Action { CREDITS, TRAINING, MESSAGE, MISSIONS }

    /**
     * @param allianceId nur dessen Mitglieder, bei Einsätzen auch die Großlagen des Verbunds, {@code null} = alle
     * @param rankFrom   nur Spieler ab diesem Rang, {@code null} = ohne Grenze
     * @param rankTo     nur Spieler bis zu diesem Rang, {@code null} = ohne Grenze
     * @param userIds    nur diese Spieler, {@code null} = alle
     * @param text       Begründung oder Text der Nachricht
     * @param reward     beendete Einsätze werden voll vergütet, {@code null} bei anderen Aktionen
     * @param handled    mit {@code reward}: nur Einsätze in Bearbeitung werden vergütet, alle anderen enden ohne
     */
    public record Request(Action action, Long allianceId, long amount, String training, String title, String text,
                          Long rankFrom, Long rankTo, List<Long> userIds, Boolean reward, Boolean handled) {
        public Request(Action action, Long allianceId, long amount, String training, String title, String text,
                       Long rankFrom, Long rankTo, List<Long> userIds, Boolean reward) {
            this(action, allianceId, amount, training, title, text, rankFrom, rankTo, userIds, reward, null);
        }
    }

    public record Overview(long id, String createdBy, Request request, int done, int skipped, int total,
                           Instant createdAt, Instant finishedAt) {
    }

    private record Progress(Request request, long last) {
    }

    private static final Logger log = LoggerFactory.getLogger(BulkService.class);
    private static final String JOB = "admin.bulk";
    /** So viele Spieler je Joblauf, deutlich innerhalb der Reservierungszeit eines Jobs. */
    private static final int STEP = 100;
    private static final String AUDIENCE = " FROM users u WHERE u.session_owner_id IS NULL AND (CAST(:alliance AS bigint) IS NULL OR EXISTS (SELECT 1 "
            + "FROM alliance_members m WHERE m.user_id = u.id AND m.alliance_id = :alliance)) "
            + "AND " + RankService.between("CAST(:rankFrom AS bigint)", "CAST(:rankTo AS bigint)") + " "
            + "AND (CAST(:users AS text) IS NULL OR u.id = ANY(CAST(string_to_array(:users, ',') AS bigint[])))";

    /** Bei Großlagen ist {@code user_id} nur, wer sie gestartet hat. Sie zählen deshalb allein zu ihrem Verbund, globale zu keinem. */
    private static final String OPEN_MISSIONS = " FROM missions m WHERE m.state = 'OPEN' AND NOT EXISTS (SELECT 1 FROM users s WHERE s.id = m.user_id AND s.session_owner_id IS NOT NULL) AND (CAST(:alliance AS bigint) IS NULL "
            + "OR m.alliance_id = :alliance OR NOT m.major AND EXISTS (SELECT 1 FROM alliance_members a WHERE a.user_id = m.user_id "
            + "AND a.alliance_id = :alliance))";

    private final JdbcClient db;
    private final Json json;
    private final PlayerService players;
    private final PersonnelService personnel;
    private final InboxService inbox;
    private final MissionControl missions;
    private final JobService jobs;
    private final TransactionTemplate tx;

    BulkService(JdbcClient db, Json json, PlayerService players, PersonnelService personnel, InboxService inbox,
                MissionControl missions, JobService jobs, TransactionTemplate tx) {
        this.db = db;
        this.json = json;
        this.players = players;
        this.personnel = personnel;
        this.inbox = inbox;
        this.missions = missions;
        this.jobs = jobs;
        this.tx = tx;
    }

    public int count(Request r) {
        if (r.action == Action.MISSIONS) {
            return db.sql("SELECT count(*)" + OPEN_MISSIONS).param("alliance", r.allianceId, Types.BIGINT).query(Integer.class).single();
        }
        return audience(db.sql("SELECT count(*)" + AUDIENCE), r).query(Integer.class).single();
    }

    private static JdbcClient.StatementSpec audience(JdbcClient.StatementSpec statement, Request r) {
        return statement.param("alliance", r.allianceId, Types.BIGINT)
                .param("rankFrom", r.rankFrom, Types.BIGINT).param("rankTo", r.rankTo, Types.BIGINT)
                .param("users", r.userIds == null ? null : r.userIds.stream().map(String::valueOf)
                        .collect(Collectors.joining(",")), Types.VARCHAR);
    }

    /** @param adminId {@code null}, wenn der Server sie selbst startet */
    @Transactional
    public long create(Long adminId, Request request) {
        int total = count(request);
        if (total == 0) {
            throw ApiException.conflict(request.action == Action.MISSIONS ? "Gerade ist kein passender Einsatz offen."
                    : "Diese Auswahl trifft niemanden.");
        }
        long id = db.sql("INSERT INTO bulk_actions (created_by, request_json, total) "
                        + "VALUES (:admin, :request::jsonb, :total) RETURNING id")
                .param("admin", adminId, Types.BIGINT).param("request", json.write(request)).param("total", total)
                .query(Long.class).single();
        jobs.schedule(JOB, id, Sql.now());
        return id;
    }

    public List<Overview> latest() {
        return db.sql("SELECT b.*, u.name AS admin FROM bulk_actions b LEFT JOIN users u ON u.id = b.created_by "
                        + "ORDER BY b.id DESC LIMIT 30")
                .query((rs, i) -> new Overview(rs.getLong("id"), rs.getString("admin"),
                        json.read(rs.getString("request_json"), Request.class), rs.getInt("done"),
                        rs.getInt("skipped"), rs.getInt("total"), Sql.instant(rs, "created_at"),
                        Sql.instant(rs, "finished_at"))).list();
    }

    @Override
    public String type() {
        return JOB;
    }

    @Override
    public Instant run(long id) {
        Progress progress = db.sql("SELECT request_json, last_user_id FROM bulk_actions "
                        + "WHERE id = :id AND finished_at IS NULL").param("id", id)
                .query((rs, i) -> new Progress(json.read(rs.getString(1), Request.class), rs.getLong(2)))
                .optional().orElse(null);
        if (progress == null) {
            return null;
        }
        Request r = progress.request;
        List<Long> batch = r.action == Action.MISSIONS ? nextMissions(id, progress) : nextUsers(id, progress);
        for (long target : batch) {
            step(id, target, r);
        }
        if (batch.size() < STEP) {
            // Was sich inzwischen von selbst erledigt hat, zählt am Ende nicht mehr mit.
            db.sql("UPDATE bulk_actions SET finished_at = :now, total = done + skipped WHERE id = :id").param("now", Sql.ts(Sql.now()))
                    .param("id", id).update();
            return null;
        }
        return Sql.now();
    }

    /** Einsätze, die erst nach dem Start dazukamen, bleiben offen. Sonst liefe die Aktion den neuen hinterher. */
    private List<Long> nextMissions(long id, Progress progress) {
        return db.sql("SELECT m.id" + OPEN_MISSIONS + " AND m.id > :last AND m.created_at <= "
                        + "(SELECT created_at FROM bulk_actions WHERE id = :id) ORDER BY m.id LIMIT :limit")
                .param("alliance", progress.request.allianceId, Types.BIGINT).param("last", progress.last).param("id", id)
                .param("limit", STEP).query(Long.class).list();
    }

    /** Wer sich erst nach dem Start angemeldet hat, gehört nicht mehr dazu. */
    private List<Long> nextUsers(long id, Progress progress) {
        return audience(db.sql("SELECT u.id" + AUDIENCE + " AND u.id > :last AND u.created_at <= "
                        + "(SELECT created_at FROM bulk_actions WHERE id = :id) ORDER BY u.id LIMIT :limit"), progress.request)
                .param("last", progress.last).param("id", id)
                .param("limit", STEP).query(Long.class).list();
    }

    private void step(long id, long target, Request r) {
        try {
            tx.executeWithoutResult(status -> {
                if (advance(id, target, "done")) {
                    apply(target, r);
                }
            });
        } catch (TransientDataAccessException e) {
            // Der Job läuft gleich noch einmal, an dieser Stelle geht es dann weiter.
            throw e;
        } catch (RuntimeException e) {
            log.warn("Massenaktion {}: {} {} übersprungen: {}", id, r.action == Action.MISSIONS ? "Einsatz" : "Spieler", target, e.toString());
            tx.executeWithoutResult(status -> advance(id, target, "skipped"));
        }
    }

    /** Falsch, wenn dieser Spieler oder Einsatz schon an der Reihe war. Beide merkt sich {@code last_user_id}. */
    private boolean advance(long id, long target, String counter) {
        return db.sql("UPDATE bulk_actions SET last_user_id = :target, " + counter + " = " + counter + " + 1 "
                + "WHERE id = :id AND last_user_id < :target").param("target", target).param("id", id).update() == 1;
    }

    private void apply(long target, Request r) {
        switch (r.action) {
            case CREDITS -> players.bookCredits(target, r.amount, r.text);
            case TRAINING -> personnel.teach(target, r.training, null);
            case MESSAGE -> inbox.send(target, r.title, r.text);
            case MISSIONS -> missions.finishIfOpen(target, Boolean.TRUE.equals(r.reward) && (!Boolean.TRUE.equals(r.handled) || handled(target)));
        }
    }

    /** In Bearbeitung: Es sind Fahrzeuge unterwegs oder waren schon vor Ort. */
    private boolean handled(long mission) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM missions WHERE id = :id AND first_arrival_at IS NOT NULL) "
                + "OR EXISTS (SELECT 1 FROM mission_vehicles WHERE mission_id = :id AND state <> 'RELEASED')").param("id", mission).query(Boolean.class).single();
    }
}
