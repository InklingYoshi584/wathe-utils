package online.inklingyoshi.wathe_utils.map;

import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.nbt.NbtString;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryOps;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3i;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Reads and writes map files: one NBT compound per map at
 * {@code data/<namespace>/wathe_utils/maps/<path>.nbt}.
 *
 * <p>The compound stores the format version, a {@code meta} compound (name, author, the
 * icon border, text and fallback colors, the icon and background image bytes, the blurhash
 * preview, static/legacy flags), a {@code variables} compound whose coordinates are
 * relative to the structure's minimum corner ({@code pasteOffset} stores that corner
 * relative to the lobby play area; files without the key read as zero and paste at the
 * yard corner), the vanilla {@code StructureTemplate} tag
 * under {@code structure}, an {@code items} compound with one list per role, and the
 * top-level {@code rooms} string list. Format 1's flat item list is dropped on read.
 * Formats below 3 stored the icon border color under {@code color}; that key is still read
 * and mapped to {@code iconBorderColor}.
 *
 * <p>Small files are written as plain NBT. Files of 5 MiB or more are written as gzip
 * streams; the {@code compression} field records which form was produced, but reading
 * sniffs the gzip magic bytes so an externally compressed file still loads.
 */
public final class MapCodec {

    private static final String FORMAT_KEY = "format";
    private static final String COMPRESSION_KEY = "compression";
    private static final String META_KEY = "meta";
    private static final String VARIABLES_KEY = "variables";
    private static final String STRUCTURE_KEY = "structure";
    private static final String ITEMS_KEY = "items";
    private static final String ROOMS_KEY = "rooms";

    private static final String ALL_ITEMS_KEY = "all";
    private static final String CIV_ITEMS_KEY = "civ";
    private static final String VIGI_ITEMS_KEY = "vigi";
    private static final String KILLER_ITEMS_KEY = "killer";

    private static final String NAME_KEY = "name";
    private static final String AUTHOR_KEY = "author";
    /** Formats below 3 stored the icon border color under this key. */
    private static final String COLOR_KEY = "color";
    private static final String ICON_BORDER_COLOR_KEY = "iconBorderColor";
    private static final String TEXT_COLOR_KEY = "textColor";
    private static final String FALLBACK_COLOR_KEY = "fallbackColor";
    private static final String ICON_KEY = "icon";
    private static final String BACKGROUND_KEY = "background";
    private static final String BLURHASH_KEY = "blurhash";
    private static final String IS_STATIC_KEY = "isStatic";
    private static final String LEGACY_KITTY_KEY = "legacyKitty";

    private static final String ARRIVAL_KEY = "arrival";
    private static final String ARRIVALS_KEY = "arrivals";
    private static final String SPECTATOR_KEY = "spectator";
    private static final String POINT_X_KEY = "X";
    private static final String POINT_Y_KEY = "Y";
    private static final String POINT_Z_KEY = "Z";
    private static final String POINT_YAW_KEY = "Yaw";
    private static final String POINT_PITCH_KEY = "Pitch";
    private static final String PLAY_AREA_KEY = "playArea";
    private static final String MAP_EFFECT_KEY = "mapEffect";
    private static final String TIME_OF_DAY_KEY = "timeOfDay";
    private static final String WEATHER_KEY = "weather";
    private static final String MODES_KEY = "modes";
    private static final String DEFAULT_MODE_KEY = "defaultMode";
    private static final String MIN_PLAYERS_KEY = "minPlayers";
    private static final String MAX_PLAYERS_KEY = "maxPlayers";
    private static final String STEEL_DOORS_KEY = "steelDoorsLocked";
    private static final String PASTE_OFFSET_KEY = "pasteOffset";

    private static final String MIN_X_KEY = "minX";
    private static final String MIN_Y_KEY = "minY";
    private static final String MIN_Z_KEY = "minZ";
    private static final String MAX_X_KEY = "maxX";
    private static final String MAX_Y_KEY = "maxY";
    private static final String MAX_Z_KEY = "maxZ";

    private static final String COMPRESSION_RAW = "raw";
    private static final String COMPRESSION_GZIP = "gzip";

