package online.inklingyoshi.wathe_utils.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.util.Identifier;
import online.inklingyoshi.wathe_utils.WatheUtils;

/**
 * Server to client: the current lobby phase and its counters, so the client HUD can
 * render the phase name, countdown, player capacity and the round's live player count.
 * {@code minPlayers} is the vote threshold and {@code alive} counts players holding a
 * Wathe role who are not eliminated. {@code canVote} tells this specific player whether
 * they may open the vote screen right now, so non-voters are not trapped in it. The
 * phase is a plain string so this payload stays independent of the server's phase state
 * machine.
 */
public record PhaseS2CPayload(String phase, int secondsLeft, int ready, int queued,
                              int maxPlayers, int minPlayers, int alive, boolean canVote,
                              String mapId, boolean inRound) implements CustomPayload {

    public static final Id<PhaseS2CPayload> ID =
            new Id<>(Identifier.of(WatheUtils.MOD_ID, "phase"));

    public static final PacketCodec<RegistryByteBuf, PhaseS2CPayload> CODEC = PacketCodec.of(
            (payload, buf) -> {
                buf.writeString(payload.phase());
                buf.writeVarInt(payload.secondsLeft());
                buf.writeVarInt(payload.ready());
                buf.writeVarInt(payload.queued());
                buf.writeVarInt(payload.maxPlayers());
                buf.writeVarInt(payload.minPlayers());
                buf.writeVarInt(payload.alive());
                buf.writeBoolean(payload.canVote());
                buf.writeString(payload.mapId());
                buf.writeBoolean(payload.inRound());
            },
            buf -> new PhaseS2CPayload(
                    buf.readString(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readVarInt(),
                    buf.readBoolean(),
                    buf.readString(),
                    buf.readBoolean()));

    @Override
    public Id<? extends CustomPayload> getId() {
        return ID;
    }
}
