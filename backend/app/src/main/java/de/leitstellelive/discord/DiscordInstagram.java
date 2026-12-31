package de.leitstellelive.discord;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Sql;
import de.leitstellelive.discord.DiscordBot.Clip;
import de.leitstellelive.discord.DiscordBot.Server;
import de.leitstellelive.discord.DiscordClips.Notice;
import de.leitstellelive.discord.DiscordSettings.Instagram;
import de.leitstellelive.discord.InstagramFeed.Post;
import de.leitstellelive.discord.InstagramFeed.Renewed;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import java.util.regex.Pattern;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.middleman.StandardGuildMessageChannel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Meldet neue Beiträge und Reels des verbundenen Instagram-Accounts und hält dessen Zugangsschlüssel gültig. */
@Component
@ConditionalOnWebApplication
public class DiscordInstagram {

    /**
     * @param account   Name des verbundenen Accounts, {@code null} ohne Verbindung
     * @param expiresAt bis dahin gilt der Schlüssel, {@code null}, wenn er nicht abläuft
     * @param renews    der Server verlängert ihn vorher von selbst
     * @param checkedAt letzter Versuch seit dem Start
     * @param error     warum gerade nichts erscheint
     * @param hint      warum gerade niemand benachrichtigt würde
     * @param channels  Kanäle zur Wahl
     */
    public record State(String account, Instant expiresAt, boolean renews, Instant checkedAt, String error, String hint, List<Clip> posts, List<Server> channels) {
    }

    /**
     * Wem ein Schlüssel gehört.
     *
     * @param facebook  gilt für die Adresse von Facebook und lässt sich nicht verlängern
     * @param expiresAt {@code null}, wenn er nicht abläuft
     */
    public record Account(String id, String name, boolean facebook, Instant expiresAt) {
    }

    private record Access(String token, String accountId, String name, boolean facebook, Instant since, Instant expiresAt, Instant renewAt) {
        @Override
        public String toString() {
            return "Access[" + name + "]";
        }
    }

    /** Zuletzt gelesene Beiträge und der Account, zu dem sie gehören. */
    private record Found(String accountId, List<Post> posts) {
        static final Found NONE = new Found("", List.of());

        List<Post> of(Access access) {
            return access != null && access.accountId.equals(accountId) ? posts : List.of();
        }
    }

