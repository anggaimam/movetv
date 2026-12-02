package com.wiggleplay.app.games.fishing.dress;

/**
 * The procedural trees and shore props, each built once as a template (1 unit = 1 m, the base at y = 0, the trunk at the origin).
 * Triangle counts (see the tests): conifer about 130 / 40 / 20, aspen about 170 / 50 / 24, poplar about 100 / 36 / 24, rocks 36 / 120 / 252,
 * reed clump 24, log 18, grass tuft 6. Every trunk starts 0.6 m below its base.
 */
public final class PropMeshes {
    private PropMeshes() { }

    /** Template heights (metres); a tree is scaled from these. */
    public static final float PINE_H = 11f, ASPEN_H = 9f, POPLAR_H = 14f;

    /** Conifer (Douglas fir and pine of the slopes), aspen and cottonwood (the valley and the lower slopes): levels 0..2. */
    public static final MeshBuilder[] PINE = new MeshBuilder[3], ASPEN = new MeshBuilder[3], POPLAR = new MeshBuilder[3], SHRUB = new MeshBuilder[3];
    /** The same trees with every variant: {@code [level][variant]}; the variant is picked from a tree's tint. */
    public static final MeshBuilder[][] PINE_V = new MeshBuilder[3][], ASPEN_V = new MeshBuilder[3][], POPLAR_V = new MeshBuilder[3][], SHRUB_V = new MeshBuilder[3][];
    /** Rocks small, medium, large. */
    public static final MeshBuilder[] ROCK = new MeshBuilder[3];
    /** Reeds, driftwood log, grass tuft. */
    public static final MeshBuilder REED, LOG, TUFT;

    static {
        loadTrees("con", PINE_V, PINE);
        loadTrees("asp", ASPEN_V, ASPEN);
        loadTrees("cot", POPLAR_V, POPLAR);
        loadTrees("shr", SHRUB_V, SHRUB);
        ROCK[0] = rock(6, 4, 1);
        ROCK[1] = rock(10, 7, 2);
        ROCK[2] = rock(14, 10, 3);
        REED = reed();
        LOG = log();
        TUFT = tuft();
    }

    /** Reads the converted pack models of a species (see {@link TreeData}) for the three levels. */
    private static void loadTrees(String sp, MeshBuilder[][] all, MeshBuilder[] first) {
        for (int l = 0; l < 3; l++) {
            java.util.List<MeshBuilder> v = new java.util.ArrayList<>();
            for (int k = 0; k < 8; k++) {
                String d = TreeData.DATA.get(sp + "_L" + l + "_" + k);
                if (d == null) break;
                v.add(decode(d));
            }
            all[l] = v.toArray(new MeshBuilder[0]);
            first[l] = all[l][0];
        }
    }

    private static MeshBuilder decode(String b64) {
        java.nio.ByteBuffer bb = java.nio.ByteBuffer.wrap(base64(b64)).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        int n = bb.getShort() & 0xFFFF;
        MeshBuilder m = new MeshBuilder();
        float[] p = new float[9];
        for (int t = 0; t < n; t++) {
            for (int i = 0; i < 9; i++) p[i] = bb.getShort() / 512f;
            float r = (bb.get() & 255) / 255f, g = (bb.get() & 255) / 255f, b = (bb.get() & 255) / 255f;
            m.flat(p[0], p[1], p[2], p[3], p[4], p[5], p[6], p[7], p[8], r, g, b);
        }
        return m;
    }

    private static byte[] base64(String s) {
        int pad = s.endsWith("==") ? 2 : (s.endsWith("=") ? 1 : 0);
        byte[] out = new byte[s.length() / 4 * 3 - pad];
        int acc = 0, bits = 0, o = 0;
        for (int i = 0; i < s.length() && o < out.length; i++) {
            char c = s.charAt(i);
            int v = c >= 'A' && c <= 'Z' ? c - 'A' : c >= 'a' && c <= 'z' ? c - 'a' + 26 : c >= '0' && c <= '9' ? c - '0' + 52 : c == '+' ? 62 : c == '/' ? 63 : -1;
            if (v < 0) continue;
            acc = (acc << 6) | v;
            bits += 6;
            if (bits >= 8) {
                bits -= 8;
                out[o++] = (byte) (acc >> bits);
                acc &= (1 << bits) - 1;
            }
        }
        return out;
    }

    /** Picks the variant of a tree from its tint (0.88 .. 1.12). */
    static MeshBuilder variant(MeshBuilder[][] all, int lod, float tint) {
        MeshBuilder[] v = all[lod];
        int i = (int) ((tint - 0.88f) / 0.24f * 997f) % v.length;
        return v[Math.max(0, i)];
    }

