package com.wiggleplay.app.games.fishing.logic;

import static org.junit.Assert.*;

import java.util.Random;
import org.junit.Test;

public class FightModelTest {

    private static final int SEEDS = 40;

    @Test
    public void perfectTrackingNeverSnapsAndLands() {
        for (FightTuning t : new FightTuning[] {FightTuning.TICKET, FightTuning.LAB}) {
            for (Difficulty d : new Difficulty[] {Difficulty.MEDIUM, Difficulty.HARD}) {
                for (Species sp : Species.values()) {
                    for (int s = 0; s < SEEDS; s++) {
                        FishingSim.Kid k = new FishingSim.Kid();
                        float r = FishingSim.fight(s, d, Rod.TRAIL, sp, Species.BIG_CYCLES, t, k, null);
                        assertTrue(d + " " + sp + " seed " + s + " gave " + r, r > 0f);
                    }
                }
            }
        }
    }

    @Test
    public void aimAlwaysOffSnapsInTime() {
        // ticket text: aim off by 0.5, snap within 2.5 s + 3 s (Medium) and 1.6 s + 2 s (Hard); Trail rod, no magnet
        float worstM = 0f, worstH = 0f;
        for (int s = 0; s < SEEDS; s++) {
            FishingSim.Kid k = new FishingSim.Kid();
            k.aim = FishingSim.Aim.OFF;
            k.offBy = 0.5f;
            float m = FishingSim.fight(s, Difficulty.MEDIUM, Rod.TRAIL, Species.WALLEYE, 10, FightTuning.TICKET, k, null);
            float h = FishingSim.fight(s, Difficulty.HARD, Rod.TRAIL, Species.WALLEYE, 10, FightTuning.TICKET, k, null);
            assertEquals(-1f, m, 0f);
            assertEquals(-1f, h, 0f);
            worstM = Math.max(worstM, snapTime(s, Difficulty.MEDIUM, FightTuning.TICKET, 0.5f));
            worstH = Math.max(worstH, snapTime(s, Difficulty.HARD, FightTuning.TICKET, 0.5f));
        }
        assertTrue("Medium snap at " + worstM, worstM <= 5.5f + FightModel.START_GRACE_S);
        assertTrue("Hard snap at " + worstH, worstH <= 3.6f + FightModel.START_GRACE_S);
        System.out.println("[F-10] off-target snap worst: Medium " + worstM + " s, Hard " + worstH + " s");
    }

    @Test
    public void aimWellOffSnapsWithLabMagnetToo() {
        // the lab magnet rescues an aim 0.5 away; a child 0.8 away is out of its reach and still snaps
        float worstM = 0f, worstH = 0f;
        for (int s = 0; s < SEEDS; s++) {
            worstM = Math.max(worstM, snapTime(s, Difficulty.MEDIUM, FightTuning.LAB, 0.8f));
            worstH = Math.max(worstH, snapTime(s, Difficulty.HARD, FightTuning.LAB, 0.8f));
        }
        assertTrue("Medium " + worstM, worstM <= 5.5f + FightModel.START_GRACE_S);
        assertTrue("Hard " + worstH, worstH <= 3.6f + FightModel.START_GRACE_S);
        System.out.println("[F-10] lab-tuning off-target (0.8) snap worst: Medium " + worstM + " s, Hard " + worstH + " s");
    }

    /** Seconds until the line snaps for a child whose aim stays {@code off} away from the fish; -1 if it never does. */
    private float snapTime(long seed, Difficulty d, FightTuning t, float off) {
        FightModel f = new FightModel(new Random(seed));
        f.start(d, Rod.TRAIL, Species.WALLEYE, 10, t);
        for (int i = 0; i < 60 * 30; i++) {
            float fp = f.fishPos();
            float aim = fp > 0f ? fp - off : fp + off;
            if (f.update(1f / 60f, aim) == FightModel.Result.SNAPPED) return f.time();
        }
        return -1f;
    }

    @Test
    public void seventyPercentOnTargetLandsOnMedium() {
        float sum = 0f, min = 99f, max = 0f;
        int landed = 0, n = 0;
        for (int s = 0; s < 200; s++) {
            FishingSim.Kid k = new FishingSim.Kid();
            k.aim = FishingSim.Aim.RANDOM70;
            k.reelRate = 0.8f;
            Species sp = Species.values()[s % 8];
            int need = sp.cyclesNeeded(((s * 37) % 80) / 100f);
            float r = FishingSim.fight(s, Difficulty.MEDIUM, Rod.TRAIL, sp, need, FightTuning.TICKET, k, null);
            n++;
            if (r > 0f) {
                landed++;
                sum += r;
                min = Math.min(min, r);
                max = Math.max(max, r);
            }
        }
        System.out.println("[F-10] 70% on-target, Medium, 0.8 cycles/s: landed " + landed + "/" + n + ", mean "
                + (sum / landed) + " s, min " + min + ", max " + max);
        assertTrue(landed > n * 0.9f);
        assertTrue("mean " + sum / landed, sum / landed >= 12f && sum / landed <= 30f);
    }

