package com.wiggleplay.app.games.fishing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FishingFlowTest {
    private FishingFlow fished() {
        FishingFlow f = new FishingFlow(180f);
        f.start();
        f.tick(30f);
        f.arrive();
        f.tackleDone();
        return f;
    }

    @Test
    public void tackleAutoPicksAfterTwoMinutes() {
        FishingFlow f = new FishingFlow(180f);
        f.start();
        f.arrive();
        assertEquals(FishingFlow.Phase.TACKLE, f.phase());
        f.tick(FishingFlow.TACKLE_S - 0.1f);
        assertFalse(f.tackleTimeUp());
        f.tick(0.2f);
        assertTrue(f.tackleTimeUp());
        f.tackleDone();
        assertEquals(FishingFlow.Phase.FISHING, f.phase());
        assertEquals(0f, f.clock(), 0.01f);   // the round clock waited
    }

    @Test
    public void threeMissesEndTheVisitButTwoDoNot() {
        FishingFlow f = fished();
        f.recordMiss();
        f.recordMiss();
        assertFalse(f.visitOver());
        f.recordMiss();
        assertTrue(f.visitOver());
        f.leave();
        assertEquals(FishingFlow.Phase.SAILING, f.phase());
    }

    @Test
    public void aCatchResetsMissesAndEndsTheVisit() {
        FishingFlow f = fished();
        f.recordMiss();
        f.recordMiss();
        f.recordCatch();
        assertEquals(0, f.misses());
        assertTrue(f.visitOver());
        assertEquals(1, f.catches());
    }

    @Test
    public void sixtySecondsAtTheSpotEndTheVisit() {
        FishingFlow f = fished();
        f.tick(59.9f);
        assertFalse(f.visitOver());
        f.tick(0.2f);
        assertTrue(f.visitOver());
    }

    @Test
    public void emptiedSchoolEndsTheVisit() {
        FishingFlow f = fished();
        assertFalse(f.visitOver());
        f.schoolEmptied();
        assertTrue(f.visitOver());
    }

    @Test
    public void aFightIsNeverCutOffByTheVisitRules() {
        FishingFlow f = fished();
        f.setFighting(true);
        f.tick(70f);
        assertFalse(f.visitOver());
        f.setFighting(false);
        assertTrue(f.visitOver());
    }

    @Test
    public void clockExpiryMidFightLetsItFinishButOnlyFifteenSeconds() {
        FishingFlow f = new FishingFlow(180f);
        f.start();
        f.tick(170f);
        f.arrive();
        f.tackleDone();
        f.setFighting(true);
        f.tick(10.5f);
        assertTrue(f.clock() > 180f);
        assertFalse(f.roundOver());
        f.recordCatch();
        assertTrue(f.roundOver());
        FishingFlow g = new FishingFlow(180f);
        g.start();
        g.tick(179f);
        g.arrive();
        g.tackleDone();
        g.setFighting(true);
        g.tick(14f);
        assertFalse(g.roundOver());
        g.tick(2.1f);
        assertTrue(g.roundOver());
    }

    @Test
    public void clockExpiryWhileSailingEndsTheRoundAtOnce() {
        FishingFlow f = new FishingFlow(180f);
        f.start();
        f.tick(179.9f);
        assertFalse(f.roundOver());
        f.tick(0.2f);
        assertTrue(f.roundOver());
        f.finish();
        assertEquals(FishingFlow.Phase.RESULTS, f.phase());
    }

    @Test
    public void pauseFreezesTheClockAndTheTimers() {
        FishingFlow f = new FishingFlow(180f);
        f.start();
        f.tick(3f);
        f.setPaused(true);
        f.tick(100f);
        assertEquals(3f, f.clock(), 0.001f);
        f.setPaused(false);
        f.tick(1f);
        assertEquals(4f, f.clock(), 0.001f);
        f.arrive();
        f.tick(3f);
        assertEquals(4f, f.clock(), 0.001f);
        assertEquals(FishingFlow.TACKLE_S - 3f, f.tackleLeft(), 0.001f);
        f.setPaused(true);
        f.tick(100f);
        assertEquals(FishingFlow.TACKLE_S - 3f, f.tackleLeft(), 0.001f);
    }

    @Test
    public void everyVisitStartsFresh() {
        FishingFlow f = fished();
        f.recordMiss();
        f.recordMiss();
        f.recordMiss();
        f.leave();
        f.arrive();
        f.tackleDone();
        assertEquals(0, f.misses());
        assertFalse(f.visitOver());
        assertEquals(2, f.visits());
    }
}
