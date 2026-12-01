package com.wiggleplay.app.games.fishing.world;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.util.Random;

public class WorldTest {

    @Test
    public void loadsAllFiveFormats() throws Exception {
        WorldData w = TestWorld.lake();
        assertEquals(0f, w.startX, 1e-4);
        assertEquals(-50f, w.startZ, 1e-4);
        assertEquals(90f, w.startYawDeg, 1e-4);
        assertTrue(w.hotelGroundY >= 30f - 1e-3f);
        assertEquals(TestWorld.height(10f, 10f), w.heightAt(10f, 10f), 0.15f);
        assertEquals(-50f, w.shoreDist(50f, 0f), 0.3f);
        assertEquals(15f, w.depthAt(50f, 0f), 0.6f);
        assertTrue((w.maskAt(0f, 0f) & WorldData.M_WATER) != 0);
        assertEquals(0, w.maskAt(0f, 200f) & WorldData.M_WATER);
    }

    @Test(expected = IOException.class)
    public void badMagicIsRejected() throws Exception {
        byte[] h = TestWorld.heightFile("FHM2", 128, 4f, -256f, TestWorld::height);
        TestWorld.build(h);
    }

    @Test
    public void bilinearIsExactOnAPlane() throws Exception {
        TestWorld.F plane = (x, z) -> 0.05f * x - 0.02f * z + 3f;
        WorldData w = TestWorld.build(TestWorld.heightFile("FHM1", 128, 4f, -256f, plane));
        Random r = new Random(1);
        for (int i = 0; i < 500; i++) {
            float x = -240f + r.nextFloat() * 480f, z = -240f + r.nextFloat() * 480f;
            if (Math.hypot(x - w.hotelX, z - w.hotelZ) < 80f) continue;   // the hotel height patch lives here
            assertEquals(plane.at(x, z), w.heightAt(x, z), 0.01f);
        }
        float[] n = new float[3];
        w.normalAt(0f, 0f, n);
        assertEquals(1f, n[0] * n[0] + n[1] * n[1] + n[2] * n[2], 1e-4);
        assertEquals(w.slopeAt(0f, 0f), (float) Math.sqrt(0.05 * 0.05 + 0.02 * 0.02), 1e-3);
    }

    @Test
    public void hotelPatchIsFlatInsideAndBlendsOut() throws Exception {
        TestWorld.F plane = (x, z) -> 0.05f * x - 0.02f * z + 3f;
        WorldData w = TestWorld.build(TestWorld.heightFile("FHM1", 128, 4f, -256f, plane));
        for (int i = 0; i < 36; i++) {
            double a = i * Math.PI / 18.0;
            if (Math.abs(w.hotelX + 75.5 * Math.cos(a)) > 250 || Math.abs(w.hotelZ + 75.5 * Math.sin(a)) > 250) continue;   // outside the test grid
            assertEquals(w.hotelPadY(), w.heightAt(w.hotelX + (float) (23.9 * Math.cos(a)), w.hotelZ + (float) (23.9 * Math.sin(a))), 1e-3f);
            assertEquals(plane.at(w.hotelX + (float) (75.5 * Math.cos(a)), w.hotelZ + (float) (75.5 * Math.sin(a))),
                    w.heightAt(w.hotelX + (float) (75.5 * Math.cos(a)), w.hotelZ + (float) (75.5 * Math.sin(a))), 0.01f);
        }
        float prev = w.heightAt(w.hotelX - 24f, w.hotelZ);
        for (float d = -24f; d >= -75f; d -= 0.5f) {                       // no step anywhere in the blend ring
            float h = w.heightAt(w.hotelX + d, w.hotelZ);
            assertTrue(Math.abs(h - prev) < 1.5f);
            prev = h;
        }
    }

    @Test
    public void farRingAndOutside() throws Exception {
        WorldData w = TestWorld.lake();
        // the test play grid is +/-256 m, the far grid +/-400 m
        assertTrue(Math.abs(w.heightAt(380f, 0f) - TestWorld.height(380f, 0f)) < 3f);
        assertTrue(Math.abs(w.heightAt(-200f, 0f) - TestWorld.height(-200f, 0f)) < 0.5f);
        assertEquals(0f, w.heightAt(5000f, 0f), 0f);
    }