    /** Files below this size are written without compression. */
    private static final long MAX_RAW_BYTES = 5L * 1024L * 1024L;
    /** Guards against a decompression bomb in a hand-placed map file. */
    private static final long MAX_NBT_BYTES = 256L * 1024L * 1024L;

    private static final byte[] EMPTY_BYTES = new byte[0];

    /**
     * Optional live registry lookup. Item components may reference datapack registries
     * (enchantments, for example), which only exist on a running server; the loader
     * installs that lookup so such items decode. Without it, the built-in registries are
     * used.
     */
    private static volatile Supplier<? extends RegistryWrapper.WrapperLookup> registryLookupSupplier;

    private MapCodec() {
    }

    /** Installs the lookup used to decode registry-backed item components. */
    static void setRegistryLookupSupplier(Supplier<? extends RegistryWrapper.WrapperLookup> supplier) {
        registryLookupSupplier = supplier;
    }

    public static byte[] write(MapDefinition map) {
        Objects.requireNonNull(map, "map");
        Objects.requireNonNull(map.id(), "map.id");
        Objects.requireNonNull(map.variables(), "map.variables");
        NbtCompound root = encode(map, COMPRESSION_RAW);
        byte[] raw = writeRaw(root, map.id());
        if (raw.length < MAX_RAW_BYTES) {
            return raw;
        }
        root.putString(COMPRESSION_KEY, COMPRESSION_GZIP);
        return writeGzip(root, map.id());
    }

    public static MapDefinition read(byte[] data, Identifier id) {
        Objects.requireNonNull(data, "data");
        Objects.requireNonNull(id, "id");
        NbtCompound root;
        try {
            root = readNbt(data);
        } catch (IOException e) {
            throw new IllegalArgumentException("could not read map " + id + ": broken NBT data", e);
        }
        if (root == null) {
            throw new IllegalArgumentException("could not read map " + id + ": empty file");
        }
        int format = root.getInt(FORMAT_KEY);
        if (format < 1) {
            throw new IllegalArgumentException("map " + id + " has no format version");
        }
        if (format > MapDefinition.CURRENT_FORMAT) {
            throw new IllegalArgumentException("map " + id + " uses format " + format
                    + ", but this build supports at most " + MapDefinition.CURRENT_FORMAT);
        }

        NbtCompound meta = requireCompound(root, META_KEY, id);
        boolean isStatic = meta.getBoolean(IS_STATIC_KEY);
        NbtCompound structure = null;
        if (root.contains(STRUCTURE_KEY)) {
            if (root.getType(STRUCTURE_KEY) != NbtElement.COMPOUND_TYPE) {
                throw new IllegalArgumentException("map " + id + " has a structure that is not a compound");
            }
            structure = root.getCompound(STRUCTURE_KEY);
        }
        if (!isStatic && structure == null) {
            throw new IllegalArgumentException("map " + id + " is not static but stores no structure");
        }

        MapVariables variables = readVariables(requireCompound(root, VARIABLES_KEY, id), id);
        RoleItems items = readItems(root, format, id);
        List<String> rooms = readRooms(root, format);
        return new MapDefinition(
                id,
                format,
                meta.getString(NAME_KEY),
                meta.getString(AUTHOR_KEY),
                readIconBorderColor(meta, format),
                meta.contains(TEXT_COLOR_KEY)
                        ? meta.getInt(TEXT_COLOR_KEY) : MapDefinition.DEFAULT_TEXT_COLOR,
                meta.contains(FALLBACK_COLOR_KEY)
                        ? meta.getInt(FALLBACK_COLOR_KEY) : MapDefinition.DEFAULT_FALLBACK_COLOR,
                meta.getByteArray(ICON_KEY),
                meta.getByteArray(BACKGROUND_KEY),
                meta.getString(BLURHASH_KEY),
                isStatic,
                variables,
                structure,
                items.all(),
                items.civ(),
                items.vigi(),
                items.killer(),
                rooms,
                meta.getBoolean(LEGACY_KITTY_KEY));
    }

    /**
     * Format 3 stores the border color as {@code iconBorderColor}; older files stored the
     * same value as {@code color} and are mapped here.
     */
    private static int readIconBorderColor(NbtCompound meta, int format) {
        if (meta.contains(ICON_BORDER_COLOR_KEY)) {
            return meta.getInt(ICON_BORDER_COLOR_KEY);
        }
        if (format < 3 && meta.contains(COLOR_KEY)) {
            return meta.getInt(COLOR_KEY);
        }
        return MapDefinition.DEFAULT_ICON_BORDER_COLOR;
    }

