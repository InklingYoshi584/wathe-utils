package online.inklingyoshi.wathe_utils.item;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.item.tooltip.TooltipType;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;
import online.inklingyoshi.wathe_utils.EditorContent;
import online.inklingyoshi.wathe_utils.block.entity.MapEditorBlockEntity;
import online.inklingyoshi.wathe_utils.editor.EditorAnchors;
import online.inklingyoshi.wathe_utils.editor.EditorSelection;
import online.inklingyoshi.wathe_utils.editor.WandBinding;
import online.inklingyoshi.wathe_utils.network.EditorNetwork;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Selection and anchor wand. The wand is useless until it is bound to a map editor block:
 * right-clicking an editor block while unbound binds the wand to it, and every later
 * selection or anchor edit is written to that block. Sneak-right-click cycles the wand
 * mode. In selection mode a left-click sets corner A and a right-click sets corner B; in
 * arrival and spectator mode a left-click records the point on top of the clicked block.
 * A bound wand passes on editor blocks so their screen opens as usual.
 */
public class EditorWandItem extends Item {

    /** Ticks between two "bound block is gone" warnings for the same player. */
    private static final long GONE_WARNING_INTERVAL = 100L;
    private static final Map<UUID, Long> GONE_WARNED = new HashMap<>();

    static {
        // The map editor block consumes a plain right-click in its own onUse, before the
        // item's useOnBlock would run, so the binding decision has to happen in the
        // use-block callback, which both sides invoke first.
        UseBlockCallback.EVENT.register(EditorWandItem::onUseBlock);
    }

    public EditorWandItem(Settings settings) {
        super(settings);
    }

    /**
     * Binds an unbound wand to the map editor block it is used on. A bound wand passes, so
     * the block handles the click and opens its screen.
     */
    public static ActionResult onUseBlock(PlayerEntity player, World world, Hand hand, BlockHitResult hit) {
        ItemStack stack = player.getStackInHand(hand);
        if (!stack.isOf(EditorContent.EDITOR_WAND)) return ActionResult.PASS;
        BlockPos pos = hit.getBlockPos();
        if (!world.getBlockState(pos).isOf(EditorContent.MAP_EDITOR_BLOCK)) return ActionResult.PASS;
        // The client always passes: the interaction packet must still reach the server,
        // which is the only side that binds.
        if (world.isClient || WandBinding.get(stack).isPresent()) return ActionResult.PASS;
        if (!(player instanceof ServerPlayerEntity serverPlayer)) return ActionResult.PASS;
        if (!(world.getBlockEntity(pos) instanceof MapEditorBlockEntity editor)) return ActionResult.PASS;
        bind(serverPlayer, stack, editor, world.getRegistryKey().getValue(), pos);
        return ActionResult.SUCCESS;
    }

    @Override
    public ActionResult useOnBlock(ItemUsageContext context) {
        PlayerEntity player = context.getPlayer();
        if (player == null) return ActionResult.PASS;
        World world = context.getWorld();
        ItemStack stack = context.getStack();
        // Binding happens in onUseBlock; an unbound wand leaves the block alone.
        if (WandBinding.get(stack).isEmpty()) return ActionResult.PASS;
        if (world.getBlockState(context.getBlockPos()).isOf(EditorContent.MAP_EDITOR_BLOCK)) {
            // Let the editor block open its screen instead of moving a corner.
            return ActionResult.PASS;
        }
        if (world.isClient || !(player instanceof ServerPlayerEntity serverPlayer)) {
            return ActionResult.SUCCESS;
        }
        if (resolveBound(serverPlayer, stack).isEmpty()) {
            warnGone(serverPlayer);
            return ActionResult.SUCCESS;
        }
        if (player.isSneaking()) {
            sendMode(serverPlayer, EditorAnchors.cycle(serverPlayer));
            return ActionResult.SUCCESS;
        }
        applyAt(serverPlayer, context.getBlockPos());
        return ActionResult.SUCCESS;
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (WandBinding.get(stack).isEmpty()) {
            if (!world.isClient && user instanceof ServerPlayerEntity serverPlayer) {
                serverPlayer.sendMessage(Text.literal("Bind the wand to a map editor block first")
                        .formatted(Formatting.GRAY), true);
            }
            return TypedActionResult.success(stack);
        }
        if (!world.isClient && user instanceof ServerPlayerEntity serverPlayer) {
            if (resolveBound(serverPlayer, stack).isEmpty()) {
                warnGone(serverPlayer);
                return TypedActionResult.success(stack);
            }
            if (user.isSneaking()) {
                sendMode(serverPlayer, EditorAnchors.cycle(serverPlayer));
                return TypedActionResult.success(stack);
            }
            Optional<BlockPos> target = EditorSelection.raycastTarget(serverPlayer);
            if (target.isPresent()) {
                applyAt(serverPlayer, target.get());
            } else {
                serverPlayer.sendMessage(
                        Text.literal("No block within " + (int) EditorSelection.MAX_RAYCAST_DISTANCE + " blocks.")
                                .formatted(Formatting.RED),
                        false);
            }
        }
        return TypedActionResult.success(stack);
    }

