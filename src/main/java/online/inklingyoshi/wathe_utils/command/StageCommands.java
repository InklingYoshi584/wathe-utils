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
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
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
        BlockPos origin = manager.stageOrigin();
        source.sendFeedback(() -> Text.literal(
                "Pasted " + map.name() + " (" + id + ") at " + format(origin) + "."), true);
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