    /** (unused now) A narrow conifer: irregular tiers of cones on a trunk that starts 0.6 m below the ground (so a tree never floats on a coarse terrain mesh). */
    private static MeshBuilder conifer(int tiers, int sides, boolean under) {
        MeshBuilder m = new MeshBuilder();
        m.tube(0f, -0.6f, 0f, 0.36f, 0.2f, PINE_H * 0.3f + 0.6f, tiers >= 5 ? 6 : 4, false, 0.30f, 0.20f, 0.12f);
        for (int t = 0; t < tiers; t++) {
            float f = t / (float) tiers;
            float y0 = PINE_H * (0.10f + 0.60f * f);
            float rad = 2.1f * (1f - f * 0.78f) * (0.92f + 0.16f * Hash.h(t, tiers, 21));
            float h = PINE_H * (tiers >= 4 ? 0.30f : 0.42f - 0.08f * f);
            float k = 0.10f + 0.07f * f;
            m.cone(0f, y0, 0f, rad, h, sides, under, k, 0.28f + 0.12f * f, 0.13f + 0.04f * f);
        }
        return m;
    }

    /** Aspen: a white trunk and a rounded crown made of a large and a small lump. */
    private static MeshBuilder aspen(int seg, int rings, boolean two) {
        MeshBuilder m = new MeshBuilder();
        m.tube(0f, -0.6f, 0f, 0.2f, 0.13f, ASPEN_H * 0.55f + 0.6f, 4, false, 0.82f, 0.80f, 0.72f);
        m.blob(0f, ASPEN_H * 0.66f, 0f, 2.3f, 2.7f, 2.3f, seg, rings, 7, 0.12f, 0.42f, 0.62f, 0.20f);
        if (two) m.blob(0.7f, ASPEN_H * 0.92f, -0.4f, 1.3f, 1.4f, 1.3f, 7, 4, 8, 0.12f, 0.50f, 0.68f, 0.24f);
        return m;
    }

    /** Cottonwood or poplar: tall, a darker oval crown. */
    private static MeshBuilder poplar(int seg, int rings) {
        MeshBuilder m = new MeshBuilder();
        m.tube(0f, -0.6f, 0f, 0.3f, 0.16f, POPLAR_H * 0.5f + 0.6f, 5, false, 0.36f, 0.30f, 0.22f);
        m.blob(0f, POPLAR_H * 0.68f, 0f, 2.4f, 4.6f, 2.4f, seg, rings, 13, 0.10f, 0.30f, 0.50f, 0.18f);
        return m;
    }

    private static MeshBuilder rock(int seg, int rings, int salt) {
        MeshBuilder m = new MeshBuilder();
        m.blob(0f, 0.2f, 0f, 0.5f, 0.38f, 0.45f, seg, rings, 30 + salt, 0.22f, 0.50f, 0.49f, 0.46f);
        return m;
    }

    private static MeshBuilder reed() {
        MeshBuilder m = new MeshBuilder();
        for (int i = 0; i < 8; i++) {
            float a = i * 0.785f + 0.3f, r = 0.15f + 0.1f * (i % 3), lean = 0.25f + 0.1f * (i % 2);
            float x = (float) Math.cos(a) * r, z = (float) Math.sin(a) * r;
            float hgt = 1.0f + 0.45f * (i % 4) / 3f;
            float tx = x + (float) Math.cos(a) * lean, tz = z + (float) Math.sin(a) * lean;
            float px = -(float) Math.sin(a) * 0.05f, pz = (float) Math.cos(a) * 0.05f;
            m.tri(x - px, 0f, z - pz, x + px, 0f, z + pz, tx, hgt, tz, 0.36f, 0.50f, 0.20f);
            m.tri(x + px, 0f, z + pz, x - px, 0f, z - pz, tx, hgt, tz, 0.30f, 0.44f, 0.16f);
            m.tri(x - px, 0.5f, z - pz, x + px, 0.5f, z + pz, tx + px, hgt + 0.1f, tz + pz, 0.50f, 0.42f, 0.22f);
        }
        return m;
    }

    private static MeshBuilder log() {
        MeshBuilder m = new MeshBuilder();
        m.tube(0f, 0f, 0f, 0.18f, 0.18f, 3.2f, 8, true, 0.46f, 0.38f, 0.30f);
        // lay it on its side: swap y and x by rotating the vertices
        MeshBuilder o = new MeshBuilder();
        float[] a = m.toArray();
        for (int i = 0; i < a.length; i += 18) {
            o.flat(a[i + 1], a[i], a[i + 2], a[i + 7], a[i + 6], a[i + 8], a[i + 13], a[i + 12], a[i + 14], a[i + 3], a[i + 4], a[i + 5]);
        }
        return o;
    }

    private static MeshBuilder tuft() {
        MeshBuilder m = new MeshBuilder();
        m.tri(-0.25f, 0f, 0f, 0.25f, 0f, 0f, 0.05f, 0.55f, 0f, 0.38f, 0.52f, 0.20f);
        m.tri(0f, 0f, -0.25f, 0f, 0f, 0.25f, 0f, 0.45f, 0.04f, 0.34f, 0.48f, 0.18f);
        m.tri(-0.15f, 0f, -0.15f, 0.15f, 0f, 0.15f, -0.05f, 0.4f, 0.05f, 0.40f, 0.55f, 0.22f);
        return m;
    }
}
