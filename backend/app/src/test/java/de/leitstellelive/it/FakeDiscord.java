package de.leitstellelive.it;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/** Nachgestelltes Discord: die nötigen REST-Aufrufe und eine einfache Gateway-Verbindung. Der Bot nutzt die echte Bibliothek. */
final class FakeDiscord implements AutoCloseable {

    record Call(String method, String path, String body) {
    }

    static final String TOKEN = "MTAwMDAwMDAwMDAwMDAwMDAx" + ".GtEsTx" + ".abcdefghijklmnopqrstuvwxyz0123456789AB";
    static final String BOT = "100000000000000001";
    static final String SECRET = "nur-fuer-tests-kein-echtes-secret";
    /** Wer auf der Seite von Discord zugestimmt hat. */
    static final String OAUTH = "310000000000000009";
    /** Wer beim Verknüpfen zustimmt. */
    volatile String account = OAUTH;
    /** Erlaubt er dabei auch, dass der Bot ihn auf einen Server holt? */
    volatile boolean joins = true;
    /** Das gerade gültige Token zum Erneuern, {@code null} nach dem Zurückziehen. */
    volatile String consent;
    private final AtomicLong tokens = new AtomicLong();
    /** Haben den Server verlassen. */
    final Set<String> gone = ConcurrentHashMap.newKeySet();
    /** Vom Server geworfen. */
    final Set<String> kicked = ConcurrentHashMap.newKeySet();
    static final String GUILD = "200000000000000001";
    /** Nicht auf dem Server. */
    static final String ABSENT = "390000000000000001";
    static final String OWNER = "300000000000000001";

    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpServer rest;
    private final ServerSocket gateway;
    /** Echte Kennungen enthalten die Uhrzeit, die Bibliothek prüft daran den Ablauf. */
    private final AtomicLong ids = new AtomicLong(System.currentTimeMillis() - 1420070400000L << 22);
    private final AtomicLong sequence = new AtomicLong();
    final List<Call> calls = new CopyOnWriteArrayList<>();
    final Map<String, ObjectNode> channels = new ConcurrentHashMap<>();
    final Map<String, ObjectNode> roles = new ConcurrentHashMap<>();
    final Map<String, List<ObjectNode>> messages = new ConcurrentHashMap<>();
    /** Mit diesem Fehler lehnt Discord Erinnerungen ab, 0 = nimmt sie an. */
    volatile int refuseReminder;
    /** Änderungen am Server und an Mitgliedern. */
    final ObjectNode guildChanges = mapper.createObjectNode();
    final Map<String, ObjectNode> memberChanges = new ConcurrentHashMap<>();
    final Map<String, List<String>> memberRoles = new ConcurrentHashMap<>();
    /** Beiträge in Forenkanälen, ihre Nachrichten stehen unter derselben Kennung in {@link #messages}. */
    final Map<String, ObjectNode> threads = new ConcurrentHashMap<>();
    /** Serverprofil, Emojis und Sticker. */
    final ObjectNode profile = mapper.createObjectNode();
    volatile boolean profileClosed;
    final List<ObjectNode> emojis = new CopyOnWriteArrayList<>();
    final List<ObjectNode> stickers = new CopyOnWriteArrayList<>();
    /** Plätze je für normale und animierte Emojis. */
    volatile int emojiSlots = 250;
    volatile boolean keepChannels;
    volatile boolean community;
    volatile boolean invitesGone;
    /** In diesen Kanal darf der Bot nicht schreiben. */
    volatile String mute;
    /** Nachrichten kommen an, ohne dass der Bot davon erfährt, wie bei einem Neustart. */
    volatile boolean offline;
    volatile String extraBotRole;
    volatile long botPermissions = ~0L >>> 10 & ~8L;
    private volatile Socket client;

    FakeDiscord(int port, int gatewayPort) throws IOException {
        InetAddress local = InetAddress.getLoopbackAddress();
        gateway = new ServerSocket(gatewayPort, 5, local);
        rest = HttpServer.create(new InetSocketAddress(local, port), 0);
        rest.setExecutor(Executors.newCachedThreadPool());
        rest.createContext("/", this::handle);
        rest.start();
        Thread thread = new Thread(this::accept, "fake-gateway");
        thread.setDaemon(true);
        thread.start();
    }

    /** Jede Kennung eine Millisekunde später, denn aus ihr liest JDA das Alter und danach sortiert es Rollen mit gleicher Position. */
    private String id() {
        return String.valueOf(ids.addAndGet(1 << 22));
    }

