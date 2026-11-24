package online.inklingyoshi.wathe_utils.client.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.texture.TextureManager;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.ColorHelper;
import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.client.Blurhash;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Draws the two map cards shared by the vote screen, the result roulette and the editor's
 * live preview: a horizontal vote card and a 4:3 roulette card, both with a small rounded
 * corner. The class is deliberately independent of every screen: callers pass the text,
 * the three colors, the blurhash and pre-resolved icon/background textures.
 *
 * <p>When a background texture is missing the blurhash is decoded once and reused as a
 * small texture; when that is missing too the fallback color is drawn. A missing icon
 * texture is drawn as a neutral placeholder. All colors are ARGB; an alpha of zero is
 * treated as opaque so a legacy map without explicit colors stays readable.
 */
public final class MapCardRenderer {

    /** Pixel radius of the rounded corners of both cards. */
    public static final int CORNER_RADIUS = 6;
    /** Edge of the vote card's icon. */
    public static final int ICON_SIZE = 48;
    /** Thickness of the accent border around the vote card's icon. */
    public static final int ICON_BORDER = 2;
    /** Low-frequency background size decoded from a blurhash. */
    private static final int BLURHASH_WIDTH = 32;
    private static final int BLURHASH_HEIGHT = 24;
    private static final int PLACEHOLDER_FILL = 0xFF2A2A34;
    private static final int PLACEHOLDER_BORDER = 0xFF555566;
    private static final int NEUTRAL_BORDER = 0x80555A66;
    /** The roulette name shrinks no further than this before it is trimmed. */
    private static final float MIN_NAME_SCALE = 0.75f;
    /** Fit factors snap down to this step so scaled glyphs stay crisp and inside the strip. */
    private static final float NAME_SCALE_STEP = 0.05f;
    /** Darkens a photographic background just enough for the text to stay legible. */
    private static final int IMAGE_SCRIM = 0x30000000;
    private static final Map<String, Identifier> BLURHASH_TEXTURES = new HashMap<>();
    private static final AtomicInteger NEXT_TEXTURE_ID = new AtomicInteger();

    private MapCardRenderer() {
    }

    /**
     * Everything one card needs besides its text.
     *
     * @param iconBorderColor    accent color of the icon border and of the selected card
     * @param textColor          name, author and vote color
     * @param fallbackColor      background used when no image is available
     * @param blurhash           preview of the background, may be empty
     * @param iconTexture        registered icon texture, or null
     * @param backgroundTexture  registered background texture, or null
     */
    public record Style(int iconBorderColor, int textColor, int fallbackColor,
                        String blurhash, Identifier iconTexture, Identifier backgroundTexture) {
        public Style {
            blurhash = blurhash == null ? "" : blurhash;
        }
    }

    /**
     * Draws a vote card: 48px icon with a 2px accent border, then name, author and the
     * vote count in the text color over the blurhash or fallback background.
     *
     * @param selected  true draws the 2px accent border instead of a thin neutral one
     */
    public static void drawVoteCard(DrawContext context, TextRenderer textRenderer,
                                    int x, int y, int width, int height,
                                    String name, String author, int votes,
                                    boolean selected, Style style) {
        if (context == null || textRenderer == null || style == null
                || width <= 0 || height <= 0) {
            return;
        }
        int right = x + width;
        int bottom = y + height;
        fillRounded(context, x, y, right, bottom, opaque(style.fallbackColor()), CORNER_RADIUS);
        boolean image = drawCardImage(context, x, y, width, height, style);
        if (image) {
            fillRounded(context, x, y, right, bottom, IMAGE_SCRIM, CORNER_RADIUS);
        }

        int icon = Math.max(8, Math.min(ICON_SIZE, height - 8));
        int iconX = x + 8;
        int iconY = y + (height - icon) / 2;
        drawIcon(context, iconX, iconY, icon, style);

        int textX = iconX + icon + 8;
        int textWidth = Math.max(6, right - textX - 8);
        int textColor = opaque(style.textColor());
        int lineY = y + Math.max(3, (height - 34) / 2);
        context.drawText(textRenderer,
                textRenderer.trimToWidth(fallback(name, ""), textWidth),
                textX, lineY, textColor, false);
        String byLine = author == null || author.isBlank() ? "" : "by " + author;
        context.drawText(textRenderer, textRenderer.trimToWidth(byLine, textWidth),
                textX, lineY + 13, textColor, false);
        String voteLine = votes == 1 ? "1 vote" : votes + " votes";
        context.drawText(textRenderer, textRenderer.trimToWidth(voteLine, textWidth),
                textX, lineY + 26, textColor, false);

        int border = selected ? opaque(style.iconBorderColor()) : NEUTRAL_BORDER;
        strokeRounded(context, x, y, right, bottom, CORNER_RADIUS,
                selected ? 2 : 1, border);
    }

