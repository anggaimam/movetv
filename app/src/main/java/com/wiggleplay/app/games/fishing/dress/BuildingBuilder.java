package com.wiggleplay.app.games.fishing.dress;

import com.wiggleplay.app.games.fishing.world.MiniJson;

import java.util.ArrayList;
import java.util.List;

/**
 * Townsite buildings from {@code buildings.json}: extruded footprints with a gabled roof when the footprint is nearly a rectangle (else a flat
 * roof), three wall palettes, two roof palettes, a few dark window quads (not beyond 400 m). Plain Java.
 */
public final class BuildingBuilder {
    /** Windows are drawn below this distance. */
    public static final float WINDOW_RANGE = 400f;
    /** Most windows on one building. */
    public static final int MAX_WINDOWS = 6;
    /** The data's heights carry the 1.5 x vertical exaggeration and the print scale; the wall height is this share of the real height. */
    private static final float HEIGHT_SHARE = 0.35f / 1.5f;

    private static final float[][] WALL = {{0.86f, 0.80f, 0.68f}, {0.55f, 0.38f, 0.26f}, {0.66f, 0.70f, 0.74f}};
    private static final float[][] ROOF = {{0.28f, 0.30f, 0.34f}, {0.50f, 0.24f, 0.16f}};

    /** One building. */
    public static final class Building {
        public int id;
        /** Footprint corners, x z pairs. */
        public float[] poly;
        public float baseY, height, area;
        /** Centre. */
        public float cx, cz;
    }

    /**
     * Parses {@code buildings.json}.
     * @param json the file text
     * @return the buildings
     */
    @SuppressWarnings("unchecked")
    public static List<Building> parse(String json) {
        List<Building> out = new ArrayList<>();
        if (json == null || json.length() < 2) return out;
        Object root = MiniJson.parse(json);
        if (!(root instanceof List)) return out;
        for (Object o : (List<Object>) root) {
            Object pl = MiniJson.get(o, "polygon");
            if (!(pl instanceof List)) continue;
            List<Object> ps = (List<Object>) pl;
            if (ps.size() < 3) continue;
            Building b = new Building();
            b.id = (int) MiniJson.num(o, "id", out.size());
            b.poly = new float[ps.size() * 2];
            for (int i = 0; i < ps.size(); i++) {
                List<Object> p = (List<Object>) ps.get(i);
                b.poly[i * 2] = ((Number) p.get(0)).floatValue();
                b.poly[i * 2 + 1] = ((Number) p.get(1)).floatValue();
                b.cx += b.poly[i * 2] / ps.size();
                b.cz += b.poly[i * 2 + 1] / ps.size();
            }
            b.baseY = (float) MiniJson.num(o, "baseY", 0);
            b.height = (float) MiniJson.num(o, "height", 8);
            b.area = (float) MiniJson.num(o, "area", 50);
            out.add(b);
        }
        return out;
    }

    /**
     * Wall height of a building.
     * @param b the building
     * @return metres, 3.2 to 8
     */
    public static float wallHeight(Building b) {
        return Math.max(3.2f, Math.min(8f, b.height * HEIGHT_SHARE));
    }

