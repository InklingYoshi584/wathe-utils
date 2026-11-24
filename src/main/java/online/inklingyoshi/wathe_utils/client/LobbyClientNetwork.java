package online.inklingyoshi.wathe_utils.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import online.inklingyoshi.wathe_utils.client.screen.MapEditorScreen;
import online.inklingyoshi.wathe_utils.client.screen.RouletteScreen;
import online.inklingyoshi.wathe_utils.client.screen.VoteScreen;
import online.inklingyoshi.wathe_utils.network.MapVisualsS2CPayload;
import online.inklingyoshi.wathe_utils.network.PhaseS2CPayload;
import online.inklingyoshi.wathe_utils.network.ResultS2CPayload;
import online.inklingyoshi.wathe_utils.network.VoteS2CPayload;
import online.inklingyoshi.wathe_utils.network.VotedS2CPayload;

/**
 * Client receivers for the lobby phase, live vote tallies and the round result.
 *
 * <p>The phase payload owns the screen transition: while the phase is VOTING it opens the
 * vote screen only for players the server reports as able to vote, when nothing else is
 * open and this player has not voted yet, so a late joiner gets it on the next per-second
 * snapshot. A player who loses that right during VOTING has an open screen closed; an
 * unvoted screen cannot be closed with Esc, so the repeating snapshot never needs a
 * reopen guard. Leaving VOTING closes it.
 * The voted payload closes the screen once the server accepts a ballot; the result payload
 * replaces it with the result scroll, which runs for the number of seconds the server sent.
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
                    LobbyClientState.acceptPhase(payload);
                    MinecraftClient client = context.client();
                    if ("VOTING".equals(payload.phase())) {
                        // The snapshot repeats every second, so a late joiner still gets
                        // the screen; a player who already voted never sees it reopen.
                        // The server marks who may actually cast a ballot: everyone else
                        // (not ready, outside the ready area) gets no unclosable screen.
                        if (LobbyClientState.hasSnapshot() && LobbyClientState.canVote()) {
                            if (client.currentScreen == null && !LobbyClientState.voted()) {
                                client.setScreen(new VoteScreen());
                            }
                        } else if (client.currentScreen instanceof VoteScreen) {
                            client.setScreen(null);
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

        ClientPlayNetworking.registerGlobalReceiver(VotedS2CPayload.ID, (payload, context) ->
                context.client().execute(() -> {
                    LobbyClientState.acceptVoted(payload);
                    MinecraftClient client = context.client();
                    if (client.currentScreen instanceof VoteScreen) {
                        client.setScreen(null);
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

        ClientPlayNetworking.registerGlobalReceiver(MapVisualsS2CPayload.ID, (payload, context) ->
                context.client().execute(() -> {
                    MapVisualsCache.accept(payload);
                    MinecraftClient client = context.client();
                    if (client.currentScreen instanceof MapEditorScreen screen) {
                        screen.applyVisuals(payload);
                    }
                }));
    }
}
