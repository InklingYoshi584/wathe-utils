package online.inklingyoshi.wathe_utils.mixin;

import dev.doctor4t.wathe.client.WatheClient;
import online.inklingyoshi.wathe_utils.client.RoundMembership;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While the train moves, Wathe's scenery renderer cancels vanilla terrain drawing and repaints
 * only the blocks within 160 blocks of the vehicle, and its sky and ambience follow the same
 * switch. A player who is not in the round sees an empty world where the lobby should be, so
 * the client reports the train as still for them and vanilla rendering runs untouched.
 */
@Mixin(WatheClient.class)
public abstract class WatheClientMixin {

    @Inject(method = "isTrainMoving", at = @At("HEAD"), cancellable = true)
    private static void watheUtils$stillTrainForBystanders(CallbackInfoReturnable<Boolean> cir) {
        if (!RoundMembership.onTheTrain()) {
            cir.setReturnValue(false);
        }
    }
}
