package de.leitstellelive.content;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Sql;
import java.awt.image.BufferedImage;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Hochgeladene Symbole für Gebäude und Fahrzeuge. Jedes Bild wird neu als PNG berechnet, siehe {@link Images}.
 */
@Service
public class IconService {

    /** @param ref Wert für das Feld „Icon“ eines Typs */
    public record Icon(long id, String ref, String name, int used, Instant createdAt) {
    }

    private static final int SIZE = 96;

    private final JdbcClient db;

    IconService(JdbcClient db) {
        this.db = db;
    }

    public List<Icon> all() {
        return db.sql("""
                        SELECT i.id, i.name, i.created_at,
                               (SELECT count(*) FROM building_types t WHERE t.icon = 'img:' || i.id)
                               + (SELECT count(*) FROM vehicle_types t WHERE t.icon = 'img:' || i.id) AS used
                        FROM icons i ORDER BY i.id DESC""")
                .query((rs, i) -> new Icon(rs.getLong("id"), "img:" + rs.getLong("id"), rs.getString("name"),
                        rs.getInt("used"), Sql.instant(rs, "created_at"))).list();
    }

    public Optional<byte[]> png(long id) {
        return db.sql("SELECT png FROM icons WHERE id = :id").param("id", id).query(byte[].class).optional();
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public long add(String name, byte[] upload) {
        return db.sql("INSERT INTO icons (name, png) VALUES (:name, :png) RETURNING id").param("name", name)
                .param("png", convert(upload)).query(Long.class).single();
    }

    /** @return Name des gelöschten Symbols */
    @Transactional(propagation = Propagation.MANDATORY)
    public String delete(long id) {
        Icon icon = all().stream().filter(i -> i.id == id).findFirst()
                .orElseThrow(() -> ApiException.notFound("Dieses Symbol gibt es nicht mehr."));
        if (icon.used > 0) {
            throw ApiException.conflict("Dieses Symbol wird noch verwendet.");
        }
        db.sql("DELETE FROM icons WHERE id = :id").param("id", id).update();
        return icon.name;
    }

    /** Quadratisch mit durchsichtigem Rand, das Seitenverhältnis bleibt. */
    static byte[] convert(byte[] upload) {
        BufferedImage source = Images.fit(Images.read(upload, 1), SIZE, SIZE);
        int size = Math.max(source.getWidth(), source.getHeight());
        return Images.png(Images.draw(source, size, size, (size - source.getWidth()) / 2, (size - source.getHeight()) / 2,
                source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB));
    }
}