    /**
     * Draws a roulette card: a 4:3 tile whose background image (or blurhash/fallback) is
     * covered by a white name strip with black text at the bottom. The icon sits above the
     * strip with the same 2px accent border as the vote card.
     *
     * @param selected  true draws the 2px accent border instead of a thin neutral one
     */
    public static void drawRouletteCard(DrawContext context, TextRenderer textRenderer,
                                        int x, int y, int width, int height,
                                        String name, boolean selected, Style style) {
        if (context == null || textRenderer == null || style == null
                || width <= 0 || height <= 0) {
            return;
        }
        int right = x + width;
        int bottom = y + height;
        fillRounded(context, x, y, right, bottom, opaque(style.fallbackColor()), CORNER_RADIUS);
        boolean image = drawCardImage(context, x, y, width, height, style);
        if (image) {
            fillRounded(context, x, y, right, bottom, IMAGE_SCRIM, CORNER_RADIUS);
        }

        int strip = Math.max(14, Math.min(20, height / 4));
        int stripY = bottom - strip;
        int icon = Math.max(8, Math.min(ICON_SIZE, height - strip - 12));
        int iconX = x + 10;
        int iconY = y + Math.max(2, (height - strip - icon) / 2);
        drawIcon(context, iconX, iconY, icon, style);

        // The strip gets rounded bottom corners so it follows the card outline.
        fillRounded(context, x + 1, stripY, right - 1, bottom - 1,
                0xFFF2F2F2, 0, Math.max(0, CORNER_RADIUS - 1));
        // The strip's text inset is 4px on each side, so the usable width is width - 8.
        // Long names shrink in 0.05 steps down to 0.75 before they are trimmed.
        String nameText = fallback(name, "");
        int innerWidth = Math.max(1, width - 8);
        int nameWidth = textRenderer.getWidth(nameText);
        float scale = 1.0f;
        if (nameWidth > innerWidth) {
            float fit = Math.max(MIN_NAME_SCALE, innerWidth / (float) nameWidth);
            float steps = (float) Math.floor(fit / NAME_SCALE_STEP + 1.0e-4f);
            scale = Math.max(MIN_NAME_SCALE, steps * NAME_SCALE_STEP);
        }
        String label = nameText;
        // nameWidth * 0.75 > innerWidth, in integer arithmetic: the 0.75 floor cannot fit.
        if (nameWidth * 3 > innerWidth * 4) {
            // Trim in unscaled units, leaving room for the ellipsis at the current scale.
            String ellipsis = "…";
            int available = Math.max(0,
                    innerWidth - Math.round(textRenderer.getWidth(ellipsis) * scale));
            int unscaled = Math.max(1, (int) Math.floor(available / (double) scale));
            label = textRenderer.trimToWidth(nameText, unscaled) + ellipsis;
        }
        if (scale == 1.0f) {
            context.drawText(textRenderer, label,
                    x + (width - textRenderer.getWidth(label)) / 2,
                    stripY + (strip - 8) / 2, 0xFF000000, false);
        } else {
            float scaledWidth = textRenderer.getWidth(label) * scale;
            float textX = x + (width - scaledWidth) / 2.0f;
            float textY = stripY + (strip - textRenderer.fontHeight * scale) / 2.0f;
            context.getMatrices().push();
            context.getMatrices().translate(textX, textY, 0.0f);
            context.getMatrices().scale(scale, scale, 1.0f);
            context.drawText(textRenderer, label, 0, 0, 0xFF000000, false);
            context.getMatrices().pop();
        }

        int border = selected ? opaque(style.iconBorderColor()) : NEUTRAL_BORDER;
        strokeRounded(context, x, y, right, bottom, CORNER_RADIUS,
                selected ? 2 : 1, border);
    }

