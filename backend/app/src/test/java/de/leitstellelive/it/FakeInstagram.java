package de.leitstellelive.it;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Nachgestellte Schnittstelle von Instagram. */
final class FakeInstagram implements AutoCloseable {

    final List<String> posts = new CopyOnWriteArrayList<>();
    volatile String token;
    volatile String userId = "17841400000000001";
    volatile int renewals;
    /** Freigegebene Accounts eines Schlüssels für Facebook, {@code null}: er gibt keine Auskunft über sich. */
    volatile String targets = "";
    private final HttpServer server;
    private final String url;

    FakeInstagram(int port, String token) throws IOException {
        this.token = token;
        url = "http://127.0.0.1:" + port;
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
        server.createContext("/", exchange -> {
            String asked = exchange.getRequestURI().getPath();
            boolean facebook = asked.startsWith("/facebook/");
            String path = facebook ? asked.substring("/facebook".length()) : asked;
            boolean image = path.endsWith(".jpg");
            boolean known = image || facebook == this.token.startsWith("EA") && exchange.getRequestURI().getQuery().endsWith("access_token=" + this.token)
                    && !(targets == null && path.endsWith("/debug_token"));
            String body = !known ? "{\"error\": {\"message\": \"Invalid OAuth access token\", \"type\": \"OAuthException\", \"code\": 190}}" : image ? "bild"
                    : path.endsWith("/debug_token") ? "{\"data\": {\"is_valid\": true, \"expires_at\": 0, \"granular_scopes\": [{\"scope\": \"instagram_basic\", \"target_ids\": ["
                            + targets + "]}]}}"
                    : path.endsWith("/me/accounts") ? "{\"data\": [{\"id\": \"5\", \"instagram_business_account\": {\"id\": \"" + userId + "\"}}, {\"id\": \"6\"}]}"
                    : path.endsWith("/" + userId) ? "{\"id\": \"" + userId + "\", \"username\": \"leitstelle.live\"}"
                    : path.endsWith("/me") ? "{\"data\": [{\"user_id\": \"" + userId + "\", \"username\": \"leitstelle.live\"}]}"
                    : path.equals("/refresh_access_token") ? renewed() : path.equals("/v25.0/" + userId + "/media") ? "{\"data\": [" + String.join(",", posts) + "], \"paging\": {}}" : "{}";
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", image ? "image/jpeg" : "application/json");
            exchange.sendResponseHeaders(known ? 200 : 400, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
    }

    private String renewed() {
        renewals++;
        token = token + "neu";
        return "{\"access_token\": \"" + token + "\", \"token_type\": \"bearer\", \"expires_in\": 5184000}";
    }

    String post(String id, String type, String text, Instant at) {
        String picture = type.equals("VIDEO") ? "\"media_url\": \"" + url + "/film.mp4\", \"thumbnail_url\": \"" : "\"media_url\": \"";
        return "{\"id\": \"" + id + "\", " + (text == null ? "" : "\"caption\": \"" + text + "\", ") + "\"media_type\": \"" + type + "\", " + picture + url + "/" + id
                + ".jpg\", \"permalink\": \"https://www.instagram.com/p/C" + id + "/\", \"timestamp\": \""
                + DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm:ssxx").format(at.atOffset(ZoneOffset.UTC)) + "\"}";
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
