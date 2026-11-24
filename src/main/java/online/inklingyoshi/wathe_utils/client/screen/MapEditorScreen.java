package online.inklingyoshi.wathe_utils.client.screen;

import dev.doctor4t.wathe.api.WatheGameModes;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.screen.slot.Slot;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.client.EditorClientState;
import online.inklingyoshi.wathe_utils.map.MapDefinition;
import online.inklingyoshi.wathe_utils.network.MapEditorState;
import online.inklingyoshi.wathe_utils.network.RequestEditorStateC2SPayload;
import online.inklingyoshi.wathe_utils.network.SaveDraftC2SPayload;
import online.inklingyoshi.wathe_utils.network.SaveEditorC2SPayload;
import online.inklingyoshi.wathe_utils.network.ScanRoomsC2SPayload;
import online.inklingyoshi.wathe_utils.screen.MapEditorScreenHandler;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;

/**
 * Tabbed editor for a placed save block. The Map, Players and Rooms tabs edit the draft
 * fields; the Items tab exposes the four role item lists and the player's real inventory
 * with vanilla drag/drop. Save is always available at the bottom and is the only path
 * that validates and writes a map file; closing the screen only saves the draft to the
 * block entity.
 */
public final class MapEditorScreen extends HandledScreen<MapEditorScreenHandler> {
    private static final String DEFAULT_MODES = WatheGameModes.MURDER_ID + ","
            + WatheGameModes.DISCOVERY_ID + "," + WatheGameModes.LOOSE_ENDS_ID;
    private static final String DEFAULT_MODE = WatheGameModes.MURDER_ID.toString();

    private enum Tab {
        MAP("Map"),
        PLAYERS("Players"),
        ROOMS("Rooms"),
        ITEMS("Items");

        private final String label;

        Tab(String label) {
            this.label = label;
        }
    }

    private static final Tab[] TABS = Tab.values();
    private static final String[] ROLE_LABELS = {"All", "Civ", "Vigi", "Killer"};

    private static final int TITLE_Y = 5;
    private static final int TAB_X = 8;
    private static final int TAB_Y = 18;
    private static final int TAB_W = 80;
    private static final int TAB_H = 18;
    private static final int TAB_GAP = 2;
    private static final int SEPARATOR_Y = TAB_Y + TAB_H;
    private static final int ROLE_LABEL_Y = SEPARATOR_Y + 1;

    private static final int FIELD_H = 16;
    private static final int FIELD_W = 96;
    private static final int LEFT_LABEL_X = 10;
    private static final int LEFT_FIELD_X = 58;
    private static final int RIGHT_LABEL_X = 168;
    private static final int RIGHT_FIELD_X = 216;
    private static final int MAP_ROW_Y = 48;
    private static final int MAP_ROW_PITCH = 24;
    private static final int MAP_HINT_Y = 124;

    private static final int PLAYER_BUTTON_ROW_1 = 80;
    private static final int PLAYER_BUTTON_ROW_2 = 108;

    private static final int ROOM_ROWS = 6;
    private static final int ROOM_ROW_Y = 42;
    private static final int ROOM_ROW_PITCH = 16;
    private static final int ROOM_MORE_Y = 140;
    private static final int ROOM_FIELD_Y = 162;
    private static final int ROOM_BUTTON_Y = 160;

    private static final int SAVE_X = 10;
    private static final int SAVE_Y = 194;
    private static final int SAVE_W = 72;
    private static final int SAVE_H = 20;
    private static final int COPY_X = 10;
    private static final int COPY_Y = 142;

    private static final int ITEM_STATUS_X = 256;
    private static final int ITEM_STATUS_Y = 142;
    private static final int PAGE_STATUS_X = 90;
    private static final int PAGE_STATUS_Y = 194;

    private Tab activeTab = Tab.MAP;

