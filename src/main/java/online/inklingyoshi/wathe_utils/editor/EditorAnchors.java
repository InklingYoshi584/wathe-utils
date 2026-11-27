package online.inklingyoshi.wathe_utils.editor;

import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.block.entity.MapEditorBlockEntity;
import online.inklingyoshi.wathe_utils.network.EditorNetwork;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Wand modes and the anchors they collect. The wand's selection mode sets the two selection
 * corners; sneak-right-click cycles through arrival and spectator modes, where left-click
 * records an arrival point (several allowed, spread evenly at round start) or the spectator
 * point on top of the clicked block.
 *
 * <p>The anchors belong to the editor block the wand is bound to, so they persist with the
 * map document. Only the wand mode is per player and in memory, dropped when the player
 * disconnects.
 */
public final class EditorAnchors {

    public enum Mode {
        SELECT,
        ARRIVAL,
        SPECTATOR
    }

    private static final Map<UUID, Mode> MODES = new HashMap<>();

    /**
     * A repeat attack this soon after the previous one on the same block is the held button
     * repeating every tick, not a new click. A real second click has to release first, so it
     * always leaves a gap of at least three ticks.
     */
    private static final long HOLD_GAP_TICKS = 2L;

    private record LastToggle(BlockPos pos, long tick) {
    }

    private static final Map<UUID, LastToggle> LAST_TOGGLE = new HashMap<>();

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
     * Adds the arrival point on top of {@code pos}, or removes it when it is already there.
     * Holding left-click repeats the attack packet every tick; those repeats only refresh the
     * stamp, so the point toggles once per real click instead of flickering.
     *
     * @return empty when the wand is unbound or the attack is a held repeat; otherwise
     *         true when the point was added and false when it was removed
     */
    public static Optional<Boolean> toggleArrival(ServerPlayerEntity player, BlockPos pos) {
        Optional<MapEditorBlockEntity> bound = EditorSelection.boundEditor(player);
        if (bound.isEmpty()) return Optional.empty();
        BlockPos immutable = pos.toImmutable();
        long now = player.getServerWorld().getTime();
        LastToggle last = LAST_TOGGLE.get(player.getUuid());
        if (last != null && last.pos().equals(immutable)
                && now - last.tick() <= HOLD_GAP_TICKS) {
            // Still the same held button: push the stamp forward so the gap never grows
            // while it is held, and leave the point alone.
            LAST_TOGGLE.put(player.getUuid(), new LastToggle(immutable, now));
            return Optional.empty();
        }
        LAST_TOGGLE.put(player.getUuid(), new LastToggle(immutable, now));
        MapEditorBlockEntity editor = bound.get();
        List<BlockPos> points = new ArrayList<>(editor.arrivals());
        boolean added;
        if (points.remove(immutable)) {
            added = false;
        } else {
            points.add(immutable);
            added = true;
        }
        editor.setArrivals(points);
        sync(player);
        return Optional.of(added);
    }

    public static List<BlockPos> arrivals(ServerPlayerEntity player) {
        return EditorSelection.boundEditor(player)
                .map(MapEditorBlockEntity::arrivals)
                .orElse(List.of());
    }

    public static void clearArrivals(ServerPlayerEntity player) {
        EditorSelection.boundEditor(player).ifPresent(editor -> editor.setArrivals(List.of()));
        sync(player);
    }

    public static void setSpectator(ServerPlayerEntity player, BlockPos pos) {
        EditorSelection.boundEditor(player).ifPresent(editor -> editor.setSpectatorPos(pos));
        sync(player);
    }

    public static BlockPos spectator(ServerPlayerEntity player) {
        return EditorSelection.boundEditor(player)
                .map(MapEditorBlockEntity::spectatorPos)
                .orElse(null);
    }

    /** Sends the current anchors and mode to the client so the markers and tooltip stay in step. */
    private static void sync(ServerPlayerEntity player) {
        EditorNetwork.sendAnchors(player, arrivals(player), spectator(player),
                mode(player).name().toLowerCase(Locale.ROOT));
    }

    public static void clear(ServerPlayerEntity player) {
        MODES.remove(player.getUuid());
        LAST_TOGGLE.remove(player.getUuid());
    }

    public static void clearAll() {
        MODES.clear();
        LAST_TOGGLE.clear();
    }
}
