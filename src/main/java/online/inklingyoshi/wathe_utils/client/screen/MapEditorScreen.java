package online.inklingyoshi.wathe_utils.client.screen;

import dev.doctor4t.wathe.api.WatheMapEffects;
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
import net.minecraft.client.texture.NativeImage;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.screen.slot.Slot;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.client.Blurhash;
import online.inklingyoshi.wathe_utils.client.ClientSelectionState;
import online.inklingyoshi.wathe_utils.client.EditorClientState;
import online.inklingyoshi.wathe_utils.client.MapImagePicker;
import online.inklingyoshi.wathe_utils.client.MapVisualsCache;
import online.inklingyoshi.wathe_utils.client.ui.MapCardRenderer;
import online.inklingyoshi.wathe_utils.map.MapDefinition;
import online.inklingyoshi.wathe_utils.map.MapVariables;
import online.inklingyoshi.wathe_utils.network.LoadMapC2SPayload;
import online.inklingyoshi.wathe_utils.network.MapEditorState;
import online.inklingyoshi.wathe_utils.network.MapVisualsS2CPayload;
import online.inklingyoshi.wathe_utils.network.PasteMapC2SPayload;
import online.inklingyoshi.wathe_utils.network.RequestEditorStateC2SPayload;
import online.inklingyoshi.wathe_utils.network.SaveDraftC2SPayload;
import online.inklingyoshi.wathe_utils.network.SaveEditorC2SPayload;
import online.inklingyoshi.wathe_utils.network.ScanRoomsC2SPayload;
import online.inklingyoshi.wathe_utils.network.UploadMapImageC2SPayload;
import online.inklingyoshi.wathe_utils.screen.MapEditorScreenHandler;
import org.lwjgl.glfw.GLFW;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Tabbed editor for a placed save block. The Map, Rooms and Look tabs edit the
 * draft fields; the Items tab exposes the four role item lists and the player's real
 * inventory with vanilla drag/drop. The Look tab owns the icon, background and the three
 * card colors and shows the two card designs live. Save is always available at the bottom
 * and is the only path that validates and writes a map file; closing the screen only saves
 * the draft to the block entity.
 */
public final class MapEditorScreen extends HandledScreen<MapEditorScreenHandler> {
    private enum Tab {
        MAP("Map"),
        ROOMS("Rooms"),
        ITEMS("Items"),
        LOOK("Look");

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
    private static final int MAP_PLAYER_ROW_Y = MAP_ROW_Y + MAP_ROW_PITCH * 3;
    private static final int MAP_ARRIVALS_Y = 152;
    private static final int MAP_HINT_Y = 164;

    // The round only ever runs at one of these presets; the button cycles in this order.
    private static final int[] TIME_PRESETS = {
            MapVariables.DAY_TICKS, MapVariables.SUNDOWN_TICKS, MapVariables.NIGHT_TICKS};
    private static final String[] TIME_LABELS = {"Day", "Sunset", "Night"};

    private static final int ROOM_COLUMNS = 2;
    private static final int ROOM_ROWS = 6;
    private static final int ROOM_VISIBLE = ROOM_COLUMNS * ROOM_ROWS;
    private static final int ROOM_LIST_Y = 42;
    private static final int ROOM_ROW_PITCH = 16;
    private static final int ROOM_COLUMN_X = 10;
    private static final int ROOM_COLUMN_PITCH = 206;
    private static final int ROOM_NAME_W = 148;
    private static final int ROOM_REMOVE_OFFSET = 154;
    private static final int ROOM_REMOVE_W = 44;
    private static final int ROOM_MORE_Y = 140;
    private static final int ROOM_FIELD_Y = 162;
    private static final int ROOM_BUTTON_Y = 160;

    private static final int SAVE_X = 10;
    private static final int SAVE_Y = 194;
    private static final int SAVE_W = 72;
    private static final int SAVE_H = 20;
    // Load/Paste share the save row; Cancel paste only appears while a paste is armed.
    private static final int LOAD_X = SAVE_X + SAVE_W + 4;
    private static final int LOAD_W = 52;
    private static final int PASTE_X = LOAD_X + LOAD_W + 4;
    private static final int PASTE_W = 52;
    private static final int CANCEL_PASTE_X = PASTE_X + PASTE_W + 4;
    private static final int CANCEL_PASTE_W = 84;
    // The map save row is full, so its status moves to the free line above it.
    private static final int MAP_STATUS_Y = 184;
    private static final int COPY_X = 10;
    private static final int COPY_Y = 142;

    private static final int ITEM_STATUS_X = 256;
    private static final int ITEM_STATUS_Y = 142;
    private static final int PAGE_STATUS_X = 90;
    private static final int PAGE_STATUS_Y = 194;

    // Look tab. The left column holds the previews, the path fallback and the three
    // color rows; the right column shows the two live cards at 270..410.
    private static final int LOOK_ICON_X = 10;
    private static final int LOOK_ICON_Y = 40;
    private static final int LOOK_ICON_SIZE = 64;
    private static final int LOOK_BACKGROUND_X = 84;
    private static final int LOOK_BACKGROUND_Y = 40;
    private static final int LOOK_BACKGROUND_W = 96;
    private static final int LOOK_BACKGROUND_H = 72;
    private static final int LOOK_CHOOSE_Y = 112;
    private static final int LOOK_CHOOSE_W = 70;
    private static final int LOOK_BACKGROUND_CHOOSE_W = 96;
    private static final int LOOK_CHOOSE_H = 18;
    private static final int LOOK_PATH_X = 10;
    private static final int LOOK_PATH_Y = 132;
    private static final int LOOK_PATH_W = 170;
    private static final int LOOK_COLOR_LEFT_X = 10;
    private static final int LOOK_COLOR_RIGHT_X = 134;
    private static final int LOOK_COLOR_ROW_1_Y = 150;
    private static final int LOOK_COLOR_ROW_2_Y = 172;
    private static final int LOOK_COLOR_LABEL_W = 42;
    private static final int LOOK_COLOR_FIELD_OFFSET = 44;
    private static final int LOOK_COLOR_FIELD_W = 56;
    private static final int LOOK_COLOR_SWATCH_OFFSET = 102;
    private static final int LOOK_COLOR_SWATCH = 12;
    private static final int LOOK_HINT_X = 134;
    private static final int LOOK_HINT_Y = 176;
    private static final int LOOK_HINT_W = 126;
    private static final int LOOK_RIGHT_X = 270;
    private static final int LOOK_RIGHT_W = 140;
    private static final int LOOK_ROULETTE_Y = 40;
    private static final int LOOK_ROULETTE_H = 105;
    private static final int LOOK_VOTE_Y = 150;
    private static final int LOOK_VOTE_H = 72;