    private String mapId = "";
    private String mapName = "";
    private String author = "";
    private String iconPath = "";
    private String colorHex = "#FFFFFF";
    private String modesCsv = DEFAULT_MODES;
    private String defaultMode = DEFAULT_MODE;
    private int color = 0xFFFFFF;
    private int textColor = MapDefinition.DEFAULT_TEXT_COLOR;
    private int fallbackColor = MapDefinition.DEFAULT_FALLBACK_COLOR;
    private String blurhash = "";
    private byte[] iconBytes = new byte[0];
    private byte[] backgroundBytes = new byte[0];
    private boolean isStatic;
    private boolean playAreaFromSelection = true;
    private BlockPos arrival;
    private BlockPos spectator;
    private int minPlayers = 1;
    private int maxPlayers = 24;
    private int timeOfDay = -1;
    private List<String> rooms = List.of();
    private String roomDraft = "";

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
    private ButtonWidget arrivalButton;
    private ButtonWidget spectatorButton;

    private TextFieldWidget roomField;
    private ButtonWidget addRoomButton;
    private ButtonWidget scanRoomsButton;
    private ButtonWidget clearRoomsButton;
    private final ButtonWidget[] removeRoomButtons = new ButtonWidget[ROOM_ROWS];

    private ButtonWidget copyHeldButton;
    private ButtonWidget saveButton;
    private final List<ButtonWidget> tabButtons = new ArrayList<>();

    public MapEditorScreen(MapEditorScreenHandler handler, PlayerInventory inventory, Text title) {
        super(handler, inventory, title);
        this.backgroundWidth = 340;
        this.backgroundHeight = 224;
        MapEditorState cached = EditorClientState.get(handler.pos());
        if (cached != null) {
            applyState(cached);
        }
    }

    public BlockPos pos() {
        return handler.pos();
    }

    @Override
    protected void init() {
        captureFields();
        super.init();

        tabButtons.clear();
        for (int i = 0; i < TABS.length; i++) {
            Tab tab = TABS[i];
            ButtonWidget button = ButtonWidget.builder(tabText(tab), pressed -> selectTab(tab))
                    .dimensions(x + TAB_X + i * (TAB_W + TAB_GAP), y + TAB_Y, TAB_W, TAB_H)
                    .build();
            tabButtons.add(button);
            addDrawableChild(button);
        }

        createMapWidgets();
        createPlayerWidgets();
        createRoomWidgets();
        createItemWidgets();
        createSaveWidget();

        applyToWidgets();
        updateTabVisibility();

        if (EditorClientState.get(handler.pos()) == null && !requestedState) {
            requestedState = true;
            if (ClientPlayNetworking.canSend(RequestEditorStateC2SPayload.ID)) {
                ClientPlayNetworking.send(new RequestEditorStateC2SPayload(handler.pos()));
            } else {
                setStatus("The server does not support the editor.", false);
            }
        }
    }

    private void createMapWidgets() {
        idBox = addField(x + LEFT_FIELD_X, y + MAP_ROW_Y, FIELD_W, 128, "Map id", null);
        idBox.setPlaceholder(Text.literal("map_id"));
        idBox.setTooltip(Tooltip.of(Text.literal("Unique id: lowercase letters, digits, _ and - only.")));
        nameBox = addField(x + RIGHT_FIELD_X, y + MAP_ROW_Y, FIELD_W, 128, "Map name", null);
        nameBox.setPlaceholder(Text.literal("My Map"));
        nameBox.setTooltip(Tooltip.of(Text.literal("Name shown in the map list.")));
        authorBox = addField(x + LEFT_FIELD_X, y + MAP_ROW_Y + MAP_ROW_PITCH, FIELD_W, 64,
                "Author", null);
        authorBox.setPlaceholder(Text.literal("author"));
        authorBox.setTooltip(Tooltip.of(Text.literal("Map author.")));
        iconBox = addField(x + RIGHT_FIELD_X, y + MAP_ROW_Y + MAP_ROW_PITCH, FIELD_W, 256,
                "Icon path", null);
        iconBox.setPlaceholder(Text.literal("wathe_utils:textures/gui/map_icons/icon.png"));
        iconBox.setTooltip(Tooltip.of(Text.literal(
                "Optional PNG shipped by a resource pack; empty means no icon.")));
        colorBox = addField(x + LEFT_FIELD_X, y + MAP_ROW_Y + MAP_ROW_PITCH * 2, FIELD_W, 7,
                "Color", value -> value.matches("#?[0-9a-fA-F]{0,6}"));
        colorBox.setPlaceholder(Text.literal("#FFFFFF"));
        colorBox.setTooltip(Tooltip.of(Text.literal("Map list color, #RRGGBB.")));
        timeBox = addField(x + RIGHT_FIELD_X, y + MAP_ROW_Y + MAP_ROW_PITCH * 2, FIELD_W, 8,
                "Time of day", value -> value.matches("-?\\d{0,6}"));
        timeBox.setPlaceholder(Text.literal("-1 = keep"));
        timeBox.setTooltip(Tooltip.of(Text.literal(
                "Time of day in ticks (0-24000). -1 keeps the lobby time.")));
    }

