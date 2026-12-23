package de.leitstellelive.routing;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.LoggerFactory;

/**
 * Meldet dem Installer alle paar Sekunden, wie weit der Import ist: {@code @@ Prozent Text}. GraphHopper kennt keinen
 * Fortschritt, deshalb ergibt er sich aus dessen Protokoll und aus der Leseposition in der OSM-Datei. Die Anteile der
 * Abschnitte sind geschätzt.
 */
final class ImportProgress implements AutoCloseable {

    enum Phase {
        SHORES("Seen und Ufer werden gesucht", 0, 6, true),
        TERRAIN("Berge und Küste werden gesucht", 6, 13, true),
        PLACES("Orte und Adressen werden gelesen", 13, 25, true),
        ROADS("Straßen werden gelesen", 25, 32, true),
        NETWORK("Straßennetz wird aufgebaut", 32, 55, true),
        CHECK("Straßennetz wird sortiert und geprüft", 55, 62, false),
        SHORTCUTS("Schnelle Routensuche wird vorbereitet", 62, 96, false),
        SAVE("Straßennetz wird gespeichert", 96, 100, false);

        private final String text;
        private final int from;
        private final int to;
        private final boolean readsFile;

        Phase(String text, int from, int to, boolean readsFile) {
            this.text = text;
            this.from = from;
            this.to = to;
            this.readsFile = readsFile;
        }
    }

    private static final long INTERVAL_MS = 3000;
    private static final Pattern REMAINING = Pattern.compile("nodes:\\s*([\\d,.]+), shortcuts:");

    private final Path osmFile;
    /** Nur Ortsdaten: Dann sind die ersten drei Abschnitte schon alles. */
    private final boolean geodataOnly;
    private final Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
    private final AppenderBase<ILoggingEvent> listener = new AppenderBase<>() {
        @Override
        protected void append(ILoggingEvent event) {
            onLog(event.getFormattedMessage());
        }
    };
    private final Thread reporter = new Thread(this::report, "import-progress");
    private volatile Phase phase = Phase.SHORES;
    private volatile double done;
    private double nodesAtStart;

    ImportProgress(Path osmFile, boolean geodataOnly) {
        this.osmFile = osmFile;
        this.geodataOnly = geodataOnly;
    }

    ImportProgress start() {
        listener.setContext(root.getLoggerContext());
        listener.start();
        root.addAppender(listener);
        print();
        reporter.setDaemon(true);
        reporter.start();
        return this;
    }

    void enter(Phase next) {
        done = 0;
        phase = next;
        print();
    }

    /** Erkennt an den Meldungen von GraphHopper, welcher Abschnitt läuft. */
    void onLog(String message) {
        if (message.equals("pass1 - start")) {
            enter(Phase.ROADS);
        } else if (message.equals("pass2 - start")) {
            enter(Phase.NETWORK);
        } else if (message.startsWith("Finished reading OSM file:")) {
            if (phase != Phase.CHECK) {
                enter(Phase.CHECK);
            }
        } else if (message.startsWith("Creating CH preparations")) {
            enter(Phase.SHORTCUTS);
        } else if (message.startsWith("flushing graph")) {
            enter(Phase.SAVE);
        } else if (phase == Phase.SHORTCUTS) {
            Matcher remaining = REMAINING.matcher(message);
            if (remaining.find()) {
                double nodes = Double.parseDouble(remaining.group(1).replaceAll("[,.]", ""));
                nodesAtStart = Math.max(nodesAtStart, nodes);
                done = nodesAtStart == 0 ? 0 : 1 - nodes / nodesAtStart;
            }
        }
    }

    int percent() {
        Phase current = phase;
        double part = current.readsFile ? readShare() : done;
        double total = current.from + (current.to - current.from) * Math.min(1, Math.max(0, part));
        return (int) (geodataOnly ? Math.min(100, total * 100 / Phase.PLACES.to) : total);
    }

    /** Anteil der OSM-Datei, den dieser Prozess gerade gelesen hat. Ohne /proc bleibt es beim Anfang des Abschnitts. */
    private double readShare() {
        try (DirectoryStream<Path> open = Files.newDirectoryStream(Path.of("/proc/self/fd"))) {
            Path file = osmFile.toRealPath();
            for (Path fd : open) {
                if (Files.isSymbolicLink(fd) && file.equals(Files.readSymbolicLink(fd))) {
                    String info = Files.readString(Path.of("/proc/self/fdinfo").resolve(fd.getFileName()));
                    long position = Long.parseLong(info.lines().filter(l -> l.startsWith("pos:")).findFirst()
                            .orElse("pos:0").substring(4).trim());
                    return (double) position / Math.max(1, Files.size(file));
                }
            }
        } catch (IOException | RuntimeException e) {
            // Dateien können währenddessen geschlossen werden, die nächste Meldung stimmt wieder.
        }
        return 0;
    }

    private void print() {
        System.out.println("@@ " + percent() + " " + phase.text);
    }

    private void report() {
        try {
            while (true) {
                Thread.sleep(INTERVAL_MS);
                print();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() {
        reporter.interrupt();
        root.detachAppender(listener);
        listener.stop();
    }
}
