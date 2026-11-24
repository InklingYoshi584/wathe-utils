package online.inklingyoshi.wathe_utils.client;

import net.minecraft.util.math.BlockPos;

import java.util.List;

/**
 * Client mirror of the server-side wand anchors and mode, used to draw arrival and spectator
 * markers and to label the wand tooltip.
 */
public final class ClientAnchorsState {
    private static volatile List<BlockPos> arrivals = List.of();
    private static volatile BlockPos spectator;
    private static volatile String mode = "select";

    private ClientAnchorsState() {
    }

    public static void accept(boolean hasSpectator, BlockPos pos, List<BlockPos> points,
                              String mode) {
        spectator = hasSpectator ? pos : null;
        arrivals = List.copyOf(points);
        ClientAnchorsState.mode = mode == null ? "select" : mode;
    }

    public static List<BlockPos> arrivals() {
        return arrivals;
    }

    public static BlockPos spectator() {
        return spectator;
    }

    /**
     * The lowercase mode name sent by the server: {@code selection}, {@code arrival} or
     * {@code spectator}.
     */
    public static String mode() {
        return mode;
    }

    public static void clear() {
        arrivals = List.of();
        spectator = null;
        mode = "select";
    }
}
