package online.inklingyoshi.wathe_utils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.WatheUtils;

/** Server to client: the save block's position and current editor state. */
public record EditorStateS2CPayload(BlockPos pos, MapEditorState state) implements CustomPayload {
    public static final Id<EditorStateS2CPayload> ID =
            new Id<>(Identifier.of(WatheUtils.MOD_ID, "editor_state"));

    public static final PacketCodec<RegistryByteBuf, EditorStateS2CPayload> CODEC = PacketCodec.of(
            (payload, buf) -> {
                buf.writeBlockPos(payload.pos());
                payload.state().write(buf);
            },
            buf -> new EditorStateS2CPayload(buf.readBlockPos(), MapEditorState.read(buf)));

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
