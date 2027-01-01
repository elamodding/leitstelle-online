package de.leitstellelive.discord;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.emoji.RichCustomEmoji;
import okhttp3.Interceptor;
import okhttp3.MultipartBody;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okio.Buffer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Tauscht in allem, was der Bot schreibt, die normalen Emojis gegen die vom Server. Das geschieht erst beim Absenden, der übrige Code
 * schreibt normale Emojis. Fehlt eines auf dem Server, bleibt das normale stehen. Namen von Kanälen und Rollen kennen nur normale Emojis.
 */
@Component
class DiscordIcons implements Interceptor {

    private record Icon(String name, long id, boolean moving) {
        /** So steht es in einer Nachricht. */
        String text() {
            return "<" + (moving ? "a" : "") + ":" + name + ":" + id + ">";
        }
    }

    private record Known(long guild, Map<String, Icon> icons) {
    }

    private static final Logger LOG = LoggerFactory.getLogger(DiscordIcons.class);
    /** Normales Emoji und was es ersetzt, das erste vorhandene gilt. Steht ein Name mehrfach da, führt er zum ersten Emoji zurück. */
    private static final Map<String, List<String>> NAMES = new LinkedHashMap<>();
    private static final Map<String, String> BACK = new HashMap<>();
    private static final String MARK = "icons";
    private static final Pattern CUSTOM = Pattern.compile("<a?:(\\w+):\\d+>");
    /**
     * Codeblöcke, Adressen und fertige Emojis bleiben, aus Linktexten wandert das Emoji davor, denn dort zeigt Discord keine eigenen. Mit „\“ davor ist es
     * kein Link, sondern der Text eines Spielers.
     */
    private static final Pattern FINE = Pattern.compile("(?s)```.*?```|`[^`\n]+`|<a?:\\w+:\\d+>|(?<!\\\\)\\[([^\\]\n]*)\\](?=\\(<?https?://)|https?://[^\\s<>)]+");
    private static final Pattern UPLOAD = Pattern.compile("/attachments/\\d+/\\d+/([^/?]+)");
    private static final Pattern EMOJI;
    private static final Pattern PATHS = Pattern.compile("/(channels/\\d+/(messages|threads)|interactions/\\d+/[^/]+/callback|webhooks/\\d+/).*");
    private static final int MODAL = 9;

