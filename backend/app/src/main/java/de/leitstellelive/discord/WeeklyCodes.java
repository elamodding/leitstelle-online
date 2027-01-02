package de.leitstellelive.discord;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.WorldChanged;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.discord.DiscordLife.WeeklyCode;
import de.leitstellelive.economy.EconomyService;
import java.security.SecureRandom;
import java.sql.Types;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.components.actionrow.ActionRow;
import net.dv8tion.jda.api.components.buttons.Button;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.channel.middleman.StandardGuildMessageChannel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.ErrorResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Jede Woche ein neuer Code, den es nur auf Discord gibt. Im Spiel eingegeben bringt er Credits, je Spieler einmal. Er gilt,
 * bis der nächste auf Discord steht.
 */
@Component
@ConditionalOnWebApplication
public class WeeklyCodes {

    /**
     * Der geltende Code, wie ihn ein Spieler sieht. Den Code selbst verrät das Spiel nicht.
     *
     * @param redeemed der Spieler hat ihn schon eingelöst
     * @param nextAt   dann kommt voraussichtlich der nächste
     * @param locked   dieser Spieler muss dafür erst sein Konto verknüpfen
     */
    public record Offer(long id, long credits, boolean redeemed, Instant nextAt, boolean locked) {
    }

    /** @param postedAt fehlt, solange der Code noch nicht auf Discord steht */
    public record Entry(long id, String code, long credits, Instant postedAt, long uses) {
    }

    /**
     * @param nextAt dann kommt der nächste, {@code null}, wenn zurzeit keiner kommen kann
     * @param hint   warum gerade keiner kommt oder niemand benachrichtigt wird
     * @param codes  der neueste zuerst
     */
    public record State(Instant nextAt, String hint, List<Entry> codes) {
    }

    /** @param linkedOnly steht so in der Nachricht auf Discord */
    private record Code(long id, String code, long credits, Instant createdAt, Long channelId, Long messageId, boolean linkedOnly) {
    }

    static final String NAME = "🔑┃wochencode";
    static final String TOPIC = "Jede Woche ein neuer Code mit Credits, nur hier auf Discord";
    private static final List<String> AREAS = List.of("category:fun", "category:news", "category:start");
    /** Ein Code, der von Hand oder zum ersten Mal kommt, soll nicht schon am nächsten Tag ablaufen. */
    private static final Duration LEAST = Duration.ofDays(3);
    private static final int SHOWN = 12;
    private static final List<String> WORDS = List.of("BLAULICHT", "MARTINSHORN", "DREHLEITER", "RETTUNGSWAGEN", "LEITSTELLE", "FUNKSPRUCH",
            "LOESCHZUG", "HYDRANT", "STREIFENWAGEN", "NOTARZT", "WACHALARM", "EINSATZLEITER", "RUESTWAGEN", "STRAHLROHR", "MELDER", "WARNWESTE",
            "BERGWACHT", "HUBSCHRAUBER", "ATEMSCHUTZ", "SCHLAUCHBOOT", "RETTUNGSHUND", "NACHTSCHICHT", "DISPONENT", "KETTENSAEGE");
    /** Ohne Zeichen, die man verwechselt. */
    private static final String SIGNS = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
    private static final Logger LOG = LoggerFactory.getLogger(WeeklyCodes.class);

    private final DiscordSettings settings;
    private final DiscordNotices notices;
    private final DiscordClips clips;
    private final DiscordLinks links;
    private final GameAddress address;
    private final GameSettings game;
    private final EconomyService economy;
    private final ApplicationEventPublisher events;
    private final JdbcClient db;
    private final SecureRandom random = new SecureRandom();
    /** Der Takt und das Team dürfen nicht zugleich einen neuen Code hinausschicken. */
    private final ReentrantLock lock = new ReentrantLock();

    WeeklyCodes(DiscordSettings settings, DiscordNotices notices, DiscordClips clips, DiscordLinks links, GameAddress address, GameSettings game,
                EconomyService economy, ApplicationEventPublisher events, JdbcClient db) {
        this.settings = settings;
        this.notices = notices;
        this.clips = clips;
        this.links = links;
        this.address = address;
        this.game = game;
        this.economy = economy;
        this.events = events;
        this.db = db;
    }

