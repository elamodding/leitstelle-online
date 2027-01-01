package de.leitstellelive.discord;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.audit.ActionType;
import net.dv8tion.jda.api.audit.AuditLogEntry;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.UserSnowflake;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Holt Mitglieder nach einem Angriff auf den Discord-Server zurück. Wer beim Verknüpfen zustimmt, hinterlässt ein Token, mit dem der Bot ihn
 * auf einen Server setzen darf. Wer den Server von sich aus verlässt, verliert seine Verknüpfung und damit auch diese Zustimmung.
 */
@Component
@ConditionalOnWebApplication
public class DiscordRestore {

    /** Fragt beim Verknüpfen nach der Zustimmung. */
    static final String ON = "discord.restore";
    static final String UNLINK = "discord.unlinkOnLeave";
    static final String ATTACK = "discord.attackLeaves";

    /** So lange kann jemand nach einem Versehen zurückkommen, und so lange hat Discord Zeit für seinen Audit-Log. */
    static final int SETTLE_MINUTES = 10;
    private static final int ATTACK_MINUTES = 60;
    /** Beim Eintrag im Audit-Log und beim Verlassen zählen zwei verschiedene Uhren. */
    private static final Duration SLACK = Duration.ofMinutes(5);
    /** Wer so viele hinauswirft, greift an. */
    private static final int MANY_REMOVALS = 500;
    private static final int TRIES = 5;
    private static final int RENEW_DAYS = 14;
    private static final int RENEW_BATCH = 5;
    private static final Logger LOG = LoggerFactory.getLogger(DiscordRestore.class);

    enum Result { JOINED, PRESENT, REVOKED, BANNED, FULL, FAILED }

    /** Wie es nach einem Versuch weitergeht, wenn es noch kein Ergebnis gibt. */
    private enum Pause { LATER, CHANGED, HALT }

    /** Genau eins von beiden ist gesetzt. */
    private record Outcome(Result result, Pause pause) {
        static Outcome of(Result result) {
            return new Outcome(result, null);
        }

        static Outcome of(Pause pause) {
            return new Outcome(null, pause);
        }
    }

    /**
     * @param open      warten noch
     * @param joined    sind auf den Server gekommen
     * @param present   waren schon dort
     * @param revoked   haben die Zustimmung auf Discord zurückgezogen
     * @param banned    sind auf dem Server gebannt
     * @param full      sind schon auf so vielen Servern, wie Discord erlaubt
     * @param failed    aus einem anderen Grund nicht gekommen
     */
    public record Run(String server, Instant startedAt, Instant finishedAt, boolean stopped, long open, long joined, long present, long revoked,
                      long banned, long full, long failed) {
    }

    /**
     * @param on      das Spiel fragt beim Verknüpfen nach der Zustimmung
     * @param linked  verknüpfte Konten
     * @param allowed davon mit Zustimmung
     * @param server  dorthin kämen sie jetzt, {@code null} ohne Verbindung
     * @param problem warum es gerade nicht geht, {@code null} ohne
     */
    public record State(boolean on, long linked, long allowed, String server, String problem, Run run) {
    }

    private record Consent(long userId, long discordId, String token, String app) {
        @Override
        public String toString() {
            return "Consent[" + discordId + "]";
        }
    }

    private final JdbcClient db;
    private final DiscordBot bot;
    private final DiscordLogin login;
    private final DiscordLinks links;
    private final GameSettings game;
    private final TransactionTemplate tx;
    private final long pauseMillis;
    // Ein Token gilt nur einmal. Alles, was eins verbraucht, läuft deshalb nacheinander.
    private final ExecutorService worker = thread("discord-restore");
    private final ExecutorService revoker = thread("discord-revoke");
    private final AtomicBoolean working = new AtomicBoolean();
    private volatile boolean stopping;
    // Beide nur im Arbeitsfaden: bei wem es gerade nicht klappt und wie oft schon.
    private long stuck;
    private int tries;

