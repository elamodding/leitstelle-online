package de.leitstellelive.missions;

import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.alliances.Rank.Right;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.radio.RadioService;
import de.leitstellelive.users.SessionUser;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Wer im Verbund das Recht dazu hat, beantwortet auch Sprechwünsche der anderen Mitglieder. */
@Service
class RadioDuty {

    private final JdbcClient db;
    private final Memberships memberships;
    private final RadioService radio;

    RadioDuty(JdbcClient db, Memberships memberships, RadioService radio) {
        this.db = db;
        this.memberships = memberships;
        this.radio = radio;
    }

    /** @return für wen gehandelt wird: den Besitzer des Fahrzeugs, wenn der Spieler das darf, sonst den Spieler selbst */
    long ofVehicle(long userId, long vehicleId) {
        return owner(userId, db.sql("SELECT user_id FROM vehicles WHERE id = :id").param("id", vehicleId).query(Long.class).optional().orElse(userId));
    }

    long ofMessage(long userId, long messageId) {
        return owner(userId, db.sql("SELECT user_id FROM radio_messages WHERE id = :id").param("id", messageId).query(Long.class).optional().orElse(userId));
    }

    private long owner(long userId, long owner) {
        if (owner == userId) {
            return userId;
        }
        var me = memberships.of(userId).filter(m -> m.rank().has(Right.RADIO)).orElse(null);
        if (me == null || memberships.of(owner).filter(m -> m.allianceId() == me.allianceId()).isEmpty()) {
            // Wie bei jedem fremden Fahrzeug: Der Aufruf findet es nicht.
            return userId;
        }
        if (!db.sql("SELECT coalesce((settings_json ->> 'leaderRadio')::boolean, true) FROM users WHERE id = :id").param("id", owner).query(Boolean.class).single()) {
            throw ApiException.forbidden("Dieses Mitglied beantwortet seine Sprechwünsche selbst.");
        }
        return owner;
    }

    /** Der Besitzer sieht im Funk, wer sich gekümmert hat. */
    void note(SessionUser user, long owner, long vehicleId) {
        if (owner != user.id()) {
            String name = db.sql("SELECT name FROM users WHERE id = :id").param("id", user.id()).query(String.class).single();
            radio.talk(owner, vehicleId, null, "Beantwortet von " + name + " aus deinem Verbund.", true);
        }
    }
}
