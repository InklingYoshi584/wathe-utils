package online.inklingyoshi.wathe_utils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import online.inklingyoshi.wathe_utils.WatheUtils;

/**
 * Client to server: cast or change this player's vote for one map. The server remains
 * the authority on whether the sender may vote and on which maps are candidates; an
 * invalid or stale id is quietly ignored there.
 */
public record VoteC2SPayload(String mapId) implements CustomPayload {

    private static final int MAX_STRING = 4096;

    public static final Id<VoteC2SPayload> ID =
            new Id<>(Identifier.of(WatheUtils.MOD_ID, "cast_vote"));

    public static final PacketCodec<RegistryByteBuf, VoteC2SPayload> CODEC = PacketCodec.of(
            (payload, buf) -> buf.writeString(payload.mapId(), MAX_STRING),
            buf -> new VoteC2SPayload(buf.readString(MAX_STRING)));

    public VoteC2SPayload {
        mapId = mapId == null ? "" : mapId;
    }

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
