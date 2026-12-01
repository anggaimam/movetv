package com.wiggleplay.app.games.fishing.dress;

/** Gull (V-wings that flap, about 20 triangles) and loon (a lumpy body on the water, about 30). Plain Java. */
public final class BirdMesh {
    private BirdMesh() { }

    /**
     * Adds one gull.
     * @param x east
     * @param y up
     * @param z south
     * @param yaw heading, radians (0 faces +Z)
     * @param flap -1 (wings up) to +1 (wings down)
     * @param out receives the triangles (appended)
     */
    public static void gull(float x, float y, float z, float yaw, float flap, MeshBuilder out) {
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);   // forward = (s, c) in (x, z); right = (c, -s)
        float fx = s, fz = c, rx = c, rz = -s;
        float w = 1.6f, dip = 0.35f + 0.55f * flap;
        // body: a spindle of 4 sides (8 triangles)
        float[] cx = {0f, 0.18f, 0f, -0.18f}, cy = {0.14f, 0f, -0.1f, 0f};
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            float ax = x + rx * cx[i], ay = y + cy[i], az = z + rz * cx[i];
            float bx = x + rx * cx[j], by = y + cy[j], bz = z + rz * cx[j];
            out.tri(x + fx * 0.55f, y, z + fz * 0.55f, bx, by, bz, ax, ay, az, 0.95f, 0.95f, 0.96f);
            out.tri(x - fx * 0.5f, y, z - fz * 0.5f, ax, ay, az, bx, by, bz, 0.90f, 0.90f, 0.92f);
        }
        out.tri(x + fx * 0.55f, y + 0.02f, z + fz * 0.55f, x + fx * 0.75f, y, z + fz * 0.75f, x + fx * 0.55f, y - 0.05f, z + fz * 0.55f, 0.95f, 0.75f, 0.2f);   // beak
        for (int sd = -1; sd <= 1; sd += 2) {
            float ix = x + rx * 0.14f * sd, iz = z + rz * 0.14f * sd;
            float mx = x + rx * w * 0.5f * sd, mz = z + rz * w * 0.5f * sd, my = y + dip * 0.35f;
            float ex = x + rx * w * sd - fx * 0.2f, ez = z + rz * w * sd - fz * 0.2f, ey = y + dip;
            out.quad(ix + fx * 0.3f, y, iz + fz * 0.3f, mx + fx * 0.25f, my, mz + fz * 0.25f, mx - fx * 0.25f, my, mz - fz * 0.25f, ix - fx * 0.3f, y, iz - fz * 0.3f, 0.96f, 0.96f, 0.97f);
            out.quad(mx + fx * 0.25f, my, mz + fz * 0.25f, ex + fx * 0.1f, ey, ez + fz * 0.1f, ex - fx * 0.3f, ey, ez - fz * 0.3f, mx - fx * 0.25f, my, mz - fz * 0.25f, 0.30f, 0.32f, 0.36f);
            out.tri(ix + fx * 0.3f, y + 0.05f, iz + fz * 0.3f, ix - fx * 0.3f, y + 0.05f, iz - fz * 0.3f, mx, my + 0.02f, mz, 0.97f, 0.97f, 0.98f);
            out.tri(ix - fx * 0.45f, y, iz - fz * 0.45f, ix - fx * 0.95f, y - 0.05f, iz - fz * 0.95f, ix - fx * 0.45f + rx * 0.3f * sd, y, iz - fz * 0.45f + rz * 0.3f * sd, 0.90f, 0.90f, 0.92f);   // tail
        }
    }

    /**
     * Adds one loon sitting on the water.
     * @param x east
     * @param y water level there
     * @param z south
     * @param yaw heading
     * @param out receives the triangles (appended)
     */
    public static void loon(float x, float y, float z, float yaw, MeshBuilder out) {
        MeshBuilder b = new MeshBuilder();
        b.blob(0f, 0.12f, 0f, 0.28f, 0.2f, 0.62f, 6, 3, 5, 0.06f, 0.10f, 0.12f, 0.14f);
        b.cone(0f, 0.2f, 0.52f, 0.07f, 0.55f, 3, false, 0.08f, 0.10f, 0.12f);                       // neck
        b.tri(-0.07f, 0.65f, 0.55f, 0.07f, 0.65f, 0.55f, 0f, 0.62f, 0.85f, 0.09f, 0.10f, 0.12f);    // head and bill
        b.tri(-0.05f, 0.12f, -0.55f, 0.05f, 0.12f, -0.55f, 0f, 0.22f, -0.8f, 0.8f, 0.8f, 0.82f);    // white flecks
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        float[] v = b.raw();
        for (int i = 0; i + 2 < b.vertexCount(); i += 3) {
            int p = i * MeshBuilder.STRIDE;
            float[] q = new float[9];
            for (int k = 0; k < 3; k++) {
                float ox = v[p + k * 6], oz = v[p + k * 6 + 2];
                q[k * 3] = x + ox * c + oz * s;
                q[k * 3 + 1] = y + v[p + k * 6 + 1];
                q[k * 3 + 2] = z - ox * s + oz * c;
            }
            out.flat(q[0], q[1], q[2], q[3], q[4], q[5], q[6], q[7], q[8], v[p + 3], v[p + 4], v[p + 5]);
        }
    }
}
