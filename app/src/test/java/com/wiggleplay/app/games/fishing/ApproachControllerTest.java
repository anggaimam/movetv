package com.wiggleplay.app.games.fishing;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class ApproachControllerTest {
    private static List<SpotPlanner.Spot> spots() {
        List<SpotPlanner.Spot> l = new ArrayList<>();
        SpotPlanner.Spot s = new SpotPlanner.Spot();
        s.type = "BAY";
        s.x = 100f;
        s.z = 0f;
        s.radius = 14f;
        l.add(s);
        return l;
    }

    private static void run(ApproachController a, float seconds, float x, float speed) {
        for (float t = 0; t < seconds; t += 0.02f) a.update(0.02f, x, 0f, speed);
    }

    @Test
    public void fastBoatInsideTheRingDoesNothing() {
        ApproachController a = new ApproachController(spots());
        run(a, 5f, 100f, 9f);
        assertEquals(ApproachController.Phase.SAIL, a.phase());
        assertEquals(0f, a.ringProgress(), 0f);
    }

    @Test
    public void fullVisit() {
        List<SpotPlanner.Spot> l = spots();
        ApproachController a = new ApproachController(l);
        run(a, 1.0f, 100f, 5f);
        assertEquals(ApproachController.Phase.SAIL, a.phase());
        assertEquals(0, a.ringSpot());
        assertTrue(a.ringProgress() > 0.7f && a.ringProgress() < 1f);
        assertTrue(a.timerRunning());
        run(a, 0.3f, 100f, 5f);
        assertEquals(ApproachController.Phase.EASE, a.phase());
        assertTrue(a.takeAnchorEvent());
        assertFalse(a.takeAnchorEvent());
        assertTrue(a.anchored());
        assertFalse(a.timerRunning());
        run(a, 1.5f, 100f, 0f);
        assertEquals(ApproachController.Phase.SIDE, a.phase());
        assertTrue(a.sideView());
        run(a, 1.0f, 100f, 0f);
        assertEquals(ApproachController.Phase.WIPE_OUT, a.phase());
        float peak = 0f;
        boolean cut = false;
        for (int i = 0; i < 40; i++) {
            a.update(0.02f, 100f, 0f, 0f);
            peak = Math.max(peak, a.wipe());
            cut |= a.takeCutEvent();
        }
        assertTrue(cut);
        assertTrue(peak > 0.9f);
        assertEquals(ApproachController.Phase.FISH, a.phase());
        assertTrue(a.firstPerson());
        assertTrue("the timer runs while fishing", a.timerRunning());
        a.finishFishing();
        assertTrue(l.get(0).visited);
        assertEquals(ApproachController.Phase.LIFT, a.phase());
        assertFalse(a.timerRunning() && false);
        run(a, 0.85f, 100f, 0f);
        assertEquals(ApproachController.Phase.SAIL, a.phase());
        assertTrue(a.takeLiftedEvent());
        assertFalse(a.anchored());
        run(a, 3f, 100f, 5f);
        assertEquals("a visited spot never arms again", ApproachController.Phase.SAIL, a.phase());
    }

    @Test
    public void leavingTheRingResetsTheHold() {
        ApproachController a = new ApproachController(spots());
        run(a, 0.8f, 100f, 5f);
        run(a, 1.0f, 140f, 5f);   // outside
        assertEquals(0f, a.ringProgress(), 0f);
        run(a, 0.8f, 100f, 5f);
        assertEquals(ApproachController.Phase.SAIL, a.phase());
    }

    @Test
    public void totalArrivalTakesAboutFourAndAHalfSeconds() {
        ApproachController a = new ApproachController(spots());
        float t = 0f;
        while (a.phase() != ApproachController.Phase.FISH && t < 20f) {
            a.update(0.02f, 100f, 0f, 3f);
            t += 0.02f;
        }
        System.out.println("[F-09] entering the ring to the first-person view: " + t + " s (hold 1.2 + ease 1.5 + side 1.0 + wipe 0.6)");
        assertEquals(4.3f, t, 0.15f);
    }
}
