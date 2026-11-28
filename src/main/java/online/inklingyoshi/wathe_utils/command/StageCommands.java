package online.inklingyoshi.wathe_utils.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import dev.doctor4t.wathe.cca.GameWorldComponent;
import net.minecraft.command.CommandSource;
import net.minecraft.command.argument.IdentifierArgumentType;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import online.inklingyoshi.wathe_utils.map.MapDefinition;
import online.inklingyoshi.wathe_utils.map.MapServices;
import online.inklingyoshi.wathe_utils.map.ServerMapManager;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

/**
 * {@code /wathe_utils stage} configures the stage origin and {@code /wathe_utils paste}
 * re-stages a map by hand, outside a round. Both live under the root literal owned by
 * {@code WatheUtilsCommand}; Brigadier merges the two trees by name.
 */
public final class StageCommands {
    private static final int ADMIN_LEVEL = 2;

    private StageCommands() {
    }

    public static void register(CommandDispatcher<ServerCommandSource> root) {
        // Touching the manager here loads its class while the server is still starting, so
        // its lifecycle listener can capture the server before any command needs a paste.
        ServerMapManager.get();

        root.register(literal("wathe_utils")
                .then(literal("stage")
                        .requires(source -> source.hasPermissionLevel(ADMIN_LEVEL))
                        .executes(StageCommands::setStage))
                .then(literal("lobby-area")
                        .requires(source -> source.hasPermissionLevel(ADMIN_LEVEL))
                        .then(argument("from", net.minecraft.command.argument.BlockPosArgumentType.blockPos())
                                .then(argument("to", net.minecraft.command.argument.BlockPosArgumentType.blockPos())
                                        .executes(StageCommands::setLobbyArea))))
                .then(literal("lobby-spawn")
                        .requires(source -> source.hasPermissionLevel(ADMIN_LEVEL))
                        .executes(StageCommands::setLobbySpawn))
                .then(literal("lobby-stock")
                        .requires(source -> source.hasPermissionLevel(ADMIN_LEVEL))
                        .executes(StageCommands::restoreStockLobby))
                .then(literal("restore-yard")
                        .requires(source -> source.hasPermissionLevel(ADMIN_LEVEL))
                        .executes(StageCommands::restoreYard))
                .then(literal("paste")
                        .requires(source -> source.hasPermissionLevel(ADMIN_LEVEL))
                        .then(argument("id", IdentifierArgumentType.identifier())
                                .suggests(StageCommands::suggestMaps)
                                .executes(StageCommands::paste))));
    }

