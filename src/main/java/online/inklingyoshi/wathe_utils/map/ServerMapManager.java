package online.inklingyoshi.wathe_utils.map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.doctor4t.wathe.cca.MapVariablesWorldComponent;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtDouble;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerChunkManager;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.structure.StructurePlacementData;
import net.minecraft.structure.StructureTemplate;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.Vec3i;
import net.minecraft.util.math.random.Random;
import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.config.WatheUtilsServerConfig;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The single overworld stage. Dynamic maps are pasted so that the structure's minimum X
 * and Y land on the world's paste anchor and its wheel Z centre lands on the anchor's Z,
 * with the map's saved paste offset applied as a nudge; coordinates stay relative and no
 * two maps have to agree on where they live in the world. Static maps keep the legacy
 * lobby-corner origin.
 */
public final class ServerMapManager implements MapManager {
    /** A paste that takes longer than this is worth a warning: it froze the server tick. */
    private static final long SLOW_PASTE_MILLIS = 200L;

    /** The game disables the weather cycle, so the applied weather has to outlast a round. */
    private static final int CLEAR_WEATHER_TICKS = 1_000_000;
    private static final int RAIN_WEATHER_TICKS = 1_000_000;

    /** How often a paste retries the region load before giving up. */
    private static final int LOAD_ATTEMPTS = 4;

    /**
     * True while the staged map uses a moving train effect. Wathe locks train doors whenever
     * the train speed is non-zero, and this flag lets players open them anyway, so a moving
     * map stays playable.
     */
    private boolean movingScene;
    /** Whether the staged scene wants its steel doors shut, so the jam can be refreshed. */
    private boolean steelDoorsShouldLock;
    /** Steel door positions of the current paste, cached because the bounds are huge. */
    private List<BlockPos> steelDoorCache;
    private String steelDoorCacheMap;
    /**
     * Players who chose the lobby while a round runs. Wathe measures everybody who is alive
     * and not spectating, so without this they are pulled back into the play area and forced
     * back into spectator mode every tick.
     */
    private final java.util.Set<java.util.UUID> lobbyResidents = new java.util.HashSet<>();

    /** The staged times of day in world ticks; daylight (6000) is the default in the snap. */
    private static final int SUNDOWN_TICKS = 12800;
    private static final int NIGHT_TICKS = 18000;

    private static final ServerMapManager INSTANCE = new ServerMapManager();

    /** Set while the integrated or dedicated server runs; a paste cannot happen without it. */
    private static MinecraftServer server;

