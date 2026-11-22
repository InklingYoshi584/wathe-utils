package online.inklingyoshi.wathe_utils.editor;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import online.inklingyoshi.wathe_utils.network.EditorNetwork;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Server-side two-corner selection state for the map editor wand, one selection per
 * player. State lives only in memory: it is discarded when the player disconnects and
 * when the server stops.
 *
 * <p>All methods are expected to run on the server thread. {@link #register()} registers
 * the cleanup hooks and must be called once from the common initializer, before any
 * selection is made.
 */
public final class EditorSelection {

    /** Maximum distance, in blocks, that the wand resolves a looked-at block from. */
    public static final double MAX_RAYCAST_DISTANCE = 64.0;

    private static final Map<UUID, Selection> SELECTIONS = new HashMap<>();
    private static boolean registered;

    private EditorSelection() {
    }

    /**
     * One player's two corners. Either corner may be absent until the player clicks it.
     */
    public record Selection(BlockPos pos1, BlockPos pos2) {
        public static final Selection EMPTY = new Selection(null, null);

        public boolean isComplete() {
            return pos1 != null && pos2 != null;
        }

        /** Minimum corner of the selection, or empty until both corners are set. */
        public Optional<BlockPos> min() {
            return isComplete() ? Optional.of(BlockPos.min(pos1, pos2)) : Optional.empty();
        }

        /** Maximum corner of the selection, or empty until both corners are set. */
        public Optional<BlockPos> max() {
            return isComplete() ? Optional.of(BlockPos.max(pos1, pos2)) : Optional.empty();
        }

        /**
         * Continuous bounds of the selection, with the maximum edges one block past the
         * last selected block. Empty until both corners are set.
         */
        public Optional<Box> box() {
            Optional<BlockPos> min = min();
            Optional<BlockPos> max = max();
            if (min.isEmpty() || max.isEmpty()) return Optional.empty();
            BlockPos lo = min.get();
            BlockPos hi = max.get();
            return Optional.of(new Box(
                    lo.getX(), lo.getY(), lo.getZ(),
                    hi.getX() + 1.0, hi.getY() + 1.0, hi.getZ() + 1.0));
        }

        /** True when the block position lies within the selection's block bounds. */
        public boolean contains(BlockPos pos) {
            if (!isComplete() || pos == null) return false;
            BlockPos lo = BlockPos.min(pos1, pos2);
            BlockPos hi = BlockPos.max(pos1, pos2);
            return pos.getX() >= lo.getX() && pos.getX() <= hi.getX()
                    && pos.getY() >= lo.getY() && pos.getY() <= hi.getY()
                    && pos.getZ() >= lo.getZ() && pos.getZ() <= hi.getZ();
        }

        /**
         * Number of blocks in the selection, or 0 until both corners are set. Selections
         * whose volume does not fit in a long saturate at {@link Long#MAX_VALUE}.
         */
        public long volume() {
            Optional<BlockPos> min = min();
            Optional<BlockPos> max = max();
            if (min.isEmpty() || max.isEmpty()) return 0L;
            long dx = (long) max.get().getX() - min.get().getX() + 1L;
            long dy = (long) max.get().getY() - min.get().getY() + 1L;
            long dz = (long) max.get().getZ() - min.get().getZ() + 1L;
            try {
                return Math.multiplyExact(Math.multiplyExact(dx, dy), dz);
            } catch (ArithmeticException e) {
                return Long.MAX_VALUE;
            }
        }

        public Selection withPos1(BlockPos pos) {
            return new Selection(pos, pos2);
        }

        public Selection withPos2(BlockPos pos) {
            return new Selection(pos1, pos);
        }

        /**
         * Human-readable summary for chat and logs: both corners once set, followed by
         * the selection's size and block count when the selection is complete.
         */
        public String describe() {
            if (pos1 == null && pos2 == null) return "no corners set";
            StringBuilder out = new StringBuilder();
            appendCorner(out, "A", pos1);
            appendCorner(out, "B", pos2);
            if (!isComplete()) {
                out.append(" (other corner still needed)");
                return out.toString();
            }
            BlockPos min = BlockPos.min(pos1, pos2);
            BlockPos max = BlockPos.max(pos1, pos2);
            long dx = (long) max.getX() - min.getX() + 1L;
            long dy = (long) max.getY() - min.getY() + 1L;
            long dz = (long) max.getZ() - min.getZ() + 1L;
            out.append("; size ").append(dx).append('x').append(dy).append('x').append(dz);
            out.append(", ").append(volume()).append(" blocks");
            return out.toString();
        }

        private static void appendCorner(StringBuilder out, String name, BlockPos pos) {
            if (pos == null) return;
            if (out.length() > 0) out.append(", ");
            out.append(name).append("=(")
                    .append(pos.getX()).append(", ")
                    .append(pos.getY()).append(", ")
                    .append(pos.getZ()).append(')');
        }
    }

    /**
     * Registers the disconnect and server-stop cleanup hooks. Calling this more than once
     * is a no-op.
     */
    public static void register() {
        if (registered) return;
        registered = true;
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            clear(handler.player);
            EditorAnchors.clear(handler.player);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            clearAll();
            EditorAnchors.clearAll();
        });
    }

    /** The player's current selection, never null. */
    public static Selection get(ServerPlayerEntity player) {
        return SELECTIONS.getOrDefault(player.getUuid(), Selection.EMPTY);
    }

    public static Optional<BlockPos> pos1(ServerPlayerEntity player) {
        return Optional.ofNullable(get(player).pos1());
    }

    public static Optional<BlockPos> pos2(ServerPlayerEntity player) {
        return Optional.ofNullable(get(player).pos2());
    }

    /** Sets corner A and returns the updated selection. */
    public static Selection setPos1(ServerPlayerEntity player, BlockPos pos) {
        Selection updated = get(player).withPos1(pos.toImmutable());
        SELECTIONS.put(player.getUuid(), updated);
        EditorNetwork.sendSelection(player, updated.pos1(), updated.pos2());
        return updated;
    }

    /** Sets corner B and returns the updated selection. */
    public static Selection setPos2(ServerPlayerEntity player, BlockPos pos) {
        Selection updated = get(player).withPos2(pos.toImmutable());
        SELECTIONS.put(player.getUuid(), updated);
        EditorNetwork.sendSelection(player, updated.pos1(), updated.pos2());
        return updated;
    }

    /**
     * Resolves the block the player is looking at within {@link #MAX_RAYCAST_DISTANCE}
     * blocks and stores it as one corner. Used for air clicks, which carry no block hit
     * result of their own.
     *
     * @return the selected block, or empty when the player looks at nothing in range
     */
    public static Optional<BlockPos> selectFromLook(ServerPlayerEntity player, boolean firstCorner) {
        Optional<BlockPos> target = raycastTarget(player);
        if (target.isEmpty()) return Optional.empty();
        if (firstCorner) {
            setPos1(player, target.get());
        } else {
            setPos2(player, target.get());
        }
        return target;
    }

    /** Resolves the block the player is looking at within {@link #MAX_RAYCAST_DISTANCE}. */
    public static Optional<BlockPos> raycastTarget(ServerPlayerEntity player) {
        return raycastTarget(player, MAX_RAYCAST_DISTANCE);
    }

    /**
     * Resolves the block the player is looking at within {@code maxDistance} blocks.
     * Fluids are passed through so a selection can reach the floor under water.
     * Distances are clamped to the range (0, {@link #MAX_RAYCAST_DISTANCE}].
     */
    public static Optional<BlockPos> raycastTarget(ServerPlayerEntity player, double maxDistance) {
        if (!(maxDistance > 0.0)) return Optional.empty();
        double distance = Math.min(maxDistance, MAX_RAYCAST_DISTANCE);
        HitResult hit = player.raycast(distance, 1.0F, false);
        if (hit.getType() != HitResult.Type.BLOCK) return Optional.empty();
        return Optional.of(((BlockHitResult) hit).getBlockPos().toImmutable());
    }

    /** Drops the player's selection. */
    public static void clear(ServerPlayerEntity player) {
        SELECTIONS.remove(player.getUuid());
    }

    /** Drops every selection; called when the server stops. */
    public static void clearAll() {
        SELECTIONS.clear();
    }
}
