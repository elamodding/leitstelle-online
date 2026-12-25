package de.leitstellelive.it;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Nachgestellte Profil-Einbettung von TikTok. */
final class FakeTikTok implements AutoCloseable {

    final List<String> videos = new CopyOnWriteArrayList<>();
    /** Ersetzt die Seite mit den Videos. */
    volatile String page;
    volatile int status = 200;
    private final HttpServer server;
    private final String url;

    FakeTikTok(int port) throws IOException {
        url = "http://127.0.0.1:" + port;
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            boolean image = path.endsWith(".jpg");
            String body = image ? "bild" : path.equals("/oembed")
                    ? "{\"title\": \"Titel aus dem Link\", \"thumbnail_url\": \"" + url + "/link.jpg\"}"
                    : page != null ? page : "<html><script>var a = 1;</script><script id=\"__STATE__\" type=\"application/json\">"
                    + "{\"source\": {\"data\": {\"/embed\": {\"videoList\": [" + String.join(",", videos) + "]}}}}</script></html>";
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", image ? "image/jpeg" : "text/html");
            exchange.sendResponseHeaders(path.startsWith("/embed/") ? status : 200, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
    }

    String video(String id, String text) {
        return "{\"id\": \"" + id + "\", \"desc\": \"" + text + "\", \"coverUrl\": \"" + url + "/" + id + ".jpg\"}";
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
