package online.inklingyoshi.wathe_utils.map;

import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.WatheUtils;
import org.ladysnake.cca.api.v3.component.Component;
import org.ladysnake.cca.api.v3.component.ComponentKey;
import org.ladysnake.cca.api.v3.component.ComponentRegistry;

/**
 * World-scoped paste anchor. A structure's minimum X and Y land at {@code x} and {@code y},
 * and its wheel Z centre lands at {@code z}; the stage manager converts that into a paste
 * origin. Staying unset lets the stage manager derive the default from the lobby play area,
 * so a world that never used the command behaves exactly as before the anchor existed.
 */
public final class PasteAnchorComponent implements Component {

    public static final ComponentKey<PasteAnchorComponent> KEY =
            ComponentRegistry.getOrCreate(Identifier.of(WatheUtils.MOD_ID, "paste_anchor"), PasteAnchorComponent.class);

    private static final String SET_KEY = "set";
    private static final String X_KEY = "x";
    private static final String Y_KEY = "y";
    private static final String Z_KEY = "z";

    private boolean set;
    private int x;
    private int y;
    private int z;

    public boolean isSet() {
        return set;
    }

    public BlockPos anchor() {
        return new BlockPos(x, y, z);
    }

    public void set(BlockPos anchor) {
        this.set = true;
        this.x = anchor.getX();
        this.y = anchor.getY();
        this.z = anchor.getZ();
    }

    @Override
    public void readFromNbt(NbtCompound tag, RegistryWrapper.WrapperLookup lookup) {
        // A missing flag means the world predates the anchor; keep the component unset
        // instead of treating a stored (0, 0, 0) as a deliberate anchor.
        this.set = tag.getBoolean(SET_KEY);
        this.x = tag.getInt(X_KEY);
        this.y = tag.getInt(Y_KEY);
        this.z = tag.getInt(Z_KEY);
    }

    @Override
    public void writeToNbt(NbtCompound tag, RegistryWrapper.WrapperLookup lookup) {
        if (!set) {
            return;
        }
        tag.putBoolean(SET_KEY, true);
        tag.putInt(X_KEY, x);
        tag.putInt(Y_KEY, y);
        tag.putInt(Z_KEY, z);
    }
}