    public static void writeFile(Path path, MapDefinition map) throws IOException {
        Objects.requireNonNull(path, "path");
        Path parent = path.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.write(path, write(map));
    }

    public static MapDefinition readFile(Path path, Identifier id) throws IOException {
        Objects.requireNonNull(path, "path");
        return read(Files.readAllBytes(path), id);
    }

    private static NbtCompound encode(MapDefinition map, String compression) {
        NbtCompound root = new NbtCompound();
        root.putInt(FORMAT_KEY, MapDefinition.CURRENT_FORMAT);
        root.putString(COMPRESSION_KEY, compression);
        root.put(META_KEY, encodeMeta(map));
        root.put(VARIABLES_KEY, encodeVariables(map.variables()));
        if (map.structure() != null) {
            root.put(STRUCTURE_KEY, map.structure());
        }

        NbtCompound items = new NbtCompound();
        items.put(ALL_ITEMS_KEY, encodeItems(map.allItems()));
        items.put(CIV_ITEMS_KEY, encodeItems(map.civItems()));
        items.put(VIGI_ITEMS_KEY, encodeItems(map.vigiItems()));
        items.put(KILLER_ITEMS_KEY, encodeItems(map.killerItems()));
        root.put(ITEMS_KEY, items);

        NbtList rooms = new NbtList();
        for (String room : map.rooms()) {
            if (room != null && !room.isEmpty()) {
                rooms.add(NbtString.of(room));
            }
        }
        root.put(ROOMS_KEY, rooms);
        return root;
    }

    private static NbtList encodeItems(List<ItemStack> stacks) {
        NbtList items = new NbtList();
        if (stacks == null) {
            return items;
        }
        for (ItemStack stack : stacks) {
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            items.add(encodeItem(stack));
        }
        return items;
    }

    private static NbtCompound encodeMeta(MapDefinition map) {
        NbtCompound meta = new NbtCompound();
        meta.putString(NAME_KEY, Objects.requireNonNullElse(map.name(), ""));
        meta.putString(AUTHOR_KEY, Objects.requireNonNullElse(map.author(), ""));
        meta.putInt(ICON_BORDER_COLOR_KEY, map.iconBorderColor());
        meta.putInt(TEXT_COLOR_KEY, map.textColor());
        meta.putInt(FALLBACK_COLOR_KEY, map.fallbackColor());
        meta.putByteArray(ICON_KEY, map.icon() == null ? EMPTY_BYTES : map.icon());
        meta.putByteArray(BACKGROUND_KEY, map.background() == null ? EMPTY_BYTES : map.background());
        meta.putString(BLURHASH_KEY, Objects.requireNonNullElse(map.blurhash(), ""));
        meta.putBoolean(IS_STATIC_KEY, map.isStatic());
        meta.putBoolean(LEGACY_KITTY_KEY, map.legacyKitty());
        return meta;
    }

    private static NbtCompound encodeVariables(MapVariables variables) {
        NbtCompound out = new NbtCompound();
        out.put(ARRIVAL_KEY, encodePoint(Objects.requireNonNull(variables.arrival(), "map.variables.arrival")));
        out.put(SPECTATOR_KEY, encodePoint(Objects.requireNonNull(variables.spectator(), "map.variables.spectator")));
        NbtList arrivals = new NbtList();
        for (MapPoint point : variables.arrivals()) {
            arrivals.add(encodePoint(point));
        }
        out.put(ARRIVALS_KEY, arrivals);
        out.put(PLAY_AREA_KEY, encodeBox(Objects.requireNonNull(variables.playArea(), "map.variables.playArea")));
        putIdentifier(out, MAP_EFFECT_KEY, variables.mapEffect());
        out.putInt(TIME_OF_DAY_KEY, variables.timeOfDay());
        out.putString(WEATHER_KEY, Objects.requireNonNullElse(variables.weather(), MapVariables.KEEP_WEATHER));

        NbtList modes = new NbtList();
        for (Identifier mode : variables.modes()) {
            if (mode != null) {
                modes.add(NbtString.of(mode.toString()));
            }
        }
        out.put(MODES_KEY, modes);
        putIdentifier(out, DEFAULT_MODE_KEY, variables.defaultMode());
        out.putInt(MIN_PLAYERS_KEY, variables.minPlayers());
        out.putInt(MAX_PLAYERS_KEY, variables.maxPlayers());
        out.putBoolean(STEEL_DOORS_KEY, variables.steelDoorsLocked());
        Vec3i pasteOffset = Objects.requireNonNull(variables.pasteOffset(), "map.variables.pasteOffset");
        out.putIntArray(PASTE_OFFSET_KEY, new int[]{
                pasteOffset.getX(), pasteOffset.getY(), pasteOffset.getZ()});
        return out;
    }