    static {
        names("🚨 a_blaulicht blaulicht", "💬 sprechblase", "🎫 a_ticket ticket", "✅ haken", "❌ kreuz", "⛔ kreuz", "❓ frage", "❔ frage", "🎉 a_konfetti",
                "🔗 link", "🤝 handschlag", "🔒 schloss", "🔐 schloss", "🎮 gamepad", "🎲 gamepad", "📜 urkunde", "👥 verbund", "📸 kamera", "💰 a_credits credits",
                "📣 lautsprecher", "📢 lautsprecher", "🔊 lautsprecher", "🔇 stumm", "⏳ a_sanduhr sanduhr", "⌛ sanduhr", "🛡 schild", "🎭 masken", "🎧 headset",
                "📞 headset", "🎖 gold", "🏅 gold", "🥇 gold", "🥈 silber", "🥉 bronze", "🤖 a_roboter roboter", "📊 a_statistik statistik", "📈 diagramm",
                "🎁 a_geschenk geschenk", "📋 einsatz", "🎵 musik", "🙋 hund_dabei", "🌐 a_globus globus", "🌍 a_globus globus", "⏰ a_wecker wecker", "🕒 uhr",
                "📎 bueroklammer", "📌 pinnnadel", "🔴 punkt_rot", "🟠 punkt_orange", "🟡 punkt_gelb", "🟢 punkt_gruen", "🔵 punkt_blau", "⚪ punkt_weiss",
                "🔥 a_feuer feuer", "🚀 a_rakete booster", "🏆 a_pokal pokal", "📝 notiz", "✏ notiz", "✍ notiz", "⚠ a_warnung warnung", "🌴 palme",
                "📅 kalender", "📆 kalender", "📨 a_brief brief", "⚡ a_blitz", "📍 standort", "🚩 flagge", "🧠 gehirn", "🔑 schluessel", "🎙 mikrofon",
                "🎤 mikrofon", "🗣 mikrofon", "📖 buch", "⭐ a_stern stern", "👋 a_hund_moin hund_moin", "🚑 rtw", "🚓 streifenwagen", "🚒 hlf", "📻 funkgeraet",
                "📟 a_melder melder", "🔔 a_alarm", "🏷 etikett", "🆕 a_neu neu", "🎬 filmklappe", "📁 ordner", "🗂 ordner", "🗄 ordner", "🧹 besen", "🪪 ausweis",
                "👑 a_krone krone", "📰 zeitung", "🧭 kompass", "🧯 feuerloescher", "💡 info", "🗺 karte", "🏫 schule", "🎆 a_feuerwerk", "🎯 mission",
                "🏁 zielflagge", "⚙ a_zahnrad zahnrad", "🔧 zahnrad", "🔨 hammer", "😀 hund_lach", "🎨 palette", "🧩 puzzle", "⬆ a_level_up level_up", "🏢 buero",
                "🖥 computer", "⌨ computer", "👍 daumen_hoch", "👎 daumen_runter", "➕ plus", "💤 a_hund_schlaeft hund_schlaf", "❤ a_herz herz_rot", "🐞 a_kaefer kaefer",
                "☕ a_hund_kaffee hund_kaffee", "🆘 hilfe");
        // Teile eines zusammengesetzten Emojis und solche mit Hautton bleiben, sonst zerfielen sie.
        EMOJI = Pattern.compile("(?<!\u200D)(" + NAMES.keySet().stream().map(Pattern::quote).collect(Collectors.joining("|"))
                + ")\uFE0F?(?![\u200D\uFE0F\u20E3\\x{1F3FB}-\\x{1F3FF}])");
    }

    private final DiscordSettings settings;
    private final ObjectMapper mapper;
    private volatile Known known = new Known(0, Map.of());

    DiscordIcons(DiscordSettings settings, ObjectMapper mapper) {
        this.settings = settings;
        this.mapper = mapper;
    }

    private static void names(String... lines) {
        for (String line : lines) {
            List<String> parts = List.of(line.split(" "));
            NAMES.put(parts.get(0), parts.subList(1, parts.size()));
            parts.subList(1, parts.size()).forEach(name -> BACK.putIfAbsent(name, parts.get(0)));
        }
    }

    /** Welche normalen Emojis das Emoji des Servers ersetzt. */
    static List<String> replaces(String name) {
        return NAMES.entrySet().stream().filter(e -> e.getValue().contains(name)).map(Map.Entry::getKey).toList();
    }

    // ---- Stand auf dem Server

    /** Fragt Discord, welche der hochgeladenen Emojis noch da sind. */
    void refresh(Guild guild) {
        Map<String, Long> own = settings.objects(guild.getIdLong(), DiscordArt.EMOJI);
        Map<String, Icon> icons = new TreeMap<>();
        if (!own.isEmpty()) {
            for (RichCustomEmoji e : guild.retrieveEmojis().complete()) {
                Long id = own.get(DiscordArt.EMOJI + e.getName());
                if (id != null && id == e.getIdLong() && e.isAvailable() && BACK.containsKey(e.getName())) {
                    icons.put(e.getName(), new Icon(e.getName(), id, e.isAnimated()));
                }
            }
        }
        known = new Known(guild.getIdLong(), icons);
    }

    /** Ändert sich mit den Emojis, die der Bot einsetzt. Leer, solange er keine einsetzt. */
    String mark(Guild guild) {
        if (known.guild != guild.getIdLong()) {
            refresh(guild);
        }
        Map<String, Icon> icons = icons();
        return icons.isEmpty() ? "" : UUID.nameUUIDFromBytes(icons.toString().getBytes(StandardCharsets.UTF_8)).toString();
    }

