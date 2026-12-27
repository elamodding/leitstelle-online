package de.leitstellelive.sounds;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Von Spielern hochgeladene Töne. */
@Component
public class SoundFiles {

    /** @param used steckt in einem Pack */
    public record SoundFile(UUID id, String name, double seconds, int bytes, boolean used, Instant createdAt) {
    }

    static final String USED = "EXISTS (SELECT 1 FROM sound_packs p WHERE p.user_id = f.user_id AND strpos(p.content_json::text, f.id::text) > 0)";
    /** Mitarbeiter sehen nur, was schon im Pack steckt oder dafür hochgeladen wurde. */
    private static final String IN_PACK = "f.user_id = (SELECT user_id FROM sound_packs WHERE id = :key) AND (f.pack_id = :key OR EXISTS (SELECT 1 "
            + "FROM sound_packs p WHERE p.id = :key AND strpos(p.content_json::text, f.id::text) > 0))";

    private final JdbcClient db;
    private final GameSettings settings;
    private final Json json;

    SoundFiles(JdbcClient db, GameSettings settings, Json json) {
        this.db = db;
        this.settings = settings;
        this.json = json;
    }

    Optional<byte[]> data(UUID id) {
        return db.sql("SELECT data FROM sound_files WHERE id = :id").param("id", id).query((rs, i) -> rs.getBytes(1)).optional();
    }

    List<SoundFile> ofUser(long userId) {
        return list("f.user_id = :key", userId);
    }

    List<SoundFile> ofPack(long packId) {
        return list(IN_PACK, packId);
    }

    private List<SoundFile> list(String condition, long key) {
        return db.sql("SELECT f.id, f.name, f.seconds, f.bytes, f.created_at, " + USED + " AS used FROM sound_files f WHERE " + condition
                        + " ORDER BY f.created_at DESC, f.id").param("key", key)
                .query((rs, i) -> new SoundFile(rs.getObject("id", UUID.class), rs.getString("name"), rs.getDouble("seconds"), rs.getInt("bytes"),
                        rs.getBoolean("used"), Sql.instant(rs, "created_at"))).list();
    }

    Set<UUID> known(long userId) {
        return known("f.user_id = :key", userId);
    }

    /** Was ein Mitarbeiter in dieses Pack aufnehmen darf. */
    Set<UUID> knownOf(long packId) {
        return known(IN_PACK, packId);
    }

    private Set<UUID> known(String condition, long key) {
        return Set.copyOf(db.sql("SELECT f.id FROM sound_files f WHERE " + condition).param("key", key).query(UUID.class).list());
    }

    /** @param packId Pack, für das ein Mitarbeiter hochgeladen hat, sonst {@code null} */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID add(long userId, Long packId, long uploader, String name, Wave wave) {
        long[] used = db.sql("SELECT count(*), coalesce(sum(bytes), 0) FROM sound_files WHERE user_id = :user").param("user", userId)
                .query((rs, i) -> new long[] {rs.getLong(1), rs.getLong(2)}).single();
        if (used[0] >= settings.getLong("sounds.maxFiles")) {
            throw ApiException.conflict(packId == null ? "Du hast schon " + used[0] + " Töne. Lösche zuerst einen, den du nicht mehr brauchst."
                    : "Der Besitzer des Packs hat schon " + used[0] + " Töne und muss zuerst welche löschen.");
        }
        if (used[1] + wave.data().length > settings.getLong("sounds.maxMegabytes") * 1_000_000) {
            throw ApiException.conflict(packId == null ? "Dein Speicherplatz für Töne ist voll. Lösche zuerst Töne, die du nicht mehr brauchst."
                    : "Der Speicherplatz des Besitzers ist voll. Er muss zuerst Töne löschen, die er nicht mehr braucht.");
        }
        return db.sql("INSERT INTO sound_files (user_id, pack_id, uploader_id, name, seconds, bytes, data) "
                        + "VALUES (:user, :pack, :uploader, :name, :seconds, :bytes, :data) RETURNING id")
                .param("user", userId).param("pack", packId, Types.BIGINT).param("uploader", uploader).param("name", name)
                .param("seconds", wave.seconds()).param("bytes", wave.data().length).param("data", wave.data()).query(UUID.class).single();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteUnused(long userId, UUID id) {
        boolean used = db.sql("SELECT " + USED + " FROM sound_files f WHERE f.id = :id AND f.user_id = :user").param("id", id).param("user", userId)
                .query(Boolean.class).optional().orElseThrow(SoundFiles::gone);
        if (used) {
            throw ApiException.conflict("Dieser Ton wird noch verwendet, in einem Pack oder in der Galerie.");
        }
        db.sql("DELETE FROM sound_files WHERE id = :id").param("id", id).update();
    }

    /** Löscht einen Ton auch aus allen Packs. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void purge(long userId, UUID id) {
        record Row(long id, String content) {
        }
        db.sql("SELECT id, content_json::text FROM sound_packs WHERE user_id = :user AND strpos(content_json::text, :file) > 0 ORDER BY id FOR UPDATE")
                .param("user", userId).param("file", id.toString()).query((rs, i) -> new Row(rs.getLong(1), rs.getString(2))).list()
                .forEach(row -> db.sql("UPDATE sound_packs SET content_json = :content::jsonb WHERE id = :id").param("id", row.id)
                        .param("content", json.write(json.read(row.content, SoundContent.class).without(id))).update());
        db.sql("DELETE FROM sound_files WHERE id = :id").param("id", id).update();
    }

    static ApiException gone() {
        return ApiException.notFound("Diesen Ton gibt es nicht mehr.");
    }
}
