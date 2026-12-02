package com.wiggleplay.app.games.fishing.fish;

/**
 * The swimmers of one school under a spot (plain Java, no allocation after the constructor): 5 to 9 fish circling the spot centre at 2 to 9 m
 * with 0.4 to 0.9 m/s, bobbing 0.3 to 0.6 m under the surface; the first is the big one. Each turns towards its direction of travel smoothly.
 */
public final class SchoolShadows {
    /** Most swimmers. */
    public static final int MAX = 9;
    /** Furthest a swimmer ever gets from the centre (circle plus the slow drift in radius). */
    public static final float MAX_RADIUS = 9.8f;
    private static final float TURN_RATE = 3f;

    private final int n;
    private final float[] radius = new float[MAX], speed = new float[MAX], angle = new float[MAX], bobPhase = new float[MAX], bobHz = new float[MAX];
    private final float[] x = new float[MAX], y = new float[MAX], z = new float[MAX], yaw = new float[MAX];
    private final float[] drift = new float[MAX];
    private float time;
    private float cx, cz;
    private boolean placed;

    /**
     * Creates a school.
     * @param seed any number (the spot id and the round)
     * @param count swimmers, 5 to 9
     */
    public SchoolShadows(long seed, int count) {
        n = Math.max(1, Math.min(MAX, count));
        for (int k = 0; k < MAX; k++) {
            radius[k] = 2f + 7f * SpeciesVisuals.unit(seed, 10 + k);
            speed[k] = 0.4f + 0.5f * SpeciesVisuals.unit(seed, 30 + k);
            angle[k] = 6.2831853f * SpeciesVisuals.unit(seed, 50 + k) * (k % 2 == 0 ? 1f : -1f);
            bobPhase[k] = 6.2831853f * SpeciesVisuals.unit(seed, 70 + k);
            bobHz[k] = 0.15f + 0.2f * SpeciesVisuals.unit(seed, 90 + k);
            drift[k] = 6.2831853f * SpeciesVisuals.unit(seed, 110 + k);
            if (k % 2 == 1) speed[k] = -speed[k];   // every second fish circles the other way
        }
    }

    /** @return the number of swimmers */
    public int count() {
        return n;
    }

    /**
     * Moves the school on.
     * @param centerX spot east
     * @param centerZ spot south
     * @param dt seconds
     */
    public void step(float centerX, float centerZ, float dt) {
        cx = centerX;
        cz = centerZ;
        time += dt;
        if (!placed) {
            placed = true;
            place(0f, time, true);
            return;
        }
        place(dt, time, false);
    }

    private void place(float dt, float t, boolean first) {
        for (int k = 0; k < n; k++) {
            float r = radius[k];
            // the radius drifts a little (at most 0.8 m) so the paths are not perfect circles
            float rr = Math.min(MAX_RADIUS - 0.8f, r) + 0.8f * (float) Math.sin(drift[k] + t * 0.12f);
            angle[k] += speed[k] / r * dt;
            float a = angle[k];
            float nx = cx + (float) Math.cos(a) * rr, nz = cz + (float) Math.sin(a) * rr;
            float vx = nx - x[k], vz = nz - z[k];
            if (!first && dt > 1e-4f && vx * vx + vz * vz > 1e-8f) {
                float want = (float) Math.atan2(vx, vz);
                float d = want - yaw[k];
                while (d > Math.PI) d -= 6.2831853f;
                while (d < -Math.PI) d += 6.2831853f;
                float step = TURN_RATE * dt;
                yaw[k] += Math.max(-step, Math.min(step, d));
            } else if (first) {
                yaw[k] = (float) Math.atan2(-Math.sin(a) * Math.signum(speed[k]), Math.cos(a) * Math.signum(speed[k]));
            }
            x[k] = nx;
            z[k] = nz;
            y[k] = -(0.45f + 0.15f * (float) Math.sin(bobPhase[k] + t * 6.2831853f * bobHz[k]));
        }
    }

    /** @return east of swimmer k */
    public float x(int k) {
        return x[k];
    }

    /** @return height of swimmer k (negative: under the surface) */
    public float y(int k) {
        return y[k];
    }

    /** @return south of swimmer k */
    public float z(int k) {
        return z[k];
    }

    /** @return heading of swimmer k, radians (0 looks south, the direction (sin, cos)) */
    public float yaw(int k) {
        return yaw[k];
    }

    /** @return true for the big one (swimmer 0) */
    public boolean big(int k) {
        return k == 0;
    }
}
