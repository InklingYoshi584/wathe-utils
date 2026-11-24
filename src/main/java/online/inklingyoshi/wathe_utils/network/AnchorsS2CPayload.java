package online.inklingyoshi.wathe_utils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.WatheUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Server to client: the player's wand-collected arrival points and spectator point, so the
 * client can draw world markers for them. The spectator point is optional; an absent point
 * is sent as a flag instead of a position. The mode is the lowercase {@code EditorAnchors.Mode}
 * name so the wand tooltip can show the active mode; a null mode reads as {@code select}.
 */
public record AnchorsS2CPayload(boolean hasSpectator, BlockPos spectator, List<BlockPos> arrivals,
                                String mode) implements CustomPayload {

    public AnchorsS2CPayload {
        mode = mode == null ? "select" : mode;
    }

    public static final Id<AnchorsS2CPayload> ID =
            new Id<>(Identifier.of(WatheUtils.MOD_ID, "anchors"));

    public static final PacketCodec<RegistryByteBuf, AnchorsS2CPayload> CODEC = PacketCodec.of(
            (payload, buf) -> {
                buf.writeBoolean(payload.hasSpectator());
                buf.writeBlockPos(payload.hasSpectator() ? payload.spectator() : BlockPos.ORIGIN);
                buf.writeVarInt(payload.arrivals().size());
                for (BlockPos pos : payload.arrivals()) {
                    buf.writeBlockPos(pos);
                }
                buf.writeString(payload.mode());
            },
            buf -> {
                boolean hasSpectator = buf.readBoolean();
                BlockPos spectator = buf.readBlockPos();
                int count = buf.readVarInt();
                List<BlockPos> arrivals = new ArrayList<>(count);
                for (int i = 0; i < count; i++) {
                    arrivals.add(buf.readBlockPos());
                }
                String mode = buf.readString(32767);
                return new AnchorsS2CPayload(hasSpectator, spectator, List.copyOf(arrivals), mode);
            });

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
