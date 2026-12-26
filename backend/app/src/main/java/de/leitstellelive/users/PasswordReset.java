package de.leitstellelive.users;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Sql;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** „Passwort vergessen“: Ein Code beweist, dass jemand das Postfach oder das verknüpfte Discord-Konto des Spielers hat. */
@Service
public class PasswordReset {

    private static final Logger LOG = LoggerFactory.getLogger(PasswordReset.class);
    /** Ohne Zeichen, die sich leicht verwechseln lassen. */
    private static final String LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final int LENGTH = 8;
    private static final Duration VALID = Duration.ofMinutes(15);
    private static final int MAX_TRIES = 5;

    private final JdbcClient db;
    private final UserService users;
    private final RateLimiter limiter;
    private final List<ResetChannel> channels;
    private final SecureRandom random = new SecureRandom();

    PasswordReset(JdbcClient db, UserService users, RateLimiter limiter, List<ResetChannel> channels) {
        this.db = db;
        this.users = users;
        this.limiter = limiter;
        this.channels = channels;
    }

    /** Wege, die zurzeit gehen, für die Anmeldeseite. */
    public List<String> channels() {
        return channels.stream().filter(ResetChannel::available).map(ResetChannel::key).sorted().toList();
    }

    /**
     * Schickt einen Code, wenn es das Konto gibt. Der Aufrufer erfährt nicht, ob es so ist: Alles, was davon abhängt, läuft
     * danach im Hintergrund, auch die Antwortzeit verrät deshalb nichts.
     *
     * @return Kennung der Anforderung, ohne die der Code nicht gilt
     */
    String request(String nameOrEmail, String network) {
        String request = UUID.randomUUID().toString();
        CompletableFuture.runAsync(() -> {
            try {
                deliver(nameOrEmail, network, request);
            } catch (RuntimeException e) {
                LOG.warn("Code für ein neues Passwort nicht verschickt: {}", e.getMessage());
            }
        });
        return request;
    }

    private void deliver(String nameOrEmail, String network, String request) {
        Optional<UserService.Login> login = users.findLogin(nameOrEmail);
        if (login.isEmpty()) {
            return;
        }
        long id = login.get().id();
        // Niemand soll mit fremden Namen Postfächer füllen. Die Grenze je Anschluss lässt dem echten Spieler seinen Anteil.
        limiter.check("reset-user:" + id + ":" + network, 5, Duration.ofHours(1));
        limiter.check("reset-user:" + id, 30, Duration.ofHours(1));
        String code = create();
        db.sql("INSERT INTO password_resets (request, user_id, code_hash, expires_at) VALUES (:request, :user, :hash, :until)")
                .param("request", hash(request)).param("user", id).param("hash", hash(code)).param("until", Sql.ts(Sql.now().plus(VALID))).update();
        ResetChannel.Message message = db.sql("SELECT name, email FROM users WHERE id = :id").param("id", id).query((rs, i) ->
                new ResetChannel.Message(id, rs.getString(1), rs.getString(2), code, VALID.toMinutes())).single();
        for (ResetChannel channel : channels) {
            try {
                if (channel.available()) {
                    channel.send(message);
                }
            } catch (RuntimeException e) {
                // Der andere Weg kann trotzdem gehen.
                LOG.warn("Code für ein neues Passwort nicht verschickt ({}): {}", channel.key(), e.getMessage());
            }
        }
    }

    /** Setzt das Passwort und beendet alle Sitzungen des Kontos. Jeder Code geht einmal und verträgt nur wenige Fehlversuche. */
    long redeem(String nameOrEmail, String request, String entered, String password) {
        String hash = hash(entered.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", ""));
        Optional<UserService.Login> login = users.findLogin(nameOrEmail);
        // Zählt den Versuch auch dann, wenn er scheitert, deshalb keine gemeinsame Transaktion.
        boolean right = login.isPresent() && db.sql("UPDATE password_resets SET tries = tries + 1 WHERE request = :request AND user_id = :user "
                        + "AND expires_at > now() AND tries < :max RETURNING code_hash").param("request", hash(request)).param("user", login.get().id())
                .param("max", MAX_TRIES).query(String.class).optional().filter(hash::equals).isPresent();
        if (!right || db.sql("DELETE FROM password_resets WHERE request = :request")
                .param("request", hash(request)).update() == 0) {
            throw ApiException.badRequest("Der Code stimmt nicht oder ist abgelaufen. Fordere sonst einen neuen an.");
        }
        users.setPassword(login.get().id(), password);
        return login.get().id();
    }

    private String create() {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < LENGTH; i++) {
            text.append(LETTERS.charAt(random.nextInt(LETTERS.length())));
        }
        return text.toString();
    }

    private static String hash(String code) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(code.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    @Scheduled(fixedDelay = 3_600_000, initialDelay = 300_000)
    void forget() {
        db.sql("DELETE FROM password_resets WHERE expires_at < now()").update();
    }
}
