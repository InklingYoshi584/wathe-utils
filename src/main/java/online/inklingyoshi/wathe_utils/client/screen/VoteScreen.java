package online.inklingyoshi.wathe_utils.client.screen;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.texture.TextureManager;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.client.LobbyClientState;
import online.inklingyoshi.wathe_utils.network.ResultS2CPayload;
import online.inklingyoshi.wathe_utils.network.VoteC2SPayload;
import online.inklingyoshi.wathe_utils.network.VoteS2CPayload;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The open map vote: a dark panel with one card per candidate, its live tally and the
 * player's current choice. Clicking a card casts that ballot; the server remains the
 * authority on whether the vote counts, so the screen only mirrors the payloads it gets.
 *
 * <p>Map icons are decoded on demand from payload bytes. A card whose map has no icon
 * bytes (the vote payload only carries display data) simply draws a placeholder.
 */
public final class VoteScreen extends Screen {

    private static final int MARGIN = 24;
    private static final int GAP = 8;
    private static final int GRID_TOP = 66;
    private static final int CARD_H = 74;
    private static final int ICON = 48;
    private static final int MIN_CARD_W = 170;
    private static final int MAX_CARD_W = 260;
    private static final int MAX_COLUMNS = 4;

    private static final Map<String, Identifier> ICON_TEXTURES = new HashMap<>();
    private static final AtomicInteger NEXT_TEXTURE_ID = new AtomicInteger();

    private String selectedMapId;

    public VoteScreen() {
        super(Text.literal("Map Vote"));
    }

    /** Called for every tally update while this screen is open. */
    public void apply(VoteS2CPayload payload) {
        if (selectedMapId != null && payload.entries().stream()
                .noneMatch(entry -> selectedMapId.equals(entry.id()))) {
            selectedMapId = null;
        }
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, width, height, 0xD0101018);

