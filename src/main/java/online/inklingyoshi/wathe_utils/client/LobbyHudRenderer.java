package online.inklingyoshi.wathe_utils.client;

import dev.doctor4t.ratatouille.util.TextUtils;
import dev.doctor4t.wathe.api.Role;
import dev.doctor4t.wathe.cca.GameWorldComponent;
import dev.doctor4t.wathe.game.GameFunctions;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;

/**
 * Draws the lobby phase in the two-line slot Wathe's own lobby HUD used, plus the bottom
 * left credits block Wathe would have drawn there. {@code LobbyPlayersRendererMixin}
 * cancels Wathe's renderer once a phase snapshot exists; this callback owns the visuals
 * from then on, so the HUD shows our countdown and the Wathe credits stay intact.
 */
public final class LobbyHudRenderer {

    private static final int WHITE = 0xFFFFFFFF;
    private static final int TEAL = 0xFF00BC16;
    private static final int GRAY = 0xFFAAAAAA;

    /**
     * Wathe's role announcement runs its welcome window for 280 ticks (RoundTextRenderer
     * .startWelcome sets welcomeTime = 280) and paints the screen black; the alive line waits
     * for it so the counter never floats over the start card and appears only once the round
     * is really on.
     */
    private static final int WELCOME_TICKS = 280;

    /** Ticks over which the alive line fades in as the welcome black screen ends. */
    private static final int FADE_TICKS = 20;

    /**
     * Vertical offset of the alive line during a round. Wathe's timer owns the top-centre
     * slot (its TimeRenderer draws the digits there), so the counter sits just below it
     * instead of on top of the digits.
     */
    private static final int ALIVE_LINE_Y = 30;

    /** Wathe's own literal, used when its translation key is untranslated. */
    private static final String CREDITS_FALLBACK =
            "Thank you for playing The Last Voyage of the Harpy Express!\n"
                    + "Me and my team spent a lot of time working\n"
                    + "on this mod and we hope you enjoy it.\n"
                    + "If you do and wish to make a video or stream\n"
                    + "please make sure to credit my channel,\n"
                    + "video and the mod page!\n"
                    + " - RAT / doctor4t";

    private static boolean registered;
    private static int runningTicks;

    private LobbyHudRenderer() {
    }

    /** Registers the HUD hook once, so a repeated client init cannot stack listeners. */
    public static void register() {
        if (registered) return;
        registered = true;
        HudRenderCallback.EVENT.register((drawContext, tickCounter) -> render(drawContext));
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK
                .register(client -> tick());
    }

    /** Counts how long the round has been running, which the start screen gates on. */
    private static void tick() {
        runningTicks = "RUNNING".equals(LobbyClientState.phase()) ? runningTicks + 1 : 0;
    }

    private static void render(DrawContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null) return;
        if (!LobbyClientState.hasSnapshot()) return;

        TextRenderer renderer = client.textRenderer;
        MatrixStack matrices = context.getMatrices();
        matrices.push();
        matrices.translate(context.getScaledWindowWidth() / 2f, 6, 0);

        String phase = LobbyClientState.phase();
        if ("RUNNING".equals(phase)) {
            // The role card owns the screen for the first moments of the round; the alive
            // line fades in as that black banner goes away, over the last FADE_TICKS of it.
            int fadeStart = WELCOME_TICKS - FADE_TICKS;
            if (runningTicks <= fadeStart) {
                matrices.pop();
                return;
            }
            // A living participant gets no ready item and needs no lobby line; only the
            // role-less, the eliminated and spectators see how many players are left.
            if (isLivingParticipant(client)) {
                matrices.pop();
                return;
            }
            float progress = Math.min(1.0F, (runningTicks - fadeStart) / (float) FADE_TICKS);
            int alpha = Math.round(255.0F * progress);
            drawCentered(context, renderer,
                    Text.translatable("hud.wathe_utils.phase.running", LobbyClientState.alive()),
                    ALIVE_LINE_Y, (alpha << 24) | 0x00FFFFFF);
            matrices.pop();
            return;
        }

        int online = 0;
        ClientPlayNetworkHandler network = client.getNetworkHandler();
        if (network != null) {
            online = network.getPlayerList().size();
        }
        drawCentered(context, renderer, Text.translatable("hud.wathe_utils.phase.players_ready",
                LobbyClientState.ready(), online), 0, WHITE);

        Text detail = detailLine(phase);
        if (detail != null) {
            int color = "IDLE".equals(phase) ? GRAY : TEAL;
            drawCentered(context, renderer, detail, 10, color);
        }
        matrices.pop();
    }

    /**
     * The client half of {@code LobbyContent.isLivingParticipant}: the same role,
     * elimination and spectator-mode checks, read from the synced world component and the
     * local player so both sides agree on who is taking part in the round.
     */
    private static boolean isLivingParticipant(MinecraftClient client) {
        if (client.player == null || client.world == null) return false;
        GameWorldComponent game = GameWorldComponent.KEY.get(client.world);
        Role role = game == null ? null : game.getRole(client.player);
        return role != null && !GameFunctions.isPlayerEliminated(client.player)
                && !client.player.isSpectator();
    }

    private static Text detailLine(String phase) {
        int seconds = LobbyClientState.secondsLeft();
        return switch (phase) {
            case "IDLE" -> LobbyClientState.ready() < LobbyClientState.minPlayers()
                    ? Text.translatable("hud.wathe_utils.phase.waiting",
                            LobbyClientState.ready(), LobbyClientState.minPlayers())
                    : null;
            case "COOLDOWN" -> Text.translatable("hud.wathe_utils.phase.voting_starts", seconds);
            case "VOTING" -> Text.translatable("hud.wathe_utils.phase.voting_ends", seconds);
            case "PASTING" -> Text.translatable("hud.wathe_utils.phase.pasting");
            case "WARMUP" -> Text.translatable("hud.wathe_utils.phase.round_starts", seconds);
            case "STARTING" -> Text.translatable("hud.wathe_utils.phase.starting");
            default -> null;
        };
    }

    /**
     * Wathe's bottom-left credits block, reproduced because cancelling its renderer removes
     * it. The caller only reaches this while Wathe's game is not running, matching Wathe's
     * own guard.
     */
    public static void renderCredits(DrawContext context, TextRenderer renderer) {
        MatrixStack matrices = context.getMatrices();
        matrices.push();
        matrices.translate(0, context.getScaledWindowHeight(), 0);
        matrices.scale(0.75f, 0.75f, 1f);

        int line = 0;
        MutableText thanks = Text.translatable("credits.wathe.thank_you");
        if (!thanks.getString().contains(" - RAT / doctor4t")) {
            thanks = Text.literal(CREDITS_FALLBACK);
        }
        for (Text text : TextUtils.getWithLineBreaks(thanks)) {
            line++;
            context.drawTextWithShadow(renderer, text, 10, -90 + 10 * line, WHITE);
        }
        matrices.pop();
    }

    /** Draws at x=0, which is the screen centre inside the translated HUD matrix. */
    private static void drawCentered(DrawContext context, TextRenderer renderer, Text text,
                                     int y, int color) {
        context.drawTextWithShadow(renderer, text, -renderer.getWidth(text) / 2, y, color);
    }
}
