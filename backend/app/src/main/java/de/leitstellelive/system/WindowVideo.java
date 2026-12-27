package de.leitstellelive.system;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameEvents.WorldChanged;
import de.leitstellelive.core.Sql;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Das Video für das Fenster über der Karte. Das Team lädt es hoch, Spieler blenden es ein. */
@Service
public class WindowVideo {

    public record Video(UUID id, String name, String mediaType, int bytes, Instant createdAt) {
    }

    public static final int MAX_BYTES = 40_000_000;
    /** Der Webserver davor lässt höchstens 5 MB je Anfrage durch. */
    public static final int MAX_PART = 4_000_000;

    private final JdbcClient db;
    private final ApplicationEventPublisher events;

    WindowVideo(JdbcClient db, ApplicationEventPublisher events) {
        this.db = db;
        this.events = events;
    }

    public Optional<Video> current() {
        return db.sql("SELECT id, name, media_type, bytes, created_at FROM window_videos WHERE ready ORDER BY created_at DESC LIMIT 1").query((rs, i) ->
                new Video(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("media_type"), rs.getInt("bytes"), Sql.instant(rs, "created_at"))).optional();
    }

    /** Beginnt ein neues Video. Das bisherige läuft weiter, bis das neue vollständig ist. */
    @Transactional
    public UUID begin(String name, int bytes) {
        if (bytes < 1 || bytes > MAX_BYTES) {
            throw ApiException.badRequest("Das Video darf höchstens " + MAX_BYTES / 1_000_000 + " MB groß sein.");
        }
        db.sql("DELETE FROM window_videos WHERE NOT ready").update();
        return db.sql("INSERT INTO window_videos (name, media_type, bytes) VALUES (:name, '', :bytes) RETURNING id").param("name", name).param("bytes", bytes)
                .query(UUID.class).single();
    }

    /** @param offset wie viel schon angekommen sein muss, so landet nach einem Abbruch nichts doppelt */
    @Transactional
    public void append(UUID id, int offset, byte[] part) {
        if (part.length == 0 || part.length > MAX_PART) {
            throw ApiException.badRequest("Ein Teil darf höchstens " + MAX_PART / 1_000_000 + " MB groß sein.");
        }
        int size = db.sql("SELECT bytes FROM window_videos WHERE id = :id AND NOT ready FOR UPDATE").param("id", id).query(Integer.class).optional().orElse(0);
        if (offset != arrived(id) || (long) offset + part.length > size) {
            throw ApiException.conflict("Das Hochladen wurde unterbrochen. Fang noch einmal an.");
        }
        db.sql("INSERT INTO window_video_parts (video_id, start, data) VALUES (:id, :start, :part)").param("id", id).param("start", offset).param("part", part).update();
    }

    private long arrived(UUID id) {
        return db.sql("SELECT coalesce(sum(octet_length(data)), 0) FROM window_video_parts WHERE video_id = :id").param("id", id).query(Long.class).single();
    }

    /** Prüft das Video und zeigt es statt des bisherigen. */
    @Transactional
    public Video finish(UUID id) {
        int size = db.sql("SELECT bytes FROM window_videos WHERE id = :id AND NOT ready FOR UPDATE").param("id", id).query(Integer.class).optional().orElse(-1);
        if (arrived(id) != size) {
            throw ApiException.conflict("Das Video ist nicht vollständig angekommen. Fang noch einmal an.");
        }
        byte[] head = db.sql("SELECT substring(data FROM 1 FOR 12) FROM window_video_parts WHERE video_id = :id AND start = 0").param("id", id).query(byte[].class).single();
        db.sql("DELETE FROM window_videos WHERE id <> :id").param("id", id).update();
        db.sql("UPDATE window_videos SET ready = true, media_type = :type WHERE id = :id").param("type", mediaType(head)).param("id", id).update();
        events.publishEvent(new WorldChanged());
        return current().orElseThrow();
    }

    /** @return Name des entfernten Videos */
    @Transactional
    public String delete() {
        String name = current().orElseThrow(() -> ApiException.notFound("Es gibt gerade kein Video.")).name();
        db.sql("DELETE FROM window_videos").update();
        events.publishEvent(new WorldChanged());
        return name;
    }

    /** Der Dateiname sagt nichts, es zählen die ersten Bytes. */
    private static String mediaType(byte[] head) {
        if (head.length == 12 && head[4] == 'f' && head[5] == 't' && head[6] == 'y' && head[7] == 'p') {
            return "video/mp4";
        }
        if (head.length > 3 && (head[0] & 0xff) == 0x1a && head[1] == 0x45 && (head[2] & 0xff) == 0xdf && (head[3] & 0xff) == 0xa3) {
            return "video/webm";
        }
        throw ApiException.badRequest("Das ist kein Video im Format MP4 oder WebM.");
    }

    /**
     * Das Video als Datei. Browser holen Videos in Abschnitten, aus der Datei geht das, ohne jedes Mal alles aus der Datenbank zu lesen.
     */
    public synchronized Path file(Video video) {
        Path target = Path.of(System.getProperty("java.io.tmpdir"), "leitstelle-video-" + video.id);
        try {
            if (Files.exists(target) && Files.size(target) == video.bytes) {
                return target;
            }
            Path draft = Files.createTempFile("leitstelle-video-", ".teil");
            try {
                try (OutputStream out = Files.newOutputStream(draft)) {
                    List<Integer> parts = db.sql("SELECT start FROM window_video_parts WHERE video_id = :id ORDER BY start").param("id", video.id).query(Integer.class).list();
                    for (int start : parts) {
                        out.write(db.sql("SELECT data FROM window_video_parts WHERE video_id = :id AND start = :start").param("id", video.id).param("start", start)
                                .query(byte[].class).optional().orElseThrow(() -> ApiException.notFound("Dieses Video gibt es nicht mehr.")));
                    }
                }
                if (Files.size(draft) != video.bytes) {
                    throw ApiException.notFound("Dieses Video gibt es nicht mehr.");
                }
                clear(target.getParent());
                return Files.move(draft, target, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(draft);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Räumt die Dateien früherer Videos weg. Wer gerade eine davon liest, liest sie noch zu Ende. */
    private static void clear(Path folder) throws IOException {
        try (DirectoryStream<Path> old = Files.newDirectoryStream(folder, "leitstelle-video-*")) {
            for (Path file : old) {
                if (!file.toString().endsWith(".teil")) {
                    Files.deleteIfExists(file);
                }
            }
        }
    }
}
