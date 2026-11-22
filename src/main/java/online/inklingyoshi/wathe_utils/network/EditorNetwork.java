package online.inklingyoshi.wathe_utils.network;

import dev.doctor4t.wathe.block_entity.DoorBlockEntity;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.chunk.WorldChunk;
import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.block.entity.MapEditorBlockEntity;
import online.inklingyoshi.wathe_utils.editor.EditorSelection;
import online.inklingyoshi.wathe_utils.editor.MapSaver;
import online.inklingyoshi.wathe_utils.screen.MapEditorScreenHandler;
import online.inklingyoshi.wathe_utils.screen.MapEditorScreenHandlerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * Common networking for the editor screen. Server handlers reject writes from players
 * without op level 2 or creative mode, and only accept changes from the player's
 * currently open editor screen.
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
        PayloadTypeRegistry.playS2C().register(AnchorsS2CPayload.ID, AnchorsS2CPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(RoomsS2CPayload.ID, RoomsS2CPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(SaveEditorC2SPayload.ID, SaveEditorC2SPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(SaveDraftC2SPayload.ID, SaveDraftC2SPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(ScanRoomsC2SPayload.ID, ScanRoomsC2SPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(RequestEditorStateC2SPayload.ID, RequestEditorStateC2SPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(SaveEditorC2SPayload.ID,
                (payload, context) -> context.server().execute(
                        () -> handleSave(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(SaveDraftC2SPayload.ID,
                (payload, context) -> context.server().execute(
                        () -> handleDraft(context.player(), payload)));
        ServerPlayNetworking.registerGlobalReceiver(ScanRoomsC2SPayload.ID,
                (payload, context) -> context.server().execute(
                        () -> handleScanRooms(context.player(), payload)));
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

    /** Mirrors the player's wand anchors to their client for the arrival and spectator markers. */
    public static void sendAnchors(ServerPlayerEntity player, List<BlockPos> arrivals, BlockPos spectator) {
        if (!ServerPlayNetworking.canSend(player, AnchorsS2CPayload.ID)) return;
        ServerPlayNetworking.send(player,
                new AnchorsS2CPayload(spectator != null, spectator, List.copyOf(arrivals)));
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

    /**
     * Persists the closed screen's fields to the block entity; never writes a file.
     *
     * <p>The screen handler may already be closed by the time this arrives (the client's
     * close packet can overtake it), so this checks permission, distance and the block
     * entity rather than the open screen.
     */
    private static void handleDraft(ServerPlayerEntity player, SaveDraftC2SPayload payload) {
        MapEditorBlockEntity editor = null;
        if (player.hasPermissionLevel(ADMIN_LEVEL) && player.isCreative()
                && player.squaredDistanceTo(Vec3d.ofCenter(payload.pos())) <= 64.0
                && player.getServerWorld().getBlockEntity(payload.pos()) instanceof MapEditorBlockEntity found) {
            editor = found;
        }
        WatheUtils.LOGGER.info("Editor draft from {} at {}: editor={}, rooms={}",
                player.getName().getString(), payload.pos(), editor != null, payload.state().rooms());
        if (editor == null) return;
        payload.state().applyTo(editor);
    }

    /** Merges the door keys inside the player's selection into the block entity's rooms. */
    private static void handleScanRooms(ServerPlayerEntity player, ScanRoomsC2SPayload payload) {
        MapEditorBlockEntity editor = editableEditor(player, payload.pos());
        if (editor == null) {
            WatheUtils.LOGGER.info("Room scan from {} at {} rejected: editor not editable",
                    player.getName().getString(), payload.pos());
            return;
        }
        List<String> merged = new ArrayList<>(payload.rooms());
        merged.addAll(scanDoorKeys(player, EditorSelection.get(player)));
        editor.setRooms(merged);
        WatheUtils.LOGGER.info("Room scan from {} at {}: {} room(s) {}", player.getName().getString(),
                payload.pos(), editor.rooms().size(), editor.rooms());
        sendRooms(player, editor);
    }

    private static MapEditorBlockEntity editableEditor(ServerPlayerEntity player, BlockPos pos) {
        if (!player.hasPermissionLevel(ADMIN_LEVEL) || !player.isCreative()) return null;
        if (!(player.currentScreenHandler instanceof MapEditorScreenHandler handler)
                || !handler.pos().equals(pos)
                || !handler.canUse(player)) {
            return null;
        }
        return player.getServerWorld().getBlockEntity(pos) instanceof MapEditorBlockEntity editor
                ? editor : null;
    }

    private static void sendRooms(ServerPlayerEntity player, MapEditorBlockEntity editor) {
        if (!ServerPlayNetworking.canSend(player, RoomsS2CPayload.ID)) return;
        ServerPlayNetworking.send(player, new RoomsS2CPayload(editor.getPos(), editor.rooms()));
    }

    /**
     * Collects the Wathe door key names inside a selection. Only chunks that are already
     * loaded are inspected, and their block entity maps are read directly so an oversized
     * selection does not turn into a per-block lookup. Names are trimmed, de-duplicated and
     * sorted with natural string order.
     */
    public static List<String> scanDoorKeys(ServerPlayerEntity player,
                                            EditorSelection.Selection selection) {
        if (selection == null || !selection.isComplete()) return List.of();
        BlockPos min = selection.min().orElseThrow();
        BlockPos max = selection.max().orElseThrow();
        ServerWorld world = player.getServerWorld();
        int minChunkX = min.getX() >> 4;
        int maxChunkX = max.getX() >> 4;
        int minChunkZ = min.getZ() >> 4;
        int maxChunkZ = max.getZ() >> 4;

        TreeSet<String> names = new TreeSet<>();
        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                if (!world.isChunkLoaded(ChunkPos.toLong(chunkX, chunkZ))) {
                    continue;
                }
                WorldChunk chunk = world.getChunk(chunkX, chunkZ);
                for (var blockEntity : chunk.getBlockEntities().values()) {
                    if (!(blockEntity instanceof DoorBlockEntity door)) continue;
                    if (!selection.contains(door.getPos())) continue;
                    String key = door.getKeyName();
                    if (key == null) continue;
                    String name = key.trim();
                    if (!name.isEmpty()) {
                        names.add(name);
                    }
                }
            }
        }
        return List.copyOf(names);
    }

    private static void sendResult(ServerPlayerEntity player, BlockPos pos, boolean success,
                                   List<String> problems, String mapId) {
        if (!ServerPlayNetworking.canSend(player, SaveResultS2CPayload.ID)) return;
        ServerPlayNetworking.send(player, new SaveResultS2CPayload(pos, success, problems, mapId));
    }
}