    @Test
    public void shoreSignAgreesWithWater() {
        WorldData w = TestWorld.lake();
        Random r = new Random(2);
        int checked = 0;
        for (int i = 0; i < 10000; i++) {
            float x = -200f + r.nextFloat() * 400f, z = -200f + r.nextFloat() * 400f;
            float s = TestWorld.shore(x, z);
            if (Math.abs(s) < 4f) continue;                  // grid blur at the very edge
            checked++;
            assertEquals("at " + x + "," + z, s < 0f, w.isWater(x, z));
            assertEquals(s < 0f, w.shoreDist(x, z) < 0f);
            if (s > 0f) assertEquals(0f, w.depthAt(x, z), 1.5f);
        }
        assertTrue(checked > 8000);
    }

    @Test
    public void playCircle() {
        WorldData w = TestWorld.lake();
        assertTrue(w.isInsidePlay(1499f, 0f));
        assertFalse(w.isInsidePlay(1501f, 0f));
    }

    @Test
    public void lakeMap() {
        WorldData w = TestWorld.lake();
        LakeMap m = new LakeMap(w);
        float[] o = new float[2];
        assertTrue(m.nearestWaterCell(300f, 0f, o));
        assertTrue(Math.hypot(o[0], o[1]) < 100f);
        assertTrue(Math.abs(o[0] - 80f) < 40f);
        assertFalse(m.rayHitsLand(-50f, 0f, 50f, 0f));
        assertTrue(m.rayHitsLand(0f, 0f, 200f, 0f));
        assertTrue(m.openWaterAhead(0f, 0f, (float) Math.PI / 2f, 60f));
        assertFalse(m.openWaterAhead(0f, 0f, (float) Math.PI / 2f, 150f));
    }

    @Test
    public void spotCatalogFilters() {
        WorldData w = TestWorld.lake();
        SpotCatalog c = new SpotCatalog(TestWorld.SPOTS, w);
        // 0 water, 1 pier (kept though on land), 2 on land (dropped), 3 outside the play circle (dropped)
        assertEquals(2, c.spots().size());
        assertEquals(1, c.spots().get(0).id);               // best score first
        assertEquals(1, c.ofType("PIER").size());
        assertEquals(1, c.landmarks().size());
    }

    @Test
    public void waveMeanAndNormal() {
        WaveField f = new WaveField(40f, 1f);
        float[] n = new float[3];
        double sum = 0;
        int cnt = 0;
        for (float t = 0; t < 4000f; t += 0.37f) {
            sum += f.height(12f, -7f, t);
            cnt++;
            f.normal(12f, -7f, t, n);
            assertEquals(1f, n[0] * n[0] + n[1] * n[1] + n[2] * n[2], 1e-4);
        }
        assertEquals(0.0, sum / cnt, 0.02);
        assertTrue(WaveField.amplitudeAt(0.2f) < WaveField.amplitudeAt(1.5f));
        assertEquals(0.25f, WaveField.amplitudeAt(0f), 1e-6);
        assertEquals(1f, WaveField.amplitudeAt(1f), 1e-6);
        float max = 0f;
        for (float t = 0; t < 600f; t += 0.1f) max = Math.max(max, Math.abs(f.height(0f, 0f, t)));
        float maxShallow = 0f;
        for (float t = 0; t < 600f; t += 0.1f) maxShallow = Math.max(maxShallow, Math.abs(f.height(0f, 0f, t, 0.1f)));
        assertTrue(maxShallow < 0.5f * max);
        assertEquals(0.6f, new WaveField(0f, 0.1f).windScale(), 0f);
    }

    @Test
    public void boatNeverReachesLand() {
        WorldData w = TestWorld.lake();
        WaveField f = new WaveField(40f, 1f);
        BoatModel b = new BoatModel(w, f, 0f, -50f, 90f);
        Random r = new Random(5);
        float steer = 0f;
        float t = 0f;
        float minSpeed = 99f;
        for (int i = 0; i < 120 * 30; i++) {
            if (i % 40 == 0) steer = r.nextFloat() * 2f - 1f;
            t += 1f / 30f;
            b.update(1f / 30f, steer, t);
            assertTrue("land at " + b.x() + "," + b.z(), w.isWater(b.x(), b.z()) && w.depthAt(b.x(), b.z()) >= 0.8f);
            if (i > 60) minSpeed = Math.min(minSpeed, b.speed());
        }
        assertTrue("min speed " + minSpeed, minSpeed >= 2.5f);
    }