    @Override
    public void appendTooltip(ItemStack stack, Item.TooltipContext context, List<Text> tooltip, TooltipType type) {
        Optional<WandBinding.Bound> binding = WandBinding.get(stack);
        if (binding.isEmpty()) {
            tooltip.add(Text.literal("Unbound - right-click a map editor block to bind")
                    .formatted(Formatting.GRAY));
            return;
        }
        WandBinding.Bound bound = binding.get();
        tooltip.add(Text.literal("Bound to " + boundMapLabel(bound) + " @ " + format(bound.pos()))
                .formatted(Formatting.GRAY));
    }

    /**
     * The bound block's map id for the tooltip. The binding stores only a dimension and a
     * position, so the id is read from the block entity loaded on the client; the item is
     * common code, hence the environment check.
     */
    private static String boundMapLabel(WandBinding.Bound bound) {
        return FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT
                ? clientMapLabel(bound) : "unnamed";
    }

    @Environment(EnvType.CLIENT)
    private static String clientMapLabel(WandBinding.Bound bound) {
        ClientWorld world = MinecraftClient.getInstance().world;
        if (world == null || !bound.dim().equals(world.getRegistryKey().getValue())) return "unnamed";
        return world.getBlockEntity(bound.pos()) instanceof MapEditorBlockEntity editor
                ? mapLabel(editor) : "unnamed";
    }

    /** The map id shown in chat and tooltips, or {@code unnamed} for an empty id. */
    public static String mapLabel(MapEditorBlockEntity editor) {
        String id = editor.mapId();
        return id == null || id.isBlank() ? "unnamed" : id;
    }

    private static void bind(ServerPlayerEntity player, ItemStack stack, MapEditorBlockEntity editor,
                             Identifier dim, BlockPos pos) {
        WandBinding.bind(stack, dim, pos);
        GONE_WARNED.remove(player.getUuid());
        syncFocus(player, editor);
        player.sendMessage(Text.literal("Wand bound to " + mapLabel(editor) + " at " + format(pos))
                .formatted(Formatting.AQUA), false);
    }

    /**
     * Mirrors the newly bound document's selection and anchors to the owner's client, so the
     * wand overlay follows a rebind instead of keeping the previous document's outline.
     */
    public static void syncFocus(ServerPlayerEntity player, MapEditorBlockEntity editor) {
        EditorNetwork.sendSelection(player, editor.selectionA(), editor.selectionB());
        EditorNetwork.sendAnchors(player, editor.arrivals(), editor.spectatorPos(), modeName(player));
    }

    /**
     * Pushes the bound document's corners and anchors to the owner's client after a join or a
     * world change. The data lives in the block entity, so without this the overlay starts
     * empty and the persistence looks broken until the first click.
     */
    public static void syncBoundFocus(ServerPlayerEntity player) {
        for (Hand hand : Hand.values()) {
            ItemStack stack = player.getStackInHand(hand);
            if (!stack.isOf(EditorContent.EDITOR_WAND)) continue;
            resolveBound(player, stack).ifPresent(editor -> syncFocus(player, editor));
            return;
        }
    }

    /** Clears the client's selection and anchor overlay after the wand is unbound. */
    public static void clearFocus(ServerPlayerEntity player) {
        EditorNetwork.sendSelection(player, null, null);
        EditorNetwork.sendAnchors(player, List.of(), null, modeName(player));
    }

    private static String modeName(ServerPlayerEntity player) {
        return EditorAnchors.mode(player).name().toLowerCase(Locale.ROOT);
    }

    /**
     * The editor block a bound wand writes to. Empty both when the wand is unbound and when
     * the binding is dangling (missing block, other dimension, unloaded chunk).
     */
    private static Optional<MapEditorBlockEntity> resolveBound(ServerPlayerEntity player, ItemStack stack) {
        WandBinding.Bound bound = WandBinding.get(stack).orElse(null);
        if (bound == null) return Optional.empty();
        ServerWorld world = player.getServerWorld();
        if (!bound.dim().equals(world.getRegistryKey().getValue())) return Optional.empty();
        return world.getBlockEntity(bound.pos()) instanceof MapEditorBlockEntity editor
                ? Optional.of(editor) : Optional.empty();
    }

