package com.wiggleplay.app.gl.fishing;

import com.wiggleplay.app.gl.MeshData;
import com.wiggleplay.app.gl.PaletteSwatches;

/**
 * The fish meshes of the asset pack have no eyes, so each one gets two here when it is loaded: a pale ball with a dark pupil on the
 * side of the head (cartoon sized), painted with the {@code fish_eye} ramp. Plain Java.
 */
final class FishEyes {
    private FishEyes() { }

    /** Swatch of the {@code fish_eye} ramp (dark pupil, light white). */
    static final int SWATCH = 19;

    /**
     * @param d a fish mesh (nose towards +z, one or more parts; the first part is the body)
     * @param pal the palette (for the uv of the ramp)
     * @param bigEye scale of the eye (1 normal, 1.35 for the walleye)
     * @return the same mesh with eyes added to the first part, or {@code d} when it is too small to read
     */
    static MeshData add(MeshData d, PaletteSwatches pal, float bigEye) {
        if (d.parts.length == 0) return d;
        MeshData.Part body = d.parts[0];
        int n = body.vertexCount, S = MeshData.FLOATS_PER_VERTEX;
        float zlo = 1e9f, zhi = -1e9f;
        for (int i = 0; i < n; i++) {
            zlo = Math.min(zlo, body.vertices[i * S + 2]);
            zhi = Math.max(zhi, body.vertices[i * S + 2]);
        }
        float len = zhi - zlo;
        if (len < 0.05f) return d;
        float ez = zhi - 0.17f * len;
        float top = -1e9f, bot = 1e9f;
        for (int i = 0; i < n; i++) {
            if (Math.abs(body.vertices[i * S + 2] - ez) > 0.03f * len) continue;
            top = Math.max(top, body.vertices[i * S + 1]);
            bot = Math.min(bot, body.vertices[i * S + 1]);
        }
        if (top < bot) return d;
        float ey = top - 0.38f * (top - bot), w = 0f;
        for (int i = 0; i < n; i++) {
            if (Math.abs(body.vertices[i * S + 2] - ez) > 0.03f * len || Math.abs(body.vertices[i * S + 1] - ey) > 0.15f * (top - bot)) continue;
            w = Math.max(w, Math.abs(body.vertices[i * S]));
        }
        if (w <= 0f) return d;
        float r = 0.045f * len * bigEye;
        r = Math.min(r, 0.7f * (top - bot) * 0.25f + 0.01f);
        float uW = pal.uRamp(SWATCH, 1f), uD = pal.uRamp(SWATCH, 0f), v = pal.v(SWATCH);
        // two balls per side: white, then a smaller dark one pushed outwards
        int per = 8 * 3;    // octahedron-ish: 8 triangles, 3 vertices each (flat normals)
        float[] ev = new float[4 * per * S];
        short[] ei = new short[4 * per];
        int o = 0;
        for (int side = -1; side <= 1; side += 2) {
            float cx = side * (w * 0.93f);
            o = ball(ev, ei, o, cx, ey, ez, r, side, uW, v);
            o = ball(ev, ei, o, cx + side * r * 0.45f, ey + r * 0.05f, ez + r * 0.12f, r * 0.62f, side, uD, v);
        }
        float[] nv = java.util.Arrays.copyOf(body.vertices, (n + o) * S);
        System.arraycopy(ev, 0, nv, n * S, o * S);
        short[] ni = java.util.Arrays.copyOf(body.indices, body.indices.length + o);
        for (int i = 0; i < o; i++) ni[body.indices.length + i] = (short) (n + i);
        MeshData.Part p = new MeshData.Part(body.name, body.parent, body.translation, body.rotation, body.scale, nv, ni, n + o);
        MeshData.Part[] parts = d.parts.clone();
        parts[0] = p;
        return new MeshData(d.doubleSided, parts);
    }

    /** A flattened octahedron (flat shaded). @return the new vertex count in {@code ev} */
    private static int ball(float[] ev, short[] ei, int o, float cx, float cy, float cz, float r, int side, float u, float v) {
        float[][] c = {{side * r * 0.7f, 0, 0}, {-side * r * 0.2f, 0, 0}, {0, r, 0}, {0, -r, 0}, {0, 0, r}, {0, 0, -r}};
        int[][] t = {{0, 2, 4}, {0, 4, 3}, {0, 3, 5}, {0, 5, 2}, {1, 4, 2}, {1, 3, 4}, {1, 5, 3}, {1, 2, 5}};
        int S = MeshData.FLOATS_PER_VERTEX;
        for (int[] tri : t) {
            float[] a = c[tri[0]], b = c[tri[1]], d = c[tri[2]];
            float ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2], wx = d[0] - a[0], wy = d[1] - a[1], wz = d[2] - a[2];
            float nx = uy * wz - uz * wy, ny = uz * wx - ux * wz, nz = ux * wy - uy * wx;
            float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            nx /= l;
            ny /= l;
            nz /= l;
            float mx = (a[0] + b[0] + d[0]) / 3f, my = (a[1] + b[1] + d[1]) / 3f, mz = (a[2] + b[2] + d[2]) / 3f;
            boolean flip = nx * mx + ny * my + nz * mz < 0f;   // keep the winding pointing out of the ball
            if (flip) {
                nx = -nx;
                ny = -ny;
                nz = -nz;
            }
            float[][] order = flip ? new float[][] {a, d, b} : new float[][] {a, b, d};
            for (float[] q : order) {
                int k = o * S;
                ev[k] = cx + q[0];
                ev[k + 1] = cy + q[1];
                ev[k + 2] = cz + q[2];
                ev[k + 3] = nx;
                ev[k + 4] = ny;
                ev[k + 5] = nz;
                ev[k + 6] = u;
                ev[k + 7] = v;
                ei[o] = (short) o;
                o++;
            }
        }
        return o;
    }
}
