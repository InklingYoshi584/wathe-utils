package online.inklingyoshi.wathe_utils.mixin;

import dev.doctor4t.wathe.game.GameFunctions;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Box;
import online.inklingyoshi.wathe_utils.LobbyContent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Wathe pulls every player without a role back into the play area while the train moves, which
 * undoes a returned-to-lobby teleport: the player is snapped straight back onto the train. A
 * role-less player (a spectator, or somebody who left the round) belongs in the lobby, so the
 * limiter skips them.
 */
@Mixin(GameFunctions.class)
public abstract class GameFunctionsLimitMixin {

    @Inject(method = "limitPlayerToBox", at = @At("HEAD"), cancellable = true)
    private static void watheUtils$leaveLobbyPlayersAlone(ServerPlayerEntity player, Box box,
            CallbackInfo ci) {
        if (player == null) return;
        if (!LobbyContent.isLivingParticipant(player)) {
            ci.cancel();
        }
    }
}
