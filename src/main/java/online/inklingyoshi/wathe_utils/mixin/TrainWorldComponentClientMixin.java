package online.inklingyoshi.wathe_utils.mixin;

import dev.doctor4t.wathe.cca.TrainWorldComponent;
import online.inklingyoshi.wathe_utils.client.RoundMembership;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Wathe's train fog and snow are world-wide: its renderer shortens the fog to 130 blocks and
 * spawns snowflakes for everybody, which swallows the lobby while a round runs. A player
 * outside the round is not on the train, so the client hides both effects for them.
 */
@Mixin(TrainWorldComponent.class)
public abstract class TrainWorldComponentClientMixin {

    @Inject(method = "isFoggy", at = @At("HEAD"), cancellable = true)
    private void watheUtils$hideFogOutsideRound(CallbackInfoReturnable<Boolean> cir) {
        if (!RoundMembership.onTheTrain()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "isSnowing", at = @At("HEAD"), cancellable = true)
    private void watheUtils$hideSnowOutsideRound(CallbackInfoReturnable<Boolean> cir) {
        if (!RoundMembership.onTheTrain()) {
            cir.setReturnValue(false);
        }
    }
}
