package de.leitstellelive.admin;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.admin.AuditService.Target;
import de.leitstellelive.admin.SettingsService.Page;
import de.leitstellelive.ranks.RankService;
import de.leitstellelive.users.SessionUser;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Faktoren und Preise der Spielwirtschaft mit Auswertungen. */
@RestController
@ConditionalOnWebApplication
@RequestMapping("/api/v1/admin/economy")
@Requires(Permission.ECONOMY)
public class EconomyController {

    /**
     * Einnahmen eines Rangs in den letzten sieben Tagen.
     *
     * @param activeHours Stunden, in denen ein Spieler Einnahmen hatte, über alle Spieler zusammengezählt
     */
    record RankIncome(long rankId, String label, long players, long credits, long activeHours,
                       long creditsPerHour) {
    }

    /** @param handled Einsätze, zu denen mindestens ein Fahrzeug ausrückte */
    record TemplateUse(String key, String keyword, long created, long done, long expired, long handled) {
    }

    record Economy(List<SettingsService.Setting> settings, List<RankIncome> income, List<TemplateUse> templates) {
    }

    private final SettingsService settings;
    private final JdbcClient db;
    private final RankService ranks;
    private final AuditService audit;

    EconomyController(SettingsService settings, JdbcClient db, RankService ranks, AuditService audit) {
        this.ranks = ranks;
        this.settings = settings;
        this.db = db;
        this.audit = audit;
    }

    @GetMapping
    Economy economy() {
        Map<Long, RankIncome> income = new LinkedHashMap<>();
        ranks.all().forEach(r -> income.put(r.id(), new RankIncome(r.id(), r.name(), 0, 0, 0, 0)));
        db.sql("SELECT x.rank_id, count(*) AS players, sum(x.credits) AS credits, sum(x.hours) AS hours FROM ("
                        + "SELECT " + RankService.SQL + " AS rank_id, sum(t.amount) AS credits, "
                        + "count(DISTINCT date_trunc('hour', t.created_at)) AS hours "
                        + "FROM transactions t JOIN users u ON u.id = t.user_id WHERE t.created_at > now() - interval '7 days' "
                        + "AND NOT u.social AND t.amount > 0 AND t.ref_type = 'mission' GROUP BY u.id) x GROUP BY x.rank_id")
                .query(rs -> {
                    long credits = rs.getLong("credits");
                    long hours = rs.getLong("hours");
                    long players = rs.getLong("players");
                    income.computeIfPresent(rs.getLong("rank_id"), (id, rank) -> new RankIncome(id, rank.label, players, credits, hours,
                            credits / Math.max(1, hours)));
                });
        List<TemplateUse> templates = db.sql("""
                        SELECT t.key, t.keyword, count(m.id) AS created, count(m.id) FILTER (WHERE m.state = 'DONE') AS done,
                               count(m.id) FILTER (WHERE m.state = 'EXPIRED') AS expired,
                               count(m.id) FILTER (WHERE EXISTS (SELECT 1 FROM mission_vehicles v
                                   WHERE v.mission_id = m.id)) AS handled
                        FROM mission_templates t LEFT JOIN missions m ON m.template_id = t.id
                            AND m.created_at > now() - interval '30 days' AND m.special IS NULL AND NOT m.disguised
                            AND NOT EXISTS (SELECT 1 FROM users s WHERE s.id = m.user_id AND s.social)
                        WHERE t.active GROUP BY t.id ORDER BY created DESC, t.keyword""")
                .query((rs, i) -> new TemplateUse(rs.getString("key"), rs.getString("keyword"), rs.getLong("created"),
                        rs.getLong("done"), rs.getLong("expired"), rs.getLong("handled"))).list();
        return new Economy(settings.of(Page.ECONOMY), List.copyOf(income.values()), templates);
    }

    @PutMapping
    @Requires(Permission.ECONOMY_EDIT)
    @Transactional
    public List<SettingsService.Setting> save(@AuthenticationPrincipal SessionUser admin,
                                              @RequestBody Map<String, JsonNode> values) {
        return save(settings, audit, admin, Page.ECONOMY, values);
    }

    static List<SettingsService.Setting> save(SettingsService settings, AuditService audit, SessionUser admin,
                                              Page page, Map<String, JsonNode> values) {
        Map<String, JsonNode> before = settings.save(page, values);
        if (!before.isEmpty()) {
            Map<String, JsonNode> after = new java.util.TreeMap<>(values);
            after.keySet().retainAll(before.keySet());
            audit.log(admin, "Einstellungen geändert", new Target("settings", page, null), null, before, after);
        }
        return settings.of(page);
    }
}
