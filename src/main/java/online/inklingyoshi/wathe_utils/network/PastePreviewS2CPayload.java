package online.inklingyoshi.wathe_utils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.WatheUtils;

/**
 * Server to client: the block box an armed editor paste will write. The client draws the
 * outline with the wand's box renderer while the paste is armed.
 */
public record PastePreviewS2CPayload(BlockPos pos, BlockPos min, BlockPos max)
        implements CustomPayload {

    public static final Id<PastePreviewS2CPayload> ID =
            new Id<>(Identifier.of(WatheUtils.MOD_ID, "paste_preview"));

    public static final PacketCodec<RegistryByteBuf, PastePreviewS2CPayload> CODEC = PacketCodec.of(
            (payload, buf) -> {
                buf.writeBlockPos(payload.pos());
                buf.writeBlockPos(payload.min());
                buf.writeBlockPos(payload.max());
            },
            buf -> new PastePreviewS2CPayload(
                    buf.readBlockPos(), buf.readBlockPos(), buf.readBlockPos()));

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
