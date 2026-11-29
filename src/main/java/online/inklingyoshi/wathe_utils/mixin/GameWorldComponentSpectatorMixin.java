package online.inklingyoshi.wathe_utils.mixin;

import dev.doctor4t.wathe.cca.GameWorldComponent;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.world.GameMode;
import online.inklingyoshi.wathe_utils.map.ServerMapManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Wathe's round loop turns every role-less player who is alive and not spectating into a
 * spectator, every tick. A lobby resident stands in the lobby by choice and must keep the
 * pre-game state, so the mode change is skipped for them; the other round-loop effects are
 * skipped by {@code GameFunctionsLimitMixin}.
 */
@Mixin(GameWorldComponent.class)
public abstract class GameWorldComponentSpectatorMixin {

    @Redirect(
            method = "serverTick",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/server/network/ServerPlayerEntity;changeGameMode(Lnet/minecraft/world/GameMode;)Z"))
    private boolean watheUtils$keepResidentMode(ServerPlayerEntity player, GameMode mode) {
        if (mode == GameMode.SPECTATOR
                && ServerMapManager.get().isLobbyResident(player.getUuid())) {
            return false;
        }
        return player.changeGameMode(mode);
    }
}
