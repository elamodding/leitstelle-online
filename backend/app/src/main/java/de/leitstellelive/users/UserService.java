package de.leitstellelive.users;

import static de.leitstellelive.core.Sql.ts;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.ProfileChanged;
import de.leitstellelive.core.GameEvents.PaceChanged;
import de.leitstellelive.core.GameEvents.SettingsChanged;
import de.leitstellelive.core.GameEvents.UserRegistered;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    /**
     * Eigenes Konto, wie es der Client sieht.
     *
     * @param rankPoints Punkte für den Rang
     * @param practice   übt gerade in der Übungsstadt, danach verschwindet alles wieder
     */
    public record Profile(long id, String name, Role role, long credits, long rankPoints, double gameSpeed,
                          Tempo tempo, Settings settings, boolean practice) {
    }

    /**
     * Wie schnell es im Spiel zugeht, neben der Häufigkeit neuer Einsätze.
     *
     * @param work       Arbeitstempo am Einsatzort, 1 = normal
     * @param maxWaiting so viele eigene Einsätze dürfen unbearbeitet warten, bis keine neuen mehr kommen, 0 = unbegrenzt
     * @param pauseAway  keine neuen Einsätze, sobald der Spieler nicht mehr im Spiel ist
     */
    public record Tempo(double work, int maxWaiting, boolean pauseAway) {
    }

    /** Wählbare Häufigkeiten neuer Einsätze, 0 = Pause. Das Frontend kennt sie auch ({@code lib/tempo.ts}). */
    private static final Set<Double> SPEEDS = Set.of(0.0, 0.25, 0.5, 0.75, 1.0, 1.5, 2.0, 3.0, 5.0, 10.0);
    private static final Set<Double> WORK_TEMPOS = Set.of(0.5, 0.75, 1.0, 1.5, 2.0, 3.0, 5.0);

    /**
     * Persönliche Einstellungen.
     *
     * @param maxDistanceKm    größte Fahrstrecke freier Bodenfahrzeuge im Einsatzfenster, 250 = alle
     * @param allianceRadio    Verbundsfunk: Meldungen der anderen Mitglieder mithören
     * @param callsignScheme   Bundesland, dessen Funkrufnamen neue Fahrzeuge bekommen, leer = nach Lage der Wache
     * @param calls            welche Einsätze als Notruf eingehen, den der Spieler selbst abfragt
     * @param situationReports jeder Einsatz meldet sich mit Sprechwunsch zur Lage, nicht nur Transporte
     * @param foreignDesigns   Symbole, Banner und Fahrzeugbilder der anderen Verbundsmitglieder zeigen
     * @param tutorial         die Einführung für neue Spieler läuft
     * @param learning         die Lektionen nach dem ersten Einsatz werden angeboten
     * @param lessons          Schlüssel der erledigten Lektionen
     * @param setup            die Fragen zur Spielweise stehen noch aus, sie kommen vor der Einführung
     * @param autoTransport    Leichtverletzte bringt die Besatzung ohne Sprechwunsch ins nächste passende Krankenhaus
     * @param simple           einfache Ansicht, die nur das Nötigste für die ersten Einsätze zeigt
     * @param layout           eigene Anordnung der Fenster, {@code null} für die Vorgabe. Fehlt sie beim Speichern, bleibt die bisherige
     */
    public record Settings(Integer maxDistanceKm, Boolean allianceRadio,
                           String callsignScheme, Calls calls, Boolean situationReports, Boolean tutorial,
                           Boolean setup, Boolean foreignDesigns, Boolean learning, List<String> lessons,
                           Boolean autoTransport, Boolean simple, WindowLayout layout) {
        private static final int MAX_DISTANCE = 250;
        private static final int MAX_LESSONS = 30;
        private static final Set<Integer> DISTANCES = Set.of(1, 5, 10, 20, 40, 50, 100, 200, MAX_DISTANCE);

        /** Fehlende oder unzulässige Werte (z. B. aus älteren Versionen) werden zu Vorgaben. */
        public Settings {
            // Vor 0.21.0 ging es bis 400 km.
            maxDistanceKm = maxDistanceKm == null ? 50 : Math.min(maxDistanceKm, MAX_DISTANCE);
            maxDistanceKm = DISTANCES.contains(maxDistanceKm) ? maxDistanceKm : 50;
            allianceRadio = allianceRadio == null || allianceRadio;
            calls = calls == null ? Calls.SOME : calls;
            situationReports = situationReports != null && situationReports;
            setup = setup != null && setup;
            foreignDesigns = foreignDesigns == null || foreignDesigns;
            autoTransport = autoTransport != null && autoTransport;
            simple = simple != null && simple;
            tutorial = tutorial != null && tutorial;
            learning = learning != null && learning;
            lessons = lessons == null ? List.of() : lessons.stream().filter(l -> l != null && l.matches("[a-z]{2,20}")).distinct()
                    .limit(MAX_LESSONS).toList();
            callsignScheme = callsignScheme != null && callsignScheme.matches("[A-Z]{2}") ? callsignScheme : "";
        }
    }

    /** Notrufannahme: keine, der im Admin-Bereich festgelegte Anteil oder jeder Einsatz mit Meldebild. */
    public enum Calls { NONE, SOME, ALL }

    public record Login(long id, Role role, int sessionVersion, String passwordHash, Instant bannedUntil,
                        String banReason) {
    }

    /** Geheimnis der Authenticator-App, {@code null} vor der Einrichtung, und das zuletzt benutzte Zeitfenster. */
    public record SecondFactor(String secret, long step) {
    }

    /** Ende einer Sperre ohne Ablauf. */
    public static final Instant FOREVER = Instant.parse("9999-01-01T00:00:00Z");

    private final JdbcClient db;
    private final PasswordEncoder passwords;
    private final EconomyService economy;
    private final GameSettings settings;
    private final ApplicationEventPublisher events;
    private final Json json;

    public UserService(JdbcClient db, PasswordEncoder passwords, EconomyService economy, GameSettings settings,
                       ApplicationEventPublisher events, Json json) {
        this.db = db;
        this.passwords = passwords;
        this.economy = economy;
        this.settings = settings;
        this.events = events;
        this.json = json;
    }

    @Transactional
    public SessionUser register(String name, String email, String password, Role role) {
        long id;
        try {
            id = db.sql("INSERT INTO users (name, email, password_hash, role, settings_json) "
                            + "VALUES (:name, :email, :hash, :role, '{\"tutorial\": true, \"setup\": true, \"learning\": true, "
                            + "\"simple\": true}') RETURNING id")
                    .param("name", name.trim()).param("email", email.trim())
                    .param("hash", passwords.encode(password)).param("role", role.name())
                    .query(Long.class).single();
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("Name oder E-Mail-Adresse ist bereits vergeben.");
        }
        economy.book(id, settings.getLong("economy.startCredits"), "Startkapital", null, null);
        events.publishEvent(new UserRegistered(id));
        return new SessionUser(id, role, 0);
    }

    /** Setzt für ein vorhandenes Konto Rolle und Passwort (nur Kommandozeile). */
    @Transactional
    public boolean promote(String name, String email, String password, Role role) {
        return db.sql("UPDATE users SET password_hash = :hash, role = :role, session_version = session_version + 1 "
                        + "WHERE lower(name) = lower(:name) AND lower(email) = lower(:email)")
                .param("hash", passwords.encode(password)).param("role", role.name())
                .param("name", name.trim()).param("email", email.trim()).update() > 0;
    }

    /** Setzt nur das Passwort und beendet alle Sitzungen des Kontos (nur Kommandozeile). */
    @Transactional
    public boolean resetPassword(String name, String password) {
        return db.sql("UPDATE users SET password_hash = :hash, session_version = session_version + 1 "
                        + "WHERE lower(name) = lower(:name)")
                .param("hash", passwords.encode(password)).param("name", name.trim()).update() > 0;
    }

    @Transactional
    public void setRole(long id, Role role) {
        db.sql("UPDATE users SET role = :role, session_version = session_version + 1 WHERE id = :id")
                .param("role", role.name()).param("id", id).update();
    }

    /** Neues Passwort durch das Team, beendet alle Sitzungen. */
    @Transactional
    public void setPassword(long id, String password) {
        db.sql("UPDATE users SET password_hash = :hash, session_version = session_version + 1 WHERE id = :id")
                .param("hash", passwords.encode(password)).param("id", id).update();
    }

    public boolean isPassword(long id, String password) {
        return passwords.matches(password, db.sql("SELECT password_hash FROM users WHERE id = :id").param("id", id)
                .query(String.class).single());
    }

    public SecondFactor secondFactor(long id) {
        return db.sql("SELECT totp_secret, totp_step FROM users WHERE id = :id").param("id", id)
                .query((rs, i) -> new SecondFactor(rs.getString(1), rs.getLong(2))).single();
    }

    /** Verbraucht ein Zeitfenster. Falsch, wenn es schon benutzt oder inzwischen eine andere App eingerichtet wurde. */
    @Transactional
    public boolean useSecondFactor(long id, String secret, long step) {
        return db.sql("UPDATE users SET totp_secret = :secret, totp_step = :step "
                        + "WHERE id = :id AND totp_step < :step AND coalesce(totp_secret, :secret) = :secret")
                .param("secret", secret).param("step", step).param("id", id).update() == 1;
    }

    @Transactional
    public void resetSecondFactor(long id) {
        db.sql("UPDATE users SET totp_secret = NULL, session_version = session_version + 1 WHERE id = :id")
                .param("id", id).update();
    }

    /** Wie {@link #resetSecondFactor(long)}, nach Namen (nur Kommandozeile). */
    @Transactional
    public boolean resetSecondFactor(String name) {
        return db.sql("UPDATE users SET totp_secret = NULL, session_version = session_version + 1 "
                        + "WHERE lower(name) = lower(:name)").param("name", name.trim()).update() > 0;
    }

    /** Falsch, wenn das Konto fehlt, gesperrt ist oder Passwort bzw. Rolle seit der Anmeldung geändert wurden. */
    boolean isSessionValid(SessionUser user) {
        return db.sql("SELECT session_version = :version AND (banned_until IS NULL OR banned_until < now()) "
                        + "FROM users WHERE id = :id")
                .param("version", user.version()).param("id", user.id()).query(Boolean.class).optional().orElse(false);
    }

    public Optional<Login> findLogin(String nameOrEmail) {
        return db.sql("SELECT id, role, session_version, password_hash, banned_until, ban_reason FROM users "
                        + "WHERE lower(name) = lower(:login) OR lower(email) = lower(:login)")
                .param("login", nameOrEmail.trim())
                .query((rs, i) -> new Login(rs.getLong(1), Role.valueOf(rs.getString(2)), rs.getInt(3),
                        rs.getString(4), Sql.instant(rs, "banned_until"), rs.getString(6))).optional();
    }

    public Profile profile(long id) {
        return db.sql("SELECT id, name, role, credits, rank_points, game_speed, settings_json, work_tempo, max_waiting, "
                        + "pause_away, practice_json IS NOT NULL FROM users WHERE id = :id")
                .param("id", id).query((rs, i) -> new Profile(rs.getLong(1), rs.getString(2),
                        Role.valueOf(rs.getString(3)), rs.getLong(4), rs.getLong(5), rs.getDouble(6),
                        new Tempo(rs.getDouble(8), rs.getInt(9), rs.getBoolean(10)),
                        json.read(rs.getString(7), Settings.class), rs.getBoolean(11))).optional()
                .orElseThrow(() -> ApiException.notFound("Konto nicht gefunden."));
    }

    @Transactional
    public void setGameSpeed(long id, double speed) {
        check(SPEEDS, speed, "game.maxSpeed");
        int changed = db.sql("UPDATE users SET game_speed = :speed WHERE id = :id AND game_speed <> :speed")
                .param("speed", speed).param("id", id).update();
        if (changed > 0) {
            events.publishEvent(new SettingsChanged(id));
        }
    }

    @Transactional
    public void setTempo(long id, double speed, Tempo tempo) {
        Profile profile = profile(id);
        Tempo before = profile.tempo;
        // Was schon gewählt war, darf bleiben, auch wenn die Grenze inzwischen niedriger liegt.
        if (tempo.work != before.work) {
            check(WORK_TEMPOS, tempo.work, "game.maxWorkSpeed");
        }
        if (speed != profile.gameSpeed) {
            check(SPEEDS, speed, "game.maxSpeed");
        }
        db.sql("UPDATE users SET game_speed = :speed, work_tempo = :work, max_waiting = :waiting, pause_away = :away WHERE id = :id")
                .param("speed", speed).param("work", tempo.work).param("waiting", tempo.maxWaiting)
                .param("away", tempo.pauseAway).param("id", id).update();
        events.publishEvent(new SettingsChanged(id));
        if (tempo.work != before.work) {
            events.publishEvent(new PaceChanged(id));
        }
    }

    private void check(Set<Double> allowed, double value, String limit) {
        if (!allowed.contains(value)) {
            throw ApiException.badRequest("Ungültige Geschwindigkeit.");
        }
        if (value > settings.getDouble(limit)) {
            throw ApiException.conflict("Diese Geschwindigkeit ist zurzeit nicht erlaubt.");
        }
    }

    /** Arbeitstempo am Einsatzort: das des Servers mal das gewählte, begrenzt auf das erlaubte. */
    public double workTempo(long id) {
        double chosen = db.sql("SELECT work_tempo FROM users WHERE id = :id").param("id", id).query(Double.class).optional().orElse(1.0);
        return serverWorkTempo() * Math.min(chosen, settings.getDouble("game.maxWorkSpeed"));
    }

    public double serverWorkTempo() {
        return settings.getDouble("missions.workFactor");
    }

    /** Wünscht dieser Spieler zu jedem Einsatz eine Lagemeldung per Sprechwunsch? */
    public boolean wantsSituationReports(long id) {
        return db.sql("SELECT coalesce((settings_json ->> 'situationReports')::boolean, false) FROM users WHERE id = :id")
                .param("id", id).query(Boolean.class).optional().orElse(false);
    }

    /** Ist dieser Spieler gerade in der Übungsstadt? */
    public boolean isPracticing(long id) {
        return db.sql("SELECT practice_json IS NOT NULL FROM users WHERE id = :id").param("id", id).query(Boolean.class)
                .optional().orElse(false);
    }

    /** Verteilt die Besatzung Leichtverletzte selbst? */
    public boolean distributesLightlyInjured(long id) {
        return db.sql("SELECT coalesce((settings_json ->> 'autoTransport')::boolean, false) FROM users WHERE id = :id")
                .param("id", id).query(Boolean.class).optional().orElse(false);
    }

    @Transactional
    public void saveSettings(long id, Settings value) {
        // Zusammenführen statt ersetzen, damit andere Einstellungen erhalten bleiben.
        db.sql("UPDATE users SET settings_json = settings_json || :value::jsonb WHERE id = :id")
                .param("value", json.write(value)).param("id", id).update();
        events.publishEvent(new ProfileChanged(id));
    }

    /** Konten, deren Sitzungen gültig sein können: vorhanden und nicht gesperrt, mit aktuellem Sitzungsstand. */
    public Map<Long, Integer> sessionVersions(Collection<Long> ids) {
        Map<Long, Integer> result = new HashMap<>();
        if (!ids.isEmpty()) {
            db.sql("SELECT id, session_version FROM users WHERE id IN (:ids) "
                            + "AND (banned_until IS NULL OR banned_until < now())")
                    .param("ids", ids).query(rs -> {
                        result.put(rs.getLong(1), rs.getInt(2));
                    });
        }
        return result;
    }

    public void touch(Collection<Long> ids) {
        if (!ids.isEmpty()) {
            // Gerade gesperrte Konten kommen in der nächsten Minute dran, statt mit einer Auszahlung zu verklemmen.
            db.sql("UPDATE users SET last_seen = :now WHERE id IN (SELECT id FROM users WHERE id IN (:ids) "
                            + "ORDER BY id FOR NO KEY UPDATE SKIP LOCKED)")
                    .param("now", ts(Sql.now())).param("ids", ids).update();
        }
    }
}
