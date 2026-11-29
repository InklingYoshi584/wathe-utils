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
 * flag. A staged map that locks its steel doors therefore has to refuse the use itself; a
 * moving train still goes through Wathe's own speed and event checks.
 */
@Mixin(TrainDoorBlock.class)
public abstract class TrainDoorBlockMixin {

    @Inject(method = "onUse", at = @At("HEAD"), cancellable = true)
    private void watheUtils$keepLockedSteelDoorsShut(BlockState state, World world, BlockPos pos,
            PlayerEntity player, BlockHitResult hit, CallbackInfoReturnable<ActionResult> cir) {
        if (world.isClient() || player == null || player.isCreative()) return;
        if (!ServerMapManager.get().steelDoorsLocked()) return;
        cir.setReturnValue(ActionResult.SUCCESS);
    }
}
