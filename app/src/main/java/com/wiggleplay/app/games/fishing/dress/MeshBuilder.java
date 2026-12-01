package com.wiggleplay.app.games.fishing.dress;

import java.util.Arrays;

/**
 * Collects flat-shaded triangles with the light baked into the vertex colour (the same look as the terrain). Six floats per
 * vertex: x, y, z, r, g, b; three vertices per triangle, no index buffer. Plain Java.
 */
public final class MeshBuilder {
    /** Floats per vertex. */
    public static final int STRIDE = 6;
    private static final float SX = 0.4f / 1.0344f, SY = 0.8f / 1.0344f, SZ = 0.45f / 1.0344f;

    private float[] v;
    private int n;

    /** Creates an empty builder. */
    public MeshBuilder() {
        v = new float[64 * 3 * STRIDE];
    }

    /** @return vertices so far */
    public int vertexCount() { return n; }
    /** @return triangles so far */
    public int triangles() { return n / 3; }

    /** Empties the builder (keeps the memory). */
    public void clear() { n = 0; }

    /** @return a copy of the vertex floats (6 per vertex) */
    public float[] toArray() {
        return Arrays.copyOf(v, n * STRIDE);
    }

    /** @return the backing array (only the first {@code vertexCount() * STRIDE} floats are valid) */
    public float[] raw() { return v; }

    /**
     * The baked light of a surface.
     * @param nx normal x
     * @param ny normal y
     * @param nz normal z (unit length)
     * @return a factor of about 0.5 to 1.1
     */
    public static float shade(float nx, float ny, float nz) {
        float d = nx * SX + ny * SY + nz * SZ;
        return 0.50f + 0.18f * ny + 0.48f * Math.max(0f, d);
    }

    private void grow() {
        if ((n + 3) * STRIDE > v.length) v = Arrays.copyOf(v, v.length * 2);
    }

    private void put(float x, float y, float z, float r, float g, float b) {
        int o = n * STRIDE;
        v[o] = x;
        v[o + 1] = y;
        v[o + 2] = z;
        v[o + 3] = r;
        v[o + 4] = g;
        v[o + 5] = b;
        n++;
    }

    /**
     * One flat-shaded triangle (counter-clockwise seen from the front; the normal follows the winding, drawn double-sided).
     * @param r base red
     * @param g base green
     * @param b base blue
     */
    public void tri(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float r, float g, float b) {
        float ux = bx - ax, uy = by - ay, uz = bz - az, wx = cx - ax, wy = cy - ay, wz = cz - az;
        float nx = uy * wz - uz * wy, ny = uz * wx - ux * wz, nz = ux * wy - uy * wx;
        float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (l < 1e-9f) return;
        nx /= l;
        ny /= l;
        nz /= l;
        float s = shade(nx, ny, nz);
        grow();
        put(ax, ay, az, r * s, g * s, b * s);
        put(bx, by, bz, r * s, g * s, b * s);
        put(cx, cy, cz, r * s, g * s, b * s);
    }

    /** A flat colour triangle with no shading (windows, glow). */
    public void flat(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float r, float g, float b) {
        grow();
        put(ax, ay, az, r, g, b);
        put(bx, by, bz, r, g, b);
        put(cx, cy, cz, r, g, b);
    }

    /** A quad a, b, c, d in order (two triangles). */
    public void quad(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz,
                     float dx, float dy, float dz, float r, float g, float b) {
        tri(ax, ay, az, bx, by, bz, cx, cy, cz, r, g, b);
        tri(ax, ay, az, cx, cy, cz, dx, dy, dz, r, g, b);
    }

