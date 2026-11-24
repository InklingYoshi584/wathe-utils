package online.inklingyoshi.wathe_utils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import online.inklingyoshi.wathe_utils.WatheUtils;

import java.util.Objects;

/**
 * Client to server: asks for one map's icon and background. The server answers with
 * {@link MapVisualsS2CPayload} only when the map is on the open ballot or the player is
 * editing that draft, so a client cannot enumerate unreleased maps.
 */
public record MapVisualsC2SPayload(String mapId) implements CustomPayload {

    private static final int MAX_STRING = 4096;

    public static final Id<MapVisualsC2SPayload> ID =
            new Id<>(Identifier.of(WatheUtils.MOD_ID, "map_visuals_request"));

    public static final PacketCodec<RegistryByteBuf, MapVisualsC2SPayload> CODEC = PacketCodec.of(
            (payload, buf) -> buf.writeString(payload.mapId(), MAX_STRING),
            buf -> new MapVisualsC2SPayload(buf.readString(MAX_STRING)));

    public MapVisualsC2SPayload {
        mapId = Objects.requireNonNullElse(mapId, "");
    }

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
