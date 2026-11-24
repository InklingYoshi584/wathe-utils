package online.inklingyoshi.wathe_utils.client.screen;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.client.LobbyClientState;
import online.inklingyoshi.wathe_utils.client.MapVisualsCache;
import online.inklingyoshi.wathe_utils.client.ui.MapCardRenderer;
import online.inklingyoshi.wathe_utils.network.ResultS2CPayload;
import online.inklingyoshi.wathe_utils.network.VoteS2CPayload;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * The result HUD: a transparent vertical strip of the vote's cards spins down the right
 * edge, stops once on a random card the draw does not keep, then eases onto the announced
 * winner and holds it in the fixed centre frame until the screen closes itself.
 *
 * <p>The strip is a pure overlay. It pauses nothing and, apart from swallowing Esc and
 * clicks so the draw cannot be dismissed early, takes no input. Card widths scale with the
 * window and every card is drawn by {@link MapCardRenderer}; map images come from
 * {@link MapVisualsCache}, while the winner's background is requested on demand and the
 * blurhash fills in until it arrives.
 */
public final class RouletteScreen extends Screen {

    /** Gap between the card column and the right screen edge. */
    private static final int RIGHT_MARGIN = 12;
    /** Padding of the fixed selection frame around the settled card. */
    private static final int FRAME_PAD = 5;
    private static final int FRAME_THICKNESS = 2;

    private static final double CARD_WIDTH_RATIO = 0.125;
    private static final int MIN_CARD_WIDTH = 88;
    private static final int MAX_CARD_WIDTH = 160;
    /** 4:3 tiles: width is four thirds of the height. */
    private static final double CARD_HEIGHT_RATIO = 0.75;
    private static final double CARD_GAP_RATIO = 0.08;
    private static final int MIN_CARD_GAP = 4;

    /** Minimum number of cards the spin travels before the fake stop. */
    private static final int MIN_SPIN_CARDS = 24;
    private static final double FAKE_STOP_FRACTION = 0.70;
    private static final int PAUSE_MAX_MS = 200;
    private static final double PAUSE_FRACTION = 0.08;
    private static final int FINAL_EASE_MAX_MS = 450;
    private static final double FINAL_EASE_FRACTION = 0.20;

    private static final int DEFAULT_ACCENT = 0xFFFFD24A;
    private static final int DEFAULT_TEXT = 0xFFFFFFFF;
    private static final int DEFAULT_FALLBACK = 0xFF20202A;

    private final long startedAtNanos;
    private final long durationNanos;
    private final double spinEndMs;
    private final double finalStartMs;
    private final double finalEndMs;

    private final List<Card> cards;
    private final MapCardRenderer.Style[] styles;
    private final int winnerIndex;
    /** Fractional strip position at the end of the deceleration (negative: cards move down). */
    private final double fakeStrip;
    /** Fractional strip position that puts the winner at the frame. */
    private final double winnerStrip;

    private boolean finished;

