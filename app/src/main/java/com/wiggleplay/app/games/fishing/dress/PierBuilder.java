package com.wiggleplay.app.games.fishing.dress;

/** Builds a pier: planked deck, posts every 3 m down to 2 m below the water, a rail on one side and a tie-up cleat at the end. Plain Java. */
public final class PierBuilder {
    private PierBuilder() { }

    /**
     * @param p the pier
     * @param out receives the triangles (appended)
     */
    public static void build(Pier p, MeshBuilder out) {
        float y = p.deckY, hw = p.width / 2f;
        for (int s = 0; s + 3 < p.pts.length; s += 2) {
            float ax = p.pts[s], az = p.pts[s + 1], bx = p.pts[s + 2], bz = p.pts[s + 3];
            float dx = bx - ax, dz = bz - az, len = (float) Math.sqrt(dx * dx + dz * dz);
            if (len < 0.5f) continue;
            float ux = dx / len, uz = dz / len, yaw = (float) Math.atan2(uz, ux);
            int planks = Math.max(1, (int) Math.ceil(len / 0.9f));
            float pl = len / planks;
            for (int i = 0; i < planks; i++) {
                float t = (i + 0.5f) * pl;
                float k = 0.78f + 0.2f * Hash.h(i, s, 61);
                out.boxYaw(ax + ux * t, y - 0.12f, az + uz * t, pl / 2f - 0.02f, 0.12f, hw, yaw, 0.60f * k, 0.46f * k, 0.30f * k);
            }
            int posts = (int) (len / 3f) + 1;
            for (int i = 0; i <= posts; i++) {
                float t = Math.min(len, i * 3f);
                float px = ax + ux * t, pz = az + uz * t;
                for (int sd = -1; sd <= 1; sd += 2) {
                    float qx = px - uz * hw * sd, qz = pz + ux * hw * sd;
                    boolean rail = sd > 0;
                    out.box(qx - 0.1f, -2f, qz - 0.1f, qx + 0.1f, y + (rail ? 0.95f : 0.15f), qz + 0.1f, 0.38f, 0.30f, 0.22f);
                }
            }
            out.boxYaw((ax + bx) / 2f - uz * hw, y + 0.85f, (az + bz) / 2f + ux * hw, len / 2f, 0.07f, 0.04f, yaw, 0.50f, 0.40f, 0.30f);
            if (s + 4 >= p.pts.length) {
                out.boxYaw(bx - ux * 0.5f, y, bz - uz * 0.5f, 0.22f, 0.14f, 0.07f, yaw, 0.25f, 0.25f, 0.28f);   // cleat
            }
        }
    }
}