    private void createPlayerWidgets() {
        playersSlider = new PlayerRangeSlider(x + LEFT_FIELD_X, y + MAP_ROW_Y, FIELD_W, FIELD_H,
                1, 24, minPlayers, maxPlayers);
        playersSlider.setTooltip(Tooltip.of(Text.literal(
                "Recommended player range for this map; 24 means 24 or more.")));
        addDrawableChild(playersSlider);

        staticButton = ButtonWidget.builder(staticText(), button -> {
            isStatic = !isStatic;
            button.setMessage(staticText());
        }).dimensions(x + 10, y + PLAYER_BUTTON_ROW_1, 100, 20)
                .tooltip(Tooltip.of(Text.literal("Static maps are already built; nothing is pasted.")))
                .build();
        playAreaButton = ButtonWidget.builder(playAreaText(), button -> {
            playAreaFromSelection = !playAreaFromSelection;
            button.setMessage(playAreaText());
        }).dimensions(x + 116, y + PLAYER_BUTTON_ROW_1, 112, 20)
                .tooltip(Tooltip.of(Text.literal("Use the wand selection as the play area.")))
                .build();
        arrivalButton = ButtonWidget.builder(Text.literal("Arrival = my pos"), button -> {
            ClientPlayerEntity player = client == null ? null : client.player;
            if (player != null) {
                arrival = player.getBlockPos();
                setStatus("Arrival set to " + format(arrival) + ".", true);
            }
        }).dimensions(x + 10, y + PLAYER_BUTTON_ROW_2, 100, 20)
                .tooltip(Tooltip.of(Text.literal("Participants are placed here when a round starts.")))
                .build();
        spectatorButton = ButtonWidget.builder(Text.literal("Spectator = my pos"), button -> {
            ClientPlayerEntity player = client == null ? null : client.player;
            if (player != null) {
                spectator = player.getBlockPos();
                setStatus("Spectator set to " + format(spectator) + ".", true);
            }
        }).dimensions(x + 116, y + PLAYER_BUTTON_ROW_2, 112, 20)
                .tooltip(Tooltip.of(Text.literal("Spectators spawn here.")))
                .build();

        addDrawableChild(staticButton);
        addDrawableChild(playAreaButton);
        addDrawableChild(arrivalButton);
        addDrawableChild(spectatorButton);
    }

