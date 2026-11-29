package online.inklingyoshi.wathe_utils.client;

import online.inklingyoshi.wathe_utils.network.PhaseS2CPayload;
import online.inklingyoshi.wathe_utils.network.ResultS2CPayload;
import online.inklingyoshi.wathe_utils.network.VoteS2CPayload;
import online.inklingyoshi.wathe_utils.network.VotedS2CPayload;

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
    private static volatile boolean hasSnapshot;
    private static volatile boolean voted;
    private static volatile boolean canVote;
    private static volatile String votedMapId = "";
    /** Candidate ids and hashes already requested for the open vote. */
    private static volatile String prefetchedVisuals = "";

    private LobbyClientState() {
    }

    public static void acceptPhase(PhaseS2CPayload payload) {
        phase = payload;
        hasSnapshot = true;
        // Per-player: the server decides whether this recipient may cast a ballot.
        canVote = payload.canVote();
        // A ballot only exists for the open vote. Every payload outside VOTING means the
        // previous ballot is gone, including a fresh session's first snapshot.
        if (!"VOTING".equals(payload.phase())) {
            voted = false;
            votedMapId = "";
        }
    }

    /**
     * Replaces the live tally snapshot; an open vote screen re-reads it. An open snapshot
     * also prefetches every candidate's images, and a closed one forgets what was asked so
     * the next vote starts over.
     */
    public static void acceptVote(VoteS2CPayload payload) {
        vote = payload;
        if (payload.open()) {
            // A fresh ballot means the previous round is over: its winner card must not be
            // drawn again while the new vote runs, since both share the VOTING phase.
            result = null;
            prefetchVisuals(payload.entries());
        } else {
            prefetchedVisuals = "";
        }
    }

    /**
     * Requests each candidate's icon and background once per distinct id and hash. The
     * cache skips maps whose wanted hash it already holds and rate limits the rest, so the
     * per-second tally snapshot sends no further traffic while the ballots stay the same.
     */
    private static void prefetchVisuals(List<VoteS2CPayload.Entry> entries) {
        StringBuilder signature = new StringBuilder(entries.size() * 40);
        for (VoteS2CPayload.Entry entry : entries) {
            signature.append(entry.id()).append('@').append(entry.hash()).append('\n');
        }
        String current = signature.toString();
        if (current.equals(prefetchedVisuals)) {
            return;
        }
        prefetchedVisuals = current;
        for (VoteS2CPayload.Entry entry : entries) {
            MapVisualsCache.request(entry.id(), entry.hash());
        }
    }

    /** Records the server's confirmation that this player's ballot was accepted. */
    public static void acceptVoted(VotedS2CPayload payload) {
        voted = true;
        votedMapId = payload.mapId();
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
        hasSnapshot = false;
        voted = false;
        canVote = false;
        votedMapId = "";
        prefetchedVisuals = "";
    }

    /** Whether a phase snapshot has arrived since the last {@link #clear()}. */
    public static boolean hasSnapshot() {
        return hasSnapshot;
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

    /** Vote threshold of the current mode, i.e. the minimum ready count. */
    public static int minPlayers() {
        PhaseS2CPayload current = phase;
        return current == null ? 0 : current.minPlayers();
    }

    /** Players holding a role who have not been eliminated. */
    public static int alive() {
        PhaseS2CPayload current = phase;
        return current == null ? 0 : current.alive();
    }

    /** Whether the server says this player may cast a ballot in the open vote. */
    public static boolean canVote() {
        return canVote;
    }

    /** Current or most recently started map id, empty when there is none. */
    public static String mapId() {
        PhaseS2CPayload current = phase;
        return current == null ? "" : current.mapId();
    }

    public static boolean voting() {
        return "VOTING".equals(phase());
    }

    /** Whether the server accepted a ballot from this player in the open vote. */
    public static boolean voted() {
        return voted;
    }

    /** Map id of the last accepted ballot, empty when none. */
    public static String votedMapId() {
        return votedMapId;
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
