package de.leitstellelive.users;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.users.IdentityProvider.Identity;
import java.util.List;
import java.util.Optional;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Welche Personen bei Discord und Google zu welchem Spielkonto gehören. */
@Service
public class ExternalLogins {

    private final JdbcClient db;
    private final UserService users;

    ExternalLogins(JdbcClient db, UserService users) {
        this.db = db;
        this.users = users;
    }

    Optional<Long> user(Identity identity) {
        return db.sql("SELECT user_id FROM external_logins WHERE provider = :provider AND subject = :subject")
                .param("provider", identity.provider()).param("subject", identity.subject()).query(Long.class).optional();
    }

    /** Anbieter, mit denen sich das Konto anmelden kann. */
    public List<String> of(long userId) {
        return db.sql("SELECT provider FROM external_logins WHERE user_id = :id ORDER BY provider").param("id", userId).query(String.class).list();
    }

    /** Neues Konto ohne Passwort. Eine vom Anbieter bestätigte Adresse gilt gleich als bestätigt. */
    @Transactional
    public SessionUser register(String name, Identity identity) {
        SessionUser user = users.registerExternal(name, identity.email(), identity.email() == null && firstTime(identity));
        add(user.id(), identity);
        return user;
    }

    private boolean firstTime(Identity identity) {
        return db.sql("INSERT INTO email_bonus_subjects (provider, subject) VALUES (:provider, :subject) ON CONFLICT DO NOTHING")
                .param("provider", identity.provider()).param("subject", identity.subject()).update() > 0;
    }

    @Transactional
    public void connect(long userId, Identity identity) {
        if (of(userId).contains(identity.provider())) {
            throw ApiException.conflict("Löse zuerst die bisherige Verbindung.");
        }
        add(userId, identity);
    }

    private void add(long userId, Identity identity) {
        try {
            db.sql("INSERT INTO external_logins (provider, subject, user_id, name) VALUES (:provider, :subject, :user, :name)")
                    .param("provider", identity.provider()).param("subject", identity.subject()).param("user", userId)
                    .param("name", identity.name()).update();
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("Damit ist schon ein anderes Spielkonto verbunden.");
        }
    }

    /** Ohne Passwort muss ein Weg ins Konto bleiben. */
    @Transactional
    public void disconnect(long userId, String provider) {
        boolean password = !db.sql("SELECT password_hash FROM users WHERE id = :id FOR UPDATE").param("id", userId).query(String.class).single().isEmpty();
        if (!password && of(userId).size() < 2) {
            throw ApiException.conflict("Sonst kommst du nicht mehr in dein Konto. Lege zuerst über „Passwort vergessen?“ ein Passwort fest.");
        }
        db.sql("DELETE FROM external_logins WHERE user_id = :id AND provider = :provider").param("id", userId).param("provider", provider).update();
    }
}