        int seconds = LobbyClientState.secondsLeft();
        if (seconds <= 0) {
            seconds = LobbyClientState.voteSecondsLeft();
        }
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, 18, 0xFFFFFFFF);
        context.drawCenteredTextWithShadow(textRenderer,
                "Voting closes in " + seconds + "s", width / 2, 36, 0xFFB0B0C4);

        List<CardSlot> slots = layoutCards();
        if (slots.isEmpty()) {
            context.drawCenteredTextWithShadow(textRenderer,
                    "Waiting for candidates...", width / 2, height / 2, 0xFFB0B0C4);
        } else if (width > MARGIN * 2 && height - MARGIN > GRID_TOP) {
            context.enableScissor(MARGIN, GRID_TOP, width - MARGIN, height - MARGIN);
            for (CardSlot slot : slots) {
                drawCard(context, slot, mouseX, mouseY);
            }
            context.disableScissor();
        }

        context.drawCenteredTextWithShadow(textRenderer,
                "Click a map to vote.", width / 2, height - 16, 0xFF808090);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            for (CardSlot slot : layoutCards()) {
                if (mouseX >= slot.x() && mouseX < slot.x() + slot.width()
                        && mouseY >= slot.y() && mouseY < slot.y() + CARD_H) {
                    selectedMapId = slot.entry().id();
                    if (ClientPlayNetworking.canSend(VoteC2SPayload.ID)) {
                        ClientPlayNetworking.send(new VoteC2SPayload(selectedMapId));
                    }
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // Esc may only close the screen after the server accepted a ballot; the repeating
        // phase snapshot would otherwise reopen an unvoted screen on the next second.
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && !LobbyClientState.voted()) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return LobbyClientState.voted();
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void close() {
        MinecraftClient client = this.client;
        if (client != null) {
            client.setScreen(null);
        }
    }

    private List<CardSlot> layoutCards() {
        List<VoteS2CPayload.Entry> entries = LobbyClientState.voteEntries();
        if (entries.isEmpty()) {
            return List.of();
        }
        int usable = Math.max(1, width - MARGIN * 2);
        int columns = Math.max(1, Math.min(MAX_COLUMNS,
                (usable + GAP) / (MIN_CARD_W + GAP)));
        int cardWidth = Math.min(MAX_CARD_W,
                Math.max(1, (usable - (columns - 1) * GAP) / columns));
        List<CardSlot> slots = new ArrayList<>(entries.size());
        for (int i = 0; i < entries.size(); i++) {
            int column = i % columns;
            int row = i / columns;
            slots.add(new CardSlot(entries.get(i),
                    MARGIN + column * (cardWidth + GAP),
                    GRID_TOP + row * (CARD_H + GAP),
                    cardWidth));
        }
        return slots;
    }

    private void drawCard(DrawContext context, CardSlot slot, int mouseX, int mouseY) {
        VoteS2CPayload.Entry entry = slot.entry();
        boolean selected = entry.id().equals(selectedMapId);
        boolean hovered = mouseX >= slot.x() && mouseX < slot.x() + slot.width()
                && mouseY >= slot.y() && mouseY < slot.y() + CARD_H;

        int fill = selected ? 0xFF1F3A5F : hovered ? 0xFF262630 : 0xF0181820;
        int border = selected ? 0xFF7FB4E8 : hovered ? 0xFF6A6A80 : 0xFF3C3C4A;
        context.fill(slot.x(), slot.y(), slot.x() + slot.width(), slot.y() + CARD_H, fill);
        context.drawBorder(slot.x(), slot.y(), slot.width(), CARD_H, border);

        int iconX = slot.x() + 8;
        int iconY = slot.y() + (CARD_H - ICON) / 2;
        drawIcon(context, entry.id(), iconFor(entry.id()), iconX, iconY, ICON);

        int textX = iconX + ICON + 8;
        int textWidth = Math.max(10, slot.width() - (textX - slot.x()) - 8);
        context.drawText(textRenderer,
                textRenderer.trimToWidth(safeName(entry.name(), entry.id()), textWidth),
                textX, slot.y() + 12, selected ? 0xFFFFFFFF : 0xFFE0E0F0, false);

        String author = entry.author() == null || entry.author().isBlank()
                ? "" : "by " + entry.author();
        context.drawText(textRenderer, textRenderer.trimToWidth(author, textWidth),
                textX, slot.y() + 28, 0xFFA0A0B0, false);

        String votes = entry.votes() == 1 ? "1 vote" : entry.votes() + " votes";
        context.drawText(textRenderer, votes, textX, slot.y() + 46,
                selected ? 0xFF9EC9FF : 0xFF9090A0, false);
    }

    /**
     * The vote payload carries no icon bytes, but the previous result does; reuse the
     * icon when its map is on the current ballot. Every other card draws a placeholder.
     */
    private byte[] iconFor(String mapId) {
        ResultS2CPayload result = LobbyClientState.result();
        if (result != null && mapId.equals(result.mapId())) {
            return result.icon();
        }
        return null;
    }

    /**
     * Decodes and registers a map icon once. The identifier is generated rather than
     * derived from the map id so similarly named maps can never collide; the cache is
     * keyed by the map id and the bytes themselves.
     */
    static Identifier iconTexture(String mapId, byte[] icon) {
        if (icon == null || icon.length == 0) {
            return null;
        }
        String key = mapId + "@" + Arrays.hashCode(icon);
        MinecraftClient client = MinecraftClient.getInstance();
        TextureManager textures = client.getTextureManager();
        Identifier cached = ICON_TEXTURES.get(key);
        if (cached != null) {
            if (textures.getTexture(cached) != null) {
                return cached;
            }
            ICON_TEXTURES.remove(key);
        }

        NativeImage image = null;
        try {
            image = NativeImage.read(icon);
            NativeImageBackedTexture texture = new NativeImageBackedTexture(image);
            image = null;
            Identifier id = Identifier.of(WatheUtils.MOD_ID,
                    "vote_icon/" + NEXT_TEXTURE_ID.incrementAndGet());
            try {
                textures.registerTexture(id, texture);
                texture.upload();
            } catch (RuntimeException e) {
                texture.close();
                throw e;
            }
            ICON_TEXTURES.put(key, id);
            return id;
        } catch (IOException | RuntimeException e) {
            if (image != null) {
                image.close();
            }
            WatheUtils.LOGGER.warn("Could not load the icon for map {}", mapId, e);
            return null;
        }
    }

    /** Draws a decoded icon, or a plain placeholder when no usable bytes exist. */
    static void drawIcon(DrawContext context, String mapId, byte[] icon, int x, int y, int size) {
        Identifier texture = iconTexture(mapId, icon);
        if (texture == null) {
            context.fill(x, y, x + size, y + size, 0xFF2A2A34);
            context.drawBorder(x, y, size, size, 0xFF555566);
            return;
        }
        context.drawTexture(texture, x, y, 0.0f, 0.0f, size, size, size, size);
    }

    static String safeName(String name, String fallback) {
        return name == null || name.isBlank() ? fallback : name;
    }

    private record CardSlot(VoteS2CPayload.Entry entry, int x, int y, int width) {
    }
}
