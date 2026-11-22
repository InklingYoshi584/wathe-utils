package online.inklingyoshi.wathe_utils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.WatheUtils;

import java.util.ArrayList;
import java.util.List;

/** Server to client: result of a screen save request. */
public record SaveResultS2CPayload(BlockPos pos, boolean success, List<String> problems, String mapId)
        implements CustomPayload {
    private static final int MAX_PROBLEMS = 64;
    private static final int MAX_STRING = 4096;

    public static final Id<SaveResultS2CPayload> ID =
            new Id<>(Identifier.of(WatheUtils.MOD_ID, "save_result"));

    public static final PacketCodec<RegistryByteBuf, SaveResultS2CPayload> CODEC = PacketCodec.of(
            (payload, buf) -> {
                buf.writeBlockPos(payload.pos());
                buf.writeBoolean(payload.success());
                int count = Math.min(payload.problems().size(), MAX_PROBLEMS);
                buf.writeInt(count);
                for (int i = 0; i < count; i++) {
                    buf.writeString(payload.problems().get(i), MAX_STRING);
                }
                buf.writeString(payload.mapId(), MAX_STRING);
            },
            buf -> {
                BlockPos pos = buf.readBlockPos();
                boolean success = buf.readBoolean();
                int count = Math.max(0, Math.min(buf.readInt(), MAX_PROBLEMS));
                List<String> problems = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    problems.add(buf.readString(MAX_STRING));
                }
                return new SaveResultS2CPayload(pos, success, problems, buf.readString(MAX_STRING));
            });

    public SaveResultS2CPayload {
        problems = List.copyOf(problems);
        mapId = mapId == null ? "" : mapId;
    }

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
