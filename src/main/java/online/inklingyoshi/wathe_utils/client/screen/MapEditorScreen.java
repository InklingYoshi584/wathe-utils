package online.inklingyoshi.wathe_utils.client.screen;

import dev.doctor4t.wathe.api.WatheGameModes;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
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
    private static final int[] ROW_Y = {16, 36, 56, 76, 96};
    private static final int BUTTON_ROW_1 = 114;
    private static final int BUTTON_ROW_2 = 136;
    private static final int GRID_LABEL_Y = 158;
    private static final int STATUS_Y = 226;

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
    private int minPlayers = 2;
    private int maxPlayers = 12;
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
    private TextFieldWidget minBox;
    private TextFieldWidget maxBox;
    private TextFieldWidget timeBox;
    private TextFieldWidget modesBox;
    private TextFieldWidget defaultBox;
    private ButtonWidget staticButton;
    private ButtonWidget playAreaButton;

    public MapEditorScreen(MapEditorScreenHandler handler, PlayerInventory inventory, Text title) {
        super(handler, inventory, title);
        this.backgroundWidth = 340;
        this.backgroundHeight = 240;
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
        nameBox = addField(x + RIGHT_FIELD_X, y + ROW_Y[0], FIELD_W, 128, "Map name", null);
        nameBox.setPlaceholder(Text.literal("My Map"));
        authorBox = addField(x + LEFT_FIELD_X, y + ROW_Y[1], FIELD_W, 64, "Author", null);
        authorBox.setPlaceholder(Text.literal("author"));
        iconBox = addField(x + RIGHT_FIELD_X, y + ROW_Y[1], FIELD_W, 256, "Icon path", null);
        iconBox.setPlaceholder(Text.literal("wathe_utils:textures/gui/map_icons/icon.png"));
        colorBox = addField(x + LEFT_FIELD_X, y + ROW_Y[2], FIELD_W, 7, "Color",
                value -> value.matches("#?[0-9a-fA-F]{0,6}"));
        colorBox.setPlaceholder(Text.literal("#FFFFFF"));
        minBox = addField(x + RIGHT_FIELD_X, y + ROW_Y[2], FIELD_W, 3, "Minimum players",
                value -> value.matches("\\d{0,3}"));
        minBox.setPlaceholder(Text.literal("2"));
        maxBox = addField(x + LEFT_FIELD_X, y + ROW_Y[3], FIELD_W, 3, "Maximum players",
                value -> value.matches("\\d{0,3}"));
        maxBox.setPlaceholder(Text.literal("12"));
        timeBox = addField(x + RIGHT_FIELD_X, y + ROW_Y[3], FIELD_W, 8, "Time of day",
                value -> value.matches("-?\\d{0,6}"));
        timeBox.setPlaceholder(Text.literal("-1 = keep"));
        modesBox = addField(x + LEFT_FIELD_X, y + ROW_Y[4], FIELD_W, 1024, "Modes",
                null);
        modesBox.setPlaceholder(Text.literal("wathe:murder,wathe:discovery"));
        defaultBox = addField(x + RIGHT_FIELD_X, y + ROW_Y[4], FIELD_W, 128, "Default mode",
                null);
        defaultBox.setPlaceholder(Text.literal("wathe:murder"));

        staticButton = ButtonWidget.builder(staticText(), button -> {
            isStatic = !isStatic;
            button.setMessage(staticText());
        }).dimensions(x + 10, y + BUTTON_ROW_1, 100, 20).build();
        playAreaButton = ButtonWidget.builder(playAreaText(), button -> {
            playAreaFromSelection = !playAreaFromSelection;
            button.setMessage(playAreaText());
        }).dimensions(x + 116, y + BUTTON_ROW_1, 112, 20).build();
        addDrawableChild(staticButton);
        addDrawableChild(playAreaButton);
        addDrawableChild(ButtonWidget.builder(Text.literal("Copy held item"), button -> copyHeldItem())
                .dimensions(x + 234, y + BUTTON_ROW_1, 96, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Arrival = my pos"), button -> {
            ClientPlayerEntity player = client == null ? null : client.player;
            if (player != null) {
                arrival = player.getBlockPos();
                setStatus("Arrival set to " + format(arrival) + ".", true);
            }
        }).dimensions(x + 10, y + BUTTON_ROW_2, 100, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Spectator = my pos"), button -> {
            ClientPlayerEntity player = client == null ? null : client.player;
            if (player != null) {
                spectator = player.getBlockPos();
                setStatus("Spectator set to " + format(spectator) + ".", true);
            }
        }).dimensions(x + 116, y + BUTTON_ROW_2, 112, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Save map"), button -> save())
                .dimensions(x + 234, y + BUTTON_ROW_2, 96, 20).build());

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
        modesCsv = modesBox.getText();
        defaultMode = defaultBox.getText();
        Integer min = parseInt(minBox.getText());
        Integer max = parseInt(maxBox.getText());
        Integer time = parseInt(timeBox.getText());
        if (min != null) minPlayers = min;
        if (max != null) maxPlayers = max;
        if (time != null) timeOfDay = time;
    }

    private void applyToWidgets() {
        if (idBox == null) return;
        idBox.setText(mapId);
        nameBox.setText(mapName);
        authorBox.setText(author);
        iconBox.setText(iconPath);
        colorBox.setText(colorHex);
        minBox.setText(Integer.toString(minPlayers));
        maxBox.setText(Integer.toString(maxPlayers));
        timeBox.setText(Integer.toString(timeOfDay));
        modesBox.setText(modesCsv);
        defaultBox.setText(defaultMode);
        if (staticButton != null) staticButton.setMessage(staticText());
        if (playAreaButton != null) playAreaButton.setMessage(playAreaText());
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
        minPlayers = state.minPlayers() > 0 ? state.minPlayers() : 2;
        maxPlayers = state.maxPlayers() > 0 ? state.maxPlayers() : 12;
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
        Integer min = parseInt(minBox.getText());
        Integer max = parseInt(maxBox.getText());
        Integer time = parseInt(timeBox.getText());
        Integer color = parseColor(colorBox.getText());
        if (min == null || max == null || time == null) {
            setStatus("Minimum, maximum and time must be whole numbers.", false);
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
                min, max, time, modesCsv, defaultMode);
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
        drawLabel(context, "Min", RIGHT_LABEL_X, ROW_Y[2]);
        drawLabel(context, "Max", LEFT_LABEL_X, ROW_Y[3]);
        drawLabel(context, "Time", RIGHT_LABEL_X, ROW_Y[3]);
        drawLabel(context, "Modes", LEFT_LABEL_X, ROW_Y[4]);
        drawLabel(context, "Default", RIGHT_LABEL_X, ROW_Y[4]);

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