    private byte[] picture = {};

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath().replaceFirst("^/api/v10", "");
        String method = exchange.getRequestMethod();
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        String raw = body;
        if (path.equals("/bild.png")) {
            // Discord liefert Anhänge ohne Anmeldung aus.
            exchange.sendResponseHeaders(200, picture.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(picture);
            }
            return;
        }
        if (body.startsWith("--") && body.contains("name=\"payload_json\"")) {
            // Mit Dateien schickt die Bibliothek mehrere Teile, die Angaben stehen in einem davon.
            int start = body.indexOf("\r\n\r\n", body.indexOf("name=\"payload_json\"")) + 4;
            body = body.substring(start, body.indexOf("\r\n--", start));
        }
        String answer;
        int status = 200;
        if (path.equals("/oauth2/token")) {
            calls.add(new Call(method, path, raw));
            boolean renewal = body.contains("grant_type=refresh_token");
            boolean fits = body.contains("client_secret=" + SECRET) && body.contains("client_id=" + BOT)
                    && (renewal ? consent != null && ("&" + body + "&").contains("&refresh_token=" + consent + "&") : body.contains("code=gut"));
            status = fits ? 200 : 400;
            if (fits) {
                // Jedes Token zum Erneuern gilt nur einmal.
                consent = "dauer-" + tokens.incrementAndGet();
            }
            answer = fits ? "{\"access_token\": \"" + (renewal ? "mitnehmen" : "nur-kurz") + "\", \"token_type\": \"Bearer\", \"refresh_token\": \"" + consent
                    + "\", \"scope\": \"" + (joins ? "guilds.join identify" : "identify") + "\"}" : "{\"error\": \"invalid_grant\"}";
        } else if (path.equals("/oauth2/token/revoke")) {
            calls.add(new Call(method, path, raw));
            consent = null;
            answer = "{}";
        } else if ("Bearer nur-kurz".equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
            answer = user(account, "lena.funk", false).toString();
        } else if (!("Bot " + TOKEN).equals(exchange.getRequestHeaders().getFirst("Authorization"))
                && !path.startsWith("/interactions") && !path.startsWith("/webhooks")) {
            status = 401;
            answer = "{\"message\": \"401: Unauthorized\", \"code\": 0}";
        } else {
            calls.add(new Call(method, path, raw));
            JsonNode result;
            try {
                // Der Verlauf passt immer auf die erste Seite.
                String query = exchange.getRequestURI().getQuery();
                result = query != null && !path.contains("/threads/") && !path.contains("/audit-logs") && query.contains("before=") && !query.contains("before=0") ? mapper.createArrayNode()
                        : answer(method, path, query, body);
            } catch (RuntimeException e) {
                e.printStackTrace();
                throw e;
            }
            answer = result == null ? "" : result.toString();
            status = result == null ? 204 : result.path("code").isInt() ? result.get("code").asInt() == 50035 ? 400 : 404 : 200;
        }
        byte[] bytes = answer.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private JsonNode answer(String method, String path, String query, String body) throws IOException {
        String[] parts = path.substring(1).split("/");
        if (path.equals("/applications/@me")) {
            return mapper.readTree("{\"id\": \"" + BOT + "\", \"name\": \"Funkbot\", \"flags\": " + (1 << 19 | 1 << 15) + "}");
        }
        if (path.startsWith("/gateway")) {
            return mapper.readTree("{\"url\": \"ws://127.0.0.1:" + gateway.getLocalPort() + "\", \"shards\": 1, "
                    + "\"session_start_limit\": {\"total\": 1000, \"remaining\": 999, \"reset_after\": 0, \"max_concurrency\": 1}}");
        }
        if (path.equals("/users/@me")) {
            return user(BOT, "Funkbot", true);
        }
        if (method.equals("PATCH") && path.equals("/guilds/" + GUILD)) {
            guildChanges.setAll((ObjectNode) mapper.readTree(body));
            return mapper.createObjectNode().put("id", GUILD).setAll((ObjectNode) mapper.readTree(body));
        }
        if (path.equals("/guilds/" + GUILD + "/profile")) {
            if (profileClosed) {
                return mapper.createObjectNode().put("message", "Missing Access").put("code", 50001);
            }
            if (method.equals("PATCH")) {
                profile.setAll((ObjectNode) mapper.readTree(body));
            }
            return profile;
        }
        if (path.equals("/guilds/" + GUILD + "/emojis")) {
            if (method.equals("GET")) {
                return mapper.valueToTree(emojis);
            }
            JsonNode sent = mapper.readTree(body);
            boolean moving = sent.get("image").asText().startsWith("data:image/gif");
            if (emojis.stream().filter(e -> e.get("animated").asBoolean() == moving).count() >= emojiSlots) {
                return mapper.createObjectNode().put("message", "Maximum number of emojis reached").put("code", moving ? 30018 : 30008);
            }
            ObjectNode emoji = mapper.createObjectNode().put("id", id()).put("name", sent.get("name").asText()).put("animated", moving)
                    .put("available", true).put("managed", false).put("require_colons", true);
            emoji.putArray("roles");
            emojis.add(emoji);
            return emoji;
        }
        if (path.equals("/guilds/" + GUILD + "/stickers")) {
            if (method.equals("GET")) {
                return mapper.valueToTree(stickers);
            }
            ObjectNode sticker = mapper.createObjectNode().put("id", id()).put("type", 2).put("format_type", 1).put("available", true).put("guild_id", GUILD);
            for (String field : List.of("name", "description", "tags")) {
                int start = body.indexOf("\r\n\r\n", body.indexOf("name=\"" + field + "\"")) + 4;
                sticker.put(field, body.substring(start, body.indexOf("\r\n--", start)));
            }
            stickers.add(sticker);
            return sticker;
        }
        if (parts[0].equals("guilds") && parts.length == 3 && parts[2].equals("audit-logs")) {
            ObjectNode log = mapper.createObjectNode();
            for (String empty : List.of("users", "webhooks", "integrations", "threads", "application_commands", "guild_scheduled_events", "auto_moderation_rules")) {
                log.putArray(empty);
            }
            ArrayNode entries = log.putArray("audit_log_entries");
            if (query.contains("action_type=20") && !query.matches(".*before=[1-9].*")) {
                kicked.forEach(k -> entries.addObject().put("id", id()).put("target_id", k).put("user_id", OWNER).put("action_type", 20));
            }
            return log;
        }
        if (parts[0].equals("guilds") && parts.length >= 4 && parts[2].equals("members")) {
            if (method.equals("PATCH")) {
                ObjectNode change = (ObjectNode) mapper.readTree(body);
                if (change.has("roles")) {
                    List<String> now = new CopyOnWriteArrayList<>();
                    change.remove("roles").forEach(r -> now.add(r.asText()));
                    memberRoles.put(parts[3], now);
                }
                if (change.has("channel_id")) {
                    voice(parts[3], change.remove("channel_id").asText());
                }
                if (!change.isEmpty()) {
                    memberChanges.put(parts[3], change);
                }
                return null;
            }
            if (parts.length == 4 && method.equals("PUT")) {
                if (!gone.contains(parts[3])) {
                    return null;
                }
                if (!mapper.readTree(body).path("access_token").asText().equals("mitnehmen")) {
                    return mapper.createObjectNode().put("message", "Invalid OAuth2 access token").put("code", 50025);
                }
                join(parts[3]);
                return member(parts[3]);
            }
            if (parts.length == 6) {
                List<String> own = memberRoles.computeIfAbsent(parts[3], k -> new CopyOnWriteArrayList<>());
                own.remove(parts[5]);
                if (method.equals("PUT")) {
                    own.add(parts[5]);
                }
                return null;
            }
            return parts[3].equals(ABSENT) || gone.contains(parts[3]) ? mapper.createObjectNode().put("message", "Unknown Member").put("code", 10007) : member(parts[3]);
        }
        if (method.equals("PATCH") && parts[0].equals("guilds") && parts.length == 4 && parts[2].equals("roles")) {
            if (roles.containsKey(parts[3])) {
                roles.get(parts[3]).setAll((ObjectNode) mapper.readTree(body));
                dispatch("GUILD_ROLE_UPDATE", mapper.createObjectNode().put("guild_id", GUILD).set("role", roles.get(parts[3])));
            }
            return null;
        }
        if (method.equals("PATCH") && path.equals("/guilds/" + GUILD + "/roles")) {
            for (JsonNode moved : mapper.readTree(body)) {
                ObjectNode role = roles.get(moved.get("id").asText());
                if (role != null) {
                    role.set("position", moved.get("position"));
                    dispatch("GUILD_ROLE_UPDATE", mapper.createObjectNode().put("guild_id", GUILD).set("role", role));
                }
            }
            return null;
        }
        if (method.equals("PATCH") && path.equals("/guilds/" + GUILD + "/channels")) {
            for (JsonNode moved : mapper.readTree(body)) {
                channels.get(moved.get("id").asText()).set("position", moved.get("position"));
            }
            return null;
        }
        if (method.equals("PATCH") && parts[0].equals("channels") && parts.length == 2 && threads.containsKey(parts[1])) {
            JsonNode change = mapper.readTree(body);
            if (change.has("applied_tags")) {
                threads.get(parts[1]).set("applied_tags", change.get("applied_tags"));
            }
            changeThread(parts[1], change.path("name").asText(threads.get(parts[1]).get("name").asText()),
                    change.path("locked").asBoolean(locked(parts[1])), change.path("archived").asBoolean(false));
            return threads.get(parts[1]);
        }
        if (method.equals("GET") && parts[0].equals("channels") && parts.length == 2 && threads.containsKey(parts[1])) {
            return threads.get(parts[1]);
        }
        if (method.equals("GET") && parts[0].equals("channels") && parts.length == 2 && channels.containsKey(parts[1])) {
            return channels.get(parts[1]);
        }
        if (method.equals("GET") && path.endsWith("/threads/active")) {
            return listed(threads.values().stream().filter(t -> !t.at("/thread_metadata/archived").asBoolean()).toList());
        }
        if (method.equals("GET") && path.endsWith("/threads/archived/public")) {
            String before = query == null || !query.contains("before=") ? "9" : query.replaceFirst(".*before=([0-9T:-]+).*", "$1");
            return listed(threads.values().stream().filter(t -> t.get("parent_id").asText().equals(parts[1]) && t.at("/thread_metadata/archived").asBoolean()
                    && t.at("/thread_metadata/archive_timestamp").asText().compareTo(before) < 0).toList());
        }
        if (method.equals("POST") && parts[0].equals("channels") && parts.length == 3 && parts[2].equals("threads")) {
            JsonNode post = mapper.readTree(body);
            String id = thread(parts[1], BOT, post.get("name").asText());
            if (post.hasNonNull("applied_tags")) {
                threads.get(id).set("applied_tags", post.get("applied_tags"));
            }
            ObjectNode first = message(id, BOT, "Funkbot", post.at("/message/content").asText()).put("id", id);
            post.at("/message/embeds").forEach(e -> first.withArray("embeds").add(((ObjectNode) e).put("type", "rich")));
            messages.computeIfAbsent(id, k -> new CopyOnWriteArrayList<>()).add(first);
            ObjectNode answer = threads.get(id).deepCopy();
            answer.set("message", first);
            return answer;
        }
        if (method.equals("DELETE") && parts[0].equals("channels") && parts.length == 2 && threads.containsKey(parts[1])) {
            JsonNode gone = threads.get(parts[1]);
            removeThread(parts[1]);
            return gone;
        }
        if (method.equals("PATCH") && parts[0].equals("channels") && parts.length == 2 && !channels.containsKey(parts[1])) {
            return mapper.createObjectNode().put("message", "Unknown Channel").put("code", 10003);
        }
        if (method.equals("PATCH") && parts[0].equals("channels") && parts.length == 2) {
            ObjectNode change = (ObjectNode) mapper.readTree(body);
            if (change.has("available_tags")) {
                tagLists.incrementAndGet();
                change.get("available_tags").forEach(t -> ((ObjectNode) t).put("id", t.path("id").asText(id())));
                channels.get(parts[1]).setAll(change);
                dispatch("CHANNEL_UPDATE", channels.get(parts[1]));
                return channels.get(parts[1]);
            }
            channels.get(parts[1]).setAll(change);
            return null;
        }
        if (parts[0].equals("channels") && parts.length == 4 && parts[2].equals("permissions")) {
            ArrayNode kept = mapper.createArrayNode();
            channels.get(parts[1]).path("permission_overwrites").forEach(o -> {
                if (!o.get("id").asText().equals(parts[3])) {
                    kept.add(o);
                }
            });
            if (method.equals("PUT")) {
                kept.add(((ObjectNode) mapper.readTree(body)).put("id", parts[3]));
            }
            channels.get(parts[1]).set("permission_overwrites", kept);
            dispatch("CHANNEL_UPDATE", channels.get(parts[1]));
            return null;
        }
        if (path.startsWith("/invites/") && invitesGone) {
            return mapper.createObjectNode().put("message", "Unknown Invite").put("code", 10006);
        }
        if (path.endsWith("/invites") || path.startsWith("/invites/")) {
            return mapper.readTree("{\"code\": \"funk\", \"type\": 0, \"channel\": {\"id\": \"" + (parts[0].equals("invites") ? GUILD : parts[1]) + "\", \"name\": \"regeln\", \"type\": 0}, "
                    + "\"guild\": {\"id\": \"" + GUILD + "\", \"name\": \"Testleitstelle\", \"verification_level\": 1, \"features\": []}, "
                    + "\"uses\": 0, \"max_uses\": 0, \"max_age\": 0, \"temporary\": false, \"created_at\": \"2026-12-24T12:00:00+00:00\"}");
        }
        if (path.endsWith("/commands")) {
            return mapper.createArrayNode();
        }
        if (method.equals("POST") && path.endsWith("/roles")) {
            ObjectNode role = (ObjectNode) mapper.readTree(body);
            role.put("id", id()).put("position", 1).put("managed", false).put("mentionable", false);
            if (!role.has("colors")) {
                role.set("colors", mapper.createObjectNode().put("primary_color", role.path("color").asInt()));
            }
            roles.put(role.get("id").asText(), role);
            return role;
        }
        if (method.equals("POST") && path.endsWith("/channels") && parts[0].equals("guilds")) {
            ObjectNode channel = (ObjectNode) mapper.readTree(body);
            channel.put("id", id()).put("position", channels.size()).put("guild_id", GUILD).put("bitrate", 64000)
                    .put("user_limit", 0);
            channels.put(channel.get("id").asText(), channel);
            return channel;
        }
        if (path.equals("/users/@me/channels")) {
            return mapper.readTree("{\"id\": \"" + id() + "\", \"type\": 1, \"recipients\": ["
                    + user(mapper.readTree(body).get("recipient_id").asText(), "Lena", false) + "]}");
        }
        if (path.contains("/reactions/")) {
            return null;
        }
        if (path.endsWith("/threads")) {
            return mapper.readTree("{\"id\": \"" + parts[3] + "\", \"guild_id\": \"" + GUILD + "\", \"parent_id\": \"" + parts[1] + "\", \"owner_id\": \"" + BOT
                    + "\", \"type\": 11, \"name\": \"Thema\", \"message_count\": 0, \"total_message_sent\": 0, \"member_count\": 1, \"rate_limit_per_user\": 0, "
                    + "\"thread_metadata\": {\"archived\": false, \"locked\": false, \"auto_archive_duration\": 1440, "
                    + "\"archive_timestamp\": \"2026-12-24T12:00:00+00:00\", \"create_timestamp\": \"2026-12-24T12:00:00+00:00\"}}");
        }
        if (parts[0].equals("channels") && parts.length > 2 && parts[2].equals("messages")) {
            if (refuseReminder != 0 && method.equals("POST") && body.contains("away:off")) {
                return mapper.createObjectNode().put("message", "abgelehnt").put("code", refuseReminder);
            }
            List<ObjectNode> list = messages.computeIfAbsent(parts[1], k -> new CopyOnWriteArrayList<>());
            // Ein Knopf mit einem Emoji, das es nicht mehr gibt.
            if (body.startsWith("{") && mapper.readTree(body).path("components").findValues("emoji").stream().filter(e -> e.hasNonNull("id"))
                    .anyMatch(e -> emojis.stream().noneMatch(known -> known.get("id").equals(e.get("id"))))) {
                return mapper.createObjectNode().put("message", "Invalid Form Body").put("code", 50035);
            }
            if (method.equals("GET")) {
                if (parts.length == 4) {
                    return list.stream().filter(m -> m.get("id").asText().equals(parts[3])).findFirst()
                            .orElseGet(() -> mapper.createObjectNode().put("message", "Unknown Message").put("code", 10008));
                }
                List<ObjectNode> newest = new ArrayList<>(list);
                if (query != null && query.contains("after=")) {
                    long after = Long.parseLong(query.replaceFirst(".*after=(\\d+).*", "$1"));
                    newest.removeIf(m -> m.get("id").asLong() <= after);
                }
                if (query != null && query.contains("before=")) {
                    long before = Long.parseLong(query.replaceFirst(".*before=(\\d+).*", "$1"));
                    newest.removeIf(m -> m.get("id").asLong() >= before);
                }
                java.util.Collections.reverse(newest);
                return mapper.valueToTree(newest);
            }
            if (method.equals("DELETE") || path.endsWith("bulk-delete")) {
                String gone = method.equals("DELETE") ? parts[3] : body;
                list.removeIf(m -> gone.contains(m.get("id").asText()));
                return null;
            }
            if (method.equals("PATCH") && parts[1].equals(mute)) {
                return mapper.createObjectNode().put("message", "Missing Permissions").put("code", 50013);
            }
            if (method.equals("PATCH")) {
                JsonNode change = body.startsWith("{") ? mapper.readTree(body) : mapper.createObjectNode();
                list.stream().filter(m -> m.get("id").asText().equals(parts[3]) && change.has("components")).forEach(m -> m.set("components", change.get("components")));
                list.stream().filter(m -> m.get("id").asText().equals(parts[3]) && change.has("embeds")).forEach(m -> {
                    change.get("embeds").forEach(e -> ((ObjectNode) e).put("type", "rich"));
                    m.set("embeds", change.get("embeds"));
                });
                return list.stream().filter(m -> m.get("id").asText().equals(parts[3])).findFirst()
                        .orElseGet(() -> mapper.createObjectNode().put("message", "Unknown Message").put("code", 10008));
            }
            if (parts[1].equals(mute)) {
                return mapper.createObjectNode().put("message", "Missing Permissions").put("code", 50013);
            }
            ObjectNode message = message(parts[1], BOT, "Funkbot", body.startsWith("{") ? mapper.readTree(body).path("content").asText()
                    : "Datei");
            if (body.startsWith("{") && mapper.readTree(body).has("embeds")) {
                mapper.readTree(body).get("embeds").forEach(e -> message.withArray("embeds").add(((ObjectNode) e).put("type", "rich")));
            }
            if (body.startsWith("{") && mapper.readTree(body).has("components")) {
                message.set("components", mapper.readTree(body).get("components"));
            }
            list.add(message);
            return message;
        }
        if (parts[0].equals("channels") && method.equals("DELETE") && parts.length == 2) {
            return keepChannels ? mapper.createObjectNode().put("message", "Missing Permissions").put("code", 50013)
                    : channels.remove(parts[1]);
        }
        if (method.equals("DELETE") && parts.length == 4 && parts[2].equals("roles")) {
            roles.remove(parts[3]);
            return null;
        }
        if (parts[0].equals("interactions")) {
            return mapper.readTree("{\"interaction\": {\"id\": \"" + parts[1] + "\", \"type\": 3}, "
                    + "\"resource\": {\"type\": 5}}");
        }
        if (parts[0].equals("webhooks")) {
            return message(GUILD, BOT, "Funkbot", "");
        }
        return null;
    }

