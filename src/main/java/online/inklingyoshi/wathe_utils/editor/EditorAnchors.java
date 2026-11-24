package online.inklingyoshi.wathe_utils.editor;

import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.network.EditorNetwork;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Wand modes and the anchors they collect. The wand's selection mode sets the two selection
 * corners; sneak-right-click cycles through arrival and spectator modes, where left-click
 * records an arrival point (several allowed, spread evenly at round start) or the spectator
 * point on top of the clicked block. All state is server-side and dropped when the player
 * disconnects.
 */
public final class EditorAnchors {

    public enum Mode {
        SELECT,
        ARRIVAL,
        SPECTATOR
    }

    private static final Map<UUID, Mode> MODES = new HashMap<>();
    private static final Map<UUID, List<BlockPos>> ARRIVALS = new HashMap<>();
    private static final Map<UUID, BlockPos> SPECTATORS = new HashMap<>();

    private EditorAnchors() {
    }

    public static Mode mode(ServerPlayerEntity player) {
        return MODES.getOrDefault(player.getUuid(), Mode.SELECT);
    }

    public static Mode cycle(ServerPlayerEntity player) {
        Mode next = switch (mode(player)) {
            case SELECT -> Mode.ARRIVAL;
            case ARRIVAL -> Mode.SPECTATOR;
            case SPECTATOR -> Mode.SELECT;
        };
        MODES.put(player.getUuid(), next);
        sync(player);
        return next;
    }

    /**
     * Records an arrival point once. Holding left-click repeats the attack packet every tick,
     * so a repeated click on the same block must not add the same point again.
     *
     * @return true when the point was new
     */
    public static boolean addArrival(ServerPlayerEntity player, BlockPos pos) {
        List<BlockPos> points = ARRIVALS.computeIfAbsent(player.getUuid(), key -> new ArrayList<>());
        BlockPos immutable = pos.toImmutable();
        if (points.contains(immutable)) return false;
        points.add(immutable);
        sync(player);
        return true;
    }

    public static List<BlockPos> arrivals(ServerPlayerEntity player) {
        return List.copyOf(ARRIVALS.getOrDefault(player.getUuid(), List.of()));
    }

    public static void clearArrivals(ServerPlayerEntity player) {
        ARRIVALS.remove(player.getUuid());
        sync(player);
    }

    public static void setSpectator(ServerPlayerEntity player, BlockPos pos) {
        SPECTATORS.put(player.getUuid(), pos.toImmutable());
        sync(player);
    }

    public static BlockPos spectator(ServerPlayerEntity player) {
        return SPECTATORS.get(player.getUuid());
    }

    /** Sends the current anchors and mode to the client so the markers and tooltip stay in step. */
    private static void sync(ServerPlayerEntity player) {
        EditorNetwork.sendAnchors(player, arrivals(player), spectator(player),
                mode(player).name().toLowerCase(Locale.ROOT));
    }

    public static void clear(ServerPlayerEntity player) {
        MODES.remove(player.getUuid());
        ARRIVALS.remove(player.getUuid());
        SPECTATORS.remove(player.getUuid());
    }

    public static void clearAll() {
        MODES.clear();
        ARRIVALS.clear();
        SPECTATORS.clear();
    }
}
