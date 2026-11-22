package online.inklingyoshi.wathe_utils.block.entity;

import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventories;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtString;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.util.Identifier;
import net.minecraft.util.collection.DefaultedList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import online.inklingyoshi.wathe_utils.EditorContent;
import online.inklingyoshi.wathe_utils.map.MapVariables;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Block entity for the map editor block. It stores the save-block settings that are not
 * part of the two-corner selection: identity, presentation, markers, allowed modes, player
 * limits and the item table. Coordinates are stored in world space while editing; the
 * saver converts them to offsets relative to the selection's minimum corner.
 */
public class MapEditorBlockEntity extends BlockEntity implements Inventory {
    public static final int ITEM_SLOTS = 27;

    private static final String KEY_MAP_ID = "mapId";
    private static final String KEY_MAP_NAME = "mapName";
    private static final String KEY_AUTHOR = "author";
    private static final String KEY_COLOR = "color";
    private static final String KEY_ICON_PATH = "iconPath";
    private static final String KEY_TIME_OF_DAY = "timeOfDay";
    private static final String KEY_STATIC = "static";
    private static final String KEY_ARRIVAL_POS = "arrivalPos";
    private static final String KEY_SPECTATOR_POS = "spectatorPos";
    private static final String KEY_PLAY_AREA = "playArea";
    private static final String KEY_MODES = "modes";
    private static final String KEY_DEFAULT_MODE = "defaultMode";
    private static final String KEY_MIN_PLAYERS = "minPlayers";
    private static final String KEY_MAX_PLAYERS = "maxPlayers";
    private static final String KEY_ITEMS = "items";

    private static final String KEY_BOX_MIN_X = "minX";
    private static final String KEY_BOX_MIN_Y = "minY";
    private static final String KEY_BOX_MIN_Z = "minZ";
    private static final String KEY_BOX_MAX_X = "maxX";
    private static final String KEY_BOX_MAX_Y = "maxY";
    private static final String KEY_BOX_MAX_Z = "maxZ";

    private final DefaultedList<ItemStack> items = DefaultedList.ofSize(ITEM_SLOTS, ItemStack.EMPTY);
    private final List<Identifier> modes = new ArrayList<>();

    private String mapId = "";
    private String mapName = "";
    private String author = "";
    private int color = 0xFFFFFF;
    private String iconPath = "";
    private int timeOfDay = MapVariables.KEEP_TIME;
    private boolean isStatic;
    private BlockPos arrivalPos;
    private BlockPos spectatorPos;
    private Box playArea;
    private Identifier defaultMode;
    private int minPlayers;
    private int maxPlayers;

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

    /** Resource path of the map icon, e.g. {@code wathe_utils:textures/gui/map_icons/x.png}. */
    public String iconPath() {
        return iconPath;
    }

    public void setIconPath(String iconPath) {
        this.iconPath = Objects.requireNonNullElse(iconPath, "");
        markDirty();
    }

    public int timeOfDay() {
        return timeOfDay;
    }

    public void setTimeOfDay(int timeOfDay) {
        this.timeOfDay = timeOfDay;
        markDirty();
    }

    public boolean isStatic() {
        return isStatic;
    }

    public void setStatic(boolean isStatic) {
        this.isStatic = isStatic;
        markDirty();
    }

    public BlockPos arrivalPos() {
        return arrivalPos;
    }

    public void setArrivalPos(BlockPos arrivalPos) {
        this.arrivalPos = arrivalPos == null ? null : arrivalPos.toImmutable();
        markDirty();
    }

    public BlockPos spectatorPos() {
        return spectatorPos;
    }

    public void setSpectatorPos(BlockPos spectatorPos) {
        this.spectatorPos = spectatorPos == null ? null : spectatorPos.toImmutable();
        markDirty();
    }

    /** Custom play area in world space, or null to default to the selection. */
    public Box playArea() {
        return playArea;
    }

    public void setPlayArea(Box playArea) {
        this.playArea = playArea;
        markDirty();
    }

    public List<Identifier> modes() {
        return List.copyOf(modes);
    }

    public void setModes(List<Identifier> modes) {
        Objects.requireNonNull(modes, "modes");
        this.modes.clear();
        for (Identifier mode : modes) {
            if (mode != null) this.modes.add(mode);
        }
        markDirty();
    }

    public Identifier defaultMode() {
        return defaultMode;
    }

    public void setDefaultMode(Identifier defaultMode) {
        this.defaultMode = defaultMode;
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

    /** Copy of the item table; empty slots are included as empty stacks. */
    public List<ItemStack> items() {
        return List.copyOf(items);
    }

    public void setItems(List<ItemStack> stacks) {
        Objects.requireNonNull(stacks, "stacks");
        for (int i = 0; i < items.size(); i++) {
            ItemStack stack = i < stacks.size() ? stacks.get(i) : null;
            items.set(i, stack == null ? ItemStack.EMPTY : stack.copy());
        }
        markDirty();
    }

    public void setItem(int slot, ItemStack stack) {
        if (slot < 0 || slot >= items.size()) {
            throw new IndexOutOfBoundsException("slot " + slot + " outside 0.." + (items.size() - 1));
        }
        items.set(slot, stack == null ? ItemStack.EMPTY : stack.copy());
        markDirty();
    }

    // --- Inventory (the screen handler's 27-slot grid) ----------------------------

    @Override
    public int size() {
        return items.size();
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack stack : items) {
            if (!stack.isEmpty()) return false;
        }
        return true;
    }

    @Override
    public ItemStack getStack(int slot) {
        return items.get(slot);
    }

