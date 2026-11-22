package online.inklingyoshi.wathe_utils.screen;

import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerFactory;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.block.entity.MapEditorBlockEntity;

/**
 * Opens the editor screen with the block position as Fabric's extended opening data, so
 * the client handler knows which block it represents before the state payload arrives.
 */
public record MapEditorScreenHandlerFactory(MapEditorBlockEntity editor)
        implements ExtendedScreenHandlerFactory<BlockPos> {

    @Override
    public BlockPos getScreenOpeningData(ServerPlayerEntity player) {
        return editor.getPos();
    }

    @Override
    public ScreenHandler createMenu(int syncId, PlayerInventory playerInventory, PlayerEntity player) {
        return new MapEditorScreenHandler(syncId, playerInventory, editor.getPos(), editor);
    }

    @Override
    public Text getDisplayName() {
        return Text.literal("Map Editor");
    }
}
