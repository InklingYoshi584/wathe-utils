package online.inklingyoshi.wathe_utils.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.doctor4t.wathe.game.GameFunctions;
import net.minecraft.server.network.ServerPlayerEntity;
import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.game.RoundManager;

/**
 * Wathe resets every player that stands inside the play area while no game is running: it
 * clears their inventory and puts them back on the map spawn, once every 20 ticks. A roster
 * staged on the map during the warmup is exactly that case, so the reset fires for the whole
 * warmup and reads as a teleport loop that also empties the inventory. The round manager owns
 * the roster in {@code WARMUP} and {@code STARTING}, so the reset is refused there and runs
 * normally in the lobby and during a running round.
 */
@Mixin(GameFunctions.class)
public abstract class GameFunctionsResetMixin {

    /** Players already reported for this warmup, so the one-per-second guard logs once. */
    private static final java.util.Set<java.util.UUID> REPORTED = new java.util.HashSet<>();

    @Inject(method = "resetPlayer", at = @At("HEAD"), cancellable = true)
    private static void watheUtils$keepStagedRoster(ServerPlayerEntity player, CallbackInfo ci) {
        if (!RoundManager.get().ownsStagedRoster()) {
            REPORTED.clear();
            return;
        }
        if (REPORTED.add(player.getUuid())) {
            WatheUtils.LOGGER.info("[DEBUG-pos] refused Wathe reset for {} during {}",
                    player.getName().getString(), RoundManager.get().phaseName());
        }
        ci.cancel();
    }
}
