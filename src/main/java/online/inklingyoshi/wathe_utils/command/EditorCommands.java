package online.inklingyoshi.wathe_utils.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import dev.doctor4t.wathe.api.WatheGameModes;
import net.minecraft.command.CommandSource;
import net.minecraft.command.argument.BlockPosArgumentType;
import net.minecraft.command.argument.IdentifierArgumentType;
import net.minecraft.item.ItemStack;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.ClickEvent;
import net.minecraft.text.HoverEvent;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import online.inklingyoshi.wathe_utils.EditorContent;
import online.inklingyoshi.wathe_utils.block.entity.MapEditorBlockEntity;
import online.inklingyoshi.wathe_utils.config.WatheUtilsServerConfig;
import online.inklingyoshi.wathe_utils.editor.EditorAnchors;
import online.inklingyoshi.wathe_utils.editor.EditorSelection;
import online.inklingyoshi.wathe_utils.editor.MapSaver;
import online.inklingyoshi.wathe_utils.editor.MapValidation;
import online.inklingyoshi.wathe_utils.map.MapDefinition;
import online.inklingyoshi.wathe_utils.map.MapServices;
import online.inklingyoshi.wathe_utils.network.EditorNetwork;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;

import static net.minecraft.server.command.CommandManager.argument;
import static net.minecraft.server.command.CommandManager.literal;

/**
 * Editor and map-administration command fallback. The GUI/screen version is deferred, so
 * every editor flow here is usable from chat and from a vanilla client.
 */
public final class EditorCommands {
    private static final int ADMIN_LEVEL = 2;
    private static final int DEFAULT_MIN_PLAYERS = 2;
    private static final int DEFAULT_MAX_PLAYERS = 12;

    private EditorCommands() {
    }

    public static void register(CommandDispatcher<ServerCommandSource> root) {
        root.register(literal("wathe_utils")
                .then(literal("editor")
                        .requires(admin())
                        .executes(EditorCommands::giveEditorItems)
                        .then(literal("open")
                                .executes(EditorCommands::openEditor)))
                .then(literal("pos1")
                        .requires(admin())
                        .executes(context -> setCorner(context, true, null))
                        .then(argument("pos", BlockPosArgumentType.blockPos())
                                .executes(context -> setCorner(context, true,
                                        BlockPosArgumentType.getBlockPos(context, "pos")))))
                .then(literal("pos2")
                        .requires(admin())
                        .executes(context -> setCorner(context, false, null))
                        .then(argument("pos", BlockPosArgumentType.blockPos())
                                .executes(context -> setCorner(context, false,
                                        BlockPosArgumentType.getBlockPos(context, "pos")))))
                .then(literal("scankeys")
                        .requires(admin())
                        .executes(EditorCommands::scanKeys))
                .then(literal("anchor")
                        .requires(admin())
                        .then(literal("arrival")
                                .executes(context -> setAnchor(context, false)))
                        .then(literal("spectator")
                                .executes(context -> setAnchor(context, true))))
                .then(literal("map")
                        .then(literal("save")
                                .requires(admin())
                                .then(argument("id", StringArgumentType.word())
                                        .then(argument("name", StringArgumentType.greedyString())
                                                .executes(EditorCommands::saveMap))))
                        .then(literal("enable")
                                .requires(admin())
                                .then(argument("id", IdentifierArgumentType.identifier())
                                        .suggests(EditorCommands::suggestMaps)
                                        .executes(context -> setMapEnabled(context, true))))
                        .then(literal("disable")
                                .requires(admin())
                                .then(argument("id", IdentifierArgumentType.identifier())
                                        .suggests(EditorCommands::suggestMaps)
                                        .executes(context -> setMapEnabled(context, false))))
                        .then(literal("toggle")
                                .requires(admin())
                                .then(argument("id", IdentifierArgumentType.identifier())
                                        .suggests(EditorCommands::suggestMaps)
                                        .executes(EditorCommands::toggleMap)))
                        .then(literal("list")
                                .requires(admin())
                                .executes(EditorCommands::listMaps))));
    }

    private static Predicate<ServerCommandSource> admin() {
        return source -> source.hasPermissionLevel(ADMIN_LEVEL);
    }