    /** Läuft im Minutentakt des Bots. War er zur geplanten Zeit nicht da, holt er es nach. */
    void tick(Guild guild) {
        WeeklyCode rules = settings.options().life().weeklyCode();
        // Der Knopf unter der Nachricht führt während einer Wartung ins Leere.
        if (!rules.on() || game.getBoolean("system.maintenance") || !lock.tryLock()) {
            return;
        }
        try {
            Optional<Code> current = current();
            // Ohne den Kanal, in dem er stand, könnte ihn niemand mehr nachlesen. Dann kommt gleich ein neuer.
            if (current.isPresent() && guild.getGuildChannelById(current.get().channelId) != null && Instant.now().isBefore(next(current.get().createdAt, rules))) {
                refresh(guild, current.get(), rules);
                return;
            }
            StandardGuildMessageChannel channel = channel(guild);
            if (channel != null) {
                post(channel, rules, current);
            }
        } finally {
            lock.unlock();
        }
    }

    /** Sofort ein neuer Code, der bisherige gilt dann nicht mehr. */
    void renew(Guild guild) {
        WeeklyCode rules = settings.options().life().weeklyCode();
        if (!rules.on()) {
            throw ApiException.conflict("Schalte die Wochencodes zuerst ein und speichere.");
        }
        lock.lock();
        try {
            StandardGuildMessageChannel channel = channel(guild);
            if (channel == null) {
                throw ApiException.conflict(noChannel());
            }
            post(channel, rules, current());
        } finally {
            lock.unlock();
        }
    }

    /** Offene Spiele erfahren gleich, wenn es Codes oder das Verknüpfen nun gibt oder nicht mehr gibt. */
    void changed(DiscordSettings.Options before) {
        DiscordSettings.Options now = settings.options();
        if (!now.life().weeklyCode().equals(before.life().weeklyCode()) || now.link().on() != before.link().on()) {
            events.publishEvent(new WorldChanged());
        }
    }

    private static String noChannel() {
        return "Der Bot hat keinen Kanal für Wochencodes, in den er schreiben und Links einbetten darf. Lege ihn unter „Bot und Aufbau“ mit „Nur ergänzen“ an oder prüfe dort seine Rechte.";
    }

    private StandardGuildMessageChannel channel(Guild guild) {
        StandardGuildMessageChannel channel = notices.channel(guild, DiscordSetup.CODES, NAME, TOPIC, AREAS, DiscordSetup.GIVEAWAYS);
        return usable(channel) ? channel : null;
    }

    /** Ohne das Recht, Links einzubetten, lehnt Discord die Nachricht ab. */
    private static boolean usable(StandardGuildMessageChannel channel) {
        return channel != null && channel.canTalk() && channel.getGuild().getSelfMember().hasPermission(channel, Permission.MESSAGE_EMBED_LINKS);
    }

    private void post(StandardGuildMessageChannel channel, WeeklyCode rules, Optional<Code> before) {
        // Scheiterte das Senden zuletzt, geht derselbe Code noch einmal hinaus. So steht nie einer auf Discord, der nicht gilt.
        Code code = db.sql("SELECT * FROM weekly_codes WHERE message_id IS NULL ORDER BY id DESC LIMIT 1").query(Code.class).optional().orElseGet(this::create);
        Instant now = Instant.now();
        Message message = channel.sendMessage(clips.mention(channel.getGuild(), rules.ping()))
                .addEmbeds(announcement(channel.getGuild(), text(code.code, rules.credits(), rules, now)))
                .addComponents(buttons(code.code).stream().map(b -> ActionRow.of(b)).toList())
                .setAllowedMentions(Set.of(Message.MentionType.ROLE, Message.MentionType.EVERYONE, Message.MentionType.HERE)).complete();
        db.sql("UPDATE weekly_codes SET credits = :credits, linked_only = :linked, created_at = now(), channel_id = :channel, message_id = :message WHERE id = :id")
                .param("credits", rules.credits()).param("linked", rules.linkedOnly()).param("channel", channel.getIdLong()).param("message", message.getIdLong()).param("id", code.id).update();
        // Alle Spieler sehen gleich den Hinweis, dass ein neuer Code bereitliegt.
        events.publishEvent(new WorldChanged());
        before.ifPresent(old -> expire(channel.getGuild(), old));
    }

    private Code create() {
        while (true) {
            StringBuilder code = new StringBuilder(WORDS.get(random.nextInt(WORDS.size()))).append('-');
            for (int i = 0; i < 5; i++) {
                code.append(SIGNS.charAt(random.nextInt(SIGNS.length())));
            }
            Optional<Code> added = db.sql("INSERT INTO weekly_codes (code, credits) VALUES (:code, 0) ON CONFLICT DO NOTHING RETURNING *")
                    .param("code", code.toString()).query(Code.class).optional();
            if (added.isPresent()) {
                return added.get();
            }
        }
    }

