package online.inklingyoshi.wathe_utils.network;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.block.entity.MapEditorBlockEntity;
import online.inklingyoshi.wathe_utils.editor.MapValidation;
import online.inklingyoshi.wathe_utils.game.RoundManager;
import online.inklingyoshi.wathe_utils.map.MapDefinition;
import online.inklingyoshi.wathe_utils.map.MapServices;
import online.inklingyoshi.wathe_utils.screen.MapEditorScreenHandler;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Common networking for lobby phases, map voting and map visuals. All senders are advisory
 * mirrors of server state: a player whose client does not know the payloads (or who is
 * already gone) is silently skipped, so lobby logic never depends on a successful send.
 */
public final class LobbyNetwork {
    /** Visual requests accepted per player in one wall-clock second. */
    private static final int VISUALS_PER_SECOND = 4;

    /** Per-player request window: start second and the number of requests in it. */
    private static final Map<UUID, RequestWindow> VISUAL_WINDOWS = new HashMap<>();
    private static boolean registered;

    private LobbyNetwork() {
    }

    public static void register() {
        if (registered) return;
        registered = true;

        PayloadTypeRegistry.playS2C().register(PhaseS2CPayload.ID, PhaseS2CPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(VoteS2CPayload.ID, VoteS2CPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(VotedS2CPayload.ID, VotedS2CPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(ResultS2CPayload.ID, ResultS2CPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(MapVisualsS2CPayload.ID, MapVisualsS2CPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(MapVisualsC2SPayload.ID, MapVisualsC2SPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(MapVisualsC2SPayload.ID,
                (payload, context) -> context.server().execute(
                        () -> handleVisualsRequest(context.player(), payload)));
        ServerPlayConnectionEvents.DISCONNECT.register(
                (handler, server) -> VISUAL_WINDOWS.remove(handler.player.getUuid()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> VISUAL_WINDOWS.clear());
    }

    /** Mirrors the current phase and its counters to one player. */
    public static void sendPhase(ServerPlayerEntity player, String phase, int secondsLeft,
                                 int ready, int queued, int maxPlayers, int minPlayers,
                                 int alive, boolean canVote, String mapId, boolean inRound) {
        if (!ServerPlayNetworking.canSend(player, PhaseS2CPayload.ID)) return;
        ServerPlayNetworking.send(player, new PhaseS2CPayload(phase, secondsLeft, ready,
                queued, maxPlayers, minPlayers, alive, canVote, mapId, inRound));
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

    /** Confirms to one player which map their accepted ballot now names. */
    public static void sendVoted(ServerPlayerEntity player, String mapId) {
        if (!ServerPlayNetworking.canSend(player, VotedS2CPayload.ID)) return;
        ServerPlayNetworking.send(player, new VotedS2CPayload(mapId));
    }

    /**
     * Announces the chosen map to one player. {@code icon} may be null or empty when the
     * map has no image; the payload normalizes null to an empty array.
     */
    public static void sendResult(ServerPlayerEntity player, String mapId, String name,
                                  String author, byte[] icon, int seconds) {
        if (!ServerPlayNetworking.canSend(player, ResultS2CPayload.ID)) return;
        ServerPlayNetworking.send(player, new ResultS2CPayload(mapId, name, author, icon, seconds));
    }

    /**
     * Sends one map's images with the hash the tally rows carry. Either blob may be null
     * or empty; the payload normalizes both.
     */
    public static void sendVisuals(ServerPlayerEntity player, String mapId,
                                   byte[] icon, byte[] background,
                                   int iconBorderColor, int textColor, int fallbackColor,
                                   String blurhash) {
        if (!ServerPlayNetworking.canSend(player, MapVisualsS2CPayload.ID)) return;
        String hash = MapVisualsS2CPayload.hash(icon, background,
                iconBorderColor, textColor, fallbackColor, blurhash);
        ServerPlayNetworking.send(player,
                new MapVisualsS2CPayload(mapId, hash, icon, background));
    }

    private static void handleVisualsRequest(ServerPlayerEntity player,
                                             MapVisualsC2SPayload payload) {
        if (player == null) return;
        if (!allowVisualsRequest(player.getUuid())) {
            // Dropped silently: a client at the limit must not be able to flood the log.
            return;
        }
        Identifier mapId = Identifier.tryParse(payload.mapId());
        if (mapId == null) {
            WatheUtils.LOGGER.info("Visuals request from {} rejected: invalid map id '{}'",
                    player.getName().getString(), payload.mapId());
            return;
        }

        MapDefinition candidate = voteCandidate(mapId);
        if (candidate != null) {
            sendVisuals(player, candidate.id().toString(), candidate.icon(),
                    candidate.background(), candidate.iconBorderColor(), candidate.textColor(),
                    candidate.fallbackColor(), candidate.blurhash());
            return;
        }

        MapEditorBlockEntity draft = draftEditor(player);
        if (draft != null && mapId.getPath().equals(MapValidation.normalizeMapId(draft.mapId()))) {
            sendVisuals(player, mapId.toString(), draft.iconBytes(), draft.backgroundBytes(),
                    draft.color(), draft.textColor(), draft.fallbackColor(), draft.blurhash());
            return;
        }

        WatheUtils.LOGGER.info(
                "Visuals request from {} for {} rejected: not a vote candidate and no draft open",
                player.getName().getString(), mapId);
    }

    /** The definition of {@code mapId} only while it is on the open ballot. */
    private static MapDefinition voteCandidate(Identifier mapId) {
        if (!MapServices.isInstalled()) return null;
        if (!RoundManager.get().voteCandidates().contains(mapId)) return null;
        return MapServices.pool().get(mapId).orElse(null);
    }

    /** The editor block whose screen this player currently has open, or null. */
    private static MapEditorBlockEntity draftEditor(ServerPlayerEntity player) {
        if (!(player.currentScreenHandler instanceof MapEditorScreenHandler handler)
                || !handler.canUse(player)) {
            return null;
        }
        return player.getServerWorld().getBlockEntity(handler.pos()) instanceof MapEditorBlockEntity editor
                ? editor : null;
    }

    private static boolean allowVisualsRequest(UUID playerId) {
        if (playerId == null) return false;
        long second = System.currentTimeMillis() / 1000L;
        RequestWindow window = VISUAL_WINDOWS.get(playerId);
        if (window == null || window.second() != second) {
            VISUAL_WINDOWS.put(playerId, new RequestWindow(second, 1));
            return true;
        }
        if (window.count() >= VISUALS_PER_SECOND) return false;
        VISUAL_WINDOWS.put(playerId, new RequestWindow(second, window.count() + 1));
        return true;
    }

    private record RequestWindow(long second, int count) {
    }
}