    private static NbtCompound encodePoint(MapPoint point) {
        Vec3i offset = Objects.requireNonNull(point.offset(), "map point offset");
        NbtCompound out = new NbtCompound();
        out.putInt(POINT_X_KEY, offset.getX());
        out.putInt(POINT_Y_KEY, offset.getY());
        out.putInt(POINT_Z_KEY, offset.getZ());
        out.putFloat(POINT_YAW_KEY, point.yaw());
        out.putFloat(POINT_PITCH_KEY, point.pitch());
        return out;
    }

    private static void putIdentifier(NbtCompound compound, String key, Identifier id) {
        compound.putString(key, id == null ? "" : id.toString());
    }

    private static NbtCompound encodeBox(Box box) {
        NbtCompound out = new NbtCompound();
        out.putDouble(MIN_X_KEY, box.minX);
        out.putDouble(MIN_Y_KEY, box.minY);
        out.putDouble(MIN_Z_KEY, box.minZ);
        out.putDouble(MAX_X_KEY, box.maxX);
        out.putDouble(MAX_Y_KEY, box.maxY);
        out.putDouble(MAX_Z_KEY, box.maxZ);
        return out;
    }

    private static NbtElement encodeItem(ItemStack stack) {
        // Encoding only needs the entry's key, so plain NbtOps is sufficient and does not
        // depend on which registries are currently loaded.
        return ItemStack.CODEC.encodeStart(NbtOps.INSTANCE, stack)
                .getOrThrow(message -> new IllegalArgumentException("could not encode map item " + stack + ": " + message));
    }

    private static MapVariables readVariables(NbtCompound tag, Identifier id) {
        MapPoint arrival = readPoint(tag, ARRIVAL_KEY, id);
        MapPoint spectator = readPoint(tag, SPECTATOR_KEY, id);
        Box playArea = readBox(tag, PLAY_AREA_KEY, id);
        Identifier mapEffect = readIdentifier(tag, MAP_EFFECT_KEY, id);
        int timeOfDay = tag.contains(TIME_OF_DAY_KEY) ? tag.getInt(TIME_OF_DAY_KEY) : MapVariables.KEEP_TIME;
        String weather = tag.contains(WEATHER_KEY) ? tag.getString(WEATHER_KEY) : MapVariables.KEEP_WEATHER;
        List<Identifier> modes = readIdentifiers(tag, MODES_KEY, id);
        Identifier defaultMode = readIdentifier(tag, DEFAULT_MODE_KEY, id);
        if (defaultMode == null && !modes.isEmpty()) {
            defaultMode = modes.get(0);
        }
        List<MapPoint> arrivals = new ArrayList<>();
        if (tag.contains(ARRIVALS_KEY, NbtElement.LIST_TYPE)) {
            NbtList list = tag.getList(ARRIVALS_KEY, NbtElement.COMPOUND_TYPE);
            for (int i = 0; i < list.size(); i++) {
                arrivals.add(readPointCompound(list.getCompound(i), ARRIVALS_KEY, id));
            }
        }
        // Older files have no offset and must keep pasting at the yard corner.
        int[] offset = tag.getIntArray(PASTE_OFFSET_KEY);
        Vec3i pasteOffset = offset.length == 3
                ? new Vec3i(offset[0], offset[1], offset[2])
                : Vec3i.ZERO;
        return new MapVariables(
                arrival,
                spectator,
                playArea,
                mapEffect,
                timeOfDay,
                weather,
                modes,
                defaultMode,
                tag.getInt(MIN_PLAYERS_KEY),
                tag.getInt(MAX_PLAYERS_KEY),
                arrivals,
                tag.contains(STEEL_DOORS_KEY) && tag.getBoolean(STEEL_DOORS_KEY),
                pasteOffset);
    }

