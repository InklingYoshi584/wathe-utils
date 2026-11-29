package online.inklingyoshi.wathe_utils.client;

import dev.doctor4t.wathe.cca.GameWorldComponent;
import dev.doctor4t.wathe.game.GameFunctions;
import net.minecraft.client.MinecraftClient;

/**
 * Whether the local player is taking part in the running round. Everything Wathe does to the
 * world for a moving train (it stops drawing ordinary terrain and repaints only the scenery
 * around the vehicle, plus fog, snow, sky and ambience) is keyed on world state, so a client
 * outside the round asks this before honouring any of it.
 */
public final class RoundMembership {

    private RoundMembership() {
    }

    /** A role, not eliminated, not spectating: the same test the HUD uses. */
    public static boolean onTheTrain() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null) return true;
        GameWorldComponent game = GameWorldComponent.KEY.get(client.world);
        if (game == null || game.getRole(client.player) == null) return false;
        return !GameFunctions.isPlayerEliminated(client.player) && !client.player.isSpectator();
    }
}
