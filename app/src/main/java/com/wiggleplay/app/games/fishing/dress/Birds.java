package com.wiggleplay.app.games.fishing.dress;

/**
 * The birds: up to 12 gulls circling in flocks over the shore (and, for F-09, over a school of fish: {@link #spawnFlock}), plus 2 loons
 * drifting on the water. Plain Java; the scene copies {@link #data} into the GL frame.
 */
public final class Birds {
    /** Most gulls and loons. */
    public static final int MAX_GULLS = 12, LOONS = 2;
    /** Floats per bird in {@link #data}: x, y, z, yaw, flap phase (radians), kind (0 gull, 1 loon). */
    public static final int F = 6;

    private final float[] fx = new float[4], fz = new float[4], fr = new float[4];
    private final int[] fn = new int[4], first = new int[4];
    private int flocks;
    private final float[] ang = new float[MAX_GULLS], spd = new float[MAX_GULLS], rad = new float[MAX_GULLS], alt = new float[MAX_GULLS];
    private final int[] owner = new int[MAX_GULLS];
    private int gulls;
    private final float[] loonX = new float[LOONS], loonZ = new float[LOONS];
    private int loons;
    private float clock;
    /** Bird states: {@link #F} floats each, gulls first then loons. */
    public final float[] data = new float[(MAX_GULLS + LOONS) * F];
    private int count;
    private final float[] shown = {1f, 1f, 1f, 1f};

    /**
     * Fades a flock in or out by letting its gulls appear one by one (never a pop of the whole flock).
     * @param id flock id from {@link #spawnFlock}
     * @param fraction 0 none .. 1 all gulls
     */
    public void setFlockShown(int id, float fraction) {
        if (id >= 0 && id < shown.length) shown[id] = Math.max(0f, Math.min(1f, fraction));
    }

    /**
     * Moves a flock's centre (used when the spot of the flock changes).
     * @param id flock id
     * @param x east
     * @param z south
     */
    public void moveFlock(int id, float x, float z) {
        if (id >= 0 && id < flocks) {
            fx[id] = x;
            fz[id] = z;
        }
    }

    /** Removes every flock. */
    public void clear() {
        flocks = 0;
        java.util.Arrays.fill(shown, 1f);
        gulls = 0;
        loons = 0;
    }

    /**
     * Gulls circling a point (a clue over a school).
     * @param x centre east
     * @param z centre south
     * @param radius circle radius, metres
     * @param count gulls (fewer if the 12 are used up)
     * @return the flock id, or -1 when there is no room
     */
    public int spawnFlock(float x, float z, float radius, int count) {
        if (flocks >= fx.length || gulls >= MAX_GULLS) return -1;
        int id = flocks++;
        fx[id] = x;
        fz[id] = z;
        fr[id] = radius;
        int n = Math.min(count, MAX_GULLS - gulls);
        fn[id] = n;
        first[id] = gulls;
        for (int i = 0; i < n; i++) {
            int k = gulls++;
            owner[k] = id;
            ang[k] = (float) (2 * Math.PI * (i + Hash.h(k, id, 71)) / Math.max(1, n));
            spd[k] = (0.45f + 0.25f * Hash.h(k, id, 72)) * (Hash.h(k, id, 73) < 0.15f ? -1f : 1f);
            rad[k] = radius * (0.55f + 0.45f * Hash.h(k, id, 74));
            alt[k] = 10f + 6f * Hash.h(k, id, 75);
        }
        return id;
    }

    /**
     * Puts the two loons on the water.
     * @param x1 first east
     * @param z1 first south
     * @param x2 second east
     * @param z2 second south
     */
    public void placeLoons(float x1, float z1, float x2, float z2) {
        loonX[0] = x1;
        loonZ[0] = z1;
        loonX[1] = x2;
        loonZ[1] = z2;
        loons = LOONS;
    }

    /**
     * Moves the birds.
     * @param dt seconds
     * @param waterY wave height to float the loons on (0 is fine)
     */
    public void update(float dt, float waterY) {
        clock += dt;
        count = 0;
        for (int k = 0; k < gulls; k++) {
            ang[k] += spd[k] * dt / Math.max(8f, rad[k]) * 12f;
            int f = owner[k];
            if (k - first[f] >= (int) Math.ceil(shown[f] * fn[f] - 1e-4f)) continue;
            float a = ang[k], x = fx[f] + (float) Math.cos(a) * rad[k], z = fz[f] + (float) Math.sin(a) * rad[k];
            float yaw = (float) Math.atan2(-Math.sin(a) * Math.signum(spd[k]), Math.cos(a) * Math.signum(spd[k]));
            int o = count * F;
            data[o] = x;
            data[o + 1] = alt[k] + 1.2f * (float) Math.sin(clock * 0.7f + k);
            data[o + 2] = z;
            data[o + 3] = yaw;
            data[o + 4] = clock * (5.5f + k % 3 * 0.7f) + k;
            data[o + 5] = 0f;
            count++;
        }
        for (int i = 0; i < loons; i++) {
            int o = count * F;
            float t = clock * 0.05f + i * 3f;
            data[o] = loonX[i] + (float) Math.sin(t) * 6f;
            data[o + 1] = waterY + 0.05f * (float) Math.sin(clock * 1.3f + i);
            data[o + 2] = loonZ[i] + (float) Math.cos(t * 0.8f) * 5f;
            data[o + 3] = t + 1.2f;
            data[o + 4] = 0f;
            data[o + 5] = 1f;
            count++;
        }
    }

    /** @return the number of birds in {@link #data} */
    public int count() {
        return count;
    }

    /** @return gulls placed */
    public int gulls() {
        return gulls;
    }

    /**
     * @param i bird index
     * @return the flap value -1 (wings up) to +1 of a gull
     */
    public float flap(int i) {
        return (float) Math.sin(data[i * F + 4]);
    }
}