    private void createRoomWidgets() {
        roomField = addField(x + 10, y + ROOM_FIELD_Y, 150, 64, "Room key", null);
        roomField.setPlaceholder(Text.literal("door_key"));
        roomField.setTooltip(Tooltip.of(Text.literal(
                "A Wathe door key name; leading and trailing spaces are removed.")));
        roomField.setText(roomDraft);

        addRoomButton = ButtonWidget.builder(Text.literal("Add"), button -> addRoom())
                .dimensions(x + 164, y + ROOM_BUTTON_Y, 40, 20)
                .tooltip(Tooltip.of(Text.literal("Add the typed key to this map's rooms.")))
                .build();
        scanRoomsButton = ButtonWidget.builder(Text.literal("Scan"), button -> scanRooms())
                .dimensions(x + 208, y + ROOM_BUTTON_Y, 44, 20)
                .tooltip(Tooltip.of(Text.literal(
                        "Find Wathe doors in the wand selection and merge their keys.")))
                .build();
        clearRoomsButton = ButtonWidget.builder(Text.literal("Clear all"), button -> clearRooms())
                .dimensions(x + 256, y + ROOM_BUTTON_Y, 68, 20)
                .tooltip(Tooltip.of(Text.literal("Remove every room from this map.")))
                .build();
        addDrawableChild(addRoomButton);
        addDrawableChild(scanRoomsButton);
        addDrawableChild(clearRoomsButton);

        for (int row = 0; row < ROOM_ROWS; row++) {
            final int index = row;
            removeRoomButtons[row] = ButtonWidget.builder(Text.literal("Remove"),
                            button -> removeRoom(index))
                    .dimensions(x + 280, y + ROOM_ROW_Y + row * ROOM_ROW_PITCH, 44, 14)
                    .tooltip(Tooltip.of(Text.literal("Remove this room.")))
                    .build();
            addDrawableChild(removeRoomButtons[row]);
        }
    }

    private void createItemWidgets() {
        copyHeldButton = ButtonWidget.builder(Text.literal("Copy held"), button -> copyHeldItem())
                .dimensions(x + COPY_X, y + COPY_Y, SAVE_W, 20)
                .tooltip(Tooltip.of(Text.literal("Copy your held item into the first empty role slot.")))
                .build();
        addDrawableChild(copyHeldButton);
    }

    private void createSaveWidget() {
        saveButton = ButtonWidget.builder(Text.literal("Save map"), button -> save())
                .dimensions(x + SAVE_X, y + SAVE_Y, SAVE_W, SAVE_H)
                .tooltip(Tooltip.of(Text.literal("Validate the draft and write the map file.")))
                .build();
        addDrawableChild(saveButton);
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
        Integer parsedColor = parseColor(colorHex);
        if (parsedColor != null) {
            color = parsedColor & 0xFFFFFF;
        }
        Integer parsedTime = parseInt(timeBox.getText());
        if (parsedTime != null) {
            timeOfDay = parsedTime;
        }
        if (playersSlider != null) {
            minPlayers = playersSlider.low();
            maxPlayers = playersSlider.high();
        }
        if (roomField != null) {
            roomDraft = roomField.getText();
        }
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
        refreshRoomWidgets();
    }

    private void selectTab(Tab tab) {
        if (activeTab == tab) return;
        activeTab = tab;
        clearFocus();
        updateTabVisibility();
    }

    private void updateTabVisibility() {
        boolean map = activeTab == Tab.MAP;
        setWidgetVisible(idBox, map);
        setWidgetVisible(nameBox, map);
        setWidgetVisible(authorBox, map);
        setWidgetVisible(iconBox, map);
        setWidgetVisible(colorBox, map);
        setWidgetVisible(timeBox, map);

        boolean players = activeTab == Tab.PLAYERS;
        setWidgetVisible(playersSlider, players);
        setWidgetVisible(staticButton, players);
        setWidgetVisible(playAreaButton, players);
        setWidgetVisible(arrivalButton, players);
        setWidgetVisible(spectatorButton, players);

        boolean roomsTab = activeTab == Tab.ROOMS;
        setWidgetVisible(roomField, roomsTab);
        setWidgetVisible(addRoomButton, roomsTab);
        setWidgetVisible(scanRoomsButton, roomsTab);
        setWidgetVisible(clearRoomsButton, roomsTab);

        setWidgetVisible(copyHeldButton, activeTab == Tab.ITEMS);
        setWidgetVisible(saveButton, true);
        refreshRoomWidgets();
        updateTabMessages();
        handler.setItemSlotsEnabled(activeTab == Tab.ITEMS);
    }