    private String text(String code, long credits, WeeklyCode rules, Instant posted) {
        long bonus = game.getLong(DiscordLinks.REWARD);
        return "**Exklusiv für euch:** Diesen Code gibt es nur hier auf unserem Discord, nirgendwo sonst.\n\n# `" + code + "`\n\n"
                + "💰 **" + number(credits) + " Credits** auf dein Konto, einmal je Spieler\n"
                + "⌨️ Im Spiel oben auf den Hinweis klicken oder unter „Belohnungen“ → „Boni“ eingeben\n"
                + "⏰ Gilt, bis hier der nächste Code steht, voraussichtlich <t:" + next(posted, rules).getEpochSecond() + ":F>"
                + (rules.linkedOnly() ? "\n🔗 **Nur mit Verknüpfung:** Dein Spielkonto muss mit Discord verknüpft sein"
                        + (links.on() ? ". Hol dir dazu im Spiel unter „Einstellungen“ → „Konto“ einen eigenen Code und gib ihn hier mit `/verknuepfen` ein. Der Wochencode oben geht dafür nicht" : "") : "")
                + (bonus > 0 && links.on() ? "\n\nNoch nicht verknüpft? Dafür gibt es einmalig **" + number(bonus) + " Credits** obendrauf." : "");
    }

    private List<Button> buttons(String code) {
        List<Button> buttons = new ArrayList<>();
        address.url().ifPresent(url -> buttons.add(Button.link(url.replaceFirst("/+$", "") + "/?wochencode=" + code, "Im Spiel einlösen")));
        return buttons;
    }

    /** Gilt die Pflicht zum Verknüpfen seit Kurzem oder nicht mehr, steht das auch in der Nachricht, die schon auf Discord ist. */
    private void refresh(Guild guild, Code code, WeeklyCode rules) {
        StandardGuildMessageChannel channel = guild.getChannelById(StandardGuildMessageChannel.class, code.channelId);
        if (code.linkedOnly == rules.linkedOnly() || channel == null) {
            return;
        }
        try {
            channel.editMessageEmbedsById(code.messageId, announcement(guild, text(code.code, code.credits, rules, code.createdAt))).complete();
        } catch (ErrorResponseException e) {
            if (e.getErrorResponse() != ErrorResponse.UNKNOWN_MESSAGE) {
                LOG.warn("Wochencode nicht geändert, der Bot versucht es gleich noch einmal: {}", e.getMessage());
                return;
            }
            // Gelöscht: Da ist nichts mehr zu ändern.
        }
        db.sql("UPDATE weekly_codes SET linked_only = :linked WHERE id = :id").param("linked", rules.linkedOnly()).param("id", code.id).update();
    }

    private MessageEmbed announcement(Guild guild, String text) {
        return DiscordEmbeds.of(guild.getSelfMember().getUser(), settings.options().rgb()).setTitle("🎁 Der neue Wochencode ist da!").setDescription(text).build();
    }

    private void expire(Guild guild, Code old) {
        StandardGuildMessageChannel channel = guild.getChannelById(StandardGuildMessageChannel.class, old.channelId);
        if (channel == null) {
            return;
        }
        try {
            channel.editMessageEmbedsById(old.messageId, DiscordEmbeds.of(guild.getSelfMember().getUser(), settings.options().rgb()).setTitle("Dieser Wochencode ist abgelaufen")
                    .setDescription("~~" + old.code + "~~\n\nDer neue steht weiter unten.").build()).setComponents(List.of()).complete();
        } catch (RuntimeException e) {
            LOG.debug("Abgelaufener Wochencode nicht geändert: {}", e.getMessage());
        }
    }

    private static String number(long value) {
        return String.format(Locale.GERMANY, "%,d", value);
    }

    /** Der erste Termin, der mindestens drei Tage nach dem letzten Code liegt. */
    static Instant next(Instant last, WeeklyCode rules) {
        ZonedDateTime from = last.plus(LEAST).atZone(DiscordGames.ZONE);
        ZonedDateTime at = from.with(TemporalAdjusters.nextOrSame(DayOfWeek.of(rules.day()))).toLocalDate().atTime(rules.hour(), 0).atZone(DiscordGames.ZONE);
        return (at.isBefore(from) ? at.plusWeeks(1) : at).toInstant();
    }

    /** Es gilt immer nur der neueste, der auf Discord steht. */
    private Optional<Code> current() {
        return db.sql("SELECT * FROM weekly_codes WHERE message_id IS NOT NULL ORDER BY id DESC LIMIT 1").query(Code.class).optional();
    }

