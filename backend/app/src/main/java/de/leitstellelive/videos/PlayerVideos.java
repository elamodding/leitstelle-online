package de.leitstellelive.videos;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Sql;
import de.leitstellelive.system.WindowVideo;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.core.io.AbstractResource;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Eigene Videos und YouTube-Links für das Fenster über der Karte. Jeder Spieler sieht nur seine. */
@Service
public class PlayerVideos {

    /** @param youtubeId fehlt bei hochgeladenen Dateien */
    public record Video(UUID id, String name, String youtubeId, boolean portrait, int bytes, Instant createdAt) {
    }

    /** @param partBytes so groß ist jeder Teil beim Hochladen, nur der letzte darf kleiner sein */
    public record Overview(List<Video> videos, int partBytes) {
    }

    public record Usage(long userId, String name, int files, int links, long bytes) {
    }

    /** @param players wer am meisten belegt, zuerst */
    public record UsageOverview(long bytes, long maxBytes, List<Usage> players) {
    }

    /** Datei zum Abspielen mit ihrem geprüften Typ. */
    public record File(String mediaType, Resource content) {
    }

    private static final int PART = WindowVideo.MAX_PART;
    private static final int MEGABYTE = 1_000_000;
    private static final int LISTED = 200;
    /** Reiht das Anlegen aneinander, damit niemand den gemeinsamen Speicher überzieht. */
    private static final long LOCK = 7804;

    private final JdbcClient db;
    private final GameSettings settings;

    PlayerVideos(JdbcClient db, GameSettings settings) {
        this.db = db;
        this.settings = settings;
    }

    public Overview of(long userId) {
        return new Overview(db.sql("SELECT id, name, youtube_id, portrait, bytes, created_at FROM player_videos WHERE user_id = :user AND ready ORDER BY created_at DESC, id").param("user", userId)
                .query((rs, i) -> new Video(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("youtube_id"), rs.getBoolean("portrait"), rs.getInt("bytes"),
                        Sql.instant(rs, "created_at"))).list(), PART);
    }

    /** Beginnt ein Hochladen. Ein abgebrochenes davor verfällt. */
    @Transactional
    public UUID begin(long userId, String name, int bytes) {
        requireFeature("feature.playerVideos", "Eigene Videos sind gerade abgeschaltet.");
        long max = settings.getLong("videos.maxMegabytes");
        if (bytes < 1 || bytes > max * MEGABYTE) {
            throw ApiException.badRequest("Ein Video darf höchstens " + max + " MB groß sein.");
        }
        lock();
        db.sql("DELETE FROM player_videos WHERE NOT ready AND (user_id = :user OR created_at < now() - interval '1 day')").param("user", userId).update();
        if (db.sql("SELECT count(*) FROM player_videos WHERE user_id = :user AND youtube_id IS NULL").param("user", userId).query(Long.class).single() >= settings.getLong("videos.maxFiles")) {
            throw ApiException.conflict("Du hast schon " + settings.getLong("videos.maxFiles") + " Videos hochgeladen. Lösche zuerst eines davon.");
        }
        if (stored() + bytes > settings.getLong("videos.totalMegabytes") * MEGABYTE) {
            throw ApiException.conflict("Der Speicher für Videos ist auf diesem Server gerade voll. Nimm so lange einen YouTube-Link.");
        }
        return db.sql("INSERT INTO player_videos (user_id, name, bytes) VALUES (:user, :name, :bytes) RETURNING id").param("user", userId).param("name", name).param("bytes", bytes)
                .query(UUID.class).single();
    }

    /** @param offset wie viel schon angekommen sein muss, so landet nach einem Abbruch nichts doppelt */
    @Transactional
    public void append(long userId, UUID id, int offset, byte[] part) {
        int size = pending(userId, id);
        if (offset < 0 || offset != arrived(id) || part.length == 0 || part.length != Math.min(PART, size - offset)) {
            throw ApiException.conflict("Das Hochladen wurde unterbrochen. Fang noch einmal an.");
        }
        db.sql("INSERT INTO player_video_parts (video_id, start, data) VALUES (:id, :start, :part)").param("id", id).param("start", offset).param("part", part).update();
    }

    @Transactional
    public Overview finish(long userId, UUID id) {
        if (arrived(id) != pending(userId, id)) {
            throw ApiException.conflict("Das Video ist nicht vollständig angekommen. Fang noch einmal an.");
        }
        byte[] head = db.sql("SELECT substring(data FROM 1 FOR 12) FROM player_video_parts WHERE video_id = :id AND start = 0").param("id", id).query(byte[].class).single();
        db.sql("UPDATE player_videos SET ready = true, media_type = :type WHERE id = :id").param("type", WindowVideo.mediaType(head)).param("id", id).update();
        return of(userId);
    }