    private JsonNode user(String id, String name, boolean bot) throws IOException {
        return mapper.readTree("{\"id\": \"" + id + "\", \"username\": \"" + name + "\", \"discriminator\": \"0\", \"bot\": " + bot + "}");
    }

    private ObjectNode message(String channel, String author, String name, String content) throws IOException {
        ObjectNode message = (ObjectNode) mapper.readTree("{\"type\": 0, \"timestamp\": \"2026-12-24T12:00:00+00:00\", \"tts\": false, "
                + "\"mention_everyone\": false, \"mentions\": [], \"mention_roles\": [], \"attachments\": [], \"embeds\": [], "
                + "\"pinned\": false, \"flags\": 0}");
        message.put("id", id()).put("channel_id", channel).put("content", content).set("author", user(author, name, author.equals(BOT)));
        return message;
    }

    private ObjectNode member(String id) throws IOException {
        ObjectNode member = mapper.createObjectNode().put("joined_at", "2026-12-01T12:00:00+00:00").put("permissions", "0")
                .put("deaf", false).put("mute", false).put("flags", 0);
        member.set("user", user(id, "Lena", false));
        member.set("roles", mapper.valueToTree(memberRoles.getOrDefault(id, List.of())));
        return member;
    }

    /** Ein Mitglied schreibt in einen Kanal. */
    String write(String channel, String user, String text) throws IOException {
        return send(message(channel, user, "Lena", text), user);
    }

