package com.wiggleplay.app.games.fishing.logic;

import static org.junit.Assert.*;

import org.junit.Test;

public class ScoringTest {

    @Test
    public void tenSampleCatchesGiveHandComputedPoints() {
        // points = round(base x (0.8 + 0.4u) x (1 + 0.15 match) x hard 1.25), at least 1
        Object[][] rows = {
                // species, u, match, difficulty, expected
                {Species.YELLOW_PERCH, 0.5f, 2, Difficulty.EASY, 1},       // 1 x 1.0 x 1.30 = 1.30
                {Species.BROOK_TROUT, 1.0f, 2, Difficulty.EASY, 3},        // 2 x 1.2 x 1.30 = 3.12
                {Species.RAINBOW_TROUT, 0.0f, 1, Difficulty.MEDIUM, 2},    // 2 x 0.8 x 1.15 = 1.84
                {Species.RAINBOW_TROUT, 1.0f, 2, Difficulty.MEDIUM, 3},    // 2 x 1.2 x 1.30 = 3.12
                {Species.SMALLMOUTH_BASS, 0.5f, 0, Difficulty.MEDIUM, 2},  // 2 x 1.0 x 1.00 = 2.00
                {Species.WALLEYE, 0.5f, 2, Difficulty.MEDIUM, 4},          // 3 x 1.0 x 1.30 = 3.90
                {Species.COMMON_CARP, 1.0f, 2, Difficulty.HARD, 6},        // 3 x 1.2 x 1.30 x 1.25 = 5.85
                {Species.LAKE_TROUT, 0.5f, 2, Difficulty.MEDIUM, 5},       // 4 x 1.0 x 1.30 = 5.20
                {Species.NORTHERN_PIKE, 1.0f, 2, Difficulty.HARD, 8},      // 4 x 1.2 x 1.30 x 1.25 = 7.80
                {Species.NORTHERN_PIKE, 0.0f, 1, Difficulty.HARD, 5},      // 4 x 0.8 x 1.15 x 1.25 = 4.60
        };
        for (Object[] r : rows) {
            int got = Scoring.points((Species) r[0], (Float) r[1], (Integer) r[2], (Difficulty) r[3]);
            assertEquals(String.valueOf(r[0]) + " " + r[3], (int) (Integer) r[4], got);
        }
    }

    @Test
    public void scoreNeverGoesDownAndStarsFollowTheFairRule() {
        Scoring s = new Scoring();
        s.offer(10);
        s.add(-5);
        assertEquals(0, s.score());
        assertEquals(1, s.stars(Difficulty.MEDIUM));
        s.reset();
        // Medium pace floor 14: offered 10 counts as 14, so 10 points is 71% = 3 stars, 5 points is 36% = 1 star
        s.offer(10);
        s.add(10);
        assertEquals(3, s.stars(Difficulty.MEDIUM));
        s.reset();
        s.offer(10);
        s.add(6);
        assertEquals(2, s.stars(Difficulty.MEDIUM));
        s.reset();
        s.offer(10);
        s.add(5);
        assertEquals(1, s.stars(Difficulty.MEDIUM));
    }

    @Test
    public void paceFloorsBlockCheapThreeStars() {
        Scoring s = new Scoring();
        s.offer(3);
        s.add(3);
        assertEquals(1, s.stars(Difficulty.HARD));   // 3 of max(3,16)
        assertEquals(1, s.fishCount());
    }
}