    static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_.|-]{40,1000}");
    static final String NAME = "📸┃instagram";
    static final String TOPIC = "Neue Beiträge und Reels, sobald sie online sind";
    private static final String KIND = "instagram";
    /** Jünger lehnt Instagram das Verlängern ab. */
    private static final Duration YOUNG = Duration.ofHours(25);
    private static final Duration RENEW = Duration.ofDays(7);
    private static final Duration RETRY = Duration.ofHours(6);
    private static final int MAX_WAIT_MINUTES = 240;
    private static final Logger LOG = LoggerFactory.getLogger(DiscordInstagram.class);

    private final DiscordSettings settings;
    private final DiscordClips clips;
    private final DiscordNotices notices;
    private final InstagramFeed feed;
    private final JdbcClient db;
    /** Instagram antwortet manchmal langsam, das darf den Minutentakt des Bots nicht aufhalten. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "discord-instagram");
        thread.setDaemon(true);
        return thread;
    });
    private final ReentrantLock lock = new ReentrantLock();
    /** Zählt hoch, sobald andere Einstellungen oder ein anderer Schlüssel gelten. */
    private final AtomicInteger round = new AtomicInteger();
    private volatile Instant next = Instant.MIN;
    private volatile Instant checkedAt;
    private volatile String error;
    private volatile Found posts = Found.NONE;
    private volatile int failures;

    DiscordInstagram(DiscordSettings settings, DiscordClips clips, DiscordNotices notices, InstagramFeed feed, JdbcClient db) {
        this.settings = settings;
        this.clips = clips;
        this.notices = notices;
        this.feed = feed;
        this.db = db;
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }

    /** Name des verbundenen Accounts. */
    Optional<String> account() {
        return access().map(Access::name);
    }

    private Optional<Access> access() {
        return db.sql("SELECT * FROM discord_instagram").query((rs, i) -> new Access(rs.getString("token"), rs.getString("account_id"),
                rs.getString("name"), rs.getBoolean("facebook"), Sql.instant(rs, "since"), Sql.instant(rs, "expires_at"), Sql.instant(rs, "renew_at"))).optional();
    }

    public static String clean(String typed) {
        String token = typed == null ? "" : typed.strip();
        if (!TOKEN.matcher(token).matches()) {
            throw ApiException.badRequest("Das sieht nicht nach einem Zugangsschlüssel von Instagram aus.");
        }
        return token;
    }

    /** Fragt Instagram, wem der Schlüssel gehört. */
    public Account check(String token) {
        return feed.account(token);
    }

    /** Ein anderer Account bringt seine alten Beiträge nicht mit. */
    public void save(String token, Account account) {
        db.sql("INSERT INTO discord_instagram (token, account_id, name, facebook, expires_at, renew_at) VALUES (:token, :account, :name, :facebook, :expires, :renew) "
                        + "ON CONFLICT (id) DO UPDATE SET token = excluded.token, name = excluded.name, facebook = excluded.facebook, expires_at = excluded.expires_at, renew_at = excluded.renew_at, "
                        + "since = CASE WHEN discord_instagram.account_id = excluded.account_id THEN discord_instagram.since ELSE now() END, account_id = excluded.account_id")
                .param("token", token).param("account", account.id()).param("name", account.name()).param("facebook", account.facebook())
                .param("expires", Sql.ts(account.expiresAt())).param("renew", account.facebook() ? null : Sql.ts(Instant.now().plus(YOUNG))).update();
    }

    public void off() {
        db.sql("DELETE FROM discord_instagram").update();
    }

    /** Nach geänderten Einstellungen oder einem neuen Schlüssel gleich wieder nachsehen. */
    public void reset() {
        round.incrementAndGet();
        next = Instant.MIN;
        error = null;
        failures = 0;
        if (account().isEmpty()) {
            posts = Found.NONE;
            checkedAt = null;
        }
    }

    /** Läuft im Minutentakt des Bots. */
    void tick(Guild guild) {
        Instagram wanted = settings.options().instagram();
        if (wanted.on() && !Instant.now().isBefore(next) && account().isPresent()) {
            // Bis zum Ergebnis soll der nächste Takt nicht noch einmal nachsehen.
            next = Instant.now().plus(Duration.ofMinutes(wanted.minutes()));
            worker.execute(() -> {
                lock.lock();
                try {
                    search(guild);
                } finally {
                    lock.unlock();
                }
            });
        }
    }

    /** Ein Schlüssel aus „Instagram Login“, den niemand verlängert, ist nach 60 Tagen wertlos. Deshalb läuft das auch ohne Discord und bei ausgeschalteten Meldungen. */
    @Scheduled(fixedDelay = 3_600_000, initialDelay = 120_000)
    public void renew() {
        access().filter(a -> a.renewAt != null && !Instant.now().isBefore(a.renewAt)).ifPresent(a -> {
            Instant again = Instant.now().plus(RETRY);
            try {
                Renewed fresh = feed.renew(a.token);
                // Hat inzwischen jemand einen anderen Schlüssel eingetragen, gilt der.
                db.sql("UPDATE discord_instagram SET token = :fresh, expires_at = :expires, renew_at = :renew WHERE token = :old")
                        .param("fresh", fresh.token()).param("expires", Sql.ts(fresh.expiresAt()))
                        .param("renew", Sql.ts(Instant.now().plus(RENEW))).param("old", a.token).update();
            } catch (ApiException e) {
                LOG.warn("Instagram, Schlüssel nicht verlängert: {}", e.getMessage());
                db.sql("UPDATE discord_instagram SET renew_at = :renew WHERE token = :old").param("renew", Sql.ts(again)).param("old", a.token).update();
            }
        });
    }

    private void search(Guild guild) {
        int now = round.get();
        Access access = access().orElse(null);
        Instagram wanted = settings.options().instagram();
        if (access == null || !wanted.on()) {
            return;
        }
        String problem = null;
        int failed = 0;
        Duration pause = Duration.ofMinutes(wanted.minutes());
        try {
            channel(guild, wanted);
        } catch (ApiException e) {
            // Daran ändert Instagram nichts. Sobald der Kanal da ist, geht es weiter.
            finish(now, e.getMessage(), 0, Duration.ofMinutes(1));
            return;
        } catch (RuntimeException e) {
            LOG.warn("Instagram, Kanal nicht angelegt: {}", e.getMessage());
            finish(now, "Discord hat den Kanal für Instagram nicht angelegt. Prüfe die Rechte des Bots oder wähle einen vorhandenen Kanal.", 0, pause);
            return;
        }
        try {
            checkedAt = Instant.now();
            List<Post> found = feed.latest(access.facebook, access.accountId, access.token);
            posts = new Found(access.accountId, found);
            List<Post> fresh = new ArrayList<>(found.stream().filter(p -> p.createdAt().isAfter(access.since) && !clips.sent(KIND, p.id())).toList());
            Collections.reverse(fresh);
            for (Post post : fresh) {
                if (round.get() != now) {
                    return;
                }
                // Nach einer Pause kommen mehrere auf einmal, dann reicht eine Benachrichtigung.
                announce(guild, wanted, access.name, post, post == fresh.get(fresh.size() - 1));
            }
        } catch (RuntimeException e) {
            LOG.warn("Instagram: {}", e.getMessage());
            problem = e instanceof ApiException ? e.getMessage() : "Discord hat die Nachricht nicht angenommen.";
            // Lehnt Instagram ab, macht häufigeres Fragen es nur schlimmer.
            failed = Math.min(failures + 1, 5);
            pause = Duration.ofMinutes(Math.max(wanted.minutes(), Math.min(MAX_WAIT_MINUTES, wanted.minutes() << failed)));
        }
        finish(now, problem, failed, pause);
    }

    private void finish(int started, String problem, int failed, Duration pause) {
        if (round.get() == started) {
            error = problem;
            failures = failed;
            next = Instant.now().plus(pause);
        }
    }

    /** Den eigenen Kanal legt der Bot bei Bedarf selbst an. */
    private StandardGuildMessageChannel channel(Guild guild, Instagram wanted) {
        if (wanted.channel().isEmpty()) {
            notices.channel(guild, DiscordSetup.INSTAGRAM, NAME, TOPIC, List.of("category:news", "category:start"), DiscordSetup.TIKTOK);
        }
        return clips.channel(guild, DiscordSetup.INSTAGRAM, "instagram", wanted.channel());
    }

    private void announce(Guild guild, Instagram wanted, String account, Post post, boolean notify) {
        clips.send(channel(guild, wanted), new Notice(KIND, post.id(), wanted.text(), post.text(), account, post.createdAt(), post.link(),
                "Auf Instagram ansehen", feed.image(post).orElse(null)), notify ? wanted.ping() : "");
    }

    State state(Optional<Guild> guild) {
        Access access = access().orElse(null);
        Instagram wanted = settings.options().instagram();
        return new State(access == null ? null : access.name, access == null ? null : access.expiresAt, access != null && access.renewAt != null, checkedAt, wanted.on() ? error : null,
                guild.map(g -> clips.hint(g, wanted.ping())).orElse(null),
                posts.of(access).stream().map(p -> new Clip(p.id(), p.text(), p.link(), p.createdAt(), clips.sent(KIND, p.id()))).toList(),
                guild.map(clips::channels).orElse(List.of()));
    }

    /** Sofort nachsehen statt erst zur nächsten Runde. */
    State checkNow(Guild guild) {
        if (account().isEmpty()) {
            throw ApiException.conflict("Verbinde zuerst deinen Instagram-Account.");
        }
        if (!settings.options().instagram().on()) {
            throw ApiException.conflict("Schalte die Meldungen zuerst ein und speichere.");
        }
        locked(() -> search(guild));
        return state(Optional.of(guild));
    }

    /** Meldet einen Beitrag aus der Liste, auch einen älteren oder schon gemeldeten. */
    State publish(Guild guild, String id) {
        Access access = access().orElseThrow(() -> ApiException.conflict("Verbinde zuerst deinen Instagram-Account."));
        Post post = posts.of(access).stream().filter(p -> p.id().equals(id)).findFirst()
                .orElseThrow(() -> ApiException.notFound("Diesen Beitrag gibt es in der Liste nicht mehr. Sieh noch einmal nach."));
        locked(() -> {
            try {
                announce(guild, settings.options().instagram(), access.name, post, true);
            } catch (ApiException e) {
                throw e;
            } catch (RuntimeException e) {
                LOG.warn("Instagram nicht gemeldet: {}", e.getMessage());
                throw ApiException.conflict("Discord hat die Nachricht nicht angenommen.");
            }
        });
        return state(Optional.of(guild));
    }

    /** Der Webserver bricht nach 30 Sekunden ab, so lange darf niemand warten. */
    private void locked(Runnable action) {
        try {
            if (!lock.tryLock(3, TimeUnit.SECONDS)) {
                throw ApiException.conflict("Der Bot sieht gerade schon nach. Versuch es gleich noch einmal.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw ApiException.conflict("Der Server wird gerade beendet.");
        }
        try {
            action.run();
        } finally {
            lock.unlock();
        }
    }
}
