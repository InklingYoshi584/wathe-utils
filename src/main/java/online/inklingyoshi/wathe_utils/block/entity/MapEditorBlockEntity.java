package online.inklingyoshi.wathe_utils.block.entity;

import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import dev.doctor4t.wathe.api.WatheMapEffects;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventories;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIntArray;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.util.Identifier;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3i;
import online.inklingyoshi.wathe_utils.EditorContent;
import online.inklingyoshi.wathe_utils.map.MapDefinition;
import online.inklingyoshi.wathe_utils.map.MapVariables;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Block entity for the map editor block. It is the map document: identity, presentation,
 * the two selection corners, the arrival anchors, player limits, the four role item
 * lists and the map's room names. Coordinates are stored in
 * world space while editing; the saver converts them to offsets relative to the
 * selection's minimum corner.
 *
 * <p>The play area is always the selection, so no separate bounds are stored. The item
 * slots are laid out as five slots per role in the order all, civ, vigi, killer. The slot
 * indices are {@link #ALL_SLOTS_START} and up; {@link #getStack(int)} and
 * {@link #setStack(int, ItemStack)} accept exactly those twenty indices.
 */
public class MapEditorBlockEntity extends BlockEntity implements Inventory {
    /** Slots reserved for each role item list. */
    public static final int SLOTS_PER_ROLE = MapDefinition.ROLE_ITEM_LIMIT;
    /** Total item slots: four roles of five. */
    public static final int ROLE_SLOT_COUNT = SLOTS_PER_ROLE * 4;
    public static final int ALL_SLOTS_START = 0;
    public static final int CIV_SLOTS_START = SLOTS_PER_ROLE;
    public static final int VIGI_SLOTS_START = SLOTS_PER_ROLE * 2;
    public static final int KILLER_SLOTS_START = SLOTS_PER_ROLE * 3;

    private static final String KEY_MAP_ID = "mapId";
    private static final String KEY_MAP_NAME = "mapName";
    private static final String KEY_AUTHOR = "author";
    private static final String KEY_COLOR = "color";
    private static final String KEY_TEXT_COLOR = "textColor";
    private static final String KEY_FALLBACK_COLOR = "fallbackColor";
    private static final String KEY_ICON_PATH = "iconPath";
    private static final String KEY_ICON_BYTES = "iconBytes";
    private static final String KEY_BACKGROUND_BYTES = "backgroundBytes";
    private static final String KEY_BLURHASH = "blurhash";
    private static final String KEY_TIME_OF_DAY = "timeOfDay";
    private static final String KEY_SELECTION_A = "selectionA";
    private static final String KEY_SELECTION_B = "selectionB";
    private static final String KEY_ARRIVALS = "arrivals";
    /** Legacy single arrival; only read when {@link #KEY_ARRIVALS} is absent. */
    private static final String KEY_ARRIVAL_POS = "arrivalPos";
    private static final String KEY_MIN_PLAYERS = "minPlayers";
    private static final String KEY_MAX_PLAYERS = "maxPlayers";
    private static final String KEY_ITEMS = "items";
    private static final String KEY_ALL_ITEMS = "all";
    private static final String KEY_CIV_ITEMS = "civ";
    private static final String KEY_VIGI_ITEMS = "vigi";
    private static final String KEY_KILLER_ITEMS = "killer";
    private static final String KEY_ROOMS = "rooms";
    private static final String KEY_MAP_EFFECT = "mapEffect";
    private static final String KEY_STEEL_DOORS = "steelDoorsLocked";
    private static final String KEY_WEATHER = "weather";
    private static final String KEY_PASTE_OFFSET = "pasteOffset";
    /** Paste origin used when the draft was loaded; Paste translates from it. */
    private static final String KEY_LOAD_ORIGIN = "loadOrigin";

    private static final byte[] EMPTY_BYTES = new byte[0];

    private final DefaultedList<ItemStack> roleItems =
            DefaultedList.ofSize(ROLE_SLOT_COUNT, ItemStack.EMPTY);
    private final List<String> rooms = new ArrayList<>();

    private String mapId = "";
    private String mapName = "";
    private String author = "";
    private int color = MapDefinition.DEFAULT_ICON_BORDER_COLOR;
    private int textColor = MapDefinition.DEFAULT_TEXT_COLOR;
    private int fallbackColor = MapDefinition.DEFAULT_FALLBACK_COLOR;
    private String iconPath = "";
    private byte[] iconBytes = EMPTY_BYTES;
    private byte[] backgroundBytes = EMPTY_BYTES;
    private String blurhash = "";
    private int timeOfDay = MapVariables.DAY_TICKS;
    private BlockPos selectionA;
    private BlockPos selectionB;
    private final List<BlockPos> arrivals = new ArrayList<>();
    private int minPlayers;
    private int maxPlayers;
    /** Motion of the round: the generic (still) effect or a Harpy Express train effect. */
    private Identifier mapEffect = WatheMapEffects.GENERIC_ID;
    /** Whether the map's steel doors stay locked for the whole round. */
    private boolean steelDoorsLocked;
    /** Weather applied when the map is staged; {@link MapVariables#KEEP_WEATHER} leaves it. */
    private String weather = MapVariables.KEEP_WEATHER;
    /** Manual nudge added to the anchor-derived paste origin; zero for most maps. */
    private Vec3i pasteOffset = Vec3i.ZERO;
    /** Paste origin the draft's world coordinates were built from; null until Load. */
    private BlockPos loadOrigin;

    public MapEditorBlockEntity(BlockPos pos, BlockState state) {
        super(EditorContent.MAP_EDITOR_BLOCK_ENTITY, pos, state);
    }

    // --- Settings used by the save GUI and commands -------------------------------

    public String mapId() {
        return mapId;
    }

    public void setMapId(String mapId) {
        this.mapId = Objects.requireNonNullElse(mapId, "");
        markDirty();
    }

    public String mapName() {
        return mapName;
    }

    public void setMapName(String mapName) {
        this.mapName = Objects.requireNonNullElse(mapName, "");
        markDirty();
    }

    public String author() {
        return author;
    }

    public void setAuthor(String author) {
        this.author = Objects.requireNonNullElse(author, "");
        markDirty();
    }

    public int color() {
        return color;
    }

    public void setColor(int color) {
        this.color = color;
        markDirty();
    }

    public int textColor() {
        return textColor;
    }

    public void setTextColor(int textColor) {
        this.textColor = textColor;
        markDirty();
    }

    public int fallbackColor() {
        return fallbackColor;
    }

    public void setFallbackColor(int fallbackColor) {
        this.fallbackColor = fallbackColor;
        markDirty();
    }

    /** Resource path of the map icon, e.g. {@code wathe_utils:textures/gui/map_icons/x.png}. */
    public String iconPath() {
        return iconPath;
    }

    public void setIconPath(String iconPath) {
        this.iconPath = Objects.requireNonNullElse(iconPath, "");
        markDirty();
    }

    /** Inline icon PNG bytes; empty when the icon is still resolved from {@link #iconPath()}. */
    public byte[] iconBytes() {
        return iconBytes.clone();
    }

    public void setIconBytes(byte[] iconBytes) {
        this.iconBytes = iconBytes == null || iconBytes.length == 0 ? EMPTY_BYTES : iconBytes.clone();
        markDirty();
    }

    /** Inline background image bytes, empty when the map has no background. */
    public byte[] backgroundBytes() {
        return backgroundBytes.clone();
    }

    public void setBackgroundBytes(byte[] backgroundBytes) {
        this.backgroundBytes = backgroundBytes == null || backgroundBytes.length == 0
                ? EMPTY_BYTES : backgroundBytes.clone();
        markDirty();
    }

    /** Blurhash preview of the map background, empty when not computed. */
    public String blurhash() {
        return blurhash;
    }

    public void setBlurhash(String blurhash) {
        this.blurhash = Objects.requireNonNullElse(blurhash, "");
        markDirty();
    }

    /** One of the {@link MapVariables} time presets; always snapped on write and read. */
    public int timeOfDay() {
        return timeOfDay;
    }

    public void setTimeOfDay(int timeOfDay) {
        this.timeOfDay = MapVariables.snapTimeOfDay(timeOfDay);
        markDirty();
    }

    /** First selection corner in world space, or null until the wand sets it. */
    public BlockPos selectionA() {
        return selectionA;
    }

    /** Second selection corner in world space, or null until the wand sets it. */
    public BlockPos selectionB() {
        return selectionB;
    }

    public void setSelection(BlockPos a, BlockPos b) {
        this.selectionA = a == null ? null : a.toImmutable();
        this.selectionB = b == null ? null : b.toImmutable();
        markDirty();
    }

    /** Arrival anchors in world space; the first one is the primary arrival. */
    public List<BlockPos> arrivals() {
        return List.copyOf(arrivals);
    }

    public void setArrivals(List<BlockPos> newArrivals) {
        Objects.requireNonNull(newArrivals, "arrivals");
        arrivals.clear();
        for (BlockPos pos : newArrivals) {
            if (pos != null) arrivals.add(pos.toImmutable());
        }
        markDirty();
    }

    public int minPlayers() {
        return minPlayers;
    }

    public void setMinPlayers(int minPlayers) {
        this.minPlayers = minPlayers;
        markDirty();
    }

    public int maxPlayers() {
        return maxPlayers;
    }

    public void setMaxPlayers(int maxPlayers) {
        this.maxPlayers = maxPlayers;
        markDirty();
    }

    /** Map effect id; {@code wathe:generic} is the still scene, Harpy Express effects move. */
    public Identifier mapEffect() {
        return mapEffect == null ? WatheMapEffects.GENERIC_ID : mapEffect;
    }

    public void setMapEffect(Identifier mapEffect) {
        this.mapEffect = mapEffect == null ? WatheMapEffects.GENERIC_ID : mapEffect;
        markDirty();
    }

    public boolean steelDoorsLocked() {
        return steelDoorsLocked;
    }

    public void setSteelDoorsLocked(boolean steelDoorsLocked) {
        this.steelDoorsLocked = steelDoorsLocked;
        markDirty();
    }

    /** Weather preset applied when the map is staged; {@link MapVariables#KEEP_WEATHER} keeps it. */
    public String weather() {
        return weather;
    }

    public void setWeather(String weather) {
        this.weather = Objects.requireNonNullElse(weather, MapVariables.KEEP_WEATHER);
        markDirty();
    }

    /** Manual nudge added to the anchor-derived paste origin; zero for most maps. */
    public Vec3i pasteOffset() {
        return pasteOffset;
    }

    public void setPasteOffset(Vec3i pasteOffset) {
        this.pasteOffset = pasteOffset == null ? Vec3i.ZERO : pasteOffset;
        markDirty();
    }

    /**
     * The structure origin the selection and arrivals were converted from at Load, or null
     * before a load. Paste translates the draft by the new origin minus this origin.
     */
    public BlockPos loadOrigin() {
        return loadOrigin;
    }

    public void setLoadOrigin(BlockPos loadOrigin) {
        this.loadOrigin = loadOrigin == null ? null : loadOrigin.toImmutable();
        markDirty();
    }

    // --- Role item lists ----------------------------------------------------------

    /** Items given to every participant; includes empty slots as empty stacks. */
    public List<ItemStack> allItems() {
        return roleRange(ALL_SLOTS_START);
    }

    public List<ItemStack> civItems() {
        return roleRange(CIV_SLOTS_START);
    }

    public List<ItemStack> vigiItems() {
        return roleRange(VIGI_SLOTS_START);
    }

    public List<ItemStack> killerItems() {
        return roleRange(KILLER_SLOTS_START);
    }

    private List<ItemStack> roleRange(int start) {
        return List.copyOf(roleItems.subList(start, start + SLOTS_PER_ROLE));
    }

    // --- Rooms --------------------------------------------------------------------

    /** Wathe door key names belonging to this map, sorted and de-duplicated. */
    public List<String> rooms() {
        return List.copyOf(rooms);
    }

    public void setRooms(List<String> newRooms) {
        List<String> normalized = MapDefinition.normalizeRooms(newRooms);
        if (!rooms.equals(normalized)) {
            rooms.clear();
            rooms.addAll(normalized);
            markDirty();
        }
    }

    /** Adds one room name; blank and duplicate names are rejected (case-sensitive). */
    public boolean addRoom(String room) {
        if (room == null) return false;
        String name = room.trim();
        if (name.isEmpty() || rooms.contains(name)) return false;
        rooms.add(name);
        rooms.sort(Comparator.naturalOrder());
        markDirty();
        return true;
    }

    public boolean removeRoom(String room) {
        boolean removed = rooms.remove(room);
        if (removed) markDirty();
        return removed;
    }

    public void clearRooms() {
        if (!rooms.isEmpty()) {
            rooms.clear();
            markDirty();
        }
    }

    // --- Inventory (the screen handler's role slots) ------------------------------

    @Override
    public int size() {
        return roleItems.size();
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack stack : roleItems) {
            if (!stack.isEmpty()) return false;
        }
        return true;
    }

    @Override
    public ItemStack getStack(int slot) {
        return roleItems.get(slot);
    }

    @Override
    public ItemStack removeStack(int slot, int amount) {
        ItemStack removed = Inventories.splitStack(roleItems, slot, amount);
        if (!removed.isEmpty()) markDirty();
        return removed;
    }

    @Override
    public ItemStack removeStack(int slot) {
        ItemStack removed = Inventories.removeStack(roleItems, slot);
        if (!removed.isEmpty()) markDirty();
        return removed;
    }

    @Override
    public void setStack(int slot, ItemStack stack) {
        roleItems.set(slot, stack == null ? ItemStack.EMPTY : stack.copy());
        markDirty();
    }

    @Override
    public boolean canPlayerUse(PlayerEntity player) {
        return Inventory.canPlayerUse(this, player);
    }

    @Override
    public void clear() {
        for (int i = 0; i < roleItems.size(); i++) {
            roleItems.set(i, ItemStack.EMPTY);
        }
        markDirty();
    }

    // --- Persistence --------------------------------------------------------------

    @Override
    protected void writeNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
        nbt.putString(KEY_MAP_ID, mapId);
        nbt.putString(KEY_MAP_NAME, mapName);
        nbt.putString(KEY_AUTHOR, author);
        nbt.putInt(KEY_COLOR, color);
        nbt.putInt(KEY_TEXT_COLOR, textColor);
        nbt.putInt(KEY_FALLBACK_COLOR, fallbackColor);
        nbt.putString(KEY_ICON_PATH, iconPath);
        nbt.putByteArray(KEY_ICON_BYTES, iconBytes);
        nbt.putByteArray(KEY_BACKGROUND_BYTES, backgroundBytes);
        nbt.putString(KEY_BLURHASH, blurhash);
        nbt.putInt(KEY_TIME_OF_DAY, timeOfDay);
        if (selectionA != null) nbt.putIntArray(KEY_SELECTION_A, toIntArray(selectionA));
        if (selectionB != null) nbt.putIntArray(KEY_SELECTION_B, toIntArray(selectionB));
        NbtList arrivalList = new NbtList();
        for (BlockPos arrival : arrivals) {
            arrivalList.add(new NbtIntArray(toIntArray(arrival)));
        }
        nbt.put(KEY_ARRIVALS, arrivalList);
        // Legacy "spectatorPos", "static" and "playArea" are never written; the spectator
        // spawn is Wathe's own and the play area is the selection.

        nbt.putInt(KEY_MIN_PLAYERS, minPlayers);
        nbt.putInt(KEY_MAX_PLAYERS, maxPlayers);
        if (mapEffect != null) nbt.putString(KEY_MAP_EFFECT, mapEffect.toString());
        nbt.putBoolean(KEY_STEEL_DOORS, steelDoorsLocked);
        nbt.putString(KEY_WEATHER, weather);
        nbt.putIntArray(KEY_PASTE_OFFSET, new int[]{
                pasteOffset.getX(), pasteOffset.getY(), pasteOffset.getZ()});
        if (loadOrigin != null) nbt.putIntArray(KEY_LOAD_ORIGIN, toIntArray(loadOrigin));

        NbtCompound items = new NbtCompound();
        items.put(KEY_ALL_ITEMS, writeRole(ALL_SLOTS_START, registries));
        items.put(KEY_CIV_ITEMS, writeRole(CIV_SLOTS_START, registries));
        items.put(KEY_VIGI_ITEMS, writeRole(VIGI_SLOTS_START, registries));
        items.put(KEY_KILLER_ITEMS, writeRole(KILLER_SLOTS_START, registries));
        nbt.put(KEY_ITEMS, items);

        NbtList roomList = new NbtList();
        for (String room : rooms) {
            roomList.add(NbtString.of(room));
        }
        nbt.put(KEY_ROOMS, roomList);
    }

    @Override
    protected void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
        mapId = nbt.getString(KEY_MAP_ID);
        mapName = nbt.getString(KEY_MAP_NAME);
        author = nbt.getString(KEY_AUTHOR);
        color = nbt.contains(KEY_COLOR) ? nbt.getInt(KEY_COLOR) : MapDefinition.DEFAULT_ICON_BORDER_COLOR;
        textColor = nbt.contains(KEY_TEXT_COLOR) ? nbt.getInt(KEY_TEXT_COLOR) : MapDefinition.DEFAULT_TEXT_COLOR;
        fallbackColor = nbt.contains(KEY_FALLBACK_COLOR)
                ? nbt.getInt(KEY_FALLBACK_COLOR) : MapDefinition.DEFAULT_FALLBACK_COLOR;
        iconPath = nbt.getString(KEY_ICON_PATH);
        iconBytes = nbt.contains(KEY_ICON_BYTES) ? nbt.getByteArray(KEY_ICON_BYTES) : EMPTY_BYTES;
        backgroundBytes = nbt.contains(KEY_BACKGROUND_BYTES)
                ? nbt.getByteArray(KEY_BACKGROUND_BYTES) : EMPTY_BYTES;
        blurhash = nbt.getString(KEY_BLURHASH);
        timeOfDay = MapVariables.snapTimeOfDay(
                nbt.contains(KEY_TIME_OF_DAY) ? nbt.getInt(KEY_TIME_OF_DAY) : MapVariables.DAY_TICKS);
        selectionA = readPos(nbt, KEY_SELECTION_A);
        selectionB = readPos(nbt, KEY_SELECTION_B);
        arrivals.clear();
        if (nbt.contains(KEY_ARRIVALS)) {
            NbtList arrivalList = nbt.getList(KEY_ARRIVALS, NbtElement.INT_ARRAY_TYPE);
            for (int i = 0; i < arrivalList.size(); i++) {
                BlockPos pos = readPos(arrivalList.getIntArray(i));
                if (pos != null) arrivals.add(pos);
            }
        } else {
            // Documents from before the anchor list held a single arrival.
            BlockPos legacyArrival = readPos(nbt, KEY_ARRIVAL_POS);
            if (legacyArrival != null) arrivals.add(legacyArrival);
        }
        // A legacy "spectatorPos" key is not read: the spectator spawn is Wathe's own and is
        // never authored here. Legacy "static" and "playArea" keys are ignored too; the play
        // area is the selection.

        minPlayers = nbt.getInt(KEY_MIN_PLAYERS);
        maxPlayers = nbt.getInt(KEY_MAX_PLAYERS);
        Identifier effect = parseIdentifier(nbt.getString(KEY_MAP_EFFECT));
        mapEffect = effect == null ? WatheMapEffects.GENERIC_ID : effect;
        steelDoorsLocked = nbt.getBoolean(KEY_STEEL_DOORS);
        weather = nbt.contains(KEY_WEATHER, NbtElement.STRING_TYPE)
                ? nbt.getString(KEY_WEATHER) : MapVariables.KEEP_WEATHER;
        int[] offset = nbt.getIntArray(KEY_PASTE_OFFSET);
        pasteOffset = offset.length == 3
                ? new Vec3i(offset[0], offset[1], offset[2]) : Vec3i.ZERO;
        loadOrigin = readPos(nbt, KEY_LOAD_ORIGIN);

        for (int i = 0; i < roleItems.size(); i++) {
            roleItems.set(i, ItemStack.EMPTY);
        }
        if (nbt.contains(KEY_ITEMS, NbtElement.COMPOUND_TYPE)) {
            NbtCompound items = nbt.getCompound(KEY_ITEMS);
            readRole(items, KEY_ALL_ITEMS, ALL_SLOTS_START, registries);
            readRole(items, KEY_CIV_ITEMS, CIV_SLOTS_START, registries);
            readRole(items, KEY_VIGI_ITEMS, VIGI_SLOTS_START, registries);
            readRole(items, KEY_KILLER_ITEMS, KILLER_SLOTS_START, registries);
        }

        rooms.clear();
        NbtList roomList = nbt.getList(KEY_ROOMS, NbtElement.STRING_TYPE);
        List<String> loadedRooms = new ArrayList<>(roomList.size());
        for (int i = 0; i < roomList.size(); i++) {
            loadedRooms.add(roomList.getString(i));
        }
        rooms.addAll(MapDefinition.normalizeRooms(loadedRooms));
    }

    private NbtCompound writeRole(int start, RegistryWrapper.WrapperLookup registries) {
        DefaultedList<ItemStack> block = DefaultedList.ofSize(SLOTS_PER_ROLE, ItemStack.EMPTY);
        for (int i = 0; i < SLOTS_PER_ROLE; i++) {
            ItemStack stack = roleItems.get(start + i);
            block.set(i, stack == null ? ItemStack.EMPTY : stack.copy());
        }
        return Inventories.writeNbt(new NbtCompound(), block, registries);
    }

    private void readRole(NbtCompound items, String key, int start,
                          RegistryWrapper.WrapperLookup registries) {
        if (!items.contains(key, NbtElement.COMPOUND_TYPE)) return;
        DefaultedList<ItemStack> block = DefaultedList.ofSize(SLOTS_PER_ROLE, ItemStack.EMPTY);
        Inventories.readNbt(items.getCompound(key), block, registries);
        for (int i = 0; i < SLOTS_PER_ROLE; i++) {
            roleItems.set(start + i, block.get(i));
        }
    }

    private static int[] toIntArray(BlockPos pos) {
        return new int[]{pos.getX(), pos.getY(), pos.getZ()};
    }

    private static BlockPos readPos(NbtCompound nbt, String key) {
        if (!nbt.contains(key, NbtElement.INT_ARRAY_TYPE)) return null;
        return readPos(nbt.getIntArray(key));
    }

    private static BlockPos readPos(int[] values) {
        return values != null && values.length == 3
                ? new BlockPos(values[0], values[1], values[2]) : null;
    }

    private static Identifier parseIdentifier(String value) {
        return value == null || value.isEmpty() ? null : Identifier.tryParse(value);
    }
}
