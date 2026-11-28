package online.inklingyoshi.wathe_utils.editor;

import dev.doctor4t.wathe.api.WatheMapEffects;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.SharedConstants;
import net.minecraft.block.Blocks;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.resource.Resource;
import net.minecraft.resource.ResourceType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.StructureTemplate;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3i;
import net.minecraft.world.World;
import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.block.entity.MapEditorBlockEntity;
import online.inklingyoshi.wathe_utils.config.WatheUtilsServerConfig;
import online.inklingyoshi.wathe_utils.map.MapCodec;
import online.inklingyoshi.wathe_utils.map.MapDefinition;
import online.inklingyoshi.wathe_utils.map.MapPoint;
import online.inklingyoshi.wathe_utils.map.MapVariables;
import online.inklingyoshi.wathe_utils.map.ServerMapManager;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Turns an editor block's selection, anchors and settings into a map file under the
 * generated datapack. The play area is the selection box. Saving requires creative mode
 * and is limited to one successful save per player per second.
 *
 * <p>Saving with an id that already exists replaces that map file; the GUI is responsible
 * for suggesting a suffixed id when the author does not intend to overwrite.
 */
public final class MapSaver {
    /** Folder name of the datapack written into {@code <world>/datapacks}. */
    public static final String GENERATED_PACK = "wathe_utils_generated";

    private static final String PACK_PROFILE_ID = "file/" + GENERATED_PACK;
    private static final long SAVE_COOLDOWN_NANOS = 1_000_000_000L;
    private static final Map<UUID, Long> LAST_SAVE_NANOS = new HashMap<>();
    private static boolean registered;

    private MapSaver() {
    }

    /** Result of a save attempt; {@code mapId} and {@code file} are null on failure. */
    public record Result(boolean success, List<String> problems, Identifier mapId, Path file) {
        public Result {
            problems = List.copyOf(problems);
        }
    }

