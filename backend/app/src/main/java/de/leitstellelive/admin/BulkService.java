package de.leitstellelive.admin;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.jobs.JobHandler;
import de.leitstellelive.jobs.JobService;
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
 * Aktionen für viele Spieler auf einmal. Ein Job bearbeitet sie der Reihe nach, je Spieler in einer eigenen
 * Transaktion samt Fortschritt. Nach einem Neustart geht es beim nächsten Spieler weiter, niemand wird doppelt bedacht.
 */
@Service
public class BulkService implements JobHandler {

    public enum Action { CREDITS, TRAINING, MESSAGE }

    /**
     * @param allianceId nur dessen Mitglieder, {@code null} = alle Spieler
     * @param rankFrom   nur Spieler ab diesem Rang, {@code null} = ohne Grenze
     * @param rankTo     nur Spieler bis zu diesem Rang, {@code null} = ohne Grenze
     * @param userIds    nur diese Spieler, {@code null} = alle
     * @param text       Begründung der Buchung oder Text der Nachricht
     */
    public record Request(Action action, Long allianceId, long amount, String training, String title, String text,
                          Long rankFrom, Long rankTo, List<Long> userIds) {
    }

    public record Overview(long id, String createdBy, Request request, int done, int skipped, int total,
                           Instant createdAt, Instant finishedAt) {
    }

    private record Progress(Request request, long lastUserId) {
    }

    private static final Logger log = LoggerFactory.getLogger(BulkService.class);
    private static final String JOB = "admin.bulk";
    /** So viele Spieler je Joblauf, deutlich innerhalb der Reservierungszeit eines Jobs. */
    private static final int STEP = 100;
    private static final String AUDIENCE = " FROM users u WHERE (CAST(:alliance AS bigint) IS NULL OR EXISTS (SELECT 1 "
            + "FROM alliance_members m WHERE m.user_id = u.id AND m.alliance_id = :alliance)) "
            + "AND " + RankService.between("CAST(:rankFrom AS bigint)", "CAST(:rankTo AS bigint)") + " "
            + "AND (CAST(:users AS text) IS NULL OR u.id = ANY(CAST(string_to_array(:users, ',') AS bigint[])))";

    private final JdbcClient db;
    private final Json json;
    private final PlayerService players;
    private final PersonnelService personnel;
    private final InboxService inbox;
    private final JobService jobs;
    private final TransactionTemplate tx;

    BulkService(JdbcClient db, Json json, PlayerService players, PersonnelService personnel, InboxService inbox,
                JobService jobs, TransactionTemplate tx) {
        this.db = db;
        this.json = json;
        this.players = players;
        this.personnel = personnel;
        this.inbox = inbox;
        this.jobs = jobs;
        this.tx = tx;
    }

    public int count(Request r) {
        return audience(db.sql("SELECT count(*)" + AUDIENCE), r).query(Integer.class).single();
    }

    private static JdbcClient.StatementSpec audience(JdbcClient.StatementSpec statement, Request r) {
        return statement.param("alliance", r.allianceId, Types.BIGINT)
                .param("rankFrom", r.rankFrom, Types.BIGINT).param("rankTo", r.rankTo, Types.BIGINT)
                .param("users", r.userIds == null ? null : r.userIds.stream().map(String::valueOf)
                        .collect(Collectors.joining(",")), Types.VARCHAR);
    }

    @Transactional
    public long create(long adminId, Request request) {
        int total = count(request);
        if (total == 0) {
            throw ApiException.conflict("Diese Auswahl trifft niemanden.");
        }
        long id = db.sql("INSERT INTO bulk_actions (created_by, request_json, total) "
                        + "VALUES (:admin, :request::jsonb, :total) RETURNING id")
                .param("admin", adminId).param("request", json.write(request)).param("total", total)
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
        // Wer sich erst nach dem Start angemeldet hat, gehört nicht mehr dazu.
        List<Long> users = audience(db.sql("SELECT u.id" + AUDIENCE + " AND u.id > :last AND u.created_at <= "
                        + "(SELECT created_at FROM bulk_actions WHERE id = :id) ORDER BY u.id LIMIT :limit"), r)
                .param("last", progress.lastUserId).param("id", id)
                .param("limit", STEP).query(Long.class).list();
        for (long userId : users) {
            step(id, userId, r);
        }
        if (users.size() < STEP) {
            db.sql("UPDATE bulk_actions SET finished_at = :now WHERE id = :id").param("now", Sql.ts(Sql.now()))
                    .param("id", id).update();
            return null;
        }
        return Sql.now();
    }

    private void step(long id, long userId, Request r) {
        try {
            tx.executeWithoutResult(status -> {
                if (advance(id, userId, "done")) {
                    apply(userId, r);
                }
            });
        } catch (TransientDataAccessException e) {
            // Der Job läuft gleich noch einmal, bei diesem Spieler geht es dann weiter.
            throw e;
        } catch (RuntimeException e) {
            log.warn("Massenaktion {}: Spieler {} übersprungen: {}", id, userId, e.toString());
            tx.executeWithoutResult(status -> advance(id, userId, "skipped"));
        }
    }

    /** Falsch, wenn dieser Spieler schon an der Reihe war. */
    private boolean advance(long id, long userId, String counter) {
        return db.sql("UPDATE bulk_actions SET last_user_id = :user, " + counter + " = " + counter + " + 1 "
                + "WHERE id = :id AND last_user_id < :user").param("user", userId).param("id", id).update() == 1;
    }

    private void apply(long userId, Request r) {
        switch (r.action) {
            case CREDITS -> players.bookCredits(userId, r.amount, r.text);
            case TRAINING -> personnel.teach(userId, r.training, null);
            case MESSAGE -> inbox.send(userId, r.title, r.text);
        }
    }
}