    private Tab activeTab = Tab.MAP;

    private String mapId = "";
    private String mapName = "";
    private String author = "";
    private String iconPath = "";
    private String borderColorHex = "#FFFFFF";
    private String textColorHex = "#FFFFFF";
    private String fallbackColorHex = "#101018";
    private String imagePath = "";
    private int color = 0xFFFFFF;
    private int textColor = MapDefinition.DEFAULT_TEXT_COLOR;
    private int fallbackColor = MapDefinition.DEFAULT_FALLBACK_COLOR;
    private String blurhash = "";
    private byte[] iconBytes = new byte[0];
    private byte[] backgroundBytes = new byte[0];
    private boolean awaitingVisuals;
    private String awaitingMapId = "";
    private long awaitingVisualsSince;
    // Read-only copies of the server's anchor state; the wand owns the actual points.
    private int readoutArrivalCount;
    private boolean readoutHasSelection;
    private String mapEffect = WatheMapEffects.GENERIC_ID.toString();
    private boolean steelDoorsLocked;
    private int minPlayers = 1;
    private int maxPlayers = 24;
    private int timeOfDay = MapVariables.DAY_TICKS;
    private List<String> rooms = List.of();
    private String roomDraft = "";

    private List<String> problems = List.of();
    private String status = "Loading editor state...";
    private boolean statusSuccess = true;
    private boolean requestedState;

    private TextFieldWidget idBox;
    private TextFieldWidget nameBox;
    private TextFieldWidget authorBox;
    private TextFieldWidget imagePathBox;
    private TextFieldWidget textColorBox;
    private TextFieldWidget borderColorBox;
    private TextFieldWidget fallbackColorBox;
    private ButtonWidget chooseIconButton;
    private ButtonWidget chooseBackgroundButton;
    private PlayerRangeSlider playersSlider;
    private ButtonWidget timeButton;
    private ButtonWidget motionButton;
    private ButtonWidget steelDoorsButton;

    private TextFieldWidget roomField;
    private ButtonWidget addRoomButton;
    private ButtonWidget scanRoomsButton;
    private ButtonWidget clearRoomsButton;
    private final ButtonWidget[] removeRoomButtons = new ButtonWidget[ROOM_VISIBLE];
    /** First visible row of the room list; each row shows one room per column. */
    private int roomScroll;

    private ButtonWidget copyHeldButton;
    private ButtonWidget saveButton;
    private ButtonWidget loadButton;
    private ButtonWidget pasteButton;
    private ButtonWidget cancelPasteButton;
    /** Draft last known to be clean: set on open, after a successful save and after a load. */
    private MapEditorState cleanState;
    /** Map id of a load request in flight, so the next state can report success. */
    private String pendingLoadId;
    private final List<ButtonWidget> tabButtons = new ArrayList<>();

    public MapEditorScreen(MapEditorScreenHandler handler, PlayerInventory inventory, Text title) {
        super(handler, inventory, title);
        this.backgroundWidth = 420;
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
        createRoomWidgets();
        createItemWidgets();
        createLookWidgets();
        createSaveWidget();

        applyToWidgets();
        updateTabVisibility();
        if (cleanState == null) {
            cleanState = buildState();
        }
        refreshPasteButtons();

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
        timeButton = ButtonWidget.builder(timeText(), button -> {
            timeOfDay = nextTimePreset(timeOfDay);
            button.setMessage(timeText());
        }).dimensions(x + RIGHT_FIELD_X, y + MAP_ROW_Y + MAP_ROW_PITCH, FIELD_W, FIELD_H)
                .tooltip(Tooltip.of(Text.literal(
                        "Time of day for the round: Day, Sunset or Night.")))
                .build();
        addDrawableChild(timeButton);

        playersSlider = new PlayerRangeSlider(x + RIGHT_FIELD_X, y + MAP_PLAYER_ROW_Y,
                FIELD_W, FIELD_H, 1, 24, minPlayers, maxPlayers);
        playersSlider.setTooltip(Tooltip.of(Text.literal(
                "Recommended player range for this map; 24 means 24 or more.")));
        addDrawableChild(playersSlider);

        motionButton = ButtonWidget.builder(motionText(), button -> {
            boolean moving = isMovingEffect(mapEffect);
            mapEffect = (moving ? WatheMapEffects.GENERIC_ID : WatheMapEffects.HARPY_EXPRESS_DAY_ID).toString();
            button.setMessage(motionText());
        }).dimensions(x + LEFT_FIELD_X, y + MAP_ROW_Y + MAP_ROW_PITCH * 2, FIELD_W, FIELD_H)
                .tooltip(Tooltip.of(Text.literal(
                        "Static keeps the train still; Dynamic runs the Harpy Express train (scenery moves, steel doors lock).")))
                .build();
        steelDoorsButton = ButtonWidget.builder(steelDoorsText(), button -> {
            steelDoorsLocked = !steelDoorsLocked;
            button.setMessage(steelDoorsText());
        }).dimensions(x + RIGHT_FIELD_X, y + MAP_ROW_Y + MAP_ROW_PITCH * 2, FIELD_W, FIELD_H)
                .tooltip(Tooltip.of(Text.literal(
                        "Locked jams every steel door in the map for the whole round; Open leaves them usable.")))
                .build();
        addDrawableChild(motionButton);
        addDrawableChild(steelDoorsButton);
    }

