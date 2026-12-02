package com.wiggleplay.app.games.fishing;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public class ClueSystemTest {
    private static List<SpotPlanner.Spot> spots() {
        List<SpotPlanner.Spot> l = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            SpotPlanner.Spot s = new SpotPlanner.Spot();
            s.id = i;
            s.type = "BAY";
            s.x = i * 1000f;
            s.z = 0f;
            s.radius = 14f;
            l.add(s);
        }
        return l;
    }

    /** Runs long enough for every fade to finish with the boat at distance d from spot 0. */
    private static ClueSystem settle(List<SpotPlanner.Spot> l, float d) {
        ClueSystem c = new ClueSystem(l, 1);
        for (int i = 0; i < 300; i++) c.update(0.02f, d, 0f);
        return c;
    }

    @Test
    public void clueSetPerDistanceMatchesTheContract() {
        List<SpotPlanner.Spot> l = spots();
        float[][] cases = {{500f, 0, 0, 0, 0}, {419f, 1, 0, 0, 0}, {239f, 1, 1, 0, 0}, {109f, 1, 1, 1, 0}, {69f, 1, 1, 1, 1}, {71f, 1, 1, 1, 0}, {111f, 1, 1, 0, 0}, {241f, 1, 0, 0, 0}, {421f, 0, 0, 0, 0}};
        for (float[] k : cases) {
            ClueSystem c = settle(l, k[0]);
            assertEquals("gull at " + k[0], k[1], c.gull(0), 1e-4f);
            assertEquals("ripple at " + k[0], k[2], c.ripple(0), 1e-4f);
            assertEquals("shadow at " + k[0], k[3], c.shadow(0), 1e-4f);
            assertEquals("label at " + k[0], k[4], c.label(0), 1e-4f);
            assertEquals(0f, c.gull(1), 0f);   // the other spot is 1 km away
        }
    }

    @Test
    public void cluesFadeInOverOneAndAHalfSecondsAndNeverPop() {
        ClueSystem c = new ClueSystem(spots(), 1);
        float prev = 0f, t = 0f;
        float reached = -1f;
        for (int i = 0; i < 100; i++) {
            c.update(0.05f, 100f, 0f);
            t += 0.05f;
            float g = c.gull(0);
            assertTrue("step " + (g - prev), g - prev <= 0.05f / 1.5f + 1e-5f);
            if (reached < 0f && g >= 1f) reached = t;
            prev = g;
        }
        assertEquals(1.5f, reached, 0.06f);
        assertEquals(1f, c.gull(0), 0f);
    }

    @Test
    public void visitedSpotShowsNothingAndNoRipples() {
        List<SpotPlanner.Spot> l = spots();
        ClueSystem c = settle(l, 30f);
        assertEquals(1f, c.label(0), 0f);
        l.get(0).visited = true;
        for (int i = 0; i < 40; i++) c.update(0.02f, 30f, 0f);   // 0.8 s
        assertEquals(0f, c.label(0), 0f);
        assertEquals(0f, c.gull(0), 0f);
        for (int i = 0; i < 1000; i++) {
            c.update(0.02f, 30f, 0f);
            assertFalse(c.takeRipple(0));
        }
    }

    @Test
    public void ripplesComeEveryOnePointTwoToTwoPointFiveSeconds() {
        List<SpotPlanner.Spot> l = spots();
        ClueSystem c = new ClueSystem(l, 7);
        float last = -1f, t = 0f, min = 99f, max = 0f;
        int n = 0;
        for (int i = 0; i < 6000; i++) {
            c.update(0.01f, 100f, 0f);
            t += 0.01f;
            if (c.takeRipple(0)) {
                if (last >= 0f) {
                    min = Math.min(min, t - last);
                    max = Math.max(max, t - last);
                }
                last = t;
                n++;
            }
        }
        System.out.println("[F-09] ripples in 60 s at 100 m: " + n + ", gap " + min + ".." + max + " s");
        assertTrue(min >= 1.19f && max <= 2.52f);
        assertTrue(n > 25);
        ClueSystem far = new ClueSystem(l, 7);
        for (int i = 0; i < 3000; i++) {
            far.update(0.01f, 300f, 0f);
            assertFalse(far.takeRipple(0));
        }
    }

    @Test
    public void swimmersStayInsideSixMetres() {
        SpotPlanner.Spot s = spots().get(0);
        float[] o = new float[3];
        for (int k = 0; k < 9; k++) {
            for (float t = 0; t < 120f; t += 0.5f) {
                ClueSystem.swimmer(s, k, t, o);
                assertTrue(Math.hypot(o[0] - s.x, o[1] - s.z) <= 6.01);
            }
        }
    }
}
