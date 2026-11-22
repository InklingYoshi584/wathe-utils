package online.inklingyoshi.wathe_utils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.WatheUtils;

/** Client to server: apply these editor fields and save the map for this block. */
public record SaveEditorC2SPayload(BlockPos pos, MapEditorState state) implements CustomPayload {
    public static final Id<SaveEditorC2SPayload> ID =
            new Id<>(Identifier.of(WatheUtils.MOD_ID, "save_editor"));

    public static final PacketCodec<RegistryByteBuf, SaveEditorC2SPayload> CODEC = PacketCodec.of(
            (payload, buf) -> {
                buf.writeBlockPos(payload.pos());
                payload.state().write(buf);
            },
            buf -> new SaveEditorC2SPayload(buf.readBlockPos(), MapEditorState.read(buf)));

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