    private boolean isMovingEffect(String effect) {
        return effect != null && !effect.equals(WatheMapEffects.GENERIC_ID.toString());
    }

    private Text motionText() {
        return Text.literal(isMovingEffect(mapEffect) ? "Dynamic (train)" : "Static (still)");
    }

    private Text steelDoorsText() {
        return Text.literal(steelDoorsLocked ? "Doors: Locked" : "Doors: Open");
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

        for (int slot = 0; slot < ROOM_VISIBLE; slot++) {
            final int slotIndex = slot;
            removeRoomButtons[slot] = ButtonWidget.builder(Text.literal("Remove"),
                            button -> removeVisibleRoom(slotIndex))
                    .dimensions(x + ROOM_COLUMN_X + roomSlotColumn(slot) * ROOM_COLUMN_PITCH
                                    + ROOM_REMOVE_OFFSET,
                            y + ROOM_LIST_Y + roomSlotRow(slot) * ROOM_ROW_PITCH,
                            ROOM_REMOVE_W, 14)
                    .tooltip(Tooltip.of(Text.literal("Remove this room.")))
                    .build();
            addDrawableChild(removeRoomButtons[slot]);
        }
    }

    private void createItemWidgets() {
        copyHeldButton = ButtonWidget.builder(Text.literal("Copy held"), button -> copyHeldItem())
                .dimensions(x + COPY_X, y + COPY_Y, SAVE_W, 20)
                .tooltip(Tooltip.of(Text.literal("Copy your held item into the first empty role slot.")))
                .build();
        addDrawableChild(copyHeldButton);
    }

    private void createLookWidgets() {
        chooseIconButton = ButtonWidget.builder(Text.literal("Choose icon"),
                        button -> chooseImage(UploadMapImageC2SPayload.KIND_ICON))
                .dimensions(x + LOOK_ICON_X, y + LOOK_CHOOSE_Y, LOOK_CHOOSE_W, LOOK_CHOOSE_H)
                .tooltip(Tooltip.of(Text.literal(
                        "Crop a PNG into the 256x256 map icon.")))
                .build();
        chooseBackgroundButton = ButtonWidget.builder(Text.literal("Choose background"),
                        button -> chooseImage(UploadMapImageC2SPayload.KIND_BACKGROUND))
                .dimensions(x + LOOK_BACKGROUND_X, y + LOOK_CHOOSE_Y,
                        LOOK_BACKGROUND_CHOOSE_W, LOOK_CHOOSE_H)
                .tooltip(Tooltip.of(Text.literal(
                        "Crop a PNG into the 512x384 card background.")))
                .build();
        addDrawableChild(chooseIconButton);
        addDrawableChild(chooseBackgroundButton);

        // Used only when the native dialog is unavailable; otherwise it is a shortcut.
        imagePathBox = addField(x + LOOK_PATH_X, y + LOOK_PATH_Y, LOOK_PATH_W, 256,
                "Image path", null);
        imagePathBox.setPlaceholder(Text.literal("PNG path fallback"));
        imagePathBox.setTooltip(Tooltip.of(Text.literal(
                "Type a PNG path here, then click a Choose button.")));

        textColorBox = addColorField(LOOK_COLOR_LEFT_X, LOOK_COLOR_ROW_1_Y,
                textColorHex, "Text color");
        textColorBox.setTooltip(Tooltip.of(Text.literal(
                "Name, author and vote color on the cards, #RRGGBB.")));
        borderColorBox = addColorField(LOOK_COLOR_RIGHT_X, LOOK_COLOR_ROW_1_Y,
                borderColorHex, "Icon border color");
        borderColorBox.setTooltip(Tooltip.of(Text.literal(
                "Accent border of the icon and of the selected card, #RRGGBB.")));
        fallbackColorBox = addColorField(LOOK_COLOR_LEFT_X, LOOK_COLOR_ROW_2_Y,
                fallbackColorHex, "Fallback color");
        fallbackColorBox.setTooltip(Tooltip.of(Text.literal(
                "Background color when a map has no background image, #RRGGBB.")));
    }

    private TextFieldWidget addColorField(int groupX, int rowY, String value,
                                          String narration) {
        TextFieldWidget box = addField(x + groupX + LOOK_COLOR_FIELD_OFFSET,
                y + rowY, LOOK_COLOR_FIELD_W, 7, narration,
                text -> text.matches("#?[0-9a-fA-F]{0,6}"));
        box.setPlaceholder(Text.literal("#RRGGBB"));
        box.setText(value);
        return box;
    }

