package com.wiggleplay.app.games.fishing;

import com.wiggleplay.app.core.Stage;
import com.wiggleplay.app.games.fishing.logic.FishingState;
import com.wiggleplay.app.games.fishing.logic.Lure;
import com.wiggleplay.app.games.fishing.logic.Rod;
import com.wiggleplay.app.gl.Mat4;
import com.wiggleplay.app.gl.fishing.FishFrame;

/**
 * What the child holds, in 3D: the real rod model with its turning crank, two gloved hands (one on the grip, one riding the crank knob),
 * and in the world the lure hanging from the tip, flying out, or the bobber floating on the water. Matrices go into the frame's rig list
 * (view space, drawn last) and prop list (world space). Plain maths; the session feeds it the state.
 */
public final class FishingRig {
    /** One rod model: mesh names and the points of the model (origin = the reel's pivot, +z along the rod, +y up, the crank on +x). */
    public static final class Model {
        public final String mesh, crank;
        public final float[] tip, grip, knob;
        /** The centres of the guide rings along the rod (x, y, z of the model, nearest the reel first): the line runs through them. */
        public float[][] guides;
        public final float scale;

        Model(String mesh, String crank, float[] tip, float[] grip, float[] knob, float scale) {
            this.mesh = mesh;
            this.crank = crank;
            this.tip = tip;
            this.grip = grip;
            this.knob = knob;
            this.scale = scale;
        }
    }

    public static final Model[] MODELS = {
        new Model("rod_head", "rod_head_crank", new float[] {-0.004f, 0.083f, 1.547f}, new float[] {0f, 0.10f, -0.26f}, new float[] {0.028f, 0.009f, 0.097f}, 0.95f),
        new Model("rod_ergin", "rod_ergin_crank", new float[] {-0.021f, 0.122f, 1.682f}, new float[] {-0.02f, 0.135f, -0.15f}, new float[] {0.031f, 0.018f, -0.086f}, 0.9f),
        new Model("rod", "rod_crank", new float[] {0f, 0.01f, 1.63f}, new float[] {0f, 0f, -0.13f}, new float[] {0.05f, 0.03f, -0.03f}, 1.0f),
    };
    static {
        // measured on the meshes: the ring of each guide (they hang under the blank)
        MODELS[0].guides = new float[][] {{-0.005f, 0.050f, 0.612f}, {-0.005f, 0.057f, 0.822f}, {-0.005f, 0.061f, 1.019f}, {-0.005f, 0.067f, 1.165f},
            {-0.005f, 0.072f, 1.316f}, {-0.005f, 0.075f, 1.438f}, {-0.005f, 0.080f, 1.547f}};
        MODELS[1].guides = new float[][] {{-0.021f, 0.108f, 0.474f}, {-0.021f, 0.108f, 0.874f}, {-0.021f, 0.110f, 1.279f}};
        MODELS[2].guides = new float[][] {{-0.001f, -0.015f, 0.407f}, {-0.001f, -0.013f, 0.903f}, {-0.001f, -0.004f, 1.324f}, {-0.001f, -0.004f, 1.608f}};
    }
    static final String[] LURE_MESH = {"lure_worm", "lure_grub", "lure_paddletail", "lure_hardbait", "lure_spoon", "lure_popper"};

    private static final float HAND = 1.0f;
    private final float[] base = new float[16], rodM = new float[16], t1 = new float[16], t2 = new float[16], t3 = new float[16], t4 = new float[16];
    private final float[] fwd = new float[3], right = new float[3], upv = new float[3];
    /** The rod tip in view space and in the world, and on the screen (stage pixels). */
    final float[] tipView = new float[3], tipWorld = new float[3];
    float tipX, tipY;
    private final float fovTan = (float) Math.tan(Math.toRadians(30.0));

    /**
     * @param f the frame to fill
     * @param rod the rod
     * @param lure the lure
     * @param st state of the visit
     * @param stateT seconds in the state
     * @param charge cast charge 0..1
     * @param tension fight tension 0..1
     * @param crank crank angle (radians)
     * @param shake how much the rod trembles (bite, nibble) 0..1
     * @param clock seconds
     * @param eye camera eye
     * @param target camera target
     * @param lureX where the lure is in the water (x)
     * @param lureY lure height
     * @param lureZ lure z
     * @param fishOn true while a fish is on (then no bobber)
     */
    /** How far the rod is turned about the vertical (radians, positive = to the child's left): set by the session from the aim. */
    float rodYaw;

