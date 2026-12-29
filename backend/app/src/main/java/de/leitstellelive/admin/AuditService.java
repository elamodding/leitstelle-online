package de.leitstellelive.admin;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.users.SessionUser;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Protokolliert jede Änderung im Admin-Bereich, immer in derselben Transaktion wie die Änderung selbst. */
@Service
public class AuditService {

    /** Betroffener Datensatz, {@code type} ist z. B. {@code player} oder {@code alliance}. */
    public record Target(String type, Object id, String name) {
    }

    public record Entry(long id, Long adminId, String adminName, String action, String targetType, String targetId,
                        String targetName, String reason, JsonNode before, JsonNode after, String ip,
                        Instant createdAt) {
    }

    private static final String CLEARED = "Audit-Log geleert";

    private final JdbcClient db;
    private final Json json;

    AuditService(JdbcClient db, Json json) {
        this.db = db;
        this.json = json;
    }

    public void log(SessionUser admin, String action, Target target, Object after) {
        log(admin, action, target, null, null, after);
    }

    /** @param action kurze deutsche Beschreibung, z. B. „Credits gebucht“ */
    @Transactional(propagation = Propagation.MANDATORY)
    public void log(SessionUser admin, String action, Target target, String reason, Object before, Object after) {
        String ip = RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a
                ? a.getRequest().getRemoteAddr() : null;
        db.sql("""
                        INSERT INTO admin_audit_log (admin_id, admin_name, action, target_type, target_id, target_name,
                            reason, before_json, after_json, ip)
                        VALUES (:admin, (SELECT name FROM users WHERE id = :admin), :action, :type, :id, :name, :reason,
                            :before::jsonb, :after::jsonb, :ip)""")
                .param("admin", admin.id()).param("action", action).param("type", target.type())
                .param("id", target.id() == null ? null : target.id().toString()).param("name", target.name())
                .param("reason", reason).param("before", before == null ? null : json.write(before))
                .param("after", after == null ? null : json.write(after)).param("ip", ip).update();
    }

    /** Was das Spiel ohne Zutun eines Teammitglieds erledigt hat. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void logSystem(String action, Target target) {
        db.sql("INSERT INTO admin_audit_log (admin_name, action, target_type, target_id, target_name) VALUES ('Spiel', :action, :type, :id, :name)")
                .param("action", action).param("type", target.type()).param("id", target.id().toString()).param("name", target.name()).update();
    }

    /** @param adminId Spielkonto, {@code null} für Teammitglieder auf Discord ohne verknüpftes Konto */
    @Transactional(propagation = Propagation.MANDATORY)
    public void logDiscord(Long adminId, String name, String action, Target target, Object before, Object after) {
        db.sql("INSERT INTO admin_audit_log (admin_id, admin_name, action, target_type, target_id, target_name, reason, before_json, "
                        + "after_json) VALUES (:admin, :name, :action, :type, :id, :target, 'Über Discord', :before::jsonb, :after::jsonb)")
                .param("admin", adminId, Types.BIGINT).param("name", name).param("action", action).param("type", target.type())
                .param("id", target.id().toString()).param("target", target.name())
                .param("before", before == null ? null : json.write(before)).param("after", after == null ? null : json.write(after)).update();
    }

    /**
     * Löscht Einträge endgültig. Dass und wie viel gelöscht wurde, steht danach als Eintrag da, und der übersteht auch das nächste Leeren.
     *
     * @param days nur, was älter als so viele Tage ist, 0 = alles
     */
    @Transactional
    public int clear(SessionUser admin, int days) {
        // Die Versuche des nächtlichen Updates zählen anhand ihrer Einträge. Ohne sie finge eine Version, die nicht startet, von vorn an.
        int count = db.sql("DELETE FROM admin_audit_log WHERE (:days = 0 OR created_at < now() - make_interval(days => :days)) "
                        + "AND action <> :cleared AND NOT (action = :nightly AND created_at > now() - interval '30 days')")
                .param("days", days).param("cleared", CLEARED).param("nightly", NightlyUpdate.ACTION).update();
        log(admin, CLEARED, new Target("system", "audit", days == 0 ? "Alle Einträge" : "Einträge älter als " + days + " Tage"), Map.of("count", count));
        return count;
    }

    /** Entfernt persönliche Angaben eines gelöschten Kontos aus alten Einträgen. */
    void forget(long playerId) {
        db.sql("UPDATE admin_audit_log SET target_name = NULL, before_json = NULL, after_json = NULL "
                        + "WHERE target_type = 'player' AND target_id = :id AND action <> 'Konto gelöscht'")
                .param("id", Long.toString(playerId)).update();
        // Mitgliedschaften stehen beim Verbund, Creator-Codes beim Code. Dort nennt erst der Inhalt den Spieler.
        db.sql("UPDATE admin_audit_log SET before_json = NULL, after_json = NULL "
                        + "WHERE target_type IN ('alliance', 'creator') AND :id IN (before_json ->> 'userId', after_json ->> 'userId')")
                .param("id", Long.toString(playerId)).update();
    }

    /**
     * Suche, neueste Einträge zuerst.
     *
     * @param query      Teil von Aktion, Teammitglied, Ziel oder Begründung
     * @param targetType leer für alle
     * @param targetId   leer für alle
     */
    public List<Entry> search(String query, String targetType, String targetId, long before) {
        return db.sql("""
                        SELECT * FROM admin_audit_log WHERE id < :before
                            AND (:type = '' OR target_type = :type) AND (:target = '' OR target_id = :target)
                            AND strpos(lower(concat_ws(' ', action, admin_name, target_name, target_id, reason)), :query) > 0
                        ORDER BY id DESC LIMIT 50""")
                .params(Map.of("before", before, "type", targetType, "target", targetId,
                        "query", query.trim().toLowerCase()))
                .query((rs, i) -> new Entry(rs.getLong("id"), Sql.nullableLong(rs, "admin_id"),
                        rs.getString("admin_name"), rs.getString("action"), rs.getString("target_type"),
                        rs.getString("target_id"), rs.getString("target_name"), rs.getString("reason"),
                        json.read(rs.getString("before_json"), JsonNode.class),
                        json.read(rs.getString("after_json"), JsonNode.class), rs.getString("ip"),
                        Sql.instant(rs, "created_at"))).list();
    }
}
