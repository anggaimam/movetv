package com.wiggleplay.app.games.fishing.dress;

import com.wiggleplay.app.games.fishing.world.MiniJson;

import java.util.ArrayList;
import java.util.List;

/** One pier of {@code piers.json}: a polyline deck. */
public final class Pier {
    /** Deck centre line, x z pairs. */
    public final float[] pts;
    /** Deck height above the lake and width, metres. */
    public final float deckY, width;

    Pier(float[] pts, float deckY, float width) {
        this.pts = pts;
        this.deckY = deckY;
        this.width = width;
    }

    /**
     * Parses {@code piers.json}.
     * @param json the file text (null or empty gives no piers)
     * @return the piers
     */
    @SuppressWarnings("unchecked")
    public static List<Pier> parse(String json) {
        List<Pier> out = new ArrayList<>();
        if (json == null || json.length() < 2) return out;
        Object root = MiniJson.parse(json);
        if (!(root instanceof List)) return out;
        for (Object o : (List<Object>) root) {
            Object pl = MiniJson.get(o, "polyline");
            if (!(pl instanceof List)) continue;
            List<Object> ps = (List<Object>) pl;
            float[] a = new float[ps.size() * 2];
            for (int i = 0; i < ps.size(); i++) {
                List<Object> p = (List<Object>) ps.get(i);
                a[i * 2] = ((Number) p.get(0)).floatValue();
                a[i * 2 + 1] = ((Number) p.get(1)).floatValue();
            }
            if (a.length >= 4) out.add(new Pier(a, (float) MiniJson.num(o, "deckY", 0.9), (float) MiniJson.num(o, "width", 2.5)));
        }
        return out;
    }

    /**
     * @param x east
     * @param z south
     * @return distance from the point to the deck centre line
     */
    public float distance(float x, float z) {
        float best = 1e9f;
        for (int i = 0; i + 3 < pts.length; i += 2) {
            float ax = pts[i], az = pts[i + 1], bx = pts[i + 2], bz = pts[i + 3];
            float dx = bx - ax, dz = bz - az, l2 = dx * dx + dz * dz;
            float t = l2 < 1e-6f ? 0f : Math.max(0f, Math.min(1f, ((x - ax) * dx + (z - az) * dz) / l2));
            float px = ax + dx * t - x, pz = az + dz * t - z;
            best = Math.min(best, (float) Math.sqrt(px * px + pz * pz));
        }
        return best;
    }
}