    /** Ein Mitglied schickt ein Bild. */
    String write(String channel, String user, String text, byte[] png) throws IOException {
        picture = png;
        String url = "http://127.0.0.1:" + rest.getAddress().getPort() + "/bild.png";
        ObjectNode message = message(channel, user, "Lena", text);
        message.withArray("attachments").add(mapper.readTree("{\"id\": \"" + id() + "\", \"filename\": \"bild.png\", \"content_type\": \"image/png\", \"size\": " + png.length
                + ", \"width\": 60, \"height\": 40, \"url\": \"" + url + "\", \"proxy_url\": \"" + url + "\"}"));
        return send(message, user);
    }

    private String send(ObjectNode message, String user) throws IOException {
        String channel = message.get("channel_id").asText();
        if (threads.containsKey(channel)) {
            threads.get(channel).set("last_message_id", message.get("id"));
        }
        message.put("guild_id", GUILD).set("member", member(user));
        ((ObjectNode) message.get("member")).remove("user");
        messages.computeIfAbsent(channel, k -> new CopyOnWriteArrayList<>()).add(message);
        if (!offline) {
            dispatch("MESSAGE_CREATE", message);
        }
        return message.get("id").asText();
    }

    /** Jemand löscht eine Nachricht von Hand. */
    void erase(String channel, String id) throws IOException {
        messages.get(channel).removeIf(m -> m.get("id").asText().equals(id));
        if (offline) {
            return;
        }
        dispatch("MESSAGE_DELETE", mapper.createObjectNode().put("id", id).put("channel_id", channel).put("guild_id", GUILD));
    }

