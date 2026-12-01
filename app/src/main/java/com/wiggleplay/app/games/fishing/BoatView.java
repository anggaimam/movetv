package com.wiggleplay.app.games.fishing;

import com.wiggleplay.app.games.fishing.world.BoatModel;
import com.wiggleplay.app.gl.fishing.FishFrame;

/**
 * F-07: what the ship looks like each frame: its pose (BoatModel roll, pitch and heave, plus the idle sway), the bow spray, the stern foam
 * and the shore foam as at most {@link FishFrame#PARTICLES} billboards in the frame. Plain Java, allocation free.
 * Marker positions come from the ship's marker file (metres in the ship's own frame, +z is the bow).
 */
public final class BoatView {
    /** Idle sway: degrees and hertz. */
    public static final float SWAY_DEG = 1.5f, SWAY_HZ = 0.35f;
    /** Markers of the ship (bowSpray, sternChurn, lamp). */
    public static final float BOW_Z = 3.375f, STERN_Z = -4.055f, WAKE_X = 0.46f, WAKE_Z = 0.774f;

    private static final int N = FishFrame.PARTICLES;
    private final float[] x = new float[N], y = new float[N], z = new float[N], vx = new float[N], vy = new float[N], vz = new float[N];
    private final float[] age = new float[N], life = new float[N], size0 = new float[N], size1 = new float[N], alpha = new float[N];
    private final boolean[] up = new boolean[N];   // true: spray (flies), false: foam (lies on the water)
    private int seed = 12345;
    private float bowAcc, sternAcc, shoreAcc;
    private float sway;

    private float rnd() {
        seed = seed * 1103515245 + 12345;
        return ((seed >>> 8) & 0xFFFF) / 65535f;
    }

    private int free() {
        for (int i = 0; i < N; i++) if (age[i] >= life[i]) return i;
        return -1;
    }

    private void spawn(float px, float py, float pz, float ax, float ay, float az, float lifeS, float s0, float s1, float a, boolean flies) {
        int i = free();
        if (i < 0) return;
        x[i] = px;
        y[i] = py;
        z[i] = pz;
        vx[i] = ax;
        vy[i] = ay;
        vz[i] = az;
        age[i] = 0f;
        life[i] = lifeS;
        size0[i] = s0;
        size1[i] = s1;
        alpha[i] = a;
        up[i] = flies;
    }

    /** Clears the particles (new round). */
    public void reset() {
        for (int i = 0; i < N; i++) age[i] = life[i] = 0f;
        bowAcc = sternAcc = shoreAcc = 0f;
    }

    /**
     * Advances the particles and fills the ship and particle fields of the frame.
     * @param dt seconds
     * @param b the boat
     * @param t the water clock
     * @param lamp lamp 0..1
     * @param nearShore 0..1, how close the hull is to the land (0 none)
     * @param f the frame to fill
     */
    public void update(float dt, BoatModel b, float t, float lamp, float nearShore, FishFrame f) {
        sway = SWAY_DEG * (float) Math.sin(2.0 * Math.PI * SWAY_HZ * t) * (float) (Math.PI / 180.0);
        float yaw = b.yaw(), sy = (float) Math.sin(yaw), cy = (float) Math.cos(yaw);
        float speed = b.speed();
        f.boat = true;
        f.shipX = b.x();
        f.shipY = b.heave();
        f.shipZ = b.z();
        f.shipYaw = yaw;
        f.shipPitch = b.pitch();
        f.shipRoll = b.roll() + sway;
        f.lamp = lamp;
        // the centre wake trail starts behind the stern, the two side lines at the bow quarters, so none of them lies inside the hull
        f.boatX = b.x() + sy * (STERN_Z - 0.8f);
        f.boatZ = b.z() + cy * (STERN_Z - 0.8f);
        f.wakeLX = b.x() + sy * 1.5f + cy * 2.3f;
        f.wakeLZ = b.z() + cy * 1.5f - sy * 2.3f;
        f.wakeRX = b.x() + sy * 1.5f - cy * 2.3f;
        f.wakeRZ = b.z() + cy * 1.5f + sy * 2.3f;
        f.boatSpeed = speed;

        float go = Math.max(0f, Math.min(1f, (speed - 1.5f) / 8f));
        float wy = b.heave();
        bowAcc += dt * 34f * go;
        while (bowAcc >= 1f) {
            bowAcc -= 1f;
            float side = rnd() < 0.5f ? -1f : 1f;
            float px = b.x() + sy * (BOW_Z + 0.9f) + cy * side * 0.5f, pz = b.z() + cy * (BOW_Z + 0.9f) - sy * side * 0.5f;
            // flies up and out to the side of the bow, a little backwards
            float ox = cy * side * (1.2f + 1.6f * rnd()), oz = -sy * side * (1.2f + 1.6f * rnd());
            spawn(px, wy + 0.1f, pz, ox - sy * 0.8f * speed * 0.1f, 1.6f + 1.8f * rnd() * go, oz - cy * 0.8f * speed * 0.1f,
                    0.6f + 0.3f * rnd(), 0.3f, 0.5f, 0.95f, true);
        }
        sternAcc += dt * 9f * go;
        while (sternAcc >= 1f) {
            sternAcc -= 1f;
            float jitter = (rnd() - 0.5f) * 1.2f;
            float px = b.x() + sy * (STERN_Z - 0.6f) + cy * jitter, pz = b.z() + cy * (STERN_Z - 0.6f) - sy * jitter;
            spawn(px, wy * 0.3f + 0.05f, pz, -sy * 0.5f, 0f, -cy * 0.5f, 1.3f, 0.9f, 2.0f, 0.85f, false);
        }
        shoreAcc += dt * 10f * nearShore;
        while (shoreAcc >= 1f) {
            shoreAcc -= 1f;
            float side = rnd() < 0.5f ? -1f : 1f;
            float px = b.x() + sy * 0.5f * (rnd() * 4f - 2f) + cy * side * WAKE_X * 3f, pz = b.z() + cy * 0.5f * (rnd() * 4f - 2f) - sy * side * WAKE_X * 3f;
            spawn(px, 0.04f, pz, 0f, 0f, 0f, 1.1f, 0.9f, 1.6f, 0.35f, false);
        }
        int n = 0;
        for (int i = 0; i < N; i++) {
            if (age[i] >= life[i]) continue;
            age[i] += dt;
            if (up[i]) vy[i] -= 7f * dt;
            x[i] += vx[i] * dt;
            y[i] += vy[i] * dt;
            z[i] += vz[i] * dt;
            if (up[i] && y[i] < 0.02f) {
                age[i] = life[i];
                continue;
            }
            float u = Math.min(1f, age[i] / life[i]);
            f.part[n * 5] = x[i];
            f.part[n * 5 + 1] = y[i];
            f.part[n * 5 + 2] = z[i];
            f.part[n * 5 + 3] = size0[i] + (size1[i] - size0[i]) * u;
            f.part[n * 5 + 4] = alpha[i] * (1f - u) * Math.min(1f, age[i] * 8f);
            n++;
        }
        f.partN = n;
    }

    /** @return live particles (for tests and the overlay) */
    public int count() {
        int n = 0;
        for (int i = 0; i < N; i++) if (age[i] < life[i]) n++;
        return n;
    }
}
