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
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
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

    /** Eigenes Konto, wie es der Client sieht. */
    public record Profile(long id, String name, Role role, long credits, long premiumCurrency, int gameSpeed,
                          Settings settings) {
    }

    /**
     * Persönliche Einstellungen.
     *
     * @param maxDistanceKm    größte Fahrstrecke freier Fahrzeuge im Einsatzfenster
     * @param maxAirDistanceKm dasselbe für Luftfahrzeuge, 0 = unbegrenzt
     * @param allianceRadio    Verbundsfunk: Meldungen der anderen Mitglieder mithören
     */
    public record Settings(Integer maxDistanceKm, Integer maxAirDistanceKm, Boolean allianceRadio) {
        private static final Set<Integer> DISTANCES = Set.of(1, 5, 10, 20, 40, 50, 100, 200, 300, 400);
        private static final Set<Integer> AIR_DISTANCES = Set.of(0, 50, 100, 200, 500, 1000);

        /** Fehlende oder unzulässige Werte (z. B. aus älteren Versionen) werden zu Vorgaben. */
        public Settings {
            maxDistanceKm = maxDistanceKm != null && DISTANCES.contains(maxDistanceKm) ? maxDistanceKm : 50;
            maxAirDistanceKm = maxAirDistanceKm != null && AIR_DISTANCES.contains(maxAirDistanceKm)
                    ? maxAirDistanceKm : 0;
            allianceRadio = allianceRadio == null || allianceRadio;
        }
    }

    public record Login(long id, Role role, int sessionVersion, String passwordHash, Instant bannedUntil) {
    }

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
            id = db.sql("INSERT INTO users (name, email, password_hash, role) VALUES (:name, :email, :hash, :role) "
                            + "RETURNING id")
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

    /** Falsch, wenn das Konto fehlt, gesperrt ist oder Passwort bzw. Rolle seit der Anmeldung geändert wurden. */
    boolean isSessionValid(SessionUser user) {
        return db.sql("SELECT session_version = :version AND (banned_until IS NULL OR banned_until < now()) "
                        + "FROM users WHERE id = :id")
                .param("version", user.version()).param("id", user.id()).query(Boolean.class).optional().orElse(false);
    }

    public Optional<Login> findLogin(String nameOrEmail) {
        return db.sql("SELECT id, role, session_version, password_hash, banned_until FROM users "
                        + "WHERE lower(name) = lower(:login) OR lower(email) = lower(:login)")
                .param("login", nameOrEmail.trim())
                .query((rs, i) -> new Login(rs.getLong(1), Role.valueOf(rs.getString(2)), rs.getInt(3),
                        rs.getString(4), Sql.instant(rs, "banned_until"))).optional();
    }

    public Profile profile(long id) {
        return db.sql("SELECT id, name, role, credits, premium_currency, game_speed, settings_json FROM users WHERE id = :id")
                .param("id", id).query((rs, i) -> new Profile(rs.getLong(1), rs.getString(2),
                        Role.valueOf(rs.getString(3)), rs.getLong(4), rs.getLong(5), rs.getInt(6),
                        json.read(rs.getString(7), Settings.class))).optional()
                .orElseThrow(() -> ApiException.notFound("Konto nicht gefunden."));
    }

    @Transactional
    public void setGameSpeed(long id, int speed) {
        int changed = db.sql("UPDATE users SET game_speed = :speed WHERE id = :id AND game_speed <> :speed")
                .param("speed", speed).param("id", id).update();
        if (changed > 0) {
            events.publishEvent(new SettingsChanged(id));
        }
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
            db.sql("UPDATE users SET last_seen = :now WHERE id IN (:ids)")
                    .param("now", ts(Sql.now())).param("ids", ids).update();
        }
    }
}
