package de.leitstellelive.tutorial;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.BuildingRemoved;
import de.leitstellelive.core.GameEvents.ProfileChanged;
import de.leitstellelive.core.GameEvents.StateReset;
import de.leitstellelive.core.Json;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.routing.RoutingClient;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Übungsstadt: Neue Spieler lernen auf vorgegebenen Bauplätzen, danach verschwindet alles wieder, und sie fangen mit dem
 * Guthaben von vorher selbst an. Solange die Übung läuft, gehört der Spieler keinem Verbund an und fährt keine fremden Einsätze.
 */
@Service
public class PracticeService {

    /** Stand vor der Übung und die letzte Buchung davon. */
    private record Before(long credits, long rankPoints, long rankRewarded, long transaction) {
    }

    /** Geschenke während der Übung behält der Spieler, denn abholen kann er sie nur einmal. */
    private static final List<String> GIFTS = List.of("daily", "special", "admin", "discord", "email", "event", "creator");

    private final JdbcClient db;
    private final Json json;
    private final PracticeSites sites;
    private final RoutingClient routing;
    private final EconomyService economy;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    PracticeService(JdbcClient db, Json json, PracticeSites sites, RoutingClient routing, EconomyService economy,
                    ApplicationEventPublisher events, TransactionTemplate tx) {
        this.db = db;
        this.json = json;
        this.sites = sites;
        this.routing = routing;
        this.economy = economy;
        this.events = events;
        this.tx = tx;
    }

    public void begin(long userId) {
        // Manche Server haben nur die Straßen eines Bundeslands.
        if (!sites.available() || routing.snap(sites.all().get(0).position()).filter(p -> p.distance() < 1000).isEmpty()) {
            throw ApiException.conflict("Die Übungsstadt gibt es auf diesem Server gerade nicht. Baue einfach gleich in deiner eigenen Stadt.");
        }
        tx.executeWithoutResult(status -> {
            // Dieselbe Sperre wie beim Bauen, damit nebenher keine Wache entsteht.
            lockBuilding(userId);
            Before before = db.sql("SELECT credits, rank_points, rank_rewarded, coalesce((SELECT max(id) FROM transactions "
                            + "WHERE user_id = :id), 0) AS transaction FROM users WHERE id = :id AND practice_json IS NULL FOR UPDATE")
                    .param("id", userId).query(Before.class).optional()
                    .orElseThrow(() -> ApiException.conflict("Du bist schon in der Übungsstadt."));
            if (db.sql("SELECT social FROM users WHERE id = :id").param("id", userId).query(Boolean.class).single()) {
                throw ApiException.conflict("Mit einem Social-Media-Account gibt es keine Übungsstadt.");
            }
            if (db.sql("SELECT EXISTS (SELECT 1 FROM bank_credits WHERE user_id = :id AND paid_at IS NULL)").param("id", userId).query(Boolean.class).single()) {
                throw ApiException.conflict("Solange du einen Kredit abzahlst, geht es nicht in die Übungsstadt.");
            }
            if (db.sql("SELECT EXISTS (SELECT 1 FROM buildings WHERE user_id = :id)").param("id", userId).query(Boolean.class).single()) {
                throw ApiException.conflict("Die Übungsstadt ist für den Anfang da. Du hast schon eigene Gebäude.");
            }
            if (db.sql("SELECT EXISTS (SELECT 1 FROM alliance_members WHERE user_id = :id)").param("id", userId)
                    .query(Boolean.class).single()) {
                throw ApiException.conflict("In die Übungsstadt kommst du nur, solange du keinem Verbund angehörst.");
            }
            db.sql("UPDATE users SET practice_json = :before::jsonb, settings_json = settings_json || '{\"tutorial\": true}' WHERE id = :id")
                    .param("before", json.write(before)).param("id", userId).update();
            events.publishEvent(new ProfileChanged(userId));
        });
    }

    @Transactional
    public void end(long userId) {
        lockBuilding(userId);
        // Erst Einsätze, dann Gebäude, dann das Konto: So sperren auch laufende Einsätze.
        db.sql("SELECT id FROM missions WHERE user_id = :id AND NOT major ORDER BY id FOR UPDATE").param("id", userId)
                .query(Long.class).list();
        // Wer gerade Fahrzeuge in einen Bereitstellungsraum schickt, sperrt erst den Raum, dann die Wachen.
        db.sql("SELECT id FROM staging_areas WHERE user_id = :id ORDER BY id FOR UPDATE").param("id", userId).query(Long.class).list();
        List<Long> buildings = db.sql("SELECT id FROM buildings WHERE user_id = :id ORDER BY id FOR UPDATE").param("id", userId)
                .query(Long.class).list();
        Before before = json.read(db.sql("SELECT practice_json FROM users WHERE id = :id AND practice_json IS NOT NULL FOR UPDATE")
                .param("id", userId).query(String.class).optional()
                .orElseThrow(() -> ApiException.conflict("Du bist gerade nicht in der Übungsstadt.")), Before.class);
        db.sql("DELETE FROM missions WHERE user_id = :id AND NOT major").param("id", userId).update();
        db.sql("DELETE FROM buildings WHERE user_id = :id").param("id", userId).update();
        db.sql("DELETE FROM staging_areas WHERE user_id = :id").param("id", userId).update();
        db.sql("DELETE FROM radio_messages WHERE user_id = :id").param("id", userId).update();
        db.sql("DELETE FROM transactions WHERE user_id = :id AND id > :last AND (ref_type IS NULL OR ref_type NOT IN (:gifts))")
                .param("id", userId).param("last", before.transaction).param("gifts", GIFTS).update();
        db.sql("""
                        UPDATE transactions t SET balance_after = x.balance FROM (SELECT id, :credits + sum(amount) OVER (ORDER BY id) AS balance
                            FROM transactions WHERE user_id = :id AND id > :last) x WHERE t.id = x.id""")
                .param("credits", before.credits).param("id", userId).param("last", before.transaction).update();
        // Gelesene Lektionen bleiben, erreichte Ziele zählen erst in der eigenen Stadt.
        db.sql("""
                        UPDATE users SET practice_json = NULL, rank_points = :points, rank_rewarded = :rewarded,
                            credits = :credits + coalesce((SELECT sum(amount) FROM transactions WHERE user_id = :id AND id > :last), 0),
                            settings_json = settings_json || jsonb_build_object('tutorial', false, 'learning', true, 'lessons',
                                coalesce((SELECT jsonb_agg(l) FROM jsonb_array_elements_text(CASE jsonb_typeof(settings_json -> 'lessons')
                                    WHEN 'array' THEN settings_json -> 'lessons' ELSE '[]' END) l WHERE l !~ '^(done|skip)'), '[]'))
                        WHERE id = :id""").param("points", before.rankPoints).param("rewarded", before.rankRewarded)
                .param("credits", before.credits).param("last", before.transaction).param("id", userId).update();
        // Ein Creator kann hier Rangpunkte bekommen haben. Die Prämie dafür gilt erst in der eigenen Stadt.
        economy.promote(userId);
        buildings.forEach(b -> events.publishEvent(new BuildingRemoved(userId, b)));
        events.publishEvent(new StateReset(userId));
        events.publishEvent(new ProfileChanged(userId));
    }

    private void lockBuilding(long userId) {
        db.sql("SELECT pg_advisory_xact_lock(7801, CAST(:id AS int))").param("id", userId).query(rs -> { });
    }
}
