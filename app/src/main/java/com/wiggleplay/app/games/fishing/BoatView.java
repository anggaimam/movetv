package com.wiggleplay.app.games.fishing;

import com.wiggleplay.app.games.fishing.world.BoatModel;
import com.wiggleplay.app.gl.fishing.FishFrame;

/**
 * F-07: what the ship looks like each frame: its pose (BoatModel roll, pitch and heave, plus the idle sway) and its wake, in three layers:
 * (A) two diverging foam arms and a stern churn, drawn as ribbons that follow where the boat has been (so they curve in turns);
 * (C) ballistic droplets thrown from the bow. Plain Java, allocation free. +z is the ship's bow.
 */
public final class BoatView {
    /** Idle sway: degrees and hertz. */
    public static final float SWAY_DEG = 1.5f, SWAY_HZ = 0.35f;
    /** Ship geometry (metres, ship frame). */
    public static final float BOW_Z = 4.25f, STERN_Z = -4.25f;

    private static final int N = FishFrame.PARTICLES, P = FishFrame.RIB_PTS;
    private static final float STEP_S = 0.12f;
    private static final float[] LIFE = {3.6f, 3.6f, 3.6f};

    private final float[] x = new float[N], y = new float[N], z = new float[N], vx = new float[N], vy = new float[N], vz = new float[N];
    private final float[] age = new float[N], life = new float[N], size0 = new float[N], size1 = new float[N], alpha = new float[N];
    // ribbon history, newest first: position, water height, outward direction (unit, world) and strength when emitted
    private final float[][] hx = new float[3][P], hy = new float[3][P], hz = new float[3][P], ox = new float[3][P], oz = new float[3][P],
            hs = new float[3][P], ha = new float[3][P];
    private final int[] hn = new int[3];
    private float stepClock, bowAcc;
    private int seed = 12345;

    private float rnd() {
        seed = seed * 1103515245 + 12345;
        return ((seed >>> 8) & 0xFFFF) / 65535f;
    }

    /** Clears the wake and the droplets (new round). */
    public void reset() {
        for (int i = 0; i < N; i++) age[i] = life[i] = 0f;
        hn[0] = hn[1] = hn[2] = 0;
        bowAcc = 0f;
    }

    private void drop(float px, float py, float pz, float ax, float ay, float az, float lifeS, float s0, float s1, float a) {
        for (int i = 0; i < N; i++) {
            if (age[i] < life[i]) continue;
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
            return;
        }
    }

    private void push(int r, float px, float py, float pz, float outX, float outZ, float strength) {
        int n = Math.min(hn[r] + 1, P);
        for (int i = n - 1; i > 0; i--) {
            hx[r][i] = hx[r][i - 1];
            hy[r][i] = hy[r][i - 1];
            hz[r][i] = hz[r][i - 1];
            ox[r][i] = ox[r][i - 1];
            oz[r][i] = oz[r][i - 1];
            hs[r][i] = hs[r][i - 1];
            ha[r][i] = ha[r][i - 1] + STEP_S;
        }
        hx[r][0] = px;
        hy[r][0] = py;
        hz[r][0] = pz;
        ox[r][0] = outX;
        oz[r][0] = outZ;
        hs[r][0] = strength;
        ha[r][0] = 0f;
        hn[r] = n;
    }

