package de.leitstellelive.graphics;

import de.leitstellelive.content.Images;
import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.GameSettings;
import de.leitstellelive.core.Json;
import de.leitstellelive.core.Sql;
import de.leitstellelive.graphics.PackContent.Known;
import java.sql.Types;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Von Spielern hochgeladene Bilder. */
@Component
public class ImageStore {

    /** Höchstmaße nach dem Verkleinern. */
    public enum Kind {
        VEHICLE(640, 640), ICON(128, 128), BANNER(1200, 480);

        private final int width;
        private final int height;

        Kind(int width, int height) {
            this.width = width;
            this.height = height;
        }
    }

    /**
     * @param used     steckt in einem Pack oder in der Gestaltung einer Wache
     * @param share    Stand der Freigabe für alle: {@code PENDING}, {@code APPROVED}, {@code REJECTED} oder {@code null}
     * @param original selbst hochgeladen und nicht aus der Bildersuche, nur solche lassen sich freigeben
     */
    public record Image(UUID id, Kind kind, String name, int width, int height, int bytes, boolean used, Instant createdAt,
                        String share, boolean original) {
    }

    public record File(String mediaType, byte[] data) {
    }

    static final int MAX_UPLOAD_MB = 4;
    /** Ein Strich von einem Pixel ergäbe auf der Karte ein riesiges Bild. */
    private static final int MAX_ASPECT = 10;

    /** Ob ein Bild noch irgendwo steckt. Der Text der Nummer kommt in keinem anderen Feld vor. */
    static final String USED = """
            (EXISTS (SELECT 1 FROM graphic_packs p WHERE p.user_id = i.user_id AND strpos(p.content_json::text, i.id::text) > 0)
                OR EXISTS (SELECT 1 FROM building_graphics b JOIN buildings s ON s.id = b.building_id
                    WHERE s.user_id = i.user_id AND (b.icon_id = i.id OR b.banner_id = i.id)))""";

    private final JdbcClient db;
    private final GameSettings settings;
    private final Json json;

    ImageStore(JdbcClient db, GameSettings settings, Json json) {
        this.db = db;
        this.settings = settings;
        this.json = json;
    }

    public Optional<File> file(UUID id) {
        return db.sql("SELECT media_type, data FROM graphic_images WHERE id = :id").param("id", id)
                .query((rs, i) -> new File(rs.getString(1), rs.getBytes(2))).optional();
    }

    /** Mitarbeiter sehen nur, was schon im Pack steckt oder dafür hochgeladen wurde, nicht alle Bilder des Besitzers. */
    private static final String IN_PACK = "i.user_id = (SELECT user_id FROM graphic_packs WHERE id = :key) AND (i.pack_id = :key OR EXISTS (SELECT 1 "
            + "FROM graphic_packs p WHERE p.id = :key AND strpos(p.content_json::text, i.id::text) > 0))";

    List<Image> ofUser(long userId) {
        return list("i.user_id = :key", userId);
    }

    List<Image> ofPack(long packId) {
        return list(IN_PACK, packId);
    }

    private List<Image> list(String condition, long key) {
        return db.sql("SELECT i.id, i.kind, i.name, i.width, i.height, i.bytes, i.created_at, i.share_state, i.origin_id IS NULL AND i.uploader_id = i.user_id AS original, " + USED
                        + " AS used FROM graphic_images i WHERE " + condition + " ORDER BY i.created_at DESC, i.id")
                .param("key", key).query((rs, i) -> new Image(rs.getObject("id", UUID.class), Kind.valueOf(rs.getString("kind")),
                        rs.getString("name"), rs.getInt("width"), rs.getInt("height"), rs.getInt("bytes"), rs.getBoolean("used"),
                        Sql.instant(rs, "created_at"), rs.getString("share_state"), rs.getBoolean("original"))).list();
    }

    Map<UUID, Known> known(long userId) {
        return known("i.user_id = :key", userId);
    }

    /** Was ein Mitarbeiter in dieses Pack aufnehmen darf. */
    Map<UUID, Known> knownOf(long packId) {
        return known(IN_PACK, packId);
    }

