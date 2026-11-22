package online.inklingyoshi.wathe_utils.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.Text;
import online.inklingyoshi.wathe_utils.config.WatheUtilsServerConfig;
import online.inklingyoshi.wathe_utils.map.MapPool;
import online.inklingyoshi.wathe_utils.map.MapServices;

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
                        .executes(WatheUtilsCommand::reload)));

        StageCommands.register(dispatcher);
        EditorCommands.register(dispatcher);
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
