package online.inklingyoshi.wathe_utils.client;

import net.minecraft.util.math.BlockPos;

/**
 * Client mirror of the server-side wand selection and of the armed editor paste, used to
 * draw the outlines. The paste preview is independent of the wand: it outlives the editor
 * screen, so the footprint stays visible while the player reopens the editor to confirm.
 */
public final class ClientSelectionState {
    private static volatile BlockPos a;
    private static volatile BlockPos b;
    private static volatile BlockPos pastePreviewPos;
    private static volatile BlockPos pastePreviewMin;
    private static volatile BlockPos pastePreviewMax;

    private ClientSelectionState() {
    }

    /** Stores the armed paste's editor position and inclusive footprint corners. */
    public static void setPastePreview(BlockPos pos, BlockPos min, BlockPos max) {
        if (pos == null || min == null || max == null) {
            clearPastePreview();
            return;
        }
        pastePreviewPos = pos.toImmutable();
        pastePreviewMin = min.toImmutable();
        pastePreviewMax = max.toImmutable();
    }

    public static void clearPastePreview() {
        pastePreviewPos = null;
        pastePreviewMin = null;
        pastePreviewMax = null;
    }

    /** True when the preview belongs to the editor at {@code pos}. */
    public static boolean hasPastePreview(BlockPos pos) {
        return pos != null && pos.equals(pastePreviewPos);
    }

    public static BlockPos pastePreviewMin() {
        return pastePreviewMin;
    }

    public static BlockPos pastePreviewMax() {
        return pastePreviewMax;
    }

    public static void accept(boolean hasA, BlockPos posA, boolean hasB, BlockPos posB) {
        a = hasA ? posA : null;
        b = hasB ? posB : null;
    }

    public static BlockPos a() {
        return a;
    }

    public static BlockPos b() {
        return b;
    }

    public static void clear() {
        a = null;
        b = null;
        clearPastePreview();
    }
}
