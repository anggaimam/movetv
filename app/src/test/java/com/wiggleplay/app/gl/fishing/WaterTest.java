package com.wiggleplay.app.gl.fishing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.wiggleplay.app.games.fishing.world.WaterGrid;

import org.junit.Test;

import java.lang.management.ManagementFactory;

public class WaterTest {

    @Test
    public void ladderStepsDownAndNeverUp() {
        WaterQuality q = new WaterQuality();
        q.reset(false);
        assertEquals(0, q.step());
        assertEquals(4, q.sines());
        // fast frames: no change
        for (int i = 0; i < 400; i++) assertTrue(!q.onFrame(8f));
        assertEquals(0, q.step());
        // a 25 ms frame time is injected
        int changes = 0;
        for (int i = 0; i < WaterQuality.WINDOW * 5; i++) if (q.onFrame(25f)) changes++;
        assertEquals(3, changes);
        assertEquals(3, q.step());
        assertEquals(0, q.sines());
        assertEquals(2, q.wobble());
        // and fast frames again do not bring it back
        for (int i = 0; i < 1000; i++) q.onFrame(5f);
        assertEquals(3, q.step());
        q.reset(true);
        assertEquals(1, q.step());
        assertTrue(!q.glint());
    }

    @Test
    public void ladderStepTwoIsCoarseAndTwoSines() {
        WaterQuality q = new WaterQuality();
        q.reset(false);
        for (int i = 0; i < WaterQuality.WINDOW * 2; i++) q.onFrame(25f);
        assertEquals(2, q.step());
        assertEquals(2, q.sines());
        assertTrue(q.coarseInnerRing());
        assertTrue(!q.glint());
    }

    @Test
    public void effectsPlayWithoutAllocation() {
        WaterEffects fx = new WaterEffects();
        fx.splash(10f, 10f, 1f);
        fx.ripple(20f, 5f);
        assertEquals(2, fx.ringCount());
        assertTrue(fx.dropCount() == 0);
        fx.update(0.1f);
        assertTrue(fx.dropCount() > 0 && fx.dropCount() <= WaterEffects.DROPS);
        float r1 = fx.ringUniform[2];
        fx.update(0.3f);
        assertTrue(fx.ringUniform[2] > r1);
        for (int i = 0; i < 40; i++) fx.update(0.1f);               // all done after 4 s
        assertEquals(0, fx.ringCount());
        assertEquals(0, fx.dropCount());
        // ring buffer of 8 overwrites the oldest
        for (int i = 0; i < 20; i++) fx.splash(i, 0f, 0.5f);
        assertTrue(fx.ringCount() <= WaterEffects.RINGS);

        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long id = Thread.currentThread().getId();
        for (int i = 0; i < 200; i++) {
            fx.splash(i, i, 0.8f);
            fx.ripple(i, 0f);
            fx.setBoat(i, 0f, 8f, 0.05f);
            fx.update(0.05f);
        }
        long before = mx.getThreadAllocatedBytes(id);
        for (int i = 0; i < 2000; i++) {
            if (i % 10 == 0) fx.splash(i, i, 0.8f);
            if (i % 25 == 0) fx.ripple(i, 0f);
            fx.setBoat(i, 0f, 8f, 0.05f);
            fx.update(0.05f);
        }
        long used = mx.getThreadAllocatedBytes(id) - before;
        assertTrue("allocated " + used, used < 4096);
    }

    @Test
    public void wakeTrailsTheBoat() {
        WaterEffects fx = new WaterEffects();
        for (int i = 0; i < 40; i++) {
            fx.setBoat(i * 0.5f, 0f, 10f, 0.05f);
            fx.update(0.05f);
        }
        assertTrue(fx.wakeUniform[2] > 0f);
        assertTrue(fx.wakeUniform[3 + 4] > fx.wakeUniform[3]);       // older points are wider
    }

    @Test
    public void coarseInnerRingKeepsLayout() {
        WaterGrid g = new WaterGrid(com.wiggleplay.app.gl.fishing.RealWorld.get());
        int fine = g.vertexCount(0);
        g.update(100f, 100f);
        g.setCoarseInner(true);
        g.update(100f, 100f);
        assertEquals(3f, g.spacing(0), 0f);
        assertTrue(g.vertexCount(0) < fine / 3);
        assertEquals(WaterGrid.COARSE_SPACING, g.spacing(0), 0f);
        float[] v = g.vertices();
        int o = g.vertexOffset(0) * WaterGrid.STRIDE;
        assertEquals(Math.rint(v[o] / 3f), v[o] / 3f, 1e-3);
        for (int i = 0; i < g.indexCount(0); i++) assertTrue((g.indices(0)[i] & 0xFFFF) < g.vertexCount(0));
        assertTrue(g.vertexOffset(1) == g.vertexOffset(0) + fine);
    }
}