    public RouletteScreen(int seconds) {
        super(Text.literal("Round Result"));
        this.startedAtNanos = System.nanoTime();
        this.durationNanos = Math.max(0, seconds) * 1_000_000_000L;

        double durationMs = this.durationNanos / 1_000_000.0;
        double pauseMs = Math.min(PAUSE_MAX_MS, PAUSE_FRACTION * durationMs);
        double finalEaseMs = Math.min(FINAL_EASE_MAX_MS, FINAL_EASE_FRACTION * durationMs);
        // The spin stops at 70% of the run when the duration leaves room for the fake
        // stop and the final ease; a short duration squeezes the spin instead.
        double spinMs = Math.min(FAKE_STOP_FRACTION * durationMs,
                durationMs - pauseMs - finalEaseMs);
        this.spinEndMs = Math.max(0.0, spinMs);
        this.finalStartMs = this.spinEndMs + Math.max(0.0, pauseMs);
        this.finalEndMs = this.finalStartMs + Math.max(0.0, finalEaseMs);

        this.cards = buildCards();
        int count = cards.size();
        this.winnerIndex = findWinnerIndex(cards);

        // The fake stop must land on a different card than the winner, otherwise the
        // final ease would start from the result and give it away immediately.
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int fakeIndex = 0;
        if (count > 1) {
            fakeIndex = random.nextInt(count - 1);
            if (fakeIndex >= winnerIndex) {
                fakeIndex++;
            }
        }
        // Land on the fake card after at least MIN_SPIN_CARDS cards of travel.
        int spinCards = Math.max(MIN_SPIN_CARDS, count * 4);
        int spinAlignment = Math.floorMod(-fakeIndex - spinCards, count);
        this.fakeStrip = -(spinCards + spinAlignment);
        // Moving down walks the candidates backwards, so this many cards separate the
        // fake stop from the winner; zero would be invisible, hence a full cycle.
        int finalCards = Math.floorMod(fakeIndex - winnerIndex, count);
        if (finalCards == 0) {
            finalCards = count;
        }
        this.winnerStrip = fakeStrip - finalCards;

        this.styles = new MapCardRenderer.Style[count];
        refreshStyles();

        WatheUtils.LOGGER.info("Roulette screen opened for {}s", seconds);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        int cardWidth = cardWidthForWindow();
        int cardHeight = cardHeightFor(cardWidth);
        int gap = cardGapFor(cardHeight);
        int pitch = cardHeight + gap;
        int cardX = width - RIGHT_MARGIN - cardWidth;
        int frameY = height / 2 - cardHeight / 2;

        double position = stripPosition();
        int frameSlot = (int) Math.round(position);
        int framed = Math.floorMod(frameSlot, cards.size());

        // Only the cards intersecting the window need to be drawn. The visible band is
        // one card taller than the window, plus a spare card on either side.
        int firstSlot = (int) Math.floor(position
                - (frameY + cardHeight) / (double) pitch) - 1;
        int lastSlot = (int) Math.ceil(position
                + (height - frameY) / (double) pitch) + 1;
        for (int slot = firstSlot; slot <= lastSlot; slot++) {
            int index = Math.floorMod(slot, cards.size());
            int y = (int) Math.round(frameY + (slot - position) * pitch);
            if (y + cardHeight < 0 || y > height) {
                continue;
            }
            MapCardRenderer.drawRouletteCard(context, textRenderer, cardX, y,
                    cardWidth, cardHeight, nameOf(cards.get(index)),
                    slot == frameSlot, styles[index]);
        }

        drawFrame(context, cardX - FRAME_PAD, frameY - FRAME_PAD,
                cardX + cardWidth + FRAME_PAD, frameY + cardHeight + FRAME_PAD,
                opaque(styles[framed].iconBorderColor()));
    }

