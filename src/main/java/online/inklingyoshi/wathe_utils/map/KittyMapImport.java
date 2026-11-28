package online.inklingyoshi.wathe_utils.map;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.resource.Resource;
import net.minecraft.resource.ResourceManager;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3i;
import online.inklingyoshi.wathe_utils.WatheUtils;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Read-only importer for the old kittyWathe map datapacks.
 *
 * <p>A file at {@code data/kittywathe/maps/<name>.json} has three fields:
 * {@code name}, {@code structure} (an identifier such as {@code my_pack:map_name})
 * and {@code color} ({@code RGB}, {@code RGBA}, {@code RRGGBB} or {@code RRGGBBAA}
 * hex). The structure is loaded from {@code data/<namespace>/structure/<path>.nbt};
 * the plural {@code structures} directory and direct {@code data/...} references are
 * accepted as fallbacks. kittyWathe had no arrival/spectator/mode data, so those get
 * neutral defaults and the map should be re-saved with the editor.
 */
public final class KittyMapImport {

    private static final String NAMESPACE = "kittywathe";
    private static final String DIRECTORY = "maps";
    private static final String JSON_SUFFIX = ".json";
    private static final String NBT_SUFFIX = ".nbt";
    private static final String STRUCTURE_DIRECTORY = "structure";
    private static final String LEGACY_STRUCTURE_DIRECTORY = "structures";
    private static final String MINECRAFT_NAMESPACE = "minecraft";
    private static final String DATA_PREFIX = "data/";

    /** kittyWathe selected its own mode by player count; 2 is the lowest mode floor. */
    private static final int DEFAULT_MIN_PLAYERS = 2;

    private KittyMapImport() {
    }

    /**
     * Imports every kittyWathe map definition. A broken file is logged and skipped;
     * the returned list only contains maps whose structure NBT could be resolved.
     */
    public static List<MapDefinition> load(ResourceManager resourceManager) {
        Map<Identifier, Resource> resources = resourceManager.findResources(DIRECTORY,
                id -> id.getNamespace().equals(NAMESPACE) && id.getPath().endsWith(JSON_SUFFIX));
        List<Identifier> resourceIds = new ArrayList<>(resources.keySet());
        resourceIds.sort(Comparator.naturalOrder());

        List<MapDefinition> maps = new ArrayList<>(resourceIds.size());
        for (Identifier resourceId : resourceIds) {
            String relative = relativePath(resourceId, DIRECTORY, JSON_SUFFIX);
            if (relative == null) {
                continue;
            }
            Identifier mapId;
            try {
                mapId = Identifier.of(resourceId.getNamespace(), relative);
            } catch (RuntimeException e) {
                WatheUtils.LOGGER.warn("Skipping kittyWathe map {}: invalid id: {}", resourceId, e.getMessage());
                continue;
            }
            try {
                maps.add(read(resourceManager, resources.get(resourceId), mapId, relative));
            } catch (IOException | RuntimeException e) {
                WatheUtils.LOGGER.warn("Skipping kittyWathe map {}: {}", resourceId, e.getMessage());
                WatheUtils.LOGGER.debug("kittyWathe map import failed", e);
            }
        }
        return maps;
    }

    private static MapDefinition read(ResourceManager resourceManager, Resource resource,
                                      Identifier mapId, String fallbackName) throws IOException {
        JsonObject json = readJson(resource);
        String name = optionalString(json, "name");
        if (name == null || name.isBlank()) {
            name = fallbackName;
        }
        String author = optionalString(json, "author");
        if (author == null) {
            author = "";
        }
        int color = readColor(json);
        String structureReference = requiredString(json, "structure");

        NbtCompound structure = readStructure(resourceManager, structureReference, mapId.getNamespace());
        Box playArea = playArea(structure, mapId);
        MapPoint spawn = new MapPoint(Vec3i.ZERO, 0.0F, 0.0F);
        MapVariables variables = new MapVariables(
                spawn,
                spawn,
                playArea,
                null,
                MapVariables.KEEP_TIME,
                MapVariables.KEEP_WEATHER,
                List.of(),
                null,
                DEFAULT_MIN_PLAYERS,
                Integer.MAX_VALUE,
                List.of(),
                false,
                Vec3i.ZERO);
        return new MapDefinition(
                mapId,
                MapDefinition.CURRENT_FORMAT,
                name,
                author,
                color,
                MapDefinition.DEFAULT_TEXT_COLOR,
                MapDefinition.DEFAULT_FALLBACK_COLOR,
                new byte[0],
                new byte[0],
                "",
                false,
                variables,
                structure,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                true);
    }

    private static JsonObject readJson(Resource resource) throws IOException {
        try (InputStream input = resource.getInputStream();
             Reader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
            JsonElement parsed = JsonParser.parseReader(reader);
            if (!parsed.isJsonObject()) {
                throw new IOException("map definition is not a JSON object");
            }
            return parsed.getAsJsonObject();
        }
    }

    private static String optionalString(JsonObject json, String key) {
        JsonElement element = json.get(key);
        if (element == null || !element.isJsonPrimitive()) {
            return null;
        }
        JsonPrimitive primitive = element.getAsJsonPrimitive();
        return primitive.isString() ? primitive.getAsString() : null;
    }

    private static String requiredString(JsonObject json, String key) throws IOException {
        String value = optionalString(json, key);
        if (value == null || value.isBlank()) {
            throw new IOException("missing string field '" + key + "'");
        }
        return value;
    }

