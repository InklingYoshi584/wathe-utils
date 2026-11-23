package online.inklingyoshi.wathe_utils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import online.inklingyoshi.wathe_utils.WatheUtils;

/**
 * Server to client: the map id of the ballot the server just accepted from this player.
 * The client may use it to mark the selected card; the authoritative tallies still arrive
 * through {@link VoteS2CPayload}.
 */
public record VotedS2CPayload(String mapId) implements CustomPayload {

    private static final int MAX_STRING = 4096;

    public static final Id<VotedS2CPayload> ID =
            new Id<>(Identifier.of(WatheUtils.MOD_ID, "voted"));

    public static final PacketCodec<RegistryByteBuf, VotedS2CPayload> CODEC = PacketCodec.of(
            (payload, buf) -> buf.writeString(payload.mapId(), MAX_STRING),
            buf -> new VotedS2CPayload(buf.readString(MAX_STRING)));

    public VotedS2CPayload {
        mapId = mapId == null ? "" : mapId;
    }

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