    /** Installs cleanup for the per-player save cooldown; safe to call more than once. */
    public static void register() {
        if (registered) return;
        registered = true;
        ServerPlayConnectionEvents.DISCONNECT.register(
                (handler, server) -> LAST_SAVE_NANOS.remove(handler.player.getUuid()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> LAST_SAVE_NANOS.clear());
    }

    /**
     * Validates and writes the map, reporting failures and success as chat lines. Used by
     * the commands; the screen uses {@link #save(ServerPlayerEntity, MapEditorBlockEntity, boolean)}
     * and displays the returned problems itself.
     */
    public static Result save(ServerPlayerEntity player, MapEditorBlockEntity editor) {
        return save(player, editor, true);
    }

    /**
     * Validates and writes the map.
     *
     * @param announce true to send chat feedback; false for the editor screen, whose
     *                 result payload carries the problems to the client
     */
    public static Result save(ServerPlayerEntity player, MapEditorBlockEntity editor, boolean announce) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(editor, "editor");

        if (!player.isCreative()) {
            return fail(player, List.of("Saving requires creative mode."), announce);
        }

        long now = System.nanoTime();
        Long last = LAST_SAVE_NANOS.get(player.getUuid());
        if (last != null && now - last < SAVE_COOLDOWN_NANOS) {
            return fail(player, List.of("Wait a moment before saving again."), announce);
        }

        MinecraftServer server = player.getServer();
        if (server == null) {
            return fail(player, List.of("The server is not available."), announce);
        }

        List<String> problems = new ArrayList<>();
        if (!player.getServerWorld().getRegistryKey().equals(World.OVERWORLD)) {
            problems.add("Maps can only be saved in the overworld.");
        }

        // The editor block owns the document: the wand writes the corners and anchors
        // straight into it, so saving reads nothing from the player.
        EditorSelection.Selection selection =
                new EditorSelection.Selection(editor.selectionA(), editor.selectionB());
        problems.addAll(MapValidation.validate(selection, editor));
        if (!problems.isEmpty()) {
            return fail(player, problems, announce);
        }

        String path = MapValidation.normalizeMapId(editor.mapId());
        WatheUtilsServerConfig config = WatheUtilsServerConfig.get();
        Identifier mapId;
        try {
            mapId = Identifier.of(config.mapNamespace, path);
        } catch (RuntimeException e) {
            return fail(player, List.of("The configured map namespace is invalid: " + config.mapNamespace), announce);
        }

        // Format 3 carries the icon bytes in the draft. Older drafts only hold the resource
        // path, so fall back to resolving it exactly as before.
        byte[] icon = editor.iconBytes();
        if (icon.length == 0 && !editor.iconPath().isBlank()) {
            try {
                icon = loadIcon(server, editor.iconPath());
            } catch (IOException e) {
                return fail(player, List.of("Could not read the icon resource: " + e.getMessage()), announce);
            }
            if (icon == null) {
                return fail(player, List.of("Icon resource not found: " + editor.iconPath()), announce);
            }
        }

        BlockPos min = selection.min().orElseThrow();
        BlockPos max = selection.max().orElseThrow();
        Vec3i size = new Vec3i(
                max.getX() - min.getX() + 1,
                max.getY() - min.getY() + 1,
                max.getZ() - min.getZ() + 1);

        // The play area is always the selection box, stored relative to its minimum corner.
        Box absolutePlayArea = selection.box().orElseThrow();
        Box relativePlayArea = new Box(
                absolutePlayArea.minX - min.getX(),
                absolutePlayArea.minY - min.getY(),
                absolutePlayArea.minZ - min.getZ(),
                absolutePlayArea.maxX - min.getX(),
                absolutePlayArea.maxY - min.getY(),
                absolutePlayArea.maxZ - min.getZ());

        // Where the selection started relative to the lobby play area. The paste adds this
        // to the yard corner, so a map captured away from the lobby keeps its position.
        // lobbyPlayArea() prefers the pre-paste snapshot, so saving during a staged round
        // records the real lobby rather than the arena currently pasted into it.
        Vec3i pasteOffset = Vec3i.ZERO;
        Box lobbyPlayArea = ServerMapManager.get().lobbyPlayArea();
        if (lobbyPlayArea != null) {
            pasteOffset = new Vec3i(
                    min.getX() - (int) Math.floor(lobbyPlayArea.minX),
                    min.getY() - (int) Math.floor(lobbyPlayArea.minY),
                    min.getZ() - (int) Math.floor(lobbyPlayArea.minZ));
        }

        // The first recorded arrival is the primary one; the rest become extra spawn points.
        List<BlockPos> anchors = editor.arrivals();
        BlockPos arrivalSource = anchors.isEmpty() ? null : anchors.getFirst();
        if (arrivalSource == null) {
            return fail(player, List.of("Record an arrival point."), announce);
        }
        BlockPos arrivalPos = freeSpot(player.getServerWorld(),
                arrivalSource, min, max);
        if (arrivalPos == null) {
            return fail(player, List.of("The arrival point has no free space above it."), announce);
        }
        // The save block stores the recorded positions; facing comes from the author at
        // the moment of saving because the editor does not persist separate rotations.
        MapPoint arrival = pointAt(arrivalPos, min, player);
        // The map format still requires a spectator point, but the editor no longer authors
        // one: Wathe's own spectator spawn is used in game, so the field mirrors the primary
        // arrival at the same position, yaw and pitch and the file stays valid.
        MapPoint spectator = arrival;

        String name = editor.mapName().isBlank() ? path : editor.mapName().trim();
        String author = editor.author().isBlank() ? player.getName().getString() : editor.author().trim();

        List<MapPoint> arrivals = new ArrayList<>();
        for (int i = 1; i < anchors.size(); i++) {
            // The first anchor is the primary arrival; it is written above even when
            // freeSpot shifted it, so it must not be repeated as an extra spawn point.
            arrivals.add(pointAt(anchors.get(i), min, player));
        }

        MapVariables variables = new MapVariables(
                arrival,
                spectator,
                relativePlayArea,
                editor.mapEffect(),
                editor.timeOfDay(),
                MapVariables.KEEP_WEATHER,
                editor.modes(),
                editor.defaultMode(),
                editor.minPlayers(),
                editor.maxPlayers(),
                arrivals,
                editor.steelDoorsLocked(),
                pasteOffset);

        if (!areChunksLoaded(player.getServerWorld(), min, max)) {
            return fail(player, List.of(
                    "Some chunks in the selection are not loaded; move closer or load them first."), announce);
        }
        NbtCompound structure;
        try {
            StructureTemplate template = new StructureTemplate();
            template.saveFromWorld(player.getServerWorld(), min, size, true, Blocks.STRUCTURE_VOID);
            structure = template.writeNbt(new NbtCompound());
        } catch (RuntimeException e) {
            WatheUtils.LOGGER.error("Could not capture map {} from {} (size {})", mapId, min, size, e);
            return fail(player, List.of("Could not capture the selection; check that its chunks are loaded."), announce);
        }

        MapDefinition map = new MapDefinition(
                mapId,
                MapDefinition.CURRENT_FORMAT,
                name,
                author,
                editor.color(),
                editor.textColor(),
                editor.fallbackColor(),
                icon,
                editor.backgroundBytes(),
                editor.blurhash(),
                false,
                variables,
                structure,
                editor.allItems(),
                editor.civItems(),
                editor.vigiItems(),
                editor.killerItems(),
                editor.rooms(),
                false);

        Path file = mapsDirectory(server).resolve(path + ".nbt");
        try {
            writePackMetadata(server);
            MapCodec.writeFile(file, map);
        } catch (IOException | RuntimeException e) {
            WatheUtils.LOGGER.error("Could not save map {} to {}", mapId, file, e);
            return fail(player, List.of("Could not write the map file: " + e.getMessage()), announce);
        }

        LAST_SAVE_NANOS.put(player.getUuid(), System.nanoTime());
        WatheUtils.LOGGER.info("Saved map {} ({} blocks) to {}", mapId, selection.volume(), file);

        boolean packEnabled = enableGeneratedPack(server);
        if (config.reloadOnSave) {
            reloadGeneratedPack(server);
        }
        if (announce) {
            String shownPath = server.getSavePath(WorldSavePath.ROOT)
                    .relativize(file).toString().replace('\\', '/');
            if (config.reloadOnSave) {
                player.sendMessage(Text.literal("Saved map " + path + " to " + shownPath + "; reloading data packs.")
                        .formatted(Formatting.GREEN), false);
            } else if (packEnabled) {
                player.sendMessage(Text.literal("Saved map " + path + " to " + shownPath + ". Run /reload to load it.")
                        .formatted(Formatting.GREEN), false);
            } else {
                player.sendMessage(Text.literal("Saved map " + path + " to " + shownPath
                                + ". Enable the generated pack, then run /reload to load it.")
                        .formatted(Formatting.GREEN), false);
            }
        }
        return new Result(true, List.of(), mapId, file);
    }

