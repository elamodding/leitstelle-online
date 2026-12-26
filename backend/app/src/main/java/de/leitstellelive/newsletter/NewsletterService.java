package de.leitstellelive.newsletter;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.mail.Mailer;
import de.leitstellelive.users.SiteAddress;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Abonnements des Newsletters und die Newsletter selbst. Verschickt werden sie vom {@link NewsletterSender}. */
@Service
public class NewsletterService {

    /**
     * Sicht eines Spielers.
     *
     * @param active    hat ihn abonniert
     * @param verified  die E-Mail-Adresse ist bestätigt, vorher lässt er sich nicht abonnieren
     * @param available das Spiel kann zurzeit E-Mails verschicken
     * @param reward    Credits, die das Abonnieren diesem Konto noch bringt
     * @param keepHours so lange muss man danach dabeibleiben, um sie zu behalten, 0 = ohne Bedingung
     * @param loss      so viele Credits kostet das Abbestellen gerade
     * @param lossUntil bis dahin, {@code null} wenn es nichts kostet
     */
    public record State(boolean active, boolean verified, boolean available, long reward, long keepHours, long loss, Instant lossUntil) {
    }

    /** @param author {@code null}, wenn er von selbst entstanden ist */
    public record Issue(long id, Topic topic, String subject, String text, String author, Instant createdAt, Instant expiresAt,
                        int total, int sent, int failed, int open) {
    }

    /**
     * Sicht des Teams.
     *
     * @param readers davon mit bestätigter Adresse und nicht gesperrt, nur sie bekommen E-Mails
     * @param address Adresse des Spiels, ohne sie fehlen Knopf und Link zum Abbestellen
     * @param version bis zu dieser Version kennen die Abonnenten die Änderungen
     */
    public record Overview(boolean available, String address, long subscribers, long readers, String version, String imprint,
                           List<Issue> issues) {
    }

    private static final String KEEP_HOURS = "newsletter.keepHours";
    private static final String REWARD = "economy.newsletterCredits";
    /** So lange versucht das Spiel, einen Newsletter ohne eigenes Ende zuzustellen. */
    static final Duration KEEP = Duration.ofDays(7);
    /** Wer Newsletter bekommt: abonniert, Adresse bestätigt und nicht gesperrt. */
    static final String READER = "s.active AND u.email IS NOT NULL AND u.email_verified_at IS NOT NULL "
            + "AND (u.banned_until IS NULL OR u.banned_until < now())";

    private final JdbcClient db;
    private final Mailer mailer;
    private final GameSettings settings;
    private final EconomyService economy;
    private final SiteAddress site;
    private final SecureRandom random = new SecureRandom();

    NewsletterService(JdbcClient db, Mailer mailer, GameSettings settings, EconomyService economy, SiteAddress site) {
        this.db = db;
        this.mailer = mailer;
        this.settings = settings;
        this.economy = economy;
        this.site = site;
    }

    public State state(long userId) {
        return db.sql("SELECT coalesce(s.active, false) AS active, u.email IS NOT NULL AND u.email_verified_at IS NOT NULL AS verified, "
                        + "coalesce(s.rewarded, false) AS rewarded, s.paid, s.keep_until FROM users u LEFT JOIN newsletter_subscribers s ON s.user_id = u.id WHERE u.id = :id")
                .param("id", userId).query((rs, i) -> {
                    Instant until = Sql.instant(rs, "keep_until");
                    boolean early = until != null && rs.getLong("paid") > 0 && until.isAfter(Sql.now());
                    return new State(rs.getBoolean("active"), rs.getBoolean("verified"), mailer.available(),
                            rs.getBoolean("rewarded") ? 0 : settings.getLong(REWARD), settings.getLong(KEEP_HOURS), early ? rs.getLong("paid") : 0, early ? until : null);
                }).single();
    }

    /**
     * Abonniert den Newsletter oder bestellt ihn ab.
     *
     * @return ausgezahlte Credits, negativ wenn sie zurückgehen
     */
    @Transactional
    public long subscribe(long userId, boolean active) {
        // Hält zwei gleichzeitige Anfragen auseinander, sonst gäbe es die Credits doppelt.
        db.sql("SELECT id FROM users WHERE id = :id FOR UPDATE").param("id", userId).query(Long.class).single();
        State before = state(userId);
        if (!active) {
            return -leave(userId);
        }
        if (!before.verified) {
            throw ApiException.conflict("Bestätige zuerst deine E-Mail-Adresse.");
        }
        if (!before.available) {
            throw ApiException.conflict("Das Spiel kann zurzeit keine E-Mails verschicken.");
        }
        db.sql("INSERT INTO newsletter_subscribers (user_id, token, active, rewarded, paid, keep_until) "
                        + "VALUES (:id, :token, true, :paid > 0, :paid, CASE WHEN :paid > 0 THEN :until::timestamptz END) "
                        + "ON CONFLICT (user_id) DO UPDATE SET active = true, rewarded = newsletter_subscribers.rewarded OR excluded.rewarded, "
                        + "paid = CASE WHEN excluded.rewarded THEN excluded.paid ELSE newsletter_subscribers.paid END, "
                        + "keep_until = coalesce(excluded.keep_until, newsletter_subscribers.keep_until), "
                        + "since = CASE WHEN newsletter_subscribers.active THEN newsletter_subscribers.since ELSE now() END")
                .param("id", userId).param("token", token())
                .param("paid", before.reward).param("until", Sql.ts(Sql.now().plus(Duration.ofHours(before.keepHours)))).update();
        if (before.reward > 0) {
            economy.book(userId, before.reward, "Newsletter abonniert", "email", null);
        }
        return before.reward;
    }

