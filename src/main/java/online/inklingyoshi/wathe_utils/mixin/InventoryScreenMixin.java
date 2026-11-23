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
    private void watheUtils$addChangeVoteButton(CallbackInfo ci) {
        if (!LobbyClientState.voting() || !LobbyClientState.voted()) return;

        Screen screen = (Screen) (Object) this;
        int buttonWidth = 100;
        ButtonWidget button = ButtonWidget.builder(Text.literal("Change vote"), pressed -> {
            // The inventory can stay open while the vote closes; do not open a screen for
            // a ballot the server no longer accepts.
            if (!LobbyClientState.voting() || !LobbyClientState.voted()) return;
            MinecraftClient client = MinecraftClient.getInstance();
            client.setScreen(new VoteScreen());
        }).dimensions(screen.width / 2 - buttonWidth / 2, screen.height / 2 + 88,
                buttonWidth, 20).build();
        ((ScreenAccessor) screen).invokeAddDrawableChild(button);
    }
}