    static {
        // A moving train locks its doors through Wathe's speed rule; this event is the
        // supported override, so a round on a moving map is not sealed inside the carriages.
        // It only applies once the round is really running: during the warmup the train is
        // already staged and its doors must stay shut.
        dev.doctor4t.wathe.api.event.AllowPlayerOpenLockedDoor.EVENT.register(
                player -> !INSTANCE.steelDoorsShouldLock);
        // The stage is server-only state, but the class lives in the common source set, so
        // it tracks the server through the lifecycle events instead of assuming an entrypoint.
        ServerLifecycleEvents.SERVER_STARTED.register(started -> {
            server = started;
            // A new world has nothing pasted yet, whatever the previous one left behind.
            INSTANCE.lastMin = null;
            INSTANCE.lastMax = null;
            INSTANCE.lastFailure = null;
            INSTANCE.currentVariables = null;
            INSTANCE.currentMapId = null;
            INSTANCE.cachedOriginMapId = null;
            INSTANCE.cachedOrigin = null;
            // A snapshot on disk means the previous session died with a map staged: put the
            // lobby's variables back before anything reads them.
            INSTANCE.healStagedLobby(started);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(stopping -> {
            // Restore the lobby's geometry before the world saves, so a staged custom map
            // cannot permanently overwrite an official map's play area.
            server = stopping;
            INSTANCE.unstage();
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
            server = null;
            INSTANCE.lastMin = null;
            INSTANCE.lastMax = null;
            INSTANCE.lastFailure = null;
            INSTANCE.currentVariables = null;
            INSTANCE.currentMapId = null;
            INSTANCE.cachedOriginMapId = null;
            INSTANCE.cachedOrigin = null;
        });
    }

    private BlockPos lastMin;
    private BlockPos lastMax;
    private String lastFailure;
    private MapVariables currentVariables;
    private Identifier currentMapId;
    /** Origin of the last computed map, so apply-variables does not rescan the structure. */
    private Identifier cachedOriginMapId;
    private BlockPos cachedOrigin;

    /** Lobby geometry from before the first staged map, restored by {@link #unstage()}. */
    private MapVariablesWorldComponent.PosWithOrientation savedSpectatorSpawn;
    private MapVariablesWorldComponent.PosWithOrientation savedSpawnPos;
    private Box savedPlayArea;
    private Vec3i savedPlayAreaOffset;

    /**
     * The lobby snapshot on disk. The staged geometry lives in the world component, so an
     * autosave during a round writes it into level.dat; a crash then leaves the arena as the
     * lobby's play area with no in-memory value to restore. The file keeps the real lobby
     * geometry across restarts.
     */
    private static final Path LOBBY_SNAPSHOT = FabricLoader.getInstance().getConfigDir()
            .resolve("wathe_utils-lobby-snapshot.json");

    private ServerMapManager() {
    }

    public static ServerMapManager get() {
        return INSTANCE;
    }

    @Override
    public BlockPos stageOrigin() {
        return WatheUtilsServerConfig.get().stageOriginPos();
    }

    /**
     * The world's paste anchor: a structure's minimum X and Y land at {@code x}/{@code y},
     * and its wheel Z centre lands at {@code z}. An explicit component wins; then the stage
     * origin recorded with {@code /wathe_utils stage}; otherwise the lobby play area supplies
     * a default one block above its floor and at its centre. Null only when none exists.
     */
    public BlockPos pasteAnchor() {
        MinecraftServer minecraftServer = server;
        if (minecraftServer != null) {
            PasteAnchorComponent component = PasteAnchorComponent.KEY.get(minecraftServer.getOverworld());
            if (component.isSet()) {
                return component.anchor();
            }
        }
        BlockPos stage = stageOrigin();
        if (stage != null) return stage;
        Box yard = lobbyPlayArea();
        if (yard == null) return null;
        return new BlockPos(
                (int) Math.floor(yard.minX),
                (int) Math.floor(yard.minY) + 1,
                (int) Math.floor((yard.minZ + yard.maxZ) / 2.0));
    }

    /** Stores the world's paste anchor; the next origin computation picks it up. */
    public void setPasteAnchor(BlockPos pos) {
        MinecraftServer minecraftServer = server;
        if (minecraftServer == null || pos == null) return;
        PasteAnchorComponent.KEY.get(minecraftServer.getOverworld()).set(pos);
        invalidateOriginCache();
    }

    /** Drops the cached paste origin after anything the anchor derives from changes. */
    private void invalidateOriginCache() {
        cachedOriginMapId = null;
        cachedOrigin = null;
    }

    /**
     * Where a map is pasted: the effective anchor plus the map's saved paste offset. A
     * structure additionally puts its wheel Z centre (or the middle of its depth) on the
     * anchor's Z. Static maps keep the legacy lobby-corner origin. The result is cached per
     * map id because reading the structure's block list is expensive. Null when the lobby
     * play area is unknown.
     */
    public BlockPos pasteOrigin(MapDefinition map) {
        if (map == null) return null;
        Identifier id = map.id();
        if (cachedOrigin != null && id.equals(cachedOriginMapId)) {
            return cachedOrigin;
        }
        NbtCompound structure = map.hasStructure() ? map.structure() : null;
        Vec3i size = structure == null ? null : structureSize(structure);
        BlockPos origin = pasteOrigin(map.variables(), structure, size);
        if (origin != null) {
            cachedOriginMapId = id;
            cachedOrigin = origin;
        }
        return origin;
    }

    /** The origin rule proper; {@code structure} is null for maps that are already built in. */
    private BlockPos pasteOrigin(MapVariables variables, NbtCompound structure, Vec3i size) {
        Box yard = lobbyPlayArea();
        if (yard == null) return null;
        Vec3i offset = variables == null ? Vec3i.ZERO : variables.pasteOffset();
        if (structure == null) {
            return new BlockPos(
                    (int) Math.floor(yard.minX) + offset.getX(),
                    (int) Math.floor(yard.minY) + offset.getY(),
                    (int) Math.floor(yard.minZ) + offset.getZ());
        }
        BlockPos anchor = pasteAnchor();
        if (anchor == null) return null;
        Double wheelZ = wheelCentreZ(structure);
        double centre;
        if (wheelZ != null) {
            centre = wheelZ;
        } else if (size != null) {
            centre = size.getZ() / 2.0;
        } else {
            return null;
        }
        return new BlockPos(
                anchor.getX() + offset.getX(),
                anchor.getY() + offset.getY(),
                (int) Math.floor(anchor.getZ() - centre) + offset.getZ());
    }

    static Vec3i structureSize(NbtCompound structure) {
        NbtList size = structure.getList(StructureTemplate.SIZE_KEY, NbtElement.INT_TYPE);
        if (size.size() != 3) return null;
        return new Vec3i(size.getInt(0), size.getInt(1), size.getInt(2));
    }

    /**
     * The exclusive block box an editor paste writes for {@code map}: the editor block's own
     * cell shifted one block on +X, sized by the structure, so the block itself never sits
     * inside the region the paste clears. Null when the map has no structure or no usable
     * size.
     */
    public Box pasteFootprint(MapDefinition map, BlockPos editorPos) {
        if (map == null || !map.hasStructure() || editorPos == null) return null;
        Vec3i size = structureSize(map.structure());
        if (size == null || size.getX() <= 0 || size.getY() <= 0 || size.getZ() <= 0) {
            return null;
        }
        BlockPos min = editorPos.add(1, 0, 0);
        BlockPos max = min.add(size.getX() - 1, size.getY() - 1, size.getZ() - 1);
        return boxOf(min, max);
    }

    /**
     * The Z midpoint of every {@code wathe:wheel} block in the structure, or null when the
     * structure has none. The plain box centre is the caller's fallback.
     */
    private static Double wheelCentreZ(NbtCompound structure) {
        NbtList palette = structure.getList(StructureTemplate.PALETTE_KEY, NbtElement.COMPOUND_TYPE);
        boolean[] wheels = new boolean[palette.size()];
        boolean anyWheel = false;
        for (int i = 0; i < palette.size(); i++) {
            if ("wathe:wheel".equals(palette.getCompound(i).getString("Name"))) {
                wheels[i] = true;
                anyWheel = true;
            }
        }
        if (!anyWheel) return null;

        NbtList blocks = structure.getList(StructureTemplate.BLOCKS_KEY, NbtElement.COMPOUND_TYPE);
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (int i = 0; i < blocks.size(); i++) {
            NbtCompound block = blocks.getCompound(i);
            int state = block.getInt("state");
            if (state < 0 || state >= wheels.length || !wheels[state]) continue;
            NbtList pos = block.getList("pos", NbtElement.INT_TYPE);
            if (pos.size() != 3) continue;
            int z = pos.getInt(2);
            minZ = Math.min(minZ, z);
            maxZ = Math.max(maxZ, z);
        }
        if (minZ > maxZ) return null;
        return (minZ + maxZ) / 2.0;
    }

    /** The lobby play area: the saved snapshot if there is one, else the live component. */
    public Box lobbyPlayArea() {
        if (savedPlayArea == null) {
            loadLobbySnapshot();
        }
        if (savedPlayArea != null) return savedPlayArea;
        MapVariablesWorldComponent areas = liveComponent();
        return areas == null ? null : areas.getPlayArea();
    }

    @Override
    public void setStageOrigin(BlockPos pos) {
        WatheUtilsServerConfig.get().setStageOrigin(pos);
        WatheUtilsServerConfig.save();
        WatheUtils.LOGGER.info("Stage origin set to {} {} {}", pos.getX(), pos.getY(), pos.getZ());
    }

    /** Why the last {@link #paste(MapDefinition)} failed, or null when it succeeded. */
    public String lastFailure() {
        return lastFailure;
    }

    /**
     * Variables of the map currently staged: the last successful paste, or the last applied
     * variables when a static map was staged. Null until a map has been staged.
     */
    public MapVariables currentVariables() {
        return currentVariables;
    }

    /** Id of the map {@link #currentVariables()} belongs to, or null when none is staged. */
    public Identifier currentMapId() {
        return currentMapId;
    }

    @Override
    public boolean paste(MapDefinition map) {
        lastFailure = null;
        if (map == null) {
            return fail("(none)", "no map was given");
        }
        if (map.isStatic()) {
            // Built into the world already: nothing to paste, and clearing it would destroy it.
            WatheUtils.LOGGER.info("Map {} is static; only its variables are applied", map.id());
            setCurrent(map);
            return true;
        }
        if (!map.hasStructure()) {
            return fail(map.id().toString(), "the map has no structure NBT");
        }

        MinecraftServer minecraftServer = server;
        if (minecraftServer == null) {
            return fail(map.id().toString(), "the server is not running");
        }

        long startedAt = System.nanoTime();
        NbtCompound tag = map.structure();
        ServerWorld world = minecraftServer.getOverworld();

        StructureTemplate template;
        try {
            template = readTemplate(world, tag);
        } catch (RuntimeException e) {
            return fail(map.id().toString(), "could not read the structure NBT (" + e + ")");
        }

        Vec3i size = template.getSize();
        if (size.getX() <= 0 || size.getY() <= 0 || size.getZ() <= 0) {
            return fail(map.id().toString(), "the structure size is " + size);
        }
        boolean hasBlocks = !tag.getList(StructureTemplate.BLOCKS_KEY, NbtElement.COMPOUND_TYPE).isEmpty();
        boolean hasEntities = !tag.getList(StructureTemplate.ENTITIES_KEY, NbtElement.COMPOUND_TYPE).isEmpty();
        if (!hasBlocks && !hasEntities) {
            return fail(map.id().toString(), "the structure has no blocks and no entities");
        }

        BlockPos origin = pasteOrigin(map.variables(), tag, size);
        if (origin == null) {
            return fail(map.id().toString(),
                    "the lobby play area is unknown; set it with /wathe_utils lobby-stock or lobby-area first");
        }
        cachedOriginMapId = map.id();
        cachedOrigin = origin;

        BlockPos max = origin.add(size.getX() - 1, size.getY() - 1, size.getZ() - 1);
        Box footprint = boxOf(origin, max);

        // The previous map may reach further than the new one, so both regions are loaded
        // and cleared; otherwise leftover armor stands and dropped items stay behind.
        Set<ChunkPos> chunks = new LinkedHashSet<>();
        Box previous = lastMin == null || lastMax == null ? null : boxOf(lastMin, lastMax);
        if (previous != null) collectChunks(previous, chunks);
        collectChunks(footprint, chunks);

        List<ChunkPos> forced = forceLoad(world, chunks);
        try {
            if (!awaitLoaded(world, chunks)) {
                return fail(map.id().toString(), "the stage chunks did not finish loading");
            }

            int discarded = 0;
            // Every paste starts from the bare lobby: wiping the whole play area first means
            // the new map never inherits the previous map's blocks.
            int cleared = clearPlayArea(world);
            if (previous != null) discarded += discardEntities(world, previous);
            discarded += discardEntities(world, footprint);

            // Like a vanilla structure block: no entity spawning (we filter those ourselves),
            // no neighbor updates and only listener notifications, so a paste stays cheap.
            StructurePlacementData placement = new StructurePlacementData().setIgnoreEntities(true);
            Random random = Random.create(map.id().hashCode());
            boolean placed = template.place(world, origin, origin, placement, random, Block.NOTIFY_LISTENERS);
            if (hasBlocks && !placed) {
                return fail(map.id().toString(), "vanilla structure placement refused the template");
            }

            int spawned = spawnEntities(world, tag, origin);
            lastMin = origin;
            lastMax = max;
            setCurrent(map);

            long elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000L;
            if (elapsedMillis > SLOW_PASTE_MILLIS) {
                WatheUtils.LOGGER.warn("Pasting map {} took {} ms", map.id(), elapsedMillis);
            } else {
                WatheUtils.LOGGER.info("Pasted map {} at {} ({} ms)", map.id(), format(origin), elapsedMillis);
            }
            WatheUtils.LOGGER.info("Stage cleanup for {}: {} entities removed, {} blocks cleared, {} spawned",
                    map.id(), discarded, cleared, spawned);
            return true;
        } catch (RuntimeException e) {
            return fail(map.id().toString(), "unexpected error while pasting (" + e + ")");
        } finally {
            ServerChunkManager chunkManager = world.getChunkManager();
            for (ChunkPos pos : forced) chunkManager.setChunkForced(pos, false);
        }
    }

    /** Bounds of the last pasted structure, or null when nothing is staged. */
    public Box stagedBounds() {
        return lastMin == null || lastMax == null ? null : boxOf(lastMin, lastMax);
    }

    /**
     * Pastes a map's structure for the editor without staging it: loads and clears only
     * the structure's own footprint, places its blocks and the same filtered entities as a
     * round paste, and leaves the play area, the map variables and the round's staging
     * state untouched. The origin is the anchor-derived one shifted one block on +X, so a
     * block at the structure's minimum corner stays outside the cleared region.
     *
     * @return the world origin the structure was placed at, or null on failure (the reason
     *         is logged; {@link #lastFailure()} is reserved for the round paste)
     */
    public BlockPos pasteForEditor(MapDefinition map, BlockPos editorPos) {
        if (map == null) {
            return editorPasteFailure("(none)", "no map was given");
        }
        if (editorPos == null) {
            return editorPasteFailure(map.id().toString(), "the editor position is unknown");
        }
        if (!map.hasStructure()) {
            return editorPasteFailure(map.id().toString(), "the map has no structure NBT");
        }
        MinecraftServer minecraftServer = server;
        if (minecraftServer == null) {
            return editorPasteFailure(map.id().toString(), "the server is not running");
        }
        ServerWorld world = minecraftServer.getOverworld();
        NbtCompound tag = map.structure();

        StructureTemplate template;
        try {
            template = readTemplate(world, tag);
        } catch (RuntimeException e) {
            return editorPasteFailure(map.id().toString(),
                    "could not read the structure NBT (" + e + ")");
        }
        Vec3i size = template.getSize();
        if (size.getX() <= 0 || size.getY() <= 0 || size.getZ() <= 0) {
            return editorPasteFailure(map.id().toString(), "the structure size is " + size);
        }
        boolean hasBlocks = !tag.getList(StructureTemplate.BLOCKS_KEY, NbtElement.COMPOUND_TYPE).isEmpty();
        boolean hasEntities = !tag.getList(StructureTemplate.ENTITIES_KEY, NbtElement.COMPOUND_TYPE).isEmpty();
        if (!hasBlocks && !hasEntities) {
            return editorPasteFailure(map.id().toString(),
                    "the structure has no blocks and no entities");
        }

        BlockPos origin = editorPos.add(1, 0, 0);
        BlockPos max = origin.add(size.getX() - 1, size.getY() - 1, size.getZ() - 1);
        Box footprint = boxOf(origin, max);

        Set<ChunkPos> chunks = new LinkedHashSet<>();
        collectChunks(footprint, chunks);
        List<ChunkPos> forced = forceLoad(world, chunks);
        try {
            if (!awaitLoaded(world, chunks)) {
                return editorPasteFailure(map.id().toString(),
                        "the paste chunks did not finish loading");
            }
            int cleared = clearBlocks(world, origin, max);
            StructurePlacementData placement = new StructurePlacementData().setIgnoreEntities(true);
            boolean placed = template.place(world, origin, origin, placement,
                    Random.create(map.id().hashCode()), Block.NOTIFY_LISTENERS);
            if (hasBlocks && !placed) {
                return editorPasteFailure(map.id().toString(),
                        "vanilla structure placement refused the template");
            }
            int spawned = spawnEntities(world, tag, origin);
            WatheUtils.LOGGER.info(
                    "Editor paste of map {} at {}: {} blocks cleared, {} entities spawned",
                    map.id(), format(origin), cleared, spawned);
            return origin;
        } catch (RuntimeException e) {
            return editorPasteFailure(map.id().toString(),
                    "unexpected error while pasting (" + e + ")");
        } finally {
            ServerChunkManager chunkManager = world.getChunkManager();
            for (ChunkPos pos : forced) chunkManager.setChunkForced(pos, false);
        }
    }

    /** Logs an editor paste failure without disturbing the round paste's stored failure. */
    private BlockPos editorPasteFailure(String mapId, String reason) {
        WatheUtils.LOGGER.error("Could not editor-paste map {}: {}", mapId, reason);
        return null;
    }

    /**
     * Applies the round's scene at warmup: the map's motion (a Harpy Express effect moves the
     * train, the generic one keeps it still), daytime, and the steel-door lock.
     */
    public void applyScene(MapVariables variables) {
        MinecraftServer current = server;
        ServerWorld world = current == null ? null : current.getOverworld();
        if (world == null || variables == null) return;
        boolean moving = isMovingEffect(variables.mapEffect());
        // The speed belongs to Wathe: its map effect sets it, and its config decides how fast
        // the train runs. Warmup is always staged in daylight, whatever the map presets, so
        // players load into a lit arena; the preset takes over when the round starts.
        applyDaylight();
        movingScene = moving;
        // The doors stay as the map pasted them during the warmup; the lock is applied when
        // the round actually starts, so boarding is not done through closed doors.
        steelDoorsShouldLock = variables.steelDoorsLocked() || moving;
        // A new scene may sit at a different offset, so the door positions are re-scanned.
        steelDoorCache = null;
        steelDoorCacheMap = null;
    }

    /** Applies the scene's door rule, e.g. once Wathe has really started the round. */
    public void applySteelDoorLock() {
        lockSteelDoors(steelDoorsShouldLock);
    }

    /**
     * Re-shuts and re-jams the steel doors. Wathe's jam lasts one minute
     * ({@code GameConstants.JAMMED_DOOR_TIME}), so a round longer than that would let players
     * open the train again; the round manager calls this every second.
     */
    public void refreshSteelDoorLock() {
        if (!steelDoorsShouldLock) return;
        MinecraftServer current = server;
        ServerWorld world = current == null ? null : current.getOverworld();
        if (world == null || steelDoorCache == null) return;
        for (BlockPos pos : steelDoorCache) {
            if (!(world.getBlockEntity(pos) instanceof dev.doctor4t.wathe.block_entity.DoorBlockEntity door)) {
                continue;
            }
            // A door somebody already opened stays open: re-jamming it here would slam it in
            // their face every second, which also undid a legitimate lockpick.
            if (door.isOpen()) continue;
            door.jam();
        }
    }

    /** Daylight for the warmup window: the world clock and Wathe's train sky. */
    public void applyDaylight() {
        MinecraftServer current = server;
        ServerWorld world = current == null ? null : current.getOverworld();
        if (world == null) return;
        try {
            dev.doctor4t.wathe.cca.TrainWorldComponent train =
                    dev.doctor4t.wathe.cca.TrainWorldComponent.KEY.get(world);
            train.setTimeOfDay(dev.doctor4t.wathe.cca.TrainWorldComponent.TimeOfDay.DAY);
        } catch (RuntimeException e) {
            WatheUtils.LOGGER.warn("Could not set the train sky to day", e);
        }
        world.setTimeOfDay(MapVariables.DAY_TICKS);
    }

    /**
     * Puts the map's time preset into the world and Wathe's train sky; the round start uses it
     * so a night map really runs at night.
     */
    public void applyTimeOfDay(MapVariables variables) {
        if (variables == null) return;
        applyTimeOfDay(MapVariables.snapTimeOfDay(variables.timeOfDay()));
    }

    /**
     * Puts a specific time of day into the world and Wathe's train sky. The round start uses
     * this with the mode's own choice, so a loose ends round stays at sundown after Wathe
     * initializes instead of falling back to the map preset.
     */
    public void applyTimeOfDay(int ticks) {
        MinecraftServer current = server;
        ServerWorld world = current == null ? null : current.getOverworld();
        if (world == null) return;
        try {
            dev.doctor4t.wathe.cca.TrainWorldComponent train =
                    dev.doctor4t.wathe.cca.TrainWorldComponent.KEY.get(world);
            train.setTimeOfDay(trainTimeOfDay(ticks));
        } catch (RuntimeException e) {
            WatheUtils.LOGGER.warn("Could not set the train sky", e);
        }
        world.setTimeOfDay(ticks);
    }

    /** Maps one of the staged time presets to Wathe's train time of day. */
    private static dev.doctor4t.wathe.cca.TrainWorldComponent.TimeOfDay trainTimeOfDay(int ticks) {
        return switch (ticks) {
            case SUNDOWN_TICKS -> dev.doctor4t.wathe.cca.TrainWorldComponent.TimeOfDay.SUNDOWN;
            case NIGHT_TICKS -> dev.doctor4t.wathe.cca.TrainWorldComponent.TimeOfDay.NIGHT;
            default -> dev.doctor4t.wathe.cca.TrainWorldComponent.TimeOfDay.DAY;
        };
    }

    /** Whether the effect id belongs to a moving Harpy Express train. */
    private static boolean isMovingEffect(Identifier effect) {
        if (effect == null) return false;
        return effect.equals(dev.doctor4t.wathe.api.WatheMapEffects.HARPY_EXPRESS_DAY_ID)
                || effect.equals(dev.doctor4t.wathe.api.WatheMapEffects.HARPY_EXPRESS_NIGHT_ID)
                || effect.equals(dev.doctor4t.wathe.api.WatheMapEffects.HARPY_EXPRESS_SUNDOWN_ID);
    }

    /**
     * Makes a verified standing spot the map's spawn. Wathe places participants, and every
     * respawn, on this point; leaving it at the authored arrival puts them in the doorway the
     * staging just avoided.
     */
    public void alignSpawn(BlockPos spot, float yaw, float pitch) {
        MinecraftServer current = server;
        ServerWorld world = current == null ? null : current.getOverworld();
        if (world == null) return;
        try {
            MapVariablesWorldComponent areas = MapVariablesWorldComponent.KEY.get(world);
            if (areas == null) return;
            areas.setSpawnPos(new MapVariablesWorldComponent.PosWithOrientation(
                    Vec3d.of(spot).add(0.5, 0.0, 0.5), yaw, pitch));
            WatheUtils.LOGGER.info("Map spawn aligned with the staged spot {}, {}, {}",
                    spot.getX(), spot.getY(), spot.getZ());
        } catch (RuntimeException e) {
            WatheUtils.LOGGER.warn("Could not align the map spawn", e);
        }
    }

    /** Whether the staged scene wants its steel doors shut. */
    public boolean steelDoorsLocked() {
        return steelDoorsShouldLock;
    }

    /** Marks a player as living in the lobby rather than in the round. */
    public void markLobbyResident(java.util.UUID playerId) {
        if (playerId != null && lobbyResidents.add(playerId)) {
            WatheUtils.LOGGER.debug("Lobby resident marked: {}", playerId);
        }
    }

    /** Whether this player asked for the lobby during the current round. */
    public boolean isLobbyResident(java.util.UUID playerId) {
        return playerId != null && lobbyResidents.contains(playerId);
    }

    /** Forgets every lobby release, e.g. when the lobby goes idle or a round starts. */
    public void clearLobbyResidents() {
        if (!lobbyResidents.isEmpty()) {
            WatheUtils.LOGGER.debug("Lobby residents cleared: {}", lobbyResidents.size());
            lobbyResidents.clear();
        }
    }

    /** Forgets the lobby release, e.g. when the player queues for the next round. */
    public void clearLobbyResident(java.util.UUID playerId) {
        if (playerId != null && lobbyResidents.remove(playerId)) {
            WatheUtils.LOGGER.debug("Lobby resident cleared: {}", playerId);
        }
    }

    /** Whether the staged map uses a moving train effect. */
    public boolean isMovingScene() {
        return movingScene;
    }

    /** Jams every steel door inside the staged bounds, or clears the jam on them. */
    public void lockSteelDoors(boolean locked) {
        MinecraftServer current = server;
        ServerWorld world = current == null ? null : current.getOverworld();
        Box bounds = stagedBounds();
        if (world == null || bounds == null) return;
        List<BlockPos> doors = stagedSteelDoors(world, bounds);
        int changed = 0;
        int shut = 0;
        for (BlockPos pos : doors) {
            if (!(world.getBlockEntity(pos) instanceof dev.doctor4t.wathe.block_entity.DoorBlockEntity door)) {
                continue;
            }
            if (locked) {
                // jam() itself shuts an open door through toggle(false); writing the field
                // first would skip that and leave the door standing open.
                if (door.isOpen()) shut++;
                door.jam();
            } else if (door.isJammed()) {
                door.setJammed(0);
            }
            changed++;
        }
        if (locked && shut > 0) {
            WatheUtils.LOGGER.debug("Closed {} of {} steel door(s) in the staged map", shut, changed);
        } else if (!locked) {
            WatheUtils.LOGGER.debug("Released {} steel door(s) in the staged map", changed);
        }
    }

    /**
     * The steel doors inside the staged bounds. The bounds cover about a million positions, so
     * the list is cached for the lifetime of the paste: the per-second jam refresh walks it
     * instead of rescanning the whole map.
     */
    private List<BlockPos> stagedSteelDoors(ServerWorld world, Box bounds) {
        String staged = currentMapId == null ? null : currentMapId.toString();
        if (steelDoorCache != null && staged != null && staged.equals(steelDoorCacheMap)) {
            return steelDoorCache;
        }
        BlockPos min = new BlockPos((int) Math.floor(bounds.minX), (int) Math.floor(bounds.minY),
                (int) Math.floor(bounds.minZ));
        BlockPos max = new BlockPos((int) Math.ceil(bounds.maxX), (int) Math.ceil(bounds.maxY),
                (int) Math.ceil(bounds.maxZ));
        List<BlockPos> found = new ArrayList<>();
        for (BlockPos pos : BlockPos.iterate(min, max)) {
            if (isSteelDoor(world.getBlockState(pos))) {
                found.add(pos.toImmutable());
            }
        }
        steelDoorCache = found;
        steelDoorCacheMap = staged;
        return found;
    }

    /** How many of the staged steel doors are jammed and shut, for the status command. */
    public String steelDoorSummary() {
        MinecraftServer current = server;
        ServerWorld world = current == null ? null : current.getOverworld();
        if (world == null || steelDoorCache == null) return "steelDoors=unknown";
        int jammed = 0;
        int open = 0;
        for (BlockPos pos : steelDoorCache) {
            if (world.getBlockEntity(pos) instanceof dev.doctor4t.wathe.block_entity.DoorBlockEntity door) {
                if (door.isJammed()) jammed++;
                if (door.isOpen()) open++;
            }
        }
        return "steelDoors=" + steelDoorCache.size() + " jammed=" + jammed + " open=" + open;
    }

    /** Wathe's steel train doors are the ones that may be jammed; small wood and glass doors are not. */
    private static boolean isSteelDoor(net.minecraft.block.BlockState state) {
        return state.getBlock() instanceof dev.doctor4t.wathe.block.TrainDoorBlock;
    }

    /** Ends the round's scene: the train stops and every jammed door is released. */
    public void clearScene() {
        movingScene = false;
        steelDoorsShouldLock = false;
        // The lobby-resident marks are NOT cleared here: clearScene runs before Wathe's
        // finalizeGame reset loop, which is exactly what the marks have to suppress.
        lockSteelDoors(false);
        MinecraftServer current = server;
        ServerWorld world = current == null ? null : current.getOverworld();
        if (world == null) return;
        // The lobby shares the overworld, so a Sunset/Night round would leave it dark.
        world.setTimeOfDay(MapVariables.DAY_TICKS);
        try {
            dev.doctor4t.wathe.cca.TrainWorldComponent train =
                    dev.doctor4t.wathe.cca.TrainWorldComponent.KEY.get(world);
            train.setSpeed(0);
            train.setTimeOfDay(dev.doctor4t.wathe.cca.TrainWorldComponent.TimeOfDay.DAY);
        } catch (RuntimeException e) {
            WatheUtils.LOGGER.warn("Could not stop the train scene", e);
        }
    }

    @Override
    public void applyVariables(MapDefinition map) {
        MinecraftServer minecraftServer = server;
        if (minecraftServer == null) {
            WatheUtils.LOGGER.warn("Cannot apply variables for {}: the server is not running", map.id());
            return;
        }
        ServerWorld world = minecraftServer.getOverworld();
        MapVariables variables = map.variables();
        BlockPos origin = pasteOrigin(map);
        if (origin == null) {
            WatheUtils.LOGGER.warn("Cannot apply {}: the lobby play area is unknown", map.id());
            return;
        }
        MapVariablesWorldComponent areas = MapVariablesWorldComponent.KEY.get(world);
        snapshotLobby(areas);

        // The map's own start position: Wathe places and resets players at spawnPos, and the
        // lobby's value points into the lobby, not into the pasted structure. The arrival
        // anchor is the authored start point, so it becomes the spawn for this map. It comes
        // from spawnPoints(), which clamps into the play area, so respawns and the round's
        // placement can never disagree about where the map starts.
        MapPoint arrival = variables.spawnPoints().getFirst();
        Vec3i arrivalOffset = arrival.offset();
        areas.setSpawnPos(new MapVariablesWorldComponent.PosWithOrientation(
                Vec3d.of(origin).add(arrivalOffset.getX(), arrivalOffset.getY(), arrivalOffset.getZ()),
                arrival.yaw(), arrival.pitch()));

        // The map's spectator field still exists for the file format, but nothing authors it:
        // it mirrors the primary arrival. Applying a map must not overwrite Wathe's own
        // spectator spawn, so the lobby component value survives every round.

        // Wathe shifts participants by playAreaOffset in its own initializer; we teleport
        // ourselves, so the area is stored in absolute stage coordinates and the offset is zero.
        Box relative = variables.playArea();
        areas.setPlayArea(new Box(
                relative.minX + origin.getX(), relative.minY + origin.getY(), relative.minZ + origin.getZ(),
                relative.maxX + origin.getX(), relative.maxY + origin.getY(), relative.maxZ + origin.getZ()));
        areas.setPlayAreaOffset(Vec3i.ZERO);
        // Wathe queues a train reset on every round; GameWorldComponentMixin cancels it
        // while our map is staged, because the stage manager re-pastes instead.
        // The ready area belongs to the server config and is never touched.

        // MapEffect wiring belongs to the map/mode system in M2: applying it here would change
        // Wathe's active effect outside the round flow. Record the id so data can be checked now.
        WatheUtils.LOGGER.info("Map {} requests map effect {} (applied from M2)",
                map.id(), variables.mapEffect());

        if (variables.timeOfDay() != MapVariables.KEEP_TIME) {
            world.setTimeOfDay(MapVariables.snapTimeOfDay(variables.timeOfDay()));
        }
        applyWeather(world, variables.weather());
        // A static map is staged here without a paste, so this also keeps currentVariables()
        // truthful for the round hook; for a dynamic map it repeats the successful paste.
        setCurrent(map);
        WatheUtils.LOGGER.info("Applied variables of map {} at {}", map.id(), format(origin));
    }

    private void setCurrent(MapDefinition map) {
        currentVariables = map.variables();
        currentMapId = map.id();
    }

    private void snapshotLobby(MapVariablesWorldComponent areas) {
        if (savedPlayArea != null) {
            return;
        }
        // A snapshot on disk is the lobby geometry from before a previous staged map; it
        // outranks whatever the component holds now, which may already be staged values.
        if (loadLobbySnapshot()) {
            return;
        }
        savedSpectatorSpawn = areas.getSpectatorSpawnPos();
        savedSpawnPos = areas.getSpawnPos();
        savedPlayArea = areas.getPlayArea();
        savedPlayAreaOffset = areas.getPlayAreaOffset();
        saveLobbySnapshot();
    }

    /** Writes the lobby snapshot so a crash cannot lose it with the process. */
    private void saveLobbySnapshot() {
        if (savedPlayArea == null) return;
        JsonObject root = new JsonObject();
        putPosition(root, "spawn", savedSpawnPos);
        putPosition(root, "spectator", savedSpectatorSpawn);
        JsonObject box = new JsonObject();
        box.addProperty("minX", savedPlayArea.minX);
        box.addProperty("minY", savedPlayArea.minY);
        box.addProperty("minZ", savedPlayArea.minZ);
        box.addProperty("maxX", savedPlayArea.maxX);
        box.addProperty("maxY", savedPlayArea.maxY);
        box.addProperty("maxZ", savedPlayArea.maxZ);
        root.add("playArea", box);
        root.addProperty("offsetX", savedPlayAreaOffset.getX());
        root.addProperty("offsetY", savedPlayAreaOffset.getY());
        root.addProperty("offsetZ", savedPlayAreaOffset.getZ());
        try {
            Files.createDirectories(LOBBY_SNAPSHOT.getParent());
            Files.writeString(LOBBY_SNAPSHOT, root.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            WatheUtils.LOGGER.warn("Could not write the lobby snapshot", e);
        }
    }

    /** Loads the persisted lobby snapshot into the saved fields; false when there is none. */
    private boolean loadLobbySnapshot() {
        if (savedPlayArea != null) return true;
        if (!Files.isRegularFile(LOBBY_SNAPSHOT)) return false;
        try {
            JsonObject root = JsonParser.parseString(Files.readString(LOBBY_SNAPSHOT, StandardCharsets.UTF_8))
                    .getAsJsonObject();
            savedSpawnPos = readPosition(root, "spawn");
            savedSpectatorSpawn = readPosition(root, "spectator");
            JsonObject box = root.getAsJsonObject("playArea");
            savedPlayArea = new Box(
                    box.get("minX").getAsDouble(), box.get("minY").getAsDouble(),
                    box.get("minZ").getAsDouble(), box.get("maxX").getAsDouble(),
                    box.get("maxY").getAsDouble(), box.get("maxZ").getAsDouble());
            savedPlayAreaOffset = new Vec3i(root.get("offsetX").getAsInt(),
                    root.get("offsetY").getAsInt(), root.get("offsetZ").getAsInt());
            invalidateOriginCache();
            return true;
        } catch (IOException | RuntimeException e) {
            WatheUtils.LOGGER.warn("Could not read the lobby snapshot", e);
            return false;
        }
    }

    /**
     * Admin entry point: stores the lobby play area and persists it in the lobby snapshot.
     * Also applied to the live component so the lobby is correct without waiting for a
     * round to end.
     */
    public boolean setLobbyPlayArea(Box area) {
        MapVariablesWorldComponent areas = liveComponent();
        if (areas == null || area == null) return false;
        captureMissingLobbyFields(areas);
        savedPlayArea = area;
        invalidateOriginCache();
        areas.setPlayArea(area);
        areas.sync();
        saveLobbySnapshot();
        return true;
    }

    /** Admin entry point: stores the lobby spawn position and persists the lobby snapshot. */
    public boolean setLobbySpawn(Vec3d pos, float yaw, float pitch) {
        MapVariablesWorldComponent areas = liveComponent();
        if (areas == null || pos == null) return false;
        captureMissingLobbyFields(areas);
        MapVariablesWorldComponent.PosWithOrientation spawn =
                new MapVariablesWorldComponent.PosWithOrientation(pos, yaw, pitch);
        savedSpawnPos = spawn;
        areas.setSpawnPos(spawn);
        areas.sync();
        saveLobbySnapshot();
        return true;
    }

    /**
     * Restores the stock Harpy Express lobby geometry, read from the shipped world's
     * {@code wathe:mapvariables}: play area (-140,118,-550.5)..(230,200,-520.5), offset
     * (963,121,-175), spawn (-872.5,0,-323) facing east, spectator (-68,133,-535.5) facing
     * west and slightly down. Used to repair a world whose values a staged map overwrote.
     */
    public boolean restoreStockHarpyLobby() {
        MapVariablesWorldComponent areas = liveComponent();
        if (areas == null) return false;
        savedPlayArea = new Box(-140.0, 118.0, -550.5, 230.0, 200.0, -520.5);
        invalidateOriginCache();
        savedPlayAreaOffset = new Vec3i(963, 121, -175);
        savedSpawnPos = new MapVariablesWorldComponent.PosWithOrientation(
                new Vec3d(-872.5, 0.0, -323.0), 90.0F, 0.0F);
        savedSpectatorSpawn = new MapVariablesWorldComponent.PosWithOrientation(
                new Vec3d(-68.0, 133.0, -535.5), -90.0F, 15.0F);
        areas.setPlayArea(savedPlayArea);
        areas.setPlayAreaOffset(savedPlayAreaOffset);
        areas.setSpawnPos(savedSpawnPos);
        areas.setSpectatorSpawnPos(savedSpectatorSpawn);
        areas.sync();
        saveLobbySnapshot();
        return true;
    }

    private MapVariablesWorldComponent liveComponent() {
        MinecraftServer current = server;
        ServerWorld overworld = current == null ? null : current.getOverworld();
        if (overworld == null) return null;
        return MapVariablesWorldComponent.KEY.get(overworld);
    }

    private void captureMissingLobbyFields(MapVariablesWorldComponent areas) {
        if (savedSpawnPos == null) savedSpawnPos = areas.getSpawnPos();
        if (savedSpectatorSpawn == null) savedSpectatorSpawn = areas.getSpectatorSpawnPos();
        if (savedPlayArea == null) savedPlayArea = areas.getPlayArea();
        if (savedPlayAreaOffset == null) savedPlayAreaOffset = areas.getPlayAreaOffset();
    }

    /** Restores the lobby geometry a previous session left staged in the world component. */
    private void healStagedLobby(MinecraftServer started) {
        if (started == null) return;
        ServerWorld overworld = started.getOverworld();
        if (overworld == null) return;
        if (!loadLobbySnapshot()) return;
        try {
            applyLobbySnapshot(MapVariablesWorldComponent.KEY.get(overworld));
            WatheUtils.LOGGER.warn("Restored the lobby geometry a previous session left staged");
        } catch (RuntimeException e) {
            WatheUtils.LOGGER.warn("Could not restore the staged lobby geometry", e);
        }
    }

    private static void putPosition(JsonObject root, String key,
                                    MapVariablesWorldComponent.PosWithOrientation position) {
        if (position == null) return;
        JsonObject out = new JsonObject();
        out.addProperty("x", position.pos.x);
        out.addProperty("y", position.pos.y);
        out.addProperty("z", position.pos.z);
        out.addProperty("yaw", position.yaw);
        out.addProperty("pitch", position.pitch);
        root.add(key, out);
    }

    private static MapVariablesWorldComponent.PosWithOrientation readPosition(JsonObject root, String key) {
        JsonObject in = root.getAsJsonObject(key);
        if (in == null) return null;
        return new MapVariablesWorldComponent.PosWithOrientation(
                new Vec3d(in.get("x").getAsDouble(), in.get("y").getAsDouble(), in.get("z").getAsDouble()),
                in.get("yaw").getAsFloat(), in.get("pitch").getAsFloat());
    }

    private void clearLobbySnapshot() {
        try {
            Files.deleteIfExists(LOBBY_SNAPSHOT);
        } catch (IOException e) {
            WatheUtils.LOGGER.warn("Could not delete the lobby snapshot", e);
        }
    }

    /**
     * Puts the saved lobby geometry back into the component and drops the snapshot. Runs on
     * a staged map being cleared, and on startup to heal a world a crash left staged.
     */
    private void applyLobbySnapshot(MapVariablesWorldComponent areas) {
        if (savedSpectatorSpawn != null) areas.setSpectatorSpawnPos(savedSpectatorSpawn);
        if (savedSpawnPos != null) areas.setSpawnPos(savedSpawnPos);
        if (savedPlayArea != null) areas.setPlayArea(savedPlayArea);
        if (savedPlayAreaOffset != null) areas.setPlayAreaOffset(savedPlayAreaOffset);
        areas.sync();
        savedSpectatorSpawn = null;
        savedSpawnPos = null;
        savedPlayArea = null;
        savedPlayAreaOffset = null;
        invalidateOriginCache();
        clearLobbySnapshot();
    }

    /**
     * Clears the staged map and restores the lobby geometry the first paste overwrote.
     * Called when a round ends, by {@code /wathe_utils unstage}, and before the world saves
     * on shutdown. After a restart the in-memory copy is gone, so the persisted snapshot is
     * loaded first; without it a crashed session would leave the arena as the lobby.
     */
    public void unstage() {
        MinecraftServer current = server;
        if (current != null) {
            loadLobbySnapshot();
            if (savedPlayArea != null) {
                applyLobbySnapshot(MapVariablesWorldComponent.KEY.get(current.getOverworld()));
                WatheUtils.LOGGER.info("Restored the lobby map variables");
            }
        }
        currentVariables = null;
        currentMapId = null;
    }

    private static void applyWeather(ServerWorld world, String weather) {
        if (weather == null) return;
        switch (weather.toLowerCase(Locale.ROOT)) {
            case "clear" -> world.setWeather(CLEAR_WEATHER_TICKS, 0, false, false);
            case "rain" -> world.setWeather(0, RAIN_WEATHER_TICKS, true, false);
            case "thunder" -> world.setWeather(0, RAIN_WEATHER_TICKS, true, true);
            case MapVariables.KEEP_WEATHER -> {
                // Leave the current weather alone.
            }
            default -> WatheUtils.LOGGER.warn("Unknown map weather '{}'; leaving the weather alone", weather);
        }
    }

    /**
     * Forces the chunks of the given boxes and returns only those this call forced, so the
     * caller can release them without clearing an admin's own forceload.
     */
    private static List<ChunkPos> forceLoad(ServerWorld world, Collection<ChunkPos> chunks) {
        List<ChunkPos> forced = new ArrayList<>();
        ServerChunkManager chunkManager = world.getChunkManager();
        for (ChunkPos pos : chunks) {
            if (world.getForcedChunks().contains(pos.toLong())) continue;
            chunkManager.setChunkForced(pos, true);
            forced.add(pos);
        }
        return forced;
    }

    /**
     * Blocking chunk load: {@code getChunk} joins the generation future on the server thread,
     * so the whole region exists once this returns. A few retries cover the last tickets the
     * chunk manager may still apply on its own.
     */
    private static boolean awaitLoaded(ServerWorld world, Collection<ChunkPos> chunks) {
        for (int attempt = 0; attempt < LOAD_ATTEMPTS; attempt++) {
            boolean allLoaded = true;
            for (ChunkPos pos : chunks) {
                world.getChunk(pos.x, pos.z);
                if (!world.getChunkManager().isChunkLoaded(pos.x, pos.z)) {
                    allLoaded = false;
                }
            }
            if (allLoaded) return true;
        }
        return false;
    }

    private static void collectChunks(Box box, Set<ChunkPos> target) {
        int minX = MathHelper.floor(box.minX) >> 4;
        int maxX = MathHelper.floor(box.maxX - 1.0E-4) >> 4;
        int minZ = MathHelper.floor(box.minZ) >> 4;
        int maxZ = MathHelper.floor(box.maxZ - 1.0E-4) >> 4;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                target.add(new ChunkPos(x, z));
            }
        }
    }

    /**
     * Empties the lobby play area so a paste starts from bare ground instead of inheriting
     * whatever the previous map left standing.
     */
    private int clearPlayArea(ServerWorld world) {
        Box yard = lobbyPlayArea();
        if (yard == null) return 0;
        BlockPos min = new BlockPos((int) Math.floor(yard.minX), (int) Math.floor(yard.minY),
                (int) Math.floor(yard.minZ));
        BlockPos max = new BlockPos((int) Math.floor(yard.maxX) - 1, (int) Math.floor(yard.maxY) - 1,
                (int) Math.floor(yard.maxZ) - 1);
        return clearBlocks(world, min, max);
    }

    /**
     * Sets every block of the previous map's footprint to air. A structure paste only writes
     * the blocks it contains, so without this a smaller or differently shaped map leaves the
     * previous one's floor, walls and props standing inside the overlap.
     */
    static int clearBlocks(ServerWorld world, BlockPos min, BlockPos max) {
        BlockState air = Blocks.AIR.getDefaultState();
        BlockPos.Mutable pos = new BlockPos.Mutable();
        int cleared = 0;
        for (int x = min.getX(); x <= max.getX(); x++) {
            for (int y = min.getY(); y <= max.getY(); y++) {
                for (int z = min.getZ(); z <= max.getZ(); z++) {
                    pos.set(x, y, z);
                    if (!world.isAir(pos)) {
                        // FORCE_STATE keeps neighbour updates out and SKIP_DROPS stops beds,
                        // signs and doors from dropping themselves as the box empties.
                        world.setBlockState(pos, air, Block.FORCE_STATE | Block.SKIP_DROPS);
                        cleared++;
                    }
                }
            }
        }
        return cleared;
    }

    /**
     * Reads a structure template with the world's block registry. Throws when the NBT is
     * unreadable; each caller turns that into its own failure message.
     */
    static StructureTemplate readTemplate(ServerWorld world, NbtCompound tag) {
        StructureTemplate template = new StructureTemplate();
        template.readNbt(world.getRegistryManager().get(RegistryKeys.BLOCK).getReadOnlyWrapper(), tag);
        return template;
    }

    /**
     * Discards everything except players inside the box; the map owns those entities.
     */
    private static int discardEntities(ServerWorld world, Box box) {
        List<Entity> entities = world.getEntitiesByClass(Entity.class, box, entity -> !(entity instanceof PlayerEntity));
        for (Entity entity : entities) entity.discard();
        return entities.size();
    }

    /**
     * Restores the structure's entities except players and living mobs: a map brings its
     * armor stands, item frames and vehicles, never its own hostile population. The NBT is
     * read here rather than through {@link StructureTemplate} because its entity list is
     * private and placement would spawn the mobs the filter is meant to drop. Hanging
     * entities additionally get their absolute TileX/TileY/TileZ rebased onto the origin.
     */
    static int spawnEntities(ServerWorld world, NbtCompound tag, BlockPos origin) {
        NbtList entries = tag.getList(StructureTemplate.ENTITIES_KEY, NbtElement.COMPOUND_TYPE);
        int spawned = 0;
        for (int i = 0; i < entries.size(); i++) {
            NbtCompound entry = entries.getCompound(i);
            if (!entry.contains(StructureTemplate.ENTITIES_NBT_KEY)) continue;
            Vec3d local = entityPos(entry);
            if (local == null) continue;
            Vec3d absolute = local.add(origin.getX(), origin.getY(), origin.getZ());

            NbtCompound entityNbt = entry.getCompound(StructureTemplate.ENTITIES_NBT_KEY).copy();
            NbtList posNbt = new NbtList();
            posNbt.add(NbtDouble.of(absolute.x));
            posNbt.add(NbtDouble.of(absolute.y));
            posNbt.add(NbtDouble.of(absolute.z));
            entityNbt.put("Pos", posNbt);
            entityNbt.remove("UUID");

            // Hanging entities (item frames, paintings) store their support block in absolute
            // TileX/TileY/TileZ. Vanilla's spawnEntities copies those untouched, so a structure
            // pasted away from its capture point would point the frame at the old location.
            if (entityNbt.contains("TileX") && entityNbt.contains("TileY") && entityNbt.contains("TileZ")) {
                BlockPos tile = entityBlockPos(entry);
                if (tile == null) tile = BlockPos.ofFloored(local.x, local.y, local.z);
                entityNbt.putInt("TileX", origin.getX() + tile.getX());
                entityNbt.putInt("TileY", origin.getY() + tile.getY());
                entityNbt.putInt("TileZ", origin.getZ() + tile.getZ());
            }

            Entity entity;
            try {
                entity = EntityType.getEntityFromNbt(entityNbt, world).orElse(null);
            } catch (RuntimeException e) {
                WatheUtils.LOGGER.warn("Skipped a structure entity with unreadable NBT: {}", e.toString());
                continue;
            }
            if (entity == null) continue;
            if (entity instanceof PlayerEntity || entity instanceof MobEntity) continue;

            // No rotation or mirror is applied, so only the position has to be replaced.
            entity.refreshPositionAndAngles(absolute.x, absolute.y, absolute.z, entity.getYaw(), entity.getPitch());
            if (world.spawnNewEntityAndPassengers(entity)) spawned++;
        }
        return spawned;
    }

    /** The entry's block position relative to the structure origin, or null when it has none. */
    private static BlockPos entityBlockPos(NbtCompound entry) {
        NbtList blockPos = entry.getList(StructureTemplate.ENTITIES_BLOCK_POS_KEY, NbtElement.INT_TYPE);
        if (blockPos.size() < 3) return null;
        return new BlockPos(blockPos.getInt(0), blockPos.getInt(1), blockPos.getInt(2));
    }

    /** The entry's position relative to the structure origin, or null when it has none. */
    private static Vec3d entityPos(NbtCompound entry) {
        NbtList pos = entry.getList(StructureTemplate.ENTITIES_POS_KEY, NbtElement.DOUBLE_TYPE);
        if (pos.size() >= 3) {
            return new Vec3d(pos.getDouble(0), pos.getDouble(1), pos.getDouble(2));
        }
        NbtList blockPos = entry.getList(StructureTemplate.ENTITIES_BLOCK_POS_KEY, NbtElement.INT_TYPE);
        if (blockPos.size() >= 3) {
            return new Vec3d(blockPos.getInt(0), blockPos.getInt(1), blockPos.getInt(2));
        }
        return null;
    }

    /** A box that includes the whole block column, so entity positions on the far edge match. */
    private static Box boxOf(BlockPos min, BlockPos max) {
        return new Box(min.getX(), min.getY(), min.getZ(),
                max.getX() + 1.0, max.getY() + 1.0, max.getZ() + 1.0);
    }

    private boolean fail(String mapId, String reason) {
        lastFailure = reason;
        WatheUtils.LOGGER.error("Could not paste map {}: {}", mapId, reason);
        return false;
    }

    private static String format(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }
}
