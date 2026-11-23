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
import net.minecraft.util.math.Box;
import online.inklingyoshi.wathe_utils.WatheUtils;
import online.inklingyoshi.wathe_utils.config.WatheUtilsServerConfig;
import online.inklingyoshi.wathe_utils.map.MapDefinition;
import online.inklingyoshi.wathe_utils.map.MapManager;
import online.inklingyoshi.wathe_utils.map.MapServices;
import online.inklingyoshi.wathe_utils.map.MapVariables;
import online.inklingyoshi.wathe_utils.network.LobbyNetwork;
import online.inklingyoshi.wathe_utils.network.VoteC2SPayload;
import online.inklingyoshi.wathe_utils.network.VoteS2CPayload;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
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
 * explicit ready flag or standing inside Wathe's ready area), opens a map vote once the
 * configured ready threshold is met, freezes the roster at close, pastes and applies
 * the chosen map, hands the round to Wathe through {@link GameFunctions#startGame}, and
 * then counts down a warmup before declaring the round live. Wathe's stop event returns
 * the lobby to {@link GamePhase#IDLE}.
 *
 * <p>All state is in memory: a server restart deliberately loses the queue, votes and
 * last-played history. The manager is a singleton because it is the one place that may
 * mutate the phase, and all commands and network handlers go through it.
 */
public final class RoundManager {

    private static final int TICKS_PER_SECOND = 20;

    /** How long WARMUP waits for Wathe to initialize the round before giving up. */
    private static final int INITIALIZE_WATCHDOG_TICKS = 5 * TICKS_PER_SECOND;

    /** How long the client scrolls the winning-map card before the round is pasted. */
    private static final int RESULT_SECONDS = 3;

    /** Design section 1: with fewer than two maps the queue system stays out of the way. */
    private static final int MIN_ENABLED_MAPS = 2;

    /** A vote below this many players never makes sense, whatever the config says. */
    private static final int MIN_VOTE_PLAYERS = 2;

    private static final RoundManager INSTANCE = new RoundManager();

    private static boolean registered;

    private final Set<UUID> queue = new LinkedHashSet<>();
    private final Set<UUID> explicitReady = new LinkedHashSet<>();
    private final Map<UUID, Identifier> votes = new LinkedHashMap<>();
    private final Deque<Identifier> lastPlayed = new ArrayDeque<>();

    private GamePhase phase = GamePhase.IDLE;
    private int ticksLeft;
    private int cooldownTicks;
    private Voting.Session voting;
    private List<Identifier> voteCandidates = List.of();
    private Identifier currentMapId;
    private MinecraftServer server;
    /** True only while {@link #beginRound} is handing a pasted map to Wathe. */
    private boolean internalStart;
    /** Ticks left to wait for Wathe to initialize; zero when the watchdog is not armed. */
    private int pendingInitializeTicks;
    /** Mode of the round being initialized, named by the watchdog's warning. */
    private Identifier pendingInitializeMode;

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
        ServerPlayConnectionEvents.DISCONNECT.register(
                (handler, minecraftServer) -> INSTANCE.onDisconnect(handler.player));
        ServerLifecycleEvents.SERVER_STOPPED.register(INSTANCE::onServerStopped);
        WatheUtils.LOGGER.info("Round manager registered");
    }

    /** Current server-authoritative phase. */
    public GamePhase phase() {
        return phase;
    }

    /**
     * Whether a Wathe game start may proceed. Our own round start sets {@link #internalStart}
     * for the duration of the call; anyone else may only start from IDLE, where there is no
     * vote, paste or warmup in progress to bypass.
     */
    public boolean allowsExternalStart() {
        return internalStart || phase() == GamePhase.IDLE;
    }

    /** Seconds left in the current VOTING or WARMUP countdown, otherwise zero. */
    public int secondsLeft() {
        if (phase != GamePhase.VOTING && phase != GamePhase.WARMUP) return 0;
        return Math.max(0, (ticksLeft + TICKS_PER_SECOND - 1) / TICKS_PER_SECOND);
    }

    /** The map of the current or most recently started round, or null. */
    public Identifier currentMapId() {
        return currentMapId;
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
     * Adds an online player to the queue and sets the explicit ready flag. Joining is only
     * meaningful while the lobby can still accept participants (IDLE or VOTING).
     *
     * @return true when the player is now queued
     */
    public boolean join(UUID playerId) {
        if (playerId == null) return false;
        if (phase != GamePhase.IDLE && phase != GamePhase.VOTING) return false;
        MinecraftServer current = server;
        if (current == null || current.getPlayerManager().getPlayer(playerId) == null) return false;

        boolean changed = queue.add(playerId);
        changed |= explicitReady.add(playerId);
        if (changed) broadcastPhase();
        return true;
    }

    /**
     * Removes the player from the queue, clears the explicit ready flag and drops their
     * ballot. During VOTING this cancels the vote if the ready count falls below the
     * threshold. The ready-area contribution is untouched.
     *
     * @return true when any player state was removed
     */
    public boolean leave(UUID playerId) {
        if (playerId == null) return false;
        boolean changed = queue.remove(playerId);
        changed |= explicitReady.remove(playerId);
        changed |= votes.remove(playerId) != null;
        if (changed) rebuildVoting();

        MinecraftServer current = server;
        if (phase == GamePhase.VOTING && current != null) {
            int minimum = voteMinPlayers();
            if (readyCount(current, null) < minimum) {
                cancelVote(current, "ready count dropped below " + minimum);
                return changed;
            }
            if (changed) {
                broadcastPhase();
                broadcastVotes(true);
            }
        } else if (changed) {
            broadcastPhase();
        }
        return changed;
    }

    /**
     * Toggles the player's explicit ready state. Joining is refused outside IDLE/VOTING,
     * so a later ready-item use during a round cannot silently queue someone for the next.
     *
     * @return the new queued state
     */
    public boolean toggleReady(UUID playerId) {
        if (playerId == null) return false;
        if (queue.contains(playerId)) {
            leave(playerId);
            return false;
        }
        return join(playerId);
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
        return true;
    }

    /**
     * Admin override: starts a round immediately, ignoring the vote threshold and the
     * countdown. Inside VOTING it closes the ballot; from IDLE it picks a map from the
     * candidate pool and, when nobody is ready, enters every online player.
     *
     * @return true when a round was started or an open ballot was closed
     */
    public boolean forcestart() {
        MinecraftServer current = server;
        if (current == null || !WatheUtilsServerConfig.get().enabled) return false;

        if (phase == GamePhase.VOTING) {
            closeVote(current);
            return phase != GamePhase.IDLE;
        }
        if (phase != GamePhase.IDLE || !MapServices.isInstalled()) return false;

        List<MapDefinition> enabled = MapServices.pool().enabled();
        if (enabled.isEmpty()) return false;
        List<ServerPlayerEntity> online = current.getPlayerManager().getPlayerList();
        if (online.isEmpty()) return false;

        int ready = readyCount(current, null);
        if (ready == 0) {
            for (ServerPlayerEntity player : online) {
                queue.add(player.getUuid());
                explicitReady.add(player.getUuid());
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
        return beginRound(current, map);
    }

    /**
     * Forced stop. A running Wathe game is stopped through Wathe; a vote or an unfinished
     * warmup is simply abandoned. The queue is cleared so the lobby does not immediately
     * re-vote.
     *
     * @return true when a phase was actually stopped
     */
    public boolean stop() {
        MinecraftServer current = server;
        if (current == null || phase == GamePhase.IDLE) return false;

        GamePhase previous = phase;
        if (previous == GamePhase.WARMUP || previous == GamePhase.RUNNING) {
            try {
                GameFunctions.stopGame(current.getOverworld());
            } catch (RuntimeException e) {
                WatheUtils.LOGGER.error("Stopping the Wathe game failed", e);
            }
        }
        if (phase != GamePhase.IDLE) {
            enterIdle(current, true, idleCooldownTicks(), "forced stop");
        }
        return true;
    }

    /**
     * Ends only the current countdown: VOTING closes the ballot immediately, WARMUP starts
     * the round immediately. Any other phase is unchanged.
     *
     * @return true when a countdown was ended
     */
    public boolean skip() {
        MinecraftServer current = server;
        if (current == null) return false;
        return switch (phase) {
            case VOTING -> {
                closeVote(current);
                yield true;
            }
            case WARMUP -> {
                setPhase(GamePhase.RUNNING, 0, "warmup skipped");
                yield true;
            }
            default -> false;
        };
    }

    private void onServerTick(MinecraftServer minecraftServer) {
        server = minecraftServer;
        if (cooldownTicks > 0) cooldownTicks--;
        switch (phase) {
            case IDLE -> tickIdle(minecraftServer);
            case VOTING -> tickVoting(minecraftServer);
            case WARMUP -> tickWarmup(minecraftServer);
            case PASTING, RUNNING -> {
                // PASTING is synchronous inside the transition; RUNNING ends via Wathe.
            }
        }
    }

    private void tickIdle(MinecraftServer minecraftServer) {
        if (!WatheUtilsServerConfig.get().enabled) return;
        if (cooldownTicks > 0) return;
        if (!MapServices.isInstalled()) return;

        List<MapDefinition> enabled = MapServices.pool().enabled();
        if (enabled.size() < MIN_ENABLED_MAPS) return;
        if (readyCount(minecraftServer, null) < voteMinPlayers()) return;
        openVote(minecraftServer, enabled);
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
        // Wathe does not necessarily initialize inside startGame: on the dev server the
        // participants were placed about three seconds after it returned. Watching the
        // component on every warmup tick tolerates that delay; the timeout still catches
        // a call Wathe never acted on, which would otherwise sit in WARMUP forever.
        if (pendingInitializeTicks > 0) {
            if (watheInitialized(minecraftServer)) {
                pendingInitializeTicks = 0;
                pendingInitializeMode = null;
            } else if (--pendingInitializeTicks <= 0) {
                failUninitializedRound(minecraftServer);
                return;
            }
        }
        if (ticksLeft > 0) ticksLeft--;
        // Do not outrun the watchdog: a zero-second warmup would otherwise enter RUNNING
        // while Wathe is still INACTIVE, and that state never fires ON_GAME_STOP.
        if (ticksLeft <= 0 && pendingInitializeTicks == 0) {
            setPhase(GamePhase.RUNNING, 0, "warmup finished");
            return;
        }
        if (ticksLeft > 0 && ticksLeft % TICKS_PER_SECOND == 0) {
            broadcastPhase();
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

    /** Abandons a warmup whose Wathe round never initialized. */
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
        enterIdle(minecraftServer, false, idleCooldownTicks(), "Wathe did not start the round");
    }

    private void openVote(MinecraftServer minecraftServer, List<MapDefinition> enabled) {
        List<MapDefinition> pool = candidateMaps(enabled);
        if (pool.isEmpty()) return;
        List<Identifier> ids = new ArrayList<>(pool.size());
        for (MapDefinition map : pool) ids.add(map.id());

        int ready = readyCount(minecraftServer, null);
        voting = new Voting.Session();
        voting.open(ids);
        votes.clear();
        voteCandidates = List.copyOf(ids);
        currentMapId = null;
        setPhase(GamePhase.VOTING, voteSeconds() * TICKS_PER_SECOND, "ready threshold reached");
        broadcastVotes(true);
        WatheUtils.LOGGER.info("Vote opened over {} map(s): {} ready, minimum {}",
                ids.size(), ready, voteMinPlayers());
        warnIfOverQueueMax(minecraftServer, ready);
    }

    private void closeVote(MinecraftServer minecraftServer) {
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
        // would stay INACTIVE and never fire ON_GAME_STOP, leaving the manager in WARMUP
        // forever. Refuse before pasting so the world is not overwritten for nothing.
        GameMode mode = resolveMode(map);
        int modeMinimum = mode.minPlayerCount;
        int ready = roster.size();
        if (ready < modeMinimum) {
            WatheUtils.LOGGER.warn("Mode {} needs {} players, only {} ready; vote cancelled",
                    mode.identifier, modeMinimum, ready);
            minecraftServer.getPlayerManager().broadcast(Text.literal(
                    "Mode " + mode.identifier + " needs " + modeMinimum + " players; "
                            + (modeMinimum - ready) + " more needed. Vote cancelled.")
                    .formatted(Formatting.YELLOW), false);
            enterIdle(minecraftServer, false, idleCooldownTicks(), "mode minimum not met");
            return;
        }
        currentMapId = winner;
        broadcastResult(minecraftServer, map);
        beginRound(minecraftServer, map);
    }

    private boolean beginRound(MinecraftServer minecraftServer, MapDefinition map) {
        if (!MapServices.isInstalled()) {
            WatheUtils.LOGGER.error("Cannot start {}: map services are not installed", map.id());
            return false;
        }
        MapManager manager = MapServices.manager();
        currentMapId = map.id();
        setPhase(GamePhase.PASTING, 0, "pasting " + map.id());

        boolean pasted;
        try {
            pasted = manager.paste(map);
        } catch (RuntimeException e) {
            WatheUtils.LOGGER.error("Pasting {} failed", map.id(), e);
            enterIdle(minecraftServer, false,
                    idleCooldownTicks(), "paste failed");
            return false;
        }
        if (!pasted) {
            WatheUtils.LOGGER.error("Could not paste {}; cancelling the round", map.id());
            enterIdle(minecraftServer, false,
                    idleCooldownTicks(), "paste failed");
            return false;
        }

        try {
            manager.applyVariables(map);
        } catch (RuntimeException e) {
            WatheUtils.LOGGER.error("Applying variables for {} failed", map.id(), e);
            enterIdle(minecraftServer, false,
                    idleCooldownTicks(), "variable apply failed");
            return false;
        }
        if (phase != GamePhase.PASTING) return false;

        GameMode mode = resolveMode(map);
        MapEffect effect = resolveEffect(map);
        internalStart = true;
        try {
            // Wathe's startGame takes the round length in ticks, not minutes.
            GameFunctions.startGame(minecraftServer.getOverworld(), mode, effect,
                    GameConstants.getInTicks(roundMinutes(mode), 0));
        } catch (RuntimeException e) {
            WatheUtils.LOGGER.error("Starting the Wathe game for {} failed", map.id(), e);
            enterIdle(minecraftServer, false,
                    idleCooldownTicks(), "startGame failed");
            return false;
        } finally {
            internalStart = false;
        }
        // Wathe may reject the start immediately (for example, when it fires its stop
        // event from inside startGame); do not force a warmup over a state it reset.
        if (phase != GamePhase.PASTING) return false;

        // Wathe may also initialize a tick or more after startGame returns, so the round
        // state is not judged here; WARMUP watches it for five seconds instead.
        rememberPlayed(map.id());
        pendingInitializeMode = mode.identifier;
        pendingInitializeTicks = INITIALIZE_WATCHDOG_TICKS;
        setPhase(GamePhase.WARMUP, warmupSeconds() * TICKS_PER_SECOND, "Wathe round started");
        WatheUtils.LOGGER.info("Round {} started with mode {} and effect {}",
                map.id(), mode.identifier, effect.identifier);
        return true;
    }

    private void onGameStop(GameMode mode) {
        WatheUtils.LOGGER.info("Wathe game stopped{}",
                mode == null ? "" : " (" + mode.identifier + ")");
        MinecraftServer current = server;
        int cooldown = idleCooldownTicks();
        if (current == null) {
            resetAll();
            return;
        }
        if (phase == GamePhase.IDLE) {
            cooldownTicks = Math.max(cooldownTicks, cooldown);
            return;
        }
        enterIdle(current, true, cooldown, "Wathe game over");
    }

    private void onServerStopped(MinecraftServer stopped) {
        server = null;
        resetAll();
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
        broadcastVotes(false, List.of());
        setPhase(GamePhase.IDLE, 0, "vote cancelled");
    }

    private void enterIdle(MinecraftServer minecraftServer, boolean clearParticipants,
                           int cooldown, String reason) {
        boolean wasVoting = voting != null;
        voting = null;
        votes.clear();
        voteCandidates = List.of();
        pendingInitializeTicks = 0;
        pendingInitializeMode = null;
        if (clearParticipants) {
            queue.clear();
            explicitReady.clear();
        }
        currentMapId = null;
        cooldownTicks = Math.max(cooldownTicks, cooldown);
        if (wasVoting) {
            broadcastVotes(false, List.of());
        }
        setPhase(GamePhase.IDLE, 0, reason);
    }

    private void setPhase(GamePhase next, int ticks, String reason) {
        GamePhase previous = phase;
        phase = next;
        ticksLeft = Math.max(0, ticks);
        syncAutoStart(server);
        WatheUtils.LOGGER.info("Lobby phase {} -> {}{}", previous, next,
                reason == null || reason.isBlank() ? "" : " (" + reason + ")");
        broadcastPhase();
    }

    private void resetAll() {
        phase = GamePhase.IDLE;
        ticksLeft = 0;
        cooldownTicks = 0;
        voting = null;
        voteCandidates = List.of();
        votes.clear();
        queue.clear();
        explicitReady.clear();
        lastPlayed.clear();
        pendingInitializeTicks = 0;
        pendingInitializeMode = null;
        currentMapId = null;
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

    private void broadcastPhase() {
        MinecraftServer current = server;
        if (current == null) return;
        // Our client HUD draws the phase-specific countdown; Wathe's own autostart text
        // must stay suppressed so the two never compete or trigger a second start.
        syncAutoStart(current);
        Identifier mapId = currentMapId;
        LobbyNetwork.broadcastPhase(current, phase.name(), secondsLeft(),
                readyCount(current, null), queuedCount(), maxPlayers(),
                mapId == null ? "" : mapId.toString());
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
     * been closed; the client scrolls this card for {@link #RESULT_SECONDS} while the
     * server moves on to pasting.
     */
    private void broadcastResult(MinecraftServer minecraftServer, MapDefinition map) {
        String name = map.name() == null || map.name().isBlank()
                ? map.id().toString()
                : map.name();
        String author = map.author() == null ? "" : map.author();
        byte[] icon = map.icon() == null ? new byte[0] : map.icon();
        for (ServerPlayerEntity player : minecraftServer.getPlayerManager().getPlayerList()) {
            LobbyNetwork.sendResult(player, map.id().toString(), name, author, icon,
                    RESULT_SECONDS);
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
            entries.add(new VoteS2CPayload.Entry(map.id().toString(), name, author, count.getValue()));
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
            if (explicitReady.contains(player.getUuid())
                    || (area != null && player.getServerWorld() == overworld && area.contains(player.getPos()))) {
                ready.add(player.getUuid());
            }
        }
        return List.copyOf(ready);
    }

    private boolean isEffectivelyReady(ServerPlayerEntity player) {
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

    /** A positive server override, otherwise the mode's own round length. */
    private static int roundMinutes(GameMode mode) {
        int configured = config().roundMinutes;
        return configured > 0 ? configured : mode.defaultStartTime;
    }

    private static int idleCooldownTicks() {
        return Math.max(0, config().idleCooldownSeconds) * TICKS_PER_SECOND;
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

    private static GameMode resolveMode(MapDefinition map) {
        MapVariables variables = map == null ? null : map.variables();
        Identifier id = variables == null ? null : variables.defaultMode();
        if (id != null) {
            GameMode mode = WatheGameModes.GAME_MODES.get(id);
            if (mode != null) return mode;
        }
        return WatheGameModes.MURDER;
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
}