    /** Was der Spieler zurzeit einlösen kann, {@code null} ohne gültigen Code. */
    Offer offer(WeeklyCode rules, long userId) {
        return !rules.on() ? null : current().map(c -> new Offer(c.id, c.credits, used(c.id, userId), next(c.createdAt, rules), rules.linkedOnly() && links.ofUser(userId).isEmpty())).orElse(null);
    }

    private boolean used(long codeId, long userId) {
        return db.sql("SELECT EXISTS (SELECT 1 FROM weekly_code_uses WHERE code_id = :code AND user_id = :user)").param("code", codeId).param("user", userId)
                .query(Boolean.class).single();
    }

    /** Groß- und Kleinschreibung, Leerzeichen und Striche sind egal. */
    static String plain(String typed) {
        return typed == null ? "" : typed.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    /** @return die Credits, die der Code gebracht hat */
    @Transactional
    public long redeem(long userId, String typed) {
        WeeklyCode rules = settings.options().life().weeklyCode();
        Code code = rules.on() ? current().orElse(null) : null;
        if (code == null) {
            throw ApiException.conflict("Zurzeit gibt es keinen Wochencode.");
        }
        if (db.sql("SELECT session_owner_id IS NOT NULL FROM users WHERE id = :id").param("id", userId).query(Boolean.class).single()) {
            throw ApiException.conflict("In einer Sitzung lassen sich keine Codes einlösen.");
        }
        String wanted = plain(typed);
        if (!wanted.equals(plain(code.code))) {
            if (links.issued(userId, wanted)) {
                throw ApiException.badRequest("Das ist dein Code zum Verknüpfen. Gib ihn auf Discord mit /verknuepfen ein, hier gehört der Wochencode hin.");
            }
            boolean old = !wanted.isEmpty() && db.sql("SELECT EXISTS (SELECT 1 FROM weekly_codes WHERE replace(code, '-', '') = :code AND message_id IS NOT NULL)")
                    .param("code", wanted).query(Boolean.class).single();
            throw old ? ApiException.conflict("Dieser Code ist abgelaufen. Der neue steht schon auf unserem Discord.")
                    : ApiException.badRequest("Diesen Code gibt es nicht. Schau noch einmal auf Discord im Kanal „wochencode“ nach.");
        }
        String member = links.ofUser(userId).map(DiscordLinks.Link::discordId).orElse(null);
        if (rules.linkedOnly() && member == null) {
            throw ApiException.conflict("Verknüpfe zuerst dein Spielkonto mit Discord, dann kannst du den Code einlösen.");
        }
        if (db.sql("INSERT INTO weekly_code_uses (code_id, user_id, discord_id) VALUES (:code, :user, :member) ON CONFLICT DO NOTHING").param("code", code.id).param("user", userId)
                .param("member", member, Types.VARCHAR).update() == 0) {
            throw ApiException.conflict("Diesen Code hast du schon eingelöst. Der nächste kommt bald auf Discord.");
        }
        economy.book(userId, code.credits, "Wochencode von Discord", "discord", null);
        return code.credits;
    }

    /** @param guild {@code null}, solange der Bot nicht verbunden ist */
    State state(Guild guild) {
        WeeklyCode rules = settings.options().life().weeklyCode();
        List<Entry> codes = db.sql("SELECT c.id, c.code, c.credits, CASE WHEN c.message_id IS NOT NULL THEN c.created_at END AS posted_at, "
                        + "(SELECT count(*) FROM weekly_code_uses u WHERE u.code_id = c.id) AS uses FROM weekly_codes c ORDER BY c.id DESC LIMIT " + SHOWN)
                .query(Entry.class).list();
        if (!rules.on()) {
            return new State(null, null, codes);
        }
        String problem = problem(guild);
        return problem != null ? new State(null, problem, codes)
                : new State(current().map(c -> next(c.createdAt, rules)).orElse(Instant.now()), clips.hint(guild, rules.ping()), codes);
    }

    /** Warum zurzeit kein neuer Code kommen kann. */
    private String problem(Guild guild) {
        if (guild == null) {
            return "Der Bot ist nicht verbunden. Bis dahin kommt kein neuer Code, der letzte gilt weiter.";
        }
        OptionalLong known = settings.object(guild.getIdLong(), DiscordSetup.CODES);
        StandardGuildMessageChannel channel = known.isPresent() ? guild.getChannelById(StandardGuildMessageChannel.class, known.getAsLong()) : null;
        return (known.isPresent() ? usable(channel) : notices.creates(guild, AREAS)) ? null : noChannel();
    }
}
