package online.inklingyoshi.wathe_utils.network;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.WatheUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Client to server: scan the player's selection for door keys and merge them into the
 * room list. The payload carries the client's current rooms so edits made before the
 * scan are not discarded when the server replies.
 */
public record ScanRoomsC2SPayload(BlockPos pos, List<String> rooms) implements CustomPayload {
    private static final int MAX_STRING = 4096;
    private static final int MAX_ROOMS = 65536;

    public static final Id<ScanRoomsC2SPayload> ID =
            new Id<>(Identifier.of(WatheUtils.MOD_ID, "scan_rooms"));

    public static final PacketCodec<RegistryByteBuf, ScanRoomsC2SPayload> CODEC = PacketCodec.of(
            (payload, buf) -> {
                buf.writeBlockPos(payload.pos());
                buf.writeVarInt(payload.rooms().size());
                for (String room : payload.rooms()) {
                    buf.writeString(room, MAX_STRING);
                }
            },
            buf -> new ScanRoomsC2SPayload(buf.readBlockPos(), readRooms(buf)));

    public ScanRoomsC2SPayload {
        rooms = rooms == null ? List.of()
                : List.copyOf(rooms.stream().filter(Objects::nonNull).toList());
    }

    private static List<String> readRooms(RegistryByteBuf buf) {
        int count = buf.readVarInt();
        if (count < 0 || count > MAX_ROOMS) {
            throw new DecoderException("Too many editor rooms: " + count);
        }
        List<String> rooms = new ArrayList<>(Math.min(count, 64));
        for (int i = 0; i < count; i++) {
            rooms.add(buf.readString(MAX_STRING));
        }
        return rooms;
    }

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