    private void createSaveWidget() {
        saveButton = ButtonWidget.builder(Text.literal("Save map"), button -> save())
                .dimensions(x + SAVE_X, y + SAVE_Y, SAVE_W, SAVE_H)
                .tooltip(Tooltip.of(Text.literal("Validate the draft and write the map file.")))
                .build();
        loadButton = ButtonWidget.builder(Text.literal("Load…"), button -> load())
                .dimensions(x + LOAD_X, y + SAVE_Y, LOAD_W, SAVE_H)
                .tooltip(Tooltip.of(Text.literal(
                        "Fill the draft from the map named in the Id box.")))
                .build();
        pasteButton = ButtonWidget.builder(Text.literal("Paste"), button -> paste())
                .dimensions(x + PASTE_X, y + SAVE_Y, PASTE_W, SAVE_H)
                .tooltip(Tooltip.of(Text.literal(
                        "Arm the loaded map's structure paste, then reopen the editor to confirm.")))
                .build();
        cancelPasteButton = ButtonWidget.builder(Text.literal("Cancel paste"),
                        button -> cancelPaste())
                .dimensions(x + CANCEL_PASTE_X, y + SAVE_Y, CANCEL_PASTE_W, SAVE_H)
                .tooltip(Tooltip.of(Text.literal("Disarm the armed structure paste.")))
                .build();
        addDrawableChild(saveButton);
        addDrawableChild(loadButton);
        addDrawableChild(pasteButton);
        addDrawableChild(cancelPasteButton);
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
        imagePath = imagePathBox == null ? "" : imagePathBox.getText();
        borderColorHex = borderColorBox == null ? borderColorHex : borderColorBox.getText();
        textColorHex = textColorBox == null ? textColorHex : textColorBox.getText();
        fallbackColorHex = fallbackColorBox == null ? fallbackColorHex : fallbackColorBox.getText();
        Integer parsedBorder = parseColor(borderColorHex);
        if (parsedBorder != null) {
            color = parsedBorder & 0xFFFFFF;
        }
        Integer parsedText = parseColor(textColorHex);
        if (parsedText != null) {
            textColor = 0xFF000000 | (parsedText & 0xFFFFFF);
        }
        Integer parsedFallback = parseColor(fallbackColorHex);
        if (parsedFallback != null) {
            fallbackColor = 0xFF000000 | (parsedFallback & 0xFFFFFF);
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
        if (imagePathBox != null) imagePathBox.setText(imagePath);
        if (borderColorBox != null) borderColorBox.setText(borderColorHex);
        if (textColorBox != null) textColorBox.setText(textColorHex);
        if (fallbackColorBox != null) fallbackColorBox.setText(fallbackColorHex);
        if (playersSlider != null) {
            playersSlider.setRange(minPlayers, maxPlayers);
        }
        if (timeButton != null) timeButton.setMessage(timeText());
        // Loading a map changes these behind the buttons' construction-time text, so they
        // have to be refreshed with the rest of the state or the panel lies about the map.
        if (motionButton != null) motionButton.setMessage(motionText());
        if (steelDoorsButton != null) steelDoorsButton.setMessage(steelDoorsText());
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
        setWidgetVisible(timeButton, map);
        setWidgetVisible(motionButton, map);
        setWidgetVisible(steelDoorsButton, map);
        setWidgetVisible(playersSlider, map);

        boolean roomsTab = activeTab == Tab.ROOMS;
        setWidgetVisible(roomField, roomsTab);
        setWidgetVisible(addRoomButton, roomsTab);
        setWidgetVisible(scanRoomsButton, roomsTab);
        setWidgetVisible(clearRoomsButton, roomsTab);

        boolean look = activeTab == Tab.LOOK;
        setWidgetVisible(imagePathBox, look);
        setWidgetVisible(textColorBox, look);
        setWidgetVisible(borderColorBox, look);
        setWidgetVisible(fallbackColorBox, look);
        setWidgetVisible(chooseIconButton, look);
        setWidgetVisible(chooseBackgroundButton, look);

        setWidgetVisible(copyHeldButton, activeTab == Tab.ITEMS);
        setWidgetVisible(saveButton, true);
        setWidgetVisible(loadButton, map);
        setWidgetVisible(pasteButton, map);
        refreshPasteButtons();
        refreshRoomWidgets();
        updateTabMessages();
        handler.setItemSlotsEnabled(activeTab == Tab.ITEMS);
    }

    private void refreshRoomWidgets() {
        roomScroll = Math.max(0, Math.min(roomScroll, maxRoomScroll()));
        boolean roomsTab = activeTab == Tab.ROOMS;
        for (int slot = 0; slot < ROOM_VISIBLE; slot++) {
            ButtonWidget button = removeRoomButtons[slot];
            if (button == null) continue;
            int index = roomIndexAt(slot);
            boolean visible = roomsTab && index >= 0 && index < rooms.size();
            setWidgetVisible(button, visible);
            button.setX(x + ROOM_COLUMN_X
                    + roomSlotColumn(slot) * ROOM_COLUMN_PITCH + ROOM_REMOVE_OFFSET);
            button.setY(y + ROOM_LIST_Y + roomSlotRow(slot) * ROOM_ROW_PITCH);
            if (visible) {
                button.setTooltip(Tooltip.of(Text.literal("Remove " + rooms.get(index))));
            }
        }
    }

    /** Entries are laid out left to right; each visible row holds one room per column. */
    private int roomIndexAt(int slot) {
        return (roomScroll + roomSlotRow(slot)) * ROOM_COLUMNS + roomSlotColumn(slot);
    }

    private static int roomSlotColumn(int slot) {
        return slot / ROOM_ROWS;
    }

    private static int roomSlotRow(int slot) {
        return slot % ROOM_ROWS;
    }

    /** Rows past the six visible ones; 0 when the whole list fits. */
    private int maxRoomScroll() {
        int rows = (rooms.size() + ROOM_COLUMNS - 1) / ROOM_COLUMNS;
        return Math.max(0, rows - ROOM_ROWS);
    }

    private void scrollRooms(int rows) {
        int next = Math.max(0, Math.min(maxRoomScroll(), roomScroll + rows));
        if (next == roomScroll) return;
        roomScroll = next;
        refreshRoomWidgets();
    }

    private boolean overRoomList(double mouseX, double mouseY) {
        int left = x + ROOM_COLUMN_X;
        int right = left + ROOM_COLUMN_PITCH * (ROOM_COLUMNS - 1)
                + ROOM_REMOVE_OFFSET + ROOM_REMOVE_W;
        int top = y + ROOM_LIST_Y;
        int bottom = top + ROOM_ROWS * ROOM_ROW_PITCH;
        return mouseX >= left && mouseX < right && mouseY >= top && mouseY < bottom;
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
        ClickableWidget[] textFields = {idBox, nameBox, authorBox, imagePathBox,
                textColorBox, borderColorBox, fallbackColorBox, roomField};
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
        borderColorHex = hexOf(color);
        textColorHex = hexOf(textColor);
        fallbackColorHex = hexOf(fallbackColor);
        readoutArrivalCount = state.arrivalCount();
        readoutHasSelection = state.hasSelection();
        minPlayers = Math.max(1, Math.min(24, state.minPlayers() > 0 ? state.minPlayers() : 1));
        maxPlayers = Math.max(minPlayers, Math.min(24, state.maxPlayers() > 0 ? state.maxPlayers() : 24));
        timeOfDay = MapVariables.snapTimeOfDay(state.timeOfDay());
        rooms = List.copyOf(state.rooms());
        mapEffect = state.mapEffect().isBlank() ? WatheMapEffects.GENERIC_ID.toString() : state.mapEffect();
        steelDoorsLocked = state.steelDoorsLocked();
        requestedState = true;
        applyToWidgets();
        refreshVisualCache();
        // A state payload is either the screen opening or a completed load; both are clean.
        cleanState = buildState();
        if (pendingLoadId != null) {
            String requested = pendingLoadId;
            pendingLoadId = null;
            // The server resolves a bare id into its namespace, so compare the suffix too.
            if (mapId.equals(requested) || mapId.endsWith(":" + requested)) {
                setStatus("Loaded map " + mapId + ".", true);
            }
        } else if (status.equals("Loading editor state...")) {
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
            cleanState = buildState();
            setStatus(savedMapId == null || savedMapId.isBlank()
                    ? "Saved map." : "Saved map " + savedMapId + ".", true);
            close();
        } else {
            setStatus("Save failed.", false);
            this.problems = List.copyOf(problems);
        }
    }

    /**
     * Applies a confirmed crop locally before the server answers, so the preview and the
     * blurhash update even when the server cannot store uploads.
     */
    public void applyLocalUpload(int kind, byte[] png, String encodedBlurhash, boolean sent) {
        if (png == null || png.length == 0) return;
        if (kind == UploadMapImageC2SPayload.KIND_ICON) {
            iconBytes = png;
        } else {
            backgroundBytes = png;
            if (encodedBlurhash != null && !encodedBlurhash.isBlank()) {
                this.blurhash = encodedBlurhash;
            }
        }
        awaitingVisuals = sent;
        awaitingMapId = mapId;
        awaitingVisualsSince = System.nanoTime();
        refreshVisualCache();
        setStatus(sent ? "Uploading image..." :
                "Image applied locally; the server cannot store it.", sent);
    }

    /**
     * Receives the server's copy of the draft images after an upload. The local blurhash
     * is kept when the bytes are the ones just uploaded; otherwise it is re-encoded from
     * the new background so the cards stay in sync.
     */
    public void applyVisuals(MapVisualsS2CPayload payload) {
        if (payload == null) return;
        boolean awaiting = awaitingVisuals
                && System.nanoTime() - awaitingVisualsSince < 15_000_000_000L
                && payload.mapId().equals(awaitingMapId);
        boolean sameMap = !mapId.isBlank() && payload.mapId().equals(mapId);
        if (!awaiting && !sameMap) return;
        byte[] nextIcon = payload.icon();
        byte[] nextBackground = payload.background();
        if (!Arrays.equals(backgroundBytes, nextBackground)) {
            String encoded = encodeBackgroundBlurhash(nextBackground);
            if (!encoded.isBlank()) {
                blurhash = encoded;
            }
        }
        iconBytes = nextIcon;
        backgroundBytes = nextBackground;
        awaitingVisuals = false;
        refreshVisualCache();
        setStatus("Image updated.", true);
    }

    /** Mirrors the local images and colors into the shared texture cache. */
    private void refreshVisualCache() {
        MapVisualsCache.acceptLocal(mapId, iconBytes, backgroundBytes,
                color, textColor, fallbackColor, blurhash);
    }

    private void chooseImage(int kind) {
        String typed = imagePathBox == null ? "" : imagePathBox.getText().trim();
        // A shell habit: "~/Pictures/shot.png" is not a literal path, so the home directory
        // has to be substituted before Path.of sees it.
        if (typed.equals("~") || typed.startsWith("~/") || typed.startsWith("~\\")) {
            typed = System.getProperty("user.home") + typed.substring(1);
        }
        Consumer<byte[]> onPng = png -> openCrop(kind, png);
        Consumer<String> onUnavailable = message -> {
            setStatus("Image unavailable: " + message
                    + ". Type a PNG path and click again.", false);
            if (imagePathBox != null) {
                setFocused(imagePathBox);
            }
        };
        if (typed.isEmpty()) {
            String title = kind == UploadMapImageC2SPayload.KIND_ICON
                    ? "Choose map icon (PNG)" : "Choose map background (PNG)";
            MapImagePicker.pickPng(title, onPng, onUnavailable);
            return;
        }
        Path path;
        try {
            path = Path.of(typed);
        } catch (InvalidPathException e) {
            setStatus("That path is not valid.", false);
            return;
        }
        MapImagePicker.readPng(path, onPng, onUnavailable);
    }

    private void openCrop(int kind, byte[] png) {
        if (client == null || client.currentScreen != this
                || png == null || png.length == 0) {
            return;
        }
        NativeImage image;
        try {
            image = decodePng(png);
        } catch (IOException | RuntimeException e) {
            setStatus("Could not read that PNG.", false);
            return;
        } catch (OutOfMemoryError e) {
            setStatus("That image is too large to decode.", false);
            return;
        }
        if (image == null) {
            setStatus("Could not read that PNG.", false);
            return;
        }
        if (image.getWidth() < 16 || image.getHeight() < 16) {
            image.close();
            setStatus("That image is too small to crop.", false);
            return;
        }
        client.setScreen(new CropScreen(this, kind, image));
    }

    /**
     * Decodes PNG bytes into a {@link NativeImage} through {@code ImageIO}. Minecraft's own
     * {@code NativeImage.read} allocates the whole file on LWJGL's per-thread memory stack,
     * which is a fixed 64 KiB unless the player passes a JVM flag, so any real screenshot
     * crashed the client with "Out of stack space"; this path never touches that stack.
     */
    private static NativeImage decodePng(byte[] png) throws IOException {
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(png));
        if (decoded == null) return null;
        NativeImage image = new NativeImage(decoded.getWidth(), decoded.getHeight(), false);
        for (int y = 0; y < decoded.getHeight(); y++) {
            for (int x = 0; x < decoded.getWidth(); x++) {
                // NativeImage wants ARGB in that byte order; getRGB already returns it.
                image.setColor(x, y, decoded.getRGB(x, y));
            }
        }
        return image;
    }

