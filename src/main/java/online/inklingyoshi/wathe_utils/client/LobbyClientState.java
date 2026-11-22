package online.inklingyoshi.wathe_utils.client;

import online.inklingyoshi.wathe_utils.network.PhaseS2CPayload;
import online.inklingyoshi.wathe_utils.network.ResultS2CPayload;
import online.inklingyoshi.wathe_utils.network.VoteS2CPayload;

import java.util.List;

/**
 * Latest lobby snapshots mirrored from the server, shared by the HUD and the vote and
 * result screens. The payload records are immutable, so receivers can replace whole
 * snapshots without copying; nothing here is persisted and a disconnect clears it.
 */
public final class LobbyClientState {

    private static volatile PhaseS2CPayload phase;
    private static volatile VoteS2CPayload vote;
    private static volatile ResultS2CPayload result;

    private LobbyClientState() {
    }

    public static void acceptPhase(PhaseS2CPayload payload) {
        phase = payload;
    }

    /** Replaces the live tally snapshot; an open vote screen re-reads it. */
    public static void acceptVote(VoteS2CPayload payload) {
        vote = payload;
    }

    /**
     * Stores the announced result and closes the vote. The tally snapshot is kept: the
     * result scroll draws the same cards the vote screen showed, and the winner is
     * highlighted among them.
     */
    public static void acceptResult(ResultS2CPayload payload) {
        result = payload;
    }

    /** Forgets every snapshot, e.g. after leaving the server. */
    public static void clear() {
        phase = null;
        vote = null;
        result = null;
    }

    /** Raw phase snapshot, or null before the first phase payload. */
    public static PhaseS2CPayload phaseSnapshot() {
        return phase;
    }

    /** Phase name (IDLE, VOTING, ...), empty before the first phase payload. */
    public static String phase() {
        PhaseS2CPayload current = phase;
        return current == null ? "" : current.phase();
    }

    public static int secondsLeft() {
        PhaseS2CPayload current = phase;
        return current == null ? 0 : current.secondsLeft();
    }

    public static int ready() {
        PhaseS2CPayload current = phase;
        return current == null ? 0 : current.ready();
    }

    public static int queued() {
        PhaseS2CPayload current = phase;
        return current == null ? 0 : current.queued();
    }

    public static int maxPlayers() {
        PhaseS2CPayload current = phase;
        return current == null ? 0 : current.maxPlayers();
    }

    /** Current or most recently started map id, empty when there is none. */
    public static String mapId() {
        PhaseS2CPayload current = phase;
        return current == null ? "" : current.mapId();
    }

    public static boolean voting() {
        return "VOTING".equals(phase());
    }

    /** Raw tally snapshot, or null before the first vote payload. */
    public static VoteS2CPayload voteSnapshot() {
        return vote;
    }

    public static boolean voteOpen() {
        VoteS2CPayload current = vote;
        return current != null && current.open();
    }

    public static int voteSecondsLeft() {
        VoteS2CPayload current = vote;
        return current == null ? 0 : current.secondsLeft();
    }

    public static List<VoteS2CPayload.Entry> voteEntries() {
        VoteS2CPayload current = vote;
        return current == null ? List.of() : current.entries();
    }

    /** Raw result snapshot, or null before a vote has produced one. */
    public static ResultS2CPayload result() {
        return result;
    }
}
