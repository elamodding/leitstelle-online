package de.leitstellelive.content;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.leitstellelive.core.ApiException;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class IconServiceTest {

    private static byte[] image(int width, int height, String format) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), format, out);
        return out.toByteArray();
    }

    private static BufferedImage convert(byte[] upload) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(IconService.convert(upload)));
    }

    @Test
    void largeImagesShrinkToASquare() throws IOException {
        for (String format : new String[] {"png", "jpg"}) {
            BufferedImage icon = convert(image(400, 200, format));
            assertThat(icon.getWidth()).isEqualTo(96);
            assertThat(icon.getHeight()).isEqualTo(96);
            // Oben und unten bleibt es durchsichtig.
            assertThat(icon.getRGB(48, 2) >>> 24).isZero();
            assertThat(icon.getRGB(48, 48) >>> 24).isEqualTo(255);
        }
    }

    @Test
    void smallImagesKeepTheirSize() throws IOException {
        assertThat(convert(image(32, 32, "png")).getWidth()).isEqualTo(32);
    }

    @Test
    void otherContentIsRejected() throws IOException {
        for (byte[] bad : new byte[][] {{}, "<svg xmlns='http://www.w3.org/2000/svg'/>".getBytes(StandardCharsets.UTF_8),
                image(10, 10, "gif"), image(2049, 1, "png"), Arrays.copyOf(image(50, 50, "png"), 40)}) {
            assertThatThrownBy(() -> IconService.convert(bad)).isInstanceOf(ApiException.class);
        }
    }
}