    private ObjectNode listed(List<ObjectNode> list) {
        ObjectNode result = mapper.createObjectNode().put("has_more", false);
        result.set("threads", mapper.valueToTree(list));
        result.set("members", mapper.createArrayNode());
        return result;
    }

    boolean locked(String thread) {
        return threads.get(thread).at("/thread_metadata/locked").asBoolean();
    }

    private String thread(String forum, String user, String title) throws IOException {
        String id = id();
        ObjectNode thread = (ObjectNode) mapper.readTree("{\"type\": 11, \"message_count\": 0, \"total_message_sent\": 0, \"member_count\": 1, \"rate_limit_per_user\": 0, "
                + "\"applied_tags\": [], \"flags\": 0, \"thread_metadata\": {\"archived\": false, \"locked\": false, \"auto_archive_duration\": 1440, "
                + "\"archive_timestamp\": \"2026-12-24T12:00:00+00:00\", \"create_timestamp\": \"2026-12-24T12:00:00+00:00\"}}");
        thread.put("id", id).put("guild_id", GUILD).put("parent_id", forum).put("owner_id", user).put("name", title).put("last_message_id", id);
        threads.put(id, thread);
        if (!offline) {
            dispatch("THREAD_CREATE", thread);
        }
        return id;
    }

    /** Ein Mitglied eröffnet einen Beitrag in einem Forenkanal. */
    String post(String forum, String user, String title, String text) throws IOException {
        String id = thread(forum, user, title);
        send(message(id, user, "Lena", text).put("id", id), user);
        return id;
    }

