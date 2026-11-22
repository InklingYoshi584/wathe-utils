package online.inklingyoshi.wathe_utils.map;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.Identifier;

import java.util.List;

/**
 * One loadable map. A map with a null structure is static: it already exists in the
 * world and is never pasted.
 *
 * @param id         namespaced id derived from data/&lt;namespace&gt;/wathe_utils/maps/&lt;path&gt;.nbt
 * @param format     file format version, see {@link #CURRENT_FORMAT}
 * @param icon       128x128 PNG bytes, may be empty
 * @param legacyKitty true when this was imported from data/kittywathe/maps
 */
public record MapDefinition(
        Identifier id,
        int format,
        String name,
        String author,
        int color,
        byte[] icon,
        boolean isStatic,
        MapVariables variables,
        NbtCompound structure,
        List<ItemStack> items,
        boolean legacyKitty
) {
    public static final int CURRENT_FORMAT = 1;

    public MapDefinition {
        items = List.copyOf(items);
    }

    public boolean hasStructure() {
        return !isStatic && structure != null;
    }
}
