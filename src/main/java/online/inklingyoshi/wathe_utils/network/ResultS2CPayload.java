package online.inklingyoshi.wathe_utils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import online.inklingyoshi.wathe_utils.WatheUtils;

/**
 * Server to client: the map chosen when a vote closes, with everything the result HUD
 * needs to scroll its card. {@code icon} may be empty; it is a PNG, not a registry
 * object, so it travels as raw bytes.
 */
public record ResultS2CPayload(String mapId, String name, String author, byte[] icon, int seconds)
        implements CustomPayload {

    private static final int MAX_STRING = 4096;
    /** A 128x128 PNG is far smaller; cap the allocation a malicious peer can request. */
    private static final int MAX_ICON_BYTES = 1 << 20;

    public static final Id<ResultS2CPayload> ID =
            new Id<>(Identifier.of(WatheUtils.MOD_ID, "result"));

    public static final PacketCodec<RegistryByteBuf, ResultS2CPayload> CODEC = PacketCodec.of(
            (payload, buf) -> {
                buf.writeString(payload.mapId(), MAX_STRING);
                buf.writeString(payload.name(), MAX_STRING);
                buf.writeString(payload.author(), MAX_STRING);
                buf.writeByteArray(payload.icon());
                buf.writeVarInt(payload.seconds());
            },
            buf -> new ResultS2CPayload(
                    buf.readString(MAX_STRING),
                    buf.readString(MAX_STRING),
                    buf.readString(MAX_STRING),
                    buf.readByteArray(MAX_ICON_BYTES),
                    buf.readVarInt()));

    public ResultS2CPayload {
        mapId = mapId == null ? "" : mapId;
        name = name == null ? "" : name;
        author = author == null ? "" : author;
        icon = icon == null ? new byte[0] : icon;
        seconds = Math.max(0, seconds);
    }

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
