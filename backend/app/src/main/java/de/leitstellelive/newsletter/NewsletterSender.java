package de.leitstellelive.newsletter;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.events.EventService;
import de.leitstellelive.events.GameEvent;
import de.leitstellelive.legal.LegalPages;
import de.leitstellelive.mail.Bulletin;
import de.leitstellelive.mail.Mailer;
import de.leitstellelive.news.NewsService;
import de.leitstellelive.rewards.RewardService;
import de.leitstellelive.system.Changelog;
import de.leitstellelive.users.SiteAddress;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mail.MailException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/** Macht aus Updates, Events und Neuigkeiten Newsletter und verschickt sie nach und nach. */
@Component
public class NewsletterSender {

    private record Next(long newsletter, long user, int tries, String email, String name, String token, boolean early, String subject, String text) {
    }

    private static final Logger LOG = LoggerFactory.getLogger(NewsletterSender.class);
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("d. MMMM 'um' HH:mm 'Uhr'", Locale.GERMANY)
            .withZone(ZoneId.of("Europe/Berlin"));
    private static final int MAX_TRIES = 3;
    /** Kurz nach dem Veröffentlichen fallen oft noch Fehler auf. */
    private static final Duration NEWS_WAIT = Duration.ofMinutes(5);
    private static final Duration PAUSE = Duration.ofMinutes(5);
    private static final Duration LONG_PAUSE = Duration.ofMinutes(30);
    private static final int MAX_REFUSED = 3;

    private final JdbcClient db;
    private final NewsletterService newsletter;
    private final Mailer mailer;
    private final GameSettings settings;
    private final EventService events;
    private final RewardService rewards;
    private final NewsService news;
    private final SiteAddress site;
    private final LegalPages legal;
    private final TransactionTemplate tx;
    private final String version;
    /** Eigener Thread, denn im gemeinsamen von Java fehlen im fertigen Paket die Bibliotheken für E-Mails. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "newsletter");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean waiting = new AtomicBoolean();
    private final AtomicBoolean running = new AtomicBoolean();
    private volatile Instant pausedUntil = Instant.EPOCH;
    private volatile String problem;
    /** Empfänger, die seit der letzten zugestellten Nachricht abgelehnt wurden. */
    private final Set<Long> refused = new HashSet<>();

    NewsletterSender(JdbcClient db, LegalPages legal, NewsletterService newsletter, Mailer mailer, GameSettings settings, EventService events, RewardService rewards,
                     NewsService news, SiteAddress site, TransactionTemplate tx, @Value("${app.version}") String version) {
        this.db = db;
        this.newsletter = newsletter;
        this.legal = legal;
        this.mailer = mailer;
        this.settings = settings;
        this.events = events;
        this.rewards = rewards;
        this.news = news;
        this.site = site;
        this.tx = tx;
        this.version = version;
    }

    /** Im Hintergrund, denn ein träger Mailserver darf die anderen regelmäßigen Aufgaben nicht aufhalten. */
    @Scheduled(fixedRate = 60_000, initialDelay = 90_000)
    void minute() {
        // Dauert ein Durchgang länger als eine Minute, soll sich dahinter nichts stauen.
        if (waiting.compareAndSet(false, true)) {
            worker.execute(() -> {
                try {
                    run();
                } finally {
                    waiting.set(false);
                }
            });
        }
    }

    @PreDestroy
    void close() {
        worker.shutdown();
    }

