package online.inklingyoshi.wathe_utils.client.screen;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.ColorHelper;
import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.client.Blurhash;
import online.inklingyoshi.wathe_utils.network.MapVisualsS2CPayload;
import online.inklingyoshi.wathe_utils.network.UploadMapImageC2SPayload;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Crop and scale one map image before it is uploaded. The viewport has the target aspect
 * (1:1 for the 256x256 icon, 4:3 for the 512x384 background), so what is shown is exactly
 * what the server receives: drag pans the source, the wheel zooms around the cursor, and
 * Confirm samples the visible crop with bilinear interpolation into the target size.
 *
 * <p>The screen owns the decoded source image and a copy registered as a texture. The copy
 * is closed with the screen; the source pixels stay available for sampling until the
 * screen is removed. A background crop also encodes the 32x24 blurhash preview from the
 * same crop rect, so the editor and the vote cards show it immediately.
 */
public final class CropScreen extends Screen {

    /** Server-side sizes the upload is checked against. */
    private static final int ICON_EDGE = 256;
    private static final int BACKGROUND_WIDTH = 512;
    private static final int BACKGROUND_HEIGHT = 384;

    private static final double MIN_ZOOM = 1.0;
    private static final double MAX_ZOOM = 12.0;
    private static final double ZOOM_STEP = 1.15;
    private static final int BLURHASH_WIDTH = 32;
    private static final int BLURHASH_HEIGHT = 24;
    private static final int BLURHASH_COMPONENTS = 4;
    private static final AtomicInteger NEXT_TEXTURE_ID = new AtomicInteger();

    private final MapEditorScreen editor;
    private final int kind;
    private final NativeImage source;
    private final int targetWidth;
    private final int targetHeight;

    private Identifier sourceTexture;
    private double zoom = 1.0;
    private double centerX;
    private double centerY;
    private boolean dragging;
    private String error;
    private boolean disposed;

    /**
     * @param editor the editor screen to return to and update
     * @param kind   {@link UploadMapImageC2SPayload#KIND_ICON} or
     *               {@link UploadMapImageC2SPayload#KIND_BACKGROUND}
     * @param source decoded source PNG, ownership transferred to this screen
     */
    public CropScreen(MapEditorScreen editor, int kind, NativeImage source) {
        super(Text.literal(kind == UploadMapImageC2SPayload.KIND_ICON
                ? "Crop Icon" : "Crop Background"));
        this.editor = editor;
        this.kind = kind;
        this.source = source;
        boolean icon = kind == UploadMapImageC2SPayload.KIND_ICON;
        this.targetWidth = icon ? ICON_EDGE : BACKGROUND_WIDTH;
        this.targetHeight = icon ? ICON_EDGE : BACKGROUND_HEIGHT;
        this.centerX = source.getWidth() / 2.0;
        this.centerY = source.getHeight() / 2.0;
    }

    @Override
    protected void init() {
        super.init();
        ensureSourceTexture();
        Rect view = view();
        int buttonY = Math.min(height - 28, view.y() + view.height() + 12);
        int center = width / 2;
        addDrawableChild(ButtonWidget.builder(Text.literal("Reset"), button -> reset())
                .dimensions(center - 130, buttonY, 80, 20)
                .tooltip(net.minecraft.client.gui.tooltip.Tooltip.of(
                        Text.literal("Show the whole image again.")))
                .build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Confirm"), button -> confirm())
                .dimensions(center - 40, buttonY, 80, 20)
                .tooltip(net.minecraft.client.gui.tooltip.Tooltip.of(
                        Text.literal("Upload the visible area.")))
                .build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Cancel"), button -> close())
                .dimensions(center + 50, buttonY, 80, 20)
                .build());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, width, height, 0xF0101018);
        Rect view = view();
        clampCenter(view);
        double scale = scale(view);

