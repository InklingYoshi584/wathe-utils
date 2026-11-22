package online.inklingyoshi.wathe_utils.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.block.entity.MapEditorBlockEntity;
import online.inklingyoshi.wathe_utils.editor.MapSaver;
import online.inklingyoshi.wathe_utils.screen.MapEditorScreenHandler;
import online.inklingyoshi.wathe_utils.screen.MapEditorScreenHandlerFactory;

import java.util.List;

/**
 * Common networking for the editor screen. Server handlers reject writes from players
 * without op level 2 or creative mode, and only accept a save from the player's currently
 * open editor screen.
 */
public final class EditorNetwork {
    private static final int ADMIN_LEVEL = 2;
    private static boolean registered;

    private EditorNetwork() {
    }

    public static void register() {
        if (registered) return;
        registered = true;

        PayloadTypeRegistry.playS2C().register(EditorStateS2CPayload.ID, EditorStateS2CPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(SaveResultS2CPayload.ID, SaveResultS2CPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(SelectionS2CPayload.ID, SelectionS2CPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(SaveEditorC2SPayload.ID, SaveEditorC2SPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(RequestEditorStateC2SPayload.ID, RequestEditorStateC2SPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(SaveEditorC2SPayload.ID,
                (payload, context) -> context.server().execute(
                        () -> handleSave(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(RequestEditorStateC2SPayload.ID,
                (payload, context) -> context.server().execute(
                        () -> handleRequest(context.player(), payload)));
    }

    /** True when the client can receive editor payloads and the player is an editor op. */
    public static boolean canOpenEditor(ServerPlayerEntity player) {
        return player.hasPermissionLevel(ADMIN_LEVEL)
                && ServerPlayNetworking.canSend(player, EditorStateS2CPayload.ID);
    }

    /** Sends the block state and opens the screen handler in one server-side action. */
    public static void openEditor(ServerPlayerEntity player, MapEditorBlockEntity editor) {
        if (!canOpenEditor(player)) return;
        sendState(player, editor);
        player.openHandledScreen(new MapEditorScreenHandlerFactory(editor));
    }

    public static void sendState(ServerPlayerEntity player, MapEditorBlockEntity editor) {
        if (!ServerPlayNetworking.canSend(player, EditorStateS2CPayload.ID)) return;
        ServerPlayNetworking.send(player,
                new EditorStateS2CPayload(editor.getPos(), MapEditorState.from(editor)));
    }

    /** Mirrors the player's corners to their client for the wand's selection outline. */
    public static void sendSelection(ServerPlayerEntity player, BlockPos a, BlockPos b) {
        if (!ServerPlayNetworking.canSend(player, SelectionS2CPayload.ID)) return;
        ServerPlayNetworking.send(player, new SelectionS2CPayload(a != null, a, b != null, b));
    }

    private static void handleRequest(ServerPlayerEntity player, RequestEditorStateC2SPayload payload) {
        if (!player.hasPermissionLevel(ADMIN_LEVEL)) return;
        if (player.getServerWorld().getBlockEntity(payload.pos()) instanceof MapEditorBlockEntity editor) {
            sendState(player, editor);
        }
    }

    private static void handleSave(ServerPlayerEntity player, SaveEditorC2SPayload payload) {
        if (!player.hasPermissionLevel(ADMIN_LEVEL) || !player.isCreative()) {
            sendResult(player, payload.pos(), false,
                    List.of("Editing maps requires creative mode and op level 2."), "");
            return;
        }
        if (!(player.currentScreenHandler instanceof MapEditorScreenHandler handler)
                || !handler.pos().equals(payload.pos())
                || !handler.canUse(player)) {
            sendResult(player, payload.pos(), false,
                    List.of("The editor screen is not open for that block or you are too far away."), "");
            return;
        }
        if (!(player.getServerWorld().getBlockEntity(payload.pos()) instanceof MapEditorBlockEntity editor)) {
            sendResult(player, payload.pos(), false,
                    List.of("The map editor block is no longer there."), "");
            return;
        }

        payload.state().applyTo(editor);
        MapSaver.Result result = MapSaver.save(player, editor, false);
        sendResult(player, payload.pos(), result.success(), result.problems(),
                result.mapId() == null ? "" : result.mapId().toString());
        WatheUtils.LOGGER.info("Editor save for {}: {} problem(s)",
                payload.pos(), result.problems().size());
    }

    private static void sendResult(ServerPlayerEntity player, BlockPos pos, boolean success,
                                   List<String> problems, String mapId) {
        if (!ServerPlayNetworking.canSend(player, SaveResultS2CPayload.ID)) return;
        ServerPlayNetworking.send(player, new SaveResultS2CPayload(pos, success, problems, mapId));
    }
}
