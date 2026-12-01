package com.wiggleplay.app.games.fishing;

import com.wiggleplay.app.games.fishing.world.BoatModel;
import com.wiggleplay.app.gl.fishing.FishFrame;

/**
 * F-07: what the ship looks like each frame: its pose (BoatModel roll, pitch and heave, plus the idle sway) and its wake, in two layers:
 * (B) foam: a pool of small grains born at the bow, along the hull, at the stern churn and at the two arms; they stay where the water is (so the wake curves
 * in turns by itself), drift outward with drag, grow a little, then fade;
 * (C) ballistic droplets thrown from the bow. Plain Java, allocation free. +z is the ship's bow.
 */
public final class BoatView {
    /** Idle sway: degrees and hertz. */
    public static final float SWAY_DEG = 1.5f, SWAY_HZ = 0.35f;
    /** Ship geometry (metres, ship frame). */
    public static final float BOW_Z = 4.25f, STERN_Z = -4.25f;

    private static final int N = FishFrame.PARTICLES, M = FishFrame.FOAM;

    private final float[] x = new float[N], y = new float[N], z = new float[N], vx = new float[N], vy = new float[N], vz = new float[N];
    private final float[] age = new float[N], life = new float[N], size0 = new float[N], size1 = new float[N], alpha = new float[N];
    // foam grains
    private final float[] gx = new float[M], gz = new float[M], gvx = new float[M], gvz = new float[M], gage = new float[M], glife = new float[M],
            gs0 = new float[M], gs1 = new float[M], gsd = new float[M], gal = new float[M];
    private int gNext;
    private float accChurn, accArm, accHull, accBow, bowAcc;
    private int seed = 12345;

    private float rnd() {
        seed = seed * 1103515245 + 12345;
        return ((seed >>> 8) & 0xFFFF) / 65535f;
    }

    /** Clears the wake and the droplets (new round). */
    public void reset() {
        for (int i = 0; i < N; i++) age[i] = life[i] = 0f;
        for (int i = 0; i < M; i++) gage[i] = glife[i] = 0f;
        bowAcc = accChurn = accArm = accHull = accBow = 0f;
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

    /** Spawns one foam grain (round robin over the pool: the oldest is replaced when it is full). */
    private void grain(float px, float pz, float ux, float uz, float lifeS, float s0, float s1, float a) {
        int i = gNext;
        gNext = (gNext + 1) % M;
        gx[i] = px;
        gz[i] = pz;
        gvx[i] = ux;
        gvz[i] = uz;
        gage[i] = 0f;
        glife[i] = lifeS;
        gs0[i] = s0;
        gs1[i] = s1;
        gsd[i] = rnd();
        gal[i] = a;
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
        float lx = cy, lz = -sy;   // the ship's left in the world
        if (go > 0.02f) {
            // stern churn / prop wash: dense, narrow, slow to spread
            accChurn += dt * 170f * go;
            while (accChurn >= 1f) {
                accChurn -= 1f;
                float s = rnd() * 2f - 1f, back = -3.4f - 0.5f * rnd(), l = 0.55f * s, sp = speed * 0.07f * s;
                grain(b.x() + sy * back + lx * l, b.z() + cy * back + lz * l, lx * sp, lz * sp, 2.4f + 1.0f * rnd(), 0.30f + 0.18f * rnd(), 0.7f + 0.3f * rnd(), 0.9f);
            }
            // the two arms: start at the beam, thrown out sideways; the drag makes them fan out at about 20 degrees and then slow down
            accArm += dt * 70f * go;
            while (accArm >= 1f) {
                accArm -= 1f;
                float side = rnd() < 0.5f ? -1f : 1f, fwd = 1.6f + 1.8f * rnd();
                float sp = speed * (0.20f + 0.20f * rnd()) * side;
                grain(b.x() + sy * fwd + lx * side * 1.15f, b.z() + cy * fwd + lz * side * 1.15f, lx * sp, lz * sp, 2.6f + 1.0f * rnd(),
                        0.22f + 0.14f * rnd(), 0.55f + 0.25f * rnd(), 0.85f);
            }
            // hull boundary layer: a thin band of bubbles all along the waterline
            accHull += dt * 55f * go;
            while (accHull >= 1f) {
                accHull -= 1f;
                float side = rnd() < 0.5f ? -1f : 1f, fwd = -3.2f + 6.6f * rnd();
                float sp = speed * 0.04f * side;
                grain(b.x() + sy * fwd + lx * side * 1.2f, b.z() + cy * fwd + lz * side * 1.2f, lx * sp, lz * sp, 1.3f + 0.6f * rnd(), 0.16f + 0.10f * rnd(), 0.35f, 0.8f);
            }
            // bow wave foam
            accBow += dt * 40f * go;
            while (accBow >= 1f) {
                accBow -= 1f;
                float side = rnd() < 0.5f ? -1f : 1f, sp = speed * (0.12f + 0.12f * rnd()) * side;
                grain(b.x() + sy * (BOW_Z - 0.2f) + lx * side * 0.35f, b.z() + cy * (BOW_Z - 0.2f) + lz * side * 0.35f, lx * sp, lz * sp,
                        1.6f + 0.8f * rnd(), 0.18f + 0.10f * rnd(), 0.5f, 0.85f);
            }
        }
        int g = 0;
        float drag = (float) Math.exp(-0.9f * dt);
        for (int i = 0; i < M; i++) {
            if (gage[i] >= glife[i]) continue;
            gage[i] += dt;
            if (gage[i] >= glife[i]) continue;
            gvx[i] *= drag;
            gvz[i] *= drag;
            gx[i] += gvx[i] * dt;
            gz[i] += gvz[i] * dt;
            float u = gage[i] / glife[i];
            int o = g * 6;
            f.foam[o] = gx[i];
            f.foam[o + 1] = wy;
            f.foam[o + 2] = gz[i];
            f.foam[o + 3] = gs0[i] + (gs1[i] - gs0[i]) * (float) Math.sqrt(u);
            f.foam[o + 4] = gal[i] * Math.min(1f, u * 8f) * (1f - u) * (1f - u);
            f.foam[o + 5] = gsd[i];
            g++;
        }
        f.foamN = g;
        f.ribN[0] = f.ribN[1] = f.ribN[2] = 0;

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
