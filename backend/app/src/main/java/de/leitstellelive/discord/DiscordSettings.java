package de.leitstellelive.discord;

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
     * @param maxOpen offene Tickets je Mitglied
     * @param news    Neuigkeiten des Spiels in den Kanal für Ankündigungen übernehmen
     * @param roles   Rollen, die sich jeder selbst geben kann, siehe {@link Pick}
     * @param layout  freie Kanäle, siehe {@link DiscordLayout}
     * @param color   Farbe der Nachrichten, zum Beispiel {@code #E3141B}
     */
    public record Options(Boolean tickets, Integer maxOpen, List<Topic> topics, Boolean news, Boolean releases,
                          List<String> roles, String layout, String welcome, String rules, String roleText,
                          String ticketIntro, String ticketReply, String color) {

        private Options orElse(Options d) {
            return new Options(or(tickets, d.tickets), or(maxOpen, d.maxOpen), or(topics, d.topics), or(news, d.news),
                    or(releases, d.releases), or(roles, d.roles), or(layout, d.layout), or(welcome, d.welcome),
                    or(rules, d.rules), or(roleText, d.roleText), or(ticketIntro, d.ticketIntro),
                    or(ticketReply, d.ticketReply), or(color, d.color));
        }

        int rgb() {
            return Integer.parseInt(color.substring(1), 16);
        }

        List<Pick> picks() {
            return roles.stream().map(Pick::of).toList();
        }

        private static <T> T or(T value, T other) {
            return value == null ? other : value;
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

    record Config(String token, Long guildId, Options options, Instant postsSince) {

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

    private final JdbcClient db;
    private final Json json;
    private final Options defaults;

    DiscordSettings(JdbcClient db, Json json) {
        this.db = db;
        this.json = json;
        try {
            defaults = json.read(new ClassPathResource("discord-defaults.json").getContentAsString(StandardCharsets.UTF_8),
                    Options.class);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public Options defaults() {
        return defaults;
    }

    Config current() {
        return db.sql("SELECT * FROM discord_settings").query((rs, i) -> new Config(rs.getString("token"),
                        Sql.nullableLong(rs, "guild_id"), json.read(rs.getString("options_json"), Options.class).orElse(defaults),
                        Sql.instant(rs, "posts_since"))).optional()
                .orElseGet(() -> new Config("", null, defaults, Instant.now()));
    }

    public Options options() {
        return current().options;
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
                + "guild_id = NULL, posts_since = now()").param("token", token).update();
    }

    /** Die Einstellungen bleiben für später stehen. */
    public void off() {
        db.sql("UPDATE discord_settings SET token = '', guild_id = NULL").update();
    }

    public void saveGuild(long guildId) {
        db.sql("UPDATE discord_settings SET guild_id = :id").param("id", guildId).update();
    }

    @Transactional
    public void saveOptions(Options options) {
        check(options);
        boolean restart = options.news && !current().options.news;
        db.sql("INSERT INTO discord_settings (options_json) VALUES (:options::jsonb) ON CONFLICT (id) DO UPDATE SET "
                        + "options_json = excluded.options_json, "
                        + "posts_since = CASE WHEN :restart THEN now() ELSE discord_settings.posts_since END")
                .param("options", json.write(options)).param("restart", restart).update();
    }

    static void check(Options o) {
        require(Stream.of(o.tickets, o.maxOpen, o.topics, o.news, o.releases, o.roles, o.layout, o.welcome, o.rules, o.roleText,
                o.ticketIntro, o.ticketReply, o.color).noneMatch(Objects::isNull), "Es fehlen Angaben.");
        require(Stream.concat(o.topics.stream(), o.roles.stream()).noneMatch(Objects::isNull), "Es fehlen Angaben.");
        require(o.maxOpen >= 1 && o.maxOpen <= 10, "Je Mitglied sind 1 bis 10 offene Tickets möglich.");
        require(!o.topics.isEmpty() && o.topics.size() <= 10, "Lege 1 bis 10 Themen für Tickets an.");
        Set<String> seen = new HashSet<>();
        for (Topic topic : o.topics) {
            require(text(topic.label, 1, 40), "Der Name eines Themas hat 1 bis 40 Zeichen.");
            require(text(topic.hint, 0, 100), "Die Frage zu einem Thema hat höchstens 100 Zeichen.");
            require(seen.add(DiscordLayout.plain(topic.label)), "Ein Thema kommt doppelt vor.");
        }
        require(o.roles.size() <= 20, "Mehr als 20 Rollen zur Wahl sind nicht möglich.");
        Set<String> roles = new HashSet<>();
        for (Pick pick : o.picks()) {
            String role = pick.key();
            require(text(pick.name, 1, 60), "Der Name einer Rolle hat 1 bis 60 Zeichen.");
            require(roles.add(role.toLowerCase(Locale.ROOT)), "Eine Rolle kommt doppelt vor.");
            require(DiscordSetup.STAFF.stream().noneMatch(s -> DiscordLayout.plain(s.name()).equalsIgnoreCase(role)),
                    "Die Rolle " + role + " gehört dem Team und darf nicht zur Wahl stehen.");
        }
        for (String text : List.of(o.welcome, o.rules, o.roleText, o.ticketIntro)) {
            require(text(text, 1, 2000), "Texte für Kanäle haben 1 bis 2000 Zeichen.");
        }
        require(text(o.ticketReply, 1, 1500), "Die Begrüßung im Ticket hat 1 bis 1500 Zeichen.");
        require(o.color.matches("#[0-9a-fA-F]{6}"), "Die Farbe sieht so aus: #E3141B.");
        require(o.layout.length() <= 20_000, "Die Liste der Kanäle ist zu lang.");
        DiscordLayout.parse(o.layout);
    }

    private static boolean text(String value, int min, int max) {
        return value != null && value.strip().length() >= min && value.length() <= max;
    }

    private static void require(boolean ok, String message) {
        if (!ok) {
            throw ApiException.badRequest(message);
        }
    }

    OptionalLong object(long guild, String key) {
        return db.sql("SELECT discord_id FROM discord_objects WHERE guild_id = :guild AND key = :key").param("guild", guild)
                .param("key", key).query(Long.class).optional().map(OptionalLong::of).orElseGet(OptionalLong::empty);
    }

    /** Nach dem Löschen eines einzelnen Kanals oder einer Rolle. */
    @Transactional
    public void gone(long guild, long id) {
        db.sql("DELETE FROM discord_objects WHERE guild_id = :guild AND discord_id = :id").param("guild", guild).param("id", id).update();
        db.sql("UPDATE discord_tickets SET closed_at = now(), closed_by = 'Server neu aufgebaut' WHERE channel_id = :id "
                + "AND closed_at IS NULL").param("id", id).update();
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
        db.sql("DELETE FROM discord_objects WHERE guild_id = :guild").param("guild", guild).update();
        db.sql("UPDATE discord_tickets SET closed_at = now(), closed_by = 'Server neu aufgebaut' WHERE guild_id = :guild "
                + "AND closed_at IS NULL").param("guild", guild).update();
    }

    void remember(long guild, String key, long id) {
        db.sql("INSERT INTO discord_objects (guild_id, key, discord_id) VALUES (:guild, :key, :id) "
                        + "ON CONFLICT (guild_id, key) DO UPDATE SET discord_id = excluded.discord_id")
                .param("guild", guild).param("key", key).param("id", id).update();
    }
}