    DiscordRestore(JdbcClient db, DiscordBot bot, DiscordLogin login, DiscordLinks links, GameSettings game, TransactionTemplate tx,
                   @Value("${app.discord-restore-pause:1200}") long pauseMillis) {
        this.db = db;
        this.bot = bot;
        this.login = login;
        this.links = links;
        this.game = game;
        this.tx = tx;
        this.pauseMillis = pauseMillis;
    }

    @PreDestroy
    void stop() {
        // Ein Abbruch mitten im Tausch würde ein Token verlieren, deshalb darf die laufende Anfrage noch fertig werden.
        stopping = true;
        revoker.shutdown();
        worker.shutdown();
        try {
            if (!worker.awaitTermination(12, TimeUnit.SECONDS)) {
                worker.shutdownNow();
            }
        } catch (InterruptedException e) {
            worker.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private static ExecutorService thread(String name) {
        return Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, name);
            thread.setDaemon(true);
            return thread;
        });
    }

    /** Merkt sich die Zustimmung zu einer bestehenden Verknüpfung. {@code token} ist {@code null}, wenn danach nicht gefragt wurde. */
    void allow(long discordId, String token) {
        if (token != null) {
            db.sql("UPDATE discord_links SET refresh_token = :token, renewed_at = now(), restore_app = :app, restore_declined = false WHERE discord_id = :id")
                    .param("token", token).param("app", bot.applicationId(), java.sql.Types.VARCHAR).param("id", discordId).update();
        }
    }

    /** Beim Anmelden fragt Discord mit. Wer seine Zustimmung im Spiel zurückgezogen hat, gibt sie damit nicht wieder. */
    void allowAgain(long discordId, String token) {
        if (db.sql("SELECT EXISTS (SELECT 1 FROM discord_links WHERE discord_id = :id AND NOT restore_declined)").param("id", discordId).query(Boolean.class).single()) {
            allow(discordId, token);
        }
    }

    /** @return {@code OFF}, {@code ASK} ohne oder {@code ALLOWED} mit Zustimmung */
    String consent(long userId) {
        // Auch wenn das Spiel nicht mehr fragt, lässt sich eine frühere Zustimmung noch zurückziehen.
        boolean on = game.getBoolean(ON);
        // Mit einer anderen Bot-Anwendung nützt die alte Zustimmung nichts, dann fragt das Spiel neu.
        boolean allowed = db.sql("SELECT refresh_token IS NOT NULL AND (NOT :on OR restore_app IS NOT DISTINCT FROM COALESCE(:app, restore_app)) FROM discord_links WHERE user_id = :id")
                .param("on", on).param("app", bot.applicationId(), java.sql.Types.VARCHAR).param("id", userId).query(Boolean.class).optional().orElse(false);
        return allowed ? "ALLOWED" : on ? "ASK" : "OFF";
    }

    /** Der Spieler zieht seine Zustimmung zurück. */
    void withdraw(long userId) {
        Optional<Consent> consent = db.sql("SELECT user_id, discord_id, refresh_token, restore_app FROM discord_links WHERE user_id = :id AND refresh_token IS NOT NULL")
                .param("id", userId).query(DiscordRestore::consent).optional();
        db.sql("UPDATE discord_links SET refresh_token = NULL, renewed_at = NULL, restore_declined = true WHERE user_id = :id").param("id", userId).update();
        consent.ifPresent(c -> revoke(c.discordId, c.token));
    }

    /** Discord beendet damit alle Zustimmungen dieses Kontos. Hat der Spieler inzwischen neu zugestimmt, bleibt es dabei. */
    private void revoke(long discordId, String token) {
        revoker.execute(() -> {
            if (db.sql("SELECT count(*) FROM discord_links WHERE discord_id = :id AND refresh_token IS NOT NULL").param("id", discordId).query(Long.class).single() == 0) {
                login.revoke(token);
            }
        });
    }

    /** Fragt Verknüpfte ohne Zustimmung höchstens dreimal. */
    boolean ask(long userId) {
        return "ASK".equals(consent(userId)) && db.sql("SELECT count(*) FROM discord_links WHERE user_id = :id AND restore_asked < 3 AND NOT restore_declined").param("id", userId)
                .query(Long.class).single() > 0 && links.remind(userId)
                && db.sql("UPDATE discord_links SET restore_asked = restore_asked + 1 WHERE user_id = :id").param("id", userId).update() > 0;
    }

    public State state() {
        Optional<Guild> guild = bot.server();
        long allowed = allowed();
        return new State(game.getBoolean(ON), links.count(), allowed, guild.map(Guild::getName).orElse(null), problem(guild, allowed), lastRun());
    }

    /** Nur, wessen Zustimmung zu der Anwendung passt, die gerade angemeldet ist. */
    private long allowed() {
        return db.sql("SELECT count(*) FROM discord_links WHERE refresh_token IS NOT NULL AND restore_app IS NOT DISTINCT FROM COALESCE(:app, restore_app)")
                .param("app", bot.applicationId(), java.sql.Types.VARCHAR).query(Long.class).single();
    }

    private String problem(Optional<Guild> guild, long allowed) {
        if (!bot.online() || guild.isEmpty()) {
            return "Der Bot ist mit keinem Server verbunden. Lade ihn auf den neuen Server ein und wähle diesen unter „Bot und Aufbau“.";
        }
        if (!login.ready()) {
            return "Unter „Bot und Aufbau“ fehlt das Client-Secret.";
        }
        if (!guild.get().getSelfMember().hasPermission(Permission.CREATE_INSTANT_INVITE)) {
            return "Dem Bot fehlt auf diesem Server das Recht „Einladung erstellen“.";
        }
        if (allowed == 0 && db.sql("SELECT count(*) FROM discord_links WHERE refresh_token IS NOT NULL").query(Long.class).single() > 0) {
            return "Die Spieler haben einer anderen Bot-Anwendung zugestimmt. Trage wieder den Token der bisherigen Anwendung ein, sonst kann der Bot niemanden holen.";
        }
        return allowed == 0 ? "Noch hat niemand zugestimmt." : null;
    }

    private Run lastRun() {
        return db.sql("SELECT * FROM discord_restores ORDER BY id DESC LIMIT 1").query((rs, i) -> {
            Map<Result, Long> counts = new EnumMap<>(Result.class);
            db.sql("SELECT restore_result, count(*) AS n FROM discord_links WHERE restore_id = :id AND restore_result IS NOT NULL GROUP BY 1")
                    .param("id", rs.getLong("id")).query(row -> {
                        counts.put(Result.valueOf(row.getString(1)), row.getLong(2));
                    });
            long open = rs.getTimestamp("finished_at") != null ? 0 : db.sql("SELECT count(*) FROM discord_links WHERE restore_id = :id AND restore_result IS NULL")
                    .param("id", rs.getLong("id")).query(Long.class).single();
            return new Run(rs.getString("guild_name"), Sql.instant(rs, "started_at"), Sql.instant(rs, "finished_at"), rs.getBoolean("stopped"), open,
                    counts.getOrDefault(Result.JOINED, 0L), counts.getOrDefault(Result.PRESENT, 0L), counts.getOrDefault(Result.REVOKED, 0L),
                    counts.getOrDefault(Result.BANNED, 0L), counts.getOrDefault(Result.FULL, 0L), counts.getOrDefault(Result.FAILED, 0L));
        }).optional().orElse(null);
    }

    /**
     * Holt alle mit Zustimmung auf den gewählten Server.
     *
     * @param typed  Name des Servers aus der Sicherheitsabfrage
     * @param record hält den Start fest, in derselben Transaktion
     */
    public void start(String typed, Consumer<String> record) {
        Optional<Guild> guild = bot.server();
        String problem = problem(guild, allowed());
        if (problem != null) {
            throw ApiException.conflict(problem);
        }
        String name = guild.orElseThrow().getName();
        if (typed == null || !typed.strip().equals(name.strip())) {
            throw ApiException.badRequest("Der Name des Servers stimmt nicht. Er heißt „" + name + "“.");
        }
        tx.executeWithoutResult(s -> {
            Long id = db.sql("INSERT INTO discord_restores (guild_id, guild_name) VALUES (:guild, :name) ON CONFLICT DO NOTHING RETURNING id")
                    .param("guild", guild.get().getIdLong()).param("name", name).query(Long.class).optional()
                    .orElseThrow(() -> ApiException.conflict("Das Zurückholen läuft schon."));
            db.sql("UPDATE discord_links SET restore_id = CASE WHEN refresh_token IS NULL OR restore_app IS DISTINCT FROM :app THEN NULL ELSE :id END, restore_result = NULL")
                    .param("id", id).param("app", bot.applicationId()).update();
            record.accept(name);
        });
        work();
    }

    /** Wer schon zurück ist, bleibt. */
    public void cancel() {
        if (db.sql("UPDATE discord_restores SET finished_at = now(), stopped = true WHERE finished_at IS NULL").update() == 0) {
            throw ApiException.conflict("Gerade wird niemand zurückgeholt.");
        }
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 90_000)
    public void tick() {
        if (!bot.online()) {
            return;
        }
        // Nach einem Neustart geht es dort weiter, wo es aufgehört hat.
        work();
    }

    private void work() {
        if (working.compareAndSet(false, true)) {
            worker.execute(() -> {
                try {
                    bringBack();
                    renew();
                    if (!stopping) {
                        bot.server().ifPresent(this::settle);
                    }
                } catch (RuntimeException e) {
                    LOG.warn("Discord: Zurückholen unterbrochen, es geht gleich weiter: {}", e.getMessage());
                } finally {
                    working.set(false);
                }
            });
        }
    }

    private void bringBack() {
        while (!stopping && !Thread.currentThread().isInterrupted()) {
            Optional<Long> run = db.sql("SELECT id FROM discord_restores WHERE finished_at IS NULL").query(Long.class).optional();
            if (run.isEmpty()) {
                return;
            }
            Optional<Consent> next = db.sql("SELECT user_id, discord_id, refresh_token, restore_app FROM discord_links WHERE restore_id = :id AND restore_result IS NULL "
                            + "AND refresh_token IS NOT NULL ORDER BY user_id LIMIT 1").param("id", run.get()).query(DiscordRestore::consent).optional();
            if (next.isEmpty()) {
                db.sql("UPDATE discord_restores SET finished_at = now() WHERE id = :id AND finished_at IS NULL").param("id", run.get()).update();
                return;
            }
            Guild guild = bot.server().filter(g -> db.sql("SELECT guild_id FROM discord_restores WHERE id = :id").param("id", run.get())
                    .query(Long.class).single() == g.getIdLong()).orElse(null);
            if (guild == null) {
                // Ohne Verbindung warten. Ein anderer Server war mit dem Start nicht gemeint.
                if (bot.server().isPresent()) {
                    halt(run.get());
                }
                return;
            }
            Outcome outcome = bring(guild, next.get());
            if (outcome.pause == Pause.HALT) {
                halt(run.get());
                return;
            }
            if (outcome.pause == Pause.LATER) {
                return;
            }
            if (outcome.pause == Pause.CHANGED) {
                continue;
            }
            db.sql("UPDATE discord_links SET restore_result = :result WHERE user_id = :user AND restore_id = :id").param("result", outcome.result.name())
                    .param("user", next.get().userId).param("id", run.get()).update();
            try {
                Thread.sleep(pauseMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void halt(long run) {
        db.sql("UPDATE discord_restores SET finished_at = now(), stopped = true WHERE id = :id AND finished_at IS NULL").param("id", run).update();
    }

    private Outcome bring(Guild guild, Consent consent) {
        if (!guild.getSelfMember().hasPermission(Permission.CREATE_INSTANT_INVITE)) {
            LOG.warn("Discord: Zurückholen angehalten, dem Bot fehlt das Recht „Einladung erstellen“.");
            return Outcome.of(Pause.HALT);
        }
        // Mit dem Token einer anderen Anwendung antwortet Discord, als hätte der Spieler widerrufen. Es wäre dann verloren.
        if (!java.util.Objects.equals(consent.app, bot.applicationId())) {
            return Outcome.of(Pause.LATER);
        }
        try {
            if (bot.isMember(consent.discordId)) {
                return Outcome.of(Result.PRESENT);
            }
            DiscordLogin.Renewal renewal = login.renew(consent.token);
            if (renewal == null) {
                // Ohne Antwort oder mit falschem Client-Secret ginge es beim Nächsten genauso.
                return Outcome.of(again(consent) ? Pause.LATER : Pause.HALT);
            }
            if (!keep(consent, renewal)) {
                return Outcome.of(Pause.CHANGED);
            }
            if (renewal.access() == null) {
                return Outcome.of(Result.REVOKED);
            }
            guild.addMember(renewal.access(), UserSnowflake.fromId(consent.discordId)).complete();
            return Outcome.of(Result.JOINED);
        } catch (IllegalArgumentException e) {
            // So meldet die Bibliothek jemanden, den sie schon auf dem Server kennt.
            return Outcome.of(Result.PRESENT);
        } catch (ErrorResponseException e) {
            LOG.info("Discord: Mitglied nicht zurückgeholt: {} {}", e.getErrorCode(), e.getMeaning());
            return switch (e.getErrorCode()) {
                case 30001 -> Outcome.of(Result.FULL);
                case 40007 -> Outcome.of(Result.BANNED);
                case 50025 -> Outcome.of(Result.REVOKED);
                case 50013 -> Outcome.of(Pause.HALT);
                default -> (e.isServerError() || e.getErrorCode() <= 0) && again(consent) ? Outcome.of(Pause.LATER) : Outcome.of(Result.FAILED);
            };
        }
    }

    /** Ist Discord gestört, wartet der Lauf. An einem einzelnen Mitglied bleibt er aber nicht ewig hängen. */
    private boolean again(Consent consent) {
        tries = stuck == consent.discordId ? tries + 1 : 1;
        stuck = consent.discordId;
        return tries < TRIES;
    }

    /** Hält die Zustimmungen gültig und bemerkt, wer sie auf Discord zurückgezogen hat. */
    private void renew() {
        if (!login.ready()) {
            return;
        }
        for (Consent consent : db.sql("SELECT user_id, discord_id, refresh_token, restore_app FROM discord_links WHERE refresh_token IS NOT NULL AND restore_app = :app "
                        + "AND renewed_at < now() - make_interval(days => :days) ORDER BY renewed_at LIMIT :limit").param("app", bot.applicationId(), java.sql.Types.VARCHAR).param("days", RENEW_DAYS).param("limit", RENEW_BATCH)
                .query(DiscordRestore::consent).list()) {
            DiscordLogin.Renewal renewal = stopping ? null : login.renew(consent.token);
            if (renewal == null) {
                return;
            }
            keep(consent, renewal);
        }
    }

    /** @return {@code false}, wenn der Spieler in der Zwischenzeit neu zugestimmt oder zurückgezogen hat, dann gilt das */
    private boolean keep(Consent consent, DiscordLogin.Renewal renewal) {
        boolean kept = db.sql("UPDATE discord_links SET refresh_token = :next, renewed_at = now() WHERE discord_id = :id AND refresh_token = :old")
                .param("next", renewal.refresh(), java.sql.Types.VARCHAR).param("id", consent.discordId).param("old", consent.token).update() > 0;
        if (!kept && renewal.refresh() != null) {
            revoke(consent.discordId, renewal.refresh());
        }
        return kept;
    }

    private static Consent consent(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new Consent(rs.getLong("user_id"), rs.getLong("discord_id"), rs.getString("refresh_token"), rs.getString("restore_app"));
    }

    /**
     * Löst Verknüpfungen von Spielern, die von sich aus gegangen sind. Bei einem Rauswurf, Bann oder wenn auf einmal viele fehlen, bleiben sie:
     * Nach einem Angriff ließe sich sonst niemand mehr zurückholen.
     */
    private void settle(Guild guild) {
        if (!game.getBoolean(UNLINK)) {
            db.sql("UPDATE discord_links SET left_at = NULL, left_guild = NULL WHERE left_at IS NOT NULL").update();
            return;
        }
        Map<Long, Instant> due = new HashMap<>();
        db.sql("SELECT discord_id, left_at FROM discord_links WHERE left_guild = :guild AND NOT left_kept AND left_at < now() - make_interval(mins => :minutes)")
                .param("guild", guild.getIdLong()).param("minutes", SETTLE_MINUTES).query(row -> {
                    due.put(row.getLong("discord_id"), Sql.instant(row, "left_at"));
                });
        if (due.isEmpty()) {
            db.sql("DELETE FROM discord_departures WHERE left_at < now() - interval '1 day' AND NOT EXISTS (SELECT 1 FROM discord_links WHERE left_at IS NOT NULL AND NOT left_kept)")
                    .update();
            return;
        }
        if (!guild.getSelfMember().hasPermission(Permission.VIEW_AUDIT_LOGS)) {
            LOG.warn("Discord: Ohne das Recht „Audit-Log anzeigen“ weiß der Bot nicht, wer freiwillig gegangen ist. Die Verknüpfungen bleiben.");
            return;
        }
        // Der Bot kann lange weg gewesen sein. Entscheidend ist deshalb, was um den Zeitpunkt des Verlassens herum geschah.
        Instant since = due.values().stream().min(Instant::compareTo).orElseThrow().minus(SLACK);
        Map<Long, Instant> removed = new HashMap<>();
        boolean many = removals(guild, ActionType.KICK, since, removed) | removals(guild, ActionType.BAN, since, removed);
        Map<Long, Instant> pruned = new HashMap<>();
        removals(guild, ActionType.PRUNE, since, pruned);
        due.forEach((id, left) -> {
            try {
                boolean kicked = removed.containsKey(id) && !removed.get(id).isBefore(left.minus(SLACK));
                boolean prune = pruned.values().stream().anyMatch(at -> Duration.between(left, at).abs().toMinutes() < ATTACK_MINUTES);
                long gone = departures(guild, left);
                long attack = game.getLong(ATTACK);
                if (many || kicked || prune || gone >= attack) {
                    db.sql("UPDATE discord_links SET left_kept = true WHERE discord_id = :id AND left_at IS NOT NULL").param("id", id).update();
                } else if (gone * 3 >= attack && left.isAfter(Instant.now().minusSeconds(60L * ATTACK_MINUTES))) {
                    LOG.info("Discord: Auffällig viele sind gegangen. Ob es ein Angriff ist, zeigt sich nach einer Stunde.");
                } else if (bot.isMember(id)) {
                    links.returned(id);
                } else if (links.unlinkLeft(id)) {
                    bot.unlinked();
                }
            } catch (RuntimeException e) {
                LOG.warn("Discord: Ob ein Mitglied gegangen ist, klärt sich später: {}", e.getMessage());
            }
        });
    }

    /** Wie viele in der Stunde davor und danach gegangen sind. */
    private long departures(Guild guild, Instant left) {
        return db.sql("SELECT count(*) FROM discord_departures WHERE guild_id = :guild AND left_at BETWEEN :from AND :to").param("guild", guild.getIdLong())
                .param("from", Sql.ts(left.minusSeconds(60L * ATTACK_MINUTES))).param("to", Sql.ts(left.plusSeconds(60L * ATTACK_MINUTES)))
                .query(Long.class).single();
    }

    /**
     * Liest den Audit-Log vom neuesten Eintrag zurück.
     *
     * @param last wen es betraf und wann zuletzt, bei einer Massenentfernung ohne Kennung
     * @return ob es so viele waren, dass nur ein Angriff infrage kommt
     */
    private static boolean removals(Guild guild, ActionType type, Instant since, Map<Long, Instant> last) {
        int count = 0;
        for (AuditLogEntry entry : guild.retrieveAuditLogs().type(type).limit(100).cache(false)) {
            Instant at = entry.getTimeCreated().toInstant();
            if (at.isBefore(since)) {
                return false;
            }
            last.merge(type == ActionType.PRUNE ? entry.getIdLong() : entry.getTargetIdLong(), at, (a, b) -> a.isAfter(b) ? a : b);
            if (++count >= MANY_REMOVALS) {
                return true;
            }
        }
        return false;
    }
}
