package de.leitstellelive.missions;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.MissionTemplate;
import de.leitstellelive.content.Organization;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Freigegebene Einsätze anderer Spieler, die bei diesem Spieler entstehen: seine eigenen und die übernommenen. */
@Component
class OwnTemplates {

    private static final Logger LOG = LoggerFactory.getLogger(OwnTemplates.class);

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

    /** Was inzwischen für alle im Spiel ist, fehlt hier: Es käme sonst doppelt so oft, und das Team könnte es nicht abschalten. */
    List<MissionTemplate> of(long userId) {
        if (!settings.getBoolean("feature.ownMissions")) {
            return List.of();
        }
        return db.sql("""
                        SELECT m.data_json FROM own_missions m JOIN own_missions o ON o.id = m.origin_id
                        WHERE m.state = 'APPROVED' AND m.id IN (SELECT id FROM own_missions WHERE user_id = :user
                            UNION SELECT mission_id FROM own_mission_adoptions WHERE user_id = :user)
                            AND NOT EXISTS (SELECT 1 FROM mission_templates t WHERE t.key = o.template_key) ORDER BY m.id""")
                .param("user", userId).query(String.class).list().stream()
                .flatMap(data -> read(json.read(data, JsonNode.class)).stream()).filter(this::isOpen).toList();
    }

    MissionTemplate parse(JsonNode data) {
        return catalog.parsePlayerTemplate(data);
    }

    /** Leer, wenn der Einsatz nicht mehr zu den Inhalten des Spiels passt. Er darf die übrigen nicht mitreißen. */
    Optional<MissionTemplate> read(JsonNode data) {
        try {
            return Optional.of(parse(data));
        } catch (RuntimeException e) {
            LOG.warn("Der Einsatz {} aus der Galerie ist unlesbar: {}", data.path("key").asText(), e.getMessage());
            return Optional.empty();
        }
    }

    private boolean isOpen(MissionTemplate template) {
        Organization org = Organization.of(template.org());
        return !org.optional() || settings.getBoolean(Organization.SETTING + org.key());
    }
}
