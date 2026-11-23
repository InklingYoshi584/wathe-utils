package online.inklingyoshi.wathe_utils.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import online.inklingyoshi.wathe_utils.client.screen.RouletteScreen;
import online.inklingyoshi.wathe_utils.client.screen.VoteScreen;
import online.inklingyoshi.wathe_utils.network.PhaseS2CPayload;
import online.inklingyoshi.wathe_utils.network.ResultS2CPayload;
import online.inklingyoshi.wathe_utils.network.VoteS2CPayload;

/**
 * Client receivers for the lobby phase, live vote tallies and the round result.
 *
 * <p>The phase payload owns the screen transition: it opens the vote screen only on the
 * transition into VOTING (so closing it with Esc keeps it closed for the rest of the vote),
 * and only when nothing else is open, so a player looking at their inventory keeps it open.
 * Leaving VOTING closes it. The result payload closes the vote screen by replacing it
 * with the result scroll, which runs for the number of seconds the server sent.
 */
public final class LobbyClientNetwork {

    private static boolean registered;

    private LobbyClientNetwork() {
    }

    public static void register() {
        if (registered) return;
        registered = true;

        ClientPlayNetworking.registerGlobalReceiver(PhaseS2CPayload.ID, (payload, context) ->
                context.client().execute(() -> {
                    // Read the old phase before accepting: the payload repeats every second,
                    // so only the transition into VOTING may open the screen (Esc then sticks).
                    boolean wasVoting = LobbyClientState.voting();
                    LobbyClientState.acceptPhase(payload);
                    MinecraftClient client = context.client();
                    if ("VOTING".equals(payload.phase())) {
                        if (!wasVoting && client.currentScreen == null) {
                            client.setScreen(new VoteScreen());
                        }
                    } else if (client.currentScreen instanceof VoteScreen) {
                        client.setScreen(null);
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(VoteS2CPayload.ID, (payload, context) ->
                context.client().execute(() -> {
                    LobbyClientState.acceptVote(payload);
                    MinecraftClient client = context.client();
                    if (client.currentScreen instanceof VoteScreen screen) {
                        screen.apply(payload);
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(ResultS2CPayload.ID, (payload, context) ->
                context.client().execute(() -> {
                    LobbyClientState.acceptResult(payload);
                    MinecraftClient client = context.client();
                    if (client.currentScreen instanceof VoteScreen) {
                        client.setScreen(null);
                    }
                    client.setScreen(new RouletteScreen(payload.seconds()));
                }));
    }
}
