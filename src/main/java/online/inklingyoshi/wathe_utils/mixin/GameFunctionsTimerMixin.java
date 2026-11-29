package online.inklingyoshi.wathe_utils.mixin;

import dev.doctor4t.wathe.game.GameFunctions;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerEntity;
import online.inklingyoshi.wathe_utils.client.RoundMembership;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Wathe draws its round timer only for roles that may see it or for spectators and creative
 * players. A lobby resident keeps watching a round they left, so the local player counts as a
 * spectator for that test while they are off the train.
 */
@Mixin(GameFunctions.class)
public abstract class GameFunctionsTimerMixin {

    @Inject(method = "isPlayerSpectatingOrCreative", at = @At("HEAD"), cancellable = true)
    private static void watheUtils$residentSeesTheTimer(PlayerEntity player,
            CallbackInfoReturnable<Boolean> cir) {
        if (player == null) return;
        if (player != MinecraftClient.getInstance().player) return;
        if (!RoundMembership.onTheTrain()) {
            cir.setReturnValue(true);
        }
    }
}