    @Test
    public void boatRunsParallelToTheShore() {
        WorldData w = TestWorld.lake();
        BoatModel b = new BoatModel(w, new WaveField(40f, 1f), 0f, 0f, 90f);   // straight at the east shore
        float t = 0f;
        for (int i = 0; i < 30 * 12; i++) {
            t += 1f / 30f;
            b.update(1f / 30f, 0f, t);
        }
        // after the approach, measure the change of shore distance over the next 5 s
        float s0 = w.shoreDist(b.x(), b.z());
        for (int i = 0; i < 30 * 5; i++) {
            t += 1f / 30f;
            b.update(1f / 30f, 0f, t);
        }
        float s1 = w.shoreDist(b.x(), b.z());
        assertTrue("moved " + s0 + " -> " + s1, Math.abs(s1 - s0) / 5f < 1f);
        assertTrue(b.speed() >= 2.5f);
    }

    @Test
    public void anchorStopsInOneAndAHalfSeconds() {
        WorldData w = TestWorld.lake();
        BoatModel b = new BoatModel(w, new WaveField(0f, 1f), 0f, -50f, 90f);
        float t = 0f;
        for (int i = 0; i < 30; i++) b.update(1f / 30f, 0f, t += 1f / 30f);
        b.anchor();
        for (int i = 0; i < 48; i++) b.update(1f / 30f, 1f, t += 1f / 30f);
        assertEquals(0f, b.speed(), 0.01f);
        float x = b.x();
        b.update(0.03f, 1f, t);
        assertEquals(x, b.x(), 1e-4);
    }

    @Test
    public void waterGridSnapsAndDoesNotAllocate() throws Exception {
        WorldData w = TestWorld.lake();
        WaterGrid g = new WaterGrid(w);
        g.update(10f, 20f);
        float[] v = g.vertices();
        for (int r = 0; r < WaterGrid.RINGS; r++) {
            for (int k = 0; k < g.vertexCount(r); k += 17) {
                int o = (g.vertexOffset(r) + k) * WaterGrid.STRIDE;
                double q = v[o] / WaterGrid.SPACING[r];
                assertEquals(Math.rint(q), q, 1e-3);
            }
            assertTrue(g.indexCount(r) > 0);
            for (int i = 0; i < g.indexCount(r); i++) {
                int ix = g.indices(r)[i] & 0xFFFF;
                assertTrue(ix < g.vertexCount(r));
            }
        }
        // a 0.3 m move: vertices are still on the lattice, and the centre stays put unless a spacing step is crossed
        float x0 = v[(g.vertexOffset(0) + g.vertexCount(0) / 2) * WaterGrid.STRIDE];
        g.update(10.3f, 20f);
        float x1 = v[(g.vertexOffset(0) + g.vertexCount(0) / 2) * WaterGrid.STRIDE];
        assertEquals(x0, x1, 1.5001f);
        assertEquals(0.0, ((double) x1 / 1.5) - Math.rint(x1 / 1.5), 1e-3);

        for (int i = 0; i < 50; i++) g.update(10f + i * 0.4f, 20f);     // warm up
        long before = com.wiggleplay.app.AllocProbe.bytes();
        for (int i = 0; i < 400; i++) g.update(30f + i * 0.4f, 20f + i * 0.1f);
        long used = com.wiggleplay.app.AllocProbe.bytes() - before;
        assertTrue("allocated " + used, used < 4096);  // -1 when the JVM cannot tell
    }

    @Test
    public void waterGridCachesDepth() {
        WorldData w = TestWorld.lake();
        WaterGrid g = new WaterGrid(w);
        g.update(0f, 0f);
        int first = g.depthSamples();
        g.update(0f, 0f);
        assertEquals(first, g.depthSamples());
        g.update(1.5f, 0f);                                  // one ring-0 step: only a new column in ring 0
        assertTrue(g.depthSamples() - first < 49 + 49 + 41);
    }
}
