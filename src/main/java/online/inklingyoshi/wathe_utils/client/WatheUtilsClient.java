package online.inklingyoshi.wathe_utils.client;

import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.HandledScreens;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import online.inklingyoshi.wathe_utils.EditorContent;
import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.client.screen.MapEditorScreen;
import online.inklingyoshi.wathe_utils.config.WatheUtilsConfig;
import eu.midnightdust.lib.config.MidnightConfig;
import net.fabricmc.api.ClientModInitializer;

public class WatheUtilsClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        // Config is loaded here rather than in the common initializer so a dedicated
        // server never touches the client-only config class.
        MidnightConfig.init(WatheUtils.MOD_ID, WatheUtilsConfig.class);
        EditorClientNetwork.register();
        HandledScreens.register(EditorContent.MAP_EDITOR_SCREEN_HANDLER, MapEditorScreen::new);
        ItemTooltipCallback.EVENT.register((stack, context, tooltipType, lines) -> {
            if (stack.isOf(EditorContent.EDITOR_WAND)) {
                // One component per line: a newline inside a single text is rendered as a
                // control glyph in tooltips, it does not break the line.
                for (int i = 1; i <= 4; i++) {
                    lines.add(Text.translatable("item.wathe_utils.editor_wand.tooltip." + i)
                            .formatted(Formatting.GRAY));
                }
            } else if (stack.isOf(EditorContent.MAP_EDITOR_ITEM)) {
                lines.add(Text.translatable("block.wathe_utils.map_editor.tooltip")
                        .formatted(Formatting.GRAY));
            }
        });
        // AFTER_ENTITIES: the vertex consumers still accept quads here. AFTER_TRANSLUCENT
        // is too late, its buffered geometry has already been drawn.
        WorldRenderEvents.AFTER_ENTITIES.register(context -> {
            MinecraftClient client = MinecraftClient.getInstance();
            PlayerEntity player = client.player;
            if (player == null) return;
            // The outline belongs to the wand; hide it as soon as the wand is put away.
            if (!player.getMainHandStack().isOf(EditorContent.EDITOR_WAND)
                    && !player.getOffHandStack().isOf(EditorContent.EDITOR_WAND)) {
                return;
            }
            BlockPos a = ClientSelectionState.a();
            BlockPos b = ClientSelectionState.b();
            if (a == null && b == null) return;
            Vec3d camera = context.camera().getPos();
            MatrixStack matrices = context.matrixStack();
            VertexConsumer lines = context.consumers().getBuffer(RenderLayer.getLines());
            if (a != null && b != null) {
                Box box = new Box(
                        Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()),
                        Math.min(a.getZ(), b.getZ()),
                        Math.max(a.getX(), b.getX()) + 1, Math.max(a.getY(), b.getY()) + 1,
                        Math.max(a.getZ(), b.getZ()) + 1).offset(-camera.x, -camera.y, -camera.z);
                WorldRenderer.drawBox(matrices, lines, box, 0.25f, 0.85f, 1.0f, 1.0f);
            }
            for (BlockPos corner : new BlockPos[]{a, b}) {
                if (corner == null) continue;
                Box marker = new Box(corner).offset(-camera.x, -camera.y, -camera.z);
                WorldRenderer.drawBox(matrices, lines, marker, 1.0f, 0.85f, 0.2f, 1.0f);
            }
        });
        WatheUtils.LOGGER.info("Wathe Utils client initialized");
    }
}
