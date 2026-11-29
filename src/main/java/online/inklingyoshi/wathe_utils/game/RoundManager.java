package online.inklingyoshi.wathe_utils.game;

import dev.doctor4t.wathe.api.GameMode;
import dev.doctor4t.wathe.api.MapEffect;
import dev.doctor4t.wathe.api.WatheGameModes;
import dev.doctor4t.wathe.api.WatheMapEffects;
import dev.doctor4t.wathe.api.event.GameEvents;
import dev.doctor4t.wathe.cca.AutoStartComponent;
import dev.doctor4t.wathe.cca.GameWorldComponent;
import dev.doctor4t.wathe.cca.MapVariablesWorldComponent;
import dev.doctor4t.wathe.game.GameConstants;
import dev.doctor4t.wathe.game.GameFunctions;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.Vec3i;
import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.config.WatheUtilsServerConfig;
import online.inklingyoshi.wathe_utils.map.MapDefinition;
import online.inklingyoshi.wathe_utils.map.MapManager;
import online.inklingyoshi.wathe_utils.map.MapPoint;
import online.inklingyoshi.wathe_utils.map.MapServices;
import online.inklingyoshi.wathe_utils.map.MapVariables;
import online.inklingyoshi.wathe_utils.map.ServerMapManager;
import online.inklingyoshi.wathe_utils.network.LobbyNetwork;
import online.inklingyoshi.wathe_utils.network.MapVisualsS2CPayload;
import online.inklingyoshi.wathe_utils.network.VoteC2SPayload;
import online.inklingyoshi.wathe_utils.network.VoteS2CPayload;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Owns the server-authoritative lobby and round lifecycle.
 *
 * <p>The manager runs on every server tick. It counts effective ready players (the
 * explicit ready flag or standing inside Wathe's ready area), waits out a short cooldown
 * once the configured ready threshold is met, opens a map vote, freezes the roster at
 * close, pastes and applies the chosen map, runs the warmup countdown, hands the round to
 * Wathe through {@link GameFunctions#startGame}, and waits in {@link GamePhase#STARTING}
 * until Wathe initializes the round. Wathe's stop event returns the lobby to
 * {@link GamePhase#IDLE}.
 *
 * <p>All state is in memory: a server restart deliberately loses the queue, votes and
 * last-played history. The manager is a singleton because it is the one place that may
 * mutate the phase, and all commands and network handlers go through it.
 */
public final class RoundManager {

    private static final int TICKS_PER_SECOND = 20;

    /** How far above an arrival the staging looks for a spot with air at feet and head. */
    private static final int FREE_SPOT_SCAN = 16;

    /** Ticks between applying the scene and placing the roster on the map. */
    private static final int STAGE_DELAY_TICKS = 20;

    /** How long STARTING waits for Wathe to initialize the round before giving up. */
    private static final int INITIALIZE_WATCHDOG_TICKS = 5 * TICKS_PER_SECOND;

    /** Design section 1: with fewer than two maps the queue system stays out of the way. */
    private static final int MIN_ENABLED_MAPS = 2;

    /** A vote below this many players never makes sense, whatever the config says. */
    private static final int MIN_VOTE_PLAYERS = 2;

    private static final RoundManager INSTANCE = new RoundManager();

    private static boolean registered;

    private final Set<UUID> queue = new LinkedHashSet<>();
    private final Set<UUID> explicitReady = new LinkedHashSet<>();
    /**
     * Players whose ready toggle is on. Off by default: a player who never used the item is
     * not queued. Once on, the server keeps them queued whenever the queue opens, including
     * the next round, until they turn it off again.
     */
    private final Set<UUID> readyToggle = new HashSet<>();
    /** Seat each participant was placed on, so the start can keep them there. */
    private final Map<UUID, BlockPos> stagedSeats = new HashMap<>();
    /**
     * Players who explicitly un-readied. Their presence inside Wathe's ready area stops
     * counting as ready, so a plain un-ready is not undone by standing in the lobby.
     */
    private final Set<UUID> readyOptOut = new HashSet<>();
    private final Map<UUID, Identifier> votes = new LinkedHashMap<>();
    private final Deque<Identifier> lastPlayed = new ArrayDeque<>();

    private GamePhase phase = GamePhase.IDLE;
    private int ticksLeft;
    /** Map waiting for the result card to finish before the paste. */
    private MapDefinition pendingRound;
    /** True while the result card is shown and the paste has not started yet. */
    private boolean resultPending;
    /** Time of day chosen for the running round: a mode default or the map's preset. */
    private int roundTimeOfDay = MapVariables.DAY_TICKS;
    /** Ticks spent in RUNNING; drives the once-per-second phase mirror. */
    private int runningTicks;
    /** Free-running tick counter that paces the staged scene's door refresh. */
    private int sceneTicks;
    private Voting.Session voting;
    private List<Identifier> voteCandidates = List.of();
    private Identifier currentMapId;
    /** Ticks left before the warmup places the roster on the map; zero when nothing is due. */
    private int pendingStageTicks;
    /** Mode selected for this round when it was forced or its vote closed; reused at start. */
    private GameMode roundMode;
    private MinecraftServer server;
    /** True only while {@link #beginRound} is handing a pasted map to Wathe. */
    private boolean internalStart;
    /** Ticks left to wait for Wathe to initialize; zero when the watchdog is not armed. */
    private int pendingInitializeTicks;
    /** Mode of the round being initialized, named by the watchdog's warning. */
    private Identifier pendingInitializeMode;
    /** Participants frozen when the vote closed; warmup stages exactly this roster. */
    private List<UUID> stagedRoster = List.of();
    /** The ready area the start window replaced with the play area, or null. */
    private Box savedReadyArea;
    private boolean readyAreaSwapped;

    private RoundManager() {
    }

    public static RoundManager get() {
        return INSTANCE;
    }

    /**
     * Registers the tick driver and the Wathe/lifecycle hooks. Idempotent so an integrated
     * server can initialize twice without registering two tick handlers.
     */
    public static void register() {
        if (registered) return;
        registered = true;

        // The C2S payload type is registered here because this is the only server-side
        // consumer; LobbyNetwork owns the S2C mirror types. Both run during common init.
        PayloadTypeRegistry.playC2S().register(VoteC2SPayload.ID, VoteC2SPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(
                online.inklingyoshi.wathe_utils.network.ReadyToggleC2SPayload.ID,
                online.inklingyoshi.wathe_utils.network.ReadyToggleC2SPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(
                online.inklingyoshi.wathe_utils.network.ReadyToggleC2SPayload.ID,
                (payload, context) -> context.server().execute(
                        () -> INSTANCE.toggleReadyMode(context.player().getUuid())));
        ServerPlayNetworking.registerGlobalReceiver(VoteC2SPayload.ID,
                (payload, context) -> context.server().execute(() -> {
                    String raw = payload.mapId();
                    if (raw == null || raw.isBlank()) return;
                    Identifier mapId = Identifier.tryParse(raw);
                    if (mapId == null) return;
                    INSTANCE.vote(context.player().getUuid(), mapId);
                }));

        ServerTickEvents.END_SERVER_TICK.register(INSTANCE::onServerTick);
        GameEvents.ON_GAME_STOP.register(INSTANCE::onGameStop);
        ServerPlayConnectionEvents.JOIN.register(
                (handler, sender, minecraftServer) -> minecraftServer.execute(() -> {
                    INSTANCE.applyAutoReady(minecraftServer);
                    INSTANCE.prepareLobbyInventory(handler.player);
                    INSTANCE.sendSnapshotTo(handler.player);
                }));
        ServerPlayConnectionEvents.DISCONNECT.register(
                (handler, minecraftServer) -> INSTANCE.onDisconnect(handler.player));
        ServerLifecycleEvents.SERVER_STOPPED.register(INSTANCE::onServerStopped);
        // STOPPING fires before the world saves; STOPPED after it. A shutdown inside the
        // start window must restore the ready area here or the arena box is saved as the
        // lobby's ready area.
        ServerLifecycleEvents.SERVER_STOPPING.register(INSTANCE::onServerStopping);
        WatheUtils.LOGGER.info("Round manager registered");
    }

    /** Current server-authoritative phase. */
    public GamePhase phase() {
        return phase;
    }

    /**
     * Whether the round manager is holding a staged roster on the map. Wathe's own "reset
     * anyone inside the play area while no game runs" rule must not fire in that window: it
     * clears the inventory and teleports the player to the map spawn every 20 ticks. Only
     * {@code WARMUP} qualifies: in {@code STARTING} the same reset is how Wathe's own
     * initializer puts the participants into their round state.
     */
    public boolean ownsStagedRoster() {
        return phase == GamePhase.WARMUP;
    }

    /** The phase name, for one-line diagnostics. */
    public String phaseName() {
        return phase.name();
    }

    /**
     * Whether a Wathe game start may proceed. Our own round start sets {@link #internalStart}
     * for the duration of the call; anyone else may only start from IDLE, where no cooldown,
     * vote, paste, warmup or initialization is in progress to bypass.
     */
    public boolean allowsExternalStart() {
        return internalStart || phase() == GamePhase.IDLE;
    }

    /** Seconds left in the current COOLDOWN, VOTING, PASTING or WARMUP countdown, else zero. */
    public int secondsLeft() {
        if (phase != GamePhase.COOLDOWN && phase != GamePhase.VOTING
                && phase != GamePhase.PASTING && phase != GamePhase.WARMUP) {
            return 0;
        }
        return Math.max(0, (ticksLeft + TICKS_PER_SECOND - 1) / TICKS_PER_SECOND);
    }

    /** The map of the current or most recently started round, or null. */
    public Identifier currentMapId() {
        return currentMapId;
    }

    /**
     * Map ids on the open ballot, in ballot order; empty when no vote is running. Used by
     * the visuals handler to decide which maps a client may fetch images for.
     */
    public List<Identifier> voteCandidates() {
        return voteCandidates;
    }

    /** Number of online players who are effectively ready right now. */
    public int readyCount() {
        return server == null ? 0 : readyCount(server, null);
    }

    /** Number of players who explicitly joined the queue. */
    public int queuedCount() {
        return queue.size();
    }

    /** Whether the player currently counts as ready, by item flag or ready area. */
    public boolean isReady(UUID playerId) {
        if (playerId == null) return false;
        MinecraftServer current = server;
        if (current == null) return false;
        ServerPlayerEntity player = current.getPlayerManager().getPlayer(playerId);
        return player != null && isEffectivelyReady(player);
    }

    /** Whether the player explicitly joined the queue. */
    public boolean isQueued(UUID playerId) {
        return playerId != null && queue.contains(playerId);
    }

    /**
     * Whether this player belongs to the round that is currently being staged or played: on
     * the roster from the paste until the round ends, and not a lobby resident. Wathe assigns
     * roles only near the end of the start window, so roster membership is the only test that
     * holds for the whole window; the ready item is withheld on the strength of it.
     */
    public boolean isInActiveRound(UUID playerId) {
        if (playerId == null) return false;
        if (phase != GamePhase.WARMUP && phase != GamePhase.STARTING
                && phase != GamePhase.RUNNING) {
            return false;
        }
        return stagedRoster.contains(playerId)
                && !ServerMapManager.get().isLobbyResident(playerId);
    }

    /** Whether the player currently holds an accepted ballot in the open vote. */
    public boolean hasVoted(UUID playerId) {
        return playerId != null && votes.containsKey(playerId);
    }

    /**
     * Adds an online player to the queue for the cycle that is open now, without turning the
     * every-round mode on. This is the ready item's right-click and the plain readies close.
     *
     * @return true when the player is now queued
     */
    public boolean join(UUID playerId) {
        if (playerId == null) return false;
        if (phase != GamePhase.IDLE && phase != GamePhase.COOLDOWN
                && phase != GamePhase.VOTING) {
            return false;
        }
        MinecraftServer current = server;
        if (current == null || current.getPlayerManager().getPlayer(playerId) == null) return false;

        boolean changed = queue.add(playerId);
        changed |= explicitReady.add(playerId);
        readyOptOut.remove(playerId);
        if (changed) broadcastPhase();
        return true;
    }

    /**
     * Removes the player from the queue and clears the explicit ready flag. The queue is
     * closed once the ballot opens, so leaving is refused outside IDLE and COOLDOWN; the
     * ready-area contribution is untouched.
     *
     * @return true when the player was queued
     */
    public boolean leave(UUID playerId) {
        if (playerId == null) return false;
        if (phase != GamePhase.IDLE && phase != GamePhase.COOLDOWN) return false;
        boolean changed = queue.remove(playerId);
        changed |= explicitReady.remove(playerId);
        // The player asked not to play: standing in the ready area must not queue them again.
        readyOptOut.add(playerId);
        if (changed) broadcastPhase();
        return changed;
    }

    /** Whether the player's every-round ready mode is on. */
    public boolean isReadyMode(UUID playerId) {
        return playerId != null && readyToggle.contains(playerId);
    }

    /**
     * Whether the start window is still open, i.e. the ready area is still swapped for the
     * arena. Wathe's initialization finishes a few seconds after the phase turns RUNNING, so
     * this is the reliable signal that the start is still in progress.
     */
    public boolean isStartWindowOpen() {
        return readyAreaSwapped;
    }

    /** The seat the warmup placed this participant on, or null when they are not part of it. */
    public BlockPos stagedSeat(UUID playerId) {
        return playerId == null ? null : stagedSeats.get(playerId);
    }

    /** Whether this player is on the roster the current or starting round was built from. */
    public boolean isScheduledParticipant(UUID playerId) {
        return playerId != null && stagedRoster.contains(playerId);
    }

    /**
     * Flips the every-round mode for a player, the ready item's left-click: on keeps them
     * queued for every round, off stops that and leaves the queue now. Only the lobby phases
     * accept it; a closed queue is refused so a vote's roster stays frozen.
     *
     * @return the new mode state
     */
    public boolean toggleReadyMode(UUID playerId) {
        if (playerId == null) return false;
        if (phase != GamePhase.IDLE && phase != GamePhase.COOLDOWN
                && phase != GamePhase.VOTING) {
            return readyToggle.contains(playerId);
        }
        MinecraftServer current = server;
        if (current == null || current.getPlayerManager().getPlayer(playerId) == null) {
            return readyToggle.contains(playerId);
        }
        if (readyToggle.remove(playerId)) {
            if (phase != GamePhase.VOTING) {
                leave(playerId);
            } else {
                readyOptOut.add(playerId);
            }
            broadcastPhase();
            return false;
        }
        readyToggle.add(playerId);
        join(playerId);
        return true;
    }

    /**
     * Toggles the player's explicit ready state. Both directions follow the queue phase
     * rules, so a ready-item use during a closed phase cannot change the queue.
     *
     * @return the new queued state
     */
    public boolean toggleReady(UUID playerId) {
        if (playerId == null) return false;
        if (queue.contains(playerId)) {
            leave(playerId);
            return queue.contains(playerId);
        }
        return join(playerId);
    }

    /**
     * A player who joins while no round is starting takes a lobby inventory: whatever they
     * carried out of a round is dropped so the lobby state is the same for everyone. A player
     * who joins into a running round keeps their items; Wathe's own reset handles them.
     */
    private void prepareLobbyInventory(ServerPlayerEntity player) {
        if (phase == GamePhase.RUNNING || phase == GamePhase.STARTING) return;
        if (stagedRoster.contains(player.getUuid())) return;
        player.getInventory().clear();
        player.getInventory().markDirty();
    }

    /**
     * Keeps the queue in step with the two ways a player says they want to play: the
     * every-round mode and standing inside Wathe's ready area. Standing in the area is the
     * physical ready button, so it queues the player; the mode additionally marks them ready
     * explicitly so it survives leaving the area. A player who un-readied stays out of both.
     */
    private void applyAutoReady(MinecraftServer minecraftServer) {
        if (phase != GamePhase.IDLE && phase != GamePhase.COOLDOWN) return;
        if (!WatheUtilsServerConfig.get().enabled) return;
        Box area = readyArea(minecraftServer);
        ServerWorld overworld = minecraftServer.getOverworld();
        boolean changed = false;
        for (ServerPlayerEntity player : minecraftServer.getPlayerManager().getPlayerList()) {
            UUID id = player.getUuid();
            if (readyOptOut.contains(id)) continue;
            boolean mode = readyToggle.contains(id);
            boolean inArea = area != null && player.getServerWorld() == overworld
                    && area.contains(player.getPos());
            if (!mode && !inArea) continue;
            changed |= queue.add(id);
            if (mode) changed |= explicitReady.add(id);
        }
        if (changed) broadcastPhase();
    }

    /**
     * Records or replaces a ballot. Only a player who is effectively ready and only a map
     * in the open vote's candidate set is accepted.
     *
     * @return true when the ballot was accepted
     */
    public boolean vote(UUID voter, Identifier mapId) {
        if (phase != GamePhase.VOTING || voting == null || voter == null || mapId == null) {
            return false;
        }
        MinecraftServer current = server;
        if (current == null) return false;
        ServerPlayerEntity player = current.getPlayerManager().getPlayer(voter);
        if (player == null || !isEffectivelyReady(player)) return false;
        if (!voting.vote(voter, mapId)) return false;

        Identifier previous = votes.put(voter, mapId);
        if (!mapId.equals(previous)) {
            broadcastVotes(true);
        }
        LobbyNetwork.sendVoted(player, mapId.toString());
        return true;
    }

    /**
     * Admin override: starts a round immediately, ignoring the ready threshold and the
     * COOLDOWN/VOTING path. Inside VOTING it closes the ballot; from IDLE it picks a map
     * from the candidate pool and, when nobody is ready, enters every online player. Any
     * other phase refuses.
     *
     * @param forcedMode explicit mode for this round, or null to sample the configured pool
     * @return true when a round was started or an open ballot was closed
     */
    public boolean forcestart(GameMode forcedMode) {
        MinecraftServer current = server;
        if (current == null || !WatheUtilsServerConfig.get().enabled) return false;

        if (phase == GamePhase.VOTING) {
            closeVote(current, forcedMode);
            return phase != GamePhase.IDLE;
        }
        if (phase != GamePhase.IDLE || !MapServices.isInstalled()) return false;

        List<MapDefinition> enabled = MapServices.pool().enabled();
        if (enabled.isEmpty()) return false;
        List<ServerPlayerEntity> online = current.getPlayerManager().getPlayerList();
        if (online.isEmpty()) return false;

        int ready = readyCount(current, null);
        if (ready == 0) {
            // join() also clears an earlier un-ready, so the forced roster is really ready
            // instead of sitting in the queue while their opt-out keeps them out of the count.
            for (ServerPlayerEntity player : online) {
                join(player.getUuid());
            }
            current.getPlayerManager().broadcast(
                    Text.literal("No ready players; starting with every online player."), false);
            broadcastPhase();
        } else if (ready < voteMinPlayers()) {
            current.getPlayerManager().broadcast(
                    Text.literal("Forcing a round below the usual player minimum."), false);
        }

        List<MapDefinition> candidates = candidateMaps(enabled);
        if (candidates.isEmpty()) candidates = enabled;
        MapDefinition map = candidates.get(ThreadLocalRandom.current().nextInt(candidates.size()));
        // Wathe silently refuses a mode below its own minimum, which leaves the round stuck
        // in STARTING after a full paste. Refuse here instead of overwriting the arena.
        int participants = readyPlayerIds(current).size();
        GameMode mode = forcedMode != null ? forcedMode : sampleMode(participants);
        if (participants < mode.minPlayerCount) {
            WatheUtils.LOGGER.warn("Forced start refused: {} needs {} players, {} ready",
                    mode.identifier, mode.minPlayerCount, participants);
            current.getPlayerManager().broadcast(Text.literal(
                    "Mode " + mode.identifier + " needs " + mode.minPlayerCount + " players; only "
                            + participants + " ready. Not starting.").formatted(Formatting.YELLOW), false);
            return false;
        }
        roundMode = mode;
        return beginRound(current, map);
    }

    /**
     * Forced stop. A running or initializing Wathe game is stopped through Wathe; a
     * cooldown, vote or warmup is simply abandoned. The queue is cleared so the lobby does
     * not immediately re-vote.
     *
     * @return true when a phase was actually stopped
     */
    public boolean stop() {
        MinecraftServer current = server;
        if (current == null || phase == GamePhase.IDLE) return false;

        GamePhase previous = phase;
        if (previous == GamePhase.STARTING || previous == GamePhase.RUNNING) {
            try {
                GameFunctions.stopGame(current.getOverworld());
            } catch (RuntimeException e) {
                WatheUtils.LOGGER.error("Stopping the Wathe game failed", e);
            }
        }
        if (phase != GamePhase.IDLE) {
            enterIdle(current, true, "forced stop");
        }
        return true;
    }

    /**
     * Ends only the current countdown: COOLDOWN opens the vote immediately, VOTING closes
     * the ballot immediately, WARMUP starts the round immediately. Any other phase is
     * unchanged.
     *
     * @return true when a countdown was ended
     */
    public boolean skip() {
        MinecraftServer current = server;
        if (current == null) return false;
        return switch (phase) {
            case COOLDOWN -> {
                openVote(current);
                yield true;
            }
            case VOTING -> {
                closeVote(current);
                yield true;
            }
            case WARMUP -> {
                startWatheRound(current);
                yield true;
            }
            default -> false;
        };
    }

    private void onServerTick(MinecraftServer minecraftServer) {
        server = minecraftServer;
        // Wathe's jam runs out after a minute, so a staged scene refreshes it while the round
        // is still to come or in progress.
        if (++sceneTicks % TICKS_PER_SECOND == 0) {
            ServerMapManager.get().refreshSteelDoorLock();
        }
        switch (phase) {
            case IDLE -> tickIdle(minecraftServer);
            case COOLDOWN -> tickCooldown(minecraftServer);
            case VOTING -> tickVoting(minecraftServer);
            case WARMUP -> tickWarmup(minecraftServer);
            case STARTING -> tickStarting(minecraftServer);
            case RUNNING -> tickRunning();
            case PASTING -> tickResult(minecraftServer);
        }
    }

    /**
     * The winner card's countdown. The map is pasted when it ends; a paste that happens
     * synchronously from the previous phase calls {@code beginRound} directly and never
     * enters this countdown.
     */
    private void tickResult(MinecraftServer minecraftServer) {
        if (!resultPending) return;
        if (ticksLeft > 0) ticksLeft--;
        if (ticksLeft <= 0) {
            MapDefinition next = pendingRound;
            pendingRound = null;
            resultPending = false;
            if (next != null) beginRound(minecraftServer, next);
            return;
        }
        if (ticksLeft % TICKS_PER_SECOND == 0) broadcastPhase();
    }

    private void tickRunning() {
        if (++runningTicks % TICKS_PER_SECOND != 0) return;
        broadcastPhase();
    }

    private void tickIdle(MinecraftServer minecraftServer) {
        if (!WatheUtilsServerConfig.get().enabled) return;
        // Ready by default: queue everyone who has not opted out while the queue is open.
        applyAutoReady(minecraftServer);
        if (!MapServices.isInstalled()) return;

        List<MapDefinition> enabled = MapServices.pool().enabled();
        // One enabled map is enough to play: the ballot is skipped and that map starts.
        if (enabled.isEmpty()) return;
        if (readyCount(minecraftServer, null) < effectiveVoteThreshold()) return;
        // Without a ballot the vote time would be dead air, so it joins the countdown.
        int ticks = cooldownTicks()
                + (enabled.size() < MIN_ENABLED_MAPS ? voteSeconds() * TICKS_PER_SECOND : 0);
        setPhase(GamePhase.COOLDOWN, ticks, "ready threshold reached");
    }

    private void tickCooldown(MinecraftServer minecraftServer) {
        if (!WatheUtilsServerConfig.get().enabled) {
            enterIdle(minecraftServer, false, "the lobby was disabled");
            return;
        }
        int minimum = effectiveVoteThreshold();
        if (readyCount(minecraftServer, null) < minimum) {
            enterIdle(minecraftServer, false, "ready count dropped below " + minimum);
            return;
        }

        if (ticksLeft > 0) ticksLeft--;
        if (ticksLeft <= 0) {
            openVote(minecraftServer);
            return;
        }
        if (ticksLeft % TICKS_PER_SECOND == 0) {
            broadcastPhase();
        }
    }

    private void tickVoting(MinecraftServer minecraftServer) {
        if (!MapServices.isInstalled()) {
            cancelVote(minecraftServer, "map services are no longer installed");
            return;
        }
        List<MapDefinition> enabled = MapServices.pool().enabled();
        if (!candidatesStillEnabled(enabled)) {
            cancelVote(minecraftServer, "a candidate map disappeared");
            return;
        }
        int minimum = voteMinPlayers();
        if (readyCount(minecraftServer, null) < minimum) {
            cancelVote(minecraftServer, "ready count dropped below " + minimum);
            return;
        }
        if (pruneBallots(minecraftServer)) {
            broadcastVotes(true);
        }

        if (ticksLeft > 0) ticksLeft--;
        if (ticksLeft <= 0) {
            closeVote(minecraftServer);
            return;
        }
        if (ticksLeft % TICKS_PER_SECOND == 0) {
            broadcastPhase();
            broadcastVotes(true);
        }
    }

    private void tickWarmup(MinecraftServer minecraftServer) {
        if (pendingStageTicks > 0 && --pendingStageTicks == 0) {
            MapDefinition map = MapServices.isInstalled() && currentMapId != null
                    ? MapServices.pool().get(currentMapId).orElse(null)
                    : null;
            if (map != null) {
                int staged = stageRosterOnArrivals(minecraftServer, map, stagedRoster);
                if (staged > 0) {
                    WatheUtils.LOGGER.info("Staged {} participant(s) on the map for warmup", staged);
                }
                // The map's effect (motion, doors, sky, fog, snow) belongs to the round itself
                // and is applied when it starts; the warmup only stages the roster.
            }
        }
        if (ticksLeft > 0) ticksLeft--;
        if (ticksLeft <= 0) {
            startWatheRound(minecraftServer);
            return;
        }
        if (ticksLeft % TICKS_PER_SECOND == 0) {
            broadcastPhase();
        }
    }

    /**
     * The staged players who are no longer inside the map's play area. The start only puts
     * those back, so a roster already standing where the paste placed it is not teleported a
     * second time when the round begins.
     */
    private List<UUID> playersOutsidePlayArea(MinecraftServer minecraftServer, MapDefinition map) {
        List<UUID> outside = new ArrayList<>();
        ServerWorld overworld = minecraftServer.getOverworld();
        if (overworld == null) return outside;
        BlockPos origin = ServerMapManager.get().pasteOrigin(map);
        Box play = map.variables().playArea();
        for (UUID id : stagedRoster) {
            ServerPlayerEntity player = minecraftServer.getPlayerManager().getPlayer(id);
            if (player == null) continue;
            if (origin == null || play == null) {
                outside.add(id);
                continue;
            }
            Box absolute = play.offset(origin.getX(), origin.getY(), origin.getZ());
            if (!absolute.contains(player.getPos())) outside.add(id);
        }
        return outside;
    }

    /**
     * Runs the map's effect while the warmup is staging: the moving train, its closed doors and
     * the map's sky all come from there, and Wathe itself only runs the effect at the start.
     */
    private void applyWarmupEffect(MinecraftServer minecraftServer, MapDefinition map) {
        ServerWorld overworld = minecraftServer.getOverworld();
        if (overworld == null) return;
        List<ServerPlayerEntity> hosted = new ArrayList<>();
        for (UUID id : stagedRoster) {
            ServerPlayerEntity player = minecraftServer.getPlayerManager().getPlayer(id);
            if (player != null) hosted.add(player);
        }
        if (hosted.isEmpty()) return;
        try {
            resolveEffect(map).initializeMapEffects(overworld, hosted);
        } catch (RuntimeException e) {
            WatheUtils.LOGGER.warn("Could not apply the map effect for the warmup", e);
        }
        // The effect carries its own sky and time, so the warmup's daylight is restored after
        // it. The steel doors keep the state the map pasted; they are locked when the round
        // starts, so nobody has to board through a jammed door.
        ServerMapManager.get().applyDaylight();
    }

    /**
     * Teleports the frozen roster onto the staged map's arrival points.
     *
     * <p>Runs when {@code WARMUP} starts. {@link #swapReadyAreaForStart} keeps the ready-area
     * read the play area from then on, so the start needs no second teleport: Wathe reads
     * exactly the players standing on the map. Several players on one anchor are spread two
     * blocks apart inside the map's play area instead of stacking.
     *
     * @return the number of players moved to an arrival point
     */
    private int stageRosterOnArrivals(MinecraftServer minecraftServer, MapDefinition map,
            Collection<UUID> players) {
        ServerWorld overworld = minecraftServer.getOverworld();
        if (overworld == null || players.isEmpty()) return 0;
        BlockPos origin = ServerMapManager.get().pasteOrigin(map);
        if (origin == null) return 0;
        List<MapPoint> points = map.variables().spawnPoints();
        Box play = map.variables().playArea();
        // The roster fills the map's own arrival points, starting at the one nearest the
        // play-area centre and then always the point farthest from those already taken, so
        // players sit as evenly around the map as its authored seats allow.
        List<MapPoint> order = arrivalOrder(points, play, origin);
        int index = 0;
        int staged = 0;
        BlockPos spawnSpot = null;
        float spawnYaw = 0.0F;
        float spawnPitch = 0.0F;
        for (UUID playerId : players) {
            ServerPlayerEntity player = minecraftServer.getPlayerManager().getPlayer(playerId);
            if (player == null) continue;
            MapPoint point = order.get(index % order.size());
            Vec3i offset = point.offset();
            double anchorX = origin.getX() + offset.getX() + 0.5;
            double anchorZ = origin.getZ() + offset.getZ() + 0.5;
            int startY = origin.getY() + offset.getY();
            int top = play == null ? startY + FREE_SPOT_SCAN
                    : origin.getY() + (int) Math.floor(play.maxY) - 1;
            BlockPos spot = standingSpot(overworld, MathHelper.floor(anchorX), startY,
                    MathHelper.floor(anchorZ), top);
            if (spot == null) {
                // Last resort: another arrival point of the same map beats a solid wall.
                for (MapPoint other : points) {
                    spot = standingSpot(overworld,
                            origin.getX() + other.offset().getX(), startY,
                            origin.getZ() + other.offset().getZ(), top);
                    if (spot != null) break;
                }
            }
            if (spot == null) {
                WatheUtils.LOGGER.warn(
                        "No standing spot near arrival {} of {} for {}; leaving them where they are",
                        offset, map.id(), player.getName().getString());
                continue;
            }
            double x = spot.getX() + 0.5;
            double z = spot.getZ() + 0.5;
            if (play != null) {
                x = Math.max(origin.getX() + play.minX + 0.5,
                        Math.min(origin.getX() + play.maxX - 0.5, x));
                z = Math.max(origin.getZ() + play.minZ + 0.5,
                        Math.min(origin.getZ() + play.maxZ - 0.5, z));
            }
            WatheUtils.LOGGER.info("Placed {} at {}, {}, {} (arrival {}, seat {}, feet {}, head {})",
                    player.getName().getString(), x, spot.getY(), z, offset, index,
                    overworld.getBlockState(spot).getBlock(),
                    overworld.getBlockState(spot.up()).getBlock());
            player.teleport(overworld, x, spot.getY(), z, point.yaw(), point.pitch());
            stagedSeats.put(playerId, spot);
            if (spawnSpot == null) {
                spawnSpot = spot;
                spawnYaw = point.yaw();
                spawnPitch = point.pitch();
            }
            index++;
            staged++;
        }
        // The authored arrival is a doorway on some maps and Wathe places participants on the
        // map spawn a second later; the verified spot becomes the spawn so that placement, and
        // every respawn, lands in air instead of inside the closed door.
        if (spawnSpot != null) {
            ServerMapManager.get().alignSpawn(spawnSpot, spawnYaw, spawnPitch);
        }
        return staged;
    }

    /**
     * The order in which the roster fills the map's arrival points: the point nearest the
     * play-area centre first, then repeatedly the remaining point farthest from every point
     * already taken. With the authored seats that keeps the gaps between players as even as
     * the map allows instead of lining them up along one axis.
     */
    private static List<MapPoint> arrivalOrder(List<MapPoint> points, Box play, BlockPos origin) {
        if (points.size() <= 1) return List.copyOf(points);
        double centreX = play == null
                ? origin.getX() + 0.5
                : origin.getX() + (play.minX + play.maxX) / 2.0;
        double centreZ = play == null
                ? origin.getZ() + 0.5
                : origin.getZ() + (play.minZ + play.maxZ) / 2.0;
        List<MapPoint> remaining = new ArrayList<>(points);
        MapPoint nearest = remaining.get(0);
        double shortest = Double.MAX_VALUE;
        for (MapPoint point : remaining) {
            double dx = origin.getX() + point.offset().getX() - centreX;
            double dz = origin.getZ() + point.offset().getZ() - centreZ;
            double distance = dx * dx + dz * dz;
            if (distance < shortest) {
                shortest = distance;
                nearest = point;
            }
        }
        List<MapPoint> order = new ArrayList<>(points.size());
        order.add(nearest);
        remaining.remove(nearest);
        while (!remaining.isEmpty()) {
            MapPoint next = remaining.get(0);
            double widest = -1.0;
            for (MapPoint candidate : remaining) {
                double closest = Double.MAX_VALUE;
                for (MapPoint chosen : order) {
                    double dx = candidate.offset().getX() - chosen.offset().getX();
                    double dz = candidate.offset().getZ() - chosen.offset().getZ();
                    closest = Math.min(closest, dx * dx + dz * dz);
                }
                if (closest > widest) {
                    widest = closest;
                    next = candidate;
                }
            }
            order.add(next);
            remaining.remove(next);
        }
        return order;
    }

    /**
     * Nearest column, in distance order, tried for a standing spot around an arrival.
     */
    private static final int[][] NEARBY = {
            {0, 0}, {1, 0}, {-1, 0}, {0, 1}, {0, -1},
            {1, 1}, {-1, 1}, {1, -1}, {-1, -1},
            {2, 0}, {-2, 0}, {0, 2}, {0, -2},
    };

    /**
     * The first spot at or above {@code startY} and at or below {@code topY} with air at the
     * feet and the head and a block under the feet, checking the exact column before its
     * neighbours so a wall next to the arrival does not hide the corridor. Returns {@code null}
     * when nothing qualifies; a caller must then place nobody rather than put a player in a
     * solid block, where suffocation kills them during the warmup.
     */
    private static BlockPos standingSpot(ServerWorld world, int x, int startY, int z, int topY) {
        if (topY < startY) return null;
        for (int y = startY; y <= topY; y++) {
            for (int[] offset : NEARBY) {
                int spotX = x + offset[0];
                int spotZ = z + offset[1];
                if (standable(world, spotX, y, spotZ)) return new BlockPos(spotX, y, spotZ);
            }
        }
        return null;
    }

    /**
     * Air at the feet and the head, with a collidable block right below so the player does not
     * fall through a hole. The feet and head cells must be strictly air, not merely free of
     * collision: a Wathe steel door whose frame stands where the arrival points has no
     * collision while it is open and closes a tick after the staging, and a player standing in
     * that frame then suffocates for the whole warmup.
     */
    private static boolean standable(ServerWorld world, int x, int y, int z) {
        BlockPos.Mutable pos = new BlockPos.Mutable();
        if (!world.getBlockState(pos.set(x, y, z)).isAir()) return false;
        if (!world.getBlockState(pos.set(x, y + 1, z)).isAir()) return false;
        return !world.getBlockState(pos.set(x, y - 1, z)).getCollisionShape(world, pos).isEmpty();
    }

    /**
     * Replaces Wathe's ready area with the map's play area for the start window.
     *
     * <p>Wathe's startGame and initialize count participants by reading the ready area; an
     * arena-staged roster stands at the arrival points, which are inside the play area but
     * not the lobby ready strip. The swap is undone by {@link #restoreReadyArea} once the
     * round runs or the start fails, and the two areas are restored from the saved value so
     * the server config's ready area is never lost.
     */
    private void swapReadyAreaForStart(MinecraftServer minecraftServer) {
        if (readyAreaSwapped) return;
        ServerWorld overworld = minecraftServer.getOverworld();
        if (overworld == null) return;
        MapVariablesWorldComponent areas;
        try {
            areas = MapVariablesWorldComponent.KEY.get(overworld);
        } catch (RuntimeException e) {
            WatheUtils.LOGGER.warn("Could not read the map variables for the start window", e);
            return;
        }
        if (areas == null) return;
        Box playArea = areas.getPlayArea();
        if (playArea == null) return;
        savedReadyArea = areas.getReadyArea();
        areas.setReadyArea(playArea);
        readyAreaSwapped = true;
        WatheUtils.LOGGER.info("Ready area replaced by the play area for the start window");
    }

    /**
     * Restores the ready area once Wathe finished initialization. Called by
     * {@code RoundGlue} from {@code ON_FINISH_INITIALIZE}: the participant filter runs
     * later than {@code startGame} returns, so the swap has to outlive the RUNNING phase
     * transition and end with the initialize event.
     */
    public void finishStartWindow() {
        restoreReadyArea();
    }

    /** Undoes {@link #swapReadyAreaForStart}; safe to call when no swap is active. */
    private void restoreReadyArea() {
        if (!readyAreaSwapped) return;
        readyAreaSwapped = false;
        Box saved = savedReadyArea;
        savedReadyArea = null;
        MinecraftServer current = server;
        ServerWorld overworld = current == null ? null : current.getOverworld();
        if (overworld == null || saved == null) return;
        try {
            MapVariablesWorldComponent areas = MapVariablesWorldComponent.KEY.get(overworld);
            areas.setReadyArea(saved);
            WatheUtils.LOGGER.info("Ready area restored after the start window");
        } catch (RuntimeException e) {
            WatheUtils.LOGGER.warn("Could not restore the ready area", e);
        }
    }

    /** Returns the frozen roster to the lobby spawn after a start that never handed off. */
    private void returnRosterToLobby(MinecraftServer minecraftServer) {
        if (stagedRoster.isEmpty()) return;
        ServerWorld overworld = minecraftServer.getOverworld();
        if (overworld == null) return;
        BlockPos spawn = config().lobbySpawnPos();
        int returned = 0;
        for (UUID playerId : stagedRoster) {
            ServerPlayerEntity player = minecraftServer.getPlayerManager().getPlayer(playerId);
            if (player == null || player.isSpectator()) continue;
            player.teleport(overworld, spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5,
                    90.0F, 0.0F);
            returned++;
        }
        if (returned > 0) {
            WatheUtils.LOGGER.info("Returned {} staged player(s) to the lobby", returned);
        }
    }

    /**
     * Hands the pasted map to Wathe. Wathe does not necessarily initialize inside
     * startGame: on the dev server the participants were placed about three seconds after
     * it returned. STARTING therefore watches the component until it initializes.
     */
    private boolean startWatheRound(MinecraftServer minecraftServer) {
        MapDefinition map = MapServices.isInstalled() && currentMapId != null
                ? MapServices.pool().get(currentMapId).orElse(null)
                : null;
        if (map == null) {
            WatheUtils.LOGGER.error("Cannot start the round: map {} is no longer available",
                    currentMapId);
            enterIdle(minecraftServer, false, "the round map disappeared");
            return false;
        }
        GameMode mode = roundMode;
        if (mode == null) {
            WatheUtils.LOGGER.error("Cannot start {}: no mode was chosen for the round", map.id());
            enterIdle(minecraftServer, false, "no round mode was chosen");
            return false;
        }
        MapEffect effect = effectForTimeOfDay(resolveEffect(map), timeOfDayFor(mode, map));
        roundTimeOfDay = timeOfDayFor(mode, map);
        setPhase(GamePhase.STARTING, 0, "starting " + map.id());
        // The start window: Wathe counts its roster through the ready area, so the play area
        // answers that read from here on, and the roster is placed on the map's arrivals
        // right before Wathe is asked to start.
        swapReadyAreaForStart(minecraftServer);
        // The roster was placed when the paste happened; only a player who is no longer
        // inside the play area (fell out, wandered off) is put back, so the start does not
        // teleport everybody a second time.
        List<UUID> outside = playersOutsidePlayArea(minecraftServer, map);
        if (!outside.isEmpty()) {
            int staged = stageRosterOnArrivals(minecraftServer, map, outside);
            WatheUtils.LOGGER.info("Placed {} participant(s) back inside the play area", staged);
        }

        internalStart = true;
        try {
            // Wathe's startGame takes the round length in ticks, not minutes.
            GameFunctions.startGame(minecraftServer.getOverworld(), mode, effect,
                    GameConstants.getInTicks(roundMinutes(mode), 0));
        } catch (RuntimeException e) {
            WatheUtils.LOGGER.error("Starting the Wathe game for {} failed", map.id(), e);
            enterIdle(minecraftServer, false, "startGame failed");
            return false;
        } finally {
            internalStart = false;
        }
        // Wathe may reject the start immediately (for example, when it fires its stop
        // event from inside startGame); do not watch a state it already reset.
        if (phase != GamePhase.STARTING) return false;

        rememberPlayed(map.id());
        pendingInitializeMode = mode.identifier;
        pendingInitializeTicks = INITIALIZE_WATCHDOG_TICKS;
        WatheUtils.LOGGER.info("Round {} started with mode {} and effect {}",
                map.id(), mode.identifier, effect.identifier);
        return true;
    }

    private void tickStarting(MinecraftServer minecraftServer) {
        if (watheInitialized(minecraftServer)) {
            pendingInitializeTicks = 0;
            pendingInitializeMode = null;
            // Wathe applies the effect during initialization; the map's time preset is put
            // back afterwards so the round really runs at the time it was authored for.
            MapDefinition map = MapServices.isInstalled() && currentMapId != null
                    ? MapServices.pool().get(currentMapId).orElse(null)
                    : null;
            if (map != null) {
                // Wathe re-applies the effect's own sky during initialization; the round's
                // chosen light (mode default or map preset) goes back on top of it.
                ServerMapManager.get().applyTimeOfDay(roundTimeOfDay);
            }
            // Wathe has really begun the round: this is where the scene's door rule takes
            // effect, so the warmup stayed walkable.
            ServerMapManager.get().applySteelDoorLock();
            // The ready area stays swapped until ON_FINISH_INITIALIZE; startGame itself
            // reports STARTING, while the participant filter runs ~3 s later.
            setPhase(GamePhase.RUNNING, 0, "Wathe round initialized");
            return;
        }
        // The timeout catches a startGame call Wathe never acted on, which would
        // otherwise sit in STARTING forever.
        if (pendingInitializeTicks > 0 && --pendingInitializeTicks <= 0) {
            failUninitializedRound(minecraftServer);
        }
    }

    /** Whether Wathe has begun the round whose startGame call already returned. */
    private static boolean watheInitialized(MinecraftServer minecraftServer) {
        try {
            GameWorldComponent game = GameWorldComponent.KEY.get(minecraftServer.getOverworld());
            return game.getGameStatus() != GameWorldComponent.GameStatus.INACTIVE
                    || !game.getRoles().isEmpty();
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Abandons a start whose Wathe round never initialized. */
    private void failUninitializedRound(MinecraftServer minecraftServer) {
        Identifier modeId = pendingInitializeMode;
        Identifier mapId = currentMapId;
        pendingInitializeTicks = 0;
        pendingInitializeMode = null;
        WatheUtils.LOGGER.warn("Wathe did not start {} for map {}; returning to the lobby",
                modeId, mapId);
        minecraftServer.getPlayerManager().broadcast(Text.literal(
                "Wathe did not start " + modeId + " for map " + mapId
                        + "; returning to the lobby.").formatted(Formatting.YELLOW), false);
        enterIdle(minecraftServer, false, "Wathe did not start the round");
    }

    private void openVote(MinecraftServer minecraftServer) {
        if (!MapServices.isInstalled()) {
            enterIdle(minecraftServer, false, "map services are no longer installed");
            return;
        }
        List<MapDefinition> enabled = MapServices.pool().enabled();
        if (enabled.isEmpty()) {
            enterIdle(minecraftServer, false, "no map is enabled");
            return;
        }
        List<MapDefinition> candidates = candidateMaps(enabled);
        if (candidates.isEmpty()) {
            enterIdle(minecraftServer, false, "no candidate maps are available");
            return;
        }
        int ready = readyCount(minecraftServer, null);
        // A pool mode whose minimum is above the ready count would only cancel at close,
        // so the ballot does not open until at least one pool entry can start.
        int smallestModeMinimum = smallestPoolMinimum();
        if (ready < smallestModeMinimum) {
            WatheUtils.LOGGER.info(
                    "No mode can start with {} ready player(s); smallest mode minimum is {}",
                    ready, smallestModeMinimum);
            enterIdle(minecraftServer, false,
                    "no mode can start with " + ready + " ready players");
            return;
        }
        if (enabled.size() < MIN_ENABLED_MAPS) {
            // Nothing to vote between: start the only map through the ordinary round path.
            MapDefinition only = candidates.get(0);
            GameMode mode = sampleMode(ready);
            if (ready < mode.minPlayerCount) {
                enterIdle(minecraftServer, false, "mode minimum not met");
                return;
            }
            roundMode = mode;
            currentMapId = only.id();
            announceResult(minecraftServer, only);
            return;
        }
        List<Identifier> ids = new ArrayList<>(candidates.size());
        for (MapDefinition map : candidates) ids.add(map.id());

        voting = new Voting.Session();
        voting.open(ids);
        votes.clear();
        voteCandidates = List.copyOf(ids);
        currentMapId = null;
        setPhase(GamePhase.VOTING, voteSeconds() * TICKS_PER_SECOND, "cooldown finished");
        broadcastVotes(true);
        WatheUtils.LOGGER.info("Vote opened over {} map(s): {} ready, minimum {}",
                ids.size(), ready, Math.max(voteMinPlayers(), smallestModeMinimum));
        warnIfOverQueueMax(minecraftServer, ready);
    }

    private void closeVote(MinecraftServer minecraftServer) {
        closeVote(minecraftServer, null);
    }

    /** Closes the ballot; {@code forcedMode} overrides the pool sample for this round. */
    private void closeVote(MinecraftServer minecraftServer, GameMode forcedMode) {
        // A skip can run between ticks, so drop ballots from players who are no longer
        // ready before taking the frozen roster the tally uses.
        pruneBallots(minecraftServer);
        Voting.Session session = voting;
        if (session == null) {
            cancelVote(minecraftServer, "no open vote to close");
            return;
        }
        List<UUID> roster = readyPlayerIds(minecraftServer);
        int minimum = voteMinPlayers();
        if (roster.size() < minimum) {
            cancelVote(minecraftServer, "not enough ready players at vote close");
            return;
        }

        Identifier winner;
        try {
            winner = session.close(tallyMode(), roster, ThreadLocalRandom.current());
        } catch (RuntimeException e) {
            cancelVote(minecraftServer, "vote tally failed: " + e.getMessage());
            return;
        }
        Map<Identifier, Integer> counts = session.counts();
        voting = null;
        voteCandidates = List.of();
        broadcastVotes(false, entriesFrom(counts));

        MapDefinition map = MapServices.isInstalled()
                ? MapServices.pool().get(winner).orElse(null)
                : null;
        if (map == null || !isEnabled(map.id())) {
            cancelVote(minecraftServer, "the winning map is no longer enabled");
            return;
        }
        // Wathe silently refuses to initialize a mode below its own minimum: the round
        // would stay INACTIVE and never fire ON_GAME_STOP, leaving the manager in STARTING
        // forever. Refuse before pasting so the world is not overwritten for nothing.
        int ready = roster.size();
        GameMode mode = forcedMode != null ? forcedMode : sampleMode(ready);
        int modeMinimum = mode.minPlayerCount;
        if (ready < modeMinimum) {
            WatheUtils.LOGGER.warn("Mode {} needs {} players, only {} ready; vote cancelled",
                    mode.identifier, modeMinimum, ready);
            minecraftServer.getPlayerManager().broadcast(Text.literal(
                    "Mode " + mode.identifier + " needs " + modeMinimum + " players; "
                            + (modeMinimum - ready) + " more needed. Vote cancelled.")
                    .formatted(Formatting.YELLOW), false);
            enterIdle(minecraftServer, false, "mode minimum not met");
            return;
        }
        roundMode = mode;
        currentMapId = winner;
        announceResult(minecraftServer, map);
    }

    /**
     * Shows the winning map's card and waits {@link #RESULT_SECONDS} before the paste, so the
     * players see what they are about to load instead of landing in it immediately.
     */
    private void announceResult(MinecraftServer minecraftServer, MapDefinition map) {
        broadcastResult(minecraftServer, map);
        pendingRound = map;
        resultPending = true;
        // The countdown belongs to the paste phase: the vote is over the moment the tally is
        // closed, so the ballot phase must not linger while the winner card waits.
        setPhase(GamePhase.PASTING, resultSeconds() * TICKS_PER_SECOND, "result shown");
        broadcastPhase();
    }

    /**
     * Marks every online player who is not in this round's roster as a lobby resident, so
     * Wathe's round loop neither pulls them onto the train nor kills them below it.
     */
    private void markBystandersAsResidents(MinecraftServer minecraftServer) {
        int marked = 0;
        for (ServerPlayerEntity player : minecraftServer.getPlayerManager().getPlayerList()) {
            if (stagedRoster.contains(player.getUuid())) continue;
            ServerMapManager.get().markLobbyResident(player.getUuid());
            marked++;
        }
        if (marked > 0) {
            WatheUtils.LOGGER.info("Kept {} bystander(s) out of the round", marked);
        }
    }

    private boolean beginRound(MinecraftServer minecraftServer, MapDefinition map) {
        if (!MapServices.isInstalled()) {
            WatheUtils.LOGGER.error("Cannot start {}: map services are not installed", map.id());
            return false;
        }
        // Freeze the roster this round starts with: the players ready right now, whether
        // the vote closed or an admin force start queued everyone. Warmup stages exactly
        // this roster at the map's arrival points and a failed start returns exactly them
        // to the lobby.
        stagedRoster = readyPlayerIds(minecraftServer);
        // Belt and braces: should a mark survive a forced stop, it must not follow a player
        // into the next round.
        ServerMapManager.get().clearLobbyResidents();
        MapManager manager = MapServices.manager();
        currentMapId = map.id();
        setPhase(GamePhase.PASTING, 0, "pasting " + map.id());

        boolean pasted;
        try {
            pasted = manager.paste(map);
        } catch (RuntimeException e) {
            WatheUtils.LOGGER.error("Pasting {} failed", map.id(), e);
            enterIdle(minecraftServer, false, "paste failed");
            return false;
        }
        if (!pasted) {
            WatheUtils.LOGGER.error("Could not paste {}; cancelling the round", map.id());
            enterIdle(minecraftServer, false, "paste failed");
            return false;
        }

        try {
            manager.applyVariables(map);
        } catch (RuntimeException e) {
            WatheUtils.LOGGER.error("Applying variables for {} failed", map.id(), e);
            enterIdle(minecraftServer, false, "variable apply failed");
            return false;
        }
        if (phase != GamePhase.PASTING) return false;

        // Wathe is not started yet. The map is pasted at the world's paste anchor plus its
        // saved offset. The roster stays in the lobby for the whole warmup: swapping the
        // ready area to the play area this early makes Wathe see a ready roster and run its
        // own start sequence (teleports and refused startGame calls), so the swap and the
        // placement happen together at STARTING instead.
        setPhase(GamePhase.WARMUP, warmupSeconds() * TICKS_PER_SECOND, "map pasted");
        // Wathe's round loop measures every player who is alive and not spectating: a
        // bystander standing in the lobby would be killed as "fell out of the train" and put
        // back into spectator mode. Marking them as lobby residents keeps them out of it for
        // the whole round; clearScene drops the marks when the round is over.
        markBystandersAsResidents(minecraftServer);
        // The round's scene: the map's motion, its time preset and the door rule. It applies
        // from the warmup, so the arena already looks like the map while players are staged.
        ServerMapManager.get().applyScene(map.variables());
        // The roster waits on the map during the warmup; the ready area still points at the
        // lobby, so Wathe cannot mistake the placement for a ready roster. The placement runs
        // a second after the scene so anything the scene adds to the train is already there.
        pendingStageTicks = STAGE_DELAY_TICKS;
        WatheUtils.LOGGER.info("Map {} pasted; warmup started", map.id());
        return true;
    }

    private void onGameStop(GameMode mode) {
        WatheUtils.LOGGER.info("Wathe game stopped{}",
                mode == null ? "" : " (" + mode.identifier + ")");
        MinecraftServer current = server;
        if (current == null) {
            resetAll();
            return;
        }
        teleportParticipantsToLobby(current);
        // An un-ready only skips the round it was given in: the next round is filled by the
        // every-round mode and by whoever stands in the ready area.
        readyOptOut.clear();
        if (phase == GamePhase.IDLE) return;
        enterIdle(current, true, "Wathe game over");
    }

    /**
     * Returns every player who took part in the round to the lobby spawn. Wathe clears the
     * roles as the round stops, so the role is not a reliable test here: the staged roster and
     * the play area are. Lobby bystanders are left where they are.
     */
    private void teleportParticipantsToLobby(MinecraftServer minecraftServer) {
        ServerWorld overworld = minecraftServer.getOverworld();
        if (overworld == null) return;
        GameWorldComponent game = null;
        net.minecraft.util.math.Box playArea = null;
        try {
            game = GameWorldComponent.KEY.get(overworld);
            playArea = dev.doctor4t.wathe.cca.MapVariablesWorldComponent.KEY
                    .get(overworld).getPlayArea();
        } catch (RuntimeException ignored) {
            // The components may already be gone during a stop; the roster still works.
        }

        BlockPos spawn = config().lobbySpawnPos();
        int returned = 0;
        for (ServerPlayerEntity player : minecraftServer.getPlayerManager().getPlayerList()) {
            if (player.isSpectator()) continue;
            boolean rostered = stagedRoster.contains(player.getUuid());
            boolean onTheTrain = playArea != null && playArea.contains(player.getPos());
            boolean hasRole = game != null && game.getRole(player) != null;
            if (!rostered && !onTheTrain && !hasRole) continue;
            // finalizeGame resets every online player to the map spawn a moment later; the
            // resident mark is what makes it skip this player.
            ServerMapManager.get().markLobbyResident(player.getUuid());
            player.teleport(overworld, spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5,
                    90.0F, 0.0F);
            returned++;
        }
        if (returned > 0) {
            WatheUtils.LOGGER.info("Returned {} round participant(s) to the lobby", returned);
        }
    }

    private void onServerStopped(MinecraftServer stopped) {
        server = null;
        resetAll();
    }

    /** Restores the ready area before the world saves; running after the save is too late. */
    private void onServerStopping(MinecraftServer stopping) {
        restoreReadyArea();
    }

    private void onDisconnect(ServerPlayerEntity player) {
        if (player == null) return;
        UUID playerId = player.getUuid();
        boolean changed = queue.remove(playerId);
        changed |= explicitReady.remove(playerId);
        changed |= votes.remove(playerId) != null;
        if (changed) rebuildVoting();

        MinecraftServer current = server;
        if (phase == GamePhase.VOTING && current != null) {
            int minimum = voteMinPlayers();
            // The player may still be in the player list while the disconnect event runs,
            // so exclude this UUID explicitly instead of trusting readyCount alone.
            if (readyCount(current, playerId) < minimum) {
                cancelVote(current, "ready count dropped below " + minimum + " after a disconnect");
                return;
            }
            if (changed) {
                broadcastPhase();
                broadcastVotes(true);
            }
        } else if (changed) {
            broadcastPhase();
        }
    }

    private void cancelVote(MinecraftServer minecraftServer, String reason) {
        if (phase != GamePhase.VOTING) return;
        WatheUtils.LOGGER.info("Vote cancelled: {}", reason);
        voting = null;
        votes.clear();
        voteCandidates = List.of();
        currentMapId = null;
        roundMode = null;
        broadcastVotes(false, List.of());
        setPhase(GamePhase.IDLE, 0, "vote cancelled");
    }

    private void enterIdle(MinecraftServer minecraftServer, boolean clearParticipants,
                           String reason) {
        boolean wasVoting = voting != null;
        restoreReadyArea();
        // End the round's scene before the geometry is restored: the train stops and the
        // steel doors a map locked are released again.
        ServerMapManager.get().clearScene();
        // The staged geometry lives in the world component, so a long-idle staged map is
        // saved as the lobby by every autosave. The round is over here: put the lobby's own
        // play area, spawn and spectator point back before anyone reads them again.
        ServerMapManager.get().unstage();
        // WARMUP and STARTING are the phases where the roster stands in the arena without
        // roles; a failed or abandoned start returns it to the lobby. Later phases are
        // returned by Wathe's own stop handling.
        if (phase == GamePhase.WARMUP || phase == GamePhase.STARTING) {
            returnRosterToLobby(minecraftServer);
        }
        stagedRoster = List.of();
        stagedSeats.clear();
        voting = null;
        votes.clear();
        voteCandidates = List.of();
        pendingInitializeTicks = 0;
        pendingInitializeMode = null;
        pendingStageTicks = 0;
        if (clearParticipants) {
            queue.clear();
            explicitReady.clear();
        }
        currentMapId = null;
        roundMode = null;
        if (wasVoting) {
            broadcastVotes(false, List.of());
        }
        setPhase(GamePhase.IDLE, 0, reason);
    }

    private void setPhase(GamePhase next, int ticks, String reason) {
        GamePhase previous = phase;
        phase = next;
        ticksLeft = Math.max(0, ticks);
        if (next == GamePhase.RUNNING) runningTicks = 0;
        syncAutoStart(server);
        WatheUtils.LOGGER.info("Lobby phase {} -> {}{}", previous, next,
                reason == null || reason.isBlank() ? "" : " (" + reason + ")");
        broadcastPhase();
    }

    private void resetAll() {
        restoreReadyArea();
        phase = GamePhase.IDLE;
        ticksLeft = 0;
        runningTicks = 0;
        voting = null;
        voteCandidates = List.of();
        votes.clear();
        queue.clear();
        explicitReady.clear();
        lastPlayed.clear();
        stagedRoster = List.of();
        stagedSeats.clear();
        pendingInitializeTicks = 0;
        pendingInitializeMode = null;
        pendingStageTicks = 0;
        currentMapId = null;
        roundMode = null;
    }

    /**
     * Suppresses Wathe's own lobby autostart text and countdown. Our client HUD draws the
     * phase-specific line ("Voting ends in...", "Game starts in...") from the phase payload,
     * so Wathe's component stays at zero and never starts a competing round. The component
     * is optional: a missing world or an unregistered key must not disturb the phase machine.
     */
    private void syncAutoStart(MinecraftServer minecraftServer) {
        if (minecraftServer == null) return;
        try {
            ServerWorld overworld = minecraftServer.getOverworld();
            if (overworld == null) return;
            AutoStartComponent autoStart = AutoStartComponent.KEY.get(overworld);
            if (autoStart == null) return;
            if (autoStart.getTime() == 0 && autoStart.startTime == 0) return;
            autoStart.setStartTime(0);
            autoStart.setTime(0);
        } catch (RuntimeException e) {
            // Wathe's component is optional; leave the HUD unsuppressed rather than fail a tick.
        }
    }

    /**
     * Number of online players Wathe considers part of the round: a non-null role and not
     * eliminated. The component is read defensively because it may not be attached yet.
     */
    private int aliveCount() {
        MinecraftServer current = server;
        if (current == null) return 0;
        ServerWorld overworld = current.getOverworld();
        if (overworld == null) return 0;
        GameWorldComponent game;
        try {
            game = GameWorldComponent.KEY.get(overworld);
        } catch (RuntimeException e) {
            return 0;
        }
        if (game == null) return 0;

        int alive = 0;
        for (ServerPlayerEntity player : current.getPlayerManager().getPlayerList()) {
            if (game.getRole(player) == null) continue;
            if (GameFunctions.isPlayerEliminated(player)) continue;
            // A player who asked for the lobby is alive in the world but out of the round,
            // so the HUD must not count them among the survivors.
            if (ServerMapManager.get().isLobbyResident(player.getUuid())) continue;
            alive++;
        }
        return alive;
    }

    /** Re-sends the phase snapshot to one player, e.g. after their lobby state changed. */
    public void refreshPhase(ServerPlayerEntity player) {
        sendSnapshotTo(player);
    }

    /**
     * Gives a joining player the current phase immediately, plus the open tallies when a
     * vote is already running. A client that joins between transitions would otherwise
     * keep Wathe's lobby HUD until the next phase change.
     */
    private void sendSnapshotTo(ServerPlayerEntity player) {
        MinecraftServer current = server;
        if (player == null || current == null) return;
        Identifier mapId = currentMapId;
        Voting.Session session = voting;
        LobbyNetwork.sendPhase(player, phase.name(), secondsLeft(),
                readyCount(current, null), queuedCount(), maxPlayers(),
                effectiveVoteThreshold(),
                aliveCount(), session != null && isEffectivelyReady(player),
                mapId == null ? "" : mapId.toString(),
                stagedRoster.contains(player.getUuid())
                        && !ServerMapManager.get().isLobbyResident(player.getUuid()));
        if (phase == GamePhase.VOTING && session != null) {
            LobbyNetwork.sendVotes(player, true, secondsLeft(), entriesFrom(session.counts()));
        }
    }

    private void broadcastPhase() {
        MinecraftServer current = server;
        if (current == null) return;
        // Our client HUD draws the phase-specific countdown; Wathe's own autostart text
        // must stay suppressed so the two never compete or trigger a second start.
        syncAutoStart(current);
        Identifier mapId = currentMapId;
        String phaseName = phase.name();
        int seconds = secondsLeft();
        int ready = readyCount(current, null);
        int queued = queuedCount();
        int max = maxPlayers();
        int min = effectiveVoteThreshold();
        int alive = aliveCount();
        String map = mapId == null ? "" : mapId.toString();
        // Readiness is per player, so each player needs their own payload: only a player
        // who can actually cast a ballot may have the vote screen opened for them. The
        // ballot gate also closes while the winner card waits for the paste, otherwise the
        // screen would pop back up and take the controls during the result window.
        boolean ballotOpen = voting != null;
        for (ServerPlayerEntity player : current.getPlayerManager().getPlayerList()) {
            LobbyNetwork.sendPhase(player, phaseName, seconds, ready, queued, max, min, alive,
                    ballotOpen && isEffectivelyReady(player), map,
                    stagedRoster.contains(player.getUuid())
                            && !ServerMapManager.get().isLobbyResident(player.getUuid()));
        }
    }

    private void broadcastVotes(boolean open) {
        Voting.Session session = voting;
        if (session == null) return;
        broadcastVotes(open, entriesFrom(session.counts()));
    }

    private void broadcastVotes(boolean open, List<VoteS2CPayload.Entry> entries) {
        MinecraftServer current = server;
        if (current == null) return;
        LobbyNetwork.broadcastVotes(current, open, secondsLeft(), entries);
    }

    /**
     * Mirrors the winning map's card to every online player. The vote snapshot has just
     * been closed; the client shows this card for {@link #resultSeconds()} while the server
     * waits in the paste phase before loading the map.
     */
    private void broadcastResult(MinecraftServer minecraftServer, MapDefinition map) {
        String name = map.name() == null || map.name().isBlank()
                ? map.id().toString()
                : map.name();
        String author = map.author() == null ? "" : map.author();
        byte[] icon = map.icon() == null ? new byte[0] : map.icon();
        for (ServerPlayerEntity player : minecraftServer.getPlayerManager().getPlayerList()) {
            LobbyNetwork.sendResult(player, map.id().toString(), name, author, icon,
                    resultSeconds());
        }
    }

    private List<VoteS2CPayload.Entry> entriesFrom(Map<Identifier, Integer> counts) {
        if (counts.isEmpty() || !MapServices.isInstalled()) return List.of();
        List<VoteS2CPayload.Entry> entries = new ArrayList<>(counts.size());
        for (Map.Entry<Identifier, Integer> count : counts.entrySet()) {
            MapDefinition map = MapServices.pool().get(count.getKey()).orElse(null);
            if (map == null) continue;
            String name = map.name() == null ? map.id().toString() : map.name();
            String author = map.author() == null ? "" : map.author();
            entries.add(new VoteS2CPayload.Entry(
                    map.id().toString(), name, author, count.getValue(),
                    map.iconBorderColor(), map.textColor(), map.fallbackColor(),
                    map.blurhash(),
                    MapVisualsS2CPayload.hash(map.icon(), map.background(),
                            map.iconBorderColor(), map.textColor(), map.fallbackColor(),
                            map.blurhash())));
        }
        return List.copyOf(entries);
    }

    private void rebuildVoting() {
        Voting.Session session = voting;
        if (session == null) return;
        Voting.Session rebuilt = new Voting.Session();
        rebuilt.open(voteCandidates);
        for (Map.Entry<UUID, Identifier> ballot : votes.entrySet()) {
            rebuilt.vote(ballot.getKey(), ballot.getValue());
        }
        voting = rebuilt;
    }

    private boolean pruneBallots(MinecraftServer minecraftServer) {
        boolean changed = false;
        Iterator<Map.Entry<UUID, Identifier>> iterator = votes.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, Identifier> ballot = iterator.next();
            ServerPlayerEntity player = minecraftServer.getPlayerManager().getPlayer(ballot.getKey());
            if (player == null || !isEffectivelyReady(player)) {
                iterator.remove();
                changed = true;
            }
        }
        if (changed) rebuildVoting();
        return changed;
    }

    private boolean candidatesStillEnabled(List<MapDefinition> enabled) {
        if (voteCandidates.isEmpty()) return false;
        Set<Identifier> ids = new HashSet<>();
        for (MapDefinition map : enabled) ids.add(map.id());
        for (Identifier candidate : voteCandidates) {
            if (!ids.contains(candidate)) return false;
        }
        return true;
    }

    private List<MapDefinition> candidateMaps(List<MapDefinition> enabled) {
        int exclude = excludeLastPlayedMaps();
        if (exclude <= 0) {
            lastPlayed.clear();
            return List.copyOf(enabled);
        }
        while (lastPlayed.size() > exclude) {
            lastPlayed.removeFirst();
        }
        if (lastPlayed.isEmpty()) return List.copyOf(enabled);
        Set<Identifier> excluded = new HashSet<>(lastPlayed);
        List<MapDefinition> candidates = new ArrayList<>(enabled.size());
        for (MapDefinition map : enabled) {
            if (!excluded.contains(map.id())) candidates.add(map);
        }
        return candidates.isEmpty() ? List.copyOf(enabled) : List.copyOf(candidates);
    }

    /**
     * The ready count a vote needs: the configured vote minimum, raised to the smallest
     * mode minimum in the pool. Opening below it would show a ballot whose mode draws
     * Wathe refuses to start, which then cancels at close.
     */
    private int effectiveVoteThreshold() {
        return Math.max(voteMinPlayers(), smallestPoolMinimum());
    }

    private void rememberPlayed(Identifier mapId) {
        int exclude = excludeLastPlayedMaps();
        if (exclude <= 0) {
            lastPlayed.clear();
            return;
        }
        lastPlayed.remove(mapId);
        lastPlayed.addLast(mapId);
        while (lastPlayed.size() > exclude) {
            lastPlayed.removeFirst();
        }
    }

    private int readyCount(MinecraftServer minecraftServer, UUID excluded) {
        Box area = readyArea(minecraftServer);
        ServerWorld overworld = minecraftServer.getOverworld();
        int count = 0;
        for (ServerPlayerEntity player : minecraftServer.getPlayerManager().getPlayerList()) {
            UUID playerId = player.getUuid();
            if (excluded != null && excluded.equals(playerId)) continue;
            if (readyOptOut.contains(playerId)) continue;
            if (explicitReady.contains(playerId)
                    || (area != null && player.getServerWorld() == overworld && area.contains(player.getPos()))) {
                count++;
            }
        }
        return count;
    }

    private List<UUID> readyPlayerIds(MinecraftServer minecraftServer) {
        Box area = readyArea(minecraftServer);
        ServerWorld overworld = minecraftServer.getOverworld();
        List<UUID> ready = new ArrayList<>();
        for (ServerPlayerEntity player : minecraftServer.getPlayerManager().getPlayerList()) {
            if (readyOptOut.contains(player.getUuid())) continue;
            if (explicitReady.contains(player.getUuid())
                    || (area != null && player.getServerWorld() == overworld && area.contains(player.getPos()))) {
                ready.add(player.getUuid());
            }
        }
        return List.copyOf(ready);
    }

    private boolean isEffectivelyReady(ServerPlayerEntity player) {
        if (readyOptOut.contains(player.getUuid())) return false;
        if (explicitReady.contains(player.getUuid())) return true;
        MinecraftServer current = server;
        if (current == null) return false;
        Box area = readyArea(current);
        return area != null && player.getServerWorld() == current.getOverworld()
                && area.contains(player.getPos());
    }

    /**
     * Reads the ready area defensively: a missing or not-yet-registered Wathe component
     * must make area readiness false rather than crash the tick loop.
     */
    private static Box readyArea(MinecraftServer minecraftServer) {
        if (minecraftServer == null) return null;
        ServerWorld overworld = minecraftServer.getOverworld();
        if (overworld == null) return null;
        MapVariablesWorldComponent variables;
        try {
            variables = MapVariablesWorldComponent.KEY.get(overworld);
        } catch (RuntimeException e) {
            return null;
        }
        if (variables == null) return null;
        try {
            return variables.getReadyArea();
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static boolean isEnabled(Identifier mapId) {
        if (!MapServices.isInstalled()) return false;
        for (MapDefinition map : MapServices.pool().enabled()) {
            if (map.id().equals(mapId)) return true;
        }
        return false;
    }

    private int maxPlayers() {
        return queueMaxPlayers();
    }

    /** Over-capacity is advisory: the queue stays usable, but the lobby is told. */
    private void warnIfOverQueueMax(MinecraftServer minecraftServer, int ready) {
        int max = queueMaxPlayers();
        if (ready <= max) return;
        minecraftServer.getPlayerManager().broadcast(Text.literal(
                "Ready players (" + ready + ") exceed the queue maximum (" + max + ")."), false);
    }

    /**
     * Server settings are read through one place so {@code /wathe_utils reload} changes
     * the running phase machine on the next tick. Values are clamped again here in case
     * the config instance was mutated directly.
     */
    private static WatheUtilsServerConfig config() {
        return WatheUtilsServerConfig.get();
    }

    private static int voteSeconds() {
        return Math.max(1, config().voteSeconds);
    }

    private static int warmupSeconds() {
        return Math.max(0, config().warmupSeconds);
    }

    /** How long the winner card waits before the paste. */
    private static int resultSeconds() {
        return Math.max(1, config().resultSeconds);
    }

    /** A positive server override, otherwise the mode's own round length. */
    private static int roundMinutes(GameMode mode) {
        int configured = config().roundMinutes;
        return configured > 0 ? configured : mode.defaultStartTime;
    }

    /** How long IDLE waits in COOLDOWN before the vote opens. */
    private static int cooldownTicks() {
        return Math.max(1, config().idleCooldownSeconds) * TICKS_PER_SECOND;
    }

    private static int voteMinPlayers() {
        return Math.max(MIN_VOTE_PLAYERS, config().voteMinPlayers);
    }

    private static int excludeLastPlayedMaps() {
        return Math.max(0, config().excludeLastPlayedMaps);
    }

    private static int queueMaxPlayers() {
        return Math.max(1, config().queueMaxPlayers);
    }

    private static Voting.TallyMode tallyMode() {
        return "ROULETTE".equalsIgnoreCase(config().voteTallyMode)
                ? Voting.TallyMode.ROULETTE
                : Voting.TallyMode.MOST_VOTES;
    }

    /**
     * Samples the configured weighted pool for this round. Only entries whose configured
     * {@code minPlayers} the ready count meets are eligible; with none eligible the entry
     * with the largest minimum is returned so the caller can report a meaningful shortage.
     */
    private static GameMode sampleMode(int ready) {
        List<WatheUtilsServerConfig.ModeEntry> pool = config().modePool;
        if (pool == null || pool.isEmpty()) {
            WatheUtils.LOGGER.warn("modePool is empty; falling back to {}",
                    WatheGameModes.MURDER_ID);
            return WatheGameModes.MURDER;
        }

        List<GameMode> eligible = new ArrayList<>(pool.size());
        List<Integer> weights = new ArrayList<>(pool.size());
        GameMode largestRequirementMode = null;
        int largestRequirement = Integer.MIN_VALUE;
        int totalWeight = 0;
        for (WatheUtilsServerConfig.ModeEntry entry : pool) {
            GameMode mode = poolMode(entry);
            if (mode == null || entry.minPlayers < 1) continue;
            if (entry.minPlayers > largestRequirement) {
                largestRequirement = entry.minPlayers;
                largestRequirementMode = mode;
            }
            if (entry.minPlayers <= ready) {
                int weight = Math.max(1, entry.weight);
                eligible.add(mode);
                weights.add(weight);
                totalWeight += weight;
            }
        }
        if (largestRequirementMode == null) {
            WatheUtils.LOGGER.warn("modePool has no loaded modes; falling back to {}",
                    WatheGameModes.MURDER_ID);
            return WatheGameModes.MURDER;
        }
        if (eligible.isEmpty()) return largestRequirementMode;

        int roll = ThreadLocalRandom.current().nextInt(totalWeight);
        for (int i = 0; i < eligible.size(); i++) {
            roll -= weights.get(i);
            if (roll < 0) return eligible.get(i);
        }
        return eligible.getLast();
    }

    /** Resolves a pool entry to its loaded Wathe mode; null when it names none. */
    private static GameMode poolMode(WatheUtilsServerConfig.ModeEntry entry) {
        if (entry == null || entry.mode == null) return null;
        Identifier id = Identifier.tryParse(entry.mode);
        return id == null ? null : WatheGameModes.GAME_MODES.get(id);
    }

    /** Smallest configured mode minimum in the pool, defaulting to murder when none resolves. */
    private static int smallestPoolMinimum() {
        List<WatheUtilsServerConfig.ModeEntry> pool = config().modePool;
        if (pool == null) return WatheGameModes.MURDER.minPlayerCount;
        int smallest = Integer.MAX_VALUE;
        for (WatheUtilsServerConfig.ModeEntry entry : pool) {
            if (poolMode(entry) != null && entry.minPlayers >= 1) {
                smallest = Math.min(smallest, entry.minPlayers);
            }
        }
        return smallest == Integer.MAX_VALUE
                ? WatheGameModes.MURDER.minPlayerCount
                : smallest;
    }

    private static MapEffect resolveEffect(MapDefinition map) {
        MapVariables variables = map == null ? null : map.variables();
        Identifier id = variables == null ? null : variables.mapEffect();
        if (id != null) {
            MapEffect effect = WatheMapEffects.MAP_EFFECTS.get(id);
            if (effect != null) return effect;
        }
        return WatheMapEffects.GENERIC;
    }

    /**
     * The light a mode plays in by default: a loose ends round is always at sundown and a
     * discovery round always at noon, while every other mode honours the map's own preset.
     */
    private static int timeOfDayFor(GameMode mode, MapDefinition map) {
        if (mode instanceof dev.doctor4t.wathe.game.gamemode.LooseEndsGameMode) {
            return MapVariables.SUNDOWN_TICKS;
        }
        if (mode instanceof dev.doctor4t.wathe.game.gamemode.DiscoveryGameMode) {
            return MapVariables.DAY_TICKS;
        }
        return MapVariables.snapTimeOfDay(map.variables().timeOfDay());
    }

    /**
     * Wathe's Harpy effects come in a day, sundown and night variant, each setting the train
     * sky and the world time itself; picking the variant that matches the map's preset keeps
     * them in step instead of fighting over the clock.
     */
    private static MapEffect effectForTimeOfDay(MapEffect base, int ticks) {
        if (base == null) return WatheMapEffects.GENERIC;
        String path = base.identifier.getPath();
        int cut = path.lastIndexOf('_');
        if (cut <= 0) return base;
        String suffix = switch (ticks) {
            case MapVariables.SUNDOWN_TICKS -> "sundown";
            case MapVariables.NIGHT_TICKS -> "night";
            default -> "day";
        };
        MapEffect timed = WatheMapEffects.MAP_EFFECTS.get(
                Identifier.of(base.identifier.getNamespace(), path.substring(0, cut) + "_" + suffix));
        return timed != null ? timed : base;
    }
}
