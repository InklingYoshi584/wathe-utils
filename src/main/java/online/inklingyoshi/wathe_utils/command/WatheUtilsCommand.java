package online.inklingyoshi.wathe_utils.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import dev.doctor4t.wathe.cca.GameWorldComponent;
import dev.doctor4t.wathe.cca.MapVariablesWorldComponent;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import online.inklingyoshi.wathe_utils.config.WatheUtilsServerConfig;
import online.inklingyoshi.wathe_utils.game.RoundManager;
import online.inklingyoshi.wathe_utils.map.MapPool;
import online.inklingyoshi.wathe_utils.map.MapServices;
import online.inklingyoshi.wathe_utils.map.ServerMapManager;

import static net.minecraft.server.command.CommandManager.literal;

/**
 * Owns the {@code /wathe_utils} root. Stage and editor commands register the same root
 * literal; Brigadier merges the trees by name.
 *
 * <p>Only management nodes carry the op level; a root-level requirement would also block
 * future player subcommands such as the lobby alias.
 */
public final class WatheUtilsCommand {

    private static final int ADMIN_LEVEL = 2;

    private WatheUtilsCommand() {
    }

    public static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(literal("wathe_utils")
                .then(literal("reload")
                        .requires(source -> source.hasPermissionLevel(ADMIN_LEVEL))
                        .executes(WatheUtilsCommand::reload))
                .then(literal("status")
                        .requires(source -> source.hasPermissionLevel(ADMIN_LEVEL))
                        .executes(WatheUtilsCommand::status))
                .then(literal("unstage")
                        .requires(source -> source.hasPermissionLevel(ADMIN_LEVEL))
                        .executes(context -> {
                            ServerMapManager.get().unstage();
                            context.getSource().sendFeedback(() -> Text.literal(
                                    "Unstaged the map; the lobby's map variables are restored."), true);
                            return 1;
                        })));

        StageCommands.register(dispatcher);
        EditorCommands.register(dispatcher);
    }

    private static int status(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        ServerWorld world = source.getServer().getOverworld();
        GameWorldComponent game = GameWorldComponent.KEY.get(world);
        MapVariablesWorldComponent areas = MapVariablesWorldComponent.KEY.get(world);
        int ready = world.getPlayers(player -> areas.getReadyArea().contains(player.getPos())).size();
        Identifier map = ServerMapManager.get().currentMapId();
        source.sendFeedback(() -> Text.literal(
                "status=" + game.getGameStatus()
                        + " mode=" + game.getGameMode()
                        + " roles=" + game.getRoles().size()
                        + " ready=" + ready
                        + " map=" + (map == null ? "none" : map)), false);
        RoundManager rounds = RoundManager.get();
        Identifier roundMap = rounds.currentMapId();
        String roundMapName = roundMap == null ? "none" : roundMap.toString();
        source.sendFeedback(() -> Text.literal(
                "phase=" + rounds.phase()
                        + " secondsLeft=" + rounds.secondsLeft()
                        + " ready=" + rounds.readyCount()
                        + " queued=" + rounds.queuedCount()
                        + " currentMap=" + roundMapName), false);
        source.sendFeedback(() -> Text.literal(
                "readyArea=" + areas.getReadyArea()
                        + " playArea=" + areas.getPlayArea()
                        + " offset=" + areas.getPlayAreaOffset()
                        + " spawn=" + areas.getSpawnPos().pos
                        + " reset=" + areas.getResetTemplateArea()), false);
        return 1;
    }

    private static int reload(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        try {
            WatheUtilsServerConfig.load();
        } catch (RuntimeException e) {
            source.sendError(Text.translatable(
                    "command.wathe_utils.reload.failed", String.valueOf(e.getMessage())));
            return 0;
        }
        if (!MapServices.isInstalled()) {
            source.sendError(Text.translatable("command.wathe_utils.reload.not_ready"));
            return 0;
        }

        MapPool pool = MapServices.pool();
        pool.reload();
        int total = pool.all().size();
        int enabled = pool.enabled().size();
        source.sendFeedback(() -> Text.translatable(
                "command.wathe_utils.reload.success", total, enabled), true);
        return 1;
    }
}