    private Map<String, Icon> icons() {
        return settings.options().look().icons() ? known.icons : Map.of();
    }

    /**
     * Setzt die Emojis auch in die Nachrichten ein, die schon lange in den Kanälen stehen, oder nimmt sie dort wieder heraus. Nur auf dem
     * Arbeitsfaden, sonst könnte ein gerade geänderter Text verloren gehen.
     */
    void renew(Guild guild, DiscordLook.Wire wire) {
        String mark = mark(guild);
        long now = mark.isEmpty() ? 0 : UUID.fromString(mark).getMostSignificantBits() >>> 1;
        OptionalLong last = settings.object(guild.getIdLong(), MARK);
        if (last.orElse(0) == now) {
            return;
        }
        boolean complete = true;
        for (Map.Entry<String, Long> text : settings.objects(guild.getIdLong(), "text:").entrySet()) {
            OptionalLong channel = settings.object(guild.getIdLong(), channelOf(text.getKey().substring("text:".length())));
            if (channel.isEmpty() || guild.getGuildChannelById(channel.getAsLong()) == null) {
                continue;
            }
            try {
                renew(wire, "/channels/" + channel.getAsLong() + "/messages/" + text.getValue());
            } catch (DiscordForum.UnknownChannel | DiscordForum.UnknownMessage e) {
                // Von Hand gelöscht, da gibt es nichts mehr zu erneuern.
                LOG.debug("Nachricht {} gibt es nicht mehr", text.getKey());
            } catch (RuntimeException e) {
                LOG.debug("Nachricht {} nicht erneuert: {}", text.getKey(), e.toString());
                complete = false;
            }
        }
        // Sonst folgt in einer Stunde der nächste Anlauf.
        if (complete) {
            settings.remember(guild.getIdLong(), MARK, now);
        }
    }

    /** In welchem Kanal eine feste Nachricht steht. Die des Teams tragen den Schlüssel ihres Kanals. */
    static String channelOf(String text) {
        return switch (text.split(":")[0]) {
            case "rules", "tickets", "welcome", "roles" -> "channel:" + text;
            case "pings" -> "channel:roles";
            case "link" -> DiscordSetup.LINK;
            case "sites" -> DiscordSetup.SITES;
            case "questions" -> DiscordSetup.QUESTIONS;
            case "creators" -> DiscordSetup.CREATORS;
            case "ticketboard" -> DiscordSetup.TICKET_BOARD;
            default -> text;
        };
    }

    private void renew(DiscordLook.Wire wire, String path) {
        JsonNode message = wire.call("GET", path, null);
        if (message == null || !message.path("embeds").isArray()) {
            return;
        }
        ObjectNode now = mapper.createObjectNode();
        now.set("embeds", message.get("embeds").deepCopy());
        now.set("components", message.path("components").isArray() ? message.get("components").deepCopy() : mapper.createArrayNode());
        ObjectNode then = now.deepCopy();
        change(then, DiscordIcons::plain, DiscordIcons::plainEmoji);
        dress(then, icons());
        if (then.equals(now)) {
            return;
        }
        // Mit der Adresse statt dem Namen hinge Discord das Titelbild ein zweites Mal an.
        for (JsonNode embed : then.get("embeds")) {
            // Unter den Anhängen steht es nicht mehr, sobald es in der Nachricht gezeigt wird.
            Matcher upload = UPLOAD.matcher(embed.at("/image/url").asText());
            if (upload.find()) {
                ((ObjectNode) embed).putObject("image").put("url", "attachment://" + upload.group(1));
            }
        }
        wire.call("PATCH", path, mapper.convertValue(then, new TypeReference<Map<String, Object>>() {
        }));
    }

    // ---- Beim Absenden

