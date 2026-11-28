package online.inklingyoshi.wathe_utils.editor;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.structure.StructureTemplate;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3i;
import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.block.entity.MapEditorBlockEntity;
import online.inklingyoshi.wathe_utils.map.MapDefinition;
import online.inklingyoshi.wathe_utils.map.MapPoint;
import online.inklingyoshi.wathe_utils.map.MapVariables;
import online.inklingyoshi.wathe_utils.map.ServerMapManager;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Fills an editor block's draft from a loaded map file. This is the inverse of
 * {@link MapSaver}: play-area and arrival offsets become world coordinates through the
 * map's paste origin, so saving the draft again writes the same offsets. Loading only
 * touches the draft and never the world.
 *
 * <p>The play area is stored relative to the structure's minimum corner with an exclusive
 * maximum, exactly like {@link MapSaver} writes it. A corner therefore maps to the first
 * block at or after the box minimum and the last block before the box maximum.
 */
public final class MapLoader {
    private MapLoader() {
    }

    /**
     * Copies the map into the draft.
     *
     * @return the problems that prevented loading; empty on success. The draft is only
     *         changed when the result is empty.
     */
    public static List<String> load(MinecraftServer server, MapEditorBlockEntity editor,
                                    MapDefinition map) {
        Objects.requireNonNull(server, "server");
        Objects.requireNonNull(editor, "editor");
        Objects.requireNonNull(map, "map");

        if (!map.hasStructure()) {
            // A static map is already in the world and saving always captures a structure,
            // so loading it would turn the lobby into a new dynamic map on the next save.
            return List.of("Map " + map.id() + " has no structure to edit.");
        }
        MapVariables variables = map.variables();
        Box playArea = variables == null ? null : variables.playArea();
        if (playArea == null) {
            return List.of("Map " + map.id() + " has no play area.");
        }
        BlockPos origin = ServerMapManager.get().pasteOrigin(map);
        if (origin == null) {
            return List.of("The lobby play area is unknown; set it with /wathe_utils "
                    + "lobby-stock or lobby-area first.");
        }

        int minX = (int) Math.floor(playArea.minX);
        int minY = (int) Math.floor(playArea.minY);
        int minZ = (int) Math.floor(playArea.minZ);
        int maxX = (int) Math.ceil(playArea.maxX) - 1;
        int maxY = (int) Math.ceil(playArea.maxY) - 1;
        int maxZ = (int) Math.ceil(playArea.maxZ) - 1;
        // A hand-edited file may carry an empty or inverted box; keep at least one block
        // rather than writing a selection the saver would reject.
        if (maxX < minX) maxX = minX;
        if (maxY < minY) maxY = minY;
        if (maxZ < minZ) maxZ = minZ;
        BlockPos worldMin = origin.add(minX, minY, minZ);
        BlockPos worldMax = origin.add(maxX, maxY, maxZ);
        // The saver always writes the selection as the map's play area, so a selection taken
        // from a play area that is not the whole structure would crop the structure on the
        // next save. Editor-written files always span the structure; for anything else take
        // the structure box and say so.
        Vec3i structureSize = structureSize(map.structure());
        if (structureSize != null) {
            BlockPos structureMin = origin;
            BlockPos structureMax = origin.add(structureSize.getX() - 1, structureSize.getY() - 1,
                    structureSize.getZ() - 1);
            if (!structureMin.equals(worldMin) || !structureMax.equals(worldMax)) {
                WatheUtils.LOGGER.warn("Map {} has a play area that does not match its structure; "
                        + "the editor selection uses the structure box", map.id());
                worldMin = structureMin;
                worldMax = structureMax;
            }
        }

        List<BlockPos> arrivals = new ArrayList<>();
        BlockPos primary = worldPoint(origin, variables.arrival());
        if (primary != null) arrivals.add(primary);
        for (MapPoint extra : variables.arrivals()) {
            BlockPos pos = worldPoint(origin, extra);
            if (pos != null) arrivals.add(pos);
        }

        editor.setMapId(map.id().getPath());
        editor.setMapName(map.name());
        editor.setAuthor(map.author());
        editor.setColor(map.iconBorderColor());
        editor.setTextColor(map.textColor());
        editor.setFallbackColor(map.fallbackColor());
        // The file's bytes are the icon; clearing the resource path stops the saver from
        // resolving a stale draft path when the loaded icon is empty.
        editor.setIconPath("");
        editor.setIconBytes(map.icon());
        editor.setBackgroundBytes(map.background());
        editor.setBlurhash(map.blurhash());
        editor.setSelection(worldMin, worldMax);
        editor.setArrivals(arrivals);
        editor.setLoadOrigin(origin);
        editor.setTimeOfDay(variables.timeOfDay());
        editor.setMapEffect(variables.mapEffect());
        editor.setSteelDoorsLocked(variables.steelDoorsLocked());
        editor.setMinPlayers(variables.minPlayers());
        editor.setMaxPlayers(variables.maxPlayers());
        editor.setWeather(variables.weather());
        editor.setPasteOffset(variables.pasteOffset());
        editor.setRooms(map.rooms());

        editor.clear();
        fillRole(editor, MapEditorBlockEntity.ALL_SLOTS_START, map.allItems());
        fillRole(editor, MapEditorBlockEntity.CIV_SLOTS_START, map.civItems());
        fillRole(editor, MapEditorBlockEntity.VIGI_SLOTS_START, map.vigiItems());
        fillRole(editor, MapEditorBlockEntity.KILLER_SLOTS_START, map.killerItems());
        return List.of();
    }

    private static BlockPos worldPoint(BlockPos origin, MapPoint point) {
        return point == null ? null : origin.add(point.offset());
    }

    /** The structure's size from its NBT, or null when the tag carries none. */
    private static Vec3i structureSize(NbtCompound structure) {
        if (structure == null) return null;
        NbtList size = structure.getList(StructureTemplate.SIZE_KEY, NbtElement.INT_TYPE);
        if (size.size() != 3) return null;
        return new Vec3i(size.getInt(0), size.getInt(1), size.getInt(2));
    }

    private static void fillRole(MapEditorBlockEntity editor, int start, List<ItemStack> items) {
        for (int i = 0; i < MapEditorBlockEntity.SLOTS_PER_ROLE; i++) {
            editor.setStack(start + i, i < items.size() ? items.get(i) : ItemStack.EMPTY);
        }
    }
}
