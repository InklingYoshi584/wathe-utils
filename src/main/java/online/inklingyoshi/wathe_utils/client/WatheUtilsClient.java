package online.inklingyoshi.wathe_utils.client;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import org.joml.Matrix4f;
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
import java.util.List;
import online.inklingyoshi.wathe_utils.EditorContent;
import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.client.screen.MapEditorScreen;
import online.inklingyoshi.wathe_utils.client.ui.MapCardRenderer;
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
        LobbyClientNetwork.register();
        LobbyHudRenderer.register();
        ReadyItemClient.register();
        HandledScreens.register(EditorContent.MAP_EDITOR_SCREEN_HANDLER, MapEditorScreen::new);
        ItemTooltipCallback.EVENT.register((stack, context, tooltipType, lines) -> {
            if (stack.isOf(EditorContent.EDITOR_WAND)) {
                // One component per line: a newline inside a single text is rendered as a
                // control glyph in tooltips, it does not break the line.
                String mode = ClientAnchorsState.mode();
                if (!mode.equals("arrival")) {
                    mode = "selection";
                }
                lines.add(Text.translatable("item.wathe_utils.editor_wand.mode." + mode)
                        .formatted(Formatting.GRAY));
                lines.add(Text.translatable("item.wathe_utils.editor_wand.hint." + mode)
                        .formatted(Formatting.GRAY));
                lines.add(Text.literal("Sneak-right-click: cycle mode")
                        .formatted(Formatting.GRAY));
                lines.add(Text.literal("Sneak-right-click the Map Editor block to open it")
                        .formatted(Formatting.GRAY));
            } else if (stack.isOf(EditorContent.MAP_EDITOR_ITEM)) {
                lines.add(Text.translatable("block.wathe_utils.map_editor.tooltip")
                        .formatted(Formatting.GRAY));
            }
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            LobbyClientState.clear();
            ClientSelectionState.clear();
            ClientAnchorsState.clear();
            MapVisualsCache.clear();
            MapCardRenderer.clear();
        });
        // AFTER_ENTITIES: the vertex consumers still accept quads here. AFTER_TRANSLUCENT
        // is too late, its buffered geometry has already been drawn.
        WorldRenderEvents.AFTER_ENTITIES.register(context -> {
            MinecraftClient client = MinecraftClient.getInstance();
            PlayerEntity player = client.player;
            if (player == null) return;
            // The armed paste preview is independent of the wand: the player has put the wand
            // away and is walking back to the editor block, and the footprint must stay
            // visible. Selection and arrival markers still belong to the wand.
            BlockPos previewMin = ClientSelectionState.pastePreviewMin();
            BlockPos previewMax = ClientSelectionState.pastePreviewMax();
            boolean preview = previewMin != null && previewMax != null;
            boolean holdingWand = player.getMainHandStack().isOf(EditorContent.EDITOR_WAND)
                    || player.getOffHandStack().isOf(EditorContent.EDITOR_WAND);
            if (!preview && !holdingWand) return;
            Vec3d camera = context.camera().getPos();
            MatrixStack matrices = context.matrixStack();
            BlockPos a = holdingWand ? ClientSelectionState.a() : null;
            BlockPos b = holdingWand ? ClientSelectionState.b() : null;
            List<BlockPos> arrivals = holdingWand ? ClientAnchorsState.arrivals() : List.of();

            // Draw every fill first, then the wireframes: fetching a buffer for another layer
            // ends the current builder, so the two layers cannot be interleaved.
            VertexConsumer filled = context.consumers().getBuffer(RenderLayer.getDebugQuads());
            if (preview) {
                fillBox(filled, matrices,
                        inclusiveBox(previewMin, previewMax).offset(-camera.x, -camera.y, -camera.z),
                        0.3f, 1.0f, 0.5f, 0.16f);
            }
            if (a != null && b != null) {
                fillBox(filled, matrices,
                        inclusiveBox(a, b).offset(-camera.x, -camera.y, -camera.z),
                        0.25f, 0.85f, 1.0f, 0.16f);
            }
            for (BlockPos arrival : arrivals) {
                fillBox(filled, matrices,
                        new Box(arrival).expand(0.05).offset(-camera.x, -camera.y, -camera.z),
                        0.25f, 1.0f, 0.45f, 0.3f);
            }

            VertexConsumer lines = context.consumers().getBuffer(RenderLayer.getLines());
            if (preview) {
                WorldRenderer.drawBox(matrices, lines,
                        inclusiveBox(previewMin, previewMax).offset(-camera.x, -camera.y, -camera.z),
                        0.3f, 1.0f, 0.5f, 1.0f);
            }
            if (a != null && b != null) {
                WorldRenderer.drawBox(matrices, lines,
                        inclusiveBox(a, b).offset(-camera.x, -camera.y, -camera.z),
                        0.25f, 0.85f, 1.0f, 1.0f);
            }
            for (BlockPos corner : new BlockPos[]{a, b}) {
                if (corner == null) continue;
                Box marker = new Box(corner).offset(-camera.x, -camera.y, -camera.z);
                WorldRenderer.drawBox(matrices, lines, marker, 1.0f, 0.85f, 0.2f, 1.0f);
            }
            for (BlockPos arrival : arrivals) {
                Box marker = new Box(arrival).expand(0.05).offset(-camera.x, -camera.y, -camera.z);
                WorldRenderer.drawBox(matrices, lines, marker, 0.3f, 1.0f, 0.5f, 1.0f);
            }
        });
        WatheUtils.LOGGER.info("Wathe Utils client initialized");
    }

    /** The world-space box covering both inclusive corner blocks entirely. */
    private static Box inclusiveBox(BlockPos a, BlockPos b) {
        return new Box(
                Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()),
                Math.min(a.getZ(), b.getZ()),
                Math.max(a.getX(), b.getX()) + 1, Math.max(a.getY(), b.getY()) + 1,
                Math.max(a.getZ(), b.getZ()) + 1);
    }

    /**
     * Emits the six faces of a camera-relative box into the debug-quads consumer. That layer
     * draws quads with culling off, so a single winding shows the fill from both sides.
     */
    private static void fillBox(VertexConsumer vertices, MatrixStack matrices, Box box,
                                float r, float g, float b, float alpha) {
        Matrix4f matrix = matrices.peek().getPositionMatrix();
        float x1 = (float) box.minX;
        float y1 = (float) box.minY;
        float z1 = (float) box.minZ;
        float x2 = (float) box.maxX;
        float y2 = (float) box.maxY;
        float z2 = (float) box.maxZ;
        quad(vertices, matrix, x1, y1, z1, x2, y1, z1, x2, y1, z2, x1, y1, z2, r, g, b, alpha);
        quad(vertices, matrix, x1, y2, z1, x1, y2, z2, x2, y2, z2, x2, y2, z1, r, g, b, alpha);
        quad(vertices, matrix, x1, y1, z1, x1, y2, z1, x2, y2, z1, x2, y1, z1, r, g, b, alpha);
        quad(vertices, matrix, x1, y1, z2, x2, y1, z2, x2, y2, z2, x1, y2, z2, r, g, b, alpha);
        quad(vertices, matrix, x1, y1, z1, x1, y1, z2, x1, y2, z2, x1, y2, z1, r, g, b, alpha);
        quad(vertices, matrix, x2, y1, z1, x2, y2, z1, x2, y2, z2, x2, y1, z2, r, g, b, alpha);
    }

    private static void quad(VertexConsumer vertices, Matrix4f matrix,
                             float x1, float y1, float z1, float x2, float y2, float z2,
                             float x3, float y3, float z3, float x4, float y4, float z4,
                             float r, float g, float b, float alpha) {
        vertices.vertex(matrix, x1, y1, z1).color(r, g, b, alpha);
        vertices.vertex(matrix, x2, y2, z2).color(r, g, b, alpha);
        vertices.vertex(matrix, x3, y3, z3).color(r, g, b, alpha);
        vertices.vertex(matrix, x4, y4, z4).color(r, g, b, alpha);
    }
}
