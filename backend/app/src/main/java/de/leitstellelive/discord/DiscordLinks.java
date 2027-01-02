package de.leitstellelive.discord;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Sql;
import de.leitstellelive.economy.EconomyService;
import de.leitstellelive.medals.MedalPlan;
import de.leitstellelive.medals.MedalService;
import de.leitstellelive.statistics.StatisticsService;
import de.leitstellelive.ranks.RankService;
import de.leitstellelive.core.GameEvents.DiscordLinkChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.users.RateLimiter;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.stream.Stream;
import java.util.stream.Collectors;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.components.label.Label;
import net.dv8tion.jda.api.components.textinput.TextInput;
import net.dv8tion.jda.api.components.textinput.TextInputStyle;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.modals.Modal;
import net.dv8tion.jda.api.requests.ErrorResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Verknüpft Spielkonto und Discord-Konto. Den Code holt der Spieler im angemeldeten Spiel und gibt ihn auf Discord ein, so ist beides
 * bewiesen, ohne dass jemand ein Passwort nennt.
 */
@Component
public class DiscordLinks {

    private static final Logger LOG = LoggerFactory.getLogger(DiscordLinks.class);

    /** @param rankId Rang als Spieler */
    public record Link(long userId, String player, String discordId, String discordName, long rankId, Instant linkedAt) {
    }

    public record Code(String code, Instant expiresAt) {
    }

    /** @param ranks Rang als Spieler und im Team, zum Beispiel {@code 7:ADMIN} */
    private record Due(long userId, long discordId, String ranks) {
    }

    /** Ohne Zeichen, die sich leicht verwechseln lassen. */
    private static final String LETTERS = "ABCDEFGHJKMNPQRSTUVWXYZ23456789";
    private static final int LENGTH = 8;
    static final String REWARD = "economy.discordLinkCredits";
    private static final Duration VALID = Duration.ofMinutes(30);
    /** So lange kann der Bot noch sagen, dass ein Code abgelaufen ist. */
    private static final Duration REMEMBERED = Duration.ofDays(1);
    /** Platz für alles, was jemand aus Versehen mit einfügt, auch für einen ganzen Wochencode. */
    private static final int TYPED = 60;
    private static final int BATCH = 20;
    private static final int RANKING_DAYS = 7;
    private static final int SHOWN_MEDALS = 5;
    private static final String SELECT = "SELECT l.*, u.name AS player, " + RankService.SQL
            + " AS rank_id FROM discord_links l JOIN users u ON u.id = l.user_id ";

    private final JdbcClient db;
    private final DiscordSettings settings;
    private final DiscordCrew crew;
    private final DiscordRanks ranks;
    private final DiscordBase base;
    private final GameSettings game;
    private final RateLimiter limiter;
    private final StatisticsService statistics;
    private final EconomyService economy;
    private final MedalService medals;
    private final TransactionTemplate tx;
    private final ApplicationEventPublisher events;
    private final SecureRandom random = new SecureRandom();

    DiscordLinks(JdbcClient db, DiscordSettings settings, DiscordCrew crew, DiscordRanks ranks, DiscordBase base, GameSettings game, RateLimiter limiter,
                 StatisticsService statistics, EconomyService economy, MedalService medals, TransactionTemplate tx, ApplicationEventPublisher events) {
        this.db = db;
        this.settings = settings;
        this.crew = crew;
        this.ranks = ranks;
        this.base = base;
        this.game = game;
        this.limiter = limiter;
        this.statistics = statistics;
        this.economy = economy;
        this.medals = medals;
        this.tx = tx;
        this.events = events;
    }

    public List<Link> list(int limit) {
        return db.sql(SELECT + "ORDER BY l.linked_at DESC LIMIT :limit").param("limit", limit).query(DiscordLinks::link).list();
    }

    public long count() {
        return db.sql("SELECT count(*) FROM discord_links").query(Long.class).single();
    }

