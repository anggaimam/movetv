package com.wiggleplay.app.games.fishing.dress;

import static org.junit.Assert.*;

import com.wiggleplay.app.games.fishing.world.WorldData;
import java.io.IOException;
import java.util.Random;
import org.junit.BeforeClass;
import org.junit.Test;

public class TreeRulesTest {
    @BeforeClass
    public static void load() throws IOException {
        RealWorld.load();
    }

    /** A made-up hillside: water for x < 0, a beach strip, a steep cliff band, meadow noise ignored by a flat density. */
    private static final Ground FAKE = new Ground() {
        @Override public float height(float x, float z) { return Math.max(-3f, x * 0.1f); }
        @Override public float slope(float x, float z) { return x > 200f && x < 220f ? 1.2f : 0.1f; }
        @Override public int mask(float x, float z) { return x < 0f ? WATER : (z > 500f ? ROAD : 0); }
        @Override public float shore(float x, float z) { return x; }
        @Override public float depth(float x, float z) { return x < 0f ? 2f : 0f; }
        @Override public float pierDist(float x, float z) { return Math.abs(z - 100f) < 0.01f ? 0f : 99f; }
    };

    @Test
    public void sameOutputOnRepeat() {
        TreeRules r = new TreeRules(RealWorld.ground);
        float[] a = new float[64 * TreeRules.F], b = new float[64 * TreeRules.F];
        int na = r.cell(-448f, -960f, 64f, a), nb = new TreeRules(RealWorld.ground).cell(-448f, -960f, 64f, b);
        assertEquals(na, nb);
        for (int i = 0; i < na * TreeRules.F; i++) assertEquals(a[i], b[i], 0f);
    }

    @Test
    public void noTreesOnWaterBeachSlopesOrBuildingsInTheRealData() {
        TreeRules r = new TreeRules(RealWorld.ground);
        WorldData wd = RealWorld.wd;
        float[] out = new float[64 * TreeRules.F];
        int trees = 0, bad = 0;
        for (int ti = -24; ti < 24; ti++) {
            for (int tj = -24; tj < 24; tj++) {
                int n = r.cell(ti * 64f, tj * 64f, 64f, out);
                for (int i = 0; i < n; i++) {
                    float x = out[i * TreeRules.F], y = out[i * TreeRules.F + 1], z = out[i * TreeRules.F + 2];
                    trees++;
                    if (!wd.isInsidePlay(x, z)) continue;
                    if (wd.shoreDist(x, z) < 6f || wd.slopeAt(x, z) > TreeRules.MAX_SLOPE || (wd.maskAt(x, z) & (WorldData.M_BUILDING | WorldData.M_WATER | WorldData.M_ROAD | WorldData.M_SAND | WorldData.M_PIER)) != 0 || y < 0.3f) bad++;
                }
            }
        }
        System.out.println("[F-08] trees in the whole 3 km square: " + trees + ", violations: " + bad);
        assertEquals(0, bad);
        assertTrue(trees > 1000);
    }

    @Test
    public void rulesOnTheFakeHill() {
        TreeRules r = new TreeRules(FAKE);
        assertEquals(0f, r.density(-10f, 0f), 0f);       // water
        assertEquals(0f, r.density(3f, 0f), 0f);         // beach strip within 6 m of the shore
        assertEquals(0f, r.density(210f, 0f), 0f);       // steeper than 38 degrees
        assertEquals(0f, r.density(100f, 600f), 0f);     // road
        assertEquals(0f, r.density(100f, 100f), 0f);     // on a pier
        assertEquals(0f, r.density(7000f, 0f), 0f);      // far above the treeline: height 700
    }

    @Test
    public void densityAtSevenHundredMetresIsZero() {
        Ground high = new Ground() {
            @Override public float height(float x, float z) { return 700f; }
            @Override public float slope(float x, float z) { return 0.1f; }
            @Override public int mask(float x, float z) { return 0; }
            @Override public float shore(float x, float z) { return 300f; }
            @Override public float depth(float x, float z) { return 0f; }
            @Override public float pierDist(float x, float z) { return 99f; }
        };
        TreeRules r = new TreeRules(high);
        for (int i = 0; i < 200; i++) assertEquals(0f, r.density(i * 13f, i * 7f), 0f);
    }

    @Test
    public void countInA200mWindowIsInRange() {
        TreeRules r = new TreeRules(RealWorld.ground);
        float[] out = new float[64 * TreeRules.F];
        int min = Integer.MAX_VALUE, max = 0;
        long sum = 0;
        int windows = 0;
        Random rnd = new Random(2);
        for (int k = 0; k < 400; k++) {
            float cx = (rnd.nextFloat() * 2f - 1f) * 1100f, cz = (rnd.nextFloat() * 2f - 1f) * 1100f;
            if (cx * cx + cz * cz > 1100f * 1100f) continue;
            int n = 0;
            for (int ti = (int) Math.floor((cx - 100f) / 64f); ti <= (int) Math.floor((cx + 100f) / 64f); ti++) {
                for (int tj = (int) Math.floor((cz - 100f) / 64f); tj <= (int) Math.floor((cz + 100f) / 64f); tj++) {
                    int c = r.cell(ti * 64f, tj * 64f, 64f, out);
                    for (int i = 0; i < c; i++) {
                        float dx = out[i * TreeRules.F] - cx, dz = out[i * TreeRules.F + 2] - cz;
                        if (Math.abs(dx) <= 100f && Math.abs(dz) <= 100f) n++;
                    }
                }
            }
            windows++;
            sum += n;
            min = Math.min(min, n);
            max = Math.max(max, n);
        }
        System.out.println("[F-08] trees in a 200 m window over " + windows + " random windows: min " + min + ", mean " + sum / windows + ", max " + max
                + " (the grid holds at most " + (int) (200 / TreeRules.GRID) * (int) (200 / TreeRules.GRID) + ")");
        assertTrue(max <= 26 * 26);   // a closed 200 m window touches 26 grid lines per axis
        assertTrue(sum / windows > 20);
    }

    @Test
    public void noTreeFloatsOrSinksOver200RandomInstances() {
        TreeRules r = new TreeRules(RealWorld.ground);
        float[] out = new float[64 * TreeRules.F];
        Random rnd = new Random(5);
        int checked = 0;
        float worst = 0f;
        while (checked < 200) {
            int ti = rnd.nextInt(40) - 20, tj = rnd.nextInt(40) - 20;
            int n = r.cell(ti * 64f, tj * 64f, 64f, out);
            if (n == 0) continue;
            int i = rnd.nextInt(n);
            float x = out[i * TreeRules.F], y = out[i * TreeRules.F + 1], z = out[i * TreeRules.F + 2];
            float d = Math.abs(y - RealWorld.wd.heightAt(x, z));
            worst = Math.max(worst, d);
            assertTrue("tree at " + x + "," + z + " off by " + d, d <= 0.3f);
            checked++;
        }
        System.out.println("[F-08] 200 random trees: worst offset from the terrain " + worst + " m");
    }
}
