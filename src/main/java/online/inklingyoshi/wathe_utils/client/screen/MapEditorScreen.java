package online.inklingyoshi.wathe_utils.client.screen;

import dev.doctor4t.wathe.api.WatheGameModes;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.client.EditorClientState;
import online.inklingyoshi.wathe_utils.network.MapEditorState;
import online.inklingyoshi.wathe_utils.network.RequestEditorStateC2SPayload;
import online.inklingyoshi.wathe_utils.network.SaveEditorC2SPayload;
import online.inklingyoshi.wathe_utils.screen.MapEditorScreenHandler;

import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * One-page editor for a placed save block. Fields edit the block entity draft; Save sends
 * the draft to the server, which validates, captures and writes the map.
 */
public final class MapEditorScreen extends HandledScreen<MapEditorScreenHandler> {
    private static final String DEFAULT_MODES = WatheGameModes.MURDER_ID + ","
            + WatheGameModes.DISCOVERY_ID + "," + WatheGameModes.LOOSE_ENDS_ID;
    private static final String DEFAULT_MODE = WatheGameModes.MURDER_ID.toString();

    private static final int FIELD_H = 16;
    private static final int FIELD_W = 96;
    private static final int LEFT_LABEL_X = 10;
    private static final int LEFT_FIELD_X = 58;
    private static final int RIGHT_LABEL_X = 168;
    private static final int RIGHT_FIELD_X = 216;
    private static final int[] ROW_Y = {16, 36, 56, 76};
    private static final int BUTTON_ROW_1 = 96;
    private static final int BUTTON_ROW_2 = 118;
    private static final int GRID_LABEL_Y = 140;
    private static final int STATUS_Y = 206;

    private String mapId = "";
    private String mapName = "";
    private String author = "";
    private String iconPath = "";
    private String colorHex = "#FFFFFF";
    private String modesCsv = DEFAULT_MODES;
    private String defaultMode = DEFAULT_MODE;
    private boolean isStatic;
    private boolean playAreaFromSelection = true;
    private BlockPos arrival;
    private BlockPos spectator;
    private int minPlayers = 1;
    private int maxPlayers = 24;
    private int timeOfDay = -1;

    private List<String> problems = List.of();
    private String status = "Loading editor state...";
    private boolean statusSuccess = true;
    private boolean requestedState;

    private TextFieldWidget idBox;
    private TextFieldWidget nameBox;
    private TextFieldWidget authorBox;
    private TextFieldWidget iconBox;
    private TextFieldWidget colorBox;
    private TextFieldWidget timeBox;
    private PlayerRangeSlider playersSlider;
    private ButtonWidget staticButton;
    private ButtonWidget playAreaButton;

    public MapEditorScreen(MapEditorScreenHandler handler, PlayerInventory inventory, Text title) {
        super(handler, inventory, title);
        this.backgroundWidth = 340;
        this.backgroundHeight = 224;
        MapEditorState cached = EditorClientState.get(handler.pos());
        if (cached != null) {
            applyState(cached);
        }
    }

