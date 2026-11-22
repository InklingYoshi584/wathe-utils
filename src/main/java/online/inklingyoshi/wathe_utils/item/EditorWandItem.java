package online.inklingyoshi.wathe_utils.item;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;
import online.inklingyoshi.wathe_utils.EditorContent;
import online.inklingyoshi.wathe_utils.editor.EditorAnchors;
import online.inklingyoshi.wathe_utils.editor.EditorSelection;

import java.util.Optional;

/**
 * Selection and anchor wand. Sneak-right-click cycles the wand mode. Left-clicking applies the
 * current mode at the clicked block: corner A, an arrival point on top of the block, or the
 * spectator point on top of the block. In selection mode a right-click sets corner B.
 * Sneak-right-clicking a map editor block is forwarded to the block's screen.
 */
public class EditorWandItem extends Item {

    public EditorWandItem(Settings settings) {
        super(settings);
    }

    @Override
    public ActionResult useOnBlock(ItemUsageContext context) {
        PlayerEntity player = context.getPlayer();
        if (player == null) return ActionResult.PASS;
        if (player.isSneaking()) {
            // Sneak-right-clicking the save block is the screen shortcut; let the block
            // handle its own use instead of cycling the wand mode.
            if (context.getWorld().getBlockState(context.getBlockPos()).isOf(EditorContent.MAP_EDITOR_BLOCK)) {
                return ActionResult.PASS;
            }
            if (!context.getWorld().isClient && player instanceof ServerPlayerEntity serverPlayer) {
                sendMode(serverPlayer, EditorAnchors.cycle(serverPlayer));
            }
            return ActionResult.SUCCESS;
        }
        if (!context.getWorld().isClient && player instanceof ServerPlayerEntity serverPlayer) {
            applyAt(serverPlayer, context.getBlockPos());
        }
        return ActionResult.SUCCESS;
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (user.isSneaking()) {
            if (!world.isClient && user instanceof ServerPlayerEntity serverPlayer) {
                sendMode(serverPlayer, EditorAnchors.cycle(serverPlayer));
            }
            return TypedActionResult.success(stack);
        }
        if (!world.isClient && user instanceof ServerPlayerEntity serverPlayer) {
            Optional<BlockPos> target = EditorSelection.raycastTarget(serverPlayer);
            if (target.isPresent()) {
                applyAt(serverPlayer, target.get());
            } else {
                serverPlayer.sendMessage(
                        Text.literal("No block within " + (int) EditorSelection.MAX_RAYCAST_DISTANCE + " blocks.")
                                .formatted(Formatting.RED),
                        false);
            }
        }
        return TypedActionResult.success(stack);
    }

    private static void applyAt(ServerPlayerEntity player, BlockPos pos) {
        switch (EditorAnchors.mode(player)) {
            case ARRIVAL, SPECTATOR -> player.sendMessage(Text.literal(
                            "Left-click to set the " + (EditorAnchors.mode(player) == EditorAnchors.Mode.ARRIVAL
                                    ? "arrival point" : "spectator point") + " on top of a block.")
                    .formatted(Formatting.GRAY), true);
            case SELECT -> {
                EditorSelection.setPos2(player, pos);
                sendCornerSummary(player, "B");
            }
        }
    }

    private static void sendMode(ServerPlayerEntity player, EditorAnchors.Mode mode) {
        String label = switch (mode) {
            case SELECT -> "selection corners";
            case ARRIVAL -> "arrival points (" + EditorAnchors.arrivals(player).size() + ")";
            case SPECTATOR -> "spectator point";
        };
        player.sendMessage(Text.literal("Wand mode: " + label + " - left-click to apply")
                .formatted(Formatting.AQUA), true);
    }

    /**
     * Attacks on blocks are cancelled while the wand is held, so left-click applies the current
     * mode instead of starting to break the block. Registered by {@link EditorContent}.
     *
     * <p>Arrival and spectator points are stored one block above the clicked block so a player
     * teleported there stands on its top face.
     */
    public static ActionResult onAttackBlock(PlayerEntity player, World world, Hand hand, BlockPos pos, Direction direction) {
        // Only the wand takes over left-click; every other held item keeps vanilla breaking.
        if (!player.getStackInHand(hand).isOf(EditorContent.EDITOR_WAND)) {
            return ActionResult.PASS;
        }
        if (world.isClient) {
            // FAIL on the client would suppress the attack packet entirely; SUCCESS sends it
            // to the server (the server then sees the same callback and cancels breaking).
            return ActionResult.SUCCESS;
        }
        if (!(player instanceof ServerPlayerEntity serverPlayer)) {
            return ActionResult.PASS;
        }
        BlockPos top = pos.up();
        switch (EditorAnchors.mode(serverPlayer)) {
            case SELECT -> {
                // Holding left-click repeats this every tick; only report a real change.
                if (EditorSelection.pos1(serverPlayer).filter(pos::equals).isEmpty()) {
                    EditorSelection.setPos1(serverPlayer, pos);
                    sendCornerSummary(serverPlayer, "A");
                }
            }
            case ARRIVAL -> {
                if (EditorAnchors.addArrival(serverPlayer, top)) {
                    int count = EditorAnchors.arrivals(serverPlayer).size();
                    serverPlayer.sendMessage(Text.literal(
                                    "Arrival point " + count + " on top of " + format(pos) + ".")
                            .formatted(Formatting.AQUA), false);
                }
            }
            case SPECTATOR -> {
                if (!top.equals(EditorAnchors.spectator(serverPlayer))) {
                    EditorAnchors.setSpectator(serverPlayer, top);
                    serverPlayer.sendMessage(Text.literal(
                                    "Spectator point on top of " + format(pos) + ".")
                            .formatted(Formatting.AQUA), false);
                }
            }
        }
        return ActionResult.FAIL;
    }

    private static void sendCornerSummary(ServerPlayerEntity player, String corner) {
        EditorSelection.Selection selection = EditorSelection.get(player);
        Optional<BlockPos> first = Optional.ofNullable(selection.pos1());
        Optional<BlockPos> second = Optional.ofNullable(selection.pos2());
        Optional<BlockPos> present = first.isPresent() ? first : second;
        String text = "Corner " + corner + " set" + (first.isPresent() && second.isPresent()
                ? ": " + selection.describe()
                : present.map(pos -> " at " + format(pos)).orElse("."));
        player.sendMessage(Text.literal(text).formatted(Formatting.AQUA), false);
    }

    private static String format(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }
}
