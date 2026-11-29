package online.inklingyoshi.wathe_utils.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import dev.doctor4t.wathe.api.GameMode;
import dev.doctor4t.wathe.api.WatheGameModes;
import dev.doctor4t.wathe.cca.GameWorldComponent;
import dev.doctor4t.wathe.cca.MapVariablesWorldComponent;
import net.minecraft.command.argument.BlockPosArgumentType;
import net.minecraft.command.CommandSource;
import net.minecraft.item.ItemStack;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.EditorContent;
import online.inklingyoshi.wathe_utils.block.entity.MapEditorBlockEntity;
import online.inklingyoshi.wathe_utils.config.WatheUtilsServerConfig;
import online.inklingyoshi.wathe_utils.editor.EditorSelection;
import online.inklingyoshi.wathe_utils.editor.WandBinding;
import online.inklingyoshi.wathe_utils.game.GamePhase;
import online.inklingyoshi.wathe_utils.game.RoundManager;
import online.inklingyoshi.wathe_utils.item.EditorWandItem;
import online.inklingyoshi.wathe_utils.map.MapDefinition;
import online.inklingyoshi.wathe_utils.map.MapPool;
import online.inklingyoshi.wathe_utils.map.MapServices;
import online.inklingyoshi.wathe_utils.map.ServerMapManager;

import java.util.List;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