    /**
     * Builds one building.
     * @param b the building
     * @param g the land (the foundation reaches 1 m below the lowest corner)
     * @param windows true to add the window quads
     * @param out receives the triangles (appended)
     */
    public static void build(Building b, Ground g, boolean windows, MeshBuilder out) {
        int n = b.poly.length / 2;
        float low = 1e9f;
        for (int i = 0; i < n; i++) low = Math.min(low, g.height(b.poly[i * 2], b.poly[i * 2 + 1]));
        float y0 = low - 1f, top = low + wallHeight(b);
        float[] w = WALL[(int) (Hash.h(b.id, 1, 40) * 3f) % 3], rf = ROOF[(int) (Hash.h(b.id, 2, 41) * 2f) % 2];
        float tint = 0.92f + 0.16f * Hash.h(b.id, 3, 42);
        // the heading: the longest edge
        float bx = 1f, bz = 0f, best = 0f;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float dx = b.poly[j * 2] - b.poly[i * 2], dz = b.poly[j * 2 + 1] - b.poly[i * 2 + 1], l = dx * dx + dz * dz;
            if (l > best) {
                best = l;
                bx = dx;
                bz = dz;
            }
        }
        float bl = (float) Math.sqrt(best);
        bx /= bl;
        bz /= bl;
        float minA = 1e9f, maxA = -1e9f, minP = 1e9f, maxP = -1e9f;
        for (int i = 0; i < n; i++) {
            float a = (b.poly[i * 2] - b.cx) * bx + (b.poly[i * 2 + 1] - b.cz) * bz, p = -(b.poly[i * 2] - b.cx) * bz + (b.poly[i * 2 + 1] - b.cz) * bx;
            minA = Math.min(minA, a);
            maxA = Math.max(maxA, a);
            minP = Math.min(minP, p);
            maxP = Math.max(maxP, p);
        }
        float obb = (maxA - minA) * (maxP - minP);
        boolean gable = obb > 1f && b.area / obb >= 0.7f && n <= 6;
        float signed = 0f;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            signed += b.poly[i * 2] * b.poly[j * 2 + 1] - b.poly[j * 2] * b.poly[i * 2 + 1];
        }
        float side = signed > 0f ? 1f : -1f;
        int win = 0, maxWin = windows ? MAX_WINDOWS : 0;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            float ax = b.poly[i * 2], az = b.poly[i * 2 + 1], cx = b.poly[j * 2], cz = b.poly[j * 2 + 1];
            out.quad(ax, y0, az, cx, y0, cz, cx, top, cz, ax, top, az, w[0] * tint, w[1] * tint, w[2] * tint);
            float dx = cx - ax, dz = cz - az, l = (float) Math.sqrt(dx * dx + dz * dz);
            if (win < maxWin && l > 4.5f) {
                float ox = dz / l * side * 0.04f, oz = -dx / l * side * 0.04f;
                int cnt = Math.min(2, (int) (l / 4.5f));
                for (int k = 0; k < cnt && win < maxWin; k++, win++) {
                    float t = (k + 1f) / (cnt + 1f), wx = ax + dx * t, wz = az + dz * t, hw = 0.45f / l;
                    float wy0 = low + 1.0f, wy1 = wy0 + 1.3f;
                    out.flat(wx - dx * hw + ox, wy0, wz - dz * hw + oz, wx + dx * hw + ox, wy0, wz + dz * hw + oz, wx + dx * hw + ox, wy1, wz + dz * hw + oz, 0.12f, 0.14f, 0.18f);
                    out.flat(wx - dx * hw + ox, wy0, wz - dz * hw + oz, wx + dx * hw + ox, wy1, wz + dz * hw + oz, wx - dx * hw + ox, wy1, wz - dz * hw + oz, 0.12f, 0.14f, 0.18f);
                }
            }
        }
        if (gable) {
            float mA = (minA + maxA) / 2f, mP = (minP + maxP) / 2f;
            float cx = b.cx + bx * mA - bz * mP, cz = b.cz + bz * mA + bx * mP;
            float rise = Math.max(1.5f, Math.min(4f, (maxP - minP) * 0.35f));
            out.gable(cx, top, cz, (maxA - minA) / 2f, (maxP - minP) / 2f, rise, 0.4f, (float) Math.atan2(bz, bx),
                    rf[0] * tint, rf[1] * tint, rf[2] * tint, w[0] * tint, w[1] * tint, w[2] * tint);
        } else {
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                out.tri(b.cx, top + 0.1f, b.cz, b.poly[j * 2], top, b.poly[j * 2 + 1], b.poly[i * 2], top, b.poly[i * 2 + 1], rf[0], rf[1], rf[2]);
                out.tri(b.cx, top + 0.1f, b.cz, b.poly[i * 2], top, b.poly[i * 2 + 1], b.poly[j * 2], top, b.poly[j * 2 + 1], rf[0], rf[1], rf[2]);
            }
        }
    }
}
