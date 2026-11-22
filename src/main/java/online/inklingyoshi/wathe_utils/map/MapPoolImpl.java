package online.inklingyoshi.wathe_utils.map;

import net.minecraft.resource.Resource;
import net.minecraft.resource.ResourceManager;
import net.minecraft.util.Identifier;
import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.config.WatheUtilsServerConfig;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Loads map files from the server's datapack resources. Own maps live at
 * {@code data/<namespace>/wathe_utils/maps/<path>.nbt} and keep the id
 * {@code <namespace>:<path>}; old kittyWathe definitions are imported read-only and
 * keep the id {@code kittywathe:<path>}.
 *
 * <p>Map files win over a legacy definition with the same id. A broken file is logged
 * and skipped so one bad map cannot empty the pool; a failure of the resource scan
 * itself keeps the previous snapshot.
 */
public final class MapPoolImpl implements MapPool {

    private static final String MAP_DIRECTORY = "wathe_utils/maps";
    private static final String NBT_SUFFIX = ".nbt";

    private volatile ResourceManager resourceManager;
    private volatile Snapshot snapshot = Snapshot.EMPTY;

    public MapPoolImpl(ResourceManager resourceManager) {
        this.resourceManager = Objects.requireNonNull(resourceManager, "resourceManager");
        reload();
    }

    @Override
    public Optional<MapDefinition> get(Identifier id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(snapshot.byId().get(id));
    }

    @Override
    public Collection<MapDefinition> all() {
        return snapshot.maps();
    }

    @Override
    public List<MapDefinition> enabled() {
        WatheUtilsServerConfig config = WatheUtilsServerConfig.get();
        Snapshot current = snapshot;
        List<MapDefinition> result = new ArrayList<>(config.enabledMaps.size());
        Set<Identifier> seen = new HashSet<>();
        for (String value : config.enabledMaps) {
            if (value == null) {
                continue;
            }
            Identifier id = Identifier.tryParse(value);
            if (id == null || !seen.add(id)) {
                continue;
            }
            MapDefinition map = current.byId().get(id);
            if (map != null) {
                result.add(map);
            }
        }
        return List.copyOf(result);
    }

    /** Replaces the resource manager and rescans, for a resource reload listener. */
    public void reload(ResourceManager resourceManager) {
        this.resourceManager = Objects.requireNonNull(resourceManager, "resourceManager");
        reload();
    }

    @Override
    public void reload() {
        ResourceManager manager = resourceManager;
        try {
            Map<Identifier, MapDefinition> loaded = new LinkedHashMap<>();
            loadOwnMaps(manager, loaded);
            int legacy = loadLegacyMaps(manager, loaded);

            List<MapDefinition> ordered = new ArrayList<>(loaded.values());
            ordered.sort(Comparator.comparing(map -> map.id().toString()));
            snapshot = new Snapshot(List.copyOf(ordered), Map.copyOf(loaded));
            WatheUtils.LOGGER.info("Loaded {} maps ({} imported from kittyWathe)", ordered.size(), legacy);
        } catch (RuntimeException e) {
            WatheUtils.LOGGER.error("Could not reload the map pool; keeping the previous {} maps",
                    snapshot.maps().size(), e);
        }
    }

    private static void loadOwnMaps(ResourceManager manager, Map<Identifier, MapDefinition> loaded) {
        Map<Identifier, Resource> resources = manager.findResources(MAP_DIRECTORY,
                id -> id.getPath().endsWith(NBT_SUFFIX));
        List<Identifier> resourceIds = new ArrayList<>(resources.keySet());
        resourceIds.sort(Comparator.naturalOrder());

        for (Identifier resourceId : resourceIds) {
            String relative = relativePath(resourceId, MAP_DIRECTORY, NBT_SUFFIX);
            if (relative == null) {
                continue;
            }
            Identifier mapId;
            try {
                mapId = Identifier.of(resourceId.getNamespace(), relative);
            } catch (RuntimeException e) {
                WatheUtils.LOGGER.warn("Skipping map {}: invalid id: {}", resourceId, e.getMessage());
                continue;
            }
            try (InputStream input = resources.get(resourceId).getInputStream()) {
                MapDefinition map = MapCodec.read(input.readAllBytes(), mapId);
                loaded.putIfAbsent(mapId, map);
            } catch (IOException | RuntimeException e) {
                WatheUtils.LOGGER.warn("Skipping map {}: {}", resourceId, e.getMessage());
                WatheUtils.LOGGER.debug("map load failed", e);
            }
        }
    }

    private static int loadLegacyMaps(ResourceManager manager, Map<Identifier, MapDefinition> loaded) {
        int imported = 0;
        for (MapDefinition legacy : KittyMapImport.load(manager)) {
            if (loaded.containsKey(legacy.id())) {
                WatheUtils.LOGGER.warn("Skipping kittyWathe map {}: a map file already uses that id", legacy.id());
                continue;
            }
            loaded.put(legacy.id(), legacy);
            imported++;
        }
        return imported;
    }

    private static String relativePath(Identifier resourceId, String directory, String suffix) {
        String path = resourceId.getPath();
        String prefix = directory + "/";
        String relative = path.startsWith(prefix) ? path.substring(prefix.length()) : path;
        if (!relative.endsWith(suffix) || relative.length() <= suffix.length()) {
            return null;
        }
        return relative.substring(0, relative.length() - suffix.length());
    }

    private record Snapshot(List<MapDefinition> maps, Map<Identifier, MapDefinition> byId) {
        private static final Snapshot EMPTY = new Snapshot(List.of(), Map.of());
    }
}
