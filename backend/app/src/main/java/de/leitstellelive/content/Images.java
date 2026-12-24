package de.leitstellelive.content;

import de.leitstellelive.core.ApiException;
import java.awt.Color;
import java.awt.RenderingHints;
import java.awt.color.CMMException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Set;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;

/**
 * Liest hochgeladene Bilder und berechnet sie neu. So bleiben weder fremde Metadaten, etwa der Aufnahmeort, noch
 * versteckte Inhalte übrig. SVG ist nicht erlaubt, denn es kann Skripte enthalten.
 */
public final class Images {

    /** Fertig berechnetes Bild. */
    public record Encoded(String mediaType, byte[] data, int width, int height) {
    }

    private static final int MAX_PIXELS = 2048;
    private static final float JPEG_QUALITY = 0.86f;

    private Images() {
    }

    /** @param megabytes erlaubte Größe der Datei */
    public static BufferedImage read(byte[] upload, int megabytes) {
        if (upload == null || upload.length == 0 || upload.length > megabytes * 1_000_000) {
            throw ApiException.badRequest("Das Bild darf höchstens " + megabytes + " MB groß sein.");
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
                return reader.read(0);
            } finally {
                reader.dispose();
            }
        } catch (IOException | IllegalArgumentException | IndexOutOfBoundsException | CMMException e) {
            throw invalid();
        }
    }

    /** Verkleinert auf die Höchstmaße, das Seitenverhältnis bleibt. */
    static BufferedImage fit(BufferedImage source, int maxWidth, int maxHeight) {
        double scale = Math.min(1, Math.min((double) maxWidth / source.getWidth(), (double) maxHeight / source.getHeight()));
        int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(source.getHeight() * scale));
        return draw(source, width, height, 0, 0, width, height, BufferedImage.TYPE_INT_ARGB);
    }

    static BufferedImage draw(BufferedImage source, int width, int height, int x, int y, int w, int h, int type) {
        BufferedImage target = new BufferedImage(width, height, type);
        var g = target.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        if (type == BufferedImage.TYPE_INT_RGB) {
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, width, height);
        }
        g.drawImage(source, x, y, w, h, null);
        g.dispose();
        return target;
    }

    static byte[] png(BufferedImage image) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Freigestellte Bilder bleiben PNG, Fotos ohne durchsichtige Stellen werden als JPEG viel kleiner. */
    public static Encoded encode(byte[] upload, int megabytes, int maxWidth, int maxHeight) {
        BufferedImage image = fit(read(upload, megabytes), maxWidth, maxHeight);
        if (transparent(image)) {
            return new Encoded("image/png", png(image), image.getWidth(), image.getHeight());
        }
        return new Encoded("image/jpeg", jpeg(image), image.getWidth(), image.getHeight());
    }

    private static boolean transparent(BufferedImage image) {
        int[] row = new int[image.getWidth()];
        for (int y = 0; y < image.getHeight(); y++) {
            image.getRGB(0, y, row.length, 1, row, 0, row.length);
            for (int pixel : row) {
                if (pixel >>> 24 != 0xFF) {
                    return true;
                }
            }
        }
        return false;
    }

    private static byte[] jpeg(BufferedImage image) {
        BufferedImage flat = draw(image, image.getWidth(), image.getHeight(), 0, 0, image.getWidth(), image.getHeight(),
                BufferedImage.TYPE_INT_RGB);
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (var out = ImageIO.createImageOutputStream(bytes)) {
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(JPEG_QUALITY);
            writer.setOutput(out);
            writer.write(null, new IIOImage(flat, null, null), param);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }

    private static ApiException invalid() {
        return ApiException.badRequest("Das ist kein lesbares PNG- oder JPEG-Bild.");
    }
}
