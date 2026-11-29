package online.inklingyoshi.wathe_utils.mixin;

import dev.doctor4t.wathe.block.TrainDoorBlock;
import net.minecraft.block.BlockState;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import online.inklingyoshi.wathe_utils.map.ServerMapManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Wathe's steel door opens straight away while the train is still: its own use handler jumps
 * to the open call when the train speed is zero, without ever asking the door event or the jam
 * flag. A staged map that locks its steel doors on a still scene therefore has to refuse the
 * use itself. A moving train is left alone: Wathe's speed and event checks own that path, and
 * the event already refuses while the scene wants the doors shut.
 */
@Mixin(TrainDoorBlock.class)
public abstract class TrainDoorBlockMixin {

    @Inject(method = "onUse", at = @At("HEAD"), cancellable = true)
    private void watheUtils$keepLockedSteelDoorsShut(BlockState state, World world, BlockPos pos,
            PlayerEntity player, BlockHitResult hit, CallbackInfoReturnable<ActionResult> cir) {
        if (world.isClient() || player == null || player.isCreative()) return;
        if (!ServerMapManager.get().steelDoorsLocked()) return;
        // A moving train runs Wathe's own path (speed, then the door event); only the still
        // scene jumps straight to opening without asking anyone.
        if (ServerMapManager.get().isMovingScene()) return;
        // Wathe's lockpick is the way past a locked door; keep that escape hatch.
        if (player.getStackInHand(Hand.MAIN_HAND).isOf(
                dev.doctor4t.wathe.index.WatheItems.LOCKPICK)) return;
        // An open door must still be closable, otherwise the scene would weld it open.
        if (world.getBlockEntity(pos) instanceof dev.doctor4t.wathe.block_entity.DoorBlockEntity door
                && door.isOpen()) return;
        cir.setReturnValue(ActionResult.SUCCESS);
    }
}
