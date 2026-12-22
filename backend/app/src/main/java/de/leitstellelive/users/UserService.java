package de.leitstellelive.users;

import static de.leitstellelive.core.Sql.ts;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.SettingsChanged;
import de.leitstellelive.core.GameEvents.UserRegistered;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import java.time.Instant;
import java.util.Collection;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    /** Eigenes Konto, wie es der Client sieht. */
    public record Profile(long id, String name, Role role, long credits, long premiumCurrency, int gameSpeed) {
    }

    public record Login(long id, Role role, String passwordHash, Instant bannedUntil) {
    }

    private final JdbcClient db;
    private final PasswordEncoder passwords;
    private final EconomyService economy;
    private final GameSettings settings;
    private final ApplicationEventPublisher events;

    public UserService(JdbcClient db, PasswordEncoder passwords, EconomyService economy, GameSettings settings,
                       ApplicationEventPublisher events) {
        this.db = db;
        this.passwords = passwords;
        this.economy = economy;
        this.settings = settings;
        this.events = events;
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
        return new SessionUser(id, role);
    }

    /** Setzt für ein vorhandenes Konto Rolle und Passwort (nur Kommandozeile). */
    @Transactional
    public boolean promote(String name, String email, String password, Role role) {
        return db.sql("UPDATE users SET password_hash = :hash, role = :role "
                        + "WHERE lower(name) = lower(:name) AND lower(email) = lower(:email)")
                .param("hash", passwords.encode(password)).param("role", role.name())
                .param("name", name.trim()).param("email", email.trim()).update() > 0;
    }

    public Optional<Login> findLogin(String nameOrEmail) {
        return db.sql("SELECT id, role, password_hash, banned_until FROM users "
                        + "WHERE lower(name) = lower(:login) OR lower(email) = lower(:login)")
                .param("login", nameOrEmail.trim())
                .query((rs, i) -> new Login(rs.getLong(1), Role.valueOf(rs.getString(2)), rs.getString(3),
                        Sql.instant(rs, "banned_until"))).optional();
    }

    public Profile profile(long id) {
        return db.sql("SELECT id, name, role, credits, premium_currency, game_speed FROM users WHERE id = :id")
                .param("id", id).query((rs, i) -> new Profile(rs.getLong(1), rs.getString(2),
                        Role.valueOf(rs.getString(3)), rs.getLong(4), rs.getLong(5), rs.getInt(6))).optional()
                .orElseThrow(() -> ApiException.notFound("Konto nicht gefunden."));
    }

    @Transactional
    public void setGameSpeed(long id, int speed) {
        db.sql("UPDATE users SET game_speed = :speed WHERE id = :id").param("speed", speed).param("id", id).update();
        events.publishEvent(new SettingsChanged(id));
    }

    public void touch(Collection<Long> ids) {
        if (!ids.isEmpty()) {
            db.sql("UPDATE users SET last_seen = :now WHERE id IN (:ids)")
                    .param("now", ts(Sql.now())).param("ids", ids).update();
        }
    }
}