    @Override
    public void tick() {
        super.tick();
        if (!finished && System.nanoTime() - startedAtNanos >= durationNanos) {
            close();
            return;
        }
        refreshStyles();
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return false;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // Esc belongs to the draw: only the announced duration may end the HUD.
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        // Clicks are swallowed rather than allowed to dismiss or interact with the HUD.
        return true;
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

    private int cardWidthForWindow() {
        int scaled = (int) Math.round(width * CARD_WIDTH_RATIO);
        return Math.max(MIN_CARD_WIDTH, Math.min(MAX_CARD_WIDTH, scaled));
    }

    private static int cardHeightFor(int cardWidth) {
        return Math.max(1, (int) Math.round(cardWidth * CARD_HEIGHT_RATIO));
    }

    private static int cardGapFor(int cardHeight) {
        return Math.max(MIN_CARD_GAP, (int) Math.round(cardHeight * CARD_GAP_RATIO));
    }

    /**
     * Fractional strip position at the frame: zero starts with the first card centred,
     * negative values have moved the strip down. The spin decelerates onto the fake
     * card, pauses there, then eases onto the winner and holds.
     */
    private double stripPosition() {
        if (durationNanos <= 0) {
            return winnerStrip;
        }
        double elapsedMs = (System.nanoTime() - startedAtNanos) / 1_000_000.0;
        if (elapsedMs < spinEndMs) {
            double u = Math.max(0.0, Math.min(1.0, elapsedMs / spinEndMs));
            return fakeStrip * easeOutCubic(u);
        }
        if (elapsedMs < finalStartMs) {
            return fakeStrip;
        }
        if (elapsedMs < finalEndMs) {
            double span = Math.max(1.0, finalEndMs - finalStartMs);
            double u = Math.max(0.0, Math.min(1.0, (elapsedMs - finalStartMs) / span));
            return fakeStrip + (winnerStrip - fakeStrip) * easeInOutCubic(u);
        }
        return winnerStrip;
    }

    /** Classic roulette deceleration: fast away from the start, slow into the fake stop. */
    private static double easeOutCubic(double u) {
        double inverse = 1.0 - u;
        return 1.0 - inverse * inverse * inverse;
    }

    /** Soft start and soft landing for the short move onto the winner. */
    private static double easeInOutCubic(double u) {
        if (u < 0.5) {
            return 4.0 * u * u * u;
        }
        double inverse = -2.0 * u + 2.0;
        return 1.0 - inverse * inverse * inverse / 2.0;
    }

    /** Refreshes the cached textures of every card; the cache itself is memory-only here. */
    private void refreshStyles() {
        for (int i = 0; i < cards.size(); i++) {
            styles[i] = styleOf(cards.get(i));
        }
        requestWinnerVisuals();
    }

    /**
     * The result screen is the last chance to fetch the announced map's background. The
     * cache applies its own rate limit, so this can be asked again every tick until the
     * image or the screen's lifetime runs out; other cards are never requested.
     */
    private void requestWinnerVisuals() {
        MapCardRenderer.Style style = styles[winnerIndex];
        if (style == null || style.backgroundTexture() != null) {
            return;
        }
        Card winner = cards.get(winnerIndex);
        if (winner.id().isBlank()) {
            return;
        }
        VoteS2CPayload.Entry entry = winner.entry();
        if (entry == null || entry.hash().isBlank()) {
            MapVisualsCache.request(winner.id());
        } else {
            MapVisualsCache.request(winner.id(), entry.hash());
        }
    }

    /**
     * The cards the vote showed, with the announced map carrying the result's naming.
     * When the tally is missing (for example after a reconnect) the result itself is
     * enough for a single card, so this never returns an empty list.
     */
    private static List<Card> buildCards() {
        List<VoteS2CPayload.Entry> entries = LobbyClientState.voteEntries();
        ResultS2CPayload result = LobbyClientState.result();
        List<Card> cards = new ArrayList<>(entries.size() + (result == null ? 0 : 1));
        for (VoteS2CPayload.Entry entry : entries) {
            cards.add(new Card(entry.id(), entry.name(), entry));
        }
        if (result != null) {
            boolean merged = false;
            for (int i = 0; i < cards.size(); i++) {
                Card card = cards.get(i);
                if (card.id().equals(result.mapId())) {
                    cards.set(i, new Card(card.id(), result.name(), card.entry()));
                    merged = true;
                    break;
                }
            }
            if (!merged) {
                cards.add(new Card(result.mapId(), result.name(), null));
            }
        }
        if (cards.isEmpty()) {
            cards.add(new Card("", "Round", null));
        }
        Collections.shuffle(cards, ThreadLocalRandom.current());
        return List.copyOf(cards);
    }

    private static int findWinnerIndex(List<Card> cards) {
        ResultS2CPayload result = LobbyClientState.result();
        if (result != null) {
            for (int i = 0; i < cards.size(); i++) {
                if (cards.get(i).id().equals(result.mapId())) {
                    return i;
                }
            }
        }
        return 0;
    }

    private static MapCardRenderer.Style styleOf(Card card) {
        VoteS2CPayload.Entry entry = card.entry();
        if (entry != null) {
            return new MapCardRenderer.Style(entry.iconBorderColor(), entry.textColor(),
                    entry.fallbackColor(), entry.blurhash(),
                    texture(card.id(), entry.hash(), true),
                    texture(card.id(), entry.hash(), false));
        }
        // A result without a tally still has whatever the cache already holds.
        return new MapCardRenderer.Style(DEFAULT_ACCENT, DEFAULT_TEXT, DEFAULT_FALLBACK, "",
                MapVisualsCache.iconTexture(card.id()),
                MapVisualsCache.backgroundTexture(card.id()));
    }

    /**
     * A hashed texture is only used when the cache still holds that exact version; the
     * hash check is memory-only, so missing images fall back to the blurhash without
     * touching the disk on every frame.
     */
    private static Identifier texture(String mapId, String hash, boolean icon) {
        if (hash != null && !hash.isBlank() && !hash.equals(MapVisualsCache.hash(mapId))) {
            return null;
        }
        return icon ? MapVisualsCache.iconTexture(mapId) : MapVisualsCache.backgroundTexture(mapId);
    }

    private static String nameOf(Card card) {
        String name = card.name();
        if (name != null && !name.isBlank()) {
            return name;
        }
        String id = card.id();
        return id == null || id.isBlank() ? "Round" : id;
    }

    private static void drawFrame(DrawContext context, int x1, int y1, int x2, int y2,
                                  int color) {
        context.fill(x1, y1, x2, y1 + FRAME_THICKNESS, color);
        context.fill(x1, y2 - FRAME_THICKNESS, x2, y2, color);
        context.fill(x1, y1 + FRAME_THICKNESS, x1 + FRAME_THICKNESS,
                y2 - FRAME_THICKNESS, color);
        context.fill(x2 - FRAME_THICKNESS, y1 + FRAME_THICKNESS, x2,
                y2 - FRAME_THICKNESS, color);
    }

    /** Map colors may be legacy zero-alpha values; make the frame visible regardless. */
    private static int opaque(int argb) {
        return (argb & 0xFF000000) == 0 ? argb | 0xFF000000 : argb;
    }

    private record Card(String id, String name, VoteS2CPayload.Entry entry) {
    }
}