    /** Re-encodes the preview from a 32x24 downsample of the server's background PNG. */
    private static String encodeBackgroundBlurhash(byte[] png) {
        if (png == null || png.length == 0) {
            return "";
        }
        NativeImage image = null;
        try {
            image = NativeImage.read(png);
            int[] argb = new int[32 * 24];
            for (int y = 0; y < 24; y++) {
                int sourceY = Math.min(image.getHeight() - 1, y * image.getHeight() / 24);
                for (int x = 0; x < 32; x++) {
                    int sourceX = Math.min(image.getWidth() - 1, x * image.getWidth() / 32);
                    argb[y * 32 + x] = abgrToArgb(image.getColor(sourceX, sourceY));
                }
            }
            return Blurhash.encode(argb, 32, 24, 4, 4);
        } catch (IOException | RuntimeException e) {
            WatheUtils.LOGGER.warn("Could not encode the map background blurhash", e);
            return "";
        } finally {
            if (image != null) {
                image.close();
            }
        }
    }

    private static String hexOf(int argb) {
        return String.format(Locale.ROOT, "#%06X", argb & 0xFFFFFF);
    }

    private static int opaque(int argb) {
        return (argb & 0xFF000000) == 0 ? argb | 0xFF000000 : argb;
    }

    /** NativeImage stores RGBA bytes; Minecraft reads them as ABGR ints. */
    private static int abgrToArgb(int abgr) {
        int alpha = (abgr >>> 24) & 0xFF;
        int blue = (abgr >>> 16) & 0xFF;
        int green = (abgr >>> 8) & 0xFF;
        int red = abgr & 0xFF;
        return (alpha << 24) | (red << 16) | (green << 8) | blue;
    }