/**
 * Owns the {@code /wathe_utils} root. Stage and editor commands register the same root
 * literal; Brigadier merges the trees by name.
 *
 * <p>Only management nodes carry the op level; a root-level requirement would also block
 * the player vote and lobby subcommands. The same vote and lobby handlers are registered
 * as {@code /vote} and {@code /lobby} so a vanilla client has a chat fallback.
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
                .then(literal("paste-anchor")
                        .requires(source -> source.hasPermissionLevel(ADMIN_LEVEL))
                        .executes(context -> pasteAnchor(context, null))
                        .then(argument("pos", BlockPosArgumentType.blockPos())
                                .executes(context -> pasteAnchor(
                                        context, BlockPosArgumentType.getBlockPos(context, "pos")))))
                .then(literal("unstage")
                        .requires(source -> source.hasPermissionLevel(ADMIN_LEVEL))
                        .executes(context -> {
                            ServerMapManager.get().unstage();
                            context.getSource().sendFeedback(() -> Text.literal(
                                    "Unstaged the map; the lobby's map variables are restored."), true);
                            return 1;
                        }))
                .then(literal("forcestart")
                        .requires(source -> source.hasPermissionLevel(ADMIN_LEVEL))
                        .executes(context -> forceStart(context, null))
                        .then(argument("mode", StringArgumentType.word())
                                .suggests((context, builder) -> CommandSource.suggestMatching(
                                        modeSuggestions(), builder))
                                .executes(context -> forceStart(
                                        context, StringArgumentType.getString(context, "mode")))))
                .then(literal("stop")
                        .requires(source -> source.hasPermissionLevel(ADMIN_LEVEL))
                        .executes(WatheUtilsCommand::stop))
                .then(literal("skip")
                        .requires(source -> source.hasPermissionLevel(ADMIN_LEVEL))
                        .executes(WatheUtilsCommand::skip))
                .then(literal("bind")
                        .requires(source -> source.hasPermissionLevel(ADMIN_LEVEL))
                        .executes(context -> bind(context, null))
                        .then(argument("pos", BlockPosArgumentType.blockPos())
                                .executes(context -> bind(context, BlockPosArgumentType.getBlockPos(context, "pos")))))
                .then(literal("unbind")
                        .requires(source -> source.hasPermissionLevel(ADMIN_LEVEL))
                        .executes(WatheUtilsCommand::unbind))
                .then(literal("vote")
                        .then(argument("map", StringArgumentType.word())
                                .suggests((context, builder) -> CommandSource.suggestMatching(
                                        mapSuggestions(), builder))
                                .executes(WatheUtilsCommand::vote)))
                .then(literal("diag")
                        .executes(WatheUtilsCommand::diag))
                .then(literal("lobby")
                        .executes(WatheUtilsCommand::lobby))
                .then(literal("ready")
                        .executes(WatheUtilsCommand::readyOnce)
                        .then(literal("mode")
                                .executes(WatheUtilsCommand::readyMode))));

        // Chat fallbacks from design section 13: players without the client mod use these.
        dispatcher.register(literal("vote")
                .then(argument("map", StringArgumentType.word())
                        .suggests((context, builder) -> CommandSource.suggestMatching(
                                mapSuggestions(), builder))
                        .executes(WatheUtilsCommand::vote)));
        dispatcher.register(literal("lobby")
                .executes(WatheUtilsCommand::lobby));

        StageCommands.register(dispatcher);
        EditorCommands.register(dispatcher);
    }

    /**
     * Starts a round immediately. The manager owns the phase rules; the command only turns
     * its boolean into feedback and makes the below-minimum start visible in chat. An
     * optional mode id overrides the server's weighted pool for this round.
     */
    private static int forceStart(CommandContext<ServerCommandSource> context, String rawMode) {
        ServerCommandSource source = context.getSource();
        GameMode mode = resolveModeId(rawMode);
        if (rawMode != null && mode == null) {
            source.sendError(Text.literal("Unknown mode '" + rawMode
                    + "'. Use a loaded Wathe mode, for example murder."));
            return 0;
        }
        RoundManager rounds = RoundManager.get();
        GamePhase previous = rounds.phase();
        int ready = rounds.readyCount();
        // Mirrors RoundManager's own floor; the warning must match the start decision.
        int minimum = Math.max(2, WatheUtilsServerConfig.get().voteMinPlayers);

        if (!rounds.forcestart(mode)) {
            source.sendError(Text.literal("Could not start a round."));
            return 0;
        }
        if (ready < minimum) {
            source.getServer().getPlayerManager().broadcast(Text.literal(
                    "Started below the configured minimum ("
                            + ready + "/" + minimum + " ready)."), false);
        }
        String message;
        if (previous == GamePhase.VOTING) {
            message = "Vote closed; the round is starting.";
        } else if (mode != null) {
            message = "Round forced to start with mode " + mode.identifier + ".";
        } else {
            message = "Round forced to start.";
        }
        source.sendFeedback(() -> Text.literal(message), true);
        return 1;
    }

    /** Loaded map paths, for the vote hint; empty until the pool is installed. */
    private static List<String> mapSuggestions() {
        if (!MapServices.isInstalled()) return List.of();
        return MapServices.pool().all().stream()
                .map(map -> map.id().getPath())
                .sorted()
                .toList();
    }

    /**
     * Bare mode names for the command hint. {@code word()} cannot carry the namespace, so the
     * suggestions are Wathe's own paths and the resolver adds the namespace back.
     */
    private static List<String> modeSuggestions() {
        return WatheGameModes.GAME_MODES.keySet().stream()
                .map(Identifier::getPath)
                .sorted()
                .toList();
    }

    /**
     * Resolves a forcestart mode argument. A full id works when supplied, and a bare name
     * such as {@code loose_ends} is looked up in Wathe's namespace because Brigadier's
     * word type cannot carry a colon.
     */
    private static GameMode resolveModeId(String raw) {
        if (raw == null) return null;
        Identifier id = Identifier.tryParse(raw);
        GameMode mode = id == null ? null : WatheGameModes.GAME_MODES.get(id);
        if (mode != null || raw.indexOf(':') >= 0) return mode;
        Identifier namespaced = Identifier.tryParse(
                WatheGameModes.MURDER_ID.getNamespace() + ":" + raw);
        return namespaced == null ? null : WatheGameModes.GAME_MODES.get(namespaced);
    }

    private static int stop(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        if (!RoundManager.get().stop()) {
            source.sendError(Text.literal("Nothing is running or waiting to be stopped."));
            return 0;
        }
        source.sendFeedback(() -> Text.literal("Stopped the current round or countdown."), true);
        return 1;
    }

    private static int skip(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        if (!RoundManager.get().skip()) {
            source.sendError(Text.literal(
                    "There is no cooldown, vote or warmup countdown to skip."));
            return 0;
        }
        source.sendFeedback(() -> Text.literal("Skipped the current countdown."), true);
        return 1;
    }

    /**
     * Binds the held editor wand to a map editor block: the looked-at block within the
     * wand's raycast distance, or an explicit position. Rebinding replaces the old link.
     */
    private static int bind(CommandContext<ServerCommandSource> context, BlockPos explicit) {
        ServerCommandSource source = context.getSource();
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Only a player can bind the editor wand."));
            return 0;
        }
        ItemStack wand = heldWand(player);
        if (wand == null) {
            actionBar(player, "Hold the editor wand to bind it.", true);
            return 0;
        }
        BlockPos target = explicit != null
                ? explicit
                : EditorSelection.raycastTarget(player).orElse(null);
        if (target == null) {
            actionBar(player, "Look at a map editor block within "
                    + (int) EditorSelection.MAX_RAYCAST_DISTANCE + " blocks, or give its position.", true);
            return 0;
        }
        ServerWorld world = player.getServerWorld();
        if (!(world.getBlockEntity(target) instanceof MapEditorBlockEntity editor)) {
            actionBar(player, "No map editor block at " + position(target) + ".", true);
            return 0;
        }
        WandBinding.bind(wand, world.getRegistryKey().getValue(), target);
        EditorWandItem.syncFocus(player, editor);
        player.sendMessage(Text.literal("Wand bound to " + EditorWandItem.mapLabel(editor)
                + " at " + position(target)).formatted(Formatting.AQUA), false);
        return 1;
    }

    /**
     * Sets the world's paste anchor and confirms the effective value. Without coordinates
     * the executing player's feet block is used; console callers must give one.
     */
    private static int pasteAnchor(CommandContext<ServerCommandSource> context, BlockPos explicit) {
        ServerCommandSource source = context.getSource();
        BlockPos target = explicit;
        if (target == null) {
            ServerPlayerEntity player = source.getPlayer();
            if (player == null) {
                source.sendError(Text.literal(
                        "Only a player can use their current position; give coordinates instead."));
                return 0;
            }
            target = player.getBlockPos();
        }
        ServerMapManager manager = ServerMapManager.get();
        manager.setPasteAnchor(target);
        BlockPos effective = manager.pasteAnchor();
        BlockPos shown = effective == null ? target : effective;
        source.sendFeedback(() -> Text.literal(
                "Paste anchor set to " + position(shown) + "."), true);
        return 1;
    }

    /** Drops the held editor wand's binding, leaving its selection and anchors untouched. */
    private static int unbind(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Only a player can unbind the editor wand."));
            return 0;
        }
        ItemStack wand = heldWand(player);
        if (wand == null) {
            actionBar(player, "Hold the editor wand to unbind it.", true);
            return 0;
        }
        if (WandBinding.get(wand).isEmpty()) {
            actionBar(player, "The wand is not bound.", true);
            return 0;
        }
        WandBinding.clear(wand);
        EditorWandItem.clearFocus(player);
        actionBar(player, "Wand unbound.", false);
        return 1;
    }

    /** The editor wand in either hand, main hand first, or {@code null} when unheld. */
    private static ItemStack heldWand(ServerPlayerEntity player) {
        ItemStack main = player.getMainHandStack();
        if (main.isOf(EditorContent.EDITOR_WAND)) return main;
        ItemStack off = player.getOffHandStack();
        return off.isOf(EditorContent.EDITOR_WAND) ? off : null;
    }

    private static String position(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    /** Player chat fallback for the vote screen: {@code /vote <map>} or the root alias. */
    private static int vote(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Only a player can vote."));
            return 0;
        }
        RoundManager rounds = RoundManager.get();
        if (!rounds.isQueued(player.getUuid())) {
            actionBar(player, "Join the queue before voting.", true);
            return 0;
        }
        if (rounds.phase() != GamePhase.VOTING) {
            actionBar(player, "No vote is open right now.", true);
            return 0;
        }

        Identifier mapId = resolveMapId(StringArgumentType.getString(context, "map"));
        MapDefinition map = mapId == null || !MapServices.isInstalled()
                ? null
                : MapServices.pool().get(mapId).orElse(null);
        if (map == null && MapServices.isInstalled()) {
            // Imported packs live in their own namespace and Brigadier's word type cannot
            // carry a colon, so a bare unique path is the only way to name them. Keep it
            // unambiguous: two maps sharing a path in different namespaces stay unknown.
            String raw = StringArgumentType.getString(context, "map").trim();
            int colon = raw.indexOf(':');
            String bare = colon >= 0 ? raw.substring(colon + 1) : raw;
            List<MapDefinition> matches = MapServices.pool().all().stream()
                    .filter(candidate -> candidate.id().getPath().equalsIgnoreCase(bare))
                    .toList();
            if (matches.size() == 1) map = matches.getFirst();
        }
        if (map == null) {
            actionBar(player, "Unknown map.", true);
            return 0;
        }
        if (!rounds.vote(player.getUuid(), map.id())) {
            actionBar(player, "That map is not open for voting right now.", true);
            return 0;
        }
        actionBar(player, "Voted for " + mapName(map) + ".", false);
        return 1;
    }

    /** The ready item's right-click as a command: ready for the next round only. */
    private static int readyOnce(CommandContext<ServerCommandSource> context) {
        ServerPlayerEntity player = context.getSource().getPlayer();
        if (player == null) {
            context.getSource().sendError(Text.literal("Only a player can ready up."));
            return 0;
        }
        boolean ready = RoundManager.get().toggleReady(player.getUuid());
        actionBar(player, ready ? "Ready for the next round." : "Not ready.", !ready);
        return 1;
    }

    /** The ready item's left-click as a command: toggle the every-round ready mode. */
    private static int readyMode(CommandContext<ServerCommandSource> context) {
        ServerPlayerEntity player = context.getSource().getPlayer();
        if (player == null) {
            context.getSource().sendError(Text.literal("Only a player can ready up."));
            return 0;
        }
        boolean mode = RoundManager.get().toggleReadyMode(player.getUuid());
        actionBar(player, mode ? "Ready for every round." : "No longer ready every round.", !mode);
        return 1;
    }

    /**
     * Prints every input to the "is this player in the round" decision, so a misbehaving lobby
     * state can be read instead of guessed.
     */
    private static int diag(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Only a player has a state to read."));
            return 0;
        }
        dev.doctor4t.wathe.cca.GameWorldComponent game =
                dev.doctor4t.wathe.cca.GameWorldComponent.KEY.get(player.getWorld());
        String role = game == null || game.getRole(player) == null
                ? "none" : game.getRole(player).getClass().getSimpleName();
        String line = "phase=" + RoundManager.get().phase()
                + " role=" + role
                + " eliminated=" + dev.doctor4t.wathe.game.GameFunctions.isPlayerEliminated(player)
                + " spectator=" + player.isSpectator()
                + " gameMode=" + player.interactionManager.getGameMode()
                + " livingParticipant="
                + online.inklingyoshi.wathe_utils.LobbyContent.isLivingParticipant(player)
                + " resident=" + ServerMapManager.get().isLobbyResident(player.getUuid())
                + " aliveAndSurvival="
                + dev.doctor4t.wathe.game.GameFunctions.isPlayerAliveAndSurvival(player);
        source.sendFeedback(() -> Text.literal(line), false);
        return 1;
    }

    /**
     * Returns the player to the configured lobby spawn, facing east (yaw -90), in adventure
     * mode. A living participant of a running round is refused: they are in the game, not in
     * the lobby.
     */
    private static int lobby(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Only a player can return to the lobby."));
            return 0;
        }
        if (RoundManager.get().phase() == GamePhase.RUNNING
                && online.inklingyoshi.wathe_utils.LobbyContent.isLivingParticipant(player)) {
            source.sendError(Text.literal("You are playing this round."));
            return 0;
        }
        net.minecraft.world.GameMode mode = player.interactionManager.getGameMode();
        if (mode == net.minecraft.world.GameMode.SPECTATOR
                || mode == net.minecraft.world.GameMode.CREATIVE) {
            // Leaving spectator or creative keeps the flight ability on the client, and the
            // server kicks a flying player when allow-flight is off.
            player.getAbilities().flying = false;
            player.getAbilities().allowFlying = false;
            player.changeGameMode(net.minecraft.world.GameMode.ADVENTURE);
            player.sendAbilitiesUpdate();
        }
        net.minecraft.util.math.Vec3d spawn =
                online.inklingyoshi.wathe_utils.map.ServerMapManager.get().lobbySpawn();
        if (spawn == null) {
            source.sendError(Text.literal("The lobby spawn is not known yet."));
            return 0;
        }
        // Wathe's round loop treats every alive non-spectator as a player on the train, so a
        // returned player is marked and excluded from that loop until the round ends.
        online.inklingyoshi.wathe_utils.map.ServerMapManager.get()
                .markLobbyResident(player.getUuid());
        // The mark changes what this player is sent, so the client learns at once instead of
        // waiting for the next per-second snapshot.
        RoundManager.get().refreshPhase(player);
        // A player who leaves the round keeps what the round handed them (keys, notes,
        // weapons); the lobby state is an empty inventory plus the ready item.
        player.getInventory().clear();
        player.getInventory().markDirty();
        player.currentScreenHandler.sendContentUpdates();
        player.clearStatusEffects();
        player.setHealth(player.getMaxHealth());
        player.getHungerManager().setFoodLevel(20);
        online.inklingyoshi.wathe_utils.LobbyContent.enforce(player);
        // The player arrives facing away from the ready strip, i.e. west (yaw 90).
        player.teleport(source.getServer().getOverworld(), spawn.x, spawn.y, spawn.z, 90.0F, 0.0F);
        actionBar(player, "Returned to the lobby.", false);
        return 1;
    }

    /**
     * Resolves a command's map argument. A bare path such as {@code sunset_express} is
     * looked up in the configured map namespace; an explicit namespace is left alone.
     */
    private static Identifier resolveMapId(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String value = raw.trim();
        if (value.indexOf(':') < 0) {
            String namespace = WatheUtilsServerConfig.get().mapNamespace;
            if (namespace == null || namespace.isBlank()) namespace = "wathe_utils";
            value = namespace + ":" + value;
        }
        return Identifier.tryParse(value);
    }

    private static String mapName(MapDefinition map) {
        return map.name() == null || map.name().isBlank() ? map.id().toString() : map.name();
    }

    private static void actionBar(ServerPlayerEntity player, String message, boolean error) {
        Text text = error
                ? Text.literal(message).formatted(Formatting.RED)
                : Text.literal(message);
        player.sendMessage(text, true);
    }

    private static int status(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        ServerWorld world = source.getServer().getOverworld();
        GameWorldComponent game = GameWorldComponent.KEY.get(world);
        MapVariablesWorldComponent areas = MapVariablesWorldComponent.KEY.get(world);
        int inReadyArea = world.getPlayers(player -> areas.getReadyArea().contains(player.getPos())).size();
        Identifier map = ServerMapManager.get().currentMapId();
        source.sendFeedback(() -> Text.literal(
                "status=" + game.getGameStatus()
                        + " mode=" + game.getGameMode()
                        + " roles=" + game.getRoles().size()
                        + " inReadyArea=" + inReadyArea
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
        BlockPos pasteAnchor = ServerMapManager.get().pasteAnchor();
        source.sendFeedback(() -> Text.literal(
                "pasteAnchor=" + (pasteAnchor == null ? "unknown" : position(pasteAnchor))
                        + " " + ServerMapManager.get().steelDoorSummary()), false);
        if (MapServices.isInstalled()) {
            MapPool pool = MapServices.pool();
            StringBuilder listing = new StringBuilder("pool=");
            for (MapDefinition definition : pool.all()) {
                listing.append(definition.id()).append(pool.enabled().contains(definition)
                        ? "(on) " : "(off) ");
            }
            String text = listing.toString().trim();
            source.sendFeedback(() -> Text.literal(text), false);
        }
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