    private final float[] tmpP = new float[3];

    /** One piece of line between two view-space points, as a thin prism; returns the next free rig slot. */
    private int tube(FishFrame f, int n, float ax, float ay, float az, float bx, float by, float bz, String name) {
        float zx = bx - ax, zy = by - ay, zz = bz - az;
        float zl = (float) Math.sqrt(zx * zx + zy * zy + zz * zz);
        if (zl < 1e-5f || n >= FishFrame.RIG) return n;
        float nx = zx / zl, ny = zy / zl, nz = zz / zl;
        float xx = -nz, xy = 0f, xz = nx;
        float xl = (float) Math.sqrt(xx * xx + xz * xz);
        if (xl < 1e-3f) { xx = 1f; xz = 0f; xl = 1f; }
        xx /= xl; xz /= xl;
        float yx = ny * xz - nz * xy, yy = nz * xx - nx * xz, yz = nx * xy - ny * xx;
        float r = Math.max(0.0035f, 0.0011f * Math.max(0.3f, -az));
        float[] M = t3;
        M[0] = xx * r; M[1] = xy * r; M[2] = xz * r; M[3] = 0f;
        M[4] = yx * r; M[5] = yy * r; M[6] = yz * r; M[7] = 0f;
        M[8] = zx; M[9] = zy; M[10] = zz; M[11] = 0f;
        M[12] = ax; M[13] = ay; M[14] = az; M[15] = 1f;
        copy(f, n, name, M, 0f);
        return n + 1;
    }