    /** Merkt sich eine Erinnerung an das Verknüpfen. @return ob seit der letzten genug Zeit vergangen ist */
    boolean remind(long userId) {
        long days = game.getLong("discord.reminderDays");
        return days > 0 && db.sql("UPDATE users SET discord_reminded_at = now() WHERE id = :id "
                        + "AND (discord_reminded_at IS NULL OR discord_reminded_at < now() - make_interval(days => :days))")
                .param("id", userId).param("days", (int) days).update() > 0;
    }

    public Optional<Link> ofUser(long userId) {
        return db.sql(SELECT + "WHERE l.user_id = :id").param("id", userId).query(DiscordLinks::link).optional();
    }

    Optional<Link> ofMember(long discordId) {
        return db.sql(SELECT + "WHERE l.discord_id = :id").param("id", discordId).query(DiscordLinks::link).optional();
    }

    private static Link link(java.sql.ResultSet rs, int row) throws java.sql.SQLException {
        return new Link(rs.getLong("user_id"), rs.getString("player"), rs.getString("discord_id"), rs.getString("discord_name"),
                rs.getLong("rank_id"), Sql.instant(rs, "linked_at"));
    }

    /**
     * Code für das eigene Konto. Ein zweites Fenster oder eine neu geladene Seite bekommt denselben, solange er gilt, und seine Zeit
     * beginnt von vorn. Sonst wäre der Code, den der Spieler gerade abtippt, ohne sein Wissen ungültig.
     *
     * @param fresh auf jeden Fall ein neuer, der frühere gilt dann nicht mehr
     */
    public Code code(long userId, boolean fresh) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < LENGTH; i++) {
            text.append(LETTERS.charAt(random.nextInt(LETTERS.length())));
        }
        Instant until = Sql.now().plus(VALID);
        String code = db.sql("INSERT INTO discord_link_codes AS c (user_id, code, expires_at) VALUES (:user, :code, :until) ON CONFLICT (user_id) DO UPDATE SET "
                        + "code = CASE WHEN c.expires_at > now() AND NOT :fresh THEN c.code ELSE excluded.code END, expires_at = excluded.expires_at RETURNING code")
                .param("user", userId).param("code", text.toString()).param("until", Sql.ts(until)).param("fresh", fresh).query(String.class).single();
        return new Code(code, until);
    }

    public boolean unlink(long userId) {
        boolean gone = db.sql("DELETE FROM discord_links WHERE user_id = :id").param("id", userId).update() > 0;
        if (gone) {
            events.publishEvent(new DiscordLinkChanged(userId));
        }
        return gone;
    }

    void forgetCodes() {
        db.sql("DELETE FROM discord_link_codes WHERE expires_at < :before").param("before", Sql.ts(Sql.now().minus(REMEMBERED))).update();
    }

    /** Beim nächsten Abgleich bekommen alle ihre Rollen neu, zum Beispiel nach dem Leeren des Servers. */
    void refresh() {
        db.sql("UPDATE discord_links SET level = NULL").update();
    }

    /** Ein Mitglied hat den Server verlassen. Was mit der Verknüpfung geschieht, entscheidet {@link DiscordRestore} etwas später. */
    void left(long discordId, long guildId) {
        db.sql("WITH gone AS (UPDATE discord_links SET left_at = now(), left_guild = :guild, left_kept = false WHERE discord_id = :id RETURNING left_at) "
                + "INSERT INTO discord_departures (guild_id, left_at) SELECT :guild, left_at FROM gone").param("guild", guildId).param("id", discordId).update();
    }

    void returned(long discordId) {
        // Wen der Bot zurückholt, der zählt bei einem Angriff weiter mit.
        if (!broughtBack(discordId)) {
            db.sql("DELETE FROM discord_departures d USING discord_links l WHERE l.discord_id = :id AND d.guild_id = l.left_guild AND d.left_at = l.left_at")
                    .param("id", discordId).update();
        }
        db.sql("UPDATE discord_links SET left_at = NULL, left_guild = NULL, left_kept = false WHERE discord_id = :id AND left_at IS NOT NULL")
                .param("id", discordId).update();
    }

    /** Nur, wer in der Zwischenzeit nicht zurückgekommen ist. */
    boolean unlinkLeft(long discordId) {
        Optional<Long> user = db.sql("DELETE FROM discord_links WHERE discord_id = :id AND left_at IS NOT NULL AND NOT left_kept RETURNING user_id")
                .param("id", discordId).query(Long.class).optional();
        user.ifPresent(id -> events.publishEvent(new DiscordLinkChanged(id)));
        return user.isPresent();
    }

    /** Ob der Bot dieses Mitglied gerade zurückholt. */
    boolean broughtBack(long discordId) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM discord_links l JOIN discord_restores r ON r.id = l.restore_id WHERE l.discord_id = :id AND r.finished_at IS NULL)")
                .param("id", discordId).query(Boolean.class).single();
    }

    void refresh(long discordId) {
        db.sql("UPDATE discord_links SET level = NULL WHERE discord_id = :id").param("id", discordId).update();
    }

    Modal form() {
        return Modal.create("link:code", "Spielkonto verknüpfen").addComponents(Label.of("Code aus dem Spiel",
                "Acht Zeichen aus dem Spiel, nicht der Wochencode.",
                TextInput.create("code", TextInputStyle.SHORT).setRequiredRange(1, TYPED).build())).build();
    }

    /** @return Antwort für das Mitglied */
    @Transactional
    public String redeem(long discordId, String discordName, String entered) {
        if (!settings.options().link().on()) {
            return "Das Verknüpfen ist zurzeit abgeschaltet.";
        }
        limiter.check("discord-link:" + discordId, 10, Duration.ofMinutes(30));
        Set<String> typed = candidates(entered);
        Optional<Long> user = db.sql("DELETE FROM discord_link_codes WHERE code IN (:codes) AND expires_at > now() RETURNING user_id")
                .param("codes", typed).query(Long.class).list().stream().findFirst();
        if (user.isEmpty()) {
            return refusal(discordId, typed);
        }
        long credits = link(user.get(), discordId, discordName);
        return "Verknüpft mit dem Spielkonto **" + ofUser(user.get()).orElseThrow().player + "**. Deine Rollen kommen gleich."
                + (credits == 0 ? "" : " Dafür bekommst du **" + String.format(Locale.GERMANY, "%,d", credits) + " Credits**.");
    }

    /** Der Code, wie er dasteht, und jedes einzelne Wort, falls zum Beispiel „Code:“ mit eingefügt wurde. */
    private static Set<String> candidates(String entered) {
        String text = entered.toUpperCase(Locale.ROOT);
        Set<String> found = new LinkedHashSet<>();
        found.add(WeeklyCodes.plain(text));
        String[] words = text.split("[^A-Z0-9]+");
        for (int i = 0; i < words.length; i++) {
            // Auch in zwei Hälften abgetippt.
            String pair = i + 1 < words.length ? words[i] + words[i + 1] : "";
            Stream.of(words[i], pair).filter(word -> word.length() == LENGTH).forEach(found::add);
        }
        return found;
    }

    /** Warum der Code nicht gilt. Meist ist es ein anderer Code des Spiels oder er wurde schon angenommen. */
    private String refusal(long discordId, Set<String> typed) {
        String where = "Den richtigen Code bekommst du im Spiel bei „Discord“ mit „Code holen“, er hat " + LENGTH + " Zeichen.";
        if (known("SELECT EXISTS (SELECT 1 FROM discord_link_codes WHERE code IN (:codes))", typed)) {
            LOG.info("Verknüpfen abgelehnt: Code abgelaufen");
            return "Dieser Code ist abgelaufen. Hol dir im Spiel mit „Code holen“ einen neuen, er gilt " + VALID.toMinutes() + " Minuten.";
        }
        if (known("SELECT EXISTS (SELECT 1 FROM weekly_codes WHERE strpos(:text, replace(code, '-', '')) > 0)", typed)) {
            LOG.info("Verknüpfen abgelehnt: Wochencode eingegeben");
            return "Das ist ein **Wochencode**. Mit ihm bekommst du im Spiel Credits, verknüpfen kannst du damit nicht. " + where;
        }
        if (known("SELECT EXISTS (SELECT 1 FROM deck_codes WHERE code IN (:codes))", typed)) {
            LOG.info("Verknüpfen abgelehnt: Code für das Stream Deck eingegeben");
            return "Das ist der Code für das **Stream Deck**. " + where;
        }
        if (known("SELECT EXISTS (SELECT 1 FROM creator_codes WHERE upper(regexp_replace(code, '[^A-Za-z0-9]', '', 'g')) IN (:codes))", typed)) {
            LOG.info("Verknüpfen abgelehnt: Creator-Code eingegeben");
            return "Das ist ein **Creator-Code**, den gibst du im Spiel ein. " + where;
        }
        Optional<Link> own = ofMember(discordId);
        if (own.isPresent()) {
            LOG.info("Verknüpfen abgelehnt: unbekannter Code, aber schon verknüpft");
            return "Dein Discord-Konto ist schon mit dem Spielkonto **" + own.get().player + "** verknüpft, du brauchst keinen Code mehr. "
                    + "Willst du ein anderes Spielkonto verknüpfen, melde dich im Spiel damit an und hol dir dort einen neuen.";
        }
        int length = typed.iterator().next().length();
        LOG.info("Verknüpfen abgelehnt: unbekannter Code mit {} Zeichen", length);
        return (length == LENGTH ? "Diesen Code gibt es nicht. Vielleicht hast du dir inzwischen einen neuen geholt, dann gilt nur der neueste. "
                : "Das ist kein Code zum Verknüpfen. ") + where + " Am sichersten kopierst du ihn.";
    }

    private boolean known(String sql, Set<String> codes) {
        return db.sql(sql).param("codes", codes).param("text", codes.iterator().next()).query(Boolean.class).single();
    }

    /** Ob das der gültige Code dieses Spielers zum Verknüpfen ist. */
    boolean issued(long userId, String code) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM discord_link_codes WHERE user_id = :user AND code = :code AND expires_at > now())").param("user", userId).param("code", code)
                .query(Boolean.class).single();
    }

    /**
     * Eine frühere Verknüpfung eines der beiden Konten endet damit.
     *
     * @return Belohnung in Credits, 0 ohne
     */
    @Transactional
    public long link(long userId, long discordId, String discordName) {
        // Dieselben beiden Konten: Die Zustimmung zum Zurückholen bleibt, nur die Rollen kommen neu.
        if (db.sql("UPDATE discord_links SET discord_name = :name, level = NULL, linked_at = now(), left_at = NULL, left_guild = NULL, left_kept = false "
                + "WHERE user_id = :user AND discord_id = :discord").param("name", discordName).param("user", userId).param("discord", discordId).update() > 0) {
            db.sql("DELETE FROM discord_link_codes WHERE user_id = :user").param("user", userId).update();
            events.publishEvent(new DiscordLinkChanged(userId));
            return reward(userId, discordId);
        }
        db.sql("DELETE FROM discord_links WHERE discord_id = :discord OR user_id = :user RETURNING user_id").param("discord", discordId)
                .param("user", userId).query(Long.class).list().stream().filter(id -> id != userId).forEach(id -> events.publishEvent(new DiscordLinkChanged(id)));
        events.publishEvent(new DiscordLinkChanged(userId));
        db.sql("INSERT INTO discord_links (user_id, discord_id, discord_name) VALUES (:user, :discord, :name)")
                .param("user", userId).param("discord", discordId).param("name", discordName).update();
        db.sql("DELETE FROM discord_link_codes WHERE user_id = :user").param("user", userId).update();
        return reward(userId, discordId);
    }

    boolean on() {
        return settings.options().link().on();
    }

    /** So viele Credits bringt dem Konto das Verknüpfen noch. */
    long open(long userId) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM discord_link_rewards WHERE user_id = :id)").param("id", userId)
                .query(Boolean.class).single() ? 0 : game.getLong(REWARD);
    }

    /** Jedes Spielkonto und jedes Discord-Konto zählt nur einmal. Braucht eine laufende Transaktion. */
    private long reward(long userId, long discordId) {
        long credits = game.getLong(REWARD);
        if (credits <= 0 || db.sql("INSERT INTO discord_link_rewards (discord_id, user_id) VALUES (:discord, :user) ON CONFLICT DO NOTHING")
                .param("discord", discordId).param("user", userId).update() == 0) {
            return 0;
        }
        economy.book(userId, credits, "Discord verknüpft", "discord", null);
        return credits;
    }

    /** Wer schon verknüpft war, bevor es die Belohnung gab, bekommt sie beim nächsten Start. */
    @EventListener(ApplicationReadyEvent.class)
    public void rewardEarlier() {
        if (game.getLong(REWARD) <= 0) {
            return;
        }
        db.sql("SELECT user_id FROM discord_links l WHERE NOT EXISTS (SELECT 1 FROM discord_link_rewards r "
                        + "WHERE r.user_id = l.user_id OR r.discord_id = l.discord_id) ORDER BY user_id").query(Long.class).list()
                .forEach(this::rewardLate);
    }

    /** Eine Gutschrift, die scheitert, darf den Start nicht verhindern. Sie kommt beim nächsten Mal. */
    private void rewardLate(long user) {
        try {
            tx.executeWithoutResult(s -> db.sql("SELECT discord_id FROM discord_links WHERE user_id = :id FOR UPDATE")
                    .param("id", user).query(Long.class).optional().ifPresent(discord -> reward(user, discord)));
        } catch (RuntimeException e) {
            LOG.warn("Credits für das Verknüpfen nicht gebucht (Konto {})", user, e);
        }
    }

    /**
     * Vergibt die Rollen für Verknüpfte, deren Stufe sich geändert hat, und nimmt sie denen, deren Verknüpfung weg ist.
     *
     * @return ob noch jemand wartet
     */
    boolean sync(Guild guild) {
        for (long id : db.sql("SELECT discord_id FROM discord_leftovers WHERE kind = 'MEMBER' LIMIT :limit").param("limit", BATCH)
                .query(Long.class).list()) {
            // Wer inzwischen neu verknüpft ist, bekommt gleich die passenden Rollen.
            if (ofMember(id).isEmpty()) {
                strip(guild, id);
            }
            db.sql("DELETE FROM discord_leftovers WHERE kind = 'MEMBER' AND discord_id = :id").param("id", id).update();
        }
        if (role(guild, DiscordSetup.LINKED).isEmpty()) {
            return false;
        }
        // An den Teamrängen hängen die Räume des Teams, also gibt es sie auch, wenn das Spiel Teamränge sonst nicht zeigt.
        List<String> staff = crew.groups().keySet().stream().map(Enum::name).toList();
        // Aufstiege zuerst, danach alle, die ihre Rollen neu bekommen.
        List<Due> open = db.sql("SELECT * FROM (SELECT l.user_id, l.discord_id, l.level, " + RankService.ROLE
                        + " || ':' || CASE WHEN :tags OR u.role IN (:staff) THEN u.role ELSE 'PLAYER' END AS now_level FROM discord_links l "
                        + "JOIN users u ON u.id = l.user_id) x WHERE level IS DISTINCT FROM now_level ORDER BY level IS NULL, user_id LIMIT :limit").param("limit", BATCH)
                .param("tags", game.getBoolean("feature.staffTags")).param("staff", staff)
                .query((rs, i) -> new Due(rs.getLong("user_id"), rs.getLong("discord_id"), rs.getString("now_level"))).list();
        open.forEach(due -> {
                    try {
                        Member member = guild.retrieveMemberById(due.discordId).complete();
                        give(guild, member, due.ranks);
                    } catch (ErrorResponseException e) {
                        // Wer nicht auf dem Server ist, bekommt die Rollen beim Beitritt.
                        if (e.getErrorResponse() != ErrorResponse.UNKNOWN_MEMBER && e.getErrorResponse() != ErrorResponse.UNKNOWN_USER) {
                            throw e;
                        }
                    }
                    db.sql("UPDATE discord_links SET level = :level WHERE user_id = :user").param("level", due.ranks)
                            .param("user", due.userId).update();
                });
        return open.size() == BATCH;
    }

    /** @param ranks {@code null} nimmt alle Rollen */
    private void give(Guild guild, Member member, String ranks) {
        String[] parts = ranks == null ? new String[] {"", ""} : ranks.split(":");
        // Erst die neue Rolle, dann die alte weg, sonst stünde das Mitglied kurz ohne Rang da.
        String rank = DiscordRanks.PLAYER + parts[0];
        String team = DiscordRanks.TEAM + parts[1];
        set(guild, member, rank, true);
        set(guild, member, team, true);
        for (String prefix : List.of(DiscordRanks.PLAYER, DiscordRanks.TEAM)) {
            settings.objects(guild.getIdLong(), prefix).forEach((key, id) -> {
                Role role = key.equals(rank) || key.equals(team) ? null : guild.getRoleById(id);
                if (role != null && member.getUnsortedRoles().contains(role) && guild.getSelfMember().canInteract(role)) {
                    guild.removeRoleFromMember(member, role).complete();
                }
            });
        }
        set(guild, member, DiscordSetup.LINKED, ranks != null);
        base.touch(member.getIdLong());
    }

    private void strip(Guild guild, long discordId) {
        try {
            give(guild, guild.retrieveMemberById(discordId).complete(), null);
        } catch (ErrorResponseException e) {
            // Wer nicht mehr auf dem Server ist, hat auch keine Rollen.
            if (e.getErrorResponse() != ErrorResponse.UNKNOWN_MEMBER && e.getErrorResponse() != ErrorResponse.UNKNOWN_USER) {
                throw e;
            }
        }
    }

    private void set(Guild guild, Member member, String key, boolean wanted) {
        // Steht eine Rolle über der des Bots, bleibt sie, wie sie ist. Das darf die anderen nicht aufhalten.
        role(guild, key).filter(guild.getSelfMember()::canInteract).filter(role -> member.getUnsortedRoles().contains(role) != wanted).ifPresent(role ->
                (wanted ? guild.addRoleToMember(member, role) : guild.removeRoleFromMember(member, role)).complete());
    }

    private Optional<Role> role(Guild guild, String key) {
        OptionalLong id = settings.object(guild.getIdLong(), key);
        return id.isPresent() ? Optional.ofNullable(guild.getRoleById(id.getAsLong())) : Optional.empty();
    }

    /** Kurzes Profil für den Befehl {@code /profil}. */
    void profile(EmbedBuilder embed, long discordId) {
        Link link = ofMember(discordId).orElseThrow(() ->
                ApiException.notFound("Dein Discord-Konto ist noch mit keinem Spielkonto verknüpft."));
        long buildings = count("buildings", link.userId);
        long vehicles = count("vehicles", link.userId);
        embed.setTitle("🪪 " + link.player).addField("🏅 Rang", ranks.name(link.rankId), true)
                .addField("🏢 Gebäude", String.valueOf(buildings), true).addField("🚒 Fahrzeuge", String.valueOf(vehicles), true);
        db.sql("SELECT r.icon || ' ' || r.name || ', noch ' || replace(to_char(r.points - u.rank_points, 'FM999,999,999,999'), ',', '.') || ' Punkte' FROM users u JOIN player_ranks r ON r.points > u.rank_points "
                        + "WHERE u.id = :id ORDER BY r.points LIMIT 1").param("id", link.userId).query(String.class).optional()
                .ifPresent(next -> embed.addField("⏭️ Nächster Rang", next, false));
        if (medals.enabled()) {
            embed.addField("🎖️ Auszeichnungen", medals.of(link.userId).size() + ", mehr dazu mit /auszeichnungen", false);
        }
        statistics.top(RANKING_DAYS).stream().filter(r -> r.userId() == link.userId).findFirst().ifPresent(r -> embed.addField(
                "📈 Letzte 7 Tage", "Platz " + r.rank() + " mit " + r.missions() + " Einsätzen", false));
    }

    /** Die zuletzt verliehenen Auszeichnungen und die, bei denen am wenigsten fehlt, für den Befehl {@code /auszeichnungen}. */
    void medals(EmbedBuilder embed, long discordId) {
        Link link = ofMember(discordId).orElseThrow(() ->
                ApiException.notFound("Dein Discord-Konto ist noch mit keinem Spielkonto verknüpft."));
        if (!medals.enabled()) {
            throw ApiException.conflict("Auszeichnungen gibt es im Spiel gerade nicht.");
        }
        List<MedalService.Progress> all = medals.progress(link.userId);
        String earned = all.stream().filter(p -> p.earnedAt() != null).sorted(Comparator.comparing(MedalService.Progress::earnedAt).reversed()).limit(SHOWN_MEDALS)
                .map(p -> "🎖️ " + escape(p.medal().name()) + " · <t:" + p.earnedAt().getEpochSecond() + ":d>").collect(Collectors.joining("\n"));
        String next = all.stream().filter(p -> p.earnedAt() == null && p.medal().metric() != MedalPlan.Metric.MANUAL && p.value() > 0)
                .sorted(Comparator.comparingDouble((MedalService.Progress p) -> (double) p.value() / p.medal().target()).reversed()).limit(SHOWN_MEDALS)
                .map(p -> "**" + escape(p.medal().name()) + "** · " + number(p.value()) + " von " + number(p.medal().target())).collect(Collectors.joining("\n"));
        embed.setTitle("🎖️ Auszeichnungen von " + escape(link.player))
                .setDescription(all.stream().filter(p -> p.earnedAt() != null).count() + " verliehen")
                .addField("Zuletzt verliehen", earned.isEmpty() ? "Noch keine. Die erste kommt schnell." : earned, false);
        if (!next.isEmpty()) {
            embed.addField("Bald geschafft", next, false);
        }
    }

    private static String escape(String text) {
        return net.dv8tion.jda.api.utils.MarkdownSanitizer.escape(text);
    }

    private static String number(long value) {
        return String.format(Locale.GERMANY, "%,d", value);
    }

    private long count(String table, long userId) {
        return db.sql("SELECT count(*) FROM " + table + " WHERE user_id = :id").param("id", userId).query(Long.class).single();
    }

    /** Die zehn Besten der letzten Tage. */
    String ranking() {
        StringBuilder text = new StringBuilder();
        List<StatisticsService.Rank> top = statistics.top(RANKING_DAYS).stream().limit(10).toList();
        for (StatisticsService.Rank r : top) {
            text.append(r.rank() == 1 ? "🥇" : r.rank() == 2 ? "🥈" : r.rank() == 3 ? "🥉" : "**" + r.rank() + ".**").append(' ')
                    .append(net.dv8tion.jda.api.utils.MarkdownSanitizer.escape(r.name())).append(" · ").append(r.missions())
                    .append(r.missions() == 1 ? " Einsatz\n" : " Einsätze\n");
        }
        return top.isEmpty() ? "In den letzten 7 Tagen hat noch niemand einen Einsatz beendet." : text.toString();
    }
}
