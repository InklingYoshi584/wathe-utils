package online.inklingyoshi.wathe_utils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.WatheUtils;

/** Client to server: resend the editor state for the open screen. */
public record RequestEditorStateC2SPayload(BlockPos pos) implements CustomPayload {
    public static final Id<RequestEditorStateC2SPayload> ID =
            new Id<>(Identifier.of(WatheUtils.MOD_ID, "request_editor_state"));

    public static final PacketCodec<RegistryByteBuf, RequestEditorStateC2SPayload> CODEC = PacketCodec.of(
            (payload, buf) -> buf.writeBlockPos(payload.pos()),
            buf -> new RequestEditorStateC2SPayload(buf.readBlockPos()));

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
