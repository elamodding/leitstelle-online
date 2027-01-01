package de.leitstellelive.missions;

import de.leitstellelive.buildings.BuildingService;
import de.leitstellelive.buildings.BuildingService.Building;
import de.leitstellelive.content.Catalog;
import de.leitstellelive.content.Catalog.BuildingType;
import de.leitstellelive.content.Catalog.Care;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.missions.MissionRepository.Mission;
import de.leitstellelive.routing.LatLon;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Was die Pflege in einem Feuerwehrtechnischen Zentrum den Feuerwehreinsätzen in seiner Umgebung bringt. */
@Component
class FireDepot {

    private static final String ORG = "fire";

    private final JdbcClient db;
    private final BuildingService buildings;
    private final Catalog catalog;
    private final GameSettings settings;

    FireDepot(JdbcClient db, BuildingService buildings, Catalog catalog, GameSettings settings) {
        this.db = db;
        this.buildings = buildings;
        this.catalog = catalog;
        this.settings = settings;
    }

    /** So viel schneller geht die Arbeit mit gepflegten Schläuchen, 1 ohne. */
    double workFactor(Mission mission) {
        return 1 + percent(mission, Care.HOSES, "ftz.hosePercent") / 100.0;
    }

    /** Zuschlag für gewartete Atemschutzgeräte. */
    long credits(Mission mission) {
        return Math.round(mission.credits() * percent(mission, Care.BREATHING, "ftz.breathingPercent") / 100.0);
    }

    private long percent(Mission mission, Care care, String setting) {
        long percent = mission.global() || !mission.org().equals(ORG) ? 0 : settings.getLong(setting);
        return percent > 0 && near(mission.userId(), mission.position(), care) ? percent : 0;
    }

    /** Gibt es im Umkreis ein eigenes Zentrum mit dieser Werkstatt? */
    boolean near(long userId, LatLon position, Care care) {
        double radius = settings.getDouble("ftz.radiusKm") * 1000;
        List<Long> types = catalog.buildingTypes().stream().filter(t -> t.extensions().stream().anyMatch(e -> e.care() == care)).map(BuildingType::id).toList();
        return !types.isEmpty() && db.sql("SELECT id FROM buildings WHERE user_id = :user AND type_id IN (:types) "
                        + "AND ST_DWithin(geom, ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography, :radius)")
                .param("user", userId).param("types", types).param("lat", position.lat()).param("lon", position.lon()).param("radius", radius)
                .query(Long.class).list().stream().flatMap(id -> buildings.find(id).stream()).anyMatch(b -> offers(b, care));
    }

    /** Steht ein eigenes, fertiges Zentrum im Umkreis? In seiner Werkstatt geht jede Wartung schneller. */
    boolean workshopNear(long userId, LatLon position) {
        List<Long> types = catalog.buildingTypes().stream().filter(t -> t.extensions().stream().anyMatch(e -> e.care() != null)).map(BuildingType::id).toList();
        return !types.isEmpty() && db.sql("SELECT id FROM buildings WHERE user_id = :user AND type_id IN (:types) "
                        + "AND ST_DWithin(geom, ST_SetSRID(ST_MakePoint(:lon, :lat), 4326)::geography, :radius)")
                .param("user", userId).param("types", types).param("lat", position.lat()).param("lon", position.lon())
                .param("radius", settings.getDouble("ftz.radiusKm") * 1000)
                .query(Long.class).list().stream().flatMap(id -> buildings.find(id).stream()).anyMatch(b -> !b.unfinished());
    }

    private boolean offers(Building building, Care care) {
        return !building.unfinished() && catalog.buildingType(building.typeId()).extensions().stream()
                .anyMatch(e -> e.care() == care && building.extensions().contains(e.key()));
    }
}
