package de.leitstellelive.discord;

import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.channel.middleman.StandardGuildMessageChannel;
import java.util.Map;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.core.JsonProcessingException;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Zugang und Einstellungen des Bots. Der Token verlässt das Backend nur in Richtung Discord. */
@Component
public class DiscordSettings {

    /** @param hint Frage über dem Textfeld */
    public record Topic(String label, String hint) {
    }

    /**
     * Aussehen des Servers und des Bots. Leere Texte ändern nichts.
     *
     * @param verification  Stufe wie {@code MEDIUM}, siehe {@link Guild.VerificationLevel}
     * @param notifications {@code ALL_MESSAGES} oder {@code MENTIONS_ONLY}
     * @param filter        {@code OFF}, {@code NO_ROLE} oder {@code ALL}
     * @param afkMinutes    0 = kein Kanal für Abwesende
     * @param activity      steht unter dem Namen des Bots hinter „Hört“
     * @param traits        Eigenschaften im Serverprofil, je Zeile Emoji, Leerzeichen und Text
     * @param emojis        der Bot lädt seine Emojis hoch, siehe {@link DiscordArt}
     * @param icons         in Nachrichten des Bots stehen sie statt der normalen Emojis, siehe {@link DiscordIcons}
     */
    public record Look(boolean on, String name, String description, boolean icon, boolean banner, String verification,
                       String notifications, String filter, int afkMinutes, String botName, String botText, String activity,
                       List<String> traits, boolean emojis, boolean stickers, boolean icons) {
    }

    /**
     * @param required ohne Verknüpfung geht es nicht ins Spiel, siehe {@link DiscordGate}
     * @param mirror   Tickets aus dem Spiel auch auf Discord führen
     */
    public record Link(boolean on, boolean required, boolean mirror, String text) {
    }

    /** Begrüßung. Platzhalter: {@code {name}}, {@code {mention}}, {@code {server}}, {@code {anzahl}}. */
    public record Join(boolean on, String text, boolean dm, String dmText, boolean leave, String leaveText) {
    }

    /**
     * Automatische Moderation, 0 schaltet eine Zahl ab.
     *
     * @param messages  so viele Nachrichten in {@code seconds} Sekunden gelten als Spam
     * @param repeats   so oft derselbe Text gilt als Spam
     * @param caps      Prozent Großbuchstaben in längeren Texten
     * @param links     nur Links auf {@code domains} erlauben
     * @param gameWords die Wortliste des Spiels gilt auch hier
     * @param strikes   nach so vielen Verstößen in 24 Stunden folgt eine Pause
     */
    public record Guard(boolean on, int messages, int seconds, int repeats, int mentions, int caps, boolean invites, boolean links,
                        List<String> domains, boolean gameWords, List<String> words, int strikes, int timeoutMinutes) {
    }

    /**
     * Meldet neue Videos eines TikTok-Accounts.
     *
     * @param account Name ohne @
     * @param channel Kennung eines vorhandenen Kanals, leer für den eigenen des Bots
     * @param ping    leer für niemanden, {@code everyone}, {@code here} oder eine Rolle aus {@link DiscordSetup#PINGS}
     * @param text    Platzhalter: {@code {titel}}, {@code {account}}
     * @param minutes so oft schaut der Bot nach
     */
    public record TikTok(boolean on, String account, String channel, String ping, String text, int minutes) {
    }

    /** Meldet neue Beiträge des verbundenen Instagram-Accounts, siehe {@link DiscordInstagram}. Die Felder bedeuten dasselbe wie bei {@link TikTok}. */
    public record Instagram(boolean on, String channel, String ping, String text, int minutes) {
    }