    /**
     * Resolves an icon resource path to PNG bytes. Accepts a namespaced resource path
     * (default namespace {@code wathe_utils}) or a raw {@code assets/...} classpath path.
     * Returns an empty array for a blank path and null when the resource is missing.
     */
    private static byte[] loadIcon(MinecraftServer server, String rawPath) throws IOException {
        String raw = Objects.requireNonNullElse(rawPath, "").trim();
        if (raw.isEmpty()) return new byte[0];

        Identifier id = raw.indexOf(':') >= 0
                ? Identifier.tryParse(raw)
                : Identifier.tryParse(WatheUtils.MOD_ID + ":" + raw);
        if (id != null) {
            Optional<Resource> resource = server.getResourceManager().getResource(id);
            if (resource.isPresent()) {
                try (InputStream in = resource.get().getInputStream()) {
                    return in.readAllBytes();
                }
            }
            String classpath = "assets/" + id.getNamespace() + "/" + id.getPath();
            try (InputStream in = MapSaver.class.getClassLoader().getResourceAsStream(classpath)) {
                if (in != null) return in.readAllBytes();
            }
        }
        if (raw.startsWith("assets/")) {
            try (InputStream in = MapSaver.class.getClassLoader().getResourceAsStream(raw)) {
                if (in != null) return in.readAllBytes();
            }
        }
        return null;
    }