    /** An axis-aligned box (12 triangles). */
    public void box(float x0, float y0, float z0, float x1, float y1, float z1, float r, float g, float b) {
        quad(x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, r, g, b);   // top
        quad(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, r, g, b);   // bottom
        quad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, r, g, b);   // +z
        quad(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, r, g, b);   // -z
        quad(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, r, g, b);   // +x
        quad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, r, g, b);   // -x
    }

    /**
     * A box turned about the vertical axis.
     * @param cx centre east
     * @param y0 bottom
     * @param cz centre south
     * @param hx half length along the heading
     * @param h height
     * @param hz half width
     * @param yaw radians
     */
    public void boxYaw(float cx, float y0, float cz, float hx, float h, float hz, float yaw, float r, float g, float b) {
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        float[] px = new float[4], pz = new float[4];
        float[][] k = {{-hx, -hz}, {hx, -hz}, {hx, hz}, {-hx, hz}};
        for (int i = 0; i < 4; i++) {
            px[i] = cx + k[i][0] * c - k[i][1] * s;
            pz[i] = cz + k[i][0] * s + k[i][1] * c;
        }
        float y1 = y0 + h;
        quad(px[0], y1, pz[0], px[3], y1, pz[3], px[2], y1, pz[2], px[1], y1, pz[1], r, g, b);
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            quad(px[i], y0, pz[i], px[j], y0, pz[j], px[j], y1, pz[j], px[i], y1, pz[i], r, g, b);
        }
    }

    /**
     * A cone (side triangles, plus a flat underside when asked).
     * @param sides segments
     */
    public void cone(float cx, float y0, float cz, float rad, float h, int sides, boolean under, float r, float g, float b) {
        for (int i = 0; i < sides; i++) {
            float a0 = (float) (i * 2 * Math.PI / sides), a1 = (float) ((i + 1) * 2 * Math.PI / sides);
            float x0 = cx + (float) Math.cos(a0) * rad, z0 = cz + (float) Math.sin(a0) * rad;
            float x1 = cx + (float) Math.cos(a1) * rad, z1 = cz + (float) Math.sin(a1) * rad;
            tri(cx, y0 + h, cz, x1, y0, z1, x0, y0, z0, r, g, b);
            if (under) tri(cx, y0, cz, x0, y0, z0, x1, y0, z1, r, g, b);
        }
    }

    /** A tapered cylinder with a flat top (the trunk); {@code 2 x sides} triangles, plus the cap when asked. */
    public void tube(float cx, float y0, float cz, float r0, float r1, float h, int sides, boolean cap, float r, float g, float b) {
        for (int i = 0; i < sides; i++) {
            float a0 = (float) (i * 2 * Math.PI / sides), a1 = (float) ((i + 1) * 2 * Math.PI / sides);
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            quad(cx + c0 * r0, y0, cz + s0 * r0, cx + c1 * r0, y0, cz + s1 * r0, cx + c1 * r1, y0 + h, cz + s1 * r1,
                    cx + c0 * r1, y0 + h, cz + s0 * r1, r, g, b);
            if (cap) tri(cx, y0 + h, cz, cx + c0 * r1, y0 + h, cz + s0 * r1, cx + c1 * r1, y0 + h, cz + s1 * r1, r, g, b);
        }
    }

    /**
     * A lumpy ball (rocks, aspen crowns): {@code seg x (2 x rings - 2)} triangles.
     * @param seed lumpiness seed
     * @param lump 0 (smooth) to about 0.3
     */
    public void blob(float cx, float cy, float cz, float rx, float ry, float rz, int seg, int rings, int seed, float lump,
                     float r, float g, float b) {
        for (int j = 0; j < rings; j++) {
            for (int i = 0; i < seg; i++) {
                float[] p00 = blobPt(cx, cy, cz, rx, ry, rz, i, j, seg, rings, seed, lump);
                float[] p10 = blobPt(cx, cy, cz, rx, ry, rz, i + 1, j, seg, rings, seed, lump);
                float[] p01 = blobPt(cx, cy, cz, rx, ry, rz, i, j + 1, seg, rings, seed, lump);
                float[] p11 = blobPt(cx, cy, cz, rx, ry, rz, i + 1, j + 1, seg, rings, seed, lump);
                if (j > 0) tri(p00[0], p00[1], p00[2], p01[0], p01[1], p01[2], p11[0], p11[1], p11[2], r, g, b);
                if (j < rings - 1) tri(p00[0], p00[1], p00[2], p11[0], p11[1], p11[2], p10[0], p10[1], p10[2], r, g, b);
            }
        }
    }

    private static float[] blobPt(float cx, float cy, float cz, float rx, float ry, float rz, int i, int j, int seg, int rings, int seed,
                                  float lump) {
        float th = (float) (Math.PI * j / rings), ph = (float) (2 * Math.PI * (i % seg) / seg);
        float k = 1f + lump * (Hash.h(i % seg, j, seed) - 0.5f) * 2f * (j == 0 || j == rings ? 0f : 1f);
        float s = (float) Math.sin(th);
        return new float[] {cx + rx * k * s * (float) Math.cos(ph), cy + ry * k * (float) Math.cos(th), cz + rz * k * s * (float) Math.sin(ph)};
    }

    /**
     * A gabled roof over a rectangle: 2 slopes and 2 end triangles ({@code 6} triangles), ridge along the heading.
     * @param hx half length along the heading
     * @param hz half width
     */
    public void gable(float cx, float y0, float cz, float hx, float hz, float rise, float over, float yaw, float r, float g, float b,
                      float er, float eg, float eb) {
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        float lx = hx + over, lz = hz + over;
        float[] ax = {-lx, lx, lx, -lx}, az = {-lz, -lz, lz, lz};
        float[] wx = new float[4], wz = new float[4];
        for (int i = 0; i < 4; i++) {
            wx[i] = cx + ax[i] * c - az[i] * s;
            wz[i] = cz + ax[i] * s + az[i] * c;
        }
        float rx0 = cx - lx * c, rz0 = cz - lx * s, rx1 = cx + lx * c, rz1 = cz + lx * s;
        float top = y0 + rise;
        quad(wx[0], y0, wz[0], wx[1], y0, wz[1], rx1, top, rz1, rx0, top, rz0, r, g, b);
        quad(wx[3], y0, wz[3], rx0, top, rz0, rx1, top, rz1, wx[2], y0, wz[2], r, g, b);
        tri(wx[0], y0, wz[0], rx0, top, rz0, wx[3], y0, wz[3], er, eg, eb);
        tri(wx[1], y0, wz[1], wx[2], y0, wz[2], rx1, top, rz1, er, eg, eb);
    }

    /**
     * Copies a template in, moved and scaled, its colours multiplied.
     * @param t the template
     * @param x east
     * @param y up
     * @param z south
     * @param sx horizontal scale
     * @param sy vertical scale
     * @param tint colour multiplier
     */
    public void instance(MeshBuilder t, float x, float y, float z, float sx, float sy, float tint) {
        int need = (n + t.n) * STRIDE;
        if (need > v.length) v = Arrays.copyOf(v, Math.max(need, v.length * 2));
        for (int i = 0; i < t.n; i++) {
            int s = i * STRIDE, o = n * STRIDE;
            v[o] = x + t.v[s] * sx;
            v[o + 1] = y + t.v[s + 1] * sy;
            v[o + 2] = z + t.v[s + 2] * sx;
            v[o + 3] = t.v[s + 3] * tint;
            v[o + 4] = t.v[s + 4] * tint;
            v[o + 5] = t.v[s + 5] * tint;
            n++;
        }
    }

    /**
     * Appends another builder as it is.
     * @param o the other builder
     */
    public void append(MeshBuilder o) {
        instance(o, 0f, 0f, 0f, 1f, 1f, 1f);
    }
}