    /**
     * Records the caller's own block position as the stage origin. The stage is a single
     * overworld location, so a source in another dimension or a console cannot place it.
     */
    private static int setStage(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Only a player standing in the overworld can set the stage origin."));
            return 0;
        }
        if (source.getWorld() != source.getServer().getOverworld()) {
            source.sendError(Text.literal("The stage origin must be set in the overworld."));
            return 0;
        }
        BlockPos pos = player.getBlockPos();
        ServerMapManager.get().setStageOrigin(pos);
        source.sendFeedback(
                () -> Text.literal("Stage origin set to " + format(pos)), true);
        return 1;
    }

    /**
     * Stores the lobby's play area from two block corners and persists it as the lobby
     * snapshot, so the arena a round stages can never become the saved lobby geometry.
     * Needed once after a world lost its original values to an autosave.
     */
    private static int setLobbyArea(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        BlockPos from = net.minecraft.command.argument.BlockPosArgumentType.getBlockPos(context, "from");
        BlockPos to = net.minecraft.command.argument.BlockPosArgumentType.getBlockPos(context, "to");
        // Block corners to an exclusive box: the block at "to" is included.
        Box area = new Box(
                Math.min(from.getX(), to.getX()), Math.min(from.getY(), to.getY()),
                Math.min(from.getZ(), to.getZ()),
                Math.max(from.getX(), to.getX()) + 1.0, Math.max(from.getY(), to.getY()) + 1.0,
                Math.max(from.getZ(), to.getZ()) + 1.0);
        if (!ServerMapManager.get().setLobbyPlayArea(area)) {
            source.sendError(Text.literal("The server is not ready for a lobby snapshot."));
            return 0;
        }
        source.sendFeedback(() -> Text.literal("Lobby play area set to "
                + format(from) + " .. " + format(to) + " and saved.").formatted(Formatting.GREEN), true);
        return 1;
    }

    /** Stores the caller's position as the lobby spawn and persists it with the snapshot. */
    private static int setLobbySpawn(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Only a player can set the lobby spawn."));
            return 0;
        }
        if (!ServerMapManager.get().setLobbySpawn(player.getPos(), player.getYaw(), player.getPitch())) {
            source.sendError(Text.literal("The server is not ready for a lobby snapshot."));
            return 0;
        }
        source.sendFeedback(() -> Text.literal("Lobby spawn set to " + format(player.getBlockPos())
                + " and saved.").formatted(Formatting.GREEN), true);
        return 1;
    }

    /** Restores the stock Harpy Express lobby geometry (play area, offset, spawn, spectator). */
    private static int restoreStockLobby(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        if (!ServerMapManager.get().restoreStockHarpyLobby()) {
            source.sendError(Text.literal("The server is not ready for a lobby snapshot."));
            return 0;
        }
        source.sendFeedback(() -> Text.literal(
                        "Lobby geometry restored to the stock Harpy Express values "
                                + "(play area -140,118,-550.5..230,200,-520.5, offset 963,121,-175) and saved.")
                .formatted(Formatting.GREEN), true);
        return 1;
    }

    /** Pastes the yard snapshot captured before the first map was pasted into it. */
    private static int restoreYard(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        if (!ServerMapManager.get().restoreYard()) {
            source.sendError(Text.literal(
                    "No yard snapshot to restore (it is captured on the first paste into the yard)."));
            return 0;
        }
        source.sendFeedback(() -> Text.literal(
                "Yard restored from the snapshot taken before the first paste.").formatted(Formatting.GREEN), true);
        return 1;
    }

    private static int paste(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        ServerWorld world = source.getServer().getOverworld();
        GameWorldComponent game = GameWorldComponent.KEY.get(world);
        if (game.getGameStatus() != GameWorldComponent.GameStatus.INACTIVE) {
            source.sendError(Text.literal("Cannot paste a map while Wathe is " + game.getGameStatus() + "."));
            return 0;
        }
        if (!MapServices.isInstalled()) {
            source.sendError(Text.literal("The map pool is not loaded yet."));
            return 0;
        }

        Identifier id = IdentifierArgumentType.getIdentifier(context, "id");
        // The pool is the file index, not the enabled set: pasting a disabled map is
        // deliberately allowed, so there is no isMapEnabled check here.
        Optional<MapDefinition> found = MapServices.pool().get(id);
        if (found.isEmpty()) {
            source.sendError(Text.literal("Unknown map " + id + "."));
            return 0;
        }
        MapDefinition map = found.get();
        ServerMapManager manager = ServerMapManager.get();

        if (map.isStatic()) {
            manager.applyVariables(map);
            source.sendFeedback(() -> Text.literal(
                    "Map " + map.name() + " (" + id + ") is static; its variables were applied."), true);
            return 1;
        }
        if (!manager.paste(map)) {
            String reason = manager.lastFailure();
            source.sendError(Text.literal("Paste failed" + (reason == null ? "." : ": " + reason)));
            return 0;
        }
        manager.applyVariables(map);
        BlockPos origin = manager.pasteOrigin(map.variables());
        source.sendFeedback(() -> Text.literal(
                "Pasted " + map.name() + " (" + id + ") at "
                        + (origin == null ? "?" : format(origin)) + "."), true);
        return 1;
    }

    private static CompletableFuture<Suggestions> suggestMaps(
            CommandContext<ServerCommandSource> context, SuggestionsBuilder builder) {
        if (!MapServices.isInstalled()) return builder.buildFuture();
        return CommandSource.suggestMatching(
                MapServices.pool().all().stream().map(map -> map.id().toString()), builder);
    }

    private static String format(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }
}
