package online.inklingyoshi.wathe_utils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import online.inklingyoshi.wathe_utils.WatheUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Server to client: the open voting session's deadline and candidate tallies, so the
 * client can render the vote screen. Entries are plain display data; the server remains
 * the only authority on ballots and the eventual winner.
 */
public record VoteS2CPayload(boolean open, int secondsLeft, List<Entry> entries)
        implements CustomPayload {

    public static final Id<VoteS2CPayload> ID =
            new Id<>(Identifier.of(WatheUtils.MOD_ID, "vote"));

    public static final PacketCodec<RegistryByteBuf, VoteS2CPayload> CODEC = PacketCodec.of(
            (payload, buf) -> {
                buf.writeBoolean(payload.open());
                buf.writeVarInt(payload.secondsLeft());
                buf.writeVarInt(payload.entries().size());
                for (Entry entry : payload.entries()) {
                    buf.writeString(entry.id());
                    buf.writeString(entry.name());
                    buf.writeString(entry.author());
                    buf.writeVarInt(entry.votes());
                }
            },
            buf -> {
                boolean open = buf.readBoolean();
                int secondsLeft = buf.readVarInt();
                int count = buf.readVarInt();
                List<Entry> entries = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    entries.add(new Entry(
                            buf.readString(),
                            buf.readString(),
                            buf.readString(),
                            buf.readVarInt()));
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

    /** One map row on the vote screen. */
    public record Entry(String id, String name, String author, int votes) {
    }
}
