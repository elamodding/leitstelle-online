package de.leitstellelive.buildings;

import com.fasterxml.jackson.databind.JsonNode;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.OwnListChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.routing.LatLon;
import java.sql.Types;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Bauplätze, die ein Spieler für später auf seiner Karte vormerkt. Sie kosten nichts, geprüft wird erst beim Bauen. */
@Service
public class PlannedSites {

    /** @param wish Fahrzeugliste einer echten Wache, die hier entstehen soll, {@code null} ohne */
    public record Site(long id, long typeId, String name, double lat, double lon, JsonNode wish) {
    }

    private final JdbcClient db;
    private final Json json;
    private final Catalog catalog;
    private final GameSettings settings;
    private final ApplicationEventPublisher events;

    PlannedSites(JdbcClient db, Json json, Catalog catalog, GameSettings settings, ApplicationEventPublisher events) {
        this.db = db;
        this.json = json;
        this.catalog = catalog;
        this.settings = settings;
        this.events = events;
    }

    public List<Site> of(long userId) {
        return db.sql("SELECT id, type_id, name, ST_Y(geom::geometry), ST_X(geom::geometry), wish_json FROM planned_sites WHERE user_id = :user ORDER BY id")
                .param("user", userId).query((rs, i) -> new Site(rs.getLong(1), rs.getLong(2), rs.getString(3), rs.getDouble(4), rs.getDouble(5),
                        json.read(rs.getString(6), JsonNode.class))).list();
    }

    /**
     * @param wish     Fahrzeugliste zum späteren Bauen, {@code null} ohne
     * @param replaces Vormerkung, an deren Stelle diese tritt, {@code null} ohne
     */
    @Transactional
    public void add(long userId, String typeKey, String name, LatLon position, Object wish, Long replaces) {
        if (!settings.getBoolean("feature.sitePlans")) {
            throw ApiException.conflict("Das Vorplanen von Wachen ist derzeit abgeschaltet.");
        }
        Catalog.BuildingType type = catalog.buildingTypes().stream().filter(t -> t.key().equals(typeKey) && t.active()).findFirst()
                .orElseThrow(() -> ApiException.badRequest("Unbekannter Gebäudetyp."));
        db.sql("SELECT id FROM users WHERE id = :user FOR UPDATE").param("user", userId).query(Long.class).single();
        if (replaces != null) {
            db.sql("DELETE FROM planned_sites WHERE id = :id AND user_id = :user").param("id", replaces).param("user", userId).update();
        }
        long max = settings.getLong("sites.max");
        if (of(userId).size() >= max) {
            throw ApiException.conflict("Mehr als " + max + " Bauplätze lassen sich nicht vormerken. Entferne zuerst einen anderen.");
        }
        db.sql("INSERT INTO planned_sites (user_id, type_id, name, geom, wish_json) "
                        + "VALUES (:user, :type, :name, ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography, CAST(:wish AS jsonb))")
                .param("wish", wish == null ? null : json.write(wish), Types.VARCHAR)
                .param("user", userId).param("type", type.id()).param("name", name.strip()).param("lat", position.lat()).param("lon", position.lon()).update();
        events.publishEvent(new OwnListChanged(userId, "sites"));
    }

    @Transactional
    public void change(long userId, long id, String name, LatLon position) {
        check(db.sql("UPDATE planned_sites SET name = :name, geom = ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography WHERE id = :id AND user_id = :user")
                .param("name", name.strip()).param("lat", position.lat()).param("lon", position.lon()).param("id", id).param("user", userId).update(), userId);
    }

    @Transactional
    public void remove(long userId, long id) {
        check(db.sql("DELETE FROM planned_sites WHERE id = :id AND user_id = :user").param("id", id).param("user", userId).update(), userId);
    }

    private void check(int rows, long userId) {
        if (rows == 0) {
            throw ApiException.notFound("Diesen Bauplatz gibt es nicht mehr.");
        }
        events.publishEvent(new OwnListChanged(userId, "sites"));
    }
}
