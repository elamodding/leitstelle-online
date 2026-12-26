package de.leitstellelive.users;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.mail.MailSettings;
import de.leitstellelive.mail.Mailer;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/** E-Mail-Adresse des Kontos: hinzufügen, ändern und mit einem Code bestätigen. */
@Service
public class EmailConfirm {

    /**
     * @param email     Adresse des Kontos, {@code null} ohne
     * @param waiting   an diese Adresse ist ein Code unterwegs, {@code null} ohne
     * @param available das Spiel kann zurzeit E-Mails verschicken
     * @param reward    Credits, die das Bestätigen diesem Konto noch bringt
     * @param password  das Konto hat ein Passwort
     * @param logins    Anbieter, mit denen sich das Konto anmelden kann
     */
    public record State(String email, boolean verified, String waiting, boolean available, long reward, boolean password, List<String> logins) {
    }

    private static final Logger LOG = LoggerFactory.getLogger(EmailConfirm.class);
    private static final Duration VALID = Duration.ofMinutes(30);
    private static final int MAX_TRIES = 5;

    private final JdbcClient db;
    private final Mailer mailer;
    private final RateLimiter limiter;
    private final EconomyService economy;
    private final GameSettings settings;
    private final ExternalLogins logins;
    private final TransactionTemplate tx;

    EmailConfirm(JdbcClient db, Mailer mailer, RateLimiter limiter, EconomyService economy, GameSettings settings, ExternalLogins logins,
                 TransactionTemplate tx) {
        this.db = db;
        this.mailer = mailer;
        this.limiter = limiter;
        this.economy = economy;
        this.settings = settings;
        this.logins = logins;
        this.tx = tx;
    }

    public State state(long userId) {
        List<String> connected = logins.of(userId);
        return db.sql("SELECT u.email, u.email_verified_at IS NOT NULL AS verified, c.email AS waiting, u.email_bonus = 'OPEN' AS bonus, "
                        + "u.password_hash <> '' AS password FROM users u LEFT JOIN email_confirms c ON c.user_id = u.id AND c.expires_at > now() "
                        + "WHERE u.id = :id").param("id", userId)
                .query((rs, i) -> new State(rs.getString("email"), rs.getBoolean("verified"), rs.getString("waiting"), mailer.available(),
                        rs.getBoolean("bonus") ? settings.getLong("economy.emailCredits") : 0, rs.getBoolean("password"), connected)).single();
    }

    /** Nach dem Registrieren, im Hintergrund. Ohne Mailversand bleibt die Adresse einfach unbestätigt. */
    void welcome(long userId, String email) {
        if (!mailer.available()) {
            return;
        }
        CompletableFuture.runAsync(() -> {
            try {
                request(userId, email);
            } catch (RuntimeException e) {
                LOG.warn("Bestätigung nicht verschickt: {}", e.getMessage());
            }
        });
    }

    /** Schickt einen Code an die Adresse. Sie gilt erst, wenn er eingegeben ist. */
    void request(long userId, String typed) {
        String email = MailSettings.checkAddress(typed);
        limiter.check("email-user:" + userId, 6, Duration.ofHours(1));
        // Niemand soll über mehrere Konten ein fremdes Postfach füllen.
        limiter.check("email-to:" + email.toLowerCase(Locale.ROOT), 6, Duration.ofHours(1));
        if (db.sql("SELECT EXISTS (SELECT 1 FROM users WHERE lower(email) = lower(:email) AND id <> :id)").param("email", email)
                .param("id", userId).query(Boolean.class).single()) {
            throw ApiException.conflict("Diese Adresse gehört schon zu einem anderen Konto.");
        }
        String code = PasswordReset.create();
        db.sql("INSERT INTO email_confirms (user_id, email, code_hash, expires_at) VALUES (:user, :email, :hash, :until) ON CONFLICT (user_id) "
                        + "DO UPDATE SET email = excluded.email, code_hash = excluded.code_hash, expires_at = excluded.expires_at, tries = 0")
                .param("user", userId).param("email", email).param("hash", PasswordReset.hash(code))
                .param("until", Sql.ts(Sql.now().plus(VALID))).update();
        mailer.deliver(email, "Bestätige deine E-Mail-Adresse", """
                Hallo %s,

                mit diesem Code bestätigst du deine E-Mail-Adresse bei Leitstelle-Live:

                %s

                Gib ihn im Spiel unter „Einstellungen“ bei „Konto“ ein. Er gilt %d Minuten.

                Kennst du Leitstelle-Live nicht, musst du nichts tun. Ohne den Code wird deine Adresse nicht verwendet.
                """.formatted(name(userId), code, VALID.toMinutes()));
    }