    /**
     * Eigene Bereiche der Verbünde, siehe {@link DiscordAlliances}.
     *
     * @param atOnce     jeder Verbund bekommt seinen Bereich sofort, auch bevor jemand sein Konto verknüpft hat
     * @param minMembers sonst müssen so viele Mitglieder verknüpft und auf dem Server sein
     * @param max        so viele Bereiche höchstens, jeder braucht acht Kanäle und eine Rolle
     */
    public record Alliances(boolean on, boolean atOnce, int minMembers, int max) {
    }

    /**
     * @param maxOpen offene Tickets je Mitglied
     * @param news    Neuigkeiten des Spiels in den Kanal für Ankündigungen übernehmen
     * @param events  Beginn und Ende von Events melden
     * @param globals Beginn und Ergebnis globaler Großschadenslagen melden
     * @param moderation Neues in der Moderation im Teamkanal melden
     * @param team    eigener Bereich für das Team, siehe {@link DiscordStaffRoom}
     * @param ads     Verbünde dürfen aus ihrer Kasse Werbung schalten
     * @param roles   Rollen, die sich jeder selbst geben kann, siehe {@link Pick}
     * @param layout  freie Kanäle, siehe {@link DiscordLayout}
     * @param color   Farbe der Nachrichten, zum Beispiel {@code #E3141B}
     * @param images  Bilder über den Nachrichten des Bots
     * @param categoryStyle Muster für die Namen der Bereiche, {@code {name}} ist der Name
     * @param roleNames Namen und Farben der festen Rollen, geschrieben wie {@code roles}, siehe {@link DiscordSetup#OWN_ROLES}
     * @param rights  Rechte für {@code everyone} und die Rollen des Teams, siehe {@link DiscordRights}
     * @param rightRoles je Recht eine eigene Rolle anlegen, siehe {@link DiscordGrants}
     */
    public record Options(boolean tickets, int maxOpen, List<Topic> topics, boolean news, boolean releases, boolean events, boolean globals, boolean ads, boolean signups, boolean feedback, boolean moderation, boolean team,
                          List<String> roles, String layout, String welcome, String rules, String roleText,
                          String ticketIntro, String ticketReply, String color, boolean images, String categoryStyle,
                          Map<String, String> roleNames, Map<String, List<String>> rights, boolean rightRoles, Look look, Link link, Join join, Guard guard,
                          TikTok tiktok, Instagram instagram, DiscordLife life, Alliances alliances, String gameUrl) {

        int rgb() {
            return Integer.parseInt(color.substring(1), 16);
        }

        List<Pick> picks() {
            return roles.stream().map(Pick::of).toList();
        }

        Pick role(String key) {
            return Pick.of(roleNames.get(key));
        }

        String category(String name) {
            return DiscordTickets.cut(categoryStyle.replace("{name}", name), 100);
        }
    }

    /** Rolle zur Wahl. Am Ende der Zeile darf eine Farbe stehen: {@code 🚒 Feuerwehr #E53935}. */
    record Pick(String name, int color) {

        private static final Pattern LINE = Pattern.compile("(.*\\S)\\s+(#[0-9a-fA-F]{6})\\s*");

        static Pick of(String line) {
            Matcher match = LINE.matcher(line);
            return match.matches() ? new Pick(match.group(1).strip(), Integer.parseInt(match.group(2).substring(1), 16))
                    : new Pick(line.strip(), 0);
        }

        String key() {
            return DiscordLayout.plain(name);
        }
    }

    record Config(String token, Long guildId, Options options, Instant postsSince, Instant tiktokSince, Instant signupsSince) {

        boolean active() {
            return !token.isBlank();
        }

