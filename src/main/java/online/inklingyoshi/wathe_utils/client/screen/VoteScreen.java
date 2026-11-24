package online.inklingyoshi.wathe_utils.client.screen;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import online.inklingyoshi.wathe_utils.client.LobbyClientState;
import online.inklingyoshi.wathe_utils.client.MapVisualsCache;
import online.inklingyoshi.wathe_utils.client.ui.MapCardRenderer;
import online.inklingyoshi.wathe_utils.network.VoteC2SPayload;
import online.inklingyoshi.wathe_utils.network.VoteS2CPayload;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * The open map vote: a dark panel with one card per candidate, its live tally and the
 * player's current choice. Clicking a card casts that ballot; the server remains the
 * authority on whether the vote counts, so the screen only mirrors the payloads it gets.
 *
 * <p>Cards are drawn by {@link MapCardRenderer#drawVoteCard} from the tally's colors and
 * blurhash plus the cached icon and background. {@link LobbyClientState} prefetches those
 * images when the vote opens; until they arrive a card shows its blurhash, or the
 * fallback color when it has none.
 */
public final class VoteScreen extends Screen {

    private static final int MARGIN = 24;
    private static final int GAP = 8;
    private static final int GRID_TOP = 66;
    private static final int CARD_H = 74;
    private static final int MIN_CARD_W = 170;
    private static final int MAX_CARD_W = 260;
    private static final int MAX_COLUMNS = 4;

    public VoteScreen() {
        super(Text.literal("Map Vote"));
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
                drawCard(context, slot);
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
                    if (ClientPlayNetworking.canSend(VoteC2SPayload.ID)) {
                        ClientPlayNetworking.send(new VoteC2SPayload(slot.entry().id()));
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

    private void drawCard(DrawContext context, CardSlot slot) {
        VoteS2CPayload.Entry entry = slot.entry();
        String voted = LobbyClientState.votedMapId();
        boolean selected = !voted.isEmpty() && voted.equals(entry.id());
        MapCardRenderer.drawVoteCard(context, textRenderer,
                slot.x(), slot.y(), slot.width(), CARD_H,
                safeName(entry.name(), entry.id()), entry.author(), entry.votes(),
                selected, styleOf(entry));
    }

    /** The entry's colors and blurhash plus whatever visuals the cache already holds. */
    private static MapCardRenderer.Style styleOf(VoteS2CPayload.Entry entry) {
        return new MapCardRenderer.Style(entry.iconBorderColor(), entry.textColor(),
                entry.fallbackColor(), entry.blurhash(),
                MapVisualsCache.iconTexture(entry.id(), entry.hash()),
                MapVisualsCache.backgroundTexture(entry.id()));
    }

    static String safeName(String name, String fallback) {
        return name == null || name.isBlank() ? fallback : name;
    }

    private record CardSlot(VoteS2CPayload.Entry entry, int x, int y, int width) {
    }
}