    /** Ein Durchgang: Anlässe sammeln, Überholtes verwerfen und eine Portion verschicken. */
    public void run() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        try {
            collect();
            send();
        } catch (RuntimeException e) {
            LOG.warn("Newsletter nicht bearbeitet", e);
        } finally {
            running.set(false);
        }
    }

    /** Warum der Versand gerade stockt, {@code null} wenn alles läuft. */
    public String problem() {
        return problem;
    }

    private void collect() {
        updates(Changelog.read(), version);
        if (!mailer.available()) {
            return;
        }
        if (settings.getBoolean("newsletter.events")) {
            for (GameEvent event : events.running()) {
                newsletter.publish(Topic.EVENTS, "event:" + event.id(), "Event gestartet: " + event.name(), describe(event), null, event.endAt());
            }
            Instant now = Sql.now();
            // Meilensteine kommen dicht hintereinander, davon erzählen das Spiel und Discord.
            Set<Long> milestones = new HashSet<>(db.sql("SELECT reward_id FROM milestones WHERE reward_id IS NOT NULL").query(Long.class).list());
            for (RewardService.Special special : rewards.all()) {
                if (!milestones.contains(special.id()) && !special.startAt().isAfter(now) && special.endAt().isAfter(now)) {
                    newsletter.publish(Topic.EVENTS, "special:" + special.id(), "Belohnung für dich: " + special.title(), describe(special), null, special.endAt());
                }
            }
        }
        if (settings.getBoolean("newsletter.news")) {
            Instant now = Sql.now();
            for (NewsService.Article article : news.published()) {
                Instant at = article.publishedAt();
                // Ältere kennen die Abonnenten schon aus dem Spiel.
                if (at.isBefore(now.minus(NEWS_WAIT)) && at.isAfter(now.minus(Duration.ofDays(2)))) {
                    newsletter.publish(Topic.NEWS, "news:" + article.id(), article.title(), article.text(), null, now.plus(NewsletterService.KEEP));
                }
            }
        }
        // Gelöschte oder vorzeitig beendete Anlässe interessieren niemanden mehr, und wer inzwischen gesperrt ist, bekommt nichts.
        db.sql("DELETE FROM newsletter_deliveries d USING newsletters n WHERE n.id = d.newsletter_id AND d.state = 'OPEN' AND (n.expires_at <= now() "
                + "OR n.source LIKE 'event:%' AND NOT EXISTS (SELECT 1 FROM events e WHERE 'event:' || e.id = n.source AND e.start_at <= now() AND e.end_at > now()) "
                + "OR n.source LIKE 'special:%' AND NOT EXISTS (SELECT 1 FROM special_rewards r WHERE 'special:' || r.id = n.source AND r.start_at <= now() AND r.end_at > now()) "
                + "OR n.source LIKE 'news:%' AND NOT EXISTS (SELECT 1 FROM news a WHERE 'news:' || a.id = n.source AND a.published_at IS NOT NULL) "
                + "OR NOT EXISTS (SELECT 1 FROM newsletter_subscribers s JOIN users u ON u.id = s.user_id WHERE s.user_id = d.user_id AND "
                + NewsletterService.READER + "))").update();
    }

    /** Fasst alle Versionen seit dem letzten Update-Newsletter zusammen. */
    void updates(List<Changelog.Section> changes, String current) {
        Optional<String> known = db.sql("SELECT version FROM newsletter_state WHERE version IS NOT NULL").query(String.class).optional();
        if (known.isEmpty() || !settings.getBoolean("newsletter.updates")) {
            know(current);
            return;
        }
        List<Changelog.Section> fresh = Changelog.between(changes, known.get(), current);
        if (fresh.isEmpty() || !mailer.available()) {
            return;
        }
        boolean early = db.sql("SELECT EXISTS (SELECT 1 FROM newsletters n JOIN newsletter_deliveries d ON d.newsletter_id = n.id "
                        + "WHERE n.source LIKE 'update:%' AND n.created_at > :since)")
                .param("since", Sql.ts(Sql.now().minus(Duration.ofHours(settings.getLong("newsletter.updateHours"))))).query(Boolean.class).single();
        if (early) {
            return;
        }
        Changelog.Section newest = fresh.get(0);
        String text = Changelog.forPlayers(Changelog.join(fresh));
        tx.executeWithoutResult(s -> {
            newsletter.publish(Topic.UPDATES, "update:" + newest.version(), "Neues Update: Version " + newest.version(), text, null,
                    Sql.now().plus(NewsletterService.KEEP));
            know(newest.version());
        });
    }

    private void know(String current) {
        db.sql("UPDATE newsletter_state SET version = :version WHERE version IS DISTINCT FROM :version").param("version", current).update();
    }

    private static String describe(GameEvent event) {
        List<String> lines = new ArrayList<>();
        if (!event.description().isBlank()) {
            lines.add(event.description().strip() + "\n");
        }
        String area = event.area() == null ? "" : " für Wachen im betroffenen Gebiet";
        if (event.creditsPercent() > 0) {
            lines.add("- **+%d %% Credits** für Einsätze".formatted(event.creditsPercent()));
        }
        if (event.discountPercent() > 0) {
            lines.add("- **%d %% Rabatt** auf Gebäude und Fahrzeuge".formatted(event.discountPercent()));
        }
        if (event.ratePercent() > 0) {
            lines.add("- **%d %% mehr Einsätze**%s".formatted(event.ratePercent(), area));
        }
        if (!event.templates().isEmpty()) {
            lines.add("- Besondere Einsätze" + area);
        }
        if (event.goal() > 0) {
            lines.add(String.format(Locale.GERMANY, "- **%,d Credits Belohnung** für %,d abgeschlossene Einsätze", event.rewardCredits(), event.goal()));
        }
        lines.add("\nDas Event läuft bis zum **" + STAMP.format(event.endAt()) + "**.");
        return String.join("\n", lines);
    }

    private static String describe(RewardService.Special special) {
        String gift = special.credits() > 0 ? String.format(Locale.GERMANY, "- **%,d Credits**\n", special.credits()) : "";
        String boosters = special.boosters().isEmpty() ? "" : "- Booster zum Einlösen, wann du willst\n";
        return special.text().strip() + "\n\n" + gift + boosters + "\nHol sie dir im Spiel unter „Belohnungen“ → „Boni“ ab, spätestens am **"
                + STAMP.format(special.endAt()) + "**.";
    }

    private void send() {
        if (!mailer.available()) {
            problem = null;
            return;
        }
        if (Instant.now().isBefore(pausedUntil)) {
            return;
        }
        String imprint = imprint();
        for (long i = settings.getLong("newsletter.perMinute"); i > 0; i--) {
            Optional<Next> next = take();
            if (next.isEmpty() || !deliver(next.get(), imprint)) {
                return;
            }
        }
    }

    /** Ohne eigene Angaben steht der Link zum Impressum des Spiels in der E-Mail. */
    private String imprint() {
        String typed = db.sql("SELECT imprint FROM newsletter_state").query(String.class).single();
        return typed.isBlank() ? legal.link(LegalPages.IMPRINT).filter(u -> u.startsWith("http")).map(u -> "Impressum: " + u).orElse("") : typed;
    }

    /** Gilt sofort als verschickt: Stürzt der Server mitten im Versand ab, bekommt niemand dieselbe E-Mail zweimal. */
    private Optional<Next> take() {
        return db.sql("WITH d AS (UPDATE newsletter_deliveries SET state = 'SENT', tries = tries + 1 WHERE (newsletter_id, user_id) = ("
                        + "SELECT d.newsletter_id, d.user_id FROM newsletter_deliveries d JOIN newsletters n ON n.id = d.newsletter_id "
                        + "JOIN newsletter_subscribers s ON s.user_id = d.user_id JOIN users u ON u.id = d.user_id "
                        + "WHERE d.state = 'OPEN' AND d.next_at <= now() AND n.expires_at > now() AND " + NewsletterService.READER
                        + " ORDER BY d.next_at, n.id, d.user_id LIMIT 1 FOR UPDATE OF d SKIP LOCKED) RETURNING newsletter_id, user_id, tries) "
                        + "SELECT d.newsletter_id AS newsletter, d.user_id AS \"user\", d.tries, u.email, u.name, s.token, "
                        + "s.paid > 0 AND s.keep_until > now() AS early, n.subject, n.text FROM d "
                        + "JOIN newsletters n ON n.id = d.newsletter_id JOIN users u ON u.id = d.user_id JOIN newsletter_subscribers s ON s.user_id = d.user_id")
                .query(Next.class).optional();
    }

    /** @return ob es mit dem nächsten Empfänger weitergehen kann */
    private boolean deliver(Next next, String imprint) {
        try {
            mailer.deliver(next.email, bulletin(next.name, next.token, next.early, next.subject, next.text, imprint));
            problem = null;
            refused.clear();
            return true;
        } catch (MailException e) {
            boolean unreachable = Mailer.unreachable(e);
            if (!unreachable) {
                refused.add(next.user);
            }
            // Mehrere verschiedene hintereinander: Dann ist wohl das Limit des Mailanbieters erreicht oder der Absender falsch.
            boolean limit = refused.size() >= MAX_REFUSED;
            boolean stop = unreachable || limit;
            LOG.warn("Newsletter {} nicht zugestellt: {}", next.newsletter, Mailer.explain(e));
            // Liegt es am Mailserver, kann der Empfänger nichts dafür. Sonst sind drei Versuche genug.
            db.sql("UPDATE newsletter_deliveries SET state = CASE WHEN tries >= :max AND NOT :free THEN 'FAILED' ELSE 'OPEN' END, "
                            + "tries = CASE WHEN :free THEN tries - 1 ELSE tries END, next_at = now() + interval '15 minutes' "
                            + "WHERE newsletter_id = :newsletter AND user_id = :user").param("max", MAX_TRIES).param("free", stop || Mailer.temporary(e))
                    .param("newsletter", next.newsletter).param("user", next.user).update();
            if (stop) {
                problem = limit ? "Der Mailserver nimmt gerade keine Nachricht an. Vielleicht ist das Limit deines Mailanbieters erreicht, sonst stimmt die "
                        + "Absenderadresse nicht." : Mailer.explain(e);
                pausedUntil = Instant.now().plus(limit ? LONG_PAUSE : PAUSE);
                // Danach kommen andere zuerst dran, und jeder Abgelehnte verbraucht nach und nach seine Versuche.
                refused.clear();
            }
            return !stop;
        }
    }

    /** Probe an das eigene Konto eines Teammitglieds. Der Link zum Abbestellen führt dort ins Leere. */
    public void test(long userId, String subject, String text) {
        record Me(String email, String name) {
        }
        Me me = db.sql("SELECT email, name FROM users WHERE id = :id AND email_verified_at IS NOT NULL AND email IS NOT NULL").param("id", userId)
                .query(Me.class).optional().orElseThrow(() -> ApiException.conflict("Bestätige zuerst deine eigene E-Mail-Adresse im Spiel unter „Einstellungen“."));
        String imprint = imprint();
        if (!mailer.available()) {
            throw ApiException.conflict("Richte zuerst den Mailversand ein.");
        }
        try {
            mailer.deliver(me.email, bulletin(me.name, "probe", true, subject, text, imprint));
        } catch (MailException e) {
            throw ApiException.conflict(Mailer.explain(e));
        }
    }

    /** @param early das Abbestellen kostet gerade Credits. Dann gibt es nur den Link zur Seite, die darauf hinweist */
    private Bulletin bulletin(String name, String token, boolean early, String subject, String text, String imprint) {
        String url = site.known().orElse(null);
        return new Bulletin(subject, name, text, "Du bekommst diese E-Mail, weil du den Newsletter von Leitstelle-Live abonniert hast.",
                url == null ? null : url + "/?newsletter=" + token,
                early || url == null || !url.startsWith("https://") ? null : url + NewsletterController.UNSUBSCRIBE + "?token=" + token, imprint);
    }
}
