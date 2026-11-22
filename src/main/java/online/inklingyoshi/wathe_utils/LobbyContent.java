package online.inklingyoshi.wathe_utils;

import dev.doctor4t.wathe.api.event.GameEvents;
import dev.doctor4t.wathe.cca.GameWorldComponent;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;
import online.inklingyoshi.wathe_utils.game.GamePhase;
import online.inklingyoshi.wathe_utils.game.RoundManager;
import online.inklingyoshi.wathe_utils.item.ReadyItem;

/**
 * Registers the lobby ready item and keeps exactly one copy in the player's last hotbar
 * slot. The slot is rewritten on join, after a game, and on every server tick so moving,
 * dropping or losing the item cannot take it away for more than a tick.
 *
 * <p>The displayed name is the only client-visible state: it is rewritten only when the
 * phase or queue state gives it a different label, and the inventory is synced only when
 * something actually changed.
 */
public final class LobbyContent {
    public static final Identifier READY_ITEM_ID = Identifier.of(WatheUtils.MOD_ID, "ready_item");
    public static final ReadyItem READY_ITEM = new ReadyItem(new Item.Settings().maxCount(1));

    private static final int READY_SLOT = 8;
    private static final int MAIN_INVENTORY_SIZE = 36;
    private static final int OFF_HAND_SLOT = 40;

    private static boolean registered;

    private LobbyContent() {
    }

    public static void register() {
        if (registered) return;
        registered = true;

        Registry.register(Registries.ITEM, READY_ITEM_ID, READY_ITEM);

        ServerPlayConnectionEvents.JOIN.register(
                (handler, sender, server) -> enforce(handler.player));
        ServerTickEvents.END_SERVER_TICK.register(LobbyContent::onServerTick);
        GameEvents.ON_FINISH_FINALIZE.register(LobbyContent::onFinishFinalize);
    }

    private static void onServerTick(MinecraftServer server) {
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            enforce(player);
        }
    }

    private static void onFinishFinalize(World world, GameWorldComponent gameWorldComponent) {
        MinecraftServer server = world.getServer();
        if (server == null) return;
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            enforce(player);
        }
    }

    /**
     * Gives the player one ready item in the last hotbar slot, removes extra copies from
     * the rest of the inventory, and refreshes the label. Does nothing observable when the
     * slot already holds exactly one correctly named ready item and there are no copies.
     */
    public static void enforce(ServerPlayerEntity player) {
        PlayerInventory inventory = player.getInventory();
        ItemStack hotbar = inventory.getStack(READY_SLOT);
        String label = labelFor(player);
        boolean changed = false;

        for (int slot = 0; slot < MAIN_INVENTORY_SIZE; slot++) {
            if (slot == READY_SLOT) continue;
            if (inventory.getStack(slot).isOf(READY_ITEM)) {
                inventory.setStack(slot, ItemStack.EMPTY);
                changed = true;
            }
        }
        if (inventory.getStack(OFF_HAND_SLOT).isOf(READY_ITEM)) {
            inventory.setStack(OFF_HAND_SLOT, ItemStack.EMPTY);
            changed = true;
        }

        if (!hotbar.isOf(READY_ITEM) || hotbar.getCount() != 1 || !hasLabel(hotbar, label)) {
            // Never delete a player's own stack just because the locked slot was occupied.
            if (!hotbar.isEmpty() && !hotbar.isOf(READY_ITEM)) {
                stash(player, inventory, hotbar);
            }
            ItemStack ready = new ItemStack(READY_ITEM);
            ready.set(DataComponentTypes.CUSTOM_NAME, Text.literal(label));
            inventory.setStack(READY_SLOT, ready);
            changed = true;
        }

        if (changed) {
            player.playerScreenHandler.syncState();
        }
    }

    private static boolean hasLabel(ItemStack stack, String label) {
        Text name = stack.get(DataComponentTypes.CUSTOM_NAME);
        return name != null && label.equals(name.getString());
    }

    private static void stash(ServerPlayerEntity player, PlayerInventory inventory, ItemStack stack) {
        ItemStack copy = stack.copy();
        for (int slot = 0; slot < MAIN_INVENTORY_SIZE; slot++) {
            if (slot == READY_SLOT) continue;
            if (inventory.getStack(slot).isEmpty()) {
                inventory.setStack(slot, copy);
                return;
            }
        }
        player.dropItem(copy, false);
    }

    private static String labelFor(ServerPlayerEntity player) {
        RoundManager rounds = RoundManager.get();
        GamePhase phase = rounds.phase();
        if (phase == GamePhase.RUNNING) return "Spectate the round";
        if (phase == GamePhase.PASTING || phase == GamePhase.WARMUP) return "Round starting";
        if (rounds.isQueued(player.getUuid())) return "Leave the queue";
        if (phase == GamePhase.VOTING) return "Voting open";
        return "Queue for the next round";
    }
}