    void fill(FishFrame f, Rod rod, Lure lure, FishingState st, float stateT, float charge, float tension, float crank, float shake, float clock,
              float[] eye, float[] target, float lureX, float lureY, float lureZ, boolean fishOn) {
        Model m = MODELS[Math.min(MODELS.length - 1, rod.ordinal())];
        // camera basis
        float fx = target[0] - eye[0], fy = target[1] - eye[1], fz = target[2] - eye[2];
        float fl = (float) Math.sqrt(fx * fx + fy * fy + fz * fz);
        fwd[0] = fx / fl;
        fwd[1] = fy / fl;
        fwd[2] = fz / fl;
        // right = fwd x up(0,1,0)
        right[0] = fwd[1] * 0f - fwd[2] * 1f;
        right[1] = fwd[2] * 0f - fwd[0] * 0f;
        right[2] = fwd[0] * 1f - fwd[1] * 0f;
        float rl = (float) Math.sqrt(right[0] * right[0] + right[2] * right[2]);
        right[0] /= rl;
        right[2] /= rl;
        upv[0] = right[1] * fwd[2] - right[2] * fwd[1];
        upv[1] = right[2] * fwd[0] - right[0] * fwd[2];
        upv[2] = right[0] * fwd[1] - right[1] * fwd[0];

        // pose of the rod: idle tilt, back on the charge, a whip on the cast
        float pitch = 0.34f + 0.025f * (float) Math.sin(clock * 1.3f);
        float push = 0f;
        if (st == FishingState.CHARGING || st == FishingState.READY) {
            pitch += 0.55f * charge;
            push = 0.06f * charge;
        } else if (st == FishingState.CAST) {
            float u = Math.min(1f, stateT / 1.1f);
            float whip = u < 0.25f ? 0.55f * (1f - u / 0.25f) : (u < 0.5f ? -0.35f * ((u - 0.25f) / 0.25f) : -0.35f * (1f - (u - 0.5f) / 0.5f));
            pitch += whip;
            push = u < 0.5f ? 0.14f * (float) Math.sin(u * Math.PI * 2f) : 0f;
        } else if (st == FishingState.FIGHT) {
            pitch += 0.20f + 0.05f * (float) Math.sin(clock * 6f) * tension;
        } else if (st == FishingState.LANDING) {
            pitch += 0.35f;
        }
        float bend = 0.015f + 0.10f * charge + 0.22f * tension + (st == FishingState.CAST ? 0.05f : 0f) + shake * 0.025f * (float) Math.sin(clock * 38f);
        if (st == FishingState.LANDING) bend = 0.17f;
        float s = m.scale;
        float px = 0.21f + 0.01f * (float) Math.sin(clock * 0.9f), py = -0.26f + 0.008f * (float) Math.sin(clock * 1.7f), pz = -0.62f - push;
        // base = T * Rx(pitch) * Ry(0.10) * Ry(pi): local +z is away from the child, the crank side (+x) is the child's left
        Mat4.translate(base, px, py, pz);
        Mat4.rotY(t1, rodYaw);   // the rod turns toward the fish (the aim) while one is on
        Mat4.multiply(rodM, base, t1);
        Mat4.rotX(t1, pitch);
        Mat4.multiply(t2, rodM, t1);
        Mat4.rotY(t1, 0.10f + 3.1415927f);
        Mat4.multiply(base, t2, t1);
        Mat4.rotZ(t1, 0.30f);   // a little roll, so the reel shows beside the rod
        Mat4.multiply(t2, base, t1);
        System.arraycopy(t2, 0, base, 0, 16);
        // the rod: base * S (the bend is the shader's)
        Mat4.scale(t1, s, s, s);
        Mat4.multiply(rodM, base, t1);
        int n = 0;
        copy(f, n, m.mesh, rodM, bend);
        n++;
        // the crank turns about the local x axis through the origin
        Mat4.rotX(t1, crank);
        Mat4.multiply(t2, rodM, t1);
        copy(f, n, m.crank, t2, 0f);
        n++;
        // right hand on the grip
        Mat4.translate(t1, m.grip[0] * s, m.grip[1] * s, m.grip[2] * s);
        Mat4.multiply(t2, base, t1);
        Mat4.scale(t1, HAND, HAND, HAND);
        Mat4.multiply(t3, t2, t1);
        copy(f, n, "hand_r", t3, 0f);
        n++;
        // left hand rides the knob; its sleeve does not turn
        float ca = (float) Math.cos(crank), sa = (float) Math.sin(crank);
        float ky = m.knob[1] * ca - m.knob[2] * sa, kz = m.knob[1] * sa + m.knob[2] * ca;
        Mat4.translate(t1, m.knob[0] * s, ky * s, kz * s);
        Mat4.multiply(t2, base, t1);
        Mat4.scale(t1, HAND, HAND, HAND);
        Mat4.multiply(t3, t2, t1);
        copy(f, n, "hand_l", t3, 0f);
        n++;
        f.rN = n;

        // the tip (bent) in view space, on the screen and in the world
        float lz = m.tip[2] - 0.15f;
        float ty = m.tip[1] - bend * lz * lz;
        pt(rodM, m.tip[0], ty, m.tip[2], tipView);
        float aspect = Stage.W / Stage.H;
        if (tipView[2] < -0.05f) {
            tipX = (tipView[0] / (-tipView[2] * fovTan * aspect) * 0.5f + 0.5f) * Stage.W;
            tipY = (0.5f - tipView[1] / (-tipView[2] * fovTan) * 0.5f) * Stage.H;
        }
        for (int k = 0; k < 3; k++) tipWorld[k] = eye[k] + right[k] * tipView[0] + upv[k] * tipView[1] + fwd[k] * (-tipView[2]);

        // the line: from the reel through the guides along the rod to the tip, then down to the lure (real 3D tubes, drawn with the rod)
        {
            float bx, by, bz;
            if (st == FishingState.READY || st == FishingState.CHARGING) {
                bx = tipView[0]; by = tipView[1] - 0.30f; bz = tipView[2];
            } else {
                float dx = lureX - eye[0], dy = lureY - eye[1], dz = lureZ - eye[2];
                bx = dx * right[0] + dy * right[1] + dz * right[2];
                by = dx * upv[0] + dy * upv[1] + dz * upv[2];
                bz = -(dx * fwd[0] + dy * fwd[1] + dz * fwd[2]);
            }
            String ln = tension > 0.8f ? "line_red" : "line_seg";
            // reel, then through every guide ring (they follow the bend of the rod), then the tip
            float px0 = 0f, py0 = 0f, pz0 = 0f;
            pt(rodM, 0f, 0f, 0f, tmpP);
            px0 = tmpP[0]; py0 = tmpP[1]; pz0 = tmpP[2];
            for (float[] g : m.guides) {
                float zl = g[2] - 0.15f;
                pt(rodM, g[0], g[1] - bend * zl * zl, g[2], tmpP);
                n = tube(f, n, px0, py0, pz0, tmpP[0], tmpP[1], tmpP[2], ln);
                px0 = tmpP[0]; py0 = tmpP[1]; pz0 = tmpP[2];
            }
            n = tube(f, n, px0, py0, pz0, tipView[0], tipView[1], tipView[2], ln);
            float ax = tipView[0], ay = tipView[1], az = tipView[2];
            float len = (float) Math.sqrt((bx - ax) * (bx - ax) + (by - ay) * (by - ay) + (bz - az) * (bz - az));
            float sag = (1f - Math.min(1f, tension)) * 0.06f * len;
            float cx = (ax + bx) * 0.5f, cy = (ay + by) * 0.5f - upv[1] * sag, cz = (az + bz) * 0.5f + fwd[1] * sag;
            px0 = ax; py0 = ay; pz0 = az;
            for (int k = 1; k <= 3; k++) {
                float u = k / 3f, v = 1f - u;
                float qx = v * v * ax + 2 * v * u * cx + u * u * bx;
                float qy = v * v * ay + 2 * v * u * cy + u * u * by;
                float qz = v * v * az + 2 * v * u * cz + u * u * bz;
                n = tube(f, n, px0, py0, pz0, qx, qy, qz, ln);
                px0 = qx; py0 = qy; pz0 = qz;
            }
            f.rN = n;
        }

        // world props: the lure on the tip, in the air, or the bobber on the water
        int p = 0;
        String lm = LURE_MESH[Math.min(LURE_MESH.length - 1, lure.ordinal())];
        if (st == FishingState.READY || st == FishingState.CHARGING) {
            Mat4.translate(t1, tipWorld[0], tipWorld[1] - 0.30f, tipWorld[2]);
            Mat4.rotY(t2, (float) Math.atan2(fwd[0], fwd[2]) + 0.4f * (float) Math.sin(clock * 2f));
            Mat4.multiply(t3, t1, t2);
            Mat4.rotX(t1, -1.5707964f);
            Mat4.multiply(t2, t3, t1);
            Mat4.scale(t1, 1.7f, 1.7f, 1.7f);
            Mat4.multiply(t3, t2, t1);
            copyW(f, p++, lm, t3);
        } else if (st == FishingState.CAST) {
            Mat4.translate(t1, lureX, lureY, lureZ);
            Mat4.rotY(t2, (float) Math.atan2(fwd[0], fwd[2]));
            Mat4.multiply(t3, t1, t2);
            Mat4.scale(t1, 1.7f, 1.7f, 1.7f);
            Mat4.multiply(t2, t3, t1);
            copyW(f, p++, lm, t2);
        } else if (!fishOn && st != FishingState.FIGHT && st != FishingState.LANDING) {
            float dx = lureX - eye[0], dy = lureY - eye[1], dz = lureZ - eye[2];
            float dist = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            float size = Math.max(0.16f, 0.022f * dist) / 0.036f;
            Mat4.translate(t1, lureX, lureY + 0.018f * size, lureZ);
            Mat4.scale(t2, size, size, size);
            Mat4.multiply(t3, t1, t2);
            copyW(f, p++, "lure_bobber", t3);
        }
        f.pN = p;
    }

    private void pt(float[] m, float x, float y, float z, float[] out) {
        out[0] = m[0] * x + m[4] * y + m[8] * z + m[12];
        out[1] = m[1] * x + m[5] * y + m[9] * z + m[13];
        out[2] = m[2] * x + m[6] * y + m[10] * z + m[14];
    }

    private static void copy(FishFrame f, int i, String name, float[] m, float bend) {
        f.rName[i] = name;
        System.arraycopy(m, 0, f.rMat, i * 16, 16);
        f.rBend[i] = bend;
    }

    private static void copyW(FishFrame f, int i, String name, float[] m) {
        f.pName[i] = name;
        System.arraycopy(m, 0, f.pMat, i * 16, 16);
        f.pBend[i] = 0f;
    }
}
