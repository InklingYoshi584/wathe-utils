package online.inklingyoshi.wathe_utils.game;

import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.random.RandomGenerator;

/**
 * Server-authoritative vote tally for one round, kept deliberately free of Minecraft
 * world state and configuration so the phase machine can freeze the roster and tally
 * votes without side effects.
 *
 * <p>Only the candidates passed to {@link Session#open(Collection)} are valid ballot
 * targets. There is no abstention: every player in the roster passed to
 * {@link Session#close(TallyMode, Collection, RandomGenerator)} who never cast a ballot
 * is assigned a uniformly random candidate's vote before the tally. Ballots from players
 * who are no longer in that roster do not count, matching the rule that leaving the
 * queue drops a player's vote.
 *
 * <p>Two tally modes are supported:
 * <ul>
 *   <li>{@link TallyMode#MOST_VOTES}: plurality; ties are broken uniformly at random.</li>
 *   <li>{@link TallyMode#ROULETTE}: a candidate is drawn with probability proportional
 *       to its vote count; if no votes were cast at all, the draw is uniform.</li>
 * </ul>
 */
public final class Voting {

    /** How the winning map is chosen when a vote closes. */
    public enum TallyMode {
        /** Plurality winner, with a uniform random tie-break. */
        MOST_VOTES,
        /** Weighted random draw by vote count, uniform when nobody voted. */
        ROULETTE
    }

    private Voting() {
    }

    /**
     * Ballots for a single vote. Reusable via {@link #open(Collection)}; not thread-safe.
     */
    public static final class Session {

        private final LinkedHashSet<Identifier> candidates = new LinkedHashSet<>();
        private final Map<UUID, Identifier> ballots = new LinkedHashMap<>();

        /**
         * Starts a new vote over {@code candidates}, clearing all previous ballots.
         * Duplicate ids are ignored and insertion order is preserved. An empty collection
         * is allowed, but {@link #close(TallyMode, Collection, RandomGenerator)} then
         * fails because there is nothing to choose.
         *
         * @param candidates every map id that may be voted for
         */
        public void open(Collection<Identifier> candidates) {
            Objects.requireNonNull(candidates, "candidates");
            this.candidates.clear();
            this.ballots.clear();
            for (Identifier candidate : candidates) {
                if (candidate != null) {
                    this.candidates.add(candidate);
                }
            }
        }

        /**
         * Records or replaces {@code voter}'s ballot. A player may change their vote as
         * often as they like until close.
         *
         * @return {@code false} when the player or map id is null, or the map is not a
         *         candidate of this session; otherwise {@code true}
         */
        public boolean vote(UUID voter, Identifier mapId) {
            if (voter == null || mapId == null || !candidates.contains(mapId)) {
                return false;
            }
            ballots.put(voter, mapId);
            return true;
        }

        /**
         * Snapshot of the current ballot counts, in candidate order. Every candidate is
         * present, including those with zero votes.
         */
        public Map<Identifier, Integer> counts() {
            Map<Identifier, Integer> counts = new LinkedHashMap<>();
            for (Identifier candidate : candidates) {
                counts.put(candidate, 0);
            }
            for (Identifier ballot : ballots.values()) {
                counts.merge(ballot, 1, Integer::sum);
            }
            return Collections.unmodifiableMap(counts);
        }

        /**
         * Closes the vote and returns the winning map.
         *
         * <p>Applies the no-abstention rule by assigning a uniformly random candidate to
         * every player in {@code queuedPlayers} who has no ballot, then tallies only the
         * ballots of those players. {@link TallyMode#MOST_VOTES} returns the plurality
         * winner and breaks ties uniformly at random. {@link TallyMode#ROULETTE} performs
         * a weighted random draw over vote counts, falling back to a uniform draw over
         * candidates when the total vote count is zero.
         *
         * @param mode          tally rule to apply
         * @param queuedPlayers players still in the queue at close; they receive a random
         *                      vote if they did not cast one
         * @param random        source of randomness for assignments, tie-breaks and draws
         * @return the selected candidate
         * @throws IllegalStateException when the session has no candidates
         */
        public Identifier close(TallyMode mode, Collection<UUID> queuedPlayers, RandomGenerator random) {
            Objects.requireNonNull(mode, "mode");
            Objects.requireNonNull(queuedPlayers, "queuedPlayers");
            Objects.requireNonNull(random, "random");
            if (candidates.isEmpty()) {
                throw new IllegalStateException("Cannot close a vote without candidates");
            }

            List<Identifier> pool = List.copyOf(candidates);
            LinkedHashSet<UUID> participants = new LinkedHashSet<>();
            for (UUID player : queuedPlayers) {
                if (player != null) {
                    participants.add(player);
                }
            }

            for (UUID player : participants) {
                ballots.computeIfAbsent(player, ignored -> pool.get(random.nextInt(pool.size())));
            }

            Map<Identifier, Integer> tally = new LinkedHashMap<>();
            for (Identifier candidate : pool) {
                tally.put(candidate, 0);
            }
            for (UUID player : participants) {
                tally.merge(ballots.get(player), 1, Integer::sum);
            }

            return mode == TallyMode.MOST_VOTES
                    ? mostVotes(pool, tally, random)
                    : roulette(pool, tally, random);
        }

        private static Identifier mostVotes(List<Identifier> pool, Map<Identifier, Integer> tally,
                                            RandomGenerator random) {
            int best = -1;
            List<Identifier> tied = new ArrayList<>();
            for (Identifier candidate : pool) {
                int votes = tally.get(candidate);
                if (votes > best) {
                    best = votes;
                    tied.clear();
                    tied.add(candidate);
                } else if (votes == best) {
                    tied.add(candidate);
                }
            }
            return tied.get(random.nextInt(tied.size()));
        }

        private static Identifier roulette(List<Identifier> pool, Map<Identifier, Integer> tally,
                                           RandomGenerator random) {
            int total = 0;
            for (Identifier candidate : pool) {
                total += tally.get(candidate);
            }
            if (total == 0) {
                return pool.get(random.nextInt(pool.size()));
            }
            int roll = random.nextInt(total);
            for (Identifier candidate : pool) {
                roll -= tally.get(candidate);
                if (roll < 0) {
                    return candidate;
                }
            }
            throw new IllegalStateException("Weighted draw did not select a candidate");
        }
    }
}
