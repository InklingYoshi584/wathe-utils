package online.inklingyoshi.wathe_utils.client.screen;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

/**
 * Asks before a load replaces unsaved editor input. It is a plain {@link Screen}, not a
 * {@link net.minecraft.client.gui.screen.ingame.HandledScreen}, so the editor's screen
 * handler stays open underneath. Confirming returns to the editor before the load packet is
 * sent because the server only accepts editor packets while that screen is current; cancel
 * (and Escape) does the same without sending anything.
 */
public final class LoadConfirmScreen extends Screen {
    private static final int BUTTON_W = 120;
    private static final int BUTTON_H = 20;
    private static final int BUTTON_GAP = 8;

    private final MapEditorScreen editor;
    private final String mapId;

    public LoadConfirmScreen(MapEditorScreen editor, String mapId) {
        super(Text.literal("Discard unsaved changes?"));
        this.editor = editor;
        this.mapId = mapId;
    }

    @Override
    protected void init() {
        int left = width / 2 - BUTTON_W - BUTTON_GAP / 2;
        int right = width / 2 + BUTTON_GAP / 2;
        int buttonY = height / 2 + 12;
        addDrawableChild(ButtonWidget.builder(Text.literal("Discard & load"),
                        button -> editor.sendLoad(mapId))
                .dimensions(left, buttonY, BUTTON_W, BUTTON_H)
                .build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Cancel"), button -> close())
                .dimensions(right, buttonY, BUTTON_W, BUTTON_H)
                .build());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, width, height, 0x99000000);
        context.drawCenteredTextWithShadow(textRenderer, title,
                width / 2, height / 2 - 30, 0xFFFFFFFF);
        String message = textRenderer.trimToWidth(
                "Loading " + mapId + " replaces the current draft.",
                Math.max(40, width - 40));
        context.drawCenteredTextWithShadow(textRenderer, message,
                width / 2, height / 2 - 12, 0xFFB0B0C4);
        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public void close() {
        if (client != null) {
            client.setScreen(editor);
        }
    }
}
