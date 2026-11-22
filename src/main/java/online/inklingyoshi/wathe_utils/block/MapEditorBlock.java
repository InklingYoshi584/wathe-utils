package online.inklingyoshi.wathe_utils.block;

import com.mojang.serialization.MapCodec;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.BlockRenderType;
import net.minecraft.block.BlockState;
import net.minecraft.block.BlockWithEntity;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.block.entity.MapEditorBlockEntity;
import online.inklingyoshi.wathe_utils.editor.EditorSelection;
import online.inklingyoshi.wathe_utils.network.EditorNetwork;

/**
 * Placed by map authors as the save point. Modded ops get the client editor screen;
 * vanilla clients (and non-ops) keep the original chat fallback with the selection log
 * and command hint.
 */
public class MapEditorBlock extends BlockWithEntity {
    private static final MapCodec<MapEditorBlock> CODEC = createCodec(MapEditorBlock::new);

    public MapEditorBlock(AbstractBlock.Settings settings) {
        super(settings);
    }

    @Override
    protected MapCodec<? extends BlockWithEntity> getCodec() {
        return CODEC;
    }

    @Override
    protected BlockRenderType getRenderType(BlockState state) {
        return BlockRenderType.MODEL;
    }

    @Override
    public BlockEntity createBlockEntity(BlockPos pos, BlockState state) {
        return new MapEditorBlockEntity(pos, state);
    }

    @Override
    protected ActionResult onUse(BlockState state, World world, BlockPos pos, PlayerEntity player, BlockHitResult hit) {
        if (!world.isClient && player instanceof ServerPlayerEntity serverPlayer) {
            if (world.getBlockEntity(pos) instanceof MapEditorBlockEntity editor
                    && EditorNetwork.canOpenEditor(serverPlayer)) {
                EditorNetwork.openEditor(serverPlayer, editor);
                return ActionResult.SUCCESS;
            }
            EditorSelection.Selection selection = EditorSelection.get(serverPlayer);
            WatheUtils.LOGGER.info("Map editor block at {} used by {}; selection: {}",
                    pos, serverPlayer.getName().getString(), selection.describe());
            serverPlayer.sendMessage(
                    Text.literal("The save GUI is not available for this client; use the editor commands for now.")
                            .formatted(Formatting.YELLOW),
                    false);
        }
        return ActionResult.SUCCESS;
    }
}
