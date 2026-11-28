package online.inklingyoshi.wathe_utils.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import online.inklingyoshi.wathe_utils.client.screen.MapEditorScreen;
import online.inklingyoshi.wathe_utils.network.AnchorsS2CPayload;
import online.inklingyoshi.wathe_utils.network.EditorStateS2CPayload;
import online.inklingyoshi.wathe_utils.network.PastePreviewS2CPayload;
import online.inklingyoshi.wathe_utils.network.RoomsS2CPayload;
import online.inklingyoshi.wathe_utils.network.SaveResultS2CPayload;
import online.inklingyoshi.wathe_utils.network.SelectionS2CPayload;

/** Client-only receivers for editor state and save results. */
public final class EditorClientNetwork {
    private static boolean registered;

    private EditorClientNetwork() {
    }

    public static void register() {
        if (registered) return;
        registered = true;

        ClientPlayNetworking.registerGlobalReceiver(EditorStateS2CPayload.ID, (payload, context) ->
                context.client().execute(() -> {
                    EditorClientState.accept(payload.pos(), payload.state());
                    MinecraftClient client = context.client();
                    if (client.currentScreen instanceof MapEditorScreen screen
                            && screen.pos().equals(payload.pos())) {
                        screen.applyState(payload.state());
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(SelectionS2CPayload.ID, (payload, context) ->
                context.client().execute(() -> ClientSelectionState.accept(
                        payload.hasA(), payload.a(), payload.hasB(), payload.b())));

        ClientPlayNetworking.registerGlobalReceiver(PastePreviewS2CPayload.ID, (payload, context) ->
                context.client().execute(() -> ClientSelectionState.setPastePreview(
                        payload.pos(), payload.min(), payload.max())));

        ClientPlayNetworking.registerGlobalReceiver(AnchorsS2CPayload.ID, (payload, context) ->
                context.client().execute(() -> ClientAnchorsState.accept(
                        payload.arrivals(), payload.mode())));

        ClientPlayNetworking.registerGlobalReceiver(RoomsS2CPayload.ID, (payload, context) ->
                context.client().execute(() -> {
                    MinecraftClient client = context.client();
                    if (client.currentScreen instanceof MapEditorScreen screen
                            && screen.pos().equals(payload.pos())) {
                        screen.applyRooms(payload.rooms());
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(SaveResultS2CPayload.ID, (payload, context) ->
                context.client().execute(() -> {
                    MinecraftClient client = context.client();
                    if (client.currentScreen instanceof MapEditorScreen screen
                            && screen.pos().equals(payload.pos())) {
                        screen.showResult(payload.success(), payload.problems(), payload.mapId());
                    }
                    if (!payload.success()) {
                        ClientPlayerEntity player = context.player();
                        if (player != null) {
                            for (String problem : payload.problems()) {
                                player.sendMessage(Text.literal("- " + problem)
                                        .formatted(Formatting.RED), false);
                            }
                        }
                    }
                }));
    }
}
