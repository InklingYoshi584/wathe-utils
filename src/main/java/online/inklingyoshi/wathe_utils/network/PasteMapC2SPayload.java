package online.inklingyoshi.wathe_utils.network;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import online.inklingyoshi.wathe_utils.WatheUtils;

import java.util.Objects;

/**
 * Client to server: arm, confirm or cancel the two-step editor paste. ARM previews the
 * footprint, CONFIRM writes the loaded map's structure, and CANCEL drops the arm.
 */
public record PasteMapC2SPayload(BlockPos pos, Action action) implements CustomPayload {
    public enum Action {
        ARM,
        CONFIRM,
        CANCEL
    }

    public static final Id<PasteMapC2SPayload> ID =
            new Id<>(Identifier.of(WatheUtils.MOD_ID, "paste_map"));

    public static final PacketCodec<RegistryByteBuf, PasteMapC2SPayload> CODEC = PacketCodec.of(
            (payload, buf) -> {
                buf.writeBlockPos(payload.pos());
                buf.writeVarInt(payload.action().ordinal());
            },
            buf -> new PasteMapC2SPayload(buf.readBlockPos(), readAction(buf)));

    public PasteMapC2SPayload {
        Objects.requireNonNull(pos, "pos");
        Objects.requireNonNull(action, "action");
    }

    private static Action readAction(RegistryByteBuf buf) {
        int ordinal = buf.readVarInt();
        Action[] values = Action.values();
        if (ordinal < 0 || ordinal >= values.length) {
            throw new DecoderException("Unknown paste action: " + ordinal);
        }
        return values[ordinal];
    }

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
