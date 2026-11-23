package online.inklingyoshi.wathe_utils.client;

import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.MinecraftClient;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.CustomModelDataComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import online.inklingyoshi.wathe_utils.LobbyContent;
import online.inklingyoshi.wathe_utils.client.screen.VoteScreen;

/**
 * Opens the map vote when the ready item is used from the main hand during a vote.
 *
 * <p>The server deliberately treats a queued player's use as a no-op in VOTING; the client
 * turns that same use into the vote screen. The vote state is custom model data 3, so any
 * other ready-item state falls through to vanilla use behavior.
 */
public final class ReadyItemClient {
    private static final int VOTE_MODEL_DATA = 3;

    private ReadyItemClient() {
    }

    public static void register() {
        UseItemCallback.EVENT.register((player, world, hand) -> {
            ItemStack stack = player.getStackInHand(hand);
            if (hand != Hand.MAIN_HAND || !stack.isOf(LobbyContent.READY_ITEM)) {
                return TypedActionResult.pass(stack);
            }
            CustomModelDataComponent modelData = stack.get(DataComponentTypes.CUSTOM_MODEL_DATA);
            if (modelData == null || modelData.value() != VOTE_MODEL_DATA) {
                return TypedActionResult.pass(stack);
            }
            MinecraftClient client = MinecraftClient.getInstance();
            client.setScreen(new VoteScreen());
            return TypedActionResult.success(stack);
        });
    }
}
