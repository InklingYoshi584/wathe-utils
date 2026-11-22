package online.inklingyoshi.wathe_utils.mixin;

import dev.doctor4t.wathe.game.GameFunctions;
import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.game.RoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Wathe's game start is the single choke point for rounds. Anything that is not the
 * round manager starting a pasted map must be refused, so an external caller (command,
 * block or another mod) cannot bypass the vote, paste and warmup sequence.
 */
@Mixin(GameFunctions.class)
public abstract class GameFunctionsStartMixin {

    @Inject(method = "startGame", at = @At("HEAD"), cancellable = true)
    private static void watheUtils$rejectExternalStart(CallbackInfo ci) {
        if (RoundManager.get().allowsExternalStart()) return;
        WatheUtils.LOGGER.info("Refused an external Wathe startGame call");
        ci.cancel();
    }
}
