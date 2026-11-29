package online.inklingyoshi.wathe_utils.mixin;

import dev.doctor4t.wathe.game.GameFunctions;
import net.minecraft.server.network.ServerPlayerEntity;
import online.inklingyoshi.wathe_utils.map.ServerMapManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * {@code finalizeGame} resets every online player to the map's spawn right after the round
 * stops, which undid the lobby return the game-stop event had just performed. Players already
 * sent back to the lobby are marked as lobby residents, and this reset skips them.
 */
@Mixin(GameFunctions.class)
public abstract class GameFunctionsFinalizeMixin {

    @Redirect(
            method = "finalizeGame",
            at = @At(value = "INVOKE",
                    target = "Ldev/doctor4t/wathe/game/GameFunctions;resetPlayer(Lnet/minecraft/server/network/ServerPlayerEntity;)V"))
    private static void watheUtils$keepReturnedPlayersInLobby(ServerPlayerEntity player) {
        if (ServerMapManager.get().isLobbyResident(player.getUuid())) {
            return;
        }
        dev.doctor4t.wathe.game.GameFunctions.resetPlayer(player);
    }

    /** The marks exist only to survive this one reset loop; drop them once it has run. */
    @Inject(method = "finalizeGame", at = @At("RETURN"))
    private static void watheUtils$dropMarksAfterFinalize(net.minecraft.server.world.ServerWorld world,
            org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        ServerMapManager.get().clearLobbyResidents();
    }
}