    private static int giveEditorItems(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Only a player can receive the editor items."));
            return 0;
        }
        player.getInventory().offerOrDrop(new ItemStack(EditorContent.EDITOR_WAND));
        player.getInventory().offerOrDrop(new ItemStack(EditorContent.MAP_EDITOR_ITEM));
        source.sendFeedback(() -> Text.literal("Gave the editor wand and map editor block.")
                .formatted(Formatting.GREEN), false);
        return 1;
    }

    private static int setCorner(CommandContext<ServerCommandSource> context, boolean firstCorner, BlockPos explicitPos) {
        ServerCommandSource source = context.getSource();
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Only a player can set editor corners."));
            return 0;
        }
        if (!player.getServerWorld().getRegistryKey().equals(World.OVERWORLD)) {
            source.sendError(Text.literal("The map editor only works in the overworld."));
            return 0;
        }
        BlockPos pos = explicitPos == null ? player.getBlockPos() : explicitPos.toImmutable();
        EditorSelection.Selection selection = firstCorner
                ? EditorSelection.setPos1(player, pos)
                : EditorSelection.setPos2(player, pos);
        String corner = firstCorner ? "A" : "B";
        source.sendFeedback(() -> Text.literal("Corner " + corner + " set: " + selection.describe())
                .formatted(Formatting.AQUA), false);
        return 1;
    }

    /**
     * Prints the Wathe door key names inside the player's selection. This is the chat
     * fallback for the editor's Rooms tab scan and needs no save block.
     */
    private static int scanKeys(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Only a player can scan for door keys."));
            return 0;
        }
        if (!player.isCreative()) {
            source.sendError(Text.literal("Scanning door keys requires creative mode."));
            return 0;
        }
        EditorSelection.Selection selection = EditorSelection.get(player);
        if (!selection.isComplete()) {
            source.sendError(Text.literal("Select both corners with the editor wand first."));
            return 0;
        }
        List<String> names = EditorNetwork.scanDoorKeys(player, selection);
        if (names.isEmpty()) {
            source.sendFeedback(() -> Text.literal(
                            "No Wathe door keys found inside the selection in loaded chunks.")
                    .formatted(Formatting.YELLOW), false);
            return 1;
        }
        source.sendFeedback(() -> Text.literal("Wathe door keys in the selection (" + names.size() + "):")
                .formatted(Formatting.AQUA), false);
        for (String name : names) {
            source.sendFeedback(() -> Text.literal("- " + name), false);
        }
        return names.size();
    }

    /**
     * Opens the editor screen for the map editor block the player looks at. This is the
     * chat/script counterpart of sneak-right-clicking the block with the wand.
     */
    private static int openEditor(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Only a player can open the editor."));
            return 0;
        }
        if (!player.isCreative()) {
            source.sendError(Text.literal("Opening the editor requires creative mode."));
            return 0;
        }
        Optional<BlockPos> target = EditorSelection.raycastTarget(player);
        if (target.isPresent()
                && player.squaredDistanceTo(Vec3d.ofCenter(target.get())) <= 64.0
                && player.getServerWorld().getBlockEntity(target.get()) instanceof MapEditorBlockEntity editor) {
            source.sendFeedback(() -> Text.literal("Editing block at " + format(editor.getPos())), false);
            EditorNetwork.openEditor(player, editor);
            return 1;
        }
        // The ray can hit a block outside interaction range; fall back to the nearest one.
        for (BlockPos candidate : BlockPos.iterateOutwards(player.getBlockPos(), 8, 8, 8)) {
            if (player.getServerWorld().getBlockEntity(candidate) instanceof MapEditorBlockEntity editor
                    && player.squaredDistanceTo(Vec3d.ofCenter(candidate)) <= 64.0) {
                source.sendFeedback(() -> Text.literal("Editing block at " + format(editor.getPos())), false);
                EditorNetwork.openEditor(player, editor);
                return 1;
            }
        }
        source.sendError(Text.literal("No map editor block within 8 blocks."));
        return 0;
    }

    /**
     * Applies the wand's arrival or spectator action at the block the player looks at, so the
     * anchors can be set from chat or a script when clicking is not convenient.
     */
    private static int setAnchor(CommandContext<ServerCommandSource> context, boolean spectator) {
        ServerCommandSource source = context.getSource();
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Only a player can set anchors."));
            return 0;
        }
        if (!player.isCreative()) {
            source.sendError(Text.literal("Setting anchors requires creative mode."));
            return 0;
        }
        Optional<BlockPos> target = EditorSelection.raycastTarget(player);
        if (target.isEmpty()) {
            source.sendError(Text.literal(
                    "No block within " + (int) EditorSelection.MAX_RAYCAST_DISTANCE + " blocks."));
            return 0;
        }
        BlockPos top = target.get().up();
        if (spectator) {
            EditorAnchors.setSpectator(player, top);
            source.sendFeedback(() -> Text.literal(
                            "Spectator point on top of " + format(target.get()) + ".")
                    .formatted(Formatting.AQUA), false);
        } else {
            EditorAnchors.toggleArrival(player, top).ifPresent(added -> {
                int count = EditorAnchors.arrivals(player).size();
                source.sendFeedback(() -> Text.literal(added
                                ? "Arrival point " + count + " on top of " + format(target.get()) + "."
                                : "Arrival point removed from " + format(target.get())
                                        + " (" + count + " left).")
                        .formatted(Formatting.AQUA), false);
            });
        }
        return 1;
    }

    /**
     * Saves the current selection with command defaults for the fields the (deferred) save
     * GUI would otherwise collect: arrival/spectator at the author's position when it is
     * inside the selection, otherwise at the selection minimum; murder, discovery and
     * loose ends enabled; 2-12 players; generic map effect; keep time and weather.
     */
    private static int saveMap(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        ServerPlayerEntity player = source.getPlayer();
        if (player == null) {
            source.sendError(Text.literal("Only a player can save a map."));
            return 0;
        }
        String id = StringArgumentType.getString(context, "id");
        String name = StringArgumentType.getString(context, "name");
        MapEditorBlockEntity editor = defaultEditor(player);
        editor.setMapId(id);
        editor.setMapName(name);

        List<BlockPos> savedAnchors = editor.arrivals();
        BlockPos marker = savedAnchors.isEmpty() ? editor.spectatorPos() : savedAnchors.getFirst();
        source.sendFeedback(() -> Text.literal("Saving " + id
                        + " with command defaults: arrival and spectator at " + format(marker)
                        + ", modes murder/discovery/loose_ends, players "
                        + DEFAULT_MIN_PLAYERS + "-" + DEFAULT_MAX_PLAYERS + ".")
                .formatted(Formatting.GRAY), false);
        MapSaver.Result result = MapSaver.save(player, editor);
        return result.success() ? 1 : 0;
    }

    /**
     * Builds the metadata a detached save block would hold, so the command works without
     * placing the block. The block entity stays in memory and is never added to a world.
     */
    private static MapEditorBlockEntity defaultEditor(ServerPlayerEntity player) {
        MapEditorBlockEntity editor = new MapEditorBlockEntity(
                player.getBlockPos(), EditorContent.MAP_EDITOR_BLOCK.getDefaultState());
        EditorSelection.Selection selection = EditorSelection.get(player);
        List<BlockPos> anchors = EditorAnchors.arrivals(player);
        BlockPos marker;
        if (!anchors.isEmpty()) {
            marker = anchors.get(0);
        } else {
            marker = selection.contains(player.getBlockPos())
                    ? player.getBlockPos()
                    : selection.min().orElse(player.getBlockPos());
        }
        BlockPos spectatorMarker = EditorAnchors.spectator(player);
        // The block entity is the document: the saver reads the corners and anchors from it,
        // so a detached entity has to carry the wand's live state or the save fails as empty.
        editor.setSelection(selection.pos1(), selection.pos2());
        editor.setArrivals(anchors.isEmpty() ? List.of(marker) : anchors);
        editor.setSpectatorPos(spectatorMarker == null ? marker : spectatorMarker);
        editor.setModes(List.of(
                WatheGameModes.MURDER_ID,
                WatheGameModes.DISCOVERY_ID,
                WatheGameModes.LOOSE_ENDS_ID));
        editor.setDefaultMode(WatheGameModes.MURDER_ID);
        editor.setMinPlayers(DEFAULT_MIN_PLAYERS);
        editor.setMaxPlayers(DEFAULT_MAX_PLAYERS);
        return editor;
    }

    /**
     * Resolves the command's map argument, accepting the configured namespace for a bare
     * {@code minecraft:} id. Sends the error itself and returns null when nothing matches.
     */
    private static Identifier resolveMapId(CommandContext<ServerCommandSource> context,
                                           ServerCommandSource source) {
        Identifier parsed = IdentifierArgumentType.getIdentifier(context, "id");
        Identifier resolved = parsed;
        if (MapServices.pool().get(resolved).isEmpty() && "minecraft".equals(parsed.getNamespace())) {
            Identifier inConfiguredNamespace = Identifier.of(
                    WatheUtilsServerConfig.get().mapNamespace, parsed.getPath());
            if (MapServices.pool().get(inConfiguredNamespace).isPresent()) {
                resolved = inConfiguredNamespace;
            }
        }
        if (MapServices.pool().get(resolved).isEmpty()) {
            source.sendError(Text.literal("Unknown map " + resolved + "."));
            return null;
        }
        return resolved;
    }

    private static int setMapEnabled(CommandContext<ServerCommandSource> context, boolean enable) {
        ServerCommandSource source = context.getSource();
        if (!MapServices.isInstalled()) {
            source.sendError(Text.literal("The map pool is not loaded yet."));
            return 0;
        }
        Identifier id = resolveMapId(context, source);
        if (id == null) return 0;

        WatheUtilsServerConfig config = WatheUtilsServerConfig.get();
        String key = id.toString();
        if (enable) {
            if (config.enabledMaps.contains(key)) {
                source.sendFeedback(() -> Text.literal("Map " + id + " is already enabled."), false);
                return 1;
            }
            config.enabledMaps.add(key);
        } else {
            if (!config.enabledMaps.removeIf(key::equals)) {
                source.sendFeedback(() -> Text.literal("Map " + id + " is already disabled."), false);
                return 1;
            }
        }
        WatheUtilsServerConfig.save();
        source.sendFeedback(() -> Text.literal((enable ? "Enabled map " : "Disabled map ") + id + ".")
                .formatted(Formatting.GREEN), true);
        return 1;
    }

    /** Flips a map's enabled state and prints a fresh clickable row for it. */
    private static int toggleMap(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        if (!MapServices.isInstalled()) {
            source.sendError(Text.literal("The map pool is not loaded yet."));
            return 0;
        }
        Identifier id = resolveMapId(context, source);
        if (id == null) return 0;

        WatheUtilsServerConfig config = WatheUtilsServerConfig.get();
        String key = id.toString();
        boolean enabled;
        if (config.enabledMaps.contains(key)) {
            config.enabledMaps.removeIf(key::equals);
            enabled = false;
        } else {
            config.enabledMaps.add(key);
            enabled = true;
        }
        WatheUtilsServerConfig.save();
        sendMapLine(source, id, enabled);
        return 1;
    }

    /**
     * One map list row; the state token is a button that toggles the map through
     * {@code /wathe_utils map toggle} and prints the refreshed row.
     *
     * <p>Every segment is styled before it is appended: a sibling keeps the style it was
     * built with, it does not inherit the style of the text it was appended to, so styling
     * only the root would leave the token itself without the click event.
     */
    private static void sendMapLine(ServerCommandSource source, Identifier id, boolean enabled) {
        Optional<MapDefinition> found = MapServices.pool().get(id);
        MapDefinition map = found.orElse(null);
        String name = map == null ? "?" : map.name();
        String command = "/wathe_utils map toggle " + id;
        String hover = enabled ? "Click to disable " + id : "Click to enable " + id;
        boolean isStatic = map != null && map.isStatic();

        Text line = Text.empty()
                .append(clickable(Text.literal("- " + id + " | " + name + " | "), command, hover))
                .append(clickable(Text.literal(enabled ? "[ON]" : "[OFF]")
                        .formatted(enabled ? Formatting.GREEN : Formatting.RED), command, hover))
                .append(clickable(Text.literal(isStatic ? " | static" : ""), command, hover));
        source.sendFeedback(() -> line, false);
    }

    /** Applies the row's click and hover behaviour while keeping the text's own colour. */
    private static MutableText clickable(MutableText text, String command, String hover) {
        return text.styled(style -> style
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                        Text.literal(hover))));
    }

    private static int listMaps(CommandContext<ServerCommandSource> context) {
        ServerCommandSource source = context.getSource();
        if (!MapServices.isInstalled()) {
            source.sendError(Text.literal("The map pool is not loaded yet."));
            return 0;
        }
        List<MapDefinition> maps = new ArrayList<>(MapServices.pool().all());
        maps.sort(Comparator.comparing(map -> map.id().toString()));
        if (maps.isEmpty()) {
            source.sendFeedback(() -> Text.literal("No maps are loaded."), false);
            return 1;
        }
        WatheUtilsServerConfig config = WatheUtilsServerConfig.get();
        source.sendFeedback(() -> Text.literal("Maps (" + maps.size() + "): click a state token to toggle"), false);
        for (MapDefinition map : maps) {
            sendMapLine(source, map.id(), config.isMapEnabled(map.id().toString()));
        }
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
