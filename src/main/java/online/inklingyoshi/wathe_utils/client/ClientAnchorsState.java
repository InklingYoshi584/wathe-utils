package online.inklingyoshi.wathe_utils.client;

import net.minecraft.util.math.BlockPos;

import java.util.List;

/**
 * Client mirror of the server-side wand anchors and mode, used to draw arrival markers and
 * to label the wand tooltip.
 */
public final class ClientAnchorsState {
    private static volatile List<BlockPos> arrivals = List.of();
    private static volatile String mode = "select";

    private ClientAnchorsState() {
    }

    public static void accept(List<BlockPos> points, String mode) {
        arrivals = List.copyOf(points);
        ClientAnchorsState.mode = mode == null ? "select" : mode;
    }

    public static List<BlockPos> arrivals() {
        return arrivals;
    }

    /**
     * The lowercase mode name sent by the server: {@code selection} or {@code arrival}.
     */
    public static String mode() {
        return mode;
    }

    public static void clear() {
        arrivals = List.of();
        mode = "select";
    }
}
