package online.inklingyoshi.wathe_utils.network;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;

import java.util.List;

/**
 * Common networking for lobby phases and map voting. All senders are advisory mirrors
 * of server state: a player whose client does not know the payloads (or who is already
 * gone) is silently skipped, so lobby logic never depends on a successful send.
 */
public final class LobbyNetwork {
    private static boolean registered;

    private LobbyNetwork() {
    }

    public static void register() {
        if (registered) return;
        registered = true;

        PayloadTypeRegistry.playS2C().register(PhaseS2CPayload.ID, PhaseS2CPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(VoteS2CPayload.ID, VoteS2CPayload.CODEC);
    }

    /** Mirrors the current phase and its counters to one player. */
    public static void sendPhase(ServerPlayerEntity player, String phase, int secondsLeft,
                                 int ready, int queued, int maxPlayers, String mapId) {
        if (!ServerPlayNetworking.canSend(player, PhaseS2CPayload.ID)) return;
        ServerPlayNetworking.send(player,
                new PhaseS2CPayload(phase, secondsLeft, ready, queued, maxPlayers, mapId));
    }

    /** Mirrors the current phase and its counters to every connected player. */
    public static void broadcastPhase(MinecraftServer server, String phase, int secondsLeft,
                                      int ready, int queued, int maxPlayers, String mapId) {
        PhaseS2CPayload payload =
                new PhaseS2CPayload(phase, secondsLeft, ready, queued, maxPlayers, mapId);
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            if (!ServerPlayNetworking.canSend(player, PhaseS2CPayload.ID)) continue;
            ServerPlayNetworking.send(player, payload);
        }
    }

    /** Mirrors the open vote session's tallies to one player. */
    public static void sendVotes(ServerPlayerEntity player, boolean open, int secondsLeft,
                                 List<VoteS2CPayload.Entry> entries) {
        if (!ServerPlayNetworking.canSend(player, VoteS2CPayload.ID)) return;
        ServerPlayNetworking.send(player, new VoteS2CPayload(open, secondsLeft, entries));
    }

    /** Mirrors the open vote session's tallies to every connected player. */
    public static void broadcastVotes(MinecraftServer server, boolean open, int secondsLeft,
                                      List<VoteS2CPayload.Entry> entries) {
        VoteS2CPayload payload = new VoteS2CPayload(open, secondsLeft, entries);
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            if (!ServerPlayNetworking.canSend(player, VoteS2CPayload.ID)) continue;
            ServerPlayNetworking.send(player, payload);
        }
    }
}
