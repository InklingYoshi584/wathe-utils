package online.inklingyoshi.wathe_utils.client.screen;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.client.LobbyClientState;
import online.inklingyoshi.wathe_utils.network.ResultS2CPayload;
import online.inklingyoshi.wathe_utils.network.VoteS2CPayload;

import java.util.ArrayList;
import java.util.List;

/**
 * The result scroll: the vote's cards travel left-to-right and decelerate onto the
 * winning map for the number of seconds the server announced, then the screen closes
 * itself. It is a pure overlay: it draws above the world, pauses nothing and offers no
 * widgets, so closing it (or waiting it out) immediately returns normal input.
 */
public final class RouletteScreen extends Screen {

    private static final int CARD_W = 200;
    private static final int CARD_H = 96;
    private static final int GAP = 12;
    private static final int ICON = 56;

    /** Three copies of the card row give the strip enough cards to travel through. */
    private static final int CYCLES = 3;

    private final long startedAtNanos;
    private final long durationNanos;
    private boolean finished;

    public RouletteScreen(int seconds) {
        super(Text.literal("Round Result"));
        this.startedAtNanos = System.nanoTime();
        this.durationNanos = Math.max(0, seconds) * 1_000_000_000L;
        WatheUtils.LOGGER.info(
                "Roulette screen opened for {}s", seconds);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, width, height, 0xB8101018);

        List<Card> cards = cards();
        int count = cards.size();
        int pitch = CARD_W + GAP;
        double progress = progress();
        int chosenIndex = chosenIndex(cards);
        int finalIndex = count + chosenIndex;
        double finalOffset = finalIndex * pitch + CARD_W / 2.0 - width / 2.0;
        double travel = count * pitch;
        double offset = finalOffset + travel * Math.pow(1.0 - progress, 3.0);

        int cardY = height / 2 - CARD_H / 2;
        ResultS2CPayload result = LobbyClientState.result();
        for (int i = 0; i < count * CYCLES; i++) {
            int x = (int) Math.round(width / 2.0 - CARD_W / 2.0 + i * pitch - offset);
            if (x + CARD_W < 0 || x > width) {
                continue;
            }
            Card card = cards.get(i % count);
            boolean picked = result != null && card.id().equals(result.mapId());
            boolean centered = Math.abs((x + CARD_W / 2.0) - width / 2.0) < pitch / 2.0;
            drawCard(context, x, cardY, card, picked && centered);
        }

        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, 22, 0xFFFFFFFF);
        if (result != null) {
            context.drawCenteredTextWithShadow(textRenderer,
                    VoteScreen.safeName(result.name(), result.mapId()),
                    width / 2, 38, 0xFFC0C0D0);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (!finished && System.nanoTime() - startedAtNanos >= durationNanos) {
            close();
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public void close() {
        finished = true;
        WatheUtils.LOGGER.info("Roulette screen closed");
        MinecraftClient client = this.client;
        if (client != null) {
            client.setScreen(null);
        }
    }

    private double progress() {
        if (durationNanos <= 0) {
            return 1.0;
        }
        return Math.max(0.0, Math.min(1.0,
                (System.nanoTime() - startedAtNanos) / (double) durationNanos));
    }

    /**
     * The cards the vote showed, with the announced map carrying the payload's icon.
     * When the tally is missing (for example after a reconnect) the result itself is
     * enough for a single card, so this never returns an empty list.
     */
    private List<Card> cards() {
        List<VoteS2CPayload.Entry> entries = LobbyClientState.voteEntries();
        ResultS2CPayload result = LobbyClientState.result();
        List<Card> cards = new ArrayList<>(Math.max(1, entries.size()));
        for (VoteS2CPayload.Entry entry : entries) {
            cards.add(new Card(entry.id(), entry.name(), entry.author(), null));
        }
        if (result != null) {
            Card winner = new Card(result.mapId(), result.name(), result.author(), result.icon());
            int index = indexOf(cards, result.mapId());
            if (index >= 0) {
                cards.set(index, winner);
            } else {
                cards.add(winner);
            }
        }
        if (cards.isEmpty()) {
            cards.add(new Card("", "Round", "", null));
        }
        return cards;
    }

    private int chosenIndex(List<Card> cards) {
        ResultS2CPayload result = LobbyClientState.result();
        if (result != null) {
            int index = indexOf(cards, result.mapId());
            if (index >= 0) {
                return index;
            }
        }
        return 0;
    }

    private static int indexOf(List<Card> cards, String mapId) {
        for (int i = 0; i < cards.size(); i++) {
            if (cards.get(i).id().equals(mapId)) {
                return i;
            }
        }
        return -1;
    }

    private void drawCard(DrawContext context, int x, int y, Card card, boolean highlighted) {
        context.fill(x, y, x + CARD_W, y + CARD_H,
                highlighted ? 0xF02A2410 : 0xE020202A);
        context.drawBorder(x, y, CARD_W, CARD_H,
                highlighted ? 0xFFFFD24A : 0xFF555566);

        int iconX = x + 12;
        int iconY = y + (CARD_H - ICON) / 2;
        VoteScreen.drawIcon(context, card.id(), card.icon(), iconX, iconY, ICON);

        int textX = iconX + ICON + 10;
        int textWidth = Math.max(10, CARD_W - (textX - x) - 10);
        context.drawText(textRenderer,
                textRenderer.trimToWidth(VoteScreen.safeName(card.name(), card.id()), textWidth),
                textX, y + 20, highlighted ? 0xFFFFF0B0 : 0xFFFFFFFF, false);

        String author = card.author() == null || card.author().isBlank()
                ? "" : "by " + card.author();
        context.drawText(textRenderer, textRenderer.trimToWidth(author, textWidth),
                textX, y + 38, 0xFFA0A0B0, false);

        if (highlighted) {
            context.drawText(textRenderer, "CHOSEN", textX, y + 58, 0xFFFFD24A, false);
        }
    }

    private record Card(String id, String name, String author, byte[] icon) {
    }
}
