package de.leitstellelive.users;

import static de.leitstellelive.core.Sql.ts;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.ProfileChanged;
import de.leitstellelive.core.GameEvents.SettingsChanged;
import de.leitstellelive.core.GameEvents.UserRegistered;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import jakarta.servlet.http.HttpSession;
import java.time.Duration;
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
     * @param social     Konto für Videos und Bilder: Geld spielt keine Rolle, und es zählt in keiner Statistik
     * @param session    läuft mit der Kopie eines anderen Kontos, sonst {@code null}
     */
    public record Profile(long id, String name, Role role, long credits, long rankPoints, double gameSpeed,
                          Tempo tempo, Settings settings, boolean practice, boolean social, Session session) {
    }

    /** @param name Konto, dessen Wachen kopiert sind */
    public record Session(String name, Instant until) {
    }

    /**
     * Bremsen für ruhiges Spielen, neben der Häufigkeit neuer Einsätze.
     *
     * @param maxOpen höchstens so viele eigene Einsätze zugleich, dann kommen keine neuen mehr, 0 = nur die Grenze der Wachen
     * @param pauseAway  keine neuen Einsätze, sobald der Spieler nicht mehr im Spiel ist
     */
    public record Tempo(int maxOpen, boolean pauseAway) {
    }

    /** Wählbare Häufigkeiten neuer Einsätze, 0 = Pause. Das Frontend kennt sie auch ({@code lib/tempo.ts}). */
    private static final Set<Double> SPEEDS = Set.of(0.0, 0.25, 0.5, 0.75, 1.0, 1.5, 2.0, 3.0, 5.0, 10.0);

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
     * @param leaderRadio      wer im Verbund das Recht dazu hat, darf die Sprechwünsche dieses Spielers beantworten
     * @param fireWatch        nach größeren Bränden bleibt ein Löschfahrzeug als Brandwache
     * @param showOnline       steht namentlich in der Liste, wer gerade spielt
     * @param simple           einfache Ansicht, die nur das Nötigste für die ersten Einsätze zeigt
     * @param layout           eigene Anordnung der Fenster, {@code null} für die Vorgabe. Fehlt sie beim Speichern, bleibt die bisherige
     */
    public record Settings(Integer maxDistanceKm, Boolean allianceRadio,
                           String callsignScheme, Calls calls, Boolean situationReports, Boolean tutorial,
                           Boolean setup, Boolean foreignDesigns, Boolean learning, List<String> lessons,
                           Boolean autoTransport, Boolean showOnline, Boolean simple, WindowLayout layout, Boolean leaderRadio,
                           Boolean fireWatch) {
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
            fireWatch = fireWatch != null && fireWatch;
            leaderRadio = leaderRadio == null || leaderRadio;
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

    private static final Duration FRESH = Duration.ofMinutes(30);
    /** Eine temporäre Sitzung gilt nur, solange es auch das Social-Media-Konto dahinter tut. Sie trägt denselben Sitzungsstand. */
    private static final String USABLE = "(u.banned_until IS NULL OR u.banned_until < now()) AND (u.session_owner_id IS NULL OR EXISTS ("
            + "SELECT 1 FROM users o WHERE o.id = u.session_owner_id AND o.social AND o.session_version = u.session_version "
            + "AND (o.banned_until IS NULL OR o.banned_until < now())))";
    private static final String LOGIN = "SELECT id, role, session_version, password_hash, banned_until, ban_reason FROM users ";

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
        return insert(name, email.trim(), passwords.encode(password), role);
    }

    private SessionUser insert(String name, String email, String hash, Role role) {
        long id;
        try {
            id = db.sql("INSERT INTO users (name, email, password_hash, role, settings_json) "
                            + "VALUES (:name, :email, :hash, :role, '{\"tutorial\": true, \"setup\": true, \"learning\": true, "
                            + "\"simple\": true}') RETURNING id")
                    .param("name", name.trim()).param("email", email, java.sql.Types.VARCHAR)
                    .param("hash", hash).param("role", role.name())
                    .query(Long.class).single();
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("Name oder E-Mail-Adresse ist bereits vergeben.");
        }
        economy.book(id, settings.getLong("economy.startCredits"), "Startkapital", null, null);
        events.publishEvent(new UserRegistered(id));
        return new SessionUser(id, role, 0);
    }

    /**
     * Neues Konto ohne Passwort für jemanden, den ein Anbieter ausgewiesen hat.
     *
     * @param email bestätigte Adresse, {@code null} ohne
     * @param bonus für die erste bestätigte Adresse gibt es später Credits
     */
    @Transactional
    public SessionUser registerExternal(String name, String email, boolean bonus) {
        if (email != null && db.sql("SELECT EXISTS (SELECT 1 FROM users WHERE lower(email) = lower(:email))").param("email", email)
                .query(Boolean.class).single()) {
            throw ApiException.conflict("Für diese E-Mail-Adresse gibt es schon ein Konto. Melde dich dort mit deinem Passwort an und verbinde es "
                    + "in den Einstellungen.");
        }
        SessionUser user = insert(name, email, "", Role.PLAYER);
        db.sql("UPDATE users SET email_verified_at = CASE WHEN email IS NOT NULL THEN now() END, email_bonus = :bonus WHERE id = :id")
                .param("bonus", bonus ? "OPEN" : null, java.sql.Types.VARCHAR).param("id", user.id()).update();
        return user;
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
        if (role != Role.PLAYER) {
            // Eine offene Bewerbung hat sich damit erledigt.
            db.sql("DELETE FROM team_applications WHERE user_id = :id AND decided_at IS NULL").param("id", id).update();
        }
    }

    /** Neues Passwort durch das Team, beendet alle Sitzungen. */
    @Transactional
    public void setPassword(long id, String password) {
        db.sql("UPDATE users SET password_hash = :hash, session_version = session_version + 1 WHERE id = :id")
                .param("hash", passwords.encode(password)).param("id", id).update();
    }

    public boolean isPassword(long id, String password) {
        String hash = db.sql("SELECT password_hash FROM users WHERE id = :id").param("id", id).query(String.class).single();
        return !hash.isEmpty() && passwords.matches(password, hash);
    }

    /**
     * Vor Änderungen am Zugang, damit eine offen gelassene Sitzung nicht reicht, um ein Konto dauerhaft zu übernehmen. Ohne Passwort zählt
     * eine frische Anmeldung beim Anbieter: Jede Anmeldung beginnt eine neue Sitzung.
     */
    void requireOwner(long id, String password, HttpSession session) {
        String hash = db.sql("SELECT password_hash FROM users WHERE id = :id").param("id", id).query(String.class).single();
        if (hash.isEmpty()) {
            if (System.currentTimeMillis() - session.getCreationTime() > FRESH.toMillis()) {
                throw ApiException.conflict("Zu deinem Schutz geht das nur kurz nach der Anmeldung. Melde dich ab, wieder an und versuche es noch einmal.");
            }
            return;
        }
        if (!passwords.matches(password == null || password.length() > 72 ? "" : password, hash)) {
            throw ApiException.badRequest("Das Passwort stimmt nicht.");
        }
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

    /** Beendet alle Anmeldungen dieses Kontos. */
    @Transactional
    public void signOut(long id) {
        db.sql("UPDATE users SET session_version = session_version + 1 WHERE id = :id").param("id", id).update();
    }

    /** Wie {@link #resetSecondFactor(long)}, nach Namen (nur Kommandozeile). */
    @Transactional
    public boolean resetSecondFactor(String name) {
        return db.sql("UPDATE users SET totp_secret = NULL, session_version = session_version + 1 "
                        + "WHERE lower(name) = lower(:name)").param("name", name.trim()).update() > 0;
    }

    /** Falsch, wenn das Konto fehlt, gesperrt ist oder Passwort bzw. Rolle seit der Anmeldung geändert wurden. */
    boolean isSessionValid(SessionUser user) {
        return db.sql("SELECT u.session_version = :version AND " + USABLE + " FROM users u WHERE u.id = :id")
                .param("version", user.version()).param("id", user.id()).query(Boolean.class).optional().orElse(false);
    }

    /** Rolle eines Kontos, wenn eine Anmeldung mit diesem Sitzungsstand noch gilt, sonst {@code null}. */
    public Role role(long id, int version) {
        Login login = db.sql(LOGIN + "WHERE id = :id").param("id", id).query(UserService::login).optional().orElse(null);
        return login == null || !isSessionValid(new SessionUser(id, login.role, version)) ? null : login.role;
    }

    public Optional<Login> findLogin(String nameOrEmail) {
        return db.sql(LOGIN + "WHERE lower(name) = lower(:login) OR lower(email) = lower(:login)")
                .param("login", nameOrEmail.trim()).query(UserService::login).optional();
    }

    public Login login(long id) {
        return db.sql(LOGIN + "WHERE id = :id").param("id", id).query(UserService::login).single();
    }

    private static Login login(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new Login(rs.getLong(1), Role.valueOf(rs.getString(2)), rs.getInt(3), rs.getString(4), Sql.instant(rs, "banned_until"), rs.getString(6));
    }

    public Profile profile(long id) {
        return db.sql("SELECT id, coalesce(session_name, name), role, credits, rank_points, game_speed, settings_json, max_open, "
                        + "pause_away, practice_json IS NOT NULL, social, session_name, session_until FROM users WHERE id = :id")
                .param("id", id).query((rs, i) -> new Profile(rs.getLong(1), rs.getString(2),
                        Role.valueOf(rs.getString(3)), rs.getLong(4), rs.getLong(5), rs.getDouble(6),
                        new Tempo(rs.getInt(8), rs.getBoolean(9)),
                        json.read(rs.getString(7), Settings.class), rs.getBoolean(10), rs.getBoolean(11),
                        rs.getString(12) == null ? null : new Session(rs.getString(12), Sql.instant(rs, "session_until")))).optional()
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
        // Was schon gewählt war, darf bleiben, auch wenn die Grenze inzwischen niedriger liegt.
        if (speed != profile(id).gameSpeed) {
            check(SPEEDS, speed, "game.maxSpeed");
        }
        db.sql("UPDATE users SET game_speed = :speed, max_open = :waiting, pause_away = :away WHERE id = :id")
                .param("speed", speed).param("waiting", tempo.maxOpen)
                .param("away", tempo.pauseAway).param("id", id).update();
        events.publishEvent(new SettingsChanged(id));
    }

    private void check(Set<Double> allowed, double value, String limit) {
        if (!allowed.contains(value)) {
            throw ApiException.badRequest("Ungültige Geschwindigkeit.");
        }
        if (value > settings.getDouble(limit)) {
            throw ApiException.conflict("Diese Geschwindigkeit ist zurzeit nicht erlaubt.");
        }
    }

    /** Arbeitstempo am Einsatzort, für alle Spieler gleich. Nur Booster ändern es. */
    public double workTempo() {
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

    /** Die Social-Media-Konten unter diesen, auch temporäre Sitzungen. */
    public Set<Long> social(Collection<Long> ids) {
        return ids.isEmpty() ? Set.of() : db.sql("SELECT id FROM users WHERE id IN (:ids) AND social").param("ids", ids).query(Long.class).set();
    }

    /** Ist das ein Social-Media-Account oder eine temporäre Sitzung von einem? */
    public boolean isSocial(long id) {
        return !social(List.of(id)).isEmpty();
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
            db.sql("SELECT u.id, u.session_version FROM users u WHERE u.id IN (:ids) AND " + USABLE)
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
