package online.inklingyoshi.wathe_utils.client;

import dev.doctor4t.wathe.cca.GameWorldComponent;
import dev.doctor4t.wathe.cca.MapVariablesWorldComponent;
import dev.doctor4t.wathe.game.GameFunctions;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.Box;

/**
 * Whether the local player belongs to the moving train. Wathe keys its scenery redraw, fog,
 * snow, sky and ambience on world state alone, so a client outside the round asks this before
 * honouring any of it.
 *
 * <p>A player counts as aboard when they hold a role and are still playing, or when they stand
 * inside the staged play area: during the warmup the roster is already on the train but Wathe
 * has not assigned roles yet, and the train has to look like it is moving for them.
 */
public final class RoundMembership {

    private RoundMembership() {
    }

    public static boolean onTheTrain() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null) return true;
        Box playArea = null;
        try {
            playArea = MapVariablesWorldComponent.KEY.get(client.world).getPlayArea();
        } catch (RuntimeException ignored) {
            // No synced variables yet: fall back to the role test alone.
        }
        if (playArea != null && playArea.contains(client.player.getPos())) return true;
        GameWorldComponent game = GameWorldComponent.KEY.get(client.world);
        if (game == null || game.getRole(client.player) == null) return false;
        return !GameFunctions.isPlayerEliminated(client.player) && !client.player.isSpectator();
    }
}