    /**
     * Loads the map named in the Id box into the draft. A draft that differs from the last
     * clean snapshot asks first through {@link LoadConfirmScreen}; loading never touches the
     * world, so the only loss is unsaved editor input.
     */
    private void load() {
        captureFields();
        String id = idBox == null ? mapId : idBox.getText().trim();
        if (id.isEmpty()) {
            setStatus("Enter a map id to load.", false);
            return;
        }
        if (!ClientPlayNetworking.canSend(LoadMapC2SPayload.ID)) {
            setStatus("The server does not support loading maps.", false);
            return;
        }
        if (isDirty()) {
            if (client != null) {
                client.setScreen(new LoadConfirmScreen(this, id));
            }
            return;
        }
        sendLoad(id);
    }

    /** True when the current fields differ from the last opened/saved/loaded state. */
    private boolean isDirty() {
        captureFields();
        return cleanState != null && !cleanState.equals(buildState());
    }

    /**
     * Returns to this editor and sends the load request. The confirm screen calls this, so the
     * editor is the current screen when the packet goes out, which is what the server checks.
     */
    void sendLoad(String requestedId) {
        String id = requestedId == null ? "" : requestedId.trim();
        if (id.isEmpty()) {
            setStatus("Enter a map id to load.", false);
            return;
        }
        if (!ClientPlayNetworking.canSend(LoadMapC2SPayload.ID)) {
            setStatus("The server does not support loading maps.", false);
            return;
        }
        if (client != null && client.currentScreen != this) {
            client.setScreen(this);
        }
        pendingLoadId = id;
        ClientPlayNetworking.send(new LoadMapC2SPayload(handler.pos(), id));
        setStatus("Loading map " + id + "...", true);
    }

    /**
     * Arms the first paste and confirms the second one. The server authorizes the packet only
     * while the editor is open, so both paths send before closing; the preview is dropped as
     * soon as the client hands the paste to the server.
     */
    private void paste() {
        if (!ClientPlayNetworking.canSend(PasteMapC2SPayload.ID)) {
            setStatus("The server does not support pasting.", false);
            return;
        }
        if (ClientSelectionState.hasPastePreview(handler.pos())) {
            ClientPlayNetworking.send(new PasteMapC2SPayload(handler.pos(),
                    PasteMapC2SPayload.Action.CONFIRM));
            ClientSelectionState.clearPastePreview();
            setStatus("Pasting the loaded map...", true);
            close();
            return;
        }
        ClientPlayNetworking.send(new PasteMapC2SPayload(handler.pos(),
                PasteMapC2SPayload.Action.ARM));
        setStatus("Paste armed; reopen the editor and press Paste to confirm.", true);
        close();
    }

    private void cancelPaste() {
        if (!ClientPlayNetworking.canSend(PasteMapC2SPayload.ID)) {
            setStatus("The server does not support pasting.", false);
            return;
        }
        ClientPlayNetworking.send(new PasteMapC2SPayload(handler.pos(),
                PasteMapC2SPayload.Action.CANCEL));
        ClientSelectionState.clearPastePreview();
        refreshPasteButtons();
        setStatus("Paste cancelled.", true);
    }

