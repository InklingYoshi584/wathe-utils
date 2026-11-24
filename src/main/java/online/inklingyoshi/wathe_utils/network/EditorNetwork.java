package online.inklingyoshi.wathe_utils.network;

import dev.doctor4t.wathe.block_entity.DoorBlockEntity;
import dev.doctor4t.wathe.cca.MapVariablesWorldComponent;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.chunk.WorldChunk;
import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.block.entity.MapEditorBlockEntity;
import online.inklingyoshi.wathe_utils.editor.EditorSelection;
import online.inklingyoshi.wathe_utils.editor.MapSaver;
import online.inklingyoshi.wathe_utils.screen.MapEditorScreenHandler;
import online.inklingyoshi.wathe_utils.screen.MapEditorScreenHandlerFactory;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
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
    /** Maximum number of chunks a room scan may synchronously load. */
    private static final int MAX_SCAN_CHUNKS = 1024;
    /** Exact pixel size of an uploaded map icon. */
    private static final int ICON_EDGE = 256;
    /** Exact pixel size of an uploaded vote background. */
    private static final int BACKGROUND_WIDTH = 512;
    private static final int BACKGROUND_HEIGHT = 384;
    private static final byte[] PNG_SIGNATURE =
            {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};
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
        PayloadTypeRegistry.playC2S().register(UploadMapImageC2SPayload.ID, UploadMapImageC2SPayload.CODEC);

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
        ServerPlayNetworking.registerGlobalReceiver(UploadMapImageC2SPayload.ID,
                (payload, context) -> context.server().execute(
                        () -> handleUpload(context.player(), payload)));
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

    /**
     * Mirrors the player's wand anchors and mode to their client for the arrival and spectator
     * markers and the wand tooltip.
     */
    public static void sendAnchors(ServerPlayerEntity player, List<BlockPos> arrivals,
                                   BlockPos spectator, String mode) {
        if (!ServerPlayNetworking.canSend(player, AnchorsS2CPayload.ID)) return;
        ServerPlayNetworking.send(player,
                new AnchorsS2CPayload(spectator != null, spectator, List.copyOf(arrivals), mode));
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

    /**
     * Merges the door keys inside the player's selection into the block entity's rooms, falling
     * back to the world's Wathe play area when the player has no complete wand selection.
     */
    private static void handleScanRooms(ServerPlayerEntity player, ScanRoomsC2SPayload payload) {
        MapEditorBlockEntity editor = editableEditor(player, payload.pos());
        if (editor == null) {
            WatheUtils.LOGGER.info("Room scan from {} at {} rejected: editor not editable",
                    player.getName().getString(), payload.pos());
            return;
        }
        EditorSelection.Selection selection = EditorSelection.get(player);
        Box area;
        String source;
        if (selection != null && selection.isComplete()) {
            area = selection.box().orElseThrow();
            source = "selection";
        } else {
            Box playArea = MapVariablesWorldComponent.KEY.get(player.getServerWorld()).getPlayArea();
            if (isEmptyArea(playArea)) {
                player.sendMessage(
                        Text.literal("Set both wand corners with the wand before scanning."), false);
                WatheUtils.LOGGER.info(
                        "Room scan from {} at {} rejected: selection {} and no play area",
                        player.getName().getString(), payload.pos(),
                        selection == null ? "missing" : selection.describe());
                return;
            }
            area = playArea;
            source = "play_area";
        }
        List<String> scanned = scanDoorKeys(player, area, source);
        List<String> merged = new ArrayList<>(payload.rooms());
        merged.addAll(scanned);
        editor.setRooms(merged);
        WatheUtils.LOGGER.info(
                "Room scan from {} at {} ({}): {} existing + {} scanned -> {} room(s) {}",
                player.getName().getString(), payload.pos(), source, payload.rooms().size(),
                scanned.size(), editor.rooms().size(), editor.rooms());
        sendRooms(player, editor);
    }

    /**
     * Stores one uploaded PNG in the open editor's draft. Uses the same permission, screen
     * and distance gate as the room scan, then enforces the exact size of the target slot
     * and its byte cap. The declared IHDR size is checked before decoding so a crafted
     * image cannot make the server allocate more pixels than the slot allows.
     */
    private static void handleUpload(ServerPlayerEntity player, UploadMapImageC2SPayload payload) {
        MapEditorBlockEntity editor = editableEditor(player, payload.pos());
        if (editor == null) {
            WatheUtils.LOGGER.info("Map image upload from {} at {} rejected: editor not editable",
                    player.getName().getString(), payload.pos());
            return;
        }

        boolean icon;
        if (payload.kind() == UploadMapImageC2SPayload.KIND_ICON) {
            icon = true;
        } else if (payload.kind() == UploadMapImageC2SPayload.KIND_BACKGROUND) {
            icon = false;
        } else {
            rejectUpload(player, payload, "unknown kind " + payload.kind());
            return;
        }

        byte[] png = payload.png();
        int maxBytes = icon
                ? MapVisualsS2CPayload.MAX_ICON_BYTES
                : MapVisualsS2CPayload.MAX_BACKGROUND_BYTES;
        int expectedWidth = icon ? ICON_EDGE : BACKGROUND_WIDTH;
        int expectedHeight = icon ? ICON_EDGE : BACKGROUND_HEIGHT;
        String kindName = icon ? "icon" : "background";

        if (png.length == 0) {
            rejectUpload(player, payload, "empty file");
            return;
        }
        if (png.length > maxBytes) {
            rejectUpload(player, payload,
                    kindName + " is " + png.length + " bytes, over the " + maxBytes + " byte cap");
            return;
        }
        if (!isPng(png)) {
            rejectUpload(player, payload, "not a PNG");
            return;
        }
        int[] declared = declaredPngSize(png);
        if (declared == null) {
            rejectUpload(player, payload, "PNG has no readable IHDR size");
            return;
        }
        if (declared[0] != expectedWidth || declared[1] != expectedHeight) {
            rejectUpload(player, payload, kindName + " must be " + expectedWidth + "x"
                    + expectedHeight + ", got " + declared[0] + "x" + declared[1]);
            return;
        }
        try (ByteArrayInputStream in = new ByteArrayInputStream(png)) {
            BufferedImage image = ImageIO.read(in);
            if (image == null
                    || image.getWidth() != expectedWidth
                    || image.getHeight() != expectedHeight) {
                rejectUpload(player, payload, kindName + " did not decode at "
                        + expectedWidth + "x" + expectedHeight);
                return;
            }
        } catch (IOException | RuntimeException e) {
            rejectUpload(player, payload, "PNG decode failed: " + e.getMessage());
            return;
        }

        if (icon) {
            editor.setIconBytes(png);
        } else {
            editor.setBackgroundBytes(png);
        }
        WatheUtils.LOGGER.info("Map {} upload from {} at {}: {}x{} PNG, {} bytes",
                kindName, player.getName().getString(), payload.pos(),
                expectedWidth, expectedHeight, png.length);
        LobbyNetwork.sendVisuals(player, editor.mapId(), editor.iconBytes(),
                editor.backgroundBytes(), editor.color(), editor.textColor(),
                editor.fallbackColor(), editor.blurhash());
    }

    private static void rejectUpload(ServerPlayerEntity player,
                                     UploadMapImageC2SPayload payload, String reason) {
        WatheUtils.LOGGER.info("Map image upload from {} at {} rejected: {}",
                player.getName().getString(), payload.pos(), reason);
    }

    /** True when the bytes start with the PNG signature. */
    private static boolean isPng(byte[] png) {
        if (png.length < PNG_SIGNATURE.length) return false;
        for (int i = 0; i < PNG_SIGNATURE.length; i++) {
            if (png[i] != PNG_SIGNATURE[i]) return false;
        }
        return true;
    }

    /**
     * Width and height from the IHDR chunk, or null when the chunk is missing. The size is
     * read without decoding pixels; {@link ImageIO} still has to accept the file.
     */
    private static int[] declaredPngSize(byte[] png) {
        // signature (8) + chunk length (4) + "IHDR" (4) + width (4) + height (4)
        if (png.length < 24
                || png[12] != 'I' || png[13] != 'H' || png[14] != 'D' || png[15] != 'R') {
            return null;
        }
        int width = readInt(png, 16);
        int height = readInt(png, 20);
        return width > 0 && height > 0 ? new int[]{width, height} : null;
    }

    private static int readInt(byte[] bytes, int offset) {
        return ((bytes[offset] & 0xFF) << 24)
                | ((bytes[offset + 1] & 0xFF) << 16)
                | ((bytes[offset + 2] & 0xFF) << 8)
                | (bytes[offset + 3] & 0xFF);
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
     * Collects the Wathe door key names inside a wand selection. Convenience overload for the
     * command path; the editor screen scans a {@link Box} directly so it can fall back to the
     * map's play area.
     */
    public static List<String> scanDoorKeys(ServerPlayerEntity player,
                                            EditorSelection.Selection selection) {
        if (selection == null || !selection.isComplete()) {
            WatheUtils.LOGGER.info("Room scan for {} skipped: selection {}",
                    player.getName().getString(),
                    selection == null ? "missing" : selection.describe());
            return List.of();
        }
        return scanDoorKeys(player, selection.box().orElseThrow(), "selection");
    }

    /**
     * Collects the Wathe door key names inside {@code area}. Up to {@link #MAX_SCAN_CHUNKS}
     * chunks are loaded synchronously on the server thread, and their block entity maps are
     * read directly so an oversized area does not turn into a per-block lookup. Names are
     * trimmed, de-duplicated and sorted with natural string order. The source, area bounds,
     * already-loaded and newly-loaded chunk counts, door entity counts and merged key count
     * are logged to diagnose empty scans.
     */
    private static List<String> scanDoorKeys(ServerPlayerEntity player, Box area, String source) {
        ServerWorld world = player.getServerWorld();
        int minChunkX = ((int) Math.floor(area.minX)) >> 4;
        int maxChunkX = (((int) Math.ceil(area.maxX)) - 1) >> 4;
        int minChunkZ = ((int) Math.floor(area.minZ)) >> 4;
        int maxChunkZ = (((int) Math.ceil(area.maxZ)) - 1) >> 4;
        long chunkCount = (long) (maxChunkX - minChunkX + 1) * (maxChunkZ - minChunkZ + 1);
        if (chunkCount > MAX_SCAN_CHUNKS) {
            player.sendMessage(
                    Text.literal("Scan selection is too large; pick a smaller area."), false);
            WatheUtils.LOGGER.info(
                    "Room scan for {} from {} in {} skipped: {} chunk(s) exceeds the {} chunk limit",
                    player.getName().getString(), source, area, chunkCount, MAX_SCAN_CHUNKS);
            return List.of();
        }

        TreeSet<String> names = new TreeSet<>();
        int loadedChunks = 0;
        int newlyLoadedChunks = 0;
        int chunkDoorEntities = 0;
        int doorEntities = 0;
        int keyedDoors = 0;
        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                if (world.isChunkLoaded(ChunkPos.toLong(chunkX, chunkZ))) {
                    loadedChunks++;
                } else {
                    newlyLoadedChunks++;
                }
                // getChunk loads the chunk synchronously when it is not loaded yet.
                WorldChunk chunk = world.getChunk(chunkX, chunkZ);
                for (var blockEntity : chunk.getBlockEntities().values()) {
                    if (!(blockEntity instanceof DoorBlockEntity door)) continue;
                    chunkDoorEntities++;
                    if (!area.contains(Vec3d.ofCenter(door.getPos()))) continue;
                    doorEntities++;
                    String key = door.getKeyName();
                    if (key == null) continue;
                    String name = key.trim();
                    if (!name.isEmpty()) {
                        keyedDoors++;
                        names.add(name);
                    }
                }
            }
        }
        WatheUtils.LOGGER.info(
                "Room scan for {} from {} in {}: {} chunk(s) already loaded, {} newly loaded, "
                        + "{} door entities in loaded chunks, {} inside area, "
                        + "{} with a key, {} merged key(s) {}",
                player.getName().getString(), source, area, loadedChunks, newlyLoadedChunks,
                chunkDoorEntities, doorEntities, keyedDoors, names.size(), names);
        return List.copyOf(names);
    }

    /** True when {@code area} is missing or has no volume. */
    private static boolean isEmptyArea(Box area) {
        return area == null
                || area.maxX - area.minX <= 0.0
                || area.maxY - area.minY <= 0.0
                || area.maxZ - area.minZ <= 0.0;
    }

    private static void sendResult(ServerPlayerEntity player, BlockPos pos, boolean success,
                                   List<String> problems, String mapId) {
        if (!ServerPlayNetworking.canSend(player, SaveResultS2CPayload.ID)) return;
        ServerPlayNetworking.send(player, new SaveResultS2CPayload(pos, success, problems, mapId));
    }
}
