package com.wiggleplay.app.games.fishing.dress;

/**
 * Where the trees stand. The data has no tree layer, so trees come from rules: density from the height above the lake and the slope, none on
 * water, beach, roads, trails, buildings, sand or near piers, a low-frequency noise for clearings, positions from a jittered grid with a hash
 * (identical on every run). Plain Java.
 */
public final class TreeRules {
    /** Candidate spacing of the jittered grid, metres. */
    public static final float GRID = 8f;
    /** Steepest slope with trees (38 degrees). */
    public static final float MAX_SLOPE = (float) Math.tan(Math.toRadians(38.0));
    /** Floats per tree in {@link #cell} output: x, y, z, scale, kind (0 pine, 1 aspen), tint. */
    public static final int F = 6;

    private final Ground g;

    /** @param g the land */
    public TreeRules(Ground g) {
        this.g = g;
    }

    /**
     * Tree density.
     * @param x east
     * @param z south
     * @return 0 (none) to 1 (full forest)
     */
    public float density(float x, float z) {
        float sd = g.shore(x, z);
        if (sd < 6f) return 0f;                                     // water, and the beach strip within 6 m of it
        float h = g.height(x, z);
        if (h < 0.3f) return 0f;
        int m = g.mask(x, z);
        if ((m & (Ground.WATER | Ground.ROAD | Ground.TRAIL | Ground.BUILDING | Ground.SAND | Ground.PIER | Ground.FALL)) != 0) return 0f;
        if (g.slope(x, z) > MAX_SLOPE) return 0f;
        if (g.pierDist(x, z) < 4f) return 0f;
        float d = h < 10f ? (h - 0.3f) / 9.7f : (h <= 400f ? 1f : Math.max(0f, 1f - (h - 400f) / 250f));
        if (h >= 650f) return 0f;
        float n = Hash.noise(x / 90f, z / 90f, 11);
        float clear = smooth(0.30f, 0.46f, n);                       // low noise = a meadow or clearing
        return d * clear;
    }

    private static float smooth(float a, float b, float x) {
        float t = Math.max(0f, Math.min(1f, (x - a) / (b - a)));
        return t * t * (3f - 2f * t);
    }

    /**
     * The trees of one square cell.
     * @param ox west edge of the cell
     * @param oz north edge of the cell
     * @param size cell size in metres (a multiple of {@link #GRID})
     * @param out receives {@link #F} floats per tree
     * @return the number of trees
     */
    public int cell(float ox, float oz, float size, float[] out) {
        int n = (int) (size / GRID), count = 0;
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                int gx = (int) Math.floor(ox / GRID) + i, gz = (int) Math.floor(oz / GRID) + j;
                float x = (gx + 0.5f + (Hash.h(gx, gz, 1) - 0.5f) * 0.75f) * GRID, z = (gz + 0.5f + (Hash.h(gx, gz, 2) - 0.5f) * 0.75f) * GRID;
                float d = density(x, z);
                if (d <= 0f || Hash.h(gx, gz, 3) >= d) continue;
                if ((count + 1) * F > out.length) return count;
                float y = g.height(x, z);
                boolean aspen = y < 250f && Hash.h(gx, gz, 4) < 0.2f;
                int o = count * F;
                out[o] = x;
                out[o + 1] = y;
                out[o + 2] = z;
                out[o + 3] = 0.75f + 0.65f * Hash.h(gx, gz, 5);
                out[o + 4] = aspen ? 1f : 0f;
                out[o + 5] = 0.88f + 0.24f * Hash.h(gx, gz, 6);
                count++;
            }
        }
        return count;
    }
}