    private void refreshRoomWidgets() {
        boolean roomsTab = activeTab == Tab.ROOMS;
        for (int row = 0; row < ROOM_ROWS; row++) {
            ButtonWidget button = removeRoomButtons[row];
            if (button == null) continue;
            boolean visible = roomsTab && row < rooms.size();
            setWidgetVisible(button, visible);
            if (row < rooms.size()) {
                button.setTooltip(Tooltip.of(Text.literal("Remove " + rooms.get(row))));
            }
        }
    }

    private void updateTabMessages() {
        for (int i = 0; i < tabButtons.size() && i < TABS.length; i++) {
            tabButtons.get(i).setMessage(tabText(TABS[i]));
        }
    }

    private Text tabText(Tab tab) {
        return Text.literal(tab == activeTab ? "[" + tab.label + "]" : tab.label);
    }

    private static void setWidgetVisible(ClickableWidget widget, boolean visible) {
        if (widget == null) return;
        widget.visible = visible;
        if (!visible) {
            widget.setFocused(false);
        }
    }

    private void clearFocus() {
        ClickableWidget[] textFields = {idBox, nameBox, authorBox, iconBox, colorBox, timeBox, roomField};
        for (ClickableWidget widget : textFields) {
            if (widget != null) widget.setFocused(false);
        }
        this.setFocused((Element) null);
        this.setDragging(false);
    }

    public void applyState(MapEditorState state) {
        mapId = state.mapId();
        mapName = state.mapName();
        author = state.author();
        iconPath = state.iconPath();
        color = state.color() & 0xFFFFFF;
        textColor = state.textColor();
        fallbackColor = state.fallbackColor();
        blurhash = state.blurhash();
        iconBytes = state.iconBytes();
        backgroundBytes = state.backgroundBytes();
        colorHex = String.format(Locale.ROOT, "#%06X", color);
        isStatic = state.isStatic();
        arrival = state.arrival();
        spectator = state.spectator();
        playAreaFromSelection = state.playAreaFromSelection();
        minPlayers = Math.max(1, Math.min(24, state.minPlayers() > 0 ? state.minPlayers() : 1));
        maxPlayers = Math.max(minPlayers, Math.min(24, state.maxPlayers() > 0 ? state.maxPlayers() : 24));
        timeOfDay = state.timeOfDay();
        modesCsv = state.modesCsv().isBlank() ? DEFAULT_MODES : state.modesCsv();
        defaultMode = state.defaultMode().isBlank() ? DEFAULT_MODE : state.defaultMode();
        rooms = List.copyOf(state.rooms());
        requestedState = true;
        applyToWidgets();
        if (status.equals("Loading editor state...")) {
            setStatus("Loaded editor state.", true);
        }
    }

    /** Replaces the local room list with the server's post-scan list. */
    public void applyRooms(List<String> newRooms) {
        rooms = newRooms == null ? List.of() : List.copyOf(newRooms);
        refreshRoomWidgets();
        if (rooms.isEmpty()) {
            setStatus("No keyed doors found in the selection.", false);
        } else {
            setStatus("Rooms updated (" + rooms.size() + ").", true);
        }
    }

    public void showResult(boolean success, List<String> problems, String savedMapId) {
        if (success) {
            setStatus(savedMapId == null || savedMapId.isBlank()
                    ? "Saved map." : "Saved map " + savedMapId + ".", true);
            close();
        } else {
            setStatus("Save failed.", false);
            this.problems = List.copyOf(problems);
        }
    }

    private void save() {
        captureFields();
        Integer parsedTime = parseInt(timeBox.getText());
        Integer parsedColor = parseColor(colorBox.getText());
        if (parsedTime == null) {
            setStatus("Time must be a whole number.", false);
            return;
        }
        if (parsedTime < -1) {
            setStatus("Time of day must be -1 (keep) or at least 0.", false);
            return;
        }
        if (parsedColor == null) {
            setStatus("Color must be a six-digit hex value.", false);
            return;
        }
        timeOfDay = parsedTime;
        color = parsedColor & 0xFFFFFF;
        if (!ClientPlayNetworking.canSend(SaveEditorC2SPayload.ID)) {
            setStatus("The server does not support editor saving.", false);
            return;
        }
        ClientPlayNetworking.send(new SaveEditorC2SPayload(handler.pos(), buildState()));
        setStatus("Saving...", true);
    }

