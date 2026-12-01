package com.wiggleplay.app.gl.fishing;

/**
 * Splashes, ripples, droplets and the boat wake of the water (F-05), as plain arrays the renderer copies into uniforms. Rings: a ring
 * buffer of 8; droplets: up to 12. Deterministic, no allocation. Not thread safe: callers synchronise.
 */
public final class WaterEffects {
    /** Ring buffer sizes. */
    public static final int RINGS = 8, DROPS = 12, WAKE = 6;
    private static final float SPLASH_S = 0.9f, SPLASH_R = 1.2f, RIPPLE_S = 2.5f, RIPPLE_R = 1.2f, WAKE_STEP = 0.25f;

    private final float[] rx = new float[RINGS], rz = new float[RINGS], rage = new float[RINGS], rdur = new float[RINGS],
            rmax = new float[RINGS], rstr = new float[RINGS];
    private final boolean[] ractive = new boolean[RINGS];
    private int rnext;

    private final float[] dx = new float[DROPS], dy = new float[DROPS], dz = new float[DROPS], vx = new float[DROPS],
            vy = new float[DROPS], vz = new float[DROPS], dlife = new float[DROPS];
    private int dnext;

    private final float[] wx = new float[WAKE], wz = new float[WAKE], wage = new float[WAKE], wstr = new float[WAKE];
    private float wakeClock;
    /** Two bold side wake lines (F-07): points per side, (x, z, strength, half size) per point, left side first. */
    public static final int SIDE = 12;
    private static final float SIDE_STEP = 0.14f;
    private final float[] sx = new float[2 * SIDE], sz = new float[2 * SIDE], sage = new float[2 * SIDE], sstr = new float[2 * SIDE];
    public final float[] sideUniform = new float[2 * SIDE * 4];
    private float sideClock;
    private int seed = 12345;

    /** Uniform data for the shader: vec4 (x, z, radius, alpha) per ring; (x, z, strength, radius) per wake point. */
    public final float[] ringUniform = new float[RINGS * 4], wakeUniform = new float[WAKE * 4];
    /** Droplet positions (x, y, z) and alpha for the billboard pass; {@link #dropCount()} are alive. */
    public final float[] dropData = new float[DROPS * 4];
    private int dropAlive;

    private float rand() {
        seed = seed * 1103515245 + 12345;
        return ((seed >>> 8) & 0xFFFF) / 65535f;
    }

    /**
     * A splash: an expanding ring (0.9 s) and droplets.
     * @param x east
     * @param z south
     * @param strength 0..1
     */
    public void splash(float x, float z, float strength) {
        addRing(x, z, SPLASH_S, SPLASH_R * (0.6f + 0.4f * strength), 1f);
        int n = Math.min(DROPS, 4 + Math.round(strength * 8f));
        for (int i = 0; i < n; i++) {
            int k = dnext;
            dnext = (dnext + 1) % DROPS;
            float a = rand() * 6.2831855f, sp = 0.4f + 0.8f * rand();
            dx[k] = x;
            dy[k] = 0.05f;
            dz[k] = z;
            vx[k] = (float) Math.cos(a) * sp;
            vz[k] = (float) Math.sin(a) * sp;
            vy[k] = 2.2f + 1.8f * strength * rand();
            dlife[k] = 0.9f;
        }
    }

    /**
     * A slow ripple (the clue of a fish): a ring over 2.5 s.
     * @param x east
     * @param z south
     */
    public void ripple(float x, float z) {
        addRing(x, z, RIPPLE_S, RIPPLE_R, 0.7f);
    }

    private void addRing(float x, float z, float dur, float maxR, float strength) {
        int k = rnext;
        rnext = (rnext + 1) % RINGS;
        rx[k] = x;
        rz[k] = z;
        rage[k] = 0f;
        rdur[k] = dur;
        rmax[k] = maxR;
        rstr[k] = strength;
        ractive[k] = true;
    }

