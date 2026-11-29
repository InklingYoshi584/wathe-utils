package online.inklingyoshi.wathe_utils.client;

import net.minecraft.client.texture.NativeImage;
import net.minecraft.util.math.ColorHelper;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import javax.imageio.ImageIO;

/**
 * PNG decoding that never touches LWJGL's per-thread memory stack.
 *
 * <p>Minecraft's {@code NativeImage.read} allocates the whole file on that stack, which is a
 * fixed 64 KiB unless the player passes a JVM flag; any real screenshot overflowed it with
 * "OutOfMemoryError: Out of stack space". This decoder goes through {@code ImageIO} and copies
 * the pixels into a {@link NativeImage} instead, so it works identically for every client.
 */
public final class MapImages {

    private MapImages() {
    }

    /** Decodes PNG bytes, or returns null when the data is not an image ImageIO understands. */
    public static NativeImage decode(byte[] png) throws IOException {
        if (png == null || png.length == 0) return null;
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(png));
        if (decoded == null) return null;
        int width = decoded.getWidth();
        int height = decoded.getHeight();
        NativeImage image = new NativeImage(width, height, false);
        // One call per row beats one per pixel on a multi-megapixel source.
        int[] row = new int[width];
        for (int y = 0; y < height; y++) {
            decoded.getRGB(0, y, width, 1, row, 0, width);
            for (int x = 0; x < width; x++) {
                // getRGB hands back ARGB; NativeImage stores ABGR.
                image.setColor(x, y, ColorHelper.Abgr.toAbgr(row[x]));
            }
        }
        return image;
    }
}
