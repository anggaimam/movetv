package com.wiggleplay.app.games.fishing;

import java.util.List;
import java.util.Random;

/**
 * What a spot shows depending on the distance of the boat (plain Java). Gulls from 260 m, ripples from 130 m, school shadows from 70 m,
 * the spot label from 45 m. Each clue fades in and out over 1.5 s, so nothing pops. A visited spot shows nothing.
 */
public final class ClueSystem {
    public static final float GULL_R = 420f, RIPPLE_R = 240f, SHADOW_R = 110f, LABEL_R = 70f;
    public static final float FADE_S = 1.5f, VISITED_FADE_S = 0.5f;
    public static final float RIPPLE_MIN_S = 1.2f, RIPPLE_MAX_S = 2.5f;

    private final List<SpotPlanner.Spot> spots;
    private final float[] gull, ripple, shadow, label, nextRipple;
    private final boolean[] ripplePending;
    private final Random rnd;
    private float clock;

    /**
     * @param spots the planned spots (their {@code visited} flag is read every update)
     * @param seed any number; makes the ripple timing repeatable
     */
    public ClueSystem(List<SpotPlanner.Spot> spots, long seed) {
        this.spots = spots;
        int n = spots.size();
        gull = new float[n];
        ripple = new float[n];
        shadow = new float[n];
        label = new float[n];
        nextRipple = new float[n];
        ripplePending = new boolean[n];
        rnd = new Random(seed ^ 0x5DEECE66DL);
        for (int i = 0; i < n; i++) nextRipple[i] = RIPPLE_MIN_S + rnd.nextFloat() * (RIPPLE_MAX_S - RIPPLE_MIN_S);
    }

    private static float approach(float v, float target, float dt, float seconds) {
        float step = dt / seconds;
        return v < target ? Math.min(target, v + step) : Math.max(target, v - step);
    }

    /**
     * Moves the fades.
     * @param dt seconds
     * @param boatX boat east
     * @param boatZ boat south
     */
    public void update(float dt, float boatX, float boatZ) {
        clock += dt;
        for (int i = 0; i < spots.size(); i++) {
            SpotPlanner.Spot s = spots.get(i);
            float dx = s.x - boatX, dz = s.z - boatZ, d = (float) Math.sqrt(dx * dx + dz * dz);
            boolean v = s.visited;
            if (v) ripplePending[i] = false;
            float secs = v ? VISITED_FADE_S : FADE_S;
            gull[i] = approach(gull[i], !v && d < GULL_R ? 1f : 0f, dt, secs);
            ripple[i] = approach(ripple[i], !v && d < RIPPLE_R ? 1f : 0f, dt, secs);
            shadow[i] = approach(shadow[i], !v && d < SHADOW_R ? 1f : 0f, dt, secs);
            label[i] = approach(label[i], !v && d < LABEL_R ? 1f : 0f, dt, secs);
            if (!v && ripple[i] > 0.05f) {
                nextRipple[i] -= dt;
                if (nextRipple[i] <= 0f) {
                    ripplePending[i] = true;
                    nextRipple[i] = RIPPLE_MIN_S + rnd.nextFloat() * (RIPPLE_MAX_S - RIPPLE_MIN_S);
                }
            }
        }
    }

    public int count() {
        return spots.size();
    }

    /** @return 0..1 how much of the gull flock shows */
    public float gull(int i) {
        return gull[i];
    }

    public float ripple(int i) {
        return ripple[i];
    }

    public float shadow(int i) {
        return shadow[i];
    }

    public float label(int i) {
        return label[i];
    }

    /** @return true once each time a fish ring is due at this spot */
    public boolean takeRipple(int i) {
        boolean r = ripplePending[i];
        ripplePending[i] = false;
        return r;
    }

    /**
     * Where swimmer k of the school of a spot is, circling slowly inside 6 m of the spot.
     * @param s the spot
     * @param k swimmer index
     * @param time seconds
     * @param out x, z, heading (radians, the direction of travel)
     */
    public static void swimmer(SpotPlanner.Spot s, int k, float time, float[] out) {
        float dir = (k % 2 == 0) ? 1f : -1f;
        float r = 2.5f + 3.5f * (((k * 37) % 11) / 10f);
        float w = dir * (0.32f + 0.06f * (k % 3));
        float a = k * 2.399963f + w * time;
        out[0] = s.x + (float) Math.cos(a) * r;
        out[1] = s.z + (float) Math.sin(a) * r;
        out[2] = (float) Math.atan2(-Math.sin(a) * w, Math.cos(a) * w);   // heading (sin, cos) = the direction of travel
    }
}
