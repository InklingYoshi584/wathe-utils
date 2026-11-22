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

/**
 * Server-validated view of a save block's 27-slot item table. The slots are read-only;
 * the only write path is the explicit "copy held item" button, which duplicates the
 * player's held stack without consuming it. No player inventory slots are attached, so
 * items can never be moved out of the table into the player's inventory.
 */
public final class MapEditorScreenHandler extends ScreenHandler {
    public static final int BUTTON_COPY_HELD = 0;
    public static final int GRID_COLUMNS = 9;
    public static final int GRID_ROWS = 3;
    public static final int SLOT_SIZE = 18;
    public static final int GRID_X = 89;
    public static final int GRID_Y = 172;

    private final BlockPos pos;
    private final Inventory grid;

    public MapEditorScreenHandler(int syncId, PlayerInventory playerInventory, BlockPos pos, Inventory grid) {
        super(EditorContent.MAP_EDITOR_SCREEN_HANDLER, syncId);
        this.pos = pos.toImmutable();
        this.grid = grid;
        checkSize(grid, MapEditorBlockEntity.ITEM_SLOTS);
        for (int row = 0; row < GRID_ROWS; row++) {
            for (int column = 0; column < GRID_COLUMNS; column++) {
                int index = column + row * GRID_COLUMNS;
                addSlot(new ReadOnlySlot(grid, index,
                        GRID_X + column * SLOT_SIZE, GRID_Y + row * SLOT_SIZE));
            }
        }
    }

    /**
     * Factory used by {@link net.minecraft.screen.ScreenHandlerType} / Fabric's extended
     * screen handler. On the server it resolves the block entity; on the client
     * it uses a placeholder inventory that receives the server's slot synchronization.
     */
    public static MapEditorScreenHandler create(int syncId, PlayerInventory playerInventory, BlockPos pos) {
        if (playerInventory.player.getWorld() instanceof ServerWorld world
                && world.getBlockEntity(pos) instanceof MapEditorBlockEntity editor) {
            return new MapEditorScreenHandler(syncId, playerInventory, pos, editor);
        }
        return new MapEditorScreenHandler(syncId, playerInventory, pos,
                new SimpleInventory(MapEditorBlockEntity.ITEM_SLOTS));
    }

    public BlockPos pos() {
        return pos;
    }

    public Inventory grid() {
        return grid;
    }

    @Override
    public ItemStack quickMove(PlayerEntity player, int slot) {
        // The grid is deliberately read-only and there are no player inventory slots.
        return ItemStack.EMPTY;
    }

    @Override
    public void onSlotClick(int slotIndex, int button, SlotActionType actionType, PlayerEntity player) {
        // No direct item movement at all, including creative clone and drop actions.
        // The only write path is the "copy held item" button handled below.
    }

    @Override
    public boolean canUse(PlayerEntity player) {
        return grid instanceof MapEditorBlockEntity editor
                ? Inventory.canPlayerUse(editor, player)
                : true;
    }

    @Override
    public boolean onButtonClick(PlayerEntity player, int id) {
        if (id != BUTTON_COPY_HELD) return false;
        if (!(player instanceof ServerPlayerEntity serverPlayer)
                || !serverPlayer.hasPermissionLevel(2)
                || !serverPlayer.isCreative()
                || !canUse(player)) {
            return false;
        }
        if (!(grid instanceof MapEditorBlockEntity editor)) return false;

        ItemStack held = player.getMainHandStack();
        if (held.isEmpty()) {
            player.sendMessage(Text.literal("Hold an item to copy into the map table.")
                    .formatted(Formatting.YELLOW), true);
            return false;
        }

        int emptySlot = -1;
        for (int i = 0; i < grid.size(); i++) {
            if (grid.getStack(i).isEmpty()) {
                emptySlot = i;
                break;
            }
        }
        if (emptySlot < 0) {
            player.sendMessage(Text.literal("The map item table is full.")
                    .formatted(Formatting.RED), true);
            return false;
        }

        editor.setItem(emptySlot, held.copy());
        sendContentUpdates();
        player.sendMessage(Text.literal("Copied " + held.getName().getString()
                        + " into table slot " + (emptySlot + 1) + ".")
                .formatted(Formatting.GREEN), true);
        return true;
    }

    /** Slots that neither accept nor give items; the button is the only write path. */
    private static final class ReadOnlySlot extends Slot {
        private ReadOnlySlot(Inventory inventory, int index, int x, int y) {
            super(inventory, index, x, y);
        }

        @Override
        public boolean canInsert(ItemStack stack) {
            return false;
        }

        @Override
        public boolean canTakeItems(PlayerEntity playerEntity) {
            return false;
        }
    }
}
