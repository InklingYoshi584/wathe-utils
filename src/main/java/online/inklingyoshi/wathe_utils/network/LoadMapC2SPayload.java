package online.inklingyoshi.wathe_utils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.WatheUtils;

/**
 * Client to server: fill the open editor's draft from a map in the loaded pool. A bare id
 * path is resolved in the configured map namespace; an explicit namespace is used as is.
 */
public record LoadMapC2SPayload(BlockPos pos, String mapId) implements CustomPayload {
    private static final int MAX_STRING = 4096;

    public static final Id<LoadMapC2SPayload> ID =
            new Id<>(Identifier.of(WatheUtils.MOD_ID, "load_map"));

    public static final PacketCodec<RegistryByteBuf, LoadMapC2SPayload> CODEC = PacketCodec.of(
            (payload, buf) -> {
                buf.writeBlockPos(payload.pos());
                buf.writeString(payload.mapId(), MAX_STRING);
            },
            buf -> new LoadMapC2SPayload(buf.readBlockPos(), buf.readString(MAX_STRING)));

    public LoadMapC2SPayload {
        mapId = mapId == null ? "" : mapId.trim();
    }

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
