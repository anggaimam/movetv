package com.wiggleplay.app.games.fishing.logic;

import static org.junit.Assert.*;

import org.junit.Test;

public class TackleTableTest {

    @Test
    public void matchesTheV3Table() {
        int[][] want = {
                {2, 2, 1, 0, 0, 0}, {2, 2, 0, 0, 1, 0}, {1, 1, 2, 1, 2, 0}, {1, 2, 1, 1, 0, 2},
                {1, 2, 2, 1, 1, 0}, {2, 1, 0, 0, 0, 0}, {0, 1, 1, 2, 2, 0}, {0, 0, 1, 1, 2, 2}};
        for (Species s : Species.values()) {
            for (Lure l : Lure.values()) assertEquals(s + " " + l, want[s.ordinal()][l.ordinal()], TackleTable.match(s, l));
        }
    }

    @Test
    public void everyLureIsLovedByAtLeastOneSpecies() {
        for (Lure l : Lure.values()) {
            boolean loved = false;
            for (Species s : Species.values()) loved |= TackleTable.match(s, l) == 2;
            assertTrue(l.toString(), loved);
        }
    }

    @Test
    public void actionsFollowTheTable() {
        assertEquals(Lure.Action.CRANK, Lure.PADDLE.action);
        assertEquals(Lure.Action.CRANK, Lure.PLUG.action);
        assertEquals(Lure.Action.WIGGLE, Lure.WORM.action);
        assertEquals(Lure.Action.WIGGLE, Lure.JIG.action);
        assertEquals(Lure.Action.WIGGLE, Lure.SPOON.action);
        assertEquals(Lure.Action.WIGGLE, Lure.POPPER.action);
    }

    @Test
    public void speciesCyclesRunSixToFourteenAndSixteenForTheBigOne() {
        for (Species s : Species.values()) {
            assertEquals(s.cyclesMin, s.cyclesNeeded(0f));
            assertTrue(s.cyclesNeeded(0.79f) <= s.cyclesMax);
            assertEquals(Species.BIG_CYCLES, s.cyclesNeeded(0.8f));
            assertTrue(s.cyclesMin >= 6 && s.cyclesMax <= 14);
        }
    }
}
