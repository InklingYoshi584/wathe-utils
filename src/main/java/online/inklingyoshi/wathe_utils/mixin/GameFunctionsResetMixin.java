package online.inklingyoshi.wathe_utils.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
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

    /**
     * Wathe announces a round ending to the player as the first step of its reset. The start
     * runs that reset for every participant, so the announcement reached the client right as a
     * round began and played the win or lose piano. Only the announcement made during
     * {@code STARTING} is dropped; a real ending still reaches the client.
     */
    @Redirect(method = "resetPlayer", at = @At(value = "INVOKE",
            target = "Lnet/fabricmc/fabric/api/networking/v1/ServerPlayNetworking;send"
                    + "(Lnet/minecraft/server/network/ServerPlayerEntity;"
                    + "Lnet/minecraft/network/packet/CustomPayload;)V"))
    private static void watheUtils$skipStartAnnouncement(ServerPlayerEntity player,
            net.minecraft.network.packet.CustomPayload payload) {
        RoundManager rounds = RoundManager.get();
        // Wathe finishes its start a few seconds after the phase is RUNNING (participant
        // filter, per-player reset); the start window stays open until then.
        if (rounds.isStartWindowOpen()
                || rounds.phase() == online.inklingyoshi.wathe_utils.game.GamePhase.STARTING) {
            return;
        }
        net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(player, payload);
    }

    @Inject(method = "resetPlayer", at = @At("HEAD"), cancellable = true)
    private static void watheUtils$keepStagedRoster(ServerPlayerEntity player, CallbackInfo ci) {
        RoundManager rounds = RoundManager.get();
        // Wathe's own start resets every participant and its last step teleports them to the
        // map spawn, which stacks the whole roster on one seat. Point that spawn at where the
        // player already stands, so the reset changes their state but not their position.
        if (rounds.phase() == online.inklingyoshi.wathe_utils.game.GamePhase.STARTING
                || rounds.phase() == online.inklingyoshi.wathe_utils.game.GamePhase.RUNNING) {
            try {
                dev.doctor4t.wathe.cca.MapVariablesWorldComponent areas =
                        dev.doctor4t.wathe.cca.MapVariablesWorldComponent.KEY
                                .get(player.getServerWorld());
                areas.setSpawnPos(new dev.doctor4t.wathe.cca.MapVariablesWorldComponent
                        .PosWithOrientation(player.getPos(), player.getYaw(), player.getPitch()));
            } catch (RuntimeException e) {
                WatheUtils.LOGGER.warn("Could not pin the map spawn to the player", e);
            }
        }
        if (!rounds.ownsStagedRoster()) {
            REPORTED.clear();
            return;
        }
        if (REPORTED.add(player.getUuid())) {
            WatheUtils.LOGGER.debug("Refused Wathe's warmup reset for {} during {}",
                    player.getName().getString(), rounds.phaseName());
        }
        ci.cancel();
    }
}
