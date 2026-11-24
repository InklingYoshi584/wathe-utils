package online.inklingyoshi.wathe_utils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.WatheUtils;

/**
 * Client to server: one PNG uploaded into the open editor's draft. The server checks the
 * editor permission, the exact pixel size for the target slot and the byte cap before it
 * stores anything; the payload only carries the raw bytes.
 *
 * @param pos editor block the player is editing
 * @param kind {@link #KIND_ICON} or {@link #KIND_BACKGROUND}
 * @param png  PNG file bytes
 */
public record UploadMapImageC2SPayload(BlockPos pos, int kind, byte[] png)
        implements CustomPayload {

    public static final int KIND_ICON = 0;
    public static final int KIND_BACKGROUND = 1;

    /** The larger of the two caps bounds the allocation a peer can request. */
    private static final int MAX_BYTES =
            Math.max(MapVisualsS2CPayload.MAX_ICON_BYTES, MapVisualsS2CPayload.MAX_BACKGROUND_BYTES);

    public static final Id<UploadMapImageC2SPayload> ID =
            new Id<>(Identifier.of(WatheUtils.MOD_ID, "upload_map_image"));

    public static final PacketCodec<RegistryByteBuf, UploadMapImageC2SPayload> CODEC = PacketCodec.of(
            (payload, buf) -> {
                buf.writeBlockPos(payload.pos());
                buf.writeVarInt(payload.kind());
                buf.writeByteArray(payload.png());
            },
            buf -> new UploadMapImageC2SPayload(
                    buf.readBlockPos(),
                    buf.readVarInt(),
                    buf.readByteArray(MAX_BYTES)));

    public UploadMapImageC2SPayload {
        png = png == null ? new byte[0] : png;
    }

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
