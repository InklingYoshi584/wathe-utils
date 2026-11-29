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

    /**
     * The wheel models turn with the train's speed and clock, both of which are world state:
     * without this the parked train in the lobby spins its wheels during somebody else's
     * round. A player who is not on the train sees them standing still.
     */
    @Inject(method = "getSpeed", at = @At("HEAD"), cancellable = true)
    private void watheUtils$stillWheelsOutsideRound(CallbackInfoReturnable<Integer> cir) {
        if (!RoundMembership.onTheTrain()) {
            cir.setReturnValue(0);
        }
    }

    @Inject(method = "getTime", at = @At("HEAD"), cancellable = true)
    private void watheUtils$noWheelClockOutsideRound(CallbackInfoReturnable<Float> cir) {
        if (!RoundMembership.onTheTrain()) {
            cir.setReturnValue(0.0F);
        }
    }
}
