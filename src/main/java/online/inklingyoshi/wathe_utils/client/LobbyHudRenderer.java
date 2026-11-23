package online.inklingyoshi.wathe_utils.client;

import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/**
 * One top-centre line mirroring the lobby countdown. Wathe's own autostart line is
 * suppressed by the server, so the client draws the phase it already receives for the
 * vote screen; phases with nothing to wait for (IDLE, RUNNING) draw nothing.
 */
public final class LobbyHudRenderer {

    /** Below Wathe's "Players boarded" line. */
    private static final int Y = 34;

    private static boolean registered;

    private LobbyHudRenderer() {
    }

    /** Registers the HUD hook once, so a repeated client init cannot stack listeners. */
    public static void register() {
        if (registered) return;
        registered = true;
        HudRenderCallback.EVENT.register((drawContext, tickCounter) -> render(drawContext));
    }

    private static void render(DrawContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null) return;

        int seconds = LobbyClientState.secondsLeft();
        Text line = switch (LobbyClientState.phase()) {
            case "VOTING" -> Text.translatable("hud.wathe_utils.phase.voting_ends", seconds);
            case "PASTING" -> Text.translatable("hud.wathe_utils.phase.pasting");
            case "WARMUP" -> Text.translatable("hud.wathe_utils.phase.round_starts", seconds);
            default -> null;
        };
        if (line == null) return;

        context.drawCenteredTextWithShadow(client.textRenderer, line,
                context.getScaledWindowWidth() / 2, Y, 0xFFFFFFFF);
    }
}