    private static MapPoint readPoint(NbtCompound tag, String key, Identifier id) {
        return readPointCompound(requireCompound(tag, key, id), key, id);
    }

    private static MapPoint readPointCompound(NbtCompound point, String key, Identifier id) {
        if (!point.contains(POINT_X_KEY) || !point.contains(POINT_Y_KEY) || !point.contains(POINT_Z_KEY)
                || !point.contains(POINT_YAW_KEY) || !point.contains(POINT_PITCH_KEY)) {
            throw new IllegalArgumentException("map " + id + " has an incomplete " + key + " point");
        }
        Vec3i offset = new Vec3i(
                point.getInt(POINT_X_KEY), point.getInt(POINT_Y_KEY), point.getInt(POINT_Z_KEY));
        return new MapPoint(offset, point.getFloat(POINT_YAW_KEY), point.getFloat(POINT_PITCH_KEY));
    }

    private static Box readBox(NbtCompound tag, String key, Identifier id) {
        NbtCompound area = requireCompound(tag, key, id);
        return new Box(
                readDouble(area, MIN_X_KEY, id),
                readDouble(area, MIN_Y_KEY, id),
                readDouble(area, MIN_Z_KEY, id),
                readDouble(area, MAX_X_KEY, id),
                readDouble(area, MAX_Y_KEY, id),
                readDouble(area, MAX_Z_KEY, id));
    }

    private static double readDouble(NbtCompound tag, String key, Identifier id) {
        if (!tag.contains(key)) {
            throw new IllegalArgumentException("map " + id + " is missing " + key + " in its play area");
        }
        return tag.getDouble(key);
    }

    private static Identifier readIdentifier(NbtCompound tag, String key, Identifier id) {
        if (!tag.contains(key, NbtElement.STRING_TYPE)) {
            return null;
        }
        String value = tag.getString(key);
        if (value.isEmpty()) {
            return null;
        }
        Identifier parsed = Identifier.tryParse(value);
        if (parsed == null) {
            throw new IllegalArgumentException("map " + id + " has an invalid identifier in " + key + ": " + value);
        }
        return parsed;
    }