    @Override
    public ItemStack removeStack(int slot, int amount) {
        ItemStack removed = Inventories.splitStack(items, slot, amount);
        if (!removed.isEmpty()) markDirty();
        return removed;
    }

    @Override
    public ItemStack removeStack(int slot) {
        ItemStack removed = Inventories.removeStack(items, slot);
        if (!removed.isEmpty()) markDirty();
        return removed;
    }

    @Override
    public void setStack(int slot, ItemStack stack) {
        items.set(slot, stack == null ? ItemStack.EMPTY : stack);
        markDirty();
    }

    @Override
    public boolean canPlayerUse(PlayerEntity player) {
        return Inventory.canPlayerUse(this, player);
    }

    @Override
    public void clear() {
        for (int i = 0; i < items.size(); i++) {
            items.set(i, ItemStack.EMPTY);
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
        nbt.putString(KEY_ICON_PATH, iconPath);
        nbt.putInt(KEY_TIME_OF_DAY, timeOfDay);
        nbt.putBoolean(KEY_STATIC, isStatic);
        if (arrivalPos != null) nbt.putIntArray(KEY_ARRIVAL_POS, toIntArray(arrivalPos));
        if (spectatorPos != null) nbt.putIntArray(KEY_SPECTATOR_POS, toIntArray(spectatorPos));
        if (playArea != null) nbt.put(KEY_PLAY_AREA, writeBox(playArea));

        NbtList modeList = new NbtList();
        for (Identifier mode : modes) {
            modeList.add(NbtString.of(mode.toString()));
        }
        nbt.put(KEY_MODES, modeList);
        if (defaultMode != null) nbt.putString(KEY_DEFAULT_MODE, defaultMode.toString());
        nbt.putInt(KEY_MIN_PLAYERS, minPlayers);
        nbt.putInt(KEY_MAX_PLAYERS, maxPlayers);
        nbt.put(KEY_ITEMS, Inventories.writeNbt(new NbtCompound(), items, registries));
    }

    @Override
    protected void readNbt(NbtCompound nbt, RegistryWrapper.WrapperLookup registries) {
        mapId = nbt.getString(KEY_MAP_ID);
        mapName = nbt.getString(KEY_MAP_NAME);
        author = nbt.getString(KEY_AUTHOR);
        color = nbt.contains(KEY_COLOR) ? nbt.getInt(KEY_COLOR) : 0xFFFFFF;
        iconPath = nbt.getString(KEY_ICON_PATH);
        timeOfDay = nbt.contains(KEY_TIME_OF_DAY) ? nbt.getInt(KEY_TIME_OF_DAY) : MapVariables.KEEP_TIME;
        isStatic = nbt.getBoolean(KEY_STATIC);
        arrivalPos = readPos(nbt, KEY_ARRIVAL_POS);
        spectatorPos = readPos(nbt, KEY_SPECTATOR_POS);
        playArea = nbt.contains(KEY_PLAY_AREA, NbtElement.COMPOUND_TYPE)
                ? readBox(nbt.getCompound(KEY_PLAY_AREA)) : null;

        modes.clear();
        NbtList modeList = nbt.getList(KEY_MODES, NbtElement.STRING_TYPE);
        for (int i = 0; i < modeList.size(); i++) {
            Identifier mode = Identifier.tryParse(modeList.getString(i));
            if (mode != null) modes.add(mode);
        }
        defaultMode = parseIdentifier(nbt.getString(KEY_DEFAULT_MODE));
        minPlayers = nbt.getInt(KEY_MIN_PLAYERS);
        maxPlayers = nbt.getInt(KEY_MAX_PLAYERS);

        for (int i = 0; i < items.size(); i++) {
            items.set(i, ItemStack.EMPTY);
        }
        if (nbt.contains(KEY_ITEMS, NbtElement.COMPOUND_TYPE)) {
            Inventories.readNbt(nbt.getCompound(KEY_ITEMS), items, registries);
        }
    }

    private static int[] toIntArray(BlockPos pos) {
        return new int[]{pos.getX(), pos.getY(), pos.getZ()};
    }

    private static BlockPos readPos(NbtCompound nbt, String key) {
        if (!nbt.contains(key, NbtElement.INT_ARRAY_TYPE)) return null;
        int[] values = nbt.getIntArray(key);
        return values.length == 3 ? new BlockPos(values[0], values[1], values[2]) : null;
    }

    private static NbtCompound writeBox(Box box) {
        NbtCompound out = new NbtCompound();
        out.putDouble(KEY_BOX_MIN_X, box.minX);
        out.putDouble(KEY_BOX_MIN_Y, box.minY);
        out.putDouble(KEY_BOX_MIN_Z, box.minZ);
        out.putDouble(KEY_BOX_MAX_X, box.maxX);
        out.putDouble(KEY_BOX_MAX_Y, box.maxY);
        out.putDouble(KEY_BOX_MAX_Z, box.maxZ);
        return out;
    }

    private static Box readBox(NbtCompound tag) {
        return new Box(
                tag.getDouble(KEY_BOX_MIN_X), tag.getDouble(KEY_BOX_MIN_Y), tag.getDouble(KEY_BOX_MIN_Z),
                tag.getDouble(KEY_BOX_MAX_X), tag.getDouble(KEY_BOX_MAX_Y), tag.getDouble(KEY_BOX_MAX_Z));
    }

    private static Identifier parseIdentifier(String value) {
        return value == null || value.isEmpty() ? null : Identifier.tryParse(value);
    }
}
