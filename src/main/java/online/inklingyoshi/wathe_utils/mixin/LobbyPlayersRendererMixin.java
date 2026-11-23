package online.inklingyoshi.wathe_utils.mixin;

import dev.doctor4t.wathe.cca.GameWorldComponent;
import dev.doctor4t.wathe.client.gui.LobbyPlayersRenderer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import online.inklingyoshi.wathe_utils.client.LobbyClientState;
import online.inklingyoshi.wathe_utils.client.LobbyHudRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces Wathe's lobby HUD once this client knows the lobby phase. Wathe's own renderer
 * only understands its autostart line, which the server suppresses; our HUD draws the
 * phase and vote countdown instead. Cancelling the whole method also removes Wathe's
 * bottom-left credits, so they are redrawn here under the same "game is not running"
 * guard.
 */
@Mixin(LobbyPlayersRenderer.class)
public abstract class LobbyPlayersRendererMixin {

    @Inject(method = "renderHud", at = @At("HEAD"), cancellable = true)
    private static void watheUtils$replaceLobbyHud(TextRenderer renderer, ClientPlayerEntity player,
                                                   DrawContext context, CallbackInfo ci) {
        if (!LobbyClientState.hasSnapshot()) return;
        ci.cancel();

        MinecraftClient client = MinecraftClient.getInstance();
        if (client.world == null) return;
        GameWorldComponent game = GameWorldComponent.KEY.get(client.world);
        if (game == null || game.isRunning()) return;
        LobbyHudRenderer.renderCredits(context, renderer);
    }
}
