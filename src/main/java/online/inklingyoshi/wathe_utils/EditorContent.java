package online.inklingyoshi.wathe_utils;

import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.fabricmc.fabric.api.screenhandler.v1.ExtendedScreenHandlerType;
import net.minecraft.block.AbstractBlock;
import net.minecraft.block.Block;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.item.BlockItem;
import net.minecraft.item.Item;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.block.MapEditorBlock;
import online.inklingyoshi.wathe_utils.block.entity.MapEditorBlockEntity;
import online.inklingyoshi.wathe_utils.editor.EditorSelection;
import online.inklingyoshi.wathe_utils.editor.MapSaver;
import online.inklingyoshi.wathe_utils.item.EditorWandItem;
import online.inklingyoshi.wathe_utils.network.EditorNetwork;
import online.inklingyoshi.wathe_utils.screen.MapEditorScreenHandler;

/**
 * Registers everything the map editor adds: the selection wand, the save block, its block
 * entity, and the left-click selection hook.
 */
public final class EditorContent {
    public static final Identifier EDITOR_WAND_ID = Identifier.of(WatheUtils.MOD_ID, "editor_wand");
    public static final Identifier MAP_EDITOR_ID = Identifier.of(WatheUtils.MOD_ID, "map_editor");

    public static final EditorWandItem EDITOR_WAND =
            new EditorWandItem(new Item.Settings().maxCount(1));
    public static final Block MAP_EDITOR_BLOCK =
            new MapEditorBlock(AbstractBlock.Settings.create().strength(2.0F));
    public static final BlockItem MAP_EDITOR_ITEM =
            new BlockItem(MAP_EDITOR_BLOCK, new Item.Settings());
    public static final BlockEntityType<MapEditorBlockEntity> MAP_EDITOR_BLOCK_ENTITY =
            FabricBlockEntityTypeBuilder.create(MapEditorBlockEntity::new, MAP_EDITOR_BLOCK).build();
    public static final Identifier MAP_EDITOR_SCREEN_ID =
            Identifier.of(WatheUtils.MOD_ID, "map_editor_screen");
    public static final ExtendedScreenHandlerType<MapEditorScreenHandler, BlockPos> MAP_EDITOR_SCREEN_HANDLER =
            new ExtendedScreenHandlerType<>(MapEditorScreenHandler::create, BlockPos.PACKET_CODEC);
    /** Creative tab holding the editor block and wand, so neither needs a command. */
    public static final net.minecraft.item.ItemGroup ITEM_GROUP = net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup
            .builder()
            .displayName(net.minecraft.text.Text.translatable("itemGroup.wathe_utils.main"))
            .icon(() -> new net.minecraft.item.ItemStack(MAP_EDITOR_ITEM))
            .entries((context, entries) -> {
                entries.add(MAP_EDITOR_ITEM);
                entries.add(EDITOR_WAND);
            })
            .build();

    private EditorContent() {
    }

    public static void register() {
        EditorSelection.register();
        MapSaver.register();
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                EditorWandItem.syncBoundFocus(handler.getPlayer()));
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register(
                (player, origin, destination) -> EditorWandItem.syncBoundFocus(player));

        Registry.register(Registries.ITEM, EDITOR_WAND_ID, EDITOR_WAND);
        Registry.register(Registries.BLOCK, MAP_EDITOR_ID, MAP_EDITOR_BLOCK);
        Registry.register(Registries.ITEM, MAP_EDITOR_ID, MAP_EDITOR_ITEM);
        Registry.register(Registries.BLOCK_ENTITY_TYPE, MAP_EDITOR_ID, MAP_EDITOR_BLOCK_ENTITY);
        Registry.register(Registries.SCREEN_HANDLER, MAP_EDITOR_SCREEN_ID, MAP_EDITOR_SCREEN_HANDLER);
        Registry.register(Registries.ITEM_GROUP, Identifier.of(WatheUtils.MOD_ID, "main"), ITEM_GROUP);

        EditorNetwork.register();
        AttackBlockCallback.EVENT.register(EditorWandItem::onAttackBlock);
    }
}