    /** Jemand ändert den Beitrag selbst. */
    void changeThread(String id, String title, boolean locked, boolean archived) throws IOException {
        ObjectNode thread = threads.get(id).put("name", title);
        ((ObjectNode) thread.get("thread_metadata")).put("locked", locked).put("archived", archived);
        if (!offline) {
            dispatch("THREAD_UPDATE", thread);
        }
    }

    /** So oft hat der Bot die Markierungen eines Forenkanals geschickt. */
    final java.util.concurrent.atomic.AtomicInteger tagLists = new java.util.concurrent.atomic.AtomicInteger();

    /** Jemand ändert die Markierungen eines Forenkanals. @param tags als JSON-Liste, neue ohne Kennung */
    void setTags(String forum, String tags) throws IOException {
        JsonNode list = mapper.readTree(tags);
        list.forEach(t -> ((ObjectNode) t).put("id", t.path("id").asText(id())));
        channels.get(forum).set("available_tags", list);
        if (!offline) {
            dispatch("CHANNEL_UPDATE", channels.get(forum));
        }
    }

    /** Jemand markiert einen Beitrag. */
    void mark(String thread, List<String> tags) throws IOException {
        threads.get(thread).set("applied_tags", mapper.valueToTree(tags));
        if (!offline) {
            dispatch("THREAD_UPDATE", threads.get(thread));
        }
    }

    void removeThread(String id) throws IOException {
        JsonNode thread = threads.remove(id);
        messages.remove(id);
        if (!offline) {
            dispatch("THREAD_DELETE", mapper.createObjectNode().put("id", id).put("guild_id", GUILD).put("type", 11).put("parent_id", thread.get("parent_id").asText()));
        }
    }

    /** Ein Mitglied ändert seine Nachricht. */
    void edit(String channel, String id, String text) throws IOException {
        ObjectNode message = messages.get(channel).stream().filter(m -> m.get("id").asText().equals(id)).findFirst().orElseThrow();
        message.put("content", text).put("edited_timestamp", "2026-12-24T12:30:00+00:00");
        if (!offline) {
            dispatch("MESSAGE_UPDATE", message);
        }
    }

    /** Discord lädt zu einem Link die Vorschau nach. */
    void preview(String channel, String id) throws IOException {
        ObjectNode message = messages.get(channel).stream().filter(m -> m.get("id").asText().equals(id)).findFirst().orElseThrow();
        dispatch("MESSAGE_UPDATE", message);
    }

    /** @param kick jemand hat ihn hinausgeworfen */
    void leave(String user, boolean kick) throws IOException {
        gone.add(user);
        if (kick) {
            kicked.add(user);
        }
        dispatch("GUILD_MEMBER_REMOVE", mapper.createObjectNode().put("guild_id", GUILD).set("user", user(user, "weg", false)));
    }

    /** Jemand tritt dem Server bei. */
    void join(String user) throws IOException {
        gone.remove(user);
        dispatch("GUILD_MEMBER_ADD", ((ObjectNode) member(user)).put("guild_id", GUILD));
    }

