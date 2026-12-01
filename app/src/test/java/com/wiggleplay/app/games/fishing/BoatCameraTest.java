package com.wiggleplay.app.games.fishing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BoatCameraTest {
    private static final BoatCamera.Floor WATER = new BoatCamera.Floor() {
        @Override
        public float top(float x, float z) {
            return 0.2f * (float) Math.sin(x * 0.3f + z * 0.2f);
        }
    };
    /** A hill ring: ground rises 1.2 m per metre beyond a 60 m lake. */
    private static final BoatCamera.Floor SHORE = new BoatCamera.Floor() {
        @Override
        public float top(float x, float z) {
            float r = (float) Math.sqrt(x * x + z * z);
            return r < 60f ? 0f : (r - 60f) * 1.2f;
        }
    };

    @Test
    public void followsTheHeadingLikeAnExponential() {
        BoatCamera c = new BoatCamera();
        c.reset(0, 0, 0, 0f, WATER);
        float target = (float) Math.toRadians(30);
        float dt = 1f / 60f;
        for (int i = 1; i <= 90; i++) {
            c.update(dt, 0, 0, 0, target, 0f, WATER);
            float t = i * dt;
            float expect = target * (1f - (float) Math.exp(-t / BoatCamera.LAG_S));
            assertEquals(expect, c.yaw(), 0.05f * target);
        }
    }

    @Test
    public void followsTheShortWayRound() {
        BoatCamera c = new BoatCamera();
        c.reset(0, 0, 0, (float) Math.toRadians(170), WATER);
        for (int i = 0; i < 20; i++) c.update(0.05f, 0, 0, 0, (float) Math.toRadians(-170), 0f, WATER);
        float d = (float) Math.abs(Math.sin((c.yaw() - Math.toRadians(-170)) / 2));
        assertTrue("went the long way: " + c.yaw(), d < 0.5f);
    }

    @Test
    public void neverBelowTheWaterAndNeverInTheHills() {
        BoatCamera c = new BoatCamera();
        float x = 0, z = 0, yaw = 0;
        c.reset(x, 0, z, yaw, SHORE);
        float worst = 1e9f;
        // drive at the shore from many angles, boat held at the water edge
        for (int a = 0; a < 20; a++) {
            yaw = (float) Math.toRadians(a * 18);
            x = (float) Math.sin(yaw) * 58f;
            z = (float) Math.cos(yaw) * 58f;
            c.reset(x, 0, z, yaw + 3f, SHORE);
            for (int i = 0; i < 240; i++) {
                c.update(1f / 60f, x, 0.1f * (float) Math.sin(i * 0.1f), z, yaw, 0.2f, SHORE);
                worst = Math.min(worst, c.eyeY - SHORE.top(c.eyeX, c.eyeZ));
            }
        }
        assertTrue("eye clearance " + worst, worst >= BoatCamera.CLEARANCE - 1e-3f);
    }

    @Test
    public void takesAThirdOfTheRollAndSwingsInOneSecond() {
        BoatCamera c = new BoatCamera();
        c.reset(0, 0, 0, 0f, WATER);
        c.setSideView(true, 1f);
        for (int i = 0; i < 61; i++) c.update(1f / 60f, 0, 0, 0, 0f, 0.1f, WATER);
        assertEquals(1f, c.swing(), 1e-3f);
        assertEquals(0.03f, c.roll, 1e-4f);
        assertTrue("side view puts the eye beside the boat", Math.abs(c.eyeX) > 5f && Math.abs(c.eyeZ) < 1f);
    }

    @Test
    public void staysBehindTheBoatWhenCruising() {
        BoatCamera c = new BoatCamera();
        c.reset(0, 0, 0, 0f, WATER);
        for (int i = 0; i < 60; i++) c.update(1f / 60f, 0, 0, 0, 0f, 0f, WATER);
        assertEquals(-BoatCamera.DIST, c.eyeZ, 1e-3f);
        assertEquals(BoatCamera.AHEAD, c.targetZ, 1e-3f);
        assertTrue(c.eyeY >= BoatCamera.HEIGHT - 1e-3f);
    }
}