    @Test
    public void easyNeverSnapsAndIgnoresAim() {
        FightModel f = new FightModel(new Random(5));
        f.start(Difficulty.EASY, Rod.TWIG, Species.NORTHERN_PIKE, 12, FightTuning.LAB);
        Random junk = new Random(1);
        for (int i = 0; i < 60 * 40 && f.result() == FightModel.Result.RUNNING; i++) {
            if (i % 40 == 0) f.onCycle();
            f.update(1f / 60f, junk.nextFloat() * 2f - 1f);
            assertEquals(0f, f.fishPos(), 0f);
            assertTrue(f.tension() <= 0.31f);
        }
        assertEquals(FightModel.Result.LANDED, f.result());
        assertEquals(12, f.cycles());
    }

    @Test
    public void easyLetsGoAfterFifteenQuietSeconds() {
        FightModel f = new FightModel(new Random(5));
        f.start(Difficulty.EASY, Rod.TRAIL, Species.WALLEYE, 8, FightTuning.LAB);
        float t = 0f;
        while (f.result() == FightModel.Result.RUNNING && t < 30f) {
            f.update(0.1f, 0f);
            t += 0.1f;
        }
        assertEquals(FightModel.Result.ESCAPED, f.result());
        assertEquals(15f, t, 0.3f);
    }

    @Test
    public void cyclesOffTargetAddNothingOnMedium() {
        FightModel f = new FightModel(new Random(2));
        f.start(Difficulty.MEDIUM, Rod.TRAIL, Species.WALLEYE, 10, FightTuning.TICKET);
        f.update(0.016f, 0f);
        float fp = f.fishPos();
        float aim = fp > 0f ? fp - 0.6f : fp + 0.6f;
        f.update(0.016f, aim);
        f.onCycle();
        assertEquals(0, f.cycles());
        f.update(0.016f, f.fishPos());
        f.onCycle();
        assertEquals(1, f.cycles());
    }

    @Test
    public void stallRaisesTensionAndEventuallyEscapes() {
        FightModel f = new FightModel(new Random(2));
        f.start(Difficulty.MEDIUM, Rod.TRAIL, Species.WALLEYE, 10, FightTuning.TICKET);
        float t = 0f;
        float maxT = 0f;
        while (f.result() == FightModel.Result.RUNNING && t < 40f) {
            f.update(1f / 60f, f.fishPos());   // on target, never cranks
            maxT = Math.max(maxT, f.tension());
            t += 1f / 60f;
        }
        assertEquals(FightModel.Result.ESCAPED, f.result());
        assertEquals(10f, t, 0.3f);
        assertTrue(maxT <= 0.3f + 1e-4f);   // on target, tension never rises above the start
    }

    @Test
    public void rodChangesZoneAndSnapTime() {
        FightModel tw = new FightModel(new Random(1)), mi = new FightModel(new Random(1));
        tw.start(Difficulty.MEDIUM, Rod.TWIG, Species.WALLEYE, 10, FightTuning.TICKET);
        mi.start(Difficulty.MEDIUM, Rod.MIGHTY, Species.WALLEYE, 10, FightTuning.TICKET);
        assertEquals(0.22f * 1.1f, tw.zone(), 1e-5f);
        assertEquals(0.22f * 0.9f, mi.zone(), 1e-5f);
        float a = snapWithRod(Rod.TWIG), b = snapWithRod(Rod.MIGHTY);
        assertTrue("Twig " + a + " Mighty " + b, a < b);
    }

    private float snapWithRod(Rod rod) {
        FightModel f = new FightModel(new Random(7));
        f.start(Difficulty.MEDIUM, rod, Species.WALLEYE, 10, FightTuning.TICKET);
        for (int i = 0; i < 60 * 30; i++) {
            float fp = f.fishPos();
            if (f.update(1f / 60f, fp > 0f ? fp - 0.6f : fp + 0.6f) == FightModel.Result.SNAPPED) return f.time();
        }
        return -1f;
    }

    @Test
    public void fishStaysInsideTheBarAndIsDeterministic() {
        for (Species sp : Species.values()) {
            FightModel a = new FightModel(new Random(9)), b = new FightModel(new Random(9));
            a.start(Difficulty.HARD, Rod.TRAIL, sp, 10, FightTuning.TICKET);
            b.start(Difficulty.HARD, Rod.TRAIL, sp, 10, FightTuning.TICKET);
            for (int i = 0; i < 60 * 20; i++) {
                a.update(1f / 60f, 1f);
                b.update(1f / 60f, 1f);
                assertTrue(Math.abs(a.fishPos()) <= 0.9f + 1e-5f);
                assertEquals(a.fishPos(), b.fishPos(), 0f);
                if (a.result() != FightModel.Result.RUNNING) break;
            }
        }
    }

    @Test
    public void lineStaysCalmDuringTheStartGraceUntilTheAimMeetsTheFish() {
        FightModel f = new FightModel(new java.util.Random(3));
        f.start(Difficulty.HARD, Rod.TRAIL, Species.WALLEYE, 8, FightTuning.LAB);
        float far = f.fishPos() > 0f ? -1f : 1f;   // aim well away from the fish
        float t0 = f.tension();
        for (float t = 0f; t < FightModel.START_GRACE_S - 0.2f; t += 1f / 60f) f.update(1f / 60f, far);
        assertEquals(t0, f.tension(), 0.001f);
        for (int i = 0; i < 120; i++) f.update(1f / 60f, far);
        assertTrue(f.tension() > t0);
    }
}