    /** Keeps the armed paste's extra button and the Paste tooltip in sync with the preview. */
    private void refreshPasteButtons() {
        boolean armed = ClientSelectionState.hasPastePreview(handler.pos());
        if (pasteButton != null) {
            pasteButton.setTooltip(Tooltip.of(Text.literal(armed
                    ? "Confirm the armed paste: place the loaded structure and close the editor."
                    : "Arm the loaded map's structure paste, then reopen the editor to confirm.")));
        }
        if (cancelPasteButton != null) {
            setWidgetVisible(cancelPasteButton, activeTab == Tab.MAP && armed);
        }
    }

    private void save() {
        captureFields();
        Integer parsedBorder = parseColor(borderColorBox == null ? "" : borderColorBox.getText());
        Integer parsedText = parseColor(textColorBox == null ? "" : textColorBox.getText());
        Integer parsedFallback = parseColor(
                fallbackColorBox == null ? "" : fallbackColorBox.getText());
        if (parsedBorder == null || parsedText == null || parsedFallback == null) {
            setStatus("Colors must be six-digit hex values.", false);
            return;
        }
        color = parsedBorder & 0xFFFFFF;
        textColor = 0xFF000000 | (parsedText & 0xFFFFFF);
        fallbackColor = 0xFF000000 | (parsedFallback & 0xFFFFFF);
        if (!ClientPlayNetworking.canSend(SaveEditorC2SPayload.ID)) {
            setStatus("The server does not support editor saving.", false);
            return;
        }
        ClientPlayNetworking.send(new SaveEditorC2SPayload(handler.pos(), buildState()));
        setStatus("Saving...", true);
    }

