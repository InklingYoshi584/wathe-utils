package online.inklingyoshi.wathe_utils.mixin;

import dev.doctor4t.wathe.game.GameFunctions;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;
import online.inklingyoshi.wathe_utils.client.LobbyClientState;
import online.inklingyoshi.wathe_utils.network.PhaseS2CPayload;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The server-side counterpart reads the resident set, which only exists on the server; on a
 * client that set is always empty, so a player who went back to the lobby was still counted as
 * alive by every client-side check (Wathe's own HUD, restrictions and aim helpers). The phase
 * snapshot carries the same answer for the local player, so the client uses that instead.
 */
@Mixin(GameFunctions.class)
public abstract class GameFunctionsClientMixin {

    @Inject(method = "isPlayerAliveAndSurvival", at = @At("HEAD"), cancellable = true)
    private static void watheUtils$outOfRoundMeansNotAlive(PlayerEntity player,
            CallbackInfoReturnable<Boolean> cir) {
        if (watheUtils$isOutOfRoundSelf(player)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "isPlayerEliminated", at = @At("HEAD"), cancellable = true)
    private static void watheUtils$outOfRoundMeansEliminated(PlayerEntity player,
            CallbackInfoReturnable<Boolean> cir) {
        if (watheUtils$isOutOfRoundSelf(player)) {
            cir.setReturnValue(true);
        }
    }

    /**
     * The snapshot only describes the local player, so answering for anybody else would claim
     * that every other player is out of the round.
     */
    private static boolean watheUtils$isOutOfRoundSelf(PlayerEntity player) {
        if (player == null) return false;
        if (player != MinecraftClient.getInstance().player) return false;
        PhaseS2CPayload phase = LobbyClientState.phaseSnapshot();
        return phase != null && !phase.inRound();
    }
}
