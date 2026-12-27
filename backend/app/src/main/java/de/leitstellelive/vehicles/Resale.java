package de.leitstellelive.vehicles;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import java.time.Instant;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Was es für ein gebrauchtes Fahrzeug oder gebrauchte Ausrüstung noch gibt. */
@Component
class Resale {

    /** @param boughtAt wann es bezahlt wurde, {@code null} bei Geschenktem */
    public record Offer(long price, long paid, Instant boughtAt) {
    }

    private final JdbcClient db;
    private final GameSettings settings;
    private final EconomyService economy;

    Resale(JdbcClient db, GameSettings settings, EconomyService economy) {
        this.db = db;
        this.settings = settings;
        this.economy = economy;
    }

    /**
     * Es zählt, was wirklich bezahlt wurde, höchstens der heutige Preis. Sonst ließe sich mit Geschenken, Rabatten oder Preisänderungen
     * Geld verdienen. Wer ein Fahrzeug schon einmal an ein Mitglied verkauft und zurückgekauft hat, hat nur den Rückkauf bezahlt.
     */
    // Ein nachgerüstetes Presslufthorn zählt zum Preis, ist aber kein Fahrzeugkauf.
    Offer offer(long userId, String refType, long id, long priceToday) {
        return db.sql("SELECT coalesce(-sum(amount), 0)::bigint AS paid, min(created_at) FILTER (WHERE reason NOT LIKE 'Presslufthorn: %') AS at FROM transactions "
                        + "WHERE user_id = :user AND ref_type = :type AND ref_id = :id AND (:type <> 'vehicle' OR id > coalesce((SELECT max(id) FROM transactions "
                        + "WHERE user_id = :user AND ref_type = 'trade' AND ref_id = :id), 0))")
                .param("user", userId).param("type", refType).param("id", id).query((rs, i) -> {
                    long paid = Math.max(0, rs.getLong("paid"));
                    return new Offer(Math.min(paid, priceToday) * settings.getLong("economy.resalePercent") / 100, paid, Sql.instant(rs, "at"));
                }).single();
    }

    /** Aufruf nach dem Löschen. @param expected Betrag, den der Spieler gesehen hat, {@code null} ohne Vergleich */
    void pay(long userId, Offer offer, Long expected, String name, long buildingId) {
        if (expected != null && expected != offer.price) {
            throw ApiException.conflict("Der Verkaufspreis hat sich geändert. Bitte sieh ihn dir noch einmal an.");
        }
        if (offer.price > 0) {
            economy.book(userId, offer.price, "Verkauf: " + name, "sale", buildingId);
        }
    }
}
