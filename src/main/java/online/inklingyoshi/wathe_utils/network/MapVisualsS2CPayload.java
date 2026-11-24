package online.inklingyoshi.wathe_utils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import online.inklingyoshi.wathe_utils.WatheUtils;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;

/**
 * Server to client: the two map images plus the hash that identifies them. The vote tally
 * carries only colors and this hash; the client asks for the pictures separately so a
 * one-second tally broadcast stays small.
 *
 * @param mapId      map the images belong to
 * @param hash       {@link #hash} of the blobs, the three colors and the blurhash
 * @param icon       PNG bytes, empty when the map has no icon
 * @param background PNG bytes, empty when the map has no background
 */
public record MapVisualsS2CPayload(String mapId, String hash, byte[] icon, byte[] background)
        implements CustomPayload {

    /** Uploaded icons are 256x256; the cap bounds the allocation a peer can request. */
    public static final int MAX_ICON_BYTES = 256 * 1024;
    /** Uploaded backgrounds are 512x384; the cap bounds the allocation a peer can request. */
    public static final int MAX_BACKGROUND_BYTES = 512 * 1024;
    private static final int MAX_STRING = 4096;
    private static final int MAX_HASH = 64;
    private static final int HASH_CHARS = 16;
    private static final byte[] EMPTY = new byte[0];

    public static final Id<MapVisualsS2CPayload> ID =
            new Id<>(Identifier.of(WatheUtils.MOD_ID, "map_visuals"));

    public static final PacketCodec<RegistryByteBuf, MapVisualsS2CPayload> CODEC = PacketCodec.of(
            (payload, buf) -> {
                buf.writeString(payload.mapId(), MAX_STRING);
                buf.writeString(payload.hash(), MAX_HASH);
                buf.writeByteArray(payload.icon());
                buf.writeByteArray(payload.background());
            },
            buf -> new MapVisualsS2CPayload(
                    buf.readString(MAX_STRING),
                    buf.readString(MAX_HASH),
                    buf.readByteArray(MAX_ICON_BYTES),
                    buf.readByteArray(MAX_BACKGROUND_BYTES)));

    public MapVisualsS2CPayload {
        mapId = Objects.requireNonNullElse(mapId, "");
        hash = Objects.requireNonNullElse(hash, "");
        icon = icon == null ? EMPTY : icon;
        background = background == null ? EMPTY : background;
        if (icon.length > MAX_ICON_BYTES) {
            throw new IllegalArgumentException("Map icon exceeds " + MAX_ICON_BYTES + " bytes");
        }
        if (background.length > MAX_BACKGROUND_BYTES) {
            throw new IllegalArgumentException(
                    "Map background exceeds " + MAX_BACKGROUND_BYTES + " bytes");
        }
    }

    /**
     * Content hash shared by the tally entries and this payload: the first
     * {@value #HASH_CHARS} hex characters of SHA-256 over both image blobs followed by
     * the three colors and the blurhash. Missing values hash like empty ones, so a client
     * can match a tally row to its images without downloading either blob.
     */
    public static String hash(byte[] icon, byte[] background,
                              int iconBorderColor, int textColor, int fallbackColor,
                              String blurhash) {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is unavailable", e);
        }
        digest.update(icon == null ? EMPTY : icon);
        digest.update(background == null ? EMPTY : background);
        digest.update(ByteBuffer.allocate(12)
                .putInt(iconBorderColor)
                .putInt(textColor)
                .putInt(fallbackColor)
                .array());
        digest.update(Objects.requireNonNullElse(blurhash, "").getBytes(StandardCharsets.UTF_8));
        String full = HexFormat.of().formatHex(digest.digest());
        return full.substring(0, Math.min(HASH_CHARS, full.length()));
    }

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