    /**
     * Editable fields come from the draft; the anchor readouts are echoed from the last
     * state the server sent because the wand, not this screen, owns them.
     */
    private MapEditorState buildState() {
        int low = playersSlider == null ? Math.max(1, minPlayers) : playersSlider.low();
        int high = playersSlider == null ? Math.max(low, maxPlayers) : playersSlider.high();
        return new MapEditorState(
                mapId, mapName, author, iconPath, color,
                textColor, fallbackColor, blurhash, iconBytes, backgroundBytes,
                low, high, timeOfDay, rooms,
                mapEffect, steelDoorsLocked,
                readoutArrivalCount, readoutHasSelection);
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

    private void removeVisibleRoom(int slot) {
        removeRoom(roomIndexAt(slot));
    }

    private void removeRoom(int index) {
        if (index < 0 || index >= rooms.size()) return;
        List<String> next = new ArrayList<>(rooms);
        String removed = next.remove(index);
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
    public boolean mouseScrolled(double mouseX, double mouseY,
                                 double horizontalAmount, double verticalAmount) {
        if (activeTab == Tab.ROOMS && verticalAmount != 0 && overRoomList(mouseX, mouseY)) {
            // Wheel up moves towards the first room; the call clamps at both ends.
            scrollRooms(verticalAmount > 0 ? -1 : 1);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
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
        // Ctrl+1..N jump between tabs so the editor stays usable without a pointer.
        if (hasControlDown() && keyCode >= GLFW.GLFW_KEY_1
                && keyCode < GLFW.GLFW_KEY_1 + TABS.length) {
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
            case ROOMS -> drawRoomsTab(context);
            case ITEMS -> drawItemsTab(context);
            case LOOK -> drawLookTab(context);
        }
        drawStatus(context);
    }

    private void drawMapTab(DrawContext context) {
        drawLabel(context, "Id", LEFT_LABEL_X, MAP_ROW_Y);
        drawLabel(context, "Name", RIGHT_LABEL_X, MAP_ROW_Y);
        drawLabel(context, "Author", LEFT_LABEL_X, MAP_ROW_Y + MAP_ROW_PITCH);
        drawLabel(context, "Players", RIGHT_LABEL_X, MAP_PLAYER_ROW_Y);
        context.drawText(textRenderer, "Arrival points: " + readoutArrivalCount,
                LEFT_LABEL_X, MAP_ARRIVALS_Y, 0x404040, false);
        context.drawText(textRenderer,
                readoutHasSelection
                        ? "Play area: the wand selection."
                        : "Play area: no wand selection yet.",
                LEFT_LABEL_X, MAP_HINT_Y, 0x707070, false);
        context.drawText(textRenderer,
                "Icon, colors and background live on the Look tab.",
                LEFT_LABEL_X, MAP_HINT_Y + 10, 0x707070, false);
    }

    private void drawRoomsTab(DrawContext context) {
        for (int slot = 0; slot < ROOM_VISIBLE; slot++) {
            int index = roomIndexAt(slot);
            if (index < 0 || index >= rooms.size()) continue;
            String name = textRenderer.trimToWidth(rooms.get(index), ROOM_NAME_W);
            context.drawText(textRenderer, name,
                    ROOM_COLUMN_X + roomSlotColumn(slot) * ROOM_COLUMN_PITCH,
                    ROOM_LIST_Y + 2 + roomSlotRow(slot) * ROOM_ROW_PITCH,
                    0x404040, false);
        }
        if (rooms.isEmpty()) {
            context.drawText(textRenderer, "No rooms yet.", ROOM_COLUMN_X,
                    ROOM_LIST_Y + 2, 0x707070, false);
        }
        if (rooms.size() > ROOM_VISIBLE) {
            context.drawText(textRenderer,
                    rooms.size() + " room(s) - scroll for more",
                    ROOM_COLUMN_X, ROOM_MORE_Y, 0x707070, false);
        }
        context.drawText(textRenderer, "Scan reads loaded chunks only.",
                ROOM_COLUMN_X, 184, 0x707070, false);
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

    private void drawLookTab(DrawContext context) {
        syncLookColors();
        MapCardRenderer.Style style = new MapCardRenderer.Style(
                color, textColor, fallbackColor, blurhash,
                MapVisualsCache.iconTexture(mapId),
                MapVisualsCache.backgroundTexture(mapId));

        drawLookPreview(context, LOOK_ICON_X, LOOK_ICON_Y,
                LOOK_ICON_SIZE, LOOK_ICON_SIZE,
                MapVisualsCache.iconTexture(mapId), fallbackColor, "No icon");
        drawLookPreview(context, LOOK_BACKGROUND_X, LOOK_BACKGROUND_Y,
                LOOK_BACKGROUND_W, LOOK_BACKGROUND_H,
                MapVisualsCache.backgroundTexture(mapId), fallbackColor, "No background");

        drawColorRow(context, "Text", LOOK_COLOR_LEFT_X, LOOK_COLOR_ROW_1_Y, textColor);
        drawColorRow(context, "Border", LOOK_COLOR_RIGHT_X, LOOK_COLOR_ROW_1_Y, color);
        drawColorRow(context, "Fallback", LOOK_COLOR_LEFT_X, LOOK_COLOR_ROW_2_Y,
                fallbackColor);

        // The row-2 right half is the only free area left of the Save button, so the
        // blurhash note lives there instead of under the fields.
        String hint = "Blurhash: " + (blurhash.isBlank() ? "none" : blurhash);
        context.drawText(textRenderer, textRenderer.trimToWidth(hint, LOOK_HINT_W),
                LOOK_HINT_X, LOOK_HINT_Y, 0x707070, false);

        // The renderer works in screen space (it scissors the rounded corners), while
        // drawForeground runs translated by the panel origin; cancel that translation so
        // fills, text and scissors all agree on the same coordinates.
        context.getMatrices().push();
        context.getMatrices().translate(-x, -y, 0.0f);
        MapCardRenderer.drawRouletteCard(context, textRenderer,
                x + LOOK_RIGHT_X, y + LOOK_ROULETTE_Y, LOOK_RIGHT_W, LOOK_ROULETTE_H,
                previewName(), true, style);
        MapCardRenderer.drawVoteCard(context, textRenderer,
                x + LOOK_RIGHT_X, y + LOOK_VOTE_Y, LOOK_RIGHT_W, LOOK_VOTE_H,
                previewName(), previewAuthor(), 0, false, style);
        context.getMatrices().pop();
    }

    /**
     * Applies valid hex fields to the live preview on every frame. A partially typed value
     * is ignored, so the last complete color stays visible while editing.
     */
    private void syncLookColors() {
        if (textColorBox == null) return;
        Integer border = parseColor(borderColorBox.getText());
        if (border != null) {
            color = border & 0xFFFFFF;
        }
        Integer text = parseColor(textColorBox.getText());
        if (text != null) {
            textColor = 0xFF000000 | (text & 0xFFFFFF);
        }
        Integer fallback = parseColor(fallbackColorBox.getText());
        if (fallback != null) {
            fallbackColor = 0xFF000000 | (fallback & 0xFFFFFF);
        }
    }

    private void drawLookPreview(DrawContext context, int previewX, int previewY,
                                 int width, int height, Identifier texture,
                                 int fallback, String emptyText) {
        context.fill(previewX, previewY, previewX + width, previewY + height, 0xFF8B8B8B);
        context.fill(previewX + 1, previewY + 1, previewX + width - 1, previewY + height - 1,
                opaque(fallback));
        if (texture != null) {
            context.drawTexture(texture, previewX + 1, previewY + 1,
                    0.0f, 0.0f, width - 2, height - 2, width - 2, height - 2);
        } else {
            context.drawCenteredTextWithShadow(textRenderer, emptyText,
                    previewX + width / 2, previewY + height / 2 - 4, 0xFFB0B0B0);
        }
        context.drawBorder(previewX, previewY, width, height, 0xFF373737);
    }

    private void drawColorRow(DrawContext context, String label, int groupX, int rowY,
                              int argb) {
        context.drawText(textRenderer, textRenderer.trimToWidth(label, LOOK_COLOR_LABEL_W),
                groupX, rowY + 4, 0x404040, false);
        int swatchX = groupX + LOOK_COLOR_SWATCH_OFFSET;
        int swatchY = rowY + 2;
        context.fill(swatchX, swatchY, swatchX + LOOK_COLOR_SWATCH,
                swatchY + LOOK_COLOR_SWATCH, opaque(argb));
        context.drawBorder(swatchX, swatchY, LOOK_COLOR_SWATCH, LOOK_COLOR_SWATCH,
                0xFF373737);
    }

    private String previewName() {
        return mapName.isBlank() ? "My Map" : mapName;
    }

    private String previewAuthor() {
        return author.isBlank() ? "you" : author;
    }

    private void drawStatus(DrawContext context) {
        boolean items = activeTab == Tab.ITEMS;
        int statusX = items ? ITEM_STATUS_X : PAGE_STATUS_X;
        int statusY = items ? ITEM_STATUS_Y : PAGE_STATUS_Y;
        // The Look tab's right column starts at x=270; keep the status text clear of it.
        int width = items ? 78 : activeTab == Tab.LOOK ? 170 : 240;
        int color = statusSuccess ? 0x006400 : 0xAA0000;
        if (activeTab == Tab.MAP) {
            // Save, Load, Paste and the conditional Cancel occupy the row the status used.
            // Problems still reach the player through chat; the line here shows the status.
            context.drawText(textRenderer,
                    textRenderer.trimToWidth(status, backgroundWidth - 2 * LEFT_LABEL_X),
                    LEFT_LABEL_X, MAP_STATUS_Y, color, false);
            return;
        }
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

    private Text timeText() {
        return Text.literal("Time: " + TIME_LABELS[timeIndexOf(timeOfDay)]);
    }

    private static int timeIndexOf(int ticks) {
        int snapped = MapVariables.snapTimeOfDay(ticks);
        for (int i = 0; i < TIME_PRESETS.length; i++) {
            if (TIME_PRESETS[i] == snapped) return i;
        }
        return 0;
    }

    private static int nextTimePreset(int ticks) {
        return TIME_PRESETS[(timeIndexOf(ticks) + 1) % TIME_PRESETS.length];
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