    private MapEditorState buildState() {
        ClientPlayerEntity player = client == null ? null : client.player;
        BlockPos draftArrival = arrival;
        BlockPos draftSpectator = spectator;
        if (player != null) {
            if (draftArrival == null) draftArrival = player.getBlockPos();
            if (draftSpectator == null) draftSpectator = player.getBlockPos();
        }
        int low = playersSlider == null ? Math.max(1, minPlayers) : playersSlider.low();
        int high = playersSlider == null ? Math.max(low, maxPlayers) : playersSlider.high();
        return new MapEditorState(
                mapId, mapName, author, iconPath, color,
                textColor, fallbackColor, blurhash, iconBytes, backgroundBytes,
                isStatic, draftArrival, draftSpectator, playAreaFromSelection,
                low, high, timeOfDay, modesCsv, defaultMode, rooms);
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
        setStatus("Copying the held item into the first empty role slot...", true);
    }

    private void addRoom() {
        String name = roomField == null ? "" : roomField.getText().trim();
        if (name.isEmpty()) {
            setStatus("Enter a door key name.", false);
            return;
        }
        if (rooms.contains(name)) {
            setStatus("That room is already listed.", false);
            return;
        }
        List<String> next = new ArrayList<>(rooms);
        next.add(name);
        next.sort(Comparator.naturalOrder());
        rooms = List.copyOf(next);
        roomDraft = "";
        roomField.setText("");
        refreshRoomWidgets();
        setStatus("Added room " + name + ".", true);
    }

    private void removeRoom(int row) {
        if (row < 0 || row >= rooms.size()) return;
        List<String> next = new ArrayList<>(rooms);
        String removed = next.remove(row);
        rooms = List.copyOf(next);
        refreshRoomWidgets();
        setStatus("Removed room " + removed + ".", true);
    }

    private void clearRooms() {
        if (rooms.isEmpty()) {
            setStatus("No rooms to clear.", true);
            return;
        }
        rooms = List.of();
        refreshRoomWidgets();
        setStatus("Cleared all rooms.", true);
    }

    private void scanRooms() {
        if (!ClientPlayNetworking.canSend(ScanRoomsC2SPayload.ID)) {
            setStatus("The server does not support room scanning.", false);
            return;
        }
        ClientPlayNetworking.send(new ScanRoomsC2SPayload(handler.pos(), rooms));
        setStatus("Scanning loaded chunks...", true);
    }

    private void setStatus(String status, boolean success) {
        this.status = status;
        this.statusSuccess = success;
        this.problems = List.of();
    }

    @Override
    public void close() {
        captureFields();
        if (ClientPlayNetworking.canSend(SaveDraftC2SPayload.ID)) {
            ClientPlayNetworking.send(new SaveDraftC2SPayload(handler.pos(), buildState()));
        }
        EditorClientState.clear(handler.pos());
        super.close();
    }

