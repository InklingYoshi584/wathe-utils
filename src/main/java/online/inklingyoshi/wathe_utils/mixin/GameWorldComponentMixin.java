package online.inklingyoshi.wathe_utils.mixin;

import dev.doctor4t.wathe.cca.GameWorldComponent;
import online.inklingyoshi.wathe_utils.map.ServerMapManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Wathe's queued train reset belongs to its built-in map. Once one of our maps is staged,
 * the stage manager owns resets (it re-pastes); letting the train clone run would retry
 * "Clone positions not loaded" every tick in any world without Wathe's train.
 */
@Mixin(GameWorldComponent.class)
public abstract class GameWorldComponentMixin {

    @Inject(method = "queueMapReset", at = @At("HEAD"), cancellable = true)
    private void watheUtils$skipTrainResetForStagedMap(CallbackInfo ci) {
        if (ServerMapManager.get().currentMapId() != null) {
            ci.cancel();
        }
    }
}
