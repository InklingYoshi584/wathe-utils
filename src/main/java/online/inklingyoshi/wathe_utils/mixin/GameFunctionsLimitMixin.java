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
     * Wathe decides elimination from death, creative or spectator, so a resident who was
     * switched back to adventure counts as a living civilian *and* a living killer, which
     * stops the murder win conditions from ever resolving. They are out of the round, so the
     * role counting treats them as eliminated while the alive-and-survival test — which drives
     * the lobby walk speed and inventory — stays true.
     */
    @Inject(method = "isPlayerEliminated", at = @At("HEAD"), cancellable = true)
    private static void watheUtils$residentCountsAsEliminated(PlayerEntity player,
            CallbackInfoReturnable<Boolean> cir) {
        if (player != null && ServerMapManager.get().isLobbyResident(player.getUuid())) {
            cir.setReturnValue(true);
        }
    }

    /**
     * Wathe's round loop pulls every alive player back into the play area while the train
     * moves, and kills anybody below it as "fell out of the train". A lobby resident stands in
     * the lobby, so both effects are skipped for them; everything else about them stays the
     * pre-game lobby state (slow walk, restricted inventory, alive and survival).
     */

    /**
     * Wathe's round loop kills anybody below the play area as "fell out of the train". A lobby
     * resident stands in the lobby, far below it, and must not die for that.
     */
    @Inject(method = "killPlayer(Lnet/minecraft/entity/player/PlayerEntity;ZLnet/minecraft/entity/player/PlayerEntity;Lnet/minecraft/util/Identifier;)V",
            at = @At("HEAD"), cancellable = true)
    private static void watheUtils$spareLobbyResidents(PlayerEntity victim, boolean spawnBody,
            PlayerEntity killer, net.minecraft.util.Identifier deathReason, CallbackInfo ci) {
        if (victim != null && ServerMapManager.get().isLobbyResident(victim.getUuid())) {
            ci.cancel();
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