        if (sourceTexture != null) {
            double cropX = centerX - view.width() / (2.0 * scale);
            double cropY = centerY - view.height() / (2.0 * scale);
            int drawX = view.x() - (int) Math.round(cropX * scale);
            int drawY = view.y() - (int) Math.round(cropY * scale);
            int drawW = Math.max(1, (int) Math.round(source.getWidth() * scale));
            int drawH = Math.max(1, (int) Math.round(source.getHeight() * scale));
            context.enableScissor(view.x(), view.y(),
                    view.x() + view.width(), view.y() + view.height());
            // width/height here double as the texture dimensions, so the UV endpoint lands on
            // 1.0 and the whole source image is drawn.
            context.drawTexture(sourceTexture, drawX, drawY, 0.0f, 0.0f,
                    drawW, drawH, drawW, drawH);
            context.disableScissor();
        } else {
            context.fill(view.x(), view.y(), view.x() + view.width(),
                    view.y() + view.height(), 0xFF202028);
        }

        // Thirds help place the subject without hiding the pixels.
        for (int i = 1; i <= 2; i++) {
            int gridX = view.x() + view.width() * i / 3;
            int gridY = view.y() + view.height() * i / 3;
            context.fill(gridX, view.y(), gridX + 1, view.y() + view.height(), 0x40FFFFFF);
            context.fill(view.x(), gridY, view.x() + view.width(), gridY + 1, 0x40FFFFFF);
        }
        context.drawBorder(view.x() - 1, view.y() - 1,
                view.width() + 2, view.height() + 2, 0xFFFFFFFF);

        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, 12, 0xFFFFFFFF);
        context.drawCenteredTextWithShadow(textRenderer,
                "Drag to pan, scroll to zoom. Output " + targetWidth + "x" + targetHeight + ".",
                width / 2, 24, 0xFFB0B0C4);
        if (error != null) {
            context.drawCenteredTextWithShadow(textRenderer, error, width / 2,
                    view.y() + view.height() + 2, 0xFFFF8080);
        }

        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        Rect view = view();
        if (button == 0 && view.contains(mouseX, mouseY)) {
            dragging = true;
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button,
                                double deltaX, double deltaY) {
        if (dragging) {
            double scale = scale(view());
            centerX -= deltaX / scale;
            centerY -= deltaY / scale;
            clampCenter(view());
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && dragging) {
            dragging = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY,
                                 double horizontalAmount, double verticalAmount) {
        Rect view = view();
        if (!view.contains(mouseX, mouseY) || verticalAmount == 0) {
            return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
        }
        double oldScale = scale(view);
        double centerScreenX = view.x() + view.width() / 2.0;
        double centerScreenY = view.y() + view.height() / 2.0;
        // Keep the source point under the cursor in place while the scale changes.
        double sourceX = centerX + (mouseX - centerScreenX) / oldScale;
        double sourceY = centerY + (mouseY - centerScreenY) / oldScale;
        zoom = clamp(zoom * Math.pow(ZOOM_STEP, verticalAmount), MIN_ZOOM, MAX_ZOOM);
        double newScale = scale(view);
        centerX = sourceX - (mouseX - centerScreenX) / newScale;
        centerY = sourceY - (mouseY - centerScreenY) / newScale;
        clampCenter(view);
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            confirm();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void close() {
        MinecraftClient client = this.client;
        if (client != null) {
            client.setScreen(editor);
        }
    }

    @Override
    public void removed() {
        if (sourceTexture != null && client != null) {
            client.getTextureManager().destroyTexture(sourceTexture);
        }
        sourceTexture = null;
        if (!disposed) {
            disposed = true;
            source.close();
        }
        super.removed();
    }

    private void reset() {
        zoom = 1.0;
        centerX = source.getWidth() / 2.0;
        centerY = source.getHeight() / 2.0;
        dragging = false;
        error = null;
    }

    /**
     * Encodes the visible crop, sends it, hands the PNG and its blurhash to the editor and
     * returns there. The source pixels are copied once (cheap in-memory bilinear samples
     * instead of per-pixel image reads) so the confirmation stays a single short step.
     */
    private void confirm() {
        Rect view = view();
        clampCenter(view);
        double scale = scale(view);
        double cropX = centerX - view.width() / (2.0 * scale);
        double cropY = centerY - view.height() / (2.0 * scale);
        double cropWidth = view.width() / scale;
        double cropHeight = view.height() / scale;

        byte[] png;
        int[] pixels;
        try {
            pixels = source.copyPixelsRgba();
        } catch (RuntimeException e) {
            WatheUtils.LOGGER.warn("Could not read the crop source pixels", e);
            error = "Could not read the image pixels.";
            return;
        }
        int sourceWidth = source.getWidth();
        int sourceHeight = source.getHeight();
        NativeImage target = new NativeImage(targetWidth, targetHeight, false);
        try {
            for (int y = 0; y < targetHeight; y++) {
                double sourceY = cropY + (y + 0.5) * cropHeight / targetHeight;
                for (int x = 0; x < targetWidth; x++) {
                    double sourceX = cropX + (x + 0.5) * cropWidth / targetWidth;
                    target.setColor(x, y, ColorHelper.Abgr.toAbgr(
                            sampleArgb(pixels, sourceWidth, sourceHeight, sourceX, sourceY)));
                }
            }
            png = target.getBytes();
        } catch (IOException | RuntimeException e) {
            WatheUtils.LOGGER.warn("Could not encode the cropped map image", e);
            error = "Could not encode the PNG.";
            return;
        } finally {
            target.close();
        }

        String blurhash = kind == UploadMapImageC2SPayload.KIND_BACKGROUND
                ? encodeBlurhash(pixels, sourceWidth, sourceHeight,
                        cropX, cropY, cropWidth, cropHeight) : "";
        int cap = kind == UploadMapImageC2SPayload.KIND_ICON
                ? MapVisualsS2CPayload.MAX_ICON_BYTES : MapVisualsS2CPayload.MAX_BACKGROUND_BYTES;
        if (png.length > cap) {
            error = "That PNG is " + png.length + " bytes, over the " + cap + " byte cap.";
            return;
        }
        boolean sent = ClientPlayNetworking.canSend(UploadMapImageC2SPayload.ID);
        if (sent) {
            ClientPlayNetworking.send(
                    new UploadMapImageC2SPayload(editor.pos(), kind, png));
        }
        editor.applyLocalUpload(kind, png, blurhash, sent);
        close();
    }

    private static String encodeBlurhash(int[] pixels, int sourceWidth, int sourceHeight,
                                         double cropX, double cropY,
                                         double cropWidth, double cropHeight) {
        int[] argb = new int[BLURHASH_WIDTH * BLURHASH_HEIGHT];
        for (int y = 0; y < BLURHASH_HEIGHT; y++) {
            double sourceY = cropY + (y + 0.5) * cropHeight / BLURHASH_HEIGHT;
            for (int x = 0; x < BLURHASH_WIDTH; x++) {
                double sourceX = cropX + (x + 0.5) * cropWidth / BLURHASH_WIDTH;
                argb[y * BLURHASH_WIDTH + x] = sampleArgb(
                        pixels, sourceWidth, sourceHeight, sourceX, sourceY);
            }
        }
        return Blurhash.encode(argb, BLURHASH_WIDTH, BLURHASH_HEIGHT,
                BLURHASH_COMPONENTS, BLURHASH_COMPONENTS);
    }

    /** Bilinear sample from {@link NativeImage#copyPixelsRgba()}, returned as ARGB. */
    private static int sampleArgb(int[] pixels, int width, int height,
                                  double sourceX, double sourceY) {
        double px = sourceX - 0.5;
        double py = sourceY - 0.5;
        int x0 = (int) Math.floor(px);
        int y0 = (int) Math.floor(py);
        double fx = px - x0;
        double fy = py - y0;
        int x1 = clamp(x0 + 1, 0, width - 1);
        int y1 = clamp(y0 + 1, 0, height - 1);
        x0 = clamp(x0, 0, width - 1);
        y0 = clamp(y0, 0, height - 1);
        int c00 = abgrToArgb(pixels[y0 * width + x0]);
        int c10 = abgrToArgb(pixels[y0 * width + x1]);
        int c01 = abgrToArgb(pixels[y1 * width + x0]);
        int c11 = abgrToArgb(pixels[y1 * width + x1]);
        return bilinear(c00, c10, c01, c11, fx, fy);
    }

    private static int bilinear(int c00, int c10, int c01, int c11,
                                double fx, double fy) {
        int a = mix(mix(alpha(c00), alpha(c10), fx), mix(alpha(c01), alpha(c11), fx), fy);
        int r = mix(mix(red(c00), red(c10), fx), mix(red(c01), red(c11), fx), fy);
        int g = mix(mix(green(c00), green(c10), fx), mix(green(c01), green(c11), fx), fy);
        int b = mix(mix(blue(c00), blue(c10), fx), mix(blue(c01), blue(c11), fx), fy);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int mix(int from, int to, double t) {
        return (int) Math.round(from + (to - from) * t);
    }

    /** The source is stored in NativeImage's ABGR layout; the rest of the code is ARGB. */
    private static int abgrToArgb(int abgr) {
        int alpha = (abgr >>> 24) & 0xFF;
        int blue = (abgr >>> 16) & 0xFF;
        int green = (abgr >>> 8) & 0xFF;
        int red = abgr & 0xFF;
        return (alpha << 24) | (red << 16) | (green << 8) | blue;
    }

    private static int alpha(int argb) {
        return (argb >>> 24) & 0xFF;
    }

    private static int red(int argb) {
        return (argb >>> 16) & 0xFF;
    }

    private static int green(int argb) {
        return (argb >>> 8) & 0xFF;
    }

    private static int blue(int argb) {
        return argb & 0xFF;
    }

    private void ensureSourceTexture() {
        if (sourceTexture != null || client == null) {
            return;
        }
        NativeImage copy = null;
        try {
            copy = new NativeImage(source.getWidth(), source.getHeight(), false);
            copy.copyFrom(source);
            NativeImageBackedTexture texture = new NativeImageBackedTexture(copy);
            copy = null;
            Identifier id = Identifier.of(WatheUtils.MOD_ID,
                    "crop_preview/" + NEXT_TEXTURE_ID.incrementAndGet());
            try {
                client.getTextureManager().registerTexture(id, texture);
                texture.upload();
                // After the upload: prepareImage sets the sampling filters itself, so setting
                // nearest before it would be overwritten. The preview is scaled from the
                // source, and linear sampling smears every pixel into its neighbour.
                texture.setFilter(false, false);
            } catch (RuntimeException e) {
                texture.close();
                throw e;
            }
            sourceTexture = id;
        } catch (RuntimeException e) {
            if (copy != null) {
                copy.close();
            }
            WatheUtils.LOGGER.warn("Could not upload the crop preview texture", e);
        }
    }

    private Rect view() {
        int maxWidth = Math.max(64, Math.min(320, width - 60));
        int maxHeight = Math.max(64, Math.min(300, height - 120));
        double aspect = targetWidth / (double) targetHeight;
        int viewWidth = maxWidth;
        int viewHeight = (int) Math.round(viewWidth / aspect);
        if (viewHeight > maxHeight) {
            viewHeight = maxHeight;
            viewWidth = (int) Math.round(viewHeight * aspect);
        }
        return new Rect((width - viewWidth) / 2, 44, viewWidth, viewHeight);
    }

    /** Zoom is relative to the cover scale, so 1 always fills the viewport. */
    private double scale(Rect view) {
        double cover = Math.max(view.width() / (double) source.getWidth(),
                view.height() / (double) source.getHeight());
        return cover * zoom;
    }

    private void clampCenter(Rect view) {
        double scale = scale(view);
        double cropWidth = view.width() / scale;
        double cropHeight = view.height() / scale;
        if (cropWidth >= source.getWidth()) {
            centerX = source.getWidth() / 2.0;
        } else {
            centerX = clamp(centerX, cropWidth / 2.0, source.getWidth() - cropWidth / 2.0);
        }
        if (cropHeight >= source.getHeight()) {
            centerY = source.getHeight() / 2.0;
        } else {
            centerY = clamp(centerY, cropHeight / 2.0, source.getHeight() - cropHeight / 2.0);
        }
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private record Rect(int x, int y, int width, int height) {
        private boolean contains(double mouseX, double mouseY) {
            return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
        }
    }
}
