package de.leitstellelive.content;

import de.leitstellelive.core.ApiException;
import de.leitstellelive.core.Sql;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Hochgeladene Symbole für Gebäude und Fahrzeuge. Jedes Bild wird neu als PNG berechnet, so bleiben weder fremde
 * Metadaten noch versteckte Inhalte übrig. SVG ist nicht erlaubt, denn es kann Skripte enthalten.
 */
@Service
public class IconService {

    /** @param ref Wert für das Feld „Icon“ eines Typs */
    public record Icon(long id, String ref, String name, int used, Instant createdAt) {
    }

    public static final int MAX_BYTES = 1_000_000;
    private static final int MAX_PIXELS = 2048;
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

    static byte[] convert(byte[] upload) {
        if (upload == null || upload.length == 0 || upload.length > MAX_BYTES) {
            throw ApiException.badRequest("Das Bild darf höchstens 1 MB groß sein.");
        }
        try (var in = ImageIO.createImageInputStream(new ByteArrayInputStream(upload))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            ImageReader reader = readers.hasNext() ? readers.next() : null;
            if (reader == null || !Set.of("png", "jpeg").contains(reader.getFormatName().toLowerCase())) {
                throw invalid();
            }
            try {
                reader.setInput(in, true, true);
                // Die Größe steht im Kopf der Datei. Erst danach entpacken, sonst belegt ein kleines Bild Gigabytes.
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width < 1 || height < 1 || width > MAX_PIXELS || height > MAX_PIXELS) {
                    throw ApiException.badRequest("Das Bild darf höchstens " + MAX_PIXELS + " × " + MAX_PIXELS
                            + " Pixel haben.");
                }
                return write(reader.read(0), width, height);
            } finally {
                reader.dispose();
            }
        } catch (IOException | IllegalArgumentException | IndexOutOfBoundsException e) {
            throw invalid();
        }
    }

    /** Quadratisch mit durchsichtigem Rand, das Seitenverhältnis bleibt. */
    private static byte[] write(BufferedImage source, int width, int height) throws IOException {
        double scale = Math.min(1, (double) SIZE / Math.max(width, height));
        int size = (int) Math.round(Math.max(width, height) * scale);
        int w = Math.max(1, (int) Math.round(width * scale));
        int h = Math.max(1, (int) Math.round(height * scale));
        BufferedImage target = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        var g = target.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(source, (size - w) / 2, (size - h) / 2, w, h, null);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(target, "png", out);
        return out.toByteArray();
    }

    private static ApiException invalid() {
        return ApiException.badRequest("Das ist kein lesbares PNG- oder JPEG-Bild.");
    }
}
