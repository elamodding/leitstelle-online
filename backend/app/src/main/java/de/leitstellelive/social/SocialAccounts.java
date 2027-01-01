package de.leitstellelive.social;

import de.leitstellelive.alliances.AllianceService;
import de.leitstellelive.alliances.Memberships;
import de.leitstellelive.buildings.DutyService;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.ProfileChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.staff.PersonnelService;
import de.leitstellelive.staff.ShiftService;
import de.leitstellelive.users.InboxService;
import de.leitstellelive.users.Role;
import de.leitstellelive.users.SessionUser;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Konten für Videos und Bilder. Sie zahlen nie, gehören keinem Verbund an und zählen in keiner Statistik.
 *
 * <p>In einer temporären Sitzung spielen sie mit den Wachen eines anderen Kontos. Dafür entsteht ein verstecktes Konto mit einer Kopie. Das
 * Original wird dabei nur gelesen, es bekommt allein eine Nachricht ins Postfach. Am Ende verschwindet die Kopie mit allem, was in ihr geschah.
 */
@Service
public class SocialAccounts {

    /** Auswählbares Konto. */
    public record Source(long id, String name, int buildings, int vehicles) {
    }

    private static final Logger log = LoggerFactory.getLogger(SocialAccounts.class);
    /** Ohne Verbindung endet eine Sitzung von selbst, etwa nach dem Abmelden oder wenn der Browser zu ist. */
    private static final Duration AWAY = Duration.ofMinutes(20);

    private static final String MESSAGE = "Deine Wachen sind im Video";

    private final JdbcClient db;
    private final GameSettings settings;
    private final AllianceService alliances;
    private final Memberships memberships;
    private final PersonnelService personnel;
    private final DutyService duties;
    private final ShiftService shifts;
    private final InboxService inbox;
    private final ApplicationEventPublisher events;
    private final TransactionTemplate tx;

    SocialAccounts(JdbcClient db, GameSettings settings, AllianceService alliances, Memberships memberships, PersonnelService personnel, DutyService duties,
                   ShiftService shifts, InboxService inbox, ApplicationEventPublisher events, TransactionTemplate tx) {
        this.db = db;
        this.settings = settings;
        this.alliances = alliances;
        this.memberships = memberships;
        this.personnel = personnel;
        this.duties = duties;
        this.shifts = shifts;
        this.inbox = inbox;
        this.events = events;
        this.tx = tx;
    }

    @Transactional
    public void mark(long userId, boolean social) {
        if (db.sql("SELECT session_owner_id IS NOT NULL FROM users WHERE id = :id").param("id", userId).query(Boolean.class).single()) {
            throw ApiException.conflict("Das ist nur die Kopie einer temporären Sitzung.");
        }
        if (social) {
            if (db.sql("SELECT practice_json IS NOT NULL FROM users WHERE id = :id").param("id", userId).query(Boolean.class).single()) {
                throw ApiException.conflict("Dieser Account ist gerade in der Übungsstadt. Das geht erst danach.");
            }
            alliances.leaveForSocial(userId);
        } else {
            close(userId);
        }
        db.sql("UPDATE users SET social = :social WHERE id = :id").param("social", social).param("id", userId).update();
        // Ein Beitritt sperrt erst den Verbund, dann das Konto. Kam gerade noch einer dazwischen, steht er jetzt fest.
        if (social && memberships.of(userId).isPresent()) {
            throw ApiException.conflict("Dieser Account ist gerade einem Verbund beigetreten. Versuche es noch einmal.");
        }
        events.publishEvent(new ProfileChanged(userId));
    }

    private void requireSocial(long userId) {
        if (!db.sql("SELECT social FROM users WHERE id = :id").param("id", userId).query(Boolean.class).optional().orElse(false)) {
            throw ApiException.forbidden("Das können nur Social-Media-Accounts.");
        }
    }

    /** Konten mit Wachen, deren Name den Text enthält, die größten zuerst. */
    public List<Source> sources(long userId, String query) {
        requireSocial(userId);
        return db.sql("""
                        SELECT u.id, u.name, b.n AS buildings, (SELECT count(*) FROM vehicles v WHERE v.user_id = u.id) AS vehicles
                        FROM users u JOIN (SELECT user_id, count(*) AS n FROM buildings WHERE user_id IS NOT NULL GROUP BY user_id) b ON b.user_id = u.id
                        WHERE NOT u.social AND u.practice_json IS NULL AND strpos(lower(u.name), :query) > 0
                        ORDER BY buildings DESC, lower(u.name) LIMIT 20""").param("query", query.trim().toLowerCase())
                .query(Source.class).list();
    }