    private static List<Identifier> readIdentifiers(NbtCompound tag, String key, Identifier id) {
        if (!tag.contains(key)) {
            return List.of();
        }
        if (tag.getType(key) != NbtElement.LIST_TYPE) {
            throw new IllegalArgumentException("map " + id + " has a " + key + " that is not a list");
        }
        NbtList list = tag.getList(key, NbtElement.STRING_TYPE);
        List<Identifier> ids = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            String value = list.getString(i);
            if (value.isEmpty()) {
                continue;
            }
            Identifier parsed = Identifier.tryParse(value);
            if (parsed == null) {
                throw new IllegalArgumentException("map " + id + " has an invalid identifier in " + key + ": " + value);
            }
            ids.add(parsed);
        }
        return ids;
    }

    /**
     * Reads the four role lists. Format 1 stored a flat item list, which is intentionally
     * dropped instead of being migrated into one of the role lists.
     */
    private static RoleItems readItems(NbtCompound root, int format, Identifier id) {
        if (format < 2 || !root.contains(ITEMS_KEY, NbtElement.COMPOUND_TYPE)) {
            return RoleItems.EMPTY;
        }
        NbtCompound items = root.getCompound(ITEMS_KEY);
        return new RoleItems(
                readItemList(items, ALL_ITEMS_KEY, id),
                readItemList(items, CIV_ITEMS_KEY, id),
                readItemList(items, VIGI_ITEMS_KEY, id),
                readItemList(items, KILLER_ITEMS_KEY, id));
    }

    private static List<ItemStack> readItemList(NbtCompound items, String key, Identifier id) {
        if (!items.contains(key)) {
            return List.of();
        }
        if (items.getType(key) != NbtElement.LIST_TYPE) {
            throw new IllegalArgumentException("map " + id + " has an items." + key + " tag that is not a list");
        }
        NbtList list = items.getList(key, NbtElement.COMPOUND_TYPE);
        List<ItemStack> stacks = new ArrayList<>(Math.min(list.size(), MapDefinition.ROLE_ITEM_LIMIT));
        DynamicOps<NbtElement> ops = null;
        for (int i = 0; i < list.size(); i++) {
            if (ops == null) {
                ops = itemDecodeOps();
            }
            int index = i;
            ItemStack stack = ItemStack.CODEC.parse(ops, list.get(i))
                    .getOrThrow(message -> new IllegalArgumentException(
                            "could not read item " + index + " of map " + id + " (" + key + "): " + message));
            if (!stack.isEmpty()) {
                stacks.add(stack);
                if (stacks.size() == MapDefinition.ROLE_ITEM_LIMIT) {
                    break;
                }
            }
        }
        return stacks;
    }

    /** Format 2 stores room names at the top level; older formats have none. */
    private static List<String> readRooms(NbtCompound root, int format) {
        if (format < 2 || !root.contains(ROOMS_KEY)) {
            return List.of();
        }
        NbtList list = root.getList(ROOMS_KEY, NbtElement.STRING_TYPE);
        List<String> rooms = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            String room = list.getString(i);
            if (!room.isEmpty()) {
                rooms.add(room);
            }
        }
        return rooms;
    }

    private static DynamicOps<NbtElement> itemDecodeOps() {
        Supplier<? extends RegistryWrapper.WrapperLookup> supplier = registryLookupSupplier;
        RegistryWrapper.WrapperLookup lookup = supplier == null ? null : supplier.get();
        if (lookup == null) {
            lookup = StaticRegistryLookup.INSTANCE;
        }
        return RegistryOps.of(NbtOps.INSTANCE, lookup);
    }

    private static NbtCompound requireCompound(NbtCompound parent, String key, Identifier id) {
        if (!parent.contains(key, NbtElement.COMPOUND_TYPE)) {
            throw new IllegalArgumentException("map " + id + " is missing the " + key + " compound");
        }
        return parent.getCompound(key);
    }

    /** Also used by {@link KittyMapImport} to read the referenced structure NBT. */
    static NbtCompound readNbt(byte[] data) throws IOException {
        NbtSizeTracker tracker = NbtSizeTracker.of(MAX_NBT_BYTES);
        if (isGzip(data)) {
            try (InputStream input = new ByteArrayInputStream(data)) {
                return NbtIo.readCompressed(input, tracker);
            }
        }
        try (DataInputStream input = new DataInputStream(new ByteArrayInputStream(data))) {
            return NbtIo.readCompound(input, tracker);
        }
    }

    private static byte[] writeRaw(NbtCompound root, Identifier id) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream output = new DataOutputStream(bytes)) {
            NbtIo.writeCompound(root, output);
        } catch (IOException e) {
            throw new IllegalStateException("could not encode map " + id, e);
        }
        return bytes.toByteArray();
    }

    private static byte[] writeGzip(NbtCompound root, Identifier id) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
            NbtIo.writeCompressed(root, bytes);
        } catch (IOException e) {
            throw new IllegalStateException("could not compress map " + id, e);
        }
        return bytes.toByteArray();
    }

    private static boolean isGzip(byte[] data) {
        return data.length >= 2 && (data[0] & 0xFF) == 0x1F && (data[1] & 0xFF) == 0x8B;
    }

    /** The four role item lists as read from one file. */
    private record RoleItems(
            List<ItemStack> all,
            List<ItemStack> civ,
            List<ItemStack> vigi,
            List<ItemStack> killer
    ) {
        private static final RoleItems EMPTY = new RoleItems(List.of(), List.of(), List.of(), List.of());
    }

    /**
     * Built-in registries only. This is enough for item ids and static-registry
     * components; datapack-backed components need the live lookup installed above.
     */
    private static final class StaticRegistryLookup {
        private static final RegistryWrapper.WrapperLookup INSTANCE = RegistryWrapper.WrapperLookup.of(
                Registries.REGISTRIES.stream()
                        .map(registry -> (RegistryWrapper.Impl<?>) registry.getReadOnlyWrapper()));
    }
}