    @Override
    public Response intercept(Chain chain) throws IOException {
        Request request = chain.request();
        Request dressed = null;
        try {
            dressed = dressed(request);
        } catch (IOException | RuntimeException e) {
            LOG.debug("Nachricht ohne Emojis des Servers: {}", e.toString());
        }
        if (dressed == null) {
            return chain.proceed(request);
        }
        Response answer = chain.proceed(dressed);
        if (answer.code() != 400) {
            return answer;
        }
        // Zu lang geworden oder ein Emoji ist gerade gelöscht worden: dann lieber wie gewohnt.
        answer.close();
        return chain.proceed(request);
    }

    /** {@code null}, wenn es nichts zu tauschen gibt. */
    private Request dressed(Request request) throws IOException {
        RequestBody body = request.body();
        if (body == null || known.icons.isEmpty() || !PATHS.matcher(request.url().encodedPath()).find()) {
            return null;
        }
        Map<String, Icon> icons = icons();
        if (icons.isEmpty()) {
            return null;
        }
        if (!(body instanceof MultipartBody parts)) {
            RequestBody changed = dressed(body, icons);
            return changed == null ? null : request.newBuilder().method(request.method(), changed).build();
        }
        MultipartBody.Builder builder = new MultipartBody.Builder(parts.boundary()).setType(parts.type());
        boolean any = false;
        for (MultipartBody.Part part : parts.parts()) {
            String head = part.headers() == null ? "" : part.headers().get("Content-Disposition");
            RequestBody changed = head != null && head.contains("name=\"payload_json\"") ? dressed(part.body(), icons) : null;
            any |= changed != null;
            builder.addPart(changed == null ? part : MultipartBody.Part.create(part.headers(), changed));
        }
        return any ? request.newBuilder().method(request.method(), builder.build()).build() : null;
    }

    private RequestBody dressed(RequestBody body, Map<String, Icon> icons) throws IOException {
        Buffer buffer = new Buffer();
        body.writeTo(buffer);
        JsonNode json = mapper.readTree(buffer.readByteArray());
        if (!(json instanceof ObjectNode now) || now.path("type").asInt() == MODAL && now.path("data").has("custom_id")) {
            return null;
        }
        ObjectNode then = now.deepCopy();
        dress(then, icons);
        return then.equals(now) ? null : RequestBody.create(mapper.writeValueAsBytes(then), body.contentType());
    }

    // ---- Tauschen

    /** Alle Emojis, die der Bot einsetzen kann. */
    static Set<String> names() {
        return BACK.keySet();
    }

    /** Nur für Tests: als lägen diese Emojis mit der Kennung 1 auf dem Server. */
    static void dressWith(ObjectNode message, List<String> there) {
        dress(message, there.stream().collect(Collectors.toMap(n -> n, n -> new Icon(n, 1, n.startsWith("a_")))));
    }

    private static void dress(ObjectNode message, Map<String, Icon> icons) {
        if (!icons.isEmpty()) {
            change(message, text -> dress(text, icons), emoji -> emoji.hasNonNull("id") ? emoji : json(icon(emoji.path("name").asText(), icons), emoji));
            labels(message, icons);
        }
    }

    private static ObjectNode json(Icon icon, ObjectNode otherwise) {
        return icon == null ? otherwise : JsonNodeFactory.instance.objectNode().put("name", icon.name).put("id", String.valueOf(icon.id)).put("animated", icon.moving);
    }

    private static Icon icon(String emoji, Map<String, Icon> icons) {
        return NAMES.getOrDefault(emoji.replace("\uFE0F", ""), List.of()).stream().map(icons::get).filter(Objects::nonNull).findFirst().orElse(null);
    }

    private static String dress(String text, Map<String, Icon> icons) {
        StringBuilder result = new StringBuilder();
        Matcher fine = FINE.matcher(text);
        int from = 0;
        while (fine.find()) {
            result.append(swap(text.substring(from, fine.start()), icons));
            String label = fine.group(1);
            Matcher first = label == null ? null : EMOJI.matcher(label);
            Icon icon = first != null && first.lookingAt() && first.end() < label.length() ? icon(first.group(1), icons) : null;
            result.append(icon == null ? fine.group() : icon.text() + " [" + label.substring(first.end()).strip() + "]");
            from = fine.end();
        }
        return result.append(swap(text.substring(from), icons)).toString();
    }

