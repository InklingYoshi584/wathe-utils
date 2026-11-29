package online.inklingyoshi.wathe_utils.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.doctor4t.wathe.client.gui.RoundTextRenderer;
import online.inklingyoshi.wathe_utils.client.LobbyClientState;

/**
 * Wathe's round-end banner starts a 120-tick window and plays the win or lose piano on its
 * first tick. The lobby restarts about ten seconds after a round, so that window can land in
 * the next warmup and the jingle plays over a round that has only just begun. The banner is
 * refused while the lobby is pasting, warming up or starting; it still shows in the lobby.
 */
@Mixin(RoundTextRenderer.class)
public abstract class RoundTextEndMixin {

    @Inject(method = "startEnd", at = @At("HEAD"), cancellable = true)
    private static void watheUtils$skipEndDuringWarmup(CallbackInfo ci) {
        String phase = LobbyClientState.phase();
        if ("PASTING".equals(phase) || "WARMUP".equals(phase) || "STARTING".equals(phase)) {
            ci.cancel();
        }
    }
}