    @Override
    protected void init() {
        captureFields();
        super.init();

        idBox = addField(x + LEFT_FIELD_X, y + ROW_Y[0], FIELD_W, 128, "Map id", null);
        idBox.setPlaceholder(Text.literal("map_id"));
        idBox.setTooltip(Tooltip.of(Text.literal("Unique id: letters, digits and _ only.")));
        nameBox = addField(x + RIGHT_FIELD_X, y + ROW_Y[0], FIELD_W, 128, "Map name", null);
        nameBox.setPlaceholder(Text.literal("My Map"));
        nameBox.setTooltip(Tooltip.of(Text.literal("Name shown in the map list.")));
        authorBox = addField(x + LEFT_FIELD_X, y + ROW_Y[1], FIELD_W, 64, "Author", null);
        authorBox.setPlaceholder(Text.literal("author"));
        authorBox.setTooltip(Tooltip.of(Text.literal("Map author.")));
        iconBox = addField(x + RIGHT_FIELD_X, y + ROW_Y[1], FIELD_W, 256, "Icon path", null);
        iconBox.setPlaceholder(Text.literal("wathe_utils:textures/gui/map_icons/icon.png"));
        iconBox.setTooltip(Tooltip.of(Text.literal(
                "Optional 64x64 PNG shipped by a resource pack; empty means no icon.")));
        colorBox = addField(x + LEFT_FIELD_X, y + ROW_Y[2], FIELD_W, 7, "Color",
                value -> value.matches("#?[0-9a-fA-F]{0,6}"));
        colorBox.setPlaceholder(Text.literal("#FFFFFF"));
        colorBox.setTooltip(Tooltip.of(Text.literal("Map list color, #RRGGBB.")));
        timeBox = addField(x + RIGHT_FIELD_X, y + ROW_Y[2], FIELD_W, 8, "Time of day",
                value -> value.matches("-?\\d{0,6}"));
        timeBox.setPlaceholder(Text.literal("-1 = keep"));
        timeBox.setTooltip(Tooltip.of(Text.literal(
                "Time of day in ticks (0-24000). -1 keeps the lobby time.")));
        playersSlider = new PlayerRangeSlider(x + LEFT_FIELD_X, y + ROW_Y[3], FIELD_W, FIELD_H,
                1, 24, minPlayers, maxPlayers);
        playersSlider.setTooltip(Tooltip.of(Text.literal(
                "Recommended player range for this map.")));
        addDrawableChild(playersSlider);

        staticButton = ButtonWidget.builder(staticText(), button -> {
            isStatic = !isStatic;
            button.setMessage(staticText());
        }).dimensions(x + 10, y + BUTTON_ROW_1, 100, 20)
                .tooltip(Tooltip.of(Text.literal("Static maps are already built; nothing is pasted.")))
                .build();
        playAreaButton = ButtonWidget.builder(playAreaText(), button -> {
            playAreaFromSelection = !playAreaFromSelection;
            button.setMessage(playAreaText());
        }).dimensions(x + 116, y + BUTTON_ROW_1, 112, 20)
                .tooltip(Tooltip.of(Text.literal("Use the wand selection as the play area.")))
                .build();
        addDrawableChild(staticButton);
        addDrawableChild(playAreaButton);
        addDrawableChild(ButtonWidget.builder(Text.literal("Copy held item"), button -> copyHeldItem())
                .dimensions(x + 234, y + BUTTON_ROW_1, 96, 20)
                .tooltip(Tooltip.of(Text.literal("Copy your held item into the first empty table slot.")))
                .build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Arrival = my pos"), button -> {
            ClientPlayerEntity player = client == null ? null : client.player;
            if (player != null) {
                arrival = player.getBlockPos();
                setStatus("Arrival set to " + format(arrival) + ".", true);
            }
        }).dimensions(x + 10, y + BUTTON_ROW_2, 100, 20)
                .tooltip(Tooltip.of(Text.literal("Participants are placed here when a round starts.")))
                .build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Spectator = my pos"), button -> {
            ClientPlayerEntity player = client == null ? null : client.player;
            if (player != null) {
                spectator = player.getBlockPos();
                setStatus("Spectator set to " + format(spectator) + ".", true);
            }
        }).dimensions(x + 116, y + BUTTON_ROW_2, 112, 20)
                .tooltip(Tooltip.of(Text.literal("Spectators spawn here.")))
                .build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Save map"), button -> save())
                .dimensions(x + 234, y + BUTTON_ROW_2, 96, 20)
                .tooltip(Tooltip.of(Text.literal("Validate the draft and write the map file.")))
                .build());

        applyToWidgets();

        if (EditorClientState.get(handler.pos()) == null && !requestedState) {
            requestedState = true;
            if (ClientPlayNetworking.canSend(RequestEditorStateC2SPayload.ID)) {
                ClientPlayNetworking.send(new RequestEditorStateC2SPayload(handler.pos()));
            } else {
                setStatus("The server does not support the editor.", false);
            }
        }
    }

    private TextFieldWidget addField(int xPos, int yPos, int width, int maxLength,
                                     String narration, Predicate<String> predicate) {
        TextFieldWidget box = new TextFieldWidget(textRenderer, xPos, yPos, width, FIELD_H,
                Text.literal(narration));
        box.setMaxLength(maxLength);
        if (predicate != null) box.setTextPredicate(predicate);
        addDrawableChild(box);
        return box;
    }

    private void captureFields() {
        if (idBox == null) return;
        mapId = idBox.getText();
        mapName = nameBox.getText();
        author = authorBox.getText();
        iconPath = iconBox.getText();
        colorHex = colorBox.getText();
        Integer time = parseInt(timeBox.getText());
        if (time != null) timeOfDay = time;
    }

    private void applyToWidgets() {
        if (idBox == null) return;
        idBox.setText(mapId);
        nameBox.setText(mapName);
        authorBox.setText(author);
        iconBox.setText(iconPath);
        colorBox.setText(colorHex);
        timeBox.setText(Integer.toString(timeOfDay));
        if (playersSlider != null) {
            playersSlider.setRange(minPlayers, maxPlayers);
        }
        if (staticButton != null) staticButton.setMessage(staticText());
        if (playAreaButton != null) playAreaButton.setMessage(playAreaText());
    }

    /** Two-handle slider that selects a player range, e.g. 4-10. */
    private static final class PlayerRangeSlider extends ClickableWidget {
        private final int min;
        private final int max;
        private int low;
        private int high;
        private int dragging;

        private PlayerRangeSlider(int xPos, int yPos, int width, int height,
                                  int min, int max, int low, int high) {
            super(xPos, yPos, width, height, Text.empty());
            this.min = min;
            this.max = max;
            this.low = Math.max(min, Math.min(max, low));
            this.high = Math.min(max, Math.max(this.low, high));
            updateRangeMessage();
        }

        private int low() {
            return low;
        }

        private int high() {
            return high;
        }

        private void setRange(int lowValue, int highValue) {
            low = Math.max(min, Math.min(max, lowValue));
            high = Math.min(max, Math.max(low, highValue));
            updateRangeMessage();
        }

        private int valueAt(double mouseX) {
            double t = (mouseX - getX()) / Math.max(1.0, getWidth());
            t = Math.max(0.0, Math.min(1.0, t));
            return min + (int) Math.round(t * (max - min));
        }

        private int handleX(int value) {
            double t = (value - min) / (double) (max - min);
            return getX() + (int) Math.round(t * getWidth());
        }

        private void updateRangeMessage() {
            // The top of the range means "this many or more"; the saved value stays capped.
            String highText = high >= max ? max + "+" : Integer.toString(high);
            setMessage(Text.literal(low + "-" + highText));
        }

        @Override
        public void onClick(double mouseX, double mouseY) {
            int value = valueAt(mouseX);
            if (Math.abs(value - low) <= Math.abs(value - high)) {
                dragging = -1;
                low = Math.min(high, Math.max(min, value));
            } else {
                dragging = 1;
                high = Math.max(low, Math.min(max, value));
            }
            updateRangeMessage();
        }

        @Override
        public void onDrag(double mouseX, double mouseY, double deltaX, double deltaY) {
            int value = valueAt(mouseX);
            if (dragging < 0) {
                low = Math.min(high, Math.max(min, value));
            } else if (dragging > 0) {
                high = Math.max(low, Math.min(max, value));
            }
            updateRangeMessage();
        }

        @Override
        public void onRelease(double mouseX, double mouseY) {
            dragging = 0;
        }

        @Override
        protected void appendClickableNarrations(NarrationMessageBuilder builder) {
            appendDefaultNarrations(builder);
        }

        @Override
        protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
            context.fill(getX(), getY() + 7, getX() + getWidth(), getY() + 9, 0xFF373737);
            int lowX = handleX(low);
            int highX = handleX(high);
            context.fill(lowX, getY() + 5, highX, getY() + 11, 0xFF8B8B8B);
            context.fill(lowX - 2, getY() + 3, lowX + 2, getY() + 13, 0xFFFFFFFF);
            context.fill(highX - 2, getY() + 3, highX + 2, getY() + 13, 0xFFFFFFFF);
            context.drawText(MinecraftClient.getInstance().textRenderer, getMessage(),
                    getX() + getWidth() + 4, getY() + (getHeight() - 8) / 2, 0xFFFFFF, false);
        }
    }

    public void applyState(MapEditorState state) {
        mapId = state.mapId();
        mapName = state.mapName();
        author = state.author();
        iconPath = state.iconPath();
        colorHex = String.format(Locale.ROOT, "#%06X", state.color() & 0xFFFFFF);
        isStatic = state.isStatic();
        arrival = state.arrival();
        spectator = state.spectator();
        playAreaFromSelection = state.playAreaFromSelection();
        minPlayers = Math.max(1, Math.min(24, state.minPlayers() > 0 ? state.minPlayers() : 1));
        maxPlayers = Math.max(minPlayers, Math.min(24, state.maxPlayers() > 0 ? state.maxPlayers() : 24));
        timeOfDay = state.timeOfDay();
        modesCsv = state.modesCsv().isBlank() ? DEFAULT_MODES : state.modesCsv();
        defaultMode = state.defaultMode().isBlank() ? DEFAULT_MODE : state.defaultMode();
        requestedState = true;
        applyToWidgets();
        if (status.equals("Loading editor state...")) {
            setStatus("Loaded editor state.", true);
        }
    }

    public void showResult(boolean success, List<String> problems, String savedMapId) {
        this.problems = List.copyOf(problems);
        if (success) {
            setStatus(savedMapId == null || savedMapId.isBlank()
                    ? "Saved map." : "Saved map " + savedMapId + ".", true);
        } else {
            setStatus("Save failed.", false);
        }
    }

    private void save() {
        captureFields();
        Integer time = parseInt(timeBox.getText());
        Integer color = parseColor(colorBox.getText());
        if (time == null) {
            setStatus("Time must be a whole number.", false);
            return;
        }
        if (time < -1) {
            setStatus("Time of day must be -1 (keep) or at least 0.", false);
            return;
        }
        if (color == null) {
            setStatus("Color must be a six-digit hex value.", false);
            return;
        }
        if (!ClientPlayNetworking.canSend(SaveEditorC2SPayload.ID)) {
            setStatus("The server does not support editor saving.", false);
            return;
        }
        // Fresh blocks have no anchors yet; default them to where the author stands so a
        // first save does not fail validation for a field the screen never asked for.
        ClientPlayerEntity player = client == null ? null : client.player;
        BlockPos arrival = this.arrival;
        BlockPos spectator = this.spectator;
        if (player != null) {
            if (arrival == null) arrival = player.getBlockPos();
            if (spectator == null) spectator = player.getBlockPos();
        }
        MapEditorState state = new MapEditorState(
                mapId, mapName, author, iconPath, color, isStatic,
                arrival, spectator, playAreaFromSelection,
                playersSlider.low(), playersSlider.high(), time, modesCsv, defaultMode);
        ClientPlayNetworking.send(new SaveEditorC2SPayload(handler.pos(), state));
        setStatus("Saving...", true);
    }

    private void copyHeldItem() {
        ClientPlayerEntity player = client == null ? null : client.player;
        if (player == null) return;
        if (!player.isCreative()) {
            setStatus("Creative mode is required to copy items.", false);
            return;
        }
        if (client.interactionManager == null) return;
        client.interactionManager.clickButton(handler.syncId, MapEditorScreenHandler.BUTTON_COPY_HELD);
        setStatus("Copying the held item into the first empty table slot...", true);
    }

    private void setStatus(String status, boolean success) {
        this.status = status;
        this.statusSuccess = success;
        this.problems = List.of();
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(textRenderer, "Map Editor",
                x + backgroundWidth / 2, y + 6, 0x404040);

        drawLabel(context, "Id", LEFT_LABEL_X, ROW_Y[0]);
        drawLabel(context, "Name", RIGHT_LABEL_X, ROW_Y[0]);
        drawLabel(context, "Author", LEFT_LABEL_X, ROW_Y[1]);
        drawLabel(context, "Icon", RIGHT_LABEL_X, ROW_Y[1]);
        drawLabel(context, "Color", LEFT_LABEL_X, ROW_Y[2]);
        drawLabel(context, "Time", RIGHT_LABEL_X, ROW_Y[2]);
        drawLabel(context, "Players", LEFT_LABEL_X, ROW_Y[3]);

        context.drawText(textRenderer, "Item table (read-only; use Copy held item)",
                x + 10, y + GRID_LABEL_Y, 0x404040, false);
        context.drawText(textRenderer, status, x + 10, y + STATUS_Y,
                statusSuccess ? 0x006400 : 0xAA0000, false);
        int shown = Math.min(problems.size(), 2);
        for (int i = 0; i < shown; i++) {
            context.drawText(textRenderer, "- " + problems.get(i),
                    x + 10, y + STATUS_Y + 10 + i * 10, 0xAA0000, false);
        }
        if (problems.size() > shown) {
            context.drawText(textRenderer, "... " + (problems.size() - shown) + " more (see chat)",
                    x + 10, y + STATUS_Y + 10 + shown * 10, 0xAA0000, false);
        }
    }

    private void drawLabel(DrawContext context, String label, int labelX, int rowY) {
        context.drawText(textRenderer, label, x + labelX, y + rowY + 4, 0x404040, false);
    }

    @Override
    protected void drawBackground(DrawContext context, float delta, int mouseX, int mouseY) {
        context.fill(x, y, x + backgroundWidth, y + backgroundHeight, 0xFFC6C6C6);
        context.drawBorder(x, y, backgroundWidth, backgroundHeight, 0xFF373737);
        // HandledScreen does not draw slot backgrounds; vanilla containers carry them in
        // their texture. This screen has none, so the empty table needs its own frames.
        for (int row = 0; row < MapEditorScreenHandler.GRID_ROWS; row++) {
            for (int column = 0; column < MapEditorScreenHandler.GRID_COLUMNS; column++) {
                int sx = x + MapEditorScreenHandler.GRID_X + column * MapEditorScreenHandler.SLOT_SIZE;
                int sy = y + MapEditorScreenHandler.GRID_Y + row * MapEditorScreenHandler.SLOT_SIZE;
                context.fill(sx, sy, sx + 18, sy + 18, 0xFF8B8B8B);
                context.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0xFF5E5E5E);
            }
        }
    }

    @Override
    protected void drawForeground(DrawContext context, int mouseX, int mouseY) {
        // HandledScreen would draw the player-inventory title here; this screen has no
        // player slots, so all labels are drawn in render() instead.
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (client != null && getFocused() instanceof TextFieldWidget
                && client.options.inventoryKey.matchesKey(keyCode, scanCode)) {
            // Typing the inventory key into a field must not close the screen.
            return false;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void close() {
        EditorClientState.clear(handler.pos());
        super.close();
    }

    @Override
    public void removed() {
        EditorClientState.clear(handler.pos());
        super.removed();
    }

    public BlockPos pos() {
        return handler.pos();
    }

    private Text staticText() {
        return Text.literal("Static: " + (isStatic ? "ON" : "OFF"));
    }

    private Text playAreaText() {
        return Text.literal("Play area: " + (playAreaFromSelection ? "selection" : "custom"));
    }

    private static Integer parseInt(String raw) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Integer parseColor(String raw) {
        String value = raw.trim();
        if (value.startsWith("#")) value = value.substring(1);
        if (value.length() != 6) return null;
        try {
            return Integer.parseInt(value, 16);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String format(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }
}