    /** Jemand betritt oder wechselt einen Sprachkanal, {@code null} zum Verlassen. */
    void voice(String user, String channel) throws IOException {
        ObjectNode state = mapper.createObjectNode().put("guild_id", GUILD).put("user_id", user).put("channel_id", channel).put("session_id", "v" + user)
                .put("deaf", false).put("mute", false).put("self_deaf", false).put("self_mute", false).put("self_video", false).put("suppress", false);
        state.set("member", member(user));
        dispatch("VOICE_STATE_UPDATE", state);
    }

    /** Jemand löscht einen Kanal von Hand. */
    void removeChannel(String id) throws IOException {
        dispatch("CHANNEL_DELETE", channels.remove(id));
    }

    /** Jemand vergibt oder nimmt Rollen von Hand. */
    void setRoles(String member, List<String> now) throws IOException {
        memberRoles.put(member, new CopyOnWriteArrayList<>(now));
        dispatch("GUILD_MEMBER_UPDATE", ((ObjectNode) member(member)).put("guild_id", GUILD));
    }

    void removeRole(String id) throws IOException {
        roles.remove(id);
        dispatch("GUILD_ROLE_DELETE", mapper.createObjectNode().put("guild_id", GUILD).put("role_id", id));
    }

    /** Klick, Formular oder Befehl eines Mitglieds. */
    void interact(int type, String user, List<String> memberRoles, String channel, String data) throws IOException {
        ObjectNode event = mapper.createObjectNode().put("version", 1).put("id", id()).put("token", "t" + id())
                .put("application_id", BOT).put("type", type).put("guild_id", GUILD).put("channel_id", channel)
                .put("locale", "de").put("guild_locale", "de").put("app_permissions", "0").put("context", 0);
        event.set("authorizing_integration_owners", mapper.createObjectNode());
        event.set("entitlements", mapper.createArrayNode());
        event.set("guild", mapper.createObjectNode().put("id", GUILD));
        event.set("channel", threads.containsKey(channel) ? threads.get(channel) : channels.get(channel));
        event.set("data", mapper.readTree(data));
        ObjectNode member = member(user);
        member.set("roles", mapper.valueToTree(memberRoles));
        event.set("member", member);
        if (type == 3) {
            event.set("message", message(channel, BOT, "Funkbot", ""));
        }
        dispatch("INTERACTION_CREATE", event);
    }

    /** Klick auf einen Knopf in einer Direktnachricht, dort gibt es weder Server noch Mitglied. */
    void clickPrivately(String user, String channel, String button) throws IOException {
        ObjectNode event = mapper.createObjectNode().put("version", 1).put("id", id()).put("token", "t" + id())
                .put("application_id", BOT).put("type", 3).put("channel_id", channel).put("locale", "de").put("app_permissions", "0").put("context", 1);
        event.set("authorizing_integration_owners", mapper.createObjectNode());
        event.set("entitlements", mapper.createArrayNode());
        event.set("channel", mapper.createObjectNode().put("id", channel).put("type", 1));
        event.set("user", mapper.readTree(user(user, "Lena", false).toString()));
        event.set("data", mapper.createObjectNode().put("custom_id", button).put("component_type", 2).put("id", 1));
        event.set("message", message(channel, BOT, "Funkbot", ""));
        dispatch("INTERACTION_CREATE", event);
    }

    private void accept() {
        while (!gateway.isClosed()) {
            try {
                Socket socket = gateway.accept();
                Thread thread = new Thread(() -> serve(socket), "fake-gateway-client");
                thread.setDaemon(true);
                thread.start();
            } catch (IOException e) {
                return;
            }
        }
    }

