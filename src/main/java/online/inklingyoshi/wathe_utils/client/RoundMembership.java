package online.inklingyoshi.wathe_utils.client;

import dev.doctor4t.wathe.cca.GameWorldComponent;
import dev.doctor4t.wathe.game.GameFunctions;
import net.minecraft.client.MinecraftClient;
import online.inklingyoshi.wathe_utils.network.PhaseS2CPayload;

/**
 * Whether the local player belongs to the moving train. Wathe keys its scenery redraw, fog,
 * snow, sky, wheel animation and ambience on world state alone, so a client outside the round
 * asks this before honouring any of it.
 *
 * <p>The server decides membership: the phase snapshot carries a per-player flag that is true
 * only for the round's roster. A player who left the round keeps the calm lobby world even if
 * they still hold a role, which is the case for anyone killed without an elimination mark.
 */
public final class RoundMembership {

    private RoundMembership() {
    }

    public static boolean onTheTrain() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null) return true;
        PhaseS2CPayload phase = LobbyClientState.phaseSnapshot();
        if (phase != null && !phase.inRound()) return false;
        GameWorldComponent game = GameWorldComponent.KEY.get(client.world);
        if (game == null || game.getRole(client.player) == null) return false;
        return !GameFunctions.isPlayerEliminated(client.player) && !client.player.isSpectator();
    }
}
