package online.inklingyoshi.wathe_utils.item;

import dev.doctor4t.wathe.cca.MapVariablesWorldComponent;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.world.GameMode;
import net.minecraft.world.World;
import online.inklingyoshi.wathe_utils.game.GamePhase;
import online.inklingyoshi.wathe_utils.game.RoundManager;

/**
 * The lobby ready item. Its right-click action follows the phase: during a running round it
 * turns the holder into a spectator at the map's spectator point, otherwise it toggles the
 * holder's queue membership. The name shown in the hotbar is rewritten by
 * {@code LobbyContent} whenever the phase or queue state changes.
 */
public class ReadyItem extends Item {

    public ReadyItem(Settings settings) {
        super(settings);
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
        if (rounds.phase() == GamePhase.RUNNING) {
            spectate(player);
            return;
        }
        if (rounds.isQueued(player.getUuid())) {
            rounds.leave(player.getUuid());
            actionBar(player, "Left the queue.", false);
            return;
        }
        // join() refuses PASTING and WARMUP itself, so the result already encodes whether the
        // queue is open at this phase.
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
