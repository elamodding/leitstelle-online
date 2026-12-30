package de.leitstellelive.deck;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.DeckChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.users.Role;
import de.leitstellelive.users.SessionUser;
import de.leitstellelive.users.UserService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Verbundene Stream Decks. Das Passwort kommt nie ins Plugin: Ein Code aus dem Spiel gilt kurz und einmal, dafür bekommt das Plugin
 * einen eigenen Schlüssel. Er öffnet nur {@code /api/v1/deck}, und der Spieler kann ihn jederzeit zurücknehmen.
 */
@Service
public class DeckDevices {

    public record Code(String code, Instant expiresAt) {
    }

    public record Device(long id, String name, Instant createdAt, Instant lastUsedAt) {
    }

    record Paired(String key, String player) {
    }

    /** Ohne Zeichen, die man verwechselt. */
    private static final String LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final int LENGTH = 8;
    private static final Duration VALID = Duration.ofMinutes(10);
    private static final int MAX_DEVICES = 10;
    public static final int UNUSED_DAYS = 180;

    private final JdbcClient db;
    private final UserService users;
    private final GameSettings settings;
    private final ApplicationEventPublisher events;
    private final SecureRandom random = new SecureRandom();

    DeckDevices(JdbcClient db, UserService users, GameSettings settings, ApplicationEventPublisher events) {
        this.db = db;
        this.users = users;
        this.settings = settings;
        this.events = events;
    }

    void requireOpen() {
        if (!settings.getBoolean("feature.streamDeck")) {
            throw ApiException.conflict("Das Stream Deck ist zurzeit abgeschaltet.");
        }
    }

    List<Device> of(long userId) {
        return db.sql("SELECT id, name, created_at, last_used_at FROM deck_devices WHERE user_id = :user ORDER BY id").param("user", userId)
                .query((rs, i) -> new Device(rs.getLong(1), rs.getString(2), Sql.instant(rs, "created_at"), Sql.instant(rs, "last_used_at"))).list();
    }

    /** Neuer Code für das eigene Konto, ein früherer gilt nicht mehr. */
    Code code(long userId) {
        requireOpen();
        if (of(userId).size() >= MAX_DEVICES) {
            throw ApiException.conflict("Mehr als " + MAX_DEVICES + " Geräte gehen nicht. Trenne zuerst eines.");
        }
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < LENGTH; i++) {
            text.append(LETTERS.charAt(random.nextInt(LETTERS.length())));
        }
        Instant until = Sql.now().plus(VALID);
        db.sql("INSERT INTO deck_codes (user_id, code, session_version, expires_at) SELECT id, :code, session_version, :until FROM users WHERE id = :user "
                        + "ON CONFLICT (user_id) DO UPDATE SET code = excluded.code, session_version = excluded.session_version, expires_at = excluded.expires_at")
                .param("user", userId).param("code", text.toString()).param("until", Sql.ts(until)).update();
        return new Code(text.toString(), until);
    }

    /** Tauscht den Code gegen einen Schlüssel. Ein neues Passwort beendet auch einen offenen Code. */
    @Transactional
    public Paired pair(String entered, String name) {
        requireOpen();
        long user = db.sql("DELETE FROM deck_codes c USING users u WHERE u.id = c.user_id AND u.session_version = c.session_version AND c.code = :code AND c.expires_at > now() RETURNING c.user_id")
                .param("code", entered.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "")).query(Long.class).optional()
                .orElseThrow(() -> ApiException.badRequest("Dieser Code gilt nicht oder nicht mehr. Hol dir im Spiel einen neuen."));
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String key = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        db.sql("INSERT INTO deck_devices (user_id, key_hash, name, session_version) SELECT id, :hash, :name, session_version FROM users WHERE id = :user")
                .param("hash", hash(key)).param("name", name).param("user", user).update();
        events.publishEvent(new DeckChanged(user));
        return new Paired(key, db.sql("SELECT name FROM users WHERE id = :id").param("id", user).query(String.class).single());
    }

    @Transactional
    public void remove(long userId, long id) {
        if (db.sql("DELETE FROM deck_devices WHERE id = :id AND user_id = :user").param("id", id).param("user", userId).update() == 0) {
            throw ApiException.notFound("Dieses Gerät ist schon getrennt.");
        }
        events.publishEvent(new DeckChanged(userId));
    }

    /** Das Plugin meldet sich selbst ab. */
    @Transactional
    public void leave(long userId, String key) {
        if (db.sql("DELETE FROM deck_devices WHERE key_hash = :hash AND user_id = :user").param("hash", hash(key)).param("user", userId).update() > 0) {
            events.publishEvent(new DeckChanged(userId));
        }
    }

    /** Wem der Schlüssel gehört. Leer, wenn er getrennt ist, das Konto gesperrt ist oder Passwort bzw. Rolle seit dem Verbinden geändert wurden. */
    public Optional<SessionUser> owner(String key) {
        String hash = hash(key);
        return db.sql("SELECT user_id, session_version FROM deck_devices WHERE key_hash = :hash").param("hash", hash)
                .query((rs, i) -> new long[]{rs.getLong(1), rs.getLong(2)}).optional().flatMap(found -> {
                    Role role = users.role(found[0], (int) found[1]);
                    if (role == null) {
                        return Optional.empty();
                    }
                    db.sql("UPDATE deck_devices SET last_used_at = now() WHERE key_hash = :hash AND last_used_at < now() - interval '5 minutes'")
                            .param("hash", hash).update();
                    return Optional.of(new SessionUser(found[0], role, (int) found[1]));
                });
    }

    /** Alte Codes, ungenutzte Geräte und Schlüssel, die nach einem neuen Passwort nicht mehr gelten. */
    @Scheduled(fixedDelay = 3_600_000, initialDelay = 90_000)
    void clean() {
        db.sql("DELETE FROM deck_codes WHERE expires_at < now()").update();
        db.sql("DELETE FROM deck_devices d USING users u WHERE u.id = d.user_id AND (u.session_version <> d.session_version "
                + "OR d.last_used_at < now() - make_interval(days => :days))").param("days", UNUSED_DAYS).update();
    }

    private static String hash(String key) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
