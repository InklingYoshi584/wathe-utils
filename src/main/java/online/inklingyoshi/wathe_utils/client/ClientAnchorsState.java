package online.inklingyoshi.wathe_utils.client;

import net.minecraft.util.math.BlockPos;

import java.util.List;

/** Client mirror of the server-side wand anchors, used to draw arrival and spectator markers. */
public final class ClientAnchorsState {
    private static volatile List<BlockPos> arrivals = List.of();
    private static volatile BlockPos spectator;

    private ClientAnchorsState() {
    }

    public static void accept(boolean hasSpectator, BlockPos pos, List<BlockPos> points) {
        spectator = hasSpectator ? pos : null;
        arrivals = List.copyOf(points);
    }

    public static List<BlockPos> arrivals() {
        return arrivals;
    }

    public static BlockPos spectator() {
        return spectator;
    }

    public static void clear() {
        arrivals = List.of();
        spectator = null;
    }
}