    /** Beginnt eine Sitzung, eine laufende endet vorher. @return womit sich der Browser jetzt anmeldet */
    public SessionUser open(long userId, long sourceId) {
        requireSocial(userId);
        tx.executeWithoutResult(status -> close(userId));
        return tx.execute(status -> copy(userId, sourceId));
    }

    private SessionUser copy(long userId, long sourceId) {
        record Owner(String name, int version, boolean social) {
        }
        Owner owner = db.sql("SELECT name, session_version, social FROM users WHERE id = :id FOR UPDATE").param("id", userId)
                .query((rs, i) -> new Owner(rs.getString(1), rs.getInt(2), rs.getBoolean(3))).single();
        if (!owner.social) {
            throw ApiException.forbidden("Das können nur Social-Media-Accounts.");
        }
        if (db.sql("SELECT EXISTS (SELECT 1 FROM users WHERE session_owner_id = :id)").param("id", userId).query(Boolean.class).single()) {
            throw ApiException.conflict("Gerade beginnt schon eine Sitzung.");
        }
        Instant until = Sql.now().plus(Duration.ofMinutes(settings.getLong("social.sessionMinutes")));
        // Name und Kennwort passen zu keiner Anmeldung. Einstellungen kommen vom Social-Media-Konto, Rang und Wachen vom anderen.
        long copy = db.sql("""
                        INSERT INTO users (name, password_hash, role, social, session_owner_id, session_name, session_until, session_version, credits,
                            rank_points, rank_rewarded, game_speed, max_open, pause_away, settings_json, last_seen, discord_reminded_at, muted_until)
                        SELECT '~' || o.id, '', 'PLAYER', true, o.id, s.name, :until, o.session_version, greatest(s.credits, 0),
                            s.rank_points, greatest(s.rank_points, s.rank_rewarded), o.game_speed, o.max_open, o.pause_away,
                            coalesce(o.settings_json, '{}') || '{"tutorial": false, "setup": false, "learning": false, "simple": false}', now(), now(), o.muted_until
                        FROM users o, users s WHERE o.id = :owner AND s.id = :source AND NOT s.social AND s.practice_json IS NULL
                            AND EXISTS (SELECT 1 FROM buildings b WHERE b.user_id = s.id)
                        ON CONFLICT DO NOTHING RETURNING id""")
                .param("until", Sql.ts(until)).param("owner", userId).param("source", sourceId).query(Long.class).optional()
                .orElseThrow(() -> ApiException.conflict("Dieser Account lässt sich nicht benutzen. Er braucht mindestens eine Wache."));

        // Angefangene Neubauten fehlen in der Kopie, laufende Ausbauten bleiben auf dem Stand davor.
        db.sql("""
                        CREATE TEMP TABLE copied_buildings ON COMMIT DROP AS
                        SELECT b.id AS old, nextval(pg_get_serial_sequence('buildings', 'id')) AS id FROM buildings b
                        WHERE b.user_id = CAST(%d AS bigint) AND NOT EXISTS (SELECT 1 FROM constructions c WHERE c.building_id = b.id AND c.kind = 'BUILDING')"""
                .formatted(sourceId)).update();
        db.sql("""
                        CREATE TEMP TABLE copied_vehicles ON COMMIT DROP AS
                        SELECT v.id AS old, nextval(pg_get_serial_sequence('vehicles', 'id')) AS id,
                            v.status IN (2, 6) AND v.staging_id IS NULL AND v.unavailable_until IS NULL AND NOT v.doctor_pickup AND NOT v.doctor_aboard AND v.doctor_due IS NULL
                                AND NOT EXISTS (SELECT 1 FROM refits r WHERE r.vehicle_id = v.id) AND NOT EXISTS (SELECT 1 FROM restocks r WHERE r.vehicle_id = v.id)
                                AND NOT v.school_trip AND v.course_id IS NULL AND NOT EXISTS (SELECT 1 FROM personnel p WHERE p.vehicle_id = v.id
                                    AND (p.course_id IS NOT NULL OR p.trip_vehicle_id IS NOT NULL)) AS settled
                        FROM vehicles v JOIN copied_buildings b ON b.old = v.building_id WHERE v.user_id = CAST(%d AS bigint)""".formatted(sourceId)).update();
        db.sql("""
                        INSERT INTO buildings (id, user_id, type_id, name, place, geom, level, extensions_json, staffed, volunteer, volunteer_changed_at,
                            bonus_slots, homes_json, duty_seed, specialization, control_kind, control_rules, radio_number, center_id)
                        SELECT c.id, :copy, b.type_id, b.name, b.place, b.geom, b.level, b.extensions_json, b.staffed, b.volunteer, b.volunteer_changed_at,
                            b.bonus_slots, b.homes_json, b.duty_seed, b.specialization, b.control_kind, b.control_rules, b.radio_number,
                            (SELECT x.id FROM copied_buildings x WHERE x.old = b.center_id)
                        FROM copied_buildings c JOIN buildings b ON b.id = c.old""").param("copy", copy).update();
        db.sql("""
                        INSERT INTO dispatchers (building_id, name, hired_at, trained_at, shift_day, handled, experience, focus, focus_until, shift, lead)
                        SELECT c.id, d.name, d.hired_at, d.trained_at, d.shift_day, d.handled, d.experience, d.focus, d.focus_until, d.shift, d.lead
                        FROM copied_buildings c JOIN dispatchers d ON d.building_id = c.old""").update();
        // Was gerade unterwegs ist, steht in der Kopie auf der Wache.
        db.sql("""
                        INSERT INTO vehicles (id, user_id, building_id, type_id, callsign, callsign_own, crew, status, geom, crew_trainings_json, out_of_service,
                            bought_at, duty_json, air_horn, drone, standby, refits_json, reserve)
                        SELECT c.id, :copy, b.id, v.type_id, v.callsign, v.callsign_own, v.crew, CASE WHEN c.settled THEN v.status ELSE 2 END, s.geom, v.crew_trainings_json,
                            v.out_of_service, v.bought_at, v.duty_json, v.air_horn, v.drone, v.standby, v.refits_json, v.reserve
                        FROM copied_vehicles c JOIN vehicles v ON v.id = c.old JOIN copied_buildings b ON b.old = v.building_id
                            JOIN buildings s ON s.id = v.building_id""").param("copy", copy).update();
        db.sql("UPDATE vehicles n SET partner_id = p.id FROM copied_vehicles c JOIN vehicles v ON v.id = c.old JOIN copied_vehicles p ON p.old = v.partner_id "
                + "WHERE n.id = c.id").update();
        db.sql("""
                        INSERT INTO personnel (user_id, building_id, vehicle_id, name, trainings_json, start_age, hired_at, missions)
                        SELECT :copy, b.id, c.id, p.name, p.trainings_json, p.start_age, p.hired_at, p.missions FROM personnel p JOIN copied_buildings b ON b.old = p.building_id
                            LEFT JOIN copied_vehicles c ON c.old = p.vehicle_id WHERE p.user_id = :source ORDER BY p.id""")
                .param("copy", copy).param("source", sourceId).update();
        db.sql("""
                        INSERT INTO equipment (user_id, building_id, type_id, vehicle_id)
                        SELECT :copy, b.id, e.type_id, c.id FROM equipment e JOIN copied_buildings b ON b.old = e.building_id
                            LEFT JOIN copied_vehicles c ON c.old = e.vehicle_id WHERE e.user_id = :source ORDER BY e.id""")
                .param("copy", copy).param("source", sourceId).update();
        // Die Kopie hat eigene Wachen, deshalb bekommt jeder Eintrag die passende.
        db.sql("""
                        INSERT INTO aao_presets (user_id, name, hotkey, color, requirements_json, folder, words, orgs, fill_up, direct, sort)
                        SELECT :copy, name, hotkey, color, coalesce((SELECT jsonb_agg(CASE WHEN b.id IS NULL THEN i.item - 'buildingId'
                                ELSE i.item || jsonb_build_object('buildingId', b.id) END ORDER BY i.pos)
                                FROM jsonb_array_elements(requirements_json) WITH ORDINALITY i(item, pos)
                                LEFT JOIN copied_buildings b ON b.old = (i.item ->> 'buildingId')::bigint), '[]'), folder, words, orgs, fill_up, false, sort
                        FROM aao_presets WHERE user_id = :source ORDER BY id""").param("copy", copy).param("source", sourceId).update();
        db.sql("INSERT INTO user_graphics (user_id, pack_id, blocked) SELECT :copy, pack_id, blocked FROM user_graphics WHERE user_id = :source")
                .param("copy", copy).param("source", sourceId).update();
        // Das gewählte Soundpack gilt je Konto. In der Kopie hört man es mit.
        db.sql("INSERT INTO user_sounds (user_id, pack_id) SELECT :copy, pack_id FROM user_sounds WHERE user_id = :source")
                .param("copy", copy).param("source", sourceId).update();
        db.sql("INSERT INTO building_graphics (building_id, pack_id, icon_id, banner_id) SELECT c.id, g.pack_id, g.icon_id, g.banner_id "
                + "FROM copied_buildings c JOIN building_graphics g ON g.building_id = c.old").update();

        db.sql("SELECT id FROM copied_vehicles WHERE NOT settled ORDER BY id").query(Long.class).list().forEach(personnel::refresh);
        db.sql("SELECT id FROM buildings WHERE user_id = :copy AND volunteer ORDER BY id").param("copy", copy).query(Long.class).list()
                .forEach(duties::plan);
        db.sql("SELECT id FROM vehicles WHERE user_id = :copy AND duty_json IS NOT NULL ORDER BY id").param("copy", copy).query(Long.class).list()
                .forEach(shifts::plan);
        // Wer mehrmals kurz nacheinander beginnt, füllt dem anderen nicht das Postfach.
        if (db.sql("SELECT EXISTS (SELECT 1 FROM inbox_messages WHERE user_id = :id AND title = :title AND created_at > now() - interval '1 hour')")
                .param("id", sourceId).param("title", MESSAGE).query(Boolean.class).single()) {
            return new SessionUser(copy, Role.PLAYER, owner.version, userId);
        }
        inbox.send(sourceId, MESSAGE, "Der Social-Media-Account „" + owner.name + "“ spielt gerade mit einer Kopie deiner Wachen, "
                + "zum Beispiel für ein Video.\n\nDeinem Account passiert dabei nichts: Credits, Rang, Gebäude, Fahrzeuge und Einsätze bleiben genau so, "
                + "wie sie sind. Die Kopie wird danach gelöscht.");
        return new SessionUser(copy, Role.PLAYER, owner.version, userId);
    }

