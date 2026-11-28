package com.wiggleplay.app.games.fishing.world;

/**
 * Coarse 32 m water/land cells of the play square, for the chart and quick queries. Yaw convention of the whole package:
 * heading (sin yaw, cos yaw) in (x, z), so yaw 0 looks along +z (south) and yaw 90 degrees along +x (east).
 */
public final class LakeMap {
    /** Cell size, metres. */
    public static final float CELL = 32f;
    private final WorldData wd;
    private final int n;
    private final float origin;
    private final boolean[] water;

    /**
     * Builds the map.
     * @param wd the world
     */
    public LakeMap(WorldData wd) {
        this.wd = wd;
        float half = wd.gridHalf();
        n = (int) Math.ceil(2f * half / CELL);
        origin = -n * CELL / 2f;
        water = new boolean[n * n];
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) water[j * n + i] = wd.isWater(origin + (i + 0.5f) * CELL, origin + (j + 0.5f) * CELL);
        }
    }

    /** @return cells per side */
    public int size() {
        return n;
    }

    /**
     * Whether a cell is water.
     * @param i column
     * @param j row
     * @return true for water; false outside
     */
    public boolean waterCell(int i, int j) {
        return i >= 0 && j >= 0 && i < n && j < n && water[j * n + i];
    }

    /** @return the centre x of column i */
    public float cellX(int i) {
        return origin + (i + 0.5f) * CELL;
    }

    /** @return the centre z of row j */
    public float cellZ(int j) {
        return origin + (j + 0.5f) * CELL;
    }

    /**
     * The nearest water cell to a point, found by searching square rings.
     * @param x east
     * @param z south
     * @param out receives the cell centre x and z (length at least 2)
     * @return false when the map has no water
     */
    public boolean nearestWaterCell(float x, float z, float[] out) {
        int ci = (int) Math.floor((x - origin) / CELL), cj = (int) Math.floor((z - origin) / CELL);
        float best = Float.MAX_VALUE;
        boolean found = false;
        for (int r = 0; r <= n; r++) {
            if (found && (r - 1) * CELL > Math.sqrt(best)) break;
            for (int dj = -r; dj <= r; dj++) {
                for (int di = -r; di <= r; di++) {
                    if (Math.max(Math.abs(di), Math.abs(dj)) != r) continue;
                    int i = ci + di, j = cj + dj;
                    if (!waterCell(i, j)) continue;
                    float cx = cellX(i), cz = cellZ(j), d = (cx - x) * (cx - x) + (cz - z) * (cz - z);
                    if (d < best) {
                        best = d;
                        out[0] = cx;
                        out[1] = cz;
                        found = true;
                    }
                }
            }
        }
        return found;
    }

    /**
     * Whether the straight line crosses land (steps of 2 m on the shore distance).
     * @return true when some sample has shoreDist &gt;= 0
     */
    public boolean rayHitsLand(float x0, float z0, float x1, float z1) {
        float dx = x1 - x0, dz = z1 - z0, len = (float) Math.sqrt(dx * dx + dz * dz);
        int steps = Math.max(1, (int) Math.ceil(len / 2f));
        for (int s = 0; s <= steps; s++) {
            float t = (float) s / steps;
            if (wd.shoreDist(x0 + dx * t, z0 + dz * t) >= 0f) return true;
        }
        return false;
    }

    /**
     * Whether the way ahead is open water.
     * @param yaw heading, radians (see the class comment)
     * @param distance metres to look
     * @return true when the line to that distance does not touch land
     */
    public boolean openWaterAhead(float x, float z, float yaw, float distance) {
        return !rayHitsLand(x, z, x + (float) Math.sin(yaw) * distance, z + (float) Math.cos(yaw) * distance);
    }
}
