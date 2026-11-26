package online.inklingyoshi.wathe_utils.editor;

import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

import java.util.Optional;
import java.util.function.Consumer;

/**
 * The editor wand's link to one map editor block. The link lives in the wand's custom item
 * data, so it survives a relog; the block itself owns the selection and anchors the wand
 * then edits. A link whose block was removed stays on the wand as a dangling reference
 * until the wand is rebound.
 */
public final class WandBinding {

    /** Custom data key holding the binding compound. */
    public static final String KEY = "wathe_utils:binding";
    private static final String DIM = "dim";
    private static final String POS = "pos";

    /** The bound block: its dimension and its position. */
    public record Bound(Identifier dim, BlockPos pos) {
    }

    private WandBinding() {
    }

    /** The wand's binding, or empty when it is unbound or its data is malformed. */
    public static Optional<Bound> get(ItemStack stack) {
        NbtCompound data = customData(stack);
        if (data == null || !data.contains(KEY, NbtElement.COMPOUND_TYPE)) return Optional.empty();
        NbtCompound binding = data.getCompound(KEY);
        Identifier dim = Identifier.tryParse(binding.getString(DIM));
        if (dim == null || !binding.contains(POS, NbtElement.INT_ARRAY_TYPE)) return Optional.empty();
        int[] pos = binding.getIntArray(POS);
        if (pos.length != 3) return Optional.empty();
        return Optional.of(new Bound(dim, new BlockPos(pos[0], pos[1], pos[2])));
    }

    /** Binds the wand to {@code pos} in {@code dim}, replacing any previous binding. */
    public static void bind(ItemStack stack, Identifier dim, BlockPos pos) {
        NbtCompound binding = new NbtCompound();
        binding.putString(DIM, dim.toString());
        binding.putIntArray(POS, new int[]{pos.getX(), pos.getY(), pos.getZ()});
        mutate(stack, data -> data.put(KEY, binding));
    }

    /** Drops the binding; the wand keeps any other custom data. */
    public static void clear(ItemStack stack) {
        mutate(stack, data -> data.remove(KEY));
    }

    private static void mutate(ItemStack stack, Consumer<NbtCompound> change) {
        NbtCompound data = customData(stack);
        NbtCompound updated = data == null ? new NbtCompound() : data.copy();
        change.accept(updated);
        if (updated.isEmpty()) {
            stack.remove(DataComponentTypes.CUSTOM_DATA);
        } else {
            stack.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(updated));
        }
    }

    private static NbtCompound customData(ItemStack stack) {
        NbtComponent component = stack.get(DataComponentTypes.CUSTOM_DATA);
        return component == null ? null : component.copyNbt();
    }
}