    /** Beendet die Sitzung dieses Social-Media-Kontos und löscht die Kopie. */
    @Transactional
    public void close(long userId) {
        db.sql("SELECT id FROM users WHERE session_owner_id = :owner").param("owner", userId).query(Long.class).optional().ifPresent(copy -> {
            // Erst Einsätze, dann Gebäude, dann das Konto, wie beim Alarmieren und Bauen.
            db.sql("SELECT id FROM missions WHERE user_id = :id ORDER BY id FOR UPDATE").param("id", copy).query(Long.class).list();
            // Wer gerade Fahrzeuge in einen Bereitstellungsraum schickt, sperrt erst den Raum, dann die Wachen.
            db.sql("SELECT id FROM staging_areas WHERE user_id = :id ORDER BY id FOR UPDATE").param("id", copy).query(Long.class).list();
            db.sql("SELECT id FROM buildings WHERE user_id = :id ORDER BY id FOR UPDATE").param("id", copy).query(Long.class).list();
            db.sql("DELETE FROM users WHERE id = :id AND session_owner_id IS NOT NULL").param("id", copy).update();
        });
    }

    /** Räumt auf, was abgelaufen oder verlassen ist und wessen Social-Media-Konto gesperrt, umgestellt oder neu angemeldet wurde. */
    @Scheduled(fixedDelay = 30_000)
    public void sweep() {
        for (long owner : db.sql("SELECT c.session_owner_id FROM users c JOIN users o ON o.id = c.session_owner_id WHERE c.session_until < now() "
                        + "OR c.last_seen < :away OR NOT o.social OR o.session_version <> c.session_version OR o.banned_until > now()")
                .param("away", Sql.ts(Sql.now().minus(AWAY))).query(Long.class).list()) {
            try {
                tx.executeWithoutResult(status -> close(owner));
            } catch (RuntimeException e) {
                // Der nächste Durchlauf versucht es noch einmal.
                log.warn("Temporäre Sitzung von Konto {} ließ sich nicht beenden", owner, e);
            }
        }
    }
}