        /** Ohne Token, damit er nie in ein Protokoll gerät. */
        @Override
        public String toString() {
            return "Config[" + guildId + "]";
        }
    }

    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_-]{15,60}\\.[A-Za-z0-9_-]{4,20}\\.[A-Za-z0-9_-]{20,100}");

    private static final Pattern SECRET = Pattern.compile("[A-Za-z0-9_-]{20,100}");

    private final JdbcClient db;
    private final Json json;
    private final ObjectMapper mapper;
    private final ObjectNode standard;
    private final Options defaults;

    DiscordSettings(JdbcClient db, Json json, ObjectMapper mapper) {
        this.db = db;
        this.json = json;
        this.mapper = mapper;
        try {
            standard = (ObjectNode) mapper.readTree(
                    new ClassPathResource("discord-defaults.json").getContentAsString(StandardCharsets.UTF_8));
            defaults = mapper.treeToValue(standard, Options.class);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public Options defaults() {
        return defaults;
    }

    Config current() {
        return db.sql("SELECT * FROM discord_settings").query((rs, i) -> new Config(rs.getString("token"),
                        Sql.nullableLong(rs, "guild_id"), stored(rs.getString("options_json")),
                        Sql.instant(rs, "posts_since"), Sql.instant(rs, "tiktok_since"), Sql.instant(rs, "signups_since"))).optional()
                .orElseGet(() -> new Config("", null, defaults, Instant.now(), Instant.now(), Instant.now()));
    }

    public Options options() {
        return current().options;
    }

    /** Was ältere Versionen noch nicht kannten, kommt aus den Vorgaben. */
    private Options stored(String text) {
        try {
            ObjectNode result = standard.deepCopy();
            merge(result, mapper.readTree(text));
            return mapper.treeToValue(result, Options.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void merge(ObjectNode into, JsonNode from) {
        from.fields().forEachRemaining(e -> {
            if (e.getValue().isObject() && into.get(e.getKey()) instanceof ObjectNode known) {
                merge(known, e.getValue());
            } else if (!e.getValue().isNull()) {
                into.set(e.getKey(), e.getValue());
            }
        });
    }

    /** Eingaben des Teams müssen vollständig sein. */
    public Options read(JsonNode entered) {
        complete(standard, entered);
        try {
            Options options = mapper.treeToValue(entered, Options.class);
            check(options);
            return options;
        } catch (JsonProcessingException e) {
            throw ApiException.badRequest("Die Angaben passen nicht: " + e.getOriginalMessage());
        }
    }

    private static void complete(JsonNode wanted, JsonNode given) {
        wanted.fields().forEachRemaining(e -> {
            JsonNode value = given == null ? null : given.get(e.getKey());
            require(value != null && !value.isNull() && value.getNodeType() == e.getValue().getNodeType(), "Es fehlen Angaben.");
            if (value.isObject()) {
                complete(e.getValue(), value);
            }
        });
    }

    static String checkToken(String token) {
        String text = token == null ? "" : token.strip().replaceFirst("^Bot ", "");
        if (!TOKEN.matcher(text).matches()) {
            throw ApiException.badRequest("Das sieht nicht nach einem Bot-Token aus.");
        }
        return text;
    }

    /** Ein anderer Bot kann auf anderen Servern sein, deshalb beginnt die Wahl des Servers von vorn. */
    public void saveToken(String typed) {
        String token = checkToken(typed);
        db.sql("INSERT INTO discord_settings (token) VALUES (:token) ON CONFLICT (id) DO UPDATE SET token = excluded.token, "
                + "client_secret = CASE WHEN split_part(discord_settings.token, '.', 1) = split_part(excluded.token, '.', 1) THEN discord_settings.client_secret ELSE '' END, "
                + "guild_id = NULL, invite = NULL, posts_since = now(), tiktok_since = now(), signups_since = now()").param("token", token).update();
    }

    /** Client-Secret der Anwendung, leer ohne. Verlässt das Backend nur in Richtung Discord. */
    String secret() {
        return db.sql("SELECT client_secret FROM discord_settings").query(String.class).optional().orElse("");
    }

    /** Ein Bot ist eingerichtet, ob er gerade verbunden ist oder nicht. */
    public boolean connected() {
        return current().active();
    }

    public boolean hasSecret() {
        return !secret().isEmpty();
    }

    /** @param typed leer schaltet das Verknüpfen über Discord wieder ab */
    public void saveSecret(String typed) {
        String secret = typed == null ? "" : typed.strip();
        require(secret.isEmpty() || SECRET.matcher(secret).matches(), "Das sieht nicht nach einem Client-Secret aus.");
        if (db.sql("UPDATE discord_settings SET client_secret = :secret WHERE token <> ''").param("secret", secret).update() == 0) {
            throw ApiException.conflict("Verbinde zuerst den Bot.");
        }
    }

    /** Die Einstellungen bleiben für später stehen. */
    public void off() {
        db.sql("UPDATE discord_settings SET token = '', client_secret = '', guild_id = NULL, invite = NULL").update();
    }

    /** Beim ersten Anlegen des Kanals beginnt die Zählung, nach einem Neuaufbau geht sie weiter. */
    void startSignups() {
        db.sql("UPDATE discord_settings SET signups_since = now() WHERE NOT EXISTS (SELECT 1 FROM discord_posts WHERE kind = 'signup')").update();
    }

    public void saveGuild(long guildId) {
        db.sql("UPDATE discord_settings SET invite = CASE WHEN guild_id = :id THEN invite END, guild_id = :id").param("id", guildId).update();
    }

    @Transactional
    public void saveOptions(Options options) {
        check(options);
        Options before = current().options;
        boolean restart = options.news && !before.news;
        // Was vor dem Einschalten oder bei einem anderen Account online ging, ist nicht neu.
        boolean fresh = options.tiktok.on && !(before.tiktok.on && options.tiktok.account.equalsIgnoreCase(before.tiktok.account));
        db.sql("INSERT INTO discord_settings (options_json) VALUES (:options::jsonb) ON CONFLICT (id) DO UPDATE SET "
                        + "options_json = excluded.options_json, "
                        + "posts_since = CASE WHEN :restart THEN now() ELSE discord_settings.posts_since END, "
                        + "tiktok_since = CASE WHEN :fresh THEN now() ELSE discord_settings.tiktok_since END, "
                        + "signups_since = CASE WHEN :signups THEN now() ELSE discord_settings.signups_since END")
                .param("options", json.write(options)).param("restart", restart).param("fresh", fresh)
                .param("signups", options.signups && !before.signups).update();
        if (options.instagram.on && !before.instagram.on) {
            db.sql("UPDATE discord_instagram SET since = now()").update();
        }
    }

    static void check(Options o) {
        require(Stream.of(o.topics, o.roles, o.guard.domains, o.guard.words).flatMap(List::stream).noneMatch(Objects::isNull),
                "Es fehlen Angaben.");
        require(o.maxOpen >= 1 && o.maxOpen <= 10, "Je Mitglied sind 1 bis 10 offene Tickets möglich.");
        require(!o.topics.isEmpty() && o.topics.size() <= 10, "Lege 1 bis 10 Themen für Tickets an.");
        Set<String> seen = new HashSet<>();
        for (Topic topic : o.topics) {
            require(text(topic.label, 1, 40), "Der Name eines Themas hat 1 bis 40 Zeichen.");
            require(text(topic.hint, 0, 100), "Die Frage zu einem Thema hat höchstens 100 Zeichen.");
            require(seen.add(DiscordLayout.plain(topic.label)), "Ein Thema kommt doppelt vor.");
        }
        require(o.roleNames.keySet().equals(Set.copyOf(DiscordSetup.OWN_ROLES)), "Diese Rolle gibt es nicht.");
        o.roleNames.keySet().forEach(key -> require(text(o.roleNames.get(key), 1, 110) && text(o.role(key).name, 1, 100)
                        && !o.role(key).name.matches("#[0-9a-fA-F]{6}"),
                "Die Namen der Rollen haben 1 bis 100 Zeichen."));
        require(o.roles.size() <= 20, "Mehr als 20 Rollen zur Wahl sind nicht möglich.");
        Set<String> roles = new HashSet<>();
        for (Pick pick : o.picks()) {
            String role = pick.key();
            require(text(pick.name, 1, 60), "Der Name einer Rolle hat 1 bis 60 Zeichen.");
            require(roles.add(role.toLowerCase(Locale.ROOT)), "Eine Rolle kommt doppelt vor.");
            require(o.roleNames.keySet().stream().noneMatch(key -> DiscordLayout.alike(o.role(key).name, role)),
                    "Die Rolle " + role + " vergibt das Team oder der Bot, sie darf nicht zur Wahl stehen.");
        }
        for (String text : List.of(o.welcome, o.rules, o.roleText, o.ticketIntro)) {
            require(text(text, 1, 2000), "Texte für Kanäle haben 1 bis 2000 Zeichen.");
        }
        require(text(o.ticketReply, 1, 1500), "Die Begrüßung im Ticket hat 1 bis 1500 Zeichen.");
        require(o.gameUrl.isEmpty() || o.gameUrl.length() <= 200 && o.gameUrl.matches("https?://[A-Za-z0-9.-]+(:\\d{1,5})?"),
                "Die Adresse des Spiels sieht so aus: https://spiel.example.de");
        require(o.color.matches("#[0-9a-fA-F]{6}"), "Die Farbe sieht so aus: #E3141B.");
        require(o.layout.length() <= 20_000, "Die Liste der Kanäle ist zu lang.");
        DiscordLayout.parse(o.layout);
        require(o.categoryStyle.contains("{name}") && o.categoryStyle.length() <= 40,
                "Das Muster für Bereiche enthält {name} und hat höchstens 40 Zeichen.");
        o.rights.forEach((role, rights) -> {
            require(DiscordSetup.EVERYONE.equals(role) || DiscordCrew.GROUPS.contains(role),
                    "Diese Rolle gibt es nicht: " + role);
            require(rights != null && rights.stream().allMatch(r -> r != null && DiscordRights.allowed(r, !DiscordSetup.EVERYONE.equals(role))),
                    "Diese Rechte sind hier nicht möglich.");
        });
        checkLook(o.look);
        require(text(o.link.text, 1, 2000) && text(o.join.text, 1, 2000) && text(o.join.dmText, 1, 1500)
                && text(o.join.leaveText, 1, 500), "Texte für Kanäle haben 1 bis 2000 Zeichen, Direktnachrichten bis 1500, der Abschied bis 500.");
        checkGuard(o.guard);
        checkTikTok(o.tiktok);
        checkClips(o.tiktok.channel, o.tiktok.ping, o.tiktok.text, o.tiktok.minutes, "TikTok", "Videos");
        checkClips(o.instagram.channel, o.instagram.ping, o.instagram.text, o.instagram.minutes, "Instagram-Beitrag", "Beiträgen");
        DiscordLife.check(o.life);
        require(between(o.alliances.minMembers, 1, 50) && between(o.alliances.max, 1, 55), "Bereiche für Verbünde gibt es ab 1 bis 50 Mitgliedern, höchstens 55 Stück.");
        for (Pick step : DiscordBase.steps(o).values()) {
            require(o.roleNames.keySet().stream().noneMatch(key -> DiscordLayout.alike(o.role(key).name, step.name))
                    && o.picks().stream().noneMatch(p -> DiscordLayout.alike(p.name, step.name)), "Die Rolle " + step.name + " gibt es schon.");
        }
    }

    private static void checkLook(Look look) {
        require(look.name.isBlank() || text(look.name, 2, 100), "Der Name des Servers hat 2 bis 100 Zeichen.");
        require(look.description.length() <= 300, "Die Beschreibung des Servers hat höchstens 300 Zeichen.");
        require(look.botName.length() <= 32, "Der Name des Bots hat höchstens 32 Zeichen.");
        require(look.botText.length() <= 400, "Der Text im Profil des Bots hat höchstens 400 Zeichen.");
        require(look.traits.size() <= 5 && look.traits.stream().allMatch(t -> t != null && (t.isBlank() || t.strip().matches("[^\\s\\p{Alnum}<:]\\S{0,20}\\s+\\S.{0,23}"))),
                "Im Serverprofil stehen höchstens 5 Eigenschaften, je mit Emoji, Leerzeichen und bis zu 24 Zeichen Text.");
        require(look.activity.length() <= 100, "Die Aktivität hat höchstens 100 Zeichen.");
        require(List.of("NONE", "LOW", "MEDIUM", "HIGH", "VERY_HIGH").contains(look.verification)
                && List.of("ALL_MESSAGES", "MENTIONS_ONLY").contains(look.notifications)
                && List.of("OFF", "NO_ROLE", "ALL").contains(look.filter), "Diese Auswahl gibt es nicht.");
        require(List.of(0, 1, 5, 15, 30, 60).contains(look.afkMinutes), "Abwesend gilt man nach 1, 5, 15, 30 oder 60 Minuten.");
    }

    private static void checkTikTok(TikTok t) {
        require(t.account.matches(TikTokFeed.ACCOUNT) || t.account.isEmpty() && !t.on,
                "Der TikTok-Name hat 2 bis 24 Zeichen: Buchstaben, Ziffern, Punkt und Unterstrich, ohne @.");
    }

    private static void checkClips(String channel, String ping, String text, int minutes, String one, String many) {
        require(channel.matches("\\d{0,19}"), "Diesen Kanal gibt es nicht.");
        require(List.of("", "everyone", "here").contains(ping) || DiscordSetup.PINGS.contains(ping), "Diese Benachrichtigung gibt es nicht.");
        require(text(text, 1, 1500), "Der Text zu einem neuen " + one + " hat 1 bis 1500 Zeichen.");
        require(between(minutes, 5, 1440), "Nach neuen " + many + " schaut der Bot alle 5 bis 1440 Minuten.");
    }

    private static void checkGuard(Guard g) {
        require(between(g.messages, 0, 50) && between(g.seconds, 1, 60) && between(g.repeats, 0, 20) && between(g.mentions, 0, 50)
                && between(g.caps, 0, 100) && between(g.strikes, 0, 20) && between(g.timeoutMinutes, 1, 40_320),
                "Eine Zahl der automatischen Moderation liegt außerhalb des Erlaubten.");
        require(g.domains.size() <= 100 && g.domains.stream().allMatch(d -> d.matches("[a-z0-9-]+(\\.[a-z0-9-]+)+")),
                "Erlaubte Seiten sehen so aus: youtube.com");
        require(g.words.size() <= 200 && g.words.stream().allMatch(w -> text(w, 2, 50)), "Gesperrte Wörter haben 2 bis 50 Zeichen, höchstens 200.");
    }

    private static boolean between(int value, int min, int max) {
        return value >= min && value <= max;
    }

    private static boolean text(String value, int min, int max) {
        return value != null && value.strip().length() >= min && value.length() <= max;
    }

    private static void require(boolean ok, String message) {
        if (!ok) {
            throw ApiException.badRequest(message);
        }
    }

    Optional<StandardGuildMessageChannel> channel(Guild guild, String key) {
        OptionalLong id = object(guild.getIdLong(), key);
        return id.isPresent() ? Optional.ofNullable(guild.getChannelById(StandardGuildMessageChannel.class, id.getAsLong())) : Optional.empty();
    }

    OptionalLong object(long guild, String key) {
        return db.sql("SELECT discord_id FROM discord_objects WHERE guild_id = :guild AND key = :key").param("guild", guild)
                .param("key", key).query(Long.class).optional().map(OptionalLong::of).orElseGet(OptionalLong::empty);
    }

    /** Alles Angelegte, dessen Schlüssel mit {@code prefix} beginnt. */
    Map<String, Long> objects(long guild, String prefix) {
        Map<String, Long> result = new java.util.LinkedHashMap<>();
        db.sql("SELECT key, discord_id FROM discord_objects WHERE guild_id = :guild AND starts_with(key, :prefix) ORDER BY key")
                .param("guild", guild).param("prefix", prefix).query(rs -> {
                    result.put(rs.getString(1), rs.getLong(2));
                });
        return result;
    }

    /** Nach dem Löschen eines einzelnen Kanals oder einer Rolle. */
    @Transactional
    public void gone(long guild, long id) {
        db.sql("DELETE FROM discord_objects WHERE guild_id = :guild AND discord_id = :id").param("guild", guild).param("id", id).update();
        db.sql("UPDATE discord_tickets SET closed_at = now(), closed_by = 'Server neu aufgebaut' WHERE channel_id = :id "
                + "AND closed_at IS NULL").param("id", id).update();
        db.sql("UPDATE discord_game_tickets SET channel_id = NULL, owner_id = NULL, hidden = false WHERE channel_id = :id").param("id", id)
                .update();
    }

    /** Bis 0.18.0 standen Emojis in den Schlüsseln. */
    void rename(long guild, String old, String key) {
        if (!old.equals(key)) {
            db.sql("UPDATE discord_objects SET key = :key WHERE guild_id = :guild AND key = :old AND NOT EXISTS (SELECT 1 "
                            + "FROM discord_objects o WHERE o.guild_id = :guild AND o.key = :key)")
                    .param("guild", guild).param("old", old).param("key", key).update();
        }
    }

    /** Nach dem Leeren eines Servers. */
    @Transactional
    public void forget(long guild) {
        db.sql("DELETE FROM discord_alliances WHERE guild_id = :guild").param("guild", guild).update();
        db.sql("DELETE FROM discord_alliance_members").update();
        // Emojis und Sticker bleiben beim Leeren auf dem Server, also auch die Erinnerung, was das Team davon gelöscht hat.
        db.sql("DELETE FROM discord_objects WHERE guild_id = :guild AND key NOT LIKE 'emoji:%' AND key NOT LIKE 'sticker:%'").param("guild", guild).update();
        db.sql("UPDATE discord_tickets SET closed_at = now(), closed_by = 'Server neu aufgebaut' WHERE guild_id = :guild "
                + "AND closed_at IS NULL").param("guild", guild).update();
        // Offene Aufgaben und Abwesenheiten schreibt der Bot in die neuen Kanäle.
        db.sql("UPDATE discord_tasks SET channel_id = NULL, message_id = NULL WHERE guild_id = :guild").param("guild", guild).update();
        db.sql("UPDATE discord_absences SET channel_id = NULL, message_id = NULL WHERE guild_id = :guild").param("guild", guild).update();
        // Kanäle zu Tickets aus dem Spiel legt der nächste Abgleich neu an.
        db.sql("UPDATE discord_game_tickets SET channel_id = NULL, owner_id = NULL, hidden = false WHERE guild_id = :guild")
                .param("guild", guild).update();
    }

    void forget(long guild, String key) {
        db.sql("DELETE FROM discord_objects WHERE guild_id = :guild AND key = :key").param("guild", guild).param("key", key).update();
    }

    public String invite() {
        return db.sql("SELECT coalesce(invite, '') FROM discord_settings").query(String.class).optional().orElse("");
    }

    void saveInvite(String url) {
        db.sql("UPDATE discord_settings SET invite = :url").param("url", url, java.sql.Types.VARCHAR).update();
    }

    void remember(long guild, String key, long id) {
        db.sql("INSERT INTO discord_objects (guild_id, key, discord_id) VALUES (:guild, :key, :id) "
                        + "ON CONFLICT (guild_id, key) DO UPDATE SET discord_id = excluded.discord_id")
                .param("guild", guild).param("key", key).param("id", id).update();
    }
}
