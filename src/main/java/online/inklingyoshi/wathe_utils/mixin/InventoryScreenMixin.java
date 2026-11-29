package online.inklingyoshi.wathe_utils.mixin;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import online.inklingyoshi.wathe_utils.client.LobbyClientState;
import online.inklingyoshi.wathe_utils.client.screen.VoteScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds a "Change vote" button to the inventory while a vote is open and this player has
 * already voted. The vote screen closes on the first accepted ballot, so this is the way
 * back into it without a chat command.
 */
@Mixin(InventoryScreen.class)
public abstract class InventoryScreenMixin {

    @Inject(method = "init", at = @At("TAIL"))
    private void watheUtils$addSpectatorButtons(CallbackInfo ci) {
        Screen screen = (Screen) (Object) this;
        if (LobbyClientState.voting() && LobbyClientState.voted()) {
            addButton(screen, "Change vote", screen.height / 2 + 88, pressed -> {
                // The inventory can stay open while the vote closes; do not open a screen for
                // a ballot the server no longer accepts.
                if (!LobbyClientState.voting() || !LobbyClientState.voted()) return;
                MinecraftClient.getInstance().setScreen(new VoteScreen());
            });
        }
        if (watheUtils$spectatingRound()) {
            addButton(screen, "Return to lobby", screen.height / 2 + (LobbyClientState.voting() ? 112 : 88),
                    pressed -> {
                        MinecraftClient client = MinecraftClient.getInstance();
                        if (client.getNetworkHandler() != null) {
                            client.getNetworkHandler().sendChatCommand("wathe_utils lobby");
                        }
                        client.setScreen(null);
                    });
        }
    }

    /** A running round this player only watches: eliminated, role-less or in spectator mode. */
    private boolean watheUtils$spectatingRound() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null) return false;
        if (!"RUNNING".equals(LobbyClientState.phase())) return false;
        if (client.player.isSpectator()) return true;
        dev.doctor4t.wathe.cca.GameWorldComponent game =
                dev.doctor4t.wathe.cca.GameWorldComponent.KEY.get(client.world);
        dev.doctor4t.wathe.api.Role role = game == null ? null : game.getRole(client.player);
        return role == null || dev.doctor4t.wathe.game.GameFunctions.isPlayerEliminated(client.player);
    }

    private static void addButton(Screen screen, String label, int y,
            ButtonWidget.PressAction action) {
        int buttonWidth = 100;
        ButtonWidget button = ButtonWidget.builder(Text.literal(label), action)
                .dimensions(screen.width / 2 - buttonWidth / 2, y, buttonWidth, 20).build();
        ((ScreenAccessor) screen).invokeAddDrawableChild(button);
    }
}