    /** Reports a dangling binding, throttled so a held mouse button cannot flood chat. */
    private static void warnGone(ServerPlayerEntity player) {
        long now = player.getServerWorld().getTime();
        Long last = GONE_WARNED.get(player.getUuid());
        if (last != null && now >= last && now - last < GONE_WARNING_INTERVAL) return;
        GONE_WARNED.put(player.getUuid(), now);
        player.sendMessage(Text.literal(
                "Bound editor block is gone - /wathe_utils bind to rebind")
                .formatted(Formatting.RED), false);
    }

    private static void applyAt(ServerPlayerEntity player, BlockPos pos) {
        switch (EditorAnchors.mode(player)) {
            case ARRIVAL, SPECTATOR -> player.sendMessage(Text.literal(
                            "Left-click to set the " + (EditorAnchors.mode(player) == EditorAnchors.Mode.ARRIVAL
                                    ? "arrival point" : "spectator point") + " on top of a block.")
                    .formatted(Formatting.GRAY), true);
            case SELECT -> {
                EditorSelection.setPos2(player, pos);
                sendCornerSummary(player, "B");
            }
        }
    }

    private static void sendMode(ServerPlayerEntity player, EditorAnchors.Mode mode) {
        String label = switch (mode) {
            case SELECT -> "selection corners";
            case ARRIVAL -> "arrival points (" + EditorAnchors.arrivals(player).size() + ")";
            case SPECTATOR -> "spectator point";
        };
        player.sendMessage(Text.literal("Wand mode: " + label + " - left-click to apply")
                .formatted(Formatting.AQUA), true);
    }

    /**
     * Attacks on blocks are cancelled while a bound wand is held, so left-click applies the
     * current mode instead of starting to break the block. An unbound wand leaves vanilla
     * mining alone. Registered by {@link EditorContent}.
     *
     * <p>Arrival and spectator points are stored one block above the clicked block so a player
     * teleported there stands on its top face.
     */
    public static ActionResult onAttackBlock(PlayerEntity player, World world, Hand hand, BlockPos pos, Direction direction) {
        // Only the wand takes over left-click; every other held item keeps vanilla breaking.
        ItemStack stack = player.getStackInHand(hand);
        if (!stack.isOf(EditorContent.EDITOR_WAND)) {
            return ActionResult.PASS;
        }
        if (WandBinding.get(stack).isEmpty()) {
            // Unbound: vanilla mining, and no selection may be touched.
            return ActionResult.PASS;
        }
        if (world.isClient) {
            // FAIL on the client would suppress the attack packet entirely; SUCCESS sends it
            // to the server (the server then sees the same callback and cancels breaking).
            return ActionResult.SUCCESS;
        }
        if (!(player instanceof ServerPlayerEntity serverPlayer)) {
            return ActionResult.PASS;
        }
        if (resolveBound(serverPlayer, stack).isEmpty()) {
            warnGone(serverPlayer);
            return ActionResult.FAIL;
        }
        BlockPos top = pos.up();
        switch (EditorAnchors.mode(serverPlayer)) {
            case SELECT -> {
                // Holding left-click repeats this every tick; only report a real change.
                if (EditorSelection.pos1(serverPlayer).filter(pos::equals).isEmpty()) {
                    EditorSelection.setPos1(serverPlayer, pos);
                    sendCornerSummary(serverPlayer, "A");
                }
            }
            case ARRIVAL -> {
                EditorAnchors.toggleArrival(serverPlayer, top).ifPresent(added -> {
                    int count = EditorAnchors.arrivals(serverPlayer).size();
                    serverPlayer.sendMessage(Text.literal(added
                                    ? "Arrival point " + count + " on top of " + format(pos) + "."
                                    : "Arrival point removed from " + format(pos)
                                            + " (" + count + " left).")
                            .formatted(Formatting.AQUA), added);
                });
            }
            case SPECTATOR -> {
                if (!top.equals(EditorAnchors.spectator(serverPlayer))) {
                    EditorAnchors.setSpectator(serverPlayer, top);
                    serverPlayer.sendMessage(Text.literal(
                                    "Spectator point on top of " + format(pos) + ".")
                            .formatted(Formatting.AQUA), false);
                }
            }
        }
        return ActionResult.FAIL;
    }

    private static void sendCornerSummary(ServerPlayerEntity player, String corner) {
        EditorSelection.Selection selection = EditorSelection.get(player);
        Optional<BlockPos> first = Optional.ofNullable(selection.pos1());
        Optional<BlockPos> second = Optional.ofNullable(selection.pos2());
        Optional<BlockPos> present = first.isPresent() ? first : second;
        String text = "Corner " + corner + " set" + (first.isPresent() && second.isPresent()
                ? ": " + selection.describe()
                : present.map(pos -> " at " + format(pos)).orElse("."));
        player.sendMessage(Text.literal(text).formatted(Formatting.AQUA), false);
    }

    private static String format(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }
}
