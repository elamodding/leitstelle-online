package de.leitstellelive.it;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** Kleiner Mailserver, der alle Nachrichten aufhebt. */
final class FakeMail implements AutoCloseable {

    final List<String> received = new CopyOnWriteArrayList<>();
    /** Diese Empfänger lehnt er ab. */
    final Set<String> unknown = ConcurrentHashMap.newKeySet();
    private final ServerSocket server = new ServerSocket(0);

    FakeMail() throws IOException {
        Thread thread = new Thread(() -> {
            while (!server.isClosed()) {
                try (Socket socket = server.accept()) {
                    talk(socket);
                } catch (IOException e) {
                    // Der Test ist zu Ende.
                }
            }
        });
        thread.setDaemon(true);
        thread.start();
    }

    int port() {
        return server.getLocalPort();
    }

    @Override
    public void close() throws IOException {
        server.close();
    }

    private void talk(Socket socket) throws IOException {
        var in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        var out = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8);
        out.print("220 test\r\n");
        out.flush();
        for (String line = in.readLine(); line != null; line = in.readLine()) {
            String command = line;
            if (command.equals("DATA")) {
                out.print("354 los\r\n");
                out.flush();
                StringBuilder text = new StringBuilder();
                for (line = in.readLine(); !line.equals("."); line = in.readLine()) {
                    text.append(line).append('\n');
                }
                // Lange Zeilen kommen umbrochen an.
                received.add(text.toString().replace("=\n", ""));
            }
            boolean refused = command.startsWith("RCPT") && unknown.stream().anyMatch(command::contains);
            out.print(refused ? "550 unbekannt\r\n" : command.equals("QUIT") ? "221 ok\r\n" : "250 ok\r\n");
            out.flush();
        }
    }
}