    private String token() {
        byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    /** Was das Abbestellen über den Link gerade kosten würde. */
    public State preview(String token) {
        return state(owner(token));
    }

    /** @return zurückgeholte Credits */
    @Transactional
    public long unsubscribe(String token) {
        long userId = owner(token);
        db.sql("SELECT id FROM users WHERE id = :id FOR UPDATE").param("id", userId).query(Long.class).single();
        return leave(userId);
    }

    private long owner(String token) {
        return db.sql("SELECT user_id FROM newsletter_subscribers WHERE token = :token").param("token", token).query(Long.class).optional()
                .orElseThrow(() -> ApiException.notFound("Dieser Link gilt nicht. Abbestellen kannst du den Newsletter auch im Spiel in den Einstellungen."));
    }

    /** @return zurückgeholte Credits. Das Konto muss gesperrt sein, sonst gingen sie doppelt zurück */
    private long leave(long userId) {
        State before = state(userId);
        if (before.active && before.loss > 0) {
            economy.takeBack(userId, before.loss, "Newsletter zu früh abbestellt", "email", null);
            db.sql("UPDATE newsletter_subscribers SET paid = 0 WHERE user_id = :id").param("id", userId).update();
        }
        db.sql("UPDATE newsletter_subscribers SET active = false WHERE user_id = :id").param("id", userId).update();
        db.sql("DELETE FROM newsletter_deliveries WHERE user_id = :id AND state = 'OPEN'").param("id", userId).update();
        return before.active ? before.loss : 0;
    }

    /**
     * Legt einen Newsletter für alle an, die ihn gerade abonniert haben.
     *
     * @param source Anlass, {@code null} bei Newslettern des Teams
     * @return Zahl der Empfänger, auch 0, wenn der Anlass schon verschickt ist
     */
    @Transactional
    public int publish(Topic topic, String source, String subject, String text, String author, Instant expiresAt) {
        return db.sql("INSERT INTO newsletters (topic, source, subject, text, author, expires_at) "
                        + "VALUES (:topic, :source, :subject, :text, :author, :until) ON CONFLICT (source) DO NOTHING RETURNING id")
                .param("topic", topic.name()).param("source", source, java.sql.Types.VARCHAR).param("subject", subject).param("text", text)
                .param("author", author, java.sql.Types.VARCHAR).param("until", Sql.ts(expiresAt)).query(Long.class).optional()
                .map(id -> db.sql("INSERT INTO newsletter_deliveries (newsletter_id, user_id) SELECT n.id, s.user_id FROM newsletters n "
                        + "CROSS JOIN newsletter_subscribers s JOIN users u ON u.id = s.user_id WHERE n.id = :id AND " + READER)
                        .param("id", id).update()).orElse(0);
    }

    /** Newsletter des Teams, sofort an alle Abonnenten. */
    @Transactional(propagation = Propagation.MANDATORY)
    public int write(String subject, String text, String author) {
        if (!mailer.available()) {
            throw ApiException.conflict("Richte zuerst den Mailversand ein.");
        }
        int count = publish(Topic.NEWS, null, subject, text, author, Sql.now().plus(KEEP));
        if (count == 0) {
            throw ApiException.conflict("Den Newsletter hat noch niemand abonniert.");
        }
        return count;
    }

    /** Was noch nicht verschickt ist, bleibt liegen. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Issue stop(long id) {
        Issue issue = issues("WHERE n.id = " + id).stream().findFirst()
                .orElseThrow(() -> ApiException.notFound("Diesen Newsletter gibt es nicht mehr."));
        db.sql("DELETE FROM newsletter_deliveries WHERE newsletter_id = :id AND state = 'OPEN'").param("id", id).update();
        return issue;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void saveImprint(String imprint) {
        db.sql("UPDATE newsletter_state SET imprint = :imprint").param("imprint", imprint).update();
    }

    public Overview overview() {
        long readers = db.sql("SELECT count(*) FROM newsletter_subscribers s JOIN users u ON u.id = s.user_id WHERE " + READER)
                .query(Long.class).single();
        record Saved(String version, String imprint) {
        }
        Saved saved = db.sql("SELECT version, imprint FROM newsletter_state").query(Saved.class).single();
        long all = db.sql("SELECT count(*) FROM newsletter_subscribers WHERE active").query(Long.class).single();
        // Ohne Empfänger ist er nur vermerkt, damit der Anlass nicht noch einmal zählt.
        return new Overview(mailer.available(), site.known().orElse(null), all, readers, saved.version, saved.imprint,
                issues("WHERE EXISTS (SELECT 1 FROM newsletter_deliveries x WHERE x.newsletter_id = n.id)"));
    }

    private List<Issue> issues(String where) {
        return db.sql("SELECT n.*, count(d.user_id) AS total, count(*) FILTER (WHERE d.state = 'SENT') AS sent, "
                        + "count(*) FILTER (WHERE d.state = 'FAILED') AS failed, count(*) FILTER (WHERE d.state = 'OPEN') AS open "
                        + "FROM newsletters n LEFT JOIN newsletter_deliveries d ON d.newsletter_id = n.id " + where
                        + " GROUP BY n.id ORDER BY n.created_at DESC, n.id DESC LIMIT 50")
                .query((rs, i) -> new Issue(rs.getLong("id"), Topic.valueOf(rs.getString("topic")), rs.getString("subject"), rs.getString("text"),
                        rs.getString("author"), Sql.instant(rs, "created_at"), Sql.instant(rs, "expires_at"), rs.getInt("total"),
                        rs.getInt("sent"), rs.getInt("failed"), rs.getInt("open"))).list();
    }
}
