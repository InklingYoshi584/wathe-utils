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
import online.inklingyoshi.wathe_utils.editor.EditorSelection;

import java.util.Optional;

/**
 * Two-corner selection wand. Left-clicking a block sets corner A, right-clicking a block
 * sets corner B, and right-clicking air resolves corner B by raycast. Sneak-right-clicking
 * a map editor block is forwarded to the block (the editor-screen shortcut); sneak-right-
 * clicking elsewhere still explains that the legacy save gesture is not wired.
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
            // handle its own use instead of setting corner B.
            if (context.getWorld().getBlockState(context.getBlockPos()).isOf(EditorContent.MAP_EDITOR_BLOCK)) {
                return ActionResult.PASS;
            }
            if (!context.getWorld().isClient && player instanceof ServerPlayerEntity serverPlayer) {
                sendSaveNotReady(serverPlayer);
            }
            return ActionResult.SUCCESS;
        }
        if (!context.getWorld().isClient && player instanceof ServerPlayerEntity serverPlayer) {
            EditorSelection.setPos2(serverPlayer, context.getBlockPos());
            sendCornerSummary(serverPlayer, "B");
        }
        return ActionResult.SUCCESS;
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (user.isSneaking()) {
            if (!world.isClient && user instanceof ServerPlayerEntity serverPlayer) {
                sendSaveNotReady(serverPlayer);
            }
            return TypedActionResult.success(stack);
        }
        if (!world.isClient && user instanceof ServerPlayerEntity serverPlayer) {
            Optional<BlockPos> target = EditorSelection.selectFromLook(serverPlayer, false);
            if (target.isPresent()) {
                sendCornerSummary(serverPlayer, "B");
            } else {
                serverPlayer.sendMessage(
                        Text.literal("No block within " + (int) EditorSelection.MAX_RAYCAST_DISTANCE + " blocks.")
                                .formatted(Formatting.RED),
                        false);
            }
        }
        return TypedActionResult.success(stack);
    }

    /**
     * Attacks on blocks are cancelled while the wand is held, so left-click selects corner
     * A instead of starting to break the block. Registered by {@link EditorContent}.
     */
    public static ActionResult onAttackBlock(PlayerEntity player, World world, Hand hand, BlockPos pos, Direction direction) {
        if (hand != Hand.MAIN_HAND) return ActionResult.PASS;
        if (!player.getStackInHand(hand).isOf(EditorContent.EDITOR_WAND)) return ActionResult.PASS;
        if (!world.isClient && player instanceof ServerPlayerEntity serverPlayer) {
            EditorSelection.setPos1(serverPlayer, pos);
            sendCornerSummary(serverPlayer, "A");
        }
        return ActionResult.SUCCESS;
    }

    private static void sendCornerSummary(ServerPlayerEntity player, String corner) {
        EditorSelection.Selection selection = EditorSelection.get(player);
        player.sendMessage(
                Text.literal("Corner " + corner + " set: " + selection.describe()).formatted(Formatting.AQUA),
                false);
    }

    private static void sendSaveNotReady(ServerPlayerEntity player) {
        player.sendMessage(
                Text.literal("Save-block handling is not available yet; use the map editor block or commands for now.")
                        .formatted(Formatting.YELLOW),
                false);
    }
}