    @Override
    public void removed() {
        EditorClientState.clear(handler.pos());
        super.removed();
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (activeTab == Tab.ITEMS) {
            return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
        }
        if (button == 0 && this.isDragging() && this.getFocused() != null) {
            return this.getFocused().mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
        }
        return false;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (activeTab == Tab.ITEMS) {
            return super.mouseReleased(mouseX, mouseY, button);
        }
        if (button == 0 && this.isDragging()) {
            this.setDragging(false);
            if (this.getFocused() != null) {
                return this.getFocused().mouseReleased(mouseX, mouseY, button);
            }
        }
        return false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // Ctrl+1..4 jump between tabs so the editor stays usable without a pointer.
        if (hasControlDown() && keyCode >= GLFW.GLFW_KEY_1 && keyCode <= GLFW.GLFW_KEY_4) {
            selectTab(TABS[keyCode - GLFW.GLFW_KEY_1]);
            return true;
        }
        if (client != null && getFocused() instanceof TextFieldWidget
                && client.options.inventoryKey.matchesKey(keyCode, scanCode)) {
            // Typing the inventory key into a field must not close the screen.
            return false;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    protected void drawBackground(DrawContext context, float delta, int mouseX, int mouseY) {
        context.fill(x, y, x + backgroundWidth, y + backgroundHeight, 0xFFC6C6C6);
        context.drawBorder(x, y, backgroundWidth, backgroundHeight, 0xFF373737);
        context.fill(x + 6, y + SEPARATOR_Y, x + backgroundWidth - 6, y + SEPARATOR_Y + 1,
                0xFF8B8B8B);

        if (activeTab != Tab.ITEMS) return;
        for (int role = 0; role < MapEditorScreenHandler.ROLE_COUNT; role++) {
            for (int row = 0; row < MapEditorScreenHandler.SLOTS_PER_ROLE; row++) {
                int sx = x + MapEditorScreenHandler.ROLE_SLOT_X
                        + role * MapEditorScreenHandler.ROLE_COLUMN_PITCH;
                int sy = y + MapEditorScreenHandler.ROLE_SLOT_Y
                        + row * MapEditorScreenHandler.SLOT_SIZE;
                drawSlotFrame(context, sx, sy);
            }
        }
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                drawSlotFrame(context,
                        x + MapEditorScreenHandler.INVENTORY_X + column * MapEditorScreenHandler.SLOT_SIZE,
                        y + MapEditorScreenHandler.INVENTORY_Y + row * MapEditorScreenHandler.SLOT_SIZE);
            }
        }
        for (int column = 0; column < 9; column++) {
            drawSlotFrame(context,
                    x + MapEditorScreenHandler.INVENTORY_X + column * MapEditorScreenHandler.SLOT_SIZE,
                    y + MapEditorScreenHandler.HOTBAR_Y);
        }
    }

    private static void drawSlotFrame(DrawContext context, int slotX, int slotY) {
        context.fill(slotX, slotY, slotX + 18, slotY + 18, 0xFF8B8B8B);
        context.fill(slotX + 1, slotY + 1, slotX + 17, slotY + 17, 0xFF5E5E5E);
    }

    @Override
    protected void drawSlot(DrawContext context, Slot slot) {
        if (activeTab != Tab.ITEMS) return;
        super.drawSlot(context, slot);
    }

    @Override
    protected void drawForeground(DrawContext context, int mouseX, int mouseY) {
        context.drawCenteredTextWithShadow(textRenderer, this.title, backgroundWidth / 2,
                TITLE_Y, 0x404040);

        int tabLeft = TAB_X + activeTab.ordinal() * (TAB_W + TAB_GAP);
        context.fill(tabLeft, TAB_Y + TAB_H - 2, tabLeft + TAB_W, TAB_Y + TAB_H, 0xFF3B6EA5);

        switch (activeTab) {
            case MAP -> drawMapTab(context);
            case PLAYERS -> drawPlayersTab(context);
            case ROOMS -> drawRoomsTab(context);
            case ITEMS -> drawItemsTab(context);
        }
        drawStatus(context);
    }

    private void drawMapTab(DrawContext context) {
        drawLabel(context, "Id", LEFT_LABEL_X, MAP_ROW_Y);
        drawLabel(context, "Name", RIGHT_LABEL_X, MAP_ROW_Y);
        drawLabel(context, "Author", LEFT_LABEL_X, MAP_ROW_Y + MAP_ROW_PITCH);
        drawLabel(context, "Icon", RIGHT_LABEL_X, MAP_ROW_Y + MAP_ROW_PITCH);
        drawLabel(context, "Color", LEFT_LABEL_X, MAP_ROW_Y + MAP_ROW_PITCH * 2);
        drawLabel(context, "Time", RIGHT_LABEL_X, MAP_ROW_Y + MAP_ROW_PITCH * 2);
        context.drawText(textRenderer,
                "Coordinates are stored relative to the selection minimum corner.",
                LEFT_LABEL_X, MAP_HINT_Y, 0x707070, false);
    }

