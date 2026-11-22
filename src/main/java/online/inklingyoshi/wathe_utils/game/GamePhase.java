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
    /** A map vote is open and the ballot can still change. */
    VOTING,
    /** The winner is being pasted and applied; no input is accepted. */
    PASTING,
    /** Wathe's game has started but the round is not live yet. */
    WARMUP,
    /** The round is live until Wathe stops it or an admin forces a stop. */
    RUNNING
}