    /**
     * Advances the wake and fills the ship, ribbon and droplet fields of the frame.
     * @param dt seconds
     * @param b the boat
     * @param t the water clock
     * @param lamp lamp 0..1
     * @param nearShore 0..1, how close the hull is to the land (0 none; not drawn yet)
     * @param f the frame to fill
     */
    public void update(float dt, BoatModel b, float t, float lamp, float nearShore, FishFrame f) {
        float sway = SWAY_DEG * (float) Math.sin(2.0 * Math.PI * SWAY_HZ * t) * (float) (Math.PI / 180.0);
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
        // the old single-trail wake of the water is off while a boat is drawn (its round patches looked like circles)
        f.boatX = b.x();
        f.boatZ = b.z();
        f.boatSpeed = 0f;

        float go = Math.max(0f, Math.min(1f, (speed - 1.0f) / 7f));
        float wy = b.heave() + 0.18f;
        stepClock += dt;
        float lx = cy, lz = -sy;   // the ship's left in the world
        // the three ribbons start inside the hull (arms at the mid-ship sides, the churn near the stern) so they come out of the boat
        float[] ax = {b.x() + sy * 2.8f + lx * 1.7f, b.x() + sy * 2.8f - lx * 1.7f, b.x() + sy * -3.2f};
        float[] az = {b.z() + cy * 2.8f + lz * 1.7f, b.z() + cy * 2.8f - lz * 1.7f, b.z() + cy * -3.2f};
        if (stepClock >= STEP_S) {
            stepClock -= STEP_S;
            push(0, ax[0], wy, az[0], lx, lz, go);
            push(1, ax[1], wy, az[1], -lx, -lz, go);
            push(2, ax[2], wy, az[2], 0f, 0f, go);
        }
        for (int r = 0; r < 3; r++) {
            int n = hn[r], out = 0;
            float along = 0f;
            for (int i = -1; i < n; i++) {
                float a0 = i < 0 ? 0f : ha[r][i] + stepClock;
                float u = a0 / LIFE[r];
                if (u >= 1f) break;
                float px = i < 0 ? ax[r] : hx[r][i], pz = i < 0 ? az[r] : hz[r][i], py = i < 0 ? wy : hy[r][i];
                float ux = i < 0 ? (r == 0 ? lx : r == 1 ? -lx : 0f) : ox[r][i], uz = i < 0 ? (r == 0 ? lz : r == 1 ? -lz : 0f) : oz[r][i];
                float st = i < 0 ? go : hs[r][i];
                if (out > 0) {
                    float ddx = px - f.rib[(r * P + out - 1) * FishFrame.RIB_F], ddz = pz - f.rib[(r * P + out - 1) * FishFrame.RIB_F + 2];
                    along += (float) Math.sqrt(ddx * ddx + ddz * ddz);
                }
                float drift = r < 2 ? 0.6f * a0 + 0.9f * a0 * a0 : 0f;   // hugs the hull first, then fans out (about 20 degrees) like a real bow wave
                float width = r < 2 ? 0.8f + a0 * 0.45f : 1.3f + a0 * 0.25f;
                float fade = (1f - u) * (1f - u);
                int o = (r * P + out) * FishFrame.RIB_F;
                f.rib[o] = px + ux * drift;
                f.rib[o + 1] = py;
                f.rib[o + 2] = pz + uz * drift;
                f.rib[o + 3] = width;
                f.rib[o + 4] = Math.min(1f, st * fade * 1.2f);
                f.rib[o + 5] = along;
                out++;
                if (out >= P) break;
            }
            f.ribN[r] = out >= 2 ? out : 0;
        }

        // droplets thrown from the bow: many small ones, thrown out to the sides and up
        bowAcc += dt * 75f * go;
        while (bowAcc >= 1f) {
            bowAcc -= 1f;
            float side = rnd() < 0.5f ? -1f : 1f;
            float px = b.x() + sy * (BOW_Z + 0.5f) + cy * side * 0.5f, pz = b.z() + cy * (BOW_Z + 0.5f) - sy * side * 0.5f;
            float out = 1.5f + 2.5f * rnd(), up = 2.5f + 3.0f * rnd() * go;
            drop(px, wy, pz, cy * side * out + sy * speed * 0.15f, up, -sy * side * out + cy * speed * 0.15f,
                    0.5f + 0.35f * rnd(), 0.11f + 0.06f * rnd(), 0.08f, 0.95f);
        }
        int n = 0;
        for (int i = 0; i < N; i++) {
            if (age[i] >= life[i]) continue;
            age[i] += dt;
            vy[i] -= 9.8f * dt;
            x[i] += vx[i] * dt;
            y[i] += vy[i] * dt;
            z[i] += vz[i] * dt;
            if (y[i] < wy - 0.05f) {
                age[i] = life[i];
                continue;
            }
            float u = Math.min(1f, age[i] / life[i]);
            f.part[n * 5] = x[i];
            f.part[n * 5 + 1] = y[i];
            f.part[n * 5 + 2] = z[i];
            f.part[n * 5 + 3] = size0[i] + (size1[i] - size0[i]) * u;
            f.part[n * 5 + 4] = alpha[i] * (1f - u * u);
            n++;
        }
        f.partN = n;
    }

    /** @return live droplets (for tests and the overlay) */
    public int count() {
        int n = 0;
        for (int i = 0; i < N; i++) if (age[i] < life[i]) n++;
        return n;
    }
}
