package online.inklingyoshi.wathe_utils;

import dev.doctor4t.wathe.api.Role;
import dev.doctor4t.wathe.api.event.GameEvents;
import dev.doctor4t.wathe.cca.GameWorldComponent;
import dev.doctor4t.wathe.game.GameFunctions;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.CustomModelDataComponent;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.world.World;
import online.inklingyoshi.wathe_utils.game.GamePhase;
import online.inklingyoshi.wathe_utils.game.RoundManager;
import online.inklingyoshi.wathe_utils.item.ReadyItem;

/**
 * Registers the lobby ready item and keeps exactly one copy in the player's last hotbar
 * slot. The slot is rewritten on join, after a game, and on every server tick so moving,
 * dropping or losing the item cannot take it away for more than a tick. A living
 * participant of a running round is the exception: they carry no ready item at all, so
 * the only running action of the item (become a spectator) is unavailable to them.
 *
 * <p>The displayed name, its color and the custom model data are the only client-visible
 * state: they are rewritten only when the phase or queue state gives a different ready
 * state, and the inventory is synced only when something actually changed.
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
     * True while the player is taking part in a running round: the phase is {@code RUNNING}
     * and the player holds a Wathe role without being eliminated or in spectator mode.
     * The client HUD applies the same rule to decide whether it may draw the alive line.
     */
    public static boolean isLivingParticipant(ServerPlayerEntity player) {
        if (RoundManager.get().phase() != GamePhase.RUNNING) return false;
        // A player who asked for the lobby is out of this round even if they still hold a
        // role and were switched back to adventure: the round loop, the item rules and the
        // client effect all read this.
        if (online.inklingyoshi.wathe_utils.map.ServerMapManager.get()
                .isLobbyResident(player.getUuid())) {
            return false;
        }
        GameWorldComponent game = GameWorldComponent.KEY.get(player.getWorld());
        Role role = game == null ? null : game.getRole(player);
        return role != null && !GameFunctions.isPlayerEliminated(player) && !player.isSpectator();
    }

    /**
     * Gives the player one ready item in the last hotbar slot, removes extra copies from
     * the rest of the inventory, and refreshes the display state. Does nothing observable
     * when the slot already holds exactly one ready item in the right state and there are
     * no copies. A living participant of a running round instead has every copy removed
     * and the slot left empty; they receive the item again from the post-round refill.
     */
    public static void enforce(ServerPlayerEntity player) {
        PlayerInventory inventory = player.getInventory();

        if (isLivingParticipant(player) || RoundManager.get().isInActiveRound(player.getUuid())) {
            // Taking part in the round means the ready item must not exist in the
            // inventory: its only running action (become a spectator) must not be offered,
            // and the hotbar slot belongs to the game. Drop nothing into a free slot, so
            // the item simply disappears and is recreated by the refill after the round.
            boolean removed = false;
            for (int slot = 0; slot < MAIN_INVENTORY_SIZE; slot++) {
                if (inventory.getStack(slot).isOf(READY_ITEM)) {
                    inventory.setStack(slot, ItemStack.EMPTY);
                    removed = true;
                }
            }
            if (inventory.getStack(OFF_HAND_SLOT).isOf(READY_ITEM)) {
                inventory.setStack(OFF_HAND_SLOT, ItemStack.EMPTY);
                removed = true;
            }
            if (removed) {
                player.playerScreenHandler.syncState();
            }
            return;
        }

        ItemStack hotbar = inventory.getStack(READY_SLOT);
        ReadyState state = stateFor(player);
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

        if (!hotbar.isOf(READY_ITEM) || hotbar.getCount() != 1 || !hasState(hotbar, state)) {
            // Never delete a player's own stack just because the locked slot was occupied.
            if (!hotbar.isEmpty() && !hotbar.isOf(READY_ITEM)) {
                stash(player, inventory, hotbar);
            }
            ItemStack ready = new ItemStack(READY_ITEM);
            ready.set(DataComponentTypes.CUSTOM_NAME, state.displayName());
            ready.set(DataComponentTypes.CUSTOM_MODEL_DATA,
                    new CustomModelDataComponent(state.modelData));
            inventory.setStack(READY_SLOT, ready);
            changed = true;
        }

        if (changed) {
            player.playerScreenHandler.syncState();
        }
    }

    private static boolean hasState(ItemStack stack, ReadyState state) {
        Text name = stack.get(DataComponentTypes.CUSTOM_NAME);
        if (name == null || !state.label.equals(name.getString())) return false;
        CustomModelDataComponent modelData = stack.get(DataComponentTypes.CUSTOM_MODEL_DATA);
        return modelData != null && modelData.value() == state.modelData;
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

    private static ReadyState stateFor(ServerPlayerEntity player) {
        RoundManager rounds = RoundManager.get();
        GamePhase phase = rounds.phase();
        boolean queued = rounds.isQueued(player.getUuid());
        // Only spectators reach this state: enforce() returns before it for a living
        // participant, so RUNNING + living never produces a ready item.
        if (phase == GamePhase.RUNNING) return ReadyState.SPECTATE;
        if (phase == GamePhase.PASTING || phase == GamePhase.WARMUP
                || phase == GamePhase.STARTING) {
            return queued ? ReadyState.CANNOT_UNREADY : ReadyState.ROUND_STARTING;
        }
        if (phase == GamePhase.VOTING) {
            return queued ? ReadyState.VOTE : ReadyState.READY;
        }
        // The mode outlives a single queue, so its states carry the mode in the label. The
        // label keeps naming what a click does: queued with the mode on still offers unready.
        if (rounds.isReadyMode(player.getUuid())) {
            return queued ? ReadyState.UNREADY_EVERY_ROUND : ReadyState.READY_EVERY_ROUND;
        }
        return queued ? ReadyState.UNREADY : ReadyState.READY;
    }

    /** Client-visible ready-item appearance; the model data picks the matching item model. */
    private enum ReadyState {
        READY("Ready", Formatting.GREEN, 1),
        UNREADY("Unready", Formatting.RED, 2),
        VOTE("Vote", Formatting.WHITE, 3),
        ROUND_STARTING("Round starting", Formatting.GRAY, 4),
        CANNOT_UNREADY("You can't unready now", Formatting.GRAY, 5),
        SPECTATE("Spectate", Formatting.AQUA, 6),
        READY_EVERY_ROUND("Ready (Auto Ready On)", Formatting.GOLD, 1),
        UNREADY_EVERY_ROUND("Unready (Auto Ready On)", Formatting.GOLD, 2);

        final String label;
        final Formatting color;
        final int modelData;

        ReadyState(String label, Formatting color, int modelData) {
            this.label = label;
            this.color = color;
            this.modelData = modelData;
        }

        Text displayName() {
            return Text.literal(label).formatted(color);
        }
    }
}