    private Map<UUID, Known> known(String condition, long key) {
        Map<UUID, Known> result = new HashMap<>();
        db.sql("SELECT i.id, i.kind, i.width, i.height FROM graphic_images i WHERE " + condition).param("key", key)
                .query(rs -> {
                    result.put(rs.getObject(1, UUID.class), new Known(rs.getString(2), (double) rs.getInt(4) / rs.getInt(3)));
                });
        return result;
    }

    /** Rechnen gehört vor die Transaktion, es dauert länger als alles andere. */
    static Images.Encoded encode(Kind kind, byte[] upload) {
        Images.Encoded image = Images.encode(upload, MAX_UPLOAD_MB, kind.width, kind.height);
        if (Math.max(image.width(), image.height()) > MAX_ASPECT * Math.min(image.width(), image.height())) {
            throw ApiException.badRequest("Das Bild ist zu schmal. Eine Seite darf höchstens " + MAX_ASPECT + "-mal so lang sein wie die andere.");
        }
        return image;
    }

    /** @param packId Pack, für das ein Mitarbeiter hochgeladen hat, sonst {@code null} */
    @Transactional(propagation = Propagation.MANDATORY)
    public UUID add(long userId, Long packId, long uploader, Kind kind, String name, Images.Encoded image) {
        long[] used = db.sql("SELECT count(*), coalesce(sum(bytes), 0) FROM graphic_images WHERE user_id = :user").param("user", userId)
                .query((rs, i) -> new long[] {rs.getLong(1), rs.getLong(2)}).single();
        if (used[0] >= settings.getLong("graphics.maxImages")) {
            throw ApiException.conflict(packId == null ? "Du hast schon " + used[0] + " Bilder. Lösche zuerst eines, das du nicht mehr brauchst."
                    : "Der Besitzer des Packs hat schon " + used[0] + " Bilder und muss zuerst welche löschen.");
        }
        if (used[1] + image.data().length > settings.getLong("graphics.maxMegabytes") * 1_000_000) {
            throw ApiException.conflict(packId == null ? "Dein Speicherplatz für Bilder ist voll. Lösche zuerst Bilder, die du nicht mehr brauchst."
                    : "Der Speicherplatz des Besitzers ist voll. Er muss zuerst Bilder löschen, die er nicht mehr braucht.");
        }
        return db.sql("INSERT INTO graphic_images (user_id, pack_id, uploader_id, kind, name, media_type, width, height, bytes, data) "
                        + "VALUES (:user, :pack, :uploader, :kind, :name, :type, :width, :height, :bytes, :data) RETURNING id")
                .param("user", userId).param("pack", packId, Types.BIGINT).param("uploader", uploader).param("kind", kind.name()).param("name", name).param("type", image.mediaType())
                .param("width", image.width()).param("height", image.height()).param("bytes", image.data().length)
                .param("data", image.data()).query(UUID.class).single();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void deleteUnused(long userId, UUID id) {
        boolean used = db.sql("SELECT " + USED + " FROM graphic_images i WHERE i.id = :id AND i.user_id = :user").param("id", id)
                .param("user", userId).query(Boolean.class).optional()
                .orElseThrow(() -> ApiException.notFound("Dieses Bild gibt es nicht mehr."));
        if (used) {
            throw ApiException.conflict("Dieses Bild wird noch verwendet, in einem Pack, in der Galerie oder bei einer Wache.");
        }
        db.sql("DELETE FROM graphic_images WHERE id = :id").param("id", id).update();
    }

    /** Löscht ein Bild auch dort, wo es verwendet wird. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void purge(long userId, UUID id) {
        record Row(long id, String content) {
        }
        db.sql("SELECT id, content_json::text FROM graphic_packs WHERE user_id = :user AND strpos(content_json::text, :image) > 0 "
                        + "ORDER BY id FOR UPDATE").param("user", userId).param("image", id.toString())
                .query((rs, i) -> new Row(rs.getLong(1), rs.getString(2))).list()
                .forEach(row -> db.sql("UPDATE graphic_packs SET content_json = :content::jsonb WHERE id = :id").param("id", row.id)
                        .param("content", json.write(json.read(row.content, PackContent.class).without(id))).update());
        db.sql("DELETE FROM graphic_images WHERE id = :id").param("id", id).update();
    }
}