    @Transactional
    public Overview addLink(long userId, String name, String youtubeId, boolean portrait) {
        requireFeature("feature.youtubeVideos", "YouTube-Videos sind gerade abgeschaltet.");
        lock();
        if (db.sql("SELECT count(*) FROM player_videos WHERE user_id = :user AND youtube_id <> :youtube").param("user", userId).param("youtube", youtubeId).query(Long.class).single() >= settings.getLong("videos.maxLinks")) {
            throw ApiException.conflict("Du hast schon " + settings.getLong("videos.maxLinks") + " YouTube-Videos gespeichert. Entferne zuerst eines davon.");
        }
        db.sql("""
                INSERT INTO player_videos (user_id, name, youtube_id, portrait, ready) VALUES (:user, :name, :youtube, :portrait, true)
                ON CONFLICT (user_id, youtube_id) DO UPDATE SET name = excluded.name, portrait = excluded.portrait, created_at = now()""")
                .param("user", userId).param("name", name).param("youtube", youtubeId).param("portrait", portrait).update();
        return of(userId);
    }

    @Transactional
    public Overview delete(long userId, UUID id) {
        if (db.sql("DELETE FROM player_videos WHERE id = :id AND user_id = :user").param("id", id).param("user", userId).update() == 0) {
            throw gone();
        }
        return of(userId);
    }

    public File file(long userId, UUID id) {
        requireFeature("feature.playerVideos", "Eigene Videos sind gerade abgeschaltet.");
        return db.sql("SELECT media_type, bytes FROM player_videos WHERE id = :id AND user_id = :user AND ready AND youtube_id IS NULL").param("id", id).param("user", userId)
                .query((rs, i) -> new File(rs.getString(1), new Stored(id, rs.getInt(2)))).optional().orElseThrow(PlayerVideos::gone);
    }

    public UsageOverview usage() {
        return new UsageOverview(stored(), settings.getLong("videos.totalMegabytes") * MEGABYTE, db.sql("""
                SELECT u.id, u.name, count(*) FILTER (WHERE v.youtube_id IS NULL), count(v.youtube_id), sum(v.bytes) FROM player_videos v JOIN users u ON u.id = v.user_id
                WHERE v.ready GROUP BY u.id, u.name ORDER BY sum(v.bytes) DESC, count(*) DESC, u.id LIMIT :limit""").param("limit", LISTED)
                .query((rs, i) -> new Usage(rs.getLong(1), rs.getString(2), rs.getInt(3), rs.getInt(4), rs.getLong(5))).list());
    }

    /** @return wie viele Einträge weg sind */
    @Transactional
    public int deleteAll(long userId) {
        return db.sql("DELETE FROM player_videos WHERE user_id = :user").param("user", userId).update();
    }

    private void lock() {
        db.sql("SELECT pg_advisory_xact_lock(:lock)").param("lock", LOCK).query((rs, i) -> 0).single();
    }

    private long stored() {
        return db.sql("SELECT coalesce(sum(bytes), 0) FROM player_videos").query(Long.class).single();
    }

    /** Kommt gerade schon ein Teil an, wartet kein zweiter darauf, sonst hielte er so lange eine Verbindung zur Datenbank. */
    private int pending(long userId, UUID id) {
        return db.sql("SELECT bytes FROM player_videos WHERE id = :id AND user_id = :user AND NOT ready FOR UPDATE SKIP LOCKED").param("id", id).param("user", userId)
                .query(Integer.class).optional().orElseThrow(PlayerVideos::gone);
    }

    private long arrived(UUID id) {
        return db.sql("SELECT coalesce(sum(octet_length(data)), 0) FROM player_video_parts WHERE video_id = :id").param("id", id).query(Long.class).single();
    }

    private void requireFeature(String key, String message) {
        if (!settings.getBoolean(key)) {
            throw ApiException.forbidden(message);
        }
    }

    private static ApiException gone() {
        return ApiException.notFound("Dieses Video gibt es nicht mehr.");
    }

    /** Liest nur die Teile, die der Browser gerade braucht, immer einen auf einmal. */
    private final class Stored extends AbstractResource {

        private final UUID id;
        private final int bytes;

        Stored(UUID id, int bytes) {
            this.id = id;
            this.bytes = bytes;
        }

        @Override
        public String getDescription() {
            return "Video " + id;
        }

        @Override
        public boolean exists() {
            return true;
        }

        @Override
        public long contentLength() {
            return bytes;
        }

        @Override
        public InputStream getInputStream() {
            return new InputStream() {

                private long position;
                private byte[] part;
                private long partStart = -1;

                @Override
                public int read() throws IOException {
                    byte[] one = new byte[1];
                    return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
                }

                @Override
                public int read(byte[] target, int offset, int length) throws IOException {
                    if (length == 0) {
                        return 0;
                    }
                    if (position >= bytes) {
                        return -1;
                    }
                    long start = position - position % PART;
                    if (start != partStart) {
                        part = db.sql("SELECT data FROM player_video_parts WHERE video_id = :id AND start = :start").param("id", id).param("start", start).query(byte[].class).optional()
                                .orElseThrow(() -> new IOException("Das Video wurde gerade gelöscht."));
                        partStart = start;
                    }
                    int at = (int) (position - start);
                    int count = Math.min(length, part.length - at);
                    System.arraycopy(part, at, target, offset, count);
                    position += count;
                    return count;
                }

                @Override
                public long skip(long count) {
                    long skipped = Math.max(0, Math.min(count, bytes - position));
                    position += skipped;
                    return skipped;
                }
            };
        }
    }
}
