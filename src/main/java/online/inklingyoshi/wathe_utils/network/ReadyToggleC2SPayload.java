package online.inklingyoshi.wathe_utils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;

import online.inklingyoshi.wathe_utils.WatheUtils;

/**
 * Client to server: the player left-clicked the ready item, which toggles the every-round
 * mode. Right-clicking the item is the ordinary ready and travels as the item's own use, so
 * only the mode flip needs its own packet.
 */
public record ReadyToggleC2SPayload() implements CustomPayload {

    public static final Id<ReadyToggleC2SPayload> ID =
            new Id<>(Identifier.of(WatheUtils.MOD_ID, "ready_toggle"));

    public static final PacketCodec<RegistryByteBuf, ReadyToggleC2SPayload> CODEC =
            PacketCodec.unit(new ReadyToggleC2SPayload());

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
