package online.inklingyoshi.wathe_utils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import online.inklingyoshi.wathe_utils.WatheUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Server to client: the open voting session's deadline and candidate tallies, so the
 * client can render the vote screen. Entries are plain display data; the server remains
 * the only authority on ballots and the eventual winner. Images never travel in this
 * payload: each entry carries the small visual fields plus the hash a client uses to
 * request the matching images through {@link MapVisualsC2SPayload}.
 */
public record VoteS2CPayload(boolean open, int secondsLeft, List<Entry> entries)
        implements CustomPayload {

    private static final int MAX_STRING = 4096;
    private static final int MAX_BLURHASH = 128;
    /** Room for a longer algorithm name even though the server sends 16 hex characters. */
    private static final int MAX_HASH = 64;

    public static final Id<VoteS2CPayload> ID =
            new Id<>(Identifier.of(WatheUtils.MOD_ID, "vote"));

    public static final PacketCodec<RegistryByteBuf, VoteS2CPayload> CODEC = PacketCodec.of(
            (payload, buf) -> {
                buf.writeBoolean(payload.open());
                buf.writeVarInt(payload.secondsLeft());
                buf.writeVarInt(payload.entries().size());
                for (Entry entry : payload.entries()) {
                    buf.writeString(entry.id(), MAX_STRING);
                    buf.writeString(entry.name(), MAX_STRING);
                    buf.writeString(entry.author(), MAX_STRING);
                    buf.writeVarInt(entry.votes());
                    buf.writeInt(entry.iconBorderColor());
                    buf.writeInt(entry.textColor());
                    buf.writeInt(entry.fallbackColor());
                    buf.writeString(entry.blurhash(), MAX_BLURHASH);
                    buf.writeString(entry.hash(), MAX_HASH);
                }
            },
            buf -> {
                boolean open = buf.readBoolean();
                int secondsLeft = buf.readVarInt();
                int count = buf.readVarInt();
                List<Entry> entries = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    entries.add(new Entry(
                            buf.readString(MAX_STRING),
                            buf.readString(MAX_STRING),
                            buf.readString(MAX_STRING),
                            buf.readVarInt(),
                            buf.readInt(),
                            buf.readInt(),
                            buf.readInt(),
                            buf.readString(MAX_BLURHASH),
                            buf.readString(MAX_HASH)));
                }
                return new VoteS2CPayload(open, secondsLeft, List.copyOf(entries));
            });

    public VoteS2CPayload {
        entries = entries == null ? List.of() : List.copyOf(entries);
    }

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }

    /** One map row on the vote screen; no images, only their colors and content hash. */
    public record Entry(String id, String name, String author, int votes,
                        int iconBorderColor, int textColor, int fallbackColor,
                        String blurhash, String hash) {
        public Entry {
            id = Objects.requireNonNullElse(id, "");
            name = Objects.requireNonNullElse(name, "");
            author = Objects.requireNonNullElse(author, "");
            blurhash = Objects.requireNonNullElse(blurhash, "");
            if (blurhash.length() > MAX_BLURHASH) blurhash = blurhash.substring(0, MAX_BLURHASH);
            hash = Objects.requireNonNullElse(hash, "");
        }
    }
}