    private static String swap(String text, Map<String, Icon> icons) {
        return EMOJI.matcher(text).replaceAll(m -> {
            Icon icon = icon(m.group(1), icons);
            return Matcher.quoteReplacement(icon == null ? m.group() : icon.text());
        });
    }

    /** Auf Knöpfen und in Auswahllisten stehen eigene Emojis nur im Feld dafür, nicht in der Beschriftung. */
    private static void labels(JsonNode node, Map<String, Icon> icons) {
        for (JsonNode part : node) {
            labels(part, icons);
        }
        if (node instanceof ObjectNode part && part.path("label").isTextual() && !part.hasNonNull("emoji")
                && (part.path("type").asInt() == 2 || part.has("value") && !part.has("type"))) {
            String label = part.get("label").asText();
            Matcher first = EMOJI.matcher(label);
            Icon icon = first.lookingAt() && !label.substring(first.end()).isBlank() ? icon(first.group(1), icons) : null;
            if (icon != null) {
                part.put("label", label.substring(first.end()).strip());
                part.set("emoji", json(icon, part));
            }
        }
    }

    /** Geht alle Stellen einer Nachricht durch, an denen Discord eigene Emojis zeigt. */
    private static void change(ObjectNode message, UnaryOperator<String> text, UnaryOperator<ObjectNode> emoji) {
        limited(message, "content", 2000, text);
        for (JsonNode embed : message.path("embeds")) {
            limited(embed, "title", 256, text);
            limited(embed, "description", 4096, text);
            for (JsonNode field : embed.path("fields")) {
                limited(field, "name", 256, text);
                limited(field, "value", 1024, text);
            }
        }
        emojis(message.path("components"), emoji);
        for (String inner : List.of("data", "message")) {
            if (message.get(inner) instanceof ObjectNode part) {
                change(part, text, emoji);
            }
        }
    }

    private static void emojis(JsonNode node, UnaryOperator<ObjectNode> emoji) {
        for (JsonNode part : node) {
            emojis(part, emoji);
        }
        if (node instanceof ObjectNode part && part.get("emoji") instanceof ObjectNode now) {
            part.set("emoji", emoji.apply(now));
        }
    }

    private static void limited(JsonNode node, String field, int most, UnaryOperator<String> text) {
        if (node instanceof ObjectNode part && part.path(field).isTextual()) {
            String now = text.apply(part.get(field).asText());
            if (now.length() <= most) {
                part.put(field, now);
            }
        }
    }

    /** Für alles, was der Bot aus eigenen Nachrichten wieder einliest: mit normalen Emojis. */
    static String plain(String text) {
        return text == null ? null : CUSTOM.matcher(text).replaceAll(m -> Matcher.quoteReplacement(BACK.containsKey(m.group(1)) ? shown(BACK.get(m.group(1))) : m.group()));
    }

    /** Zum Vergleichen: gleichbedeutende Emojis werden zu einem. */
    static String same(String text) {
        return text == null ? null : EMOJI.matcher(plain(text)).replaceAll(m -> Matcher.quoteReplacement(BACK.get(NAMES.get(m.group(1)).get(0))));
    }

    private static ObjectNode plainEmoji(ObjectNode emoji) {
        String back = emoji.hasNonNull("id") ? BACK.get(emoji.path("name").asText()) : null;
        if (back != null) {
            emoji.removeAll();
            emoji.put("name", shown(back));
        }
        return emoji;
    }

    /** Zeichen, die es auch als Schrift gibt, brauchen den Zusatz, damit sie bunt erscheinen. */
    private static String shown(String emoji) {
        return emoji.codePointAt(0) < 0x1F000 && "⚠✏✍⚙⬆⌨❤".contains(emoji) || "🛡🎖🎙🗣🏷🗂🗄🗺🖥".contains(emoji) ? emoji + "\uFE0F" : emoji;
    }
}
