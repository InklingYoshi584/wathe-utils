package online.inklingyoshi.wathe_utils.mixin;

import dev.doctor4t.wathe.game.GameFunctions;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import online.inklingyoshi.wathe_utils.game.RoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Wathe's initializer sends everybody who is not on the roster to the spectator spawn and puts
 * them in spectator mode. A player who never queued belongs in the lobby, so that list is
 * filtered down to the people the round manager actually staged; everybody else is left alone.
 */
@Mixin(GameFunctions.class)
public abstract class GameFunctionsInitializeMixin {

    @Redirect(
            method = "baseInitialize",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/server/world/ServerWorld;getPlayers(Ljava/util/function/Predicate;)Ljava/util/List;"))
    private static List<ServerPlayerEntity> watheUtils$skipBystanders(ServerWorld world,
            Predicate<? super ServerPlayerEntity> predicate) {
        // getPlayers returns an immutable list, so the filter needs its own copy.
        List<ServerPlayerEntity> found = new java.util.ArrayList<>(world.getPlayers(predicate));
        RoundManager rounds = RoundManager.get();
        found.removeIf(player -> !rounds.isScheduledParticipant(player.getUuid()));
        return found;
    }
}
