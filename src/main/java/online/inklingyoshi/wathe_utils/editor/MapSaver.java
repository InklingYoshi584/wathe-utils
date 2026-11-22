package online.inklingyoshi.wathe_utils.editor;

import dev.doctor4t.wathe.api.WatheMapEffects;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.SharedConstants;
import net.minecraft.block.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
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

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Turns a selection plus save-block settings into a map file under the generated
 * datapack. Saving requires creative mode and is limited to one successful save per
 * player per second.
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
     * Validates and writes the map. All failures are reported to the player as chat lines
     * and returned in the result.
     */
    public static Result save(ServerPlayerEntity player, MapEditorBlockEntity editor) {
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(editor, "editor");

        if (!player.isCreative()) {
            return fail(player, List.of("Saving requires creative mode."));
        }

        long now = System.nanoTime();
        Long last = LAST_SAVE_NANOS.get(player.getUuid());
        if (last != null && now - last < SAVE_COOLDOWN_NANOS) {
            return fail(player, List.of("Wait a moment before saving again."));
        }

        MinecraftServer server = player.getServer();
        if (server == null) {
            return fail(player, List.of("The server is not available."));
        }

        List<String> problems = new ArrayList<>();
        if (!player.getServerWorld().getRegistryKey().equals(World.OVERWORLD)) {
            problems.add("Maps can only be saved in the overworld.");
        }

        EditorSelection.Selection selection = EditorSelection.get(player);
        problems.addAll(MapValidation.validate(selection, editor));
        if (!problems.isEmpty()) {
            return fail(player, problems);
        }

        String path = MapValidation.normalizeMapId(editor.mapId());
        WatheUtilsServerConfig config = WatheUtilsServerConfig.get();
        Identifier mapId;
        try {
            mapId = Identifier.of(config.mapNamespace, path);
        } catch (RuntimeException e) {
            return fail(player, List.of("The configured map namespace is invalid: " + config.mapNamespace));
        }

        BlockPos min = selection.min().orElseThrow();
        BlockPos max = selection.max().orElseThrow();
        Vec3i size = new Vec3i(
                max.getX() - min.getX() + 1,
                max.getY() - min.getY() + 1,
                max.getZ() - min.getZ() + 1);

        Box absolutePlayArea = editor.playArea() == null ? selection.box().orElseThrow() : editor.playArea();
        Box relativePlayArea = new Box(
                absolutePlayArea.minX - min.getX(),
                absolutePlayArea.minY - min.getY(),
                absolutePlayArea.minZ - min.getZ(),
                absolutePlayArea.maxX - min.getX(),
                absolutePlayArea.maxY - min.getY(),
                absolutePlayArea.maxZ - min.getZ());

        BlockPos arrivalPos = editor.arrivalPos();
        BlockPos spectatorPos = editor.spectatorPos();
        // The save block stores the recorded positions; facing comes from the author at
        // the moment of saving because the editor does not persist separate rotations.
        MapPoint arrival = new MapPoint(
                new Vec3i(
                        arrivalPos.getX() - min.getX(),
                        arrivalPos.getY() - min.getY(),
                        arrivalPos.getZ() - min.getZ()),
                player.getYaw(),
                player.getPitch());
        MapPoint spectator = new MapPoint(
                new Vec3i(
                        spectatorPos.getX() - min.getX(),
                        spectatorPos.getY() - min.getY(),
                        spectatorPos.getZ() - min.getZ()),
                player.getYaw(),
                player.getPitch());

        String name = editor.mapName().isBlank() ? path : editor.mapName().trim();
        String author = editor.author().isBlank() ? player.getName().getString() : editor.author().trim();

        List<ItemStack> items = new ArrayList<>();
        for (ItemStack stack : editor.items()) {
            if (stack != null && !stack.isEmpty()) {
                items.add(stack.copy());
            }
        }

        MapVariables variables = new MapVariables(
                arrival,
                spectator,
                relativePlayArea,
                WatheMapEffects.GENERIC_ID,
                MapVariables.KEEP_TIME,
                MapVariables.KEEP_WEATHER,
                editor.modes(),
                editor.defaultMode(),
                editor.minPlayers(),
                editor.maxPlayers());

        NbtCompound structure = null;
        if (!editor.isStatic()) {
            if (!areChunksLoaded(player.getServerWorld(), min, max)) {
                return fail(player, List.of(
                        "Some chunks in the selection are not loaded; move closer or load them first."));
            }
            try {
                StructureTemplate template = new StructureTemplate();
                template.saveFromWorld(player.getServerWorld(), min, size, true, Blocks.STRUCTURE_VOID);
                structure = template.writeNbt(new NbtCompound());
            } catch (RuntimeException e) {
                WatheUtils.LOGGER.error("Could not capture map {} from {} (size {})", mapId, min, size, e);
                return fail(player, List.of("Could not capture the selection; check that its chunks are loaded."));
            }
        }

        MapDefinition map = new MapDefinition(
                mapId,
                MapDefinition.CURRENT_FORMAT,
                name,
                author,
                editor.color(),
                editor.icon(),
                editor.isStatic(),
                variables,
                structure,
                items,
                false);

        Path file = mapsDirectory(server).resolve(path + ".nbt");
        try {
            writePackMetadata(server);
            MapCodec.writeFile(file, map);
        } catch (IOException | RuntimeException e) {
            WatheUtils.LOGGER.error("Could not save map {} to {}", mapId, file, e);
            return fail(player, List.of("Could not write the map file: " + e.getMessage()));
        }

        LAST_SAVE_NANOS.put(player.getUuid(), System.nanoTime());
        WatheUtils.LOGGER.info("Saved map {} ({} blocks) to {}", mapId, selection.volume(), file);

        boolean packEnabled = enableGeneratedPack(server);
        String shownPath = server.getSavePath(WorldSavePath.ROOT)
                .relativize(file).toString().replace('\\', '/');
        if (config.reloadOnSave) {
            player.sendMessage(Text.literal("Saved map " + path + " to " + shownPath + "; reloading data packs.")
                    .formatted(Formatting.GREEN), false);
            reloadGeneratedPack(server);
        } else if (packEnabled) {
            player.sendMessage(Text.literal("Saved map " + path + " to " + shownPath + ". Run /reload to load it.")
                    .formatted(Formatting.GREEN), false);
        } else {
            player.sendMessage(Text.literal("Saved map " + path + " to " + shownPath
                            + ". Enable the generated pack, then run /reload to load it.")
                    .formatted(Formatting.GREEN), false);
        }
        return new Result(true, List.of(), mapId, file);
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
        server.getDataPackManager().scanPacks();
        if (server.getDataPackManager().enable(PACK_PROFILE_ID)) {
            return true;
        }
        WatheUtils.LOGGER.warn("Generated map pack {} was not found after saving", PACK_PROFILE_ID);
        return false;
    }

    private static void reloadGeneratedPack(MinecraftServer server) {
        server.reloadResources(server.getDataPackManager().getEnabledIds())
                .exceptionally(throwable -> {
                    WatheUtils.LOGGER.error("Could not reload the generated map pack", throwable);
                    return null;
                });
    }

    private static Result fail(ServerPlayerEntity player, List<String> problems) {
        player.sendMessage(Text.literal("Cannot save map:").formatted(Formatting.RED), false);
        for (String problem : problems) {
            player.sendMessage(Text.literal("- " + problem).formatted(Formatting.RED), false);
        }
        return new Result(false, problems, null, null);
    }
}