    /** Drops the decoded blurhash textures; call on disconnect. */
    public static void clear() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client != null) {
            TextureManager textures = client.getTextureManager();
            for (Identifier id : BLURHASH_TEXTURES.values()) {
                textures.destroyTexture(id);
            }
        }
        BLURHASH_TEXTURES.clear();
    }

    private static void drawIcon(DrawContext context, int x, int y, int size, Style style) {
        if (style.iconTexture() != null) {
            context.drawTexture(style.iconTexture(), x, y, 0.0f, 0.0f, size, size, size, size);
        } else {
            fillRounded(context, x, y, x + size, y + size, PLACEHOLDER_FILL, 4);
            strokeRounded(context, x, y, x + size, y + size, 4, 1, PLACEHOLDER_BORDER);
        }
        int border = opaque(style.iconBorderColor());
        strokeRounded(context, x, y, x + size, y + size, 4, ICON_BORDER, border);
    }

    /**
     * Draws the background inside the rounded outline. Returns false when neither a
     * background texture nor a decodable blurhash exists, in which case the fallback fill
     * already covers the card.
     */
    private static boolean drawCardImage(DrawContext context, int x, int y,
                                         int width, int height, Style style) {
        if (style.backgroundTexture() != null) {
            drawRoundedTexture(context, style.backgroundTexture(), x, y, width, height);
            return true;
        }
        Identifier blurhash = blurhashTexture(style.blurhash());
        if (blurhash != null) {
            drawRoundedTexture(context, blurhash, x, y, width, height);
            return true;
        }
        return false;
    }

    /**
     * Draws a texture clipped to a rounded rectangle. The texture is stretched over the
     * whole card once per corner row (scissor only), so the corner pixels cannot spill.
     */
    private static void drawRoundedTexture(DrawContext context, Identifier texture,
                                          int x, int y, int width, int height) {
        int radius = Math.min(CORNER_RADIUS, Math.min(width, height) / 2);
        if (radius <= 0) {
            context.drawTexture(texture, x, y, 0.0f, 0.0f, width, height, width, height);
            return;
        }
        for (int row = 0; row < radius; row++) {
            int inset = cornerInset(radius, row);
            drawTextureRow(context, texture, x, y, width, height, y + row, inset);
        }
        int middleTop = y + radius;
        int middleBottom = y + height - radius;
        if (middleBottom > middleTop) {
            context.enableScissor(x, middleTop, x + width, middleBottom);
            context.drawTexture(texture, x, y, 0.0f, 0.0f, width, height, width, height);
            context.disableScissor();
        }
        for (int row = 0; row < radius; row++) {
            int inset = cornerInset(radius, radius - 1 - row);
            drawTextureRow(context, texture, x, y, width, height,
                    y + height - radius + row, inset);
        }
    }

    private static void drawTextureRow(DrawContext context, Identifier texture,
                                       int x, int y, int width, int height,
                                       int rowY, int inset) {
        if (width - inset * 2 <= 0) {
            return;
        }
        context.enableScissor(x + inset, rowY, x + width - inset, rowY + 1);
        context.drawTexture(texture, x, y, 0.0f, 0.0f, width, height, width, height);
        context.disableScissor();
    }

    /** Decodes a blurhash into a small ARGB texture once per distinct hash. */
    private static Identifier blurhashTexture(String blurhash) {
        if (blurhash == null || blurhash.isBlank()) {
            return null;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null) {
            return null;
        }
        TextureManager textures = client.getTextureManager();
        Identifier cached = BLURHASH_TEXTURES.get(blurhash);
        if (cached != null) {
            if (textures.getTexture(cached) != null) {
                return cached;
            }
            BLURHASH_TEXTURES.remove(blurhash);
        }

        NativeImage image = null;
        try {
            int[] pixels = Blurhash.decode(blurhash, BLURHASH_WIDTH, BLURHASH_HEIGHT);
            image = new NativeImage(BLURHASH_WIDTH, BLURHASH_HEIGHT, false);
            for (int py = 0; py < BLURHASH_HEIGHT; py++) {
                for (int px = 0; px < BLURHASH_WIDTH; px++) {
                    image.setColor(px, py,
                            ColorHelper.Abgr.toAbgr(pixels[py * BLURHASH_WIDTH + px]));
                }
            }
            NativeImageBackedTexture texture = new NativeImageBackedTexture(image);
            image = null;
            Identifier id = Identifier.of(WatheUtils.MOD_ID,
                    "map_card_blurhash/" + NEXT_TEXTURE_ID.incrementAndGet());
            try {
                textures.registerTexture(id, texture);
                texture.upload();
            } catch (RuntimeException e) {
                texture.close();
                throw e;
            }
            BLURHASH_TEXTURES.put(blurhash, id);
            return id;
        } catch (RuntimeException e) {
            if (image != null) {
                image.close();
            }
            WatheUtils.LOGGER.warn("Could not decode a map blurhash preview", e);
            return null;
        }
    }

    private static void fillRounded(DrawContext context, int x1, int y1, int x2, int y2,
                                    int color, int radius) {
        fillRounded(context, x1, y1, x2, y2, color, radius, radius);
    }

    /**
     * Fills a rectangle whose corners are pixelated quarter circles. The two radii are
     * the top and bottom ones, so a strip can round only its bottom edge.
     */
    private static void fillRounded(DrawContext context, int x1, int y1, int x2, int y2,
                                    int color, int topRadius, int bottomRadius) {
        int width = x2 - x1;
        int height = y2 - y1;
        if (width <= 0 || height <= 0) {
            return;
        }
        int top = Math.min(Math.max(0, topRadius), Math.min(width, height) / 2);
        int bottom = Math.min(Math.max(0, bottomRadius), Math.min(width, height) / 2);
        for (int row = 0; row < top; row++) {
            int inset = cornerInset(top, row);
            context.fill(x1 + inset, y1 + row, x2 - inset, y1 + row + 1, color);
        }
        int middleTop = y1 + top;
        int middleBottom = y2 - bottom;
        if (middleBottom > middleTop) {
            context.fill(x1, middleTop, x2, middleBottom, color);
        }
        for (int row = 0; row < bottom; row++) {
            int inset = cornerInset(bottom, row);
            int rowY = y2 - 1 - row;
            context.fill(x1 + inset, rowY, x2 - inset, rowY + 1, color);
        }
    }

    /** Draws a rounded outline; the interior is left untouched. */
    private static void strokeRounded(DrawContext context, int x1, int y1, int x2, int y2,
                                      int radius, int thickness, int color) {
        int width = x2 - x1;
        int height = y2 - y1;
        if (width <= 0 || height <= 0 || thickness <= 0) {
            return;
        }
        int r = Math.min(Math.max(0, radius), Math.min(width, height) / 2);
        int t = Math.min(thickness, Math.max(1, Math.min(width, height) / 2));
        for (int row = 0; row < height; row++) {
            int inset = 0;
            if (row < r) {
                inset = Math.max(inset, cornerInset(r, row));
            }
            int fromBottom = height - 1 - row;
            if (fromBottom < r) {
                inset = Math.max(inset, cornerInset(r, fromBottom));
            }
            int left = x1 + inset;
            int right = x2 - inset;
            if (row < t || fromBottom < t) {
                // The rounded cap is filled so the corners read as a continuous 2px line.
                context.fill(left, y1 + row, right, y1 + row + 1, color);
            } else {
                context.fill(left, y1 + row, left + t, y1 + row + 1, color);
                context.fill(right - t, y1 + row, right, y1 + row + 1, color);
            }
        }
    }

    /** Horizontal inset of a pixelated quarter circle at {@code row} from its flat edge. */
    private static int cornerInset(int radius, int row) {
        if (radius <= 0) {
            return 0;
        }
        double dy = radius - row - 0.5;
        double span = Math.sqrt(Math.max(0.0, (double) radius * radius - dy * dy));
        return Math.max(0, radius - (int) Math.round(span));
    }

    private static int opaque(int argb) {
        return (argb & 0xFF000000) == 0 ? argb | 0xFF000000 : argb;
    }

    private static String fallback(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }
}