    private static int readColor(JsonObject json) {
        JsonElement element = json.get("color");
        if (element == null || !element.isJsonPrimitive()) {
            throw new IllegalArgumentException("missing color field");
        }
        JsonPrimitive primitive = element.getAsJsonPrimitive();
        if (primitive.isNumber()) {
            return primitive.getAsInt() & 0xFFFFFF;
        }
        if (!primitive.isString()) {
            throw new IllegalArgumentException("color is not a hex string");
        }
        return parseColor(primitive.getAsString());
    }

    /** Parses kittyWathe's hex colors and returns packed RGB (alpha is dropped). */
    static int parseColor(String raw) {
        String hex = raw.trim();
        if (hex.startsWith("#")) {
            hex = hex.substring(1);
        }
        if (hex.startsWith("0x") || hex.startsWith("0X")) {
            hex = hex.substring(2);
        }
        if (hex.length() == 3 || hex.length() == 4) {
            StringBuilder expanded = new StringBuilder(hex.length() * 2);
            for (int i = 0; i < hex.length(); i++) {
                char c = hex.charAt(i);
                expanded.append(c).append(c);
            }
            hex = expanded.toString();
        }
        if (hex.length() != 6 && hex.length() != 8) {
            throw new IllegalArgumentException(
                    "invalid color '" + raw + "': expected RGB, RGBA, RRGGBB or RRGGBBAA");
        }
        long value;
        try {
            value = Long.parseLong(hex, 16);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("invalid color '" + raw + "'", e);
        }
        if (hex.length() == 8) {
            // kittyWathe's source reads eight digits as RRGGBBAA; map colors are RGB.
            value >>>= 8;
        }
        return (int) (value & 0xFFFFFFL);
    }

    private static NbtCompound readStructure(ResourceManager resourceManager, String reference,
                                             String jsonNamespace) throws IOException {
        List<Identifier> candidates = structureCandidates(reference, jsonNamespace);
        for (Identifier candidate : candidates) {
            Optional<Resource> resource = resourceManager.getResource(candidate);
            if (resource.isEmpty()) {
                continue;
            }
            try (InputStream input = resource.get().getInputStream()) {
                return MapCodec.readNbt(input.readAllBytes());
            }
        }
        throw new IOException("structure '" + reference + "' was not found (tried " + candidates + ")");
    }

    private static List<Identifier> structureCandidates(String reference, String jsonNamespace) {
        String raw = reference.trim();
        if (raw.isEmpty()) {
            throw new IllegalArgumentException("empty structure reference");
        }
        Set<Identifier> candidates = new LinkedHashSet<>();

        if (raw.startsWith(DATA_PREFIX)) {
            String rest = raw.substring(DATA_PREFIX.length());
            int slash = rest.indexOf('/');
            if (slash > 0 && slash < rest.length() - 1) {
                Identifier direct = Identifier.tryParse(
                        rest.substring(0, slash) + ":" + rest.substring(slash + 1));
                if (direct != null) {
                    addDirect(candidates, direct);
                    return List.copyOf(candidates);
                }
            }
        }

        if (raw.indexOf(':') >= 0) {
            Identifier id = Identifier.tryParse(raw);
            if (id == null) {
                throw new IllegalArgumentException("invalid structure identifier '" + reference + "'");
            }
            if (isStructurePath(id.getPath())) {
                addDirect(candidates, id);
            } else {
                addTemplateCandidates(candidates, id.getNamespace(), id.getPath());
            }
            return List.copyOf(candidates);
        }

        if (isStructurePath(raw)) {
            addDirect(candidates, Identifier.of(jsonNamespace, raw));
        }
        addTemplateCandidates(candidates, jsonNamespace, raw);
        if (!MINECRAFT_NAMESPACE.equals(jsonNamespace)) {
            addTemplateCandidates(candidates, MINECRAFT_NAMESPACE, raw);
        }
        return List.copyOf(candidates);
    }

    private static void addDirect(Set<Identifier> candidates, Identifier id) {
        if (id.getPath().endsWith(NBT_SUFFIX)) {
            candidates.add(id);
        } else {
            candidates.add(Identifier.of(id.getNamespace(), id.getPath() + NBT_SUFFIX));
        }
    }

    private static void addTemplateCandidates(Set<Identifier> candidates, String namespace, String path) {
        String clean = stripNbt(path);
        if (isStructurePath(clean)) {
            addDirect(candidates, Identifier.of(namespace, clean));
            return;
        }
        candidates.add(Identifier.of(namespace, STRUCTURE_DIRECTORY + "/" + clean + NBT_SUFFIX));
        candidates.add(Identifier.of(namespace, LEGACY_STRUCTURE_DIRECTORY + "/" + clean + NBT_SUFFIX));
    }

    private static boolean isStructurePath(String path) {
        return path.startsWith(STRUCTURE_DIRECTORY + "/")
                || path.startsWith(LEGACY_STRUCTURE_DIRECTORY + "/");
    }

    private static String stripNbt(String path) {
        return path.endsWith(NBT_SUFFIX) ? path.substring(0, path.length() - NBT_SUFFIX.length()) : path;
    }

    private static Box playArea(NbtCompound structure, Identifier mapId) throws IOException {
        NbtList size = structure.getList("size", NbtElement.INT_TYPE);
        if (size.size() != 3) {
            throw new IOException("structure for " + mapId + " has no valid size list");
        }
        int x = size.getInt(0);
        int y = size.getInt(1);
        int z = size.getInt(2);
        if (x <= 0 || y <= 0 || z <= 0) {
            throw new IOException("structure for " + mapId + " has an empty size " + x + "x" + y + "x" + z);
        }
        return new Box(0.0, 0.0, 0.0, x, y, z);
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
}
