package online.inklingyoshi.wathe_utils.mixin;

import dev.doctor4t.wathe.game.GameFunctions;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.Box;
import online.inklingyoshi.wathe_utils.LobbyContent;
import online.inklingyoshi.wathe_utils.map.ServerMapManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Wathe pulls every player without a role back into the play area while the train moves, which
 * undoes a returned-to-lobby teleport: the player is snapped straight back onto the train. A
 * role-less player (a spectator, or somebody who left the round) belongs in the lobby, so the
 * limiter skips them.
 */
@Mixin(GameFunctions.class)
public abstract class GameFunctionsLimitMixin {

    /**
     * Wathe's round loop measures every player who is alive and not spectating: it pulls them
     * into the play area and, if they have no role, forces them back into spectator mode. A
     * player who asked for the lobby is not playing, so the round ignores them until it ends.
     */
    @Inject(method = "isPlayerAliveAndSurvival", at = @At("HEAD"), cancellable = true)
    private static void watheUtils$lobbyResidentIsNotPlaying(PlayerEntity player,
            CallbackInfoReturnable<Boolean> cir) {
        if (player != null && ServerMapManager.get().isLobbyResident(player.getUuid())) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "isPlayerEliminated", at = @At("HEAD"), cancellable = true)
    private static void watheUtils$lobbyResidentIsEliminated(PlayerEntity player,
            CallbackInfoReturnable<Boolean> cir) {
        if (player != null && ServerMapManager.get().isLobbyResident(player.getUuid())) {
            // Wathe's test is dead-or-creative-or-spectator, so switching a dead player back
            // to adventure made them alive again in every role check. A lobby resident is out
            // of the round whatever their game mode.
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "limitPlayerToBox", at = @At("HEAD"), cancellable = true)
    private static void watheUtils$leaveLobbyPlayersAlone(ServerPlayerEntity player, Box box,
            CallbackInfo ci) {
        if (player == null) return;
        // A resident asked for the lobby: Wathe pulls them back into the play area while the
        // train moves, which undoes the teleport. A player who died without Wathe marking them
        // eliminated counts as a living participant again after the mode switch, so the
        // resident flag has to decide on its own.
        if (ServerMapManager.get().isLobbyResident(player.getUuid())) {
            ci.cancel();
            return;
        }
        if (!LobbyContent.isLivingParticipant(player)) {
            ci.cancel();
        }
    }
}
