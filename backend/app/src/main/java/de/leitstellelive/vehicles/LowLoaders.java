package de.leitstellelive.vehicles;

import de.leitstellelive.content.Catalog;
import de.leitstellelive.core.ApiException;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Stellt Bagger und Stapler auf ihren Tieflader, die noch als Fahrzeug auf einer Wache stehen. Wer gerade im Einsatz oder verliehen
 * ist oder auf dem Fahrzeugmarkt steht, kommt danach dran, ebenso wenn das Zugfahrzeug der Wache noch unterwegs ist. Fehlt der Platz für den Anhänger, fährt das Gerät so lange weiter selbst.
 */
@Component
public class LowLoaders {

    private static final Logger LOG = LoggerFactory.getLogger(LowLoaders.class);

    private final Catalog catalog;
    private final VehicleService vehicles;
    private final JdbcClient db;

    LowLoaders(Catalog catalog, VehicleService vehicles, JdbcClient db) {
        this.catalog = catalog;
        this.vehicles = vehicles;
        this.db = db;
    }

    private record Slow(long id, long userId) {
    }

    @Scheduled(fixedDelayString = "${app.low-loaders-pause:300000}", initialDelayString = "${app.low-loaders-pause:60000}")
    public void run() {
        for (Catalog.VehicleType type : catalog.vehicleTypes()) {
            catalog.trailerFor(type.key()).ifPresent(trailer -> load(type, trailer));
        }
    }

    private void load(Catalog.VehicleType type, Catalog.EquipmentType trailer) {
        // Kommt der Lkw erst noch zurück, hinge der Anhänger sonst an keinem.
        List<Slow> waiting = db.sql("""
                        SELECT v.id, v.user_id FROM vehicles v WHERE v.type_id = :type AND v.status IN (2, 6) AND v.current_mission_id IS NULL
                            AND NOT EXISTS (SELECT 1 FROM vehicle_loans l WHERE l.vehicle_id = v.id)
                            AND NOT EXISTS (SELECT 1 FROM vehicle_offers o WHERE o.vehicle_id = v.id)
                            AND NOT EXISTS (SELECT 1 FROM vehicles c JOIN vehicle_types t ON t.id = c.type_id
                                WHERE c.building_id = v.building_id AND t.key IN (:carriers)
                                    AND (c.status NOT IN (2, 6) OR c.current_mission_id IS NOT NULL OR c.arrive_at IS NOT NULL))
                        ORDER BY v.id""")
                .param("type", type.id()).param("carriers", trailer.carriers()).query(Slow.class).list();
        for (Slow vehicle : waiting) {
            try {
                vehicles.loadOnTrailer(vehicle.userId, vehicle.id);
            } catch (ApiException e) {
                LOG.debug("Fahrzeug {} bleibt vorerst ohne Tieflader: {}", vehicle.id, e.getMessage());
            } catch (RuntimeException e) {
                LOG.warn("Fahrzeug {} nicht auf den Tieflader gestellt", vehicle.id, e);
            }
        }
    }
}
