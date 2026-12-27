package de.leitstellelive.missions;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Organization;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Freigegebene Einsätze anderer Spieler, die bei diesem Spieler entstehen: seine eigenen und die übernommenen. */
@Component
class OwnTemplates {

    private record Row(String key, String inGame, String data) {
    }

    private final JdbcClient db;
    private final Json json;
    private final Catalog catalog;
    private final GameSettings settings;

    OwnTemplates(JdbcClient db, Json json, Catalog catalog, GameSettings settings) {
        this.db = db;
        this.json = json;
        this.catalog = catalog;
        this.settings = settings;
    }

    /** Was inzwischen für alle im Spiel ist, fehlt hier, sonst käme es doppelt so oft. */
    List<MissionTemplate> of(long userId) {
        if (!settings.getBoolean("feature.ownMissions")) {
            return List.of();
        }
        return db.sql("""
                        SELECT m.data_json ->> 'key' AS key, o.template_key, m.data_json FROM own_missions m JOIN own_missions o ON o.id = m.origin_id
                        WHERE m.state = 'APPROVED' AND (m.user_id = :user
                            OR EXISTS (SELECT 1 FROM own_mission_adoptions a WHERE a.mission_id = m.id AND a.user_id = :user)) ORDER BY m.id""")
                .param("user", userId).query((rs, i) -> new Row(rs.getString(1), rs.getString(2), rs.getString(3))).list().stream()
                .filter(r -> r.inGame == null || catalog.missionTemplate(r.inGame).isEmpty())
                .map(r -> parse(json.read(r.data, JsonNode.class))).filter(this::isOpen).toList();
    }

    MissionTemplate parse(JsonNode data) {
        return catalog.parsePlayerTemplate(data);
    }

    private boolean isOpen(MissionTemplate template) {
        Organization org = Organization.of(template.org());
        return !org.optional() || settings.getBoolean(Organization.SETTING + org.key());
    }
}
