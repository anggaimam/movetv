package com.wiggleplay.app.games.fishing.logic;

import static org.junit.Assert.*;

import org.junit.Test;

/** Whole visits with scripted children (the acceptance numbers of F-10). */
public class FishingSimTest {

    private static final int N = 60;

    private static void report(String label, float[] t) {
        float lo = 999f, hi = 0f, sum = 0f;
        int n = 0;
        for (float v : t) {
            if (v <= 0f) continue;
            lo = Math.min(lo, v);
            hi = Math.max(hi, v);
            sum += v;
            n++;
        }
        System.out.println("[F-10] " + label + ": " + n + "/" + t.length + " landed, " + (n == 0 ? "-" : String.format("mean %.1f s, min %.1f, max %.1f", sum / n, lo, hi)));
    }

    private float[] perfect(Difficulty d, FightTuning tune, Lure lure, Species a, Species b, float reel) {
        float[] out = new float[N];
        for (int s = 0; s < N; s++) {
            FishingSim.Kid k = new FishingSim.Kid();
            k.reelRate = reel;
            FishingSim.Outcome o = FishingSim.visit(s, d, Rod.TRAIL, lure, a, b, tune, k);
            out[s] = o.landed ? o.seconds : -1f;
        }
        return out;
    }

    @Test
    public void perfectPlayerMedium_matchingLure_landsInEighteenToThirtyFiveSeconds() {
        float[] fast = perfect(Difficulty.MEDIUM, FightTuning.TICKET, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, 1.2f);
        report("perfect, Medium, ticket tuning, worm on perch/brook, 1.2 cycles/s (fast cranker)", fast);
        float[] t = perfect(Difficulty.MEDIUM, FightTuning.TICKET, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, 0.8f);
        report("perfect, Medium, ticket tuning, worm on perch/brook, 0.8 cycles/s", t);
        float[] t2 = perfect(Difficulty.MEDIUM, FightTuning.LAB, Lure.SPOON, Species.RAINBOW_TROUT, Species.NORTHERN_PIKE, 0.8f);
        report("perfect, Medium, lab tuning, spoon on rainbow/pike, 0.8 cycles/s", t2);
        float[] t3 = perfect(Difficulty.MEDIUM, FightTuning.TICKET, Lure.PLUG, Species.LAKE_TROUT, Species.WALLEYE, 0.8f);
        report("perfect, Medium, ticket tuning, plug on lake trout/walleye (crank lure, big fish), 0.8 cycles/s", t3);
        for (float[] a : new float[][] {t, t2, t3}) {
            float sum = 0f, hi = 0f;
            for (float v : a) {
                assertTrue("every visit lands", v > 0f);
                sum += v;
                hi = Math.max(hi, v);
            }
            assertTrue("mean " + sum / a.length, sum / a.length >= 18f && sum / a.length <= 35f);
            assertTrue("max " + hi, hi <= 35f);
        }
    }

    @Test
    public void perfectPlayerHard_landsUnderForty() {
        for (FightTuning tune : new FightTuning[] {FightTuning.TICKET, FightTuning.LAB}) {
            float worstFight = 0f;
            for (Species sp : Species.values()) {
                for (int s = 0; s < 20; s++) {
                    FishingSim.Kid k = new FishingSim.Kid();
                    float r = FishingSim.fight(s, Difficulty.HARD, Rod.TRAIL, sp, Species.BIG_CYCLES, tune, k, null);
                    assertTrue(sp + " seed " + s, r > 0f);
                    worstFight = Math.max(worstFight, r);
                }
            }
            assertTrue("worst Hard fight (16 cycles) " + worstFight, worstFight < 40f);
            System.out.println("[F-10] perfect Hard, biggest fish (16 cycles, 1.2/s), " + (tune == FightTuning.LAB ? "lab" : "ticket")
                    + " tuning: worst fight " + String.format("%.1f", worstFight) + " s");
            float[] whole = perfect(Difficulty.HARD, tune, Lure.PLUG, Species.LAKE_TROUT, Species.NORTHERN_PIKE, 1.2f);
            report("perfect, Hard, whole visit, " + (tune == FightTuning.LAB ? "lab" : "ticket") + " tuning, plug on lake trout/pike", whole);
            for (float v : whole) assertTrue(v > 0f && v < 40f + 20f);
        }
    }

    @Test
    public void nonMatchingLureNeverHooks() {
        for (int s = 0; s < 20; s++) {
            FishingSim.Kid k = new FishingSim.Kid();
            // Pike and Lake Trout ignore the Worm; the child keeps luring for the whole visit
            FishingSim.Outcome o = FishingSim.visit(s, Difficulty.MEDIUM, Rod.TRAIL, Lure.WORM, Species.NORTHERN_PIKE, Species.LAKE_TROUT,
                    FightTuning.LAB, k);
            assertFalse(o.hooked);
            assertFalse(o.landed);
        }
    }

    @Test
    public void misplacedCastIsSlowerButStillBites() {
        float near = 0f, far = 0f;
        int n = 0;
        for (int s = 0; s < 40; s++) {
            FishingSim.Kid k = new FishingSim.Kid();
            FishingSim.Outcome a = FishingSim.visit(s, Difficulty.MEDIUM, Rod.TRAIL, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, FightTuning.LAB, k);
            FishingSim.Kid k2 = new FishingSim.Kid();
            k2.power = 0.05f;  // lands 7.9 m short of the school: bite factor 0.6
            FishingSim.Outcome b = FishingSim.visit(s, Difficulty.MEDIUM, Rod.TRAIL, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, FightTuning.LAB, k2);
            if (a.hooked && b.hooked) {
                near += a.seconds - 0f;
                far += b.seconds;
                n++;
            }
        }
        System.out.println("[F-10] cast on the school vs 7.9 m short: mean visit " + near / n + " s vs " + far / n + " s (hooked both: " + n + "/40)");
        assertTrue(n > 20);
        assertTrue(far > near);
    }
}
