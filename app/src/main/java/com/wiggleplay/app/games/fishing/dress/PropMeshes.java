package com.wiggleplay.app.games.fishing.dress;

/**
 * The procedural trees and shore props, each built once as a template (1 unit = 1 m, the base at y = 0, the trunk at the origin).
 * Triangle counts: pine {@code ~350 / ~44 / 8} (the ticket asked for 350 / 60 / 8), aspen {@code ~108 / 24 / 8}, rocks 36 / 120 / 252,
 * reed clump 24, log 18, grass tuft 6.
 */
public final class PropMeshes {
    private PropMeshes() { }

    /** Pine heights are scaled from this (metres). */
    public static final float PINE_H = 11f, ASPEN_H = 9f;

    /** Pine LOD0, LOD1, LOD2; aspen LOD0..2. */
    public static final MeshBuilder[] PINE = new MeshBuilder[3], ASPEN = new MeshBuilder[3];
    /** Rocks small, medium, large. */
    public static final MeshBuilder[] ROCK = new MeshBuilder[3];
    /** Reeds, driftwood log, grass tuft. */
    public static final MeshBuilder REED, LOG, TUFT;

    static {
        PINE[0] = pine(7, 24, true);
        PINE[1] = pine(6, 6, false);
        PINE[2] = pine(1, 4, false);
        ASPEN[0] = aspen(8, 6, 12);
        ASPEN[1] = aspen(6, 3, 6);
        ASPEN[2] = aspen(4, 2, 4);
        ROCK[0] = rock(6, 4, 1);
        ROCK[1] = rock(10, 7, 2);
        ROCK[2] = rock(14, 10, 3);
        REED = reed();
        LOG = log();
        TUFT = tuft();
    }

    private static MeshBuilder pine(int tiers, int sides, boolean under) {
        MeshBuilder m = new MeshBuilder();
        if (tiers == 1) {
            // LOD2: a four sided cone on a four sided trunk stub: 8 triangles
            m.tube(0f, 0f, 0f, 0.35f, 0.25f, 1.6f, 2, false, 0.30f, 0.20f, 0.12f);
            m.cone(0f, 1.2f, 0f, 2.1f, PINE_H - 1.2f, 4, false, 0.11f, 0.32f, 0.15f);
            return m;
        }
        m.tube(0f, 0f, 0f, 0.38f, 0.22f, PINE_H * 0.35f, tiers >= 6 ? 8 : 4, false, 0.30f, 0.20f, 0.12f);
        for (int t = 0; t < tiers; t++) {
            float f = t / (float) tiers;
            float y0 = PINE_H * (0.12f + 0.62f * f);
            float rad = 2.5f * (1f - f * 0.82f);
            float h = PINE_H * (0.30f - 0.08f * f);
            float k = 0.10f + 0.07f * f;
            m.cone(0f, y0, 0f, rad, h, sides, under, k, 0.30f + 0.12f * f, 0.13f + 0.04f * f);
        }
        return m;
    }

    private static MeshBuilder aspen(int seg, int rings, int trunkQuads) {
        MeshBuilder m = new MeshBuilder();
        m.tube(0f, 0f, 0f, 0.22f, 0.15f, ASPEN_H * 0.55f, Math.max(3, Math.min(6, trunkQuads / 2)), false, 0.80f, 0.78f, 0.70f);
        m.blob(0f, ASPEN_H * 0.68f, 0f, 2.2f, 2.9f, 2.2f, seg, rings, 7, 0.12f, 0.42f, 0.62f, 0.22f);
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
