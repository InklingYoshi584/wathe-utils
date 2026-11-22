package online.inklingyoshi.wathe_utils.screen;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.inventory.Inventory;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.EditorContent;
import online.inklingyoshi.wathe_utils.block.entity.MapEditorBlockEntity;

import java.util.Objects;

/**
 * Server-validated container for a save block. The first twenty slots are the map's four
 * role item lists (all 0-4, civ 5-9, vigi 10-14, killer 15-19), backed by the block
 * entity through {@link RoleInventory}. The remaining thirty-six slots are the player's
 * main inventory and hotbar, so vanilla drag/drop, stacking and shift-click work as in any
 * container. Opening and every slot click require op level 2, creative mode, the editor's
 * dimension, and a nearby block.
 */
public final class MapEditorScreenHandler extends ScreenHandler {
    public static final int BUTTON_COPY_HELD = 0;

    public static final int SLOTS_PER_ROLE = MapEditorBlockEntity.SLOTS_PER_ROLE;
    public static final int ROLE_SLOT_COUNT = MapEditorBlockEntity.ROLE_SLOT_COUNT;
    public static final int ROLE_COUNT = 4;
    public static final int PLAYER_SLOT_COUNT = 36;

    public static final int SLOT_SIZE = 18;
    public static final int ROLE_COLUMN_PITCH = 24;
    public static final int ROLE_SLOT_X = 125;
    public static final int ROLE_SLOT_Y = 46;
    public static final int INVENTORY_X = 89;
    public static final int INVENTORY_Y = 142;
    public static final int HOTBAR_Y = 198;

    private static final int ADMIN_LEVEL = 2;

    private final BlockPos pos;
    private final MapEditorBlockEntity editor;
    private final Inventory roleInventory;

    public MapEditorScreenHandler(int syncId, PlayerInventory playerInventory, BlockPos pos,
                                  MapEditorBlockEntity editor) {
        super(EditorContent.MAP_EDITOR_SCREEN_HANDLER, syncId);
        this.pos = pos.toImmutable();
        this.editor = editor;
        this.roleInventory = editor == null
                ? new SimpleInventory(ROLE_SLOT_COUNT)
                : new RoleInventory(editor);
        checkSize(roleInventory, ROLE_SLOT_COUNT);
        addRoleSlots();
        addPlayerSlots(playerInventory);
    }

    /**
     * Factory used by {@link net.minecraft.screen.ScreenHandlerType} / Fabric's extended
     * screen handler. The server resolves the block entity; the client gets a placeholder
     * inventory that receives the server's slot synchronization.
     */
    public static MapEditorScreenHandler create(int syncId, PlayerInventory playerInventory,
                                                BlockPos pos) {
        MapEditorBlockEntity editor = null;
        if (playerInventory.player.getWorld() instanceof ServerWorld world
                && world.getBlockEntity(pos) instanceof MapEditorBlockEntity found) {
            editor = found;
        }
        return new MapEditorScreenHandler(syncId, playerInventory, pos, editor);
    }

    private void addRoleSlots() {
        for (int role = 0; role < ROLE_COUNT; role++) {
            for (int row = 0; row < SLOTS_PER_ROLE; row++) {
                int index = role * SLOTS_PER_ROLE + row;
                addSlot(new EditorSlot(roleInventory, index,
                        ROLE_SLOT_X + role * ROLE_COLUMN_PITCH,
                        ROLE_SLOT_Y + row * SLOT_SIZE));
            }
        }
    }