    private void drawPlayersTab(DrawContext context) {
        drawLabel(context, "Players", LEFT_LABEL_X, MAP_ROW_Y);
        context.drawText(textRenderer, "Arrival: " + describe(arrival),
                LEFT_LABEL_X, 136, 0x404040, false);
        context.drawText(textRenderer, "Spectator: " + describe(spectator),
                LEFT_LABEL_X, 148, 0x404040, false);
        context.drawText(textRenderer, "Use the wand to record these points before saving.",
                LEFT_LABEL_X, 160, 0x707070, false);
    }

    private void drawRoomsTab(DrawContext context) {
        int shown = Math.min(rooms.size(), ROOM_ROWS);
        for (int row = 0; row < shown; row++) {
            String name = textRenderer.trimToWidth(rooms.get(row), 260);
            context.drawText(textRenderer, name, LEFT_LABEL_X,
                    ROOM_ROW_Y + 2 + row * ROOM_ROW_PITCH, 0x404040, false);
        }
        if (rooms.isEmpty()) {
            context.drawText(textRenderer, "No rooms yet.", LEFT_LABEL_X,
                    ROOM_ROW_Y + 2, 0x707070, false);
        }
        if (rooms.size() > ROOM_ROWS) {
            context.drawText(textRenderer, "+" + (rooms.size() - ROOM_ROWS) + " more",
                    LEFT_LABEL_X, ROOM_MORE_Y, 0x707070, false);
        }
        context.drawText(textRenderer, "Scan reads loaded chunks only.",
                LEFT_LABEL_X, 184, 0x707070, false);
    }

    private void drawItemsTab(DrawContext context) {
        for (int role = 0; role < MapEditorScreenHandler.ROLE_COUNT; role++) {
            String label = ROLE_LABELS[role];
            int centerX = MapEditorScreenHandler.ROLE_SLOT_X
                    + role * MapEditorScreenHandler.ROLE_COLUMN_PITCH
                    + MapEditorScreenHandler.SLOT_SIZE / 2;
            context.drawText(textRenderer, label, centerX - textRenderer.getWidth(label) / 2,
                    ROLE_LABEL_Y, 0x404040, false);
        }
        // The left column is free from the role-label row down to the Copy held button
        // at y=142. 76px keeps the text left of the inventory slots (x=89) and role
        // grid (x=125); at 10px line pitch the block ends well above y=136.
        List<OrderedText> hint = textRenderer.wrapLines(Text.literal(
                        "Drag items between the role columns and your inventory; shift-click moves."),
                76);
        for (int line = 0; line < hint.size(); line++) {
            context.drawText(textRenderer, hint.get(line),
                    LEFT_LABEL_X, 46 + line * 10, 0x707070, false);
        }
    }

    private void drawStatus(DrawContext context) {
        boolean items = activeTab == Tab.ITEMS;
        int statusX = items ? ITEM_STATUS_X : PAGE_STATUS_X;
        int statusY = items ? ITEM_STATUS_Y : PAGE_STATUS_Y;
        int width = items ? 78 : 240;
        int color = statusSuccess ? 0x006400 : 0xAA0000;
        context.drawText(textRenderer, textRenderer.trimToWidth(status, width),
                statusX, statusY, color, false);
        int maxProblems = items ? 3 : 2;
        int shown = Math.min(problems.size(), maxProblems);
        for (int i = 0; i < shown; i++) {
            String line = "- " + problems.get(i);
            context.drawText(textRenderer, textRenderer.trimToWidth(line, width),
                    statusX, statusY + 10 + i * 10, 0xAA0000, false);
        }
    }

    private void drawLabel(DrawContext context, String label, int labelX, int rowY) {
        context.drawText(textRenderer, label, labelX, rowY + 4, 0x404040, false);
    }

    private Text staticText() {
        return Text.literal("Static: " + (isStatic ? "ON" : "OFF"));
    }

    private Text playAreaText() {
        return Text.literal("Play area: " + (playAreaFromSelection ? "selection" : "custom"));
    }

    private static String describe(BlockPos pos) {
        return pos == null ? "not set" : format(pos);
    }

    private static String format(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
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
}