    private void serve(Socket socket) {
        try (socket) {
            DataInputStream in = new DataInputStream(socket.getInputStream());
            StringBuilder head = new StringBuilder();
            while (head.indexOf("\r\n\r\n") < 0) {
                head.append((char) in.readUnsignedByte());
            }
            String key = head.toString().lines().filter(l -> l.toLowerCase().startsWith("sec-websocket-key:")).findFirst()
                    .orElseThrow().split(":", 2)[1].strip();
            String accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1")
                    .digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes(StandardCharsets.US_ASCII)));
            socket.getOutputStream().write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                    + "Sec-WebSocket-Accept: " + accept + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            send(socket, "{\"op\": 10, \"d\": {\"heartbeat_interval\": 30000}}");
            while (true) {
                int first = in.readUnsignedByte();
                int second = in.readUnsignedByte();
                long length = second & 127;
                length = length == 126 ? in.readUnsignedShort() : length == 127 ? in.readLong() : length;
                byte[] mask = in.readNBytes(4);
                byte[] data = in.readNBytes((int) length);
                for (int i = 0; i < data.length; i++) {
                    data[i] ^= mask[i % 4];
                }
                if ((first & 15) == 8) {
                    return;
                }
                JsonNode message = mapper.readTree(data);
                if (message.path("op").asInt() == 1) {
                    send(socket, "{\"op\": 11}");
                } else if (message.path("op").asInt() == 8) {
                    ObjectNode chunk = mapper.createObjectNode().put("guild_id", GUILD).put("chunk_index", 0).put("chunk_count", 1)
                            .put("nonce", message.path("d").path("nonce").asText());
                    chunk.putArray("not_found");
                    ArrayNode all = chunk.putArray("members");
                    for (String id : memberRoles.keySet()) {
                        if (!id.equals(BOT)) {
                            all.add(member(id));
                        }
                    }
                    dispatch("GUILD_MEMBERS_CHUNK", chunk);
                } else if (message.path("op").asInt() == 2) {
                    // Erst jetzt gilt die Verbindung. Eine des vorigen Tests, die noch einmal anklopft, bekäme sonst die Ereignisse.
                    client = socket;
                    dispatch("READY", mapper.readTree("{\"v\": 10, \"session_id\": \"s\", \"resume_gateway_url\": \"ws://127.0.0.1:"
                            + gateway.getLocalPort() + "\", \"user\": " + user(BOT, "Funkbot", true) + ", \"private_channels\": [], "
                            + "\"guilds\": [{\"id\": \"" + GUILD + "\", \"unavailable\": true}], \"application\": {\"id\": \"" + BOT
                            + "\", \"flags\": 0}}"));
                    // Ohne GUILDS schickt auch das echte Discord keine Server.
                    if ((message.path("d").path("intents").asLong() & 1) != 0) {
                        dispatch("GUILD_CREATE", guild(GUILD, "Testleitstelle", roles.values(), channels.values()));
                    }
                }
            }
        } catch (Exception e) {
            // Verbindung beendet.
        }
    }

    /** Jemand lädt den Bot auf einen anderen Server ein. */
    void joinOther() throws IOException {
        dispatch("GUILD_CREATE", guild("210000000000000001", "Fremder Server", List.of(), List.of()));
    }

    private JsonNode guild(String id, String name, Collection<ObjectNode> roles, Collection<ObjectNode> channels)
            throws IOException {
        ObjectNode guild = (ObjectNode) mapper.readTree("""
                {"owner_id": "%s", "region": "", "afk_timeout": 300, "verification_level": 1,
                 "default_message_notifications": 0, "explicit_content_filter": 0, "mfa_level": 0, "features": [],
                 "emojis": [], "stickers": [], "threads": [], "presences": [], "voice_states": [], "scheduled_events": [],
                 "guild_scheduled_events": [], "stage_instances": [], "soundboard_sounds": [], "premium_tier": 0, "nsfw_level": 0,
                 "system_channel_flags": 0, "preferred_locale": "de", "member_count": 2, "large": false, "unavailable": false,
                 "premium_progress_bar_enabled": false, "joined_at": "2026-12-01T12:00:00+00:00"}""".formatted(OWNER));
        guild.put("id", id).put("name", name);
        if (community) {
            guild.withArray("features").add("COMMUNITY");
        }
        List<JsonNode> all = new ArrayList<>(roles);
        all.add(mapper.readTree("{\"id\": \"" + id + "\", \"name\": \"@everyone\", \"permissions\": \"1024\", \"position\": 0, "
                + "\"color\": 0, \"colors\": {\"primary_color\": 0}, \"hoist\": false, \"managed\": false, \"mentionable\": false}"));
        all.add(mapper.readTree("{\"id\": \"250000000000000001\", \"name\": \"Funkbot\", \"permissions\": \"" + botPermissions
                + "\", \"position\": 200, \"color\": 0, \"colors\": {\"primary_color\": 0}, \"hoist\": false, \"managed\": true, \"mentionable\": false}"));
        guild.set("roles", mapper.valueToTree(all));
        guild.set("channels", mapper.valueToTree(channels));
        guild.set("threads", id.equals(GUILD) ? mapper.valueToTree(threads.values().stream().filter(t -> !t.at("/thread_metadata/archived").asBoolean()).toList())
                : mapper.createArrayNode());
        guild.set("members", mapper.readTree("[{\"user\": " + user(BOT, "Funkbot", true) + ", \"roles\": [\"250000000000000001\""
                + (extraBotRole == null ? "" : ", \"" + extraBotRole + "\"") + "], "
                + "\"joined_at\": \"2026-12-01T12:00:00+00:00\", \"deaf\": false, \"mute\": false, \"flags\": 0}]"));
        return guild;
    }

    private void dispatch(String type, JsonNode data) throws IOException {
        ObjectNode message = mapper.createObjectNode().put("op", 0).put("t", type).put("s", sequence.incrementAndGet());
        message.set("d", data);
        send(client, message.toString());
    }

    private static void send(Socket socket, String text) throws IOException {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        ByteBuffer frame = ByteBuffer.allocate(data.length + 10).put((byte) 0x81);
        if (data.length < 126) {
            frame.put((byte) data.length);
        } else if (data.length < 65536) {
            frame.put((byte) 126).putShort((short) data.length);
        } else {
            frame.put((byte) 127).putLong(data.length);
        }
        frame.put(data);
        synchronized (socket) {
            socket.getOutputStream().write(frame.array(), 0, frame.position());
        }
    }

    /** Name ohne Emojis und Zierzeichen am Rand. */
    static String plain(JsonNode named) {
        return named.get("name").asText().replaceFirst("^[^\\p{L}\\p{N}]+", "").replaceFirst(" ━+$", "");
    }

    ObjectNode channel(String name) {
        return channels.values().stream().filter(c -> plain(c).equals(name)).findFirst().orElse(null);
    }

    ObjectNode role(String name) {
        return roles.values().stream().filter(r -> plain(r).equals(name)).findFirst().orElse(null);
    }

    @Override
    public void close() throws IOException {
        rest.stop(0);
        gateway.close();
        if (client != null) {
            client.close();
        }
    }
}
