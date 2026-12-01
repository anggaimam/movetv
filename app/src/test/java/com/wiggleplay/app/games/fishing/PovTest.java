package com.wiggleplay.app.games.fishing;

import static org.junit.Assert.*;

import com.wiggleplay.app.games.fishing.dress.Pier;
import java.util.List;
import org.junit.Test;

public class PovTest {
    @Test
    public void pierPovStandsAtTheWaterEndAndLooksOut() {
        List<Pier> ps = Pier.parse("[{\"polyline\":[[0,0],[0,10],[0,20]],\"deckY\":0.9,\"width\":2.5}]");
        Pov p = new Pov();
        p.forPier(ps.get(0), 0f, 30f);
        assertEquals(0f, p.eyeX, 1e-4f);
        assertEquals(19.2f, p.eyeZ, 1e-3f);
        assertEquals(2.4f, p.eyeY, 1e-4f);
        assertEquals(0f, p.yaw, 1e-4f);
        Pov q = new Pov();
        q.forPier(ps.get(0), 0f, -30f);   // the spot is at the other end: that end is the water end
        assertEquals(0.8f, q.eyeZ, 1e-3f);
        assertEquals((float) Math.PI, Math.abs(q.yaw), 1e-3f);
    }

    @Test
    public void castClampKeepsToTheWaterSide() {
        assertEquals(0f, Pov.clampCast(0f, 0f), 1e-6f);
        assertEquals(Pov.PIER_CAST_HALF, Pov.clampCast((float) Math.toRadians(120), 0f), 1e-5f);
        assertEquals(-Pov.PIER_CAST_HALF, Pov.clampCast((float) Math.toRadians(-179), 0f), 1e-5f);
        for (float a = -7f; a < 7f; a += 0.1f) {
            float c = Pov.clampCast(a, 1f);
            assertTrue(Math.abs(Math.atan2(Math.sin(c - 1f), Math.cos(c - 1f))) <= Pov.PIER_CAST_HALF + 1e-5);
        }
    }

    @Test
    public void boatPovLooksAtTheSchool() {
        Pov p = new Pov();
        p.forBoat(0f, 0f, 0f, 0f, 0f, 30f);
        assertEquals(2.8f, p.eyeZ, 1e-4f);
        assertEquals(0f, p.yaw, 1e-4f);
        assertEquals(30f, p.targetZ, 0f);
    }
}
