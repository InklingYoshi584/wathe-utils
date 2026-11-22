package online.inklingyoshi.wathe_utils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.WatheUtils;

/**
 * Server to client: the player's current two corners, so the wand can draw the selection
 * outline client-side. Absent corners are sent as a flag instead of a position.
 */
public record SelectionS2CPayload(boolean hasA, BlockPos a, boolean hasB, BlockPos b)
        implements CustomPayload {

    public static final Id<SelectionS2CPayload> ID =
            new Id<>(Identifier.of(WatheUtils.MOD_ID, "selection"));

    public static final PacketCodec<RegistryByteBuf, SelectionS2CPayload> CODEC = PacketCodec.of(
            (payload, buf) -> {
                buf.writeBoolean(payload.hasA());
                buf.writeBlockPos(payload.hasA() ? payload.a() : BlockPos.ORIGIN);
                buf.writeBoolean(payload.hasB());
                buf.writeBlockPos(payload.hasB() ? payload.b() : BlockPos.ORIGIN);
            },
            buf -> new SelectionS2CPayload(
                    buf.readBoolean(), buf.readBlockPos(),
                    buf.readBoolean(), buf.readBlockPos()));

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
