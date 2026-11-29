package online.inklingyoshi.wathe_utils.client;

import net.minecraft.client.MinecraftClient;
import online.inklingyoshi.wathe_utils.network.MapVisualsS2CPayload;

import java.awt.AWTError;
import java.awt.FileDialog;
import java.awt.Frame;
import java.awt.HeadlessException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.function.Consumer;

/**
 * Opens the native PNG file chooser for the editor's image uploads, off the render thread.
 *
 * <p>The dialog is best effort: a headless JVM or a window manager that refuses AWT makes
 * the platform report a failure instead, and the screen then offers its path field. The
 * bytes are read and validated (size cap, PNG signature) before the callback runs, always
 * on the client thread, so a slow disk never freezes a frame.
 */
public final class MapImagePicker {

    /** Same magic the server checks; anything else is rejected before it is uploaded. */
    private static final byte[] PNG_SIGNATURE = {
            (byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A
    };

    private MapImagePicker() {
    }

    /**
     * Shows a PNG file dialog. Exactly one callback runs: {@code onPng} with the validated
     * bytes, {@code onUnavailable} with a short reason, or neither when the user cancels.
     */
    public static void pickPng(String title, Consumer<byte[]> onPng,
                               Consumer<String> onUnavailable) {
        Thread thread = new Thread(() -> {
            Path selected = null;
            String failure = null;
            try {
                FileDialog dialog = new FileDialog((Frame) null, title, FileDialog.LOAD);
                dialog.setMultipleMode(false);
                dialog.setFile("*.png");
                dialog.setFilenameFilter((dir, name) -> name != null
                        && name.toLowerCase(Locale.ROOT).endsWith(".png"));
                dialog.setVisible(true);
                String directory = dialog.getDirectory();
                String file = dialog.getFile();
                dialog.dispose();
                if (directory != null && file != null && !file.isBlank()) {
                    selected = Path.of(directory, file);
                }
            } catch (HeadlessException | AWTError | SecurityException e) {
                failure = describe(e);
            }

            byte[] png = null;
            String error = failure;
            if (selected != null) {
                try {
                    png = readPngBytes(selected);
                } catch (IOException e) {
                    error = describe(e);
                }
            }
            final byte[] result = png;
            final String reason = error;
            MinecraftClient client = MinecraftClient.getInstance();
            if (client == null) {
                return;
            }
            if (result != null) {
                client.execute(() -> onPng.accept(result));
            } else if (reason != null) {
                client.execute(() -> onUnavailable.accept(reason));
            }
        }, "wathe-utils-map-image-picker");
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * Reads a typed path that the path field provides when the dialog is unavailable.
     * Runs off the render thread and always reports on the client thread.
     */
    public static void readPng(Path path, Consumer<byte[]> onPng,
                               Consumer<String> onError) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null) {
            return;
        }
        Thread thread = new Thread(() -> {
            try {
                byte[] png = readPngBytes(path);
                client.execute(() -> onPng.accept(png));
            } catch (IOException | RuntimeException e) {
                String reason = describe(e);
                client.execute(() -> onError.accept(reason));
            }
        }, "wathe-utils-map-image-reader");
        thread.setDaemon(true);
        thread.start();
    }

    /**
     * Cap for the file the user picks, long before it is cropped or scaled down. The 512 KiB
     * payload cap applies to the finished image; a full screenshot is megabytes, so checking
     * the source against it rejected every ordinary picture.
     */
    private static final int MAX_SOURCE_BYTES = 16 * 1024 * 1024;

    private static byte[] readPngBytes(Path path) throws IOException {
        if (path == null) {
            throw new IOException("no file selected");
        }
        if (!Files.isRegularFile(path)) {
            throw new IOException("not a file: " + path);
        }
        long size = Files.size(path);
        if (size <= 0) {
            throw new IOException("the file is empty");
        }
        if (size > MAX_SOURCE_BYTES) {
            throw new IOException(path.getFileName() + " is " + size
                    + " bytes, over the " + MAX_SOURCE_BYTES + " byte source cap");
        }
        byte[] bytes = Files.readAllBytes(path);
        if (!isPng(bytes)) {
            throw new IOException("not a PNG file");
        }
        // Decoding allocates four bytes per pixel; a 16 MiB PNG can easily be a 100 megapixel
        // image, which is enough to exhaust the client heap. Read the header dimensions first.
        long pixels = pngPixelCount(bytes);
        if (pixels > MAX_SOURCE_PIXELS) {
            throw new IOException(path.getFileName() + " is " + pixels / 1_000_000L
                    + " megapixels, over the " + MAX_SOURCE_PIXELS / 1_000_000L
                    + " megapixel source cap");
        }
        return bytes;
    }

    /** True when the PNG bytes are 16 MiB or less before decoding. */
    private static final long MAX_SOURCE_PIXELS = 16_000_000L;

    /**
     * Width times height from the PNG header, or 0 when the header is not readable. The image
     * is not decoded, so this costs a handful of bytes.
     */
    private static long pngPixelCount(byte[] bytes) {
        if (bytes.length < 24) return 0;
        // IHDR must be the first chunk: length(4) type(4) width(4) height(4) after the magic.
        long width = readInt(bytes, 16);
        long height = readInt(bytes, 20);
        if (width <= 0 || height <= 0) return 0;
        return width * height;
    }

    private static long readInt(byte[] bytes, int offset) {
        return ((long) (bytes[offset] & 0xFF) << 24)
                | ((long) (bytes[offset + 1] & 0xFF) << 16)
                | ((long) (bytes[offset + 2] & 0xFF) << 8)
                | (bytes[offset + 3] & 0xFF);
    }

    private static boolean isPng(byte[] bytes) {
        if (bytes == null || bytes.length < PNG_SIGNATURE.length) {
            return false;
        }
        for (int i = 0; i < PNG_SIGNATURE.length; i++) {
            if (bytes[i] != PNG_SIGNATURE[i]) {
                return false;
            }
        }
        return true;
    }

    private static String describe(Throwable failure) {
        String message = failure.getMessage();
        return message == null || message.isBlank()
                ? failure.getClass().getSimpleName() : message;
    }
}
