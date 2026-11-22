package online.inklingyoshi.wathe_utils.client;

import net.minecraft.util.math.BlockPos;

/** Client mirror of the server-side wand selection, used to draw the outline. */
public final class ClientSelectionState {
    private static volatile BlockPos a;
    private static volatile BlockPos b;

    private ClientSelectionState() {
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
    }
}
