package online.inklingyoshi.wathe_utils.map;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * One loadable map. A map with a null structure is static: it already exists in the
 * world and is never pasted.
 *
 * <p>Items are stored per role. {@code allItems} is given to every participant;
 * {@code civItems}, {@code vigiItems} and {@code killerItems} are added for players with
 * that role. Each list holds at most {@link #ROLE_ITEM_LIMIT} non-empty stacks. Rooms are
 * the Wathe door key names that belong to the map, sorted and de-duplicated.
 *
 * @param id              namespaced id derived from data/&lt;namespace&gt;/wathe_utils/maps/&lt;path&gt;.nbt
 * @param format          file format version, see {@link #CURRENT_FORMAT}
 * @param iconBorderColor ARGB border drawn around the map icon
 * @param textColor       ARGB color used for the map's text
 * @param fallbackColor   ARGB color used where no icon or background is available
 * @param icon            128x128 PNG icon bytes, may be empty
 * @param background      background image bytes, may be empty
 * @param blurhash        blurhash preview string, empty when the map has none
 * @param allItems        items given to every participant
 * @param civItems        items given to civilians
 * @param vigiItems       items given to vigilantes
 * @param killerItems     items given to killers
 * @param rooms           Wathe door key names, sorted and unique
 * @param legacyKitty     true when this was imported from data/kittywathe/maps
 */
public record MapDefinition(
        Identifier id,
        int format,
        String name,
        String author,
        int iconBorderColor,
        int textColor,
        int fallbackColor,
        byte[] icon,
        byte[] background,
        String blurhash,
        boolean isStatic,
        MapVariables variables,
        NbtCompound structure,
        List<ItemStack> allItems,
        List<ItemStack> civItems,
        List<ItemStack> vigiItems,
        List<ItemStack> killerItems,
        List<String> rooms,
        boolean legacyKitty
) {
    /**
     * Current on-disk format. Format 2 replaced the flat item list with role lists and
     * added rooms; format 3 replaces the single color with the border, text and fallback
     * colors and adds the background image and blurhash.
     */
    public static final int CURRENT_FORMAT = 3;

    /** Text color used when a file has no {@code textColor} key. */
    public static final int DEFAULT_TEXT_COLOR = 0xFFFFFFFF;
    /** Fallback color used when a file has no {@code fallbackColor} key. */
    public static final int DEFAULT_FALLBACK_COLOR = 0xFF101018;
    /** Border color used when neither an icon border nor a legacy color key is present. */
    public static final int DEFAULT_ICON_BORDER_COLOR = 0xFFFFFF;

    /** Maximum number of item stacks per role list. */
    public static final int ROLE_ITEM_LIMIT = 5;

    private static final byte[] EMPTY_BYTES = new byte[0];

    public MapDefinition {
        icon = icon == null ? EMPTY_BYTES : icon;
        background = background == null ? EMPTY_BYTES : background;
        blurhash = Objects.requireNonNullElse(blurhash, "");
        allItems = copyItems(allItems);
        civItems = copyItems(civItems);
        vigiItems = copyItems(vigiItems);
        killerItems = copyItems(killerItems);
        rooms = normalizeRooms(rooms);
    }

    public boolean hasStructure() {
        return !isStatic && structure != null;
    }

    /** Trims, drops blanks, de-duplicates (case-sensitive) and sorts room names. */
    public static List<String> normalizeRooms(List<String> rooms) {
        if (rooms == null || rooms.isEmpty()) {
            return List.of();
        }
        return rooms.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(name -> !name.isEmpty())
                .distinct()
                .sorted()
                .toList();
    }

    private static List<ItemStack> copyItems(List<ItemStack> stacks) {
        if (stacks == null || stacks.isEmpty()) {
            return List.of();
        }
        List<ItemStack> out = new ArrayList<>(Math.min(stacks.size(), ROLE_ITEM_LIMIT));
        for (ItemStack stack : stacks) {
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            out.add(stack.copy());
            if (out.size() == ROLE_ITEM_LIMIT) {
                break;
            }
        }
        return List.copyOf(out);
    }
}