    /** A world anchor as a map point relative to the selection's minimum corner. */
    private static MapPoint pointAt(BlockPos pos, BlockPos min, ServerPlayerEntity player) {
        return new MapPoint(
                new Vec3i(
                        pos.getX() - min.getX(),
                        pos.getY() - min.getY(),
                        pos.getZ() - min.getZ()),
                player.getYaw(),
                player.getPitch());
    }

    /**
     * A spawn point must not be inside terrain. Walk upward from the recorded point to the
     * first block without a collision box, staying inside the selection's vertical range.
     */
    private static BlockPos freeSpot(ServerWorld world, BlockPos start, BlockPos min, BlockPos max) {
        int top = Math.min(start.getY() + 8, max.getY());
        for (int y = start.getY(); y <= top; y++) {
            BlockPos candidate = new BlockPos(start.getX(), y, start.getZ());
            // A player is 1.8 blocks tall; one free block is a suffocation pocket.
            if (isEmpty(world, candidate) && isEmpty(world, candidate.up())) {
                return candidate;
            }
        }
        return null;
    }

    private static boolean isEmpty(ServerWorld world, BlockPos pos) {
        return world.getBlockState(pos).getCollisionShape(world, pos).isEmpty();
    }

    /** Directory the generated map files are written to. */
    public static Path mapsDirectory(MinecraftServer server) {
        Objects.requireNonNull(server, "server");
        return server.getSavePath(WorldSavePath.DATAPACKS)
                .resolve(GENERATED_PACK)
                .resolve("data")
                .resolve(WatheUtilsServerConfig.get().mapNamespace)
                .resolve("wathe_utils")
                .resolve("maps");
    }

    private static boolean areChunksLoaded(ServerWorld world, BlockPos min, BlockPos max) {
        int minChunkX = min.getX() >> 4;
        int maxChunkX = max.getX() >> 4;
        int minChunkZ = min.getZ() >> 4;
        int maxChunkZ = max.getZ() >> 4;
        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                if (!world.isChunkLoaded(ChunkPos.toLong(chunkX, chunkZ))) {
                    return false;
                }
            }
        }
        return true;
    }

    private static void writePackMetadata(MinecraftServer server) throws IOException {
        Path packRoot = server.getSavePath(WorldSavePath.DATAPACKS).resolve(GENERATED_PACK);
        Path meta = packRoot.resolve("pack.mcmeta");
        if (Files.isRegularFile(meta)) return;
        Files.createDirectories(packRoot);
        int packFormat = SharedConstants.getGameVersion().getResourceVersion(ResourceType.SERVER_DATA);
        String json = "{\"pack\":{\"pack_format\":" + packFormat
                + ",\"description\":\"Wathe Utils generated maps\"}}";
        Files.writeString(meta, json, StandardCharsets.UTF_8);
    }

    private static boolean enableGeneratedPack(MinecraftServer server) {
        if (!server.getDataPackManager().getEnabledIds().contains(PACK_PROFILE_ID)) {
            server.getDataPackManager().scanPacks();
            if (!server.getDataPackManager().enable(PACK_PROFILE_ID)) {
                WatheUtils.LOGGER.warn("Generated map pack {} was not found after saving", PACK_PROFILE_ID);
                return false;
            }
        }
        return true;
    }

    private static void reloadGeneratedPack(MinecraftServer server) {
        server.reloadResources(server.getDataPackManager().getEnabledIds())
                .exceptionally(throwable -> {
                    WatheUtils.LOGGER.error("Could not reload the generated map pack", throwable);
                    return null;
                });
    }

    private static Result fail(ServerPlayerEntity player, List<String> problems, boolean announce) {
        WatheUtils.LOGGER.warn("Map save by {} failed: {}", player.getName().getString(), problems);
        if (announce) {
            player.sendMessage(Text.literal("Cannot save map:").formatted(Formatting.RED), false);
            for (String problem : problems) {
                player.sendMessage(Text.literal("- " + problem).formatted(Formatting.RED), false);
            }
        }
        return new Result(false, problems, null, null);
    }
}
