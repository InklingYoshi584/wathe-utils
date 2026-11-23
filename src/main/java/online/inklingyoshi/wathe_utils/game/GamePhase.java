package online.inklingyoshi.wathe_utils.game;

/**
 * Server-authoritative lobby and round phase.
 *
 * <p>The phase is the single source of truth for what the lobby is doing: whether the
 * ready item queues players, whether a vote is open, and whether Wathe's round is still
 * warming up. Clients only mirror it for display, so the names are part of the wire
 * format and must stay stable.
 */
public enum GamePhase {
    /** No vote and no round; ready players may gather. */
    IDLE,
    /** Enough players are ready; the short wait before a vote opens. */
    COOLDOWN,
    /** A map vote is open and the ballot can still change. */
    VOTING,
    /** The winner is being pasted and applied; no input is accepted. */
    PASTING,
    /** The map is pasted; the lobby waits out the warmup before Wathe starts. */
    WARMUP,
    /** Wathe's game start was requested; the round is initializing. */
    STARTING,
    /** The round is live until Wathe stops it or an admin forces a stop. */
    RUNNING
}