    /**
     * Tells the wake where the boat is; call every frame.
     * @param x east
     * @param z south
     * @param speed m/s
     * @param dt seconds since the last call
     */
    public void setBoat(float x, float z, float speed, float dt) {
        wakeClock += dt;
        if (wakeClock >= WAKE_STEP) {
            wakeClock -= WAKE_STEP;
            for (int i = WAKE - 1; i > 0; i--) {
                wx[i] = wx[i - 1];
                wz[i] = wz[i - 1];
                wage[i] = wage[i - 1] + WAKE_STEP;
                wstr[i] = wstr[i - 1];
            }
            wx[0] = x;
            wz[0] = z;
            wage[0] = 0f;
            wstr[0] = Math.max(0f, Math.min(1f, speed / 10f));
        }
    }

    /**
     * Feeds the two side wake lines of the boat; call every frame (F-07).
     * @param lx left start east
     * @param lz left start south
     * @param rx right start east
     * @param rz right start south
     * @param speed m/s
     * @param dt seconds since the last call
     */
    public void setSides(float lx, float lz, float rx, float rz, float speed, float dt) {
        sideClock += dt;
        if (sideClock < SIDE_STEP) return;
        sideClock -= SIDE_STEP;
        float st = Math.max(0f, Math.min(1f, (speed - 1f) / 7f));
        for (int side = 0; side < 2; side++) {
            int b = side * SIDE;
            for (int i = SIDE - 1; i > 0; i--) {
                sx[b + i] = sx[b + i - 1];
                sz[b + i] = sz[b + i - 1];
                sage[b + i] = sage[b + i - 1] + SIDE_STEP;
                sstr[b + i] = sstr[b + i - 1];
            }
            sx[b] = side == 0 ? lx : rx;
            sz[b] = side == 0 ? lz : rz;
            sage[b] = 0f;
            sstr[b] = st;
        }
    }

    /**
     * Moves everything on and fills the uniform arrays.
     * @param dt seconds
     */
    public void update(float dt) {
        for (int i = 0; i < RINGS; i++) {
            int o = i * 4;
            if (!ractive[i]) {
                ringUniform[o + 3] = 0f;
                continue;
            }
            rage[i] += dt;
            float u = rage[i] / rdur[i];
            if (u >= 1f) {
                ractive[i] = false;
                ringUniform[o + 3] = 0f;
                continue;
            }
            ringUniform[o] = rx[i];
            ringUniform[o + 1] = rz[i];
            ringUniform[o + 2] = rmax[i] * u;
            ringUniform[o + 3] = rstr[i] * (1f - u);
        }
        dropAlive = 0;
        for (int i = 0; i < DROPS; i++) {
            if (dlife[i] <= 0f) continue;
            dlife[i] -= dt;
            vy[i] -= 9.81f * dt;
            dx[i] += vx[i] * dt;
            dy[i] += vy[i] * dt;
            dz[i] += vz[i] * dt;
            if (dy[i] < 0f || dlife[i] <= 0f) {
                dlife[i] = 0f;
                continue;
            }
            int o = dropAlive * 4;
            dropData[o] = dx[i];
            dropData[o + 1] = dy[i];
            dropData[o + 2] = dz[i];
            dropData[o + 3] = Math.min(1f, dlife[i] / 0.3f);
            dropAlive++;
        }
        for (int i = 0; i < 2 * SIDE; i++) {
            int o = i * 4;
            float age = sage[i] + sideClock;
            float life = 1f - age / (SIDE * SIDE_STEP);
            sideUniform[o] = sx[i];
            sideUniform[o + 1] = sz[i];
            sideUniform[o + 2] = life > 0f ? Math.min(1f, sstr[i] * life * 1.6f) : 0f;
            sideUniform[o + 3] = 0.55f + age * 0.75f;
        }
        for (int i = 0; i < WAKE; i++) {
            int o = i * 4;
            float life = 1f - (wage[i] + wakeClock) / (WAKE * WAKE_STEP);
            boolean on = life > 0f && wstr[i] > 0f;
            wakeUniform[o] = wx[i];
            wakeUniform[o + 1] = wz[i];
            wakeUniform[o + 2] = on ? wstr[i] * life : 0f;
            wakeUniform[o + 3] = 1.0f + (wage[i] + wakeClock) * 0.8f;
        }
    }

    /** @return the number of live droplets in {@link #dropData} */
    public int dropCount() {
        return dropAlive;
    }

    /** @return the number of active rings */
    public int ringCount() {
        int n = 0;
        for (boolean b : ractive) if (b) n++;
        return n;
    }
}
