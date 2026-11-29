package online.inklingyoshi.wathe_utils.client;

import dev.doctor4t.wathe.cca.MapVariablesWorldComponent;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.Box;
import online.inklingyoshi.wathe_utils.network.PhaseS2CPayload;

/**
 * Whether the local player belongs to the moving train. Wathe keys its scenery redraw, fog,
 * snow, sky, wheel animation and ambience on world state alone, so a client outside the round
 * asks this before honouring any of it.
 *
 * <p>Two things count as aboard: standing within the play area plus {@link #EFFECT_MARGIN}
 * blocks (the carriage is narrow, so anyone beside or on top of it must keep the effect), or
 * being on the round's roster according to the server's phase snapshot. A player who went back
 * to the lobby is far outside both and keeps the calm world.
 */
public final class RoundMembership {

    /** How far beyond the play area still counts as aboard. */
    private static final double EFFECT_MARGIN = 100.0;

    private RoundMembership() {
    }

    public static boolean onTheTrain() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null) return true;
        Box playArea = null;
        try {
            playArea = MapVariablesWorldComponent.KEY.get(client.world).getPlayArea();
        } catch (RuntimeException ignored) {
            // No synced variables yet: fall back to the roster flag alone.
        }
        if (playArea != null
                && playArea.expand(EFFECT_MARGIN).contains(client.player.getPos())) {
            return true;
        }
        PhaseS2CPayload phase = LobbyClientState.phaseSnapshot();
        return phase != null && phase.inRound();
    }
}
