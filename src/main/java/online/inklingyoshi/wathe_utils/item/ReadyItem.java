package online.inklingyoshi.wathe_utils.item;

import dev.doctor4t.wathe.cca.MapVariablesWorldComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;
import online.inklingyoshi.wathe_utils.LobbyContent;
import online.inklingyoshi.wathe_utils.game.GamePhase;
import online.inklingyoshi.wathe_utils.game.RoundManager;

import java.util.List;

/**
 * The lobby ready item. Its right-click action follows the phase: during a running round it
 * turns holders who are not taking part (role-less players, the eliminated, spectators) into
 * spectators at the map's spectator point, while a living participant is refused because the
 * server keeps the item out of their inventory; during a vote an already queued holder's use
 * is left to the client, which opens the ballot, while an unqueued holder joins the queue;
 * during pasting, warmup and start-up it only shows a hint. In idle and cooldown it toggles
 * the holder's queue membership. The appearance shown in the hotbar is rewritten by
 * {@code LobbyContent} whenever the phase or queue state changes.
 */
public class ReadyItem extends Item {

    public ReadyItem(Settings settings) {
        super(settings);
    }

    @Override
    public void appendTooltip(ItemStack stack, Item.TooltipContext context, List<Text> tooltip,
            TooltipType type) {
        tooltip.add(Text.translatable("item.wathe_utils.ready_item.right_click")
                .formatted(Formatting.GRAY));
        tooltip.add(Text.translatable("item.wathe_utils.ready_item.left_click")
                .formatted(Formatting.DARK_GRAY));
    }

    /**
     * Always returns success so the hand swings and neither the client nor the server falls
     * through to a block or entity interaction. All state changes happen server-side.
     */
    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (!world.isClient && user instanceof ServerPlayerEntity player) {
            handleUse(player);
        }
        return TypedActionResult.success(stack);
    }

    private static void handleUse(ServerPlayerEntity player) {
        RoundManager rounds = RoundManager.get();
        GamePhase phase = rounds.phase();
        if (phase == GamePhase.RUNNING) {
            // Somebody who asked for the lobby is out of this round; the item must not send
            // them back to the spectator point.
            if (online.inklingyoshi.wathe_utils.map.ServerMapManager.get()
                    .isLobbyResident(player.getUuid())) {
                actionBar(player, "You left this round.", true);
                return;
            }
            // A living participant carries no ready item; this guard keeps a stale stack
            // (for example one handed over by another mod) from turning them into a
            // spectator mid-round.
            if (LobbyContent.isLivingParticipant(player)) {
                actionBar(player, "You are playing this round.", true);
                return;
            }
            // At the very start of a round the item is still in hand while Wathe has not
            // assigned roles yet; a scheduled participant must not opt out with it.
            if (rounds.isScheduledParticipant(player.getUuid())
                    && !dev.doctor4t.wathe.game.GameFunctions.isPlayerEliminated(player)) {
                actionBar(player, "You are playing this round.", true);
                return;
            }
            spectate(player);
            return;
        }
        if (phase == GamePhase.VOTING) {
            // A queued voter's use opens the vote screen on the client; the server must not
            // mistake it for a request to leave the queue.
            if (rounds.isQueued(player.getUuid())) return;
            if (rounds.join(player.getUuid())) {
                actionBar(player, "Joined the queue.", false);
            } else {
                actionBar(player, "The queue is closed right now.", true);
            }
            return;
        }
        if (phase == GamePhase.PASTING || phase == GamePhase.WARMUP
                || phase == GamePhase.STARTING) {
            actionBar(player, "The round is starting.", true);
            return;
        }
        if (rounds.isQueued(player.getUuid())) {
            // leave() refuses outside IDLE and COOLDOWN, so only announce a real departure.
            if (rounds.leave(player.getUuid())) {
                actionBar(player, "Left the queue for this round.", false);
            }
            return;
        }
        // join() refuses while the queue is closed, so its result encodes whether the use
        // actually queued the player.
        if (rounds.join(player.getUuid())) {
            actionBar(player, "Joined the queue.", false);
        } else {
            actionBar(player, "The queue is closed right now.", true);
        }
    }

    private static void spectate(ServerPlayerEntity player) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            actionBar(player, "The spectator spawn is not set.", true);
            return;
        }
        ServerWorld overworld = server.getOverworld();
        MapVariablesWorldComponent.PosWithOrientation spawn;
        try {
            MapVariablesWorldComponent variables = MapVariablesWorldComponent.KEY.get(overworld);
            spawn = variables == null ? null : variables.getSpectatorSpawnPos();
        } catch (RuntimeException e) {
            // The Wathe component may not be attached yet while the server is still loading.
            spawn = null;
        }
        if (spawn == null) {
            actionBar(player, "The spectator spawn is not set.", true);
            return;
        }
        // Going back to the map ends the lobby release, so the round loop counts them again.
        online.inklingyoshi.wathe_utils.map.ServerMapManager.get()
                .clearLobbyResident(player.getUuid());
        player.changeGameMode(GameMode.SPECTATOR);
        player.teleport(overworld, spawn.pos.x, spawn.pos.y, spawn.pos.z, spawn.yaw, spawn.pitch);
    }

    private static void actionBar(ServerPlayerEntity player, String message, boolean error) {
        Text text = error
                ? Text.literal(message).formatted(Formatting.RED)
                : Text.literal(message);
        player.sendMessage(text, true);
    }
}
