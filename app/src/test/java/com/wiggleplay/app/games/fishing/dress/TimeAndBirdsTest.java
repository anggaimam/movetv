package com.wiggleplay.app.games.fishing.dress;

import static org.junit.Assert.*;

import org.junit.Test;

public class TimeAndBirdsTest {
    @Test
    public void skyChangesVisiblyAcrossTheRound() {
        TimeOfDay a = new TimeOfDay(), b = new TimeOfDay(), c = new TimeOfDay();
        a.set(0f);
        b.set(0.5f);
        c.set(1f);
        assertTrue(a.toSun[0] > 0.8f);                 // morning: sun in the east (+x)
        assertTrue(c.toSun[0] < -0.8f);                // late afternoon: in the west
        assertTrue(b.sunElevation > a.sunElevation + 30f && b.sunElevation > c.sunElevation + 30f);
        assertTrue(c.horizon[0] > a.horizon[0] + 0.1f && c.horizon[2] < a.horizon[2] - 0.2f);   // warm horizon at the end
        assertTrue(c.tint[0] > a.tint[0] && c.tint[2] < a.tint[2]);
        for (TimeOfDay t : new TimeOfDay[] {a, b, c}) {
            float l = (float) Math.sqrt(t.toSun[0] * t.toSun[0] + t.toSun[1] * t.toSun[1] + t.toSun[2] * t.toSun[2]);
            assertEquals(1f, l, 1e-4f);
            assertTrue(t.toSun[1] > 0.2f);
        }
    }

    @Test
    public void lampComesOnAfterEightyFivePercent() {
        TimeOfDay t = new TimeOfDay();
        t.set(0.85f);
        assertEquals(0f, t.lamp, 1e-6f);
        t.set(0.9f);
        assertTrue(t.lamp > 0f && t.lamp < 1f);
        t.set(1f);
        assertEquals(1f, t.lamp, 0f);
        t.set(0.3f);
        assertEquals(0f, t.lamp, 0f);
    }

    @Test
    public void skyIsSmoothFrameToFrame() {
        TimeOfDay t = new TimeOfDay();
        float[] prev = null;
        for (int i = 0; i <= 1800; i++) {
            t.set(i / 1800f);
            float[] now = {t.top[0], t.top[1], t.top[2], t.horizon[0], t.horizon[1], t.horizon[2], t.toSun[0], t.toSun[1], t.toSun[2]};
            if (prev != null) for (int k = 0; k < now.length; k++) assertTrue(Math.abs(now[k] - prev[k]) < 0.01f);
            prev = now;
        }
    }

    @Test
    public void flocksCircleAndStayWithinTwelveGulls() {
        Birds b = new Birds();
        int id = b.spawnFlock(100f, -200f, 30f, 8);
        assertEquals(0, id);
        assertEquals(8, b.gulls());
        b.spawnFlock(0f, 0f, 20f, 8);
        assertEquals(12, b.gulls());
        assertEquals(-1, b.spawnFlock(5f, 5f, 10f, 3) < 0 ? -1 : 0);
        b.placeLoons(10f, 10f, -20f, 30f);
        for (int i = 0; i < 600; i++) {
            b.update(1f / 60f, 0f);
            assertEquals(14, b.count());
            for (int k = 0; k < 8; k++) {
                float dx = b.data[k * Birds.F] - 100f, dz = b.data[k * Birds.F + 2] + 200f;
                assertTrue(Math.sqrt(dx * dx + dz * dz) <= 30.01f);
                assertTrue(b.data[k * Birds.F + 1] > 8f);
            }
        }
    }

    @Test
    public void birdMeshesAreSmall() {
        MeshBuilder m = new MeshBuilder();
        BirdMesh.gull(0f, 10f, 0f, 0.5f, 0.3f, m);
        assertTrue("gull " + m.triangles(), m.triangles() <= 40);
        MeshBuilder l = new MeshBuilder();
        BirdMesh.loon(0f, 0f, 0f, 1f, l);
        assertTrue("loon " + l.triangles(), l.triangles() <= 40 && l.triangles() > 10);
    }
}
