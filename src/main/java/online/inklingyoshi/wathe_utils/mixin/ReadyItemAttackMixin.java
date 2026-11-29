package online.inklingyoshi.wathe_utils.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Hand;
import online.inklingyoshi.wathe_utils.LobbyContent;
import online.inklingyoshi.wathe_utils.network.ReadyToggleC2SPayload;

/**
 * Left-clicking with the ready item flips the every-round ready mode. Vanilla has no item
 * callback for an attack in the air, so the attack is intercepted on the client and turned
 * into a small C2S packet; the swing and the target search are skipped because the item is
 * not a weapon.
 */
@Mixin(MinecraftClient.class)
public abstract class ReadyItemAttackMixin {

    @Inject(method = "doAttack", at = @At("HEAD"), cancellable = true)
    private void wathe_utils$toggleReadyMode(CallbackInfoReturnable<Boolean> cir) {
        MinecraftClient client = (MinecraftClient) (Object) this;
        if (client.player == null || client.currentScreen != null) return;
        if (!client.player.getStackInHand(Hand.MAIN_HAND).isOf(LobbyContent.READY_ITEM)) return;
        ClientPlayNetworking.send(new ReadyToggleC2SPayload());
        cir.setReturnValue(false);
    }
}
