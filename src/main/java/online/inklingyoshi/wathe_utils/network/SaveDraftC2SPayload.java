package online.inklingyoshi.wathe_utils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.WatheUtils;

/**
 * Client to server: apply these editor fields to the block entity without writing a map
 * file. Sent when the editor screen closes; Save still uses {@link SaveEditorC2SPayload}.
 */
public record SaveDraftC2SPayload(BlockPos pos, MapEditorState state) implements CustomPayload {
    public static final Id<SaveDraftC2SPayload> ID =
            new Id<>(Identifier.of(WatheUtils.MOD_ID, "save_draft"));

    public static final PacketCodec<RegistryByteBuf, SaveDraftC2SPayload> CODEC = PacketCodec.of(
            (payload, buf) -> {
                buf.writeBlockPos(payload.pos());
                payload.state().write(buf);
            },
            buf -> new SaveDraftC2SPayload(buf.readBlockPos(), MapEditorState.read(buf)));

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