    private String name(long userId) {
        return db.sql("SELECT name FROM users WHERE id = :id").param("id", userId).query(String.class).single();
    }

    /** Zählt einen Versuch. Eigener Schritt, damit er auch zählt, wenn danach etwas scheitert. */
    private String take(long userId, String entered) {
        String hash = PasswordReset.hash(entered.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", ""));
        record Row(String email, String codeHash) {
        }
        return db.sql("UPDATE email_confirms SET tries = tries + 1 WHERE user_id = :user AND expires_at > now() AND tries < :max "
                        + "RETURNING email, code_hash").param("user", userId).param("max", MAX_TRIES).query(Row.class).optional()
                .filter(r -> r.codeHash.equals(hash)).map(Row::email)
                .orElseThrow(() -> ApiException.badRequest("Der Code stimmt nicht oder ist abgelaufen. Fordere sonst einen neuen an."));
    }

    /** @return ausgezahlte Credits */
    long confirm(long userId, String entered) {
        String email = take(userId, entered);
        record Before(String email, boolean verified, boolean bonus) {
        }
        record Done(Before before, long credits) {
        }
        Done done = tx.execute(s -> {
            Before before = db.sql("SELECT email, email_verified_at IS NOT NULL AS verified, coalesce(email_bonus = 'OPEN', false) AS bonus FROM users "
                    + "WHERE id = :id FOR UPDATE").param("id", userId).query(Before.class).single();
            if (db.sql("DELETE FROM email_confirms WHERE user_id = :id AND email = :email").param("id", userId).param("email", email).update() == 0) {
                throw ApiException.conflict("Dieser Code ist schon benutzt.");
            }
            long credits = before.bonus ? settings.getLong("economy.emailCredits") : 0;
            try {
                db.sql("UPDATE users SET email = :email, email_verified_at = now(), email_bonus = CASE WHEN :paid THEN 'PAID' ELSE email_bonus END "
                        + "WHERE id = :id").param("email", email).param("paid", credits > 0).param("id", userId).update();
            } catch (DuplicateKeyException e) {
                throw ApiException.conflict("Diese Adresse gehört schon zu einem anderen Konto.");
            }
            if (credits > 0) {
                economy.book(userId, credits, "E-Mail-Adresse bestätigt", "email", null);
            }
            return new Done(before, credits);
        });
        Before before = done.before;
        if (before.email != null && !email.equalsIgnoreCase(before.email)) {
            notifyOld(userId, before.email);
        }
        return done.credits;
    }

    /** Wer sein Konto verliert, soll davon erfahren. */
    private void notifyOld(long userId, String old) {
        String name = name(userId);
        CompletableFuture.runAsync(() -> {
            try {
                mailer.deliver(old, "Deine E-Mail-Adresse wurde geändert", """
                        Hallo %s,

                        zu deinem Konto bei Leitstelle-Live gehört ab jetzt eine andere E-Mail-Adresse.

                        Warst du das nicht, melde dich bitte beim Team.
                        """.formatted(name));
            } catch (RuntimeException e) {
                LOG.warn("Hinweis auf die geänderte Adresse nicht verschickt: {}", e.getMessage());
            }
        });
    }

    @Scheduled(fixedDelay = 3_600_000, initialDelay = 300_000)
    void forget() {
        db.sql("DELETE FROM email_confirms WHERE expires_at < now()").update();
    }
}