    private void addPlayerSlots(PlayerInventory playerInventory) {
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(new EditorSlot(playerInventory, column + row * 9 + 9,
                        INVENTORY_X + column * SLOT_SIZE, INVENTORY_Y + row * SLOT_SIZE));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new EditorSlot(playerInventory, column,
                    INVENTORY_X + column * SLOT_SIZE, HOTBAR_Y));
        }
    }

    public BlockPos pos() {
        return pos;
    }

    /** The role item lists; on the client this is the synchronized placeholder. */
    public Inventory roleInventory() {
        return roleInventory;
    }

    /**
     * Hides or restores the item slots on the client without touching the server handler.
     * HandledScreen skips disabled slots when drawing and hovering, which keeps the
     * role and inventory grids out of the other tabs.
     */
    public void setItemSlotsEnabled(boolean enabled) {
        for (Slot slot : slots) {
            if (slot instanceof EditorSlot editorSlot) {
                editorSlot.setEnabled(enabled);
            }
        }
    }

    @Override
    public boolean canUse(PlayerEntity player) {
        if (!(player instanceof ServerPlayerEntity serverPlayer)) {
            // The client only renders the synchronized view; the server is authoritative.
            return true;
        }
        return editor != null
                && serverPlayer.hasPermissionLevel(ADMIN_LEVEL)
                && serverPlayer.isCreative()
                && editor.getWorld() == serverPlayer.getServerWorld()
                && Inventory.canPlayerUse(editor, serverPlayer);
    }

    @Override
    public void onSlotClick(int slotIndex, int button, SlotActionType actionType, PlayerEntity player) {
        if (!canUse(player)) return;
        super.onSlotClick(slotIndex, button, actionType, player);
    }

    @Override
    public ItemStack quickMove(PlayerEntity player, int slot) {
        if (!canUse(player)) return ItemStack.EMPTY;
        if (slot < 0 || slot >= slots.size()) return ItemStack.EMPTY;
        Slot clicked = slots.get(slot);
        if (!clicked.hasStack()) return ItemStack.EMPTY;

        ItemStack stack = clicked.getStack();
        ItemStack original = stack.copy();
        if (slot < ROLE_SLOT_COUNT) {
            if (!insertItem(stack, ROLE_SLOT_COUNT, slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else if (!insertItem(stack, 0, ROLE_SLOT_COUNT, false)) {
            return ItemStack.EMPTY;
        }

        if (stack.isEmpty()) {
            clicked.setStack(ItemStack.EMPTY);
        } else {
            clicked.markDirty();
        }
        return original;
    }

    @Override
    public boolean onButtonClick(PlayerEntity player, int id) {
        if (id != BUTTON_COPY_HELD) return false;
        if (!(player instanceof ServerPlayerEntity serverPlayer) || !canUse(serverPlayer)) {
            return false;
        }

        ItemStack held = serverPlayer.getMainHandStack();
        if (held.isEmpty()) {
            serverPlayer.sendMessage(Text.literal("Hold an item to copy into the map item lists.")
                    .formatted(Formatting.YELLOW), true);
            return false;
        }

        int emptySlot = -1;
        for (int i = 0; i < ROLE_SLOT_COUNT; i++) {
            if (roleInventory.getStack(i).isEmpty()) {
                emptySlot = i;
                break;
            }
        }
        if (emptySlot < 0) {
            serverPlayer.sendMessage(Text.literal("All twenty role item slots are full.")
                    .formatted(Formatting.RED), true);
            return false;
        }

        roleInventory.setStack(emptySlot, held.copy());
        roleInventory.markDirty();
        sendContentUpdates();
        serverPlayer.sendMessage(Text.literal("Copied " + held.getName().getString()
                        + " into role slot " + (emptySlot + 1) + ".")
                .formatted(Formatting.GREEN), true);
        return true;
    }

    /** A slot HandledScreen can skip while the editor shows a non-Items tab. */
    private static final class EditorSlot extends Slot {
        private boolean enabled = true;

        private EditorSlot(Inventory inventory, int index, int x, int y) {
            super(inventory, index, x, y);
        }

        @Override
        public boolean isEnabled() {
            return enabled;
        }

        private void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }
    }

    /**
     * Forwards every slot operation to the block entity and copies stacks on write, so
     * edits land in the block entity immediately instead of living in a detached copy.
     */
    private static final class RoleInventory implements Inventory {
        private final MapEditorBlockEntity editor;

        private RoleInventory(MapEditorBlockEntity editor) {
            this.editor = Objects.requireNonNull(editor, "editor");
        }

        @Override
        public int size() {
            return editor.size();
        }

        @Override
        public boolean isEmpty() {
            return editor.isEmpty();
        }

        @Override
        public ItemStack getStack(int slot) {
            return editor.getStack(slot);
        }

        @Override
        public ItemStack removeStack(int slot, int amount) {
            return editor.removeStack(slot, amount);
        }

        @Override
        public ItemStack removeStack(int slot) {
            return editor.removeStack(slot);
        }

        @Override
        public void setStack(int slot, ItemStack stack) {
            editor.setStack(slot, stack == null ? ItemStack.EMPTY : stack.copy());
            editor.markDirty();
        }

        @Override
        public void markDirty() {
            editor.markDirty();
        }

        @Override
        public boolean canPlayerUse(PlayerEntity player) {
            return editor.canPlayerUse(player);
        }

        @Override
        public void clear() {
            editor.clear();
        }
    }
}
