package com.wiggleplay.app.games.fishing.logic;

import com.wiggleplay.app.games.common.StarRules;

/** Points and stars of a round. An escaped fish costs only the fish: nothing is ever taken away. */
public final class Scoring {

    private int score, offered, fish;

    /**
     * Points of one fish.
     * @param sp the species
     * @param weightU weight fraction 0 to 1
     * @param match lure match 0 to 2
     * @param d the level
     * @return round(base x (0.8 + 0.4 x weightU) x (1 + 0.15 x match) x Hard 1.25), at least 1
     */
    public static int points(Species sp, float weightU, int match, Difficulty d) {
        float v = sp.basePoints * (0.8f + 0.4f * weightU) * (1f + 0.15f * match) * d.pointMul;
        return Math.max(1, Math.round(v));
    }

    /**
     * A fish bit: the points it would give count as offered (for the fair star rule).
     * @param pts the points
     */
    public void offer(int pts) {
        offered += Math.max(0, pts);
    }

    /**
     * A fish was landed.
     * @param pts the points
     */
    public void add(int pts) {
        score += Math.max(0, pts);
        fish++;
    }

    /** @return the score, never below 0 */
    public int score() { return score; }
    /** @return points offered by fish that bit */
    public int offered() { return offered; }
    /** @return fish landed */
    public int fishCount() { return fish; }

    /**
     * Stars for the round.
     * @param d the level (its pace floor keeps barely playing from earning 3 stars)
     * @return 1 to 3
     */
    public int stars(Difficulty d) {
        return StarRules.stars(score, Math.max(offered, d.paceFloor));
    }

    /** Clears the round. */
    public void reset() {
        score = 0;
        offered = 0;
        fish = 0;
    }
}
