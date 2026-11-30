package com.wiggleplay.app.gl.fishing;

import com.wiggleplay.app.games.fishing.world.WorldData;

/**
 * The chunk grid of the terrain and the choice of the level of detail per chunk. Chunks are 64 m squares; the grid covers the whole
 * play square (47 x 47 chunks for the 1,500 m radius; the ticket's 24 x 24 would only cover a quarter of the lake). Levels 0..4 have
 * 2, 4, 8, 16 and 32 m cells.
 *
 * <p>Rules: base level by the distance to the chunk (150/300/600/1000 m, times a budget scale); a chunk with shore within 60 m is at
 * least one level finer and never coarser than level 2 within 500 m; a chunk entirely more than 120 m inland is never finer than
 * level 2; 15% hysteresis on the base level; neighbours never differ by more than one level (the coarser one is refined). Plain
 * Java, no allocation per update.
 */
public final class ChunkLod {
    /** Chunk size, metres. */
    public static final float CHUNK = 64f;
    /** Cell size per level, metres. */
    public static final float[] CELL = {2f, 4f, 8f, 16f, 32f};
    /** Number of levels. */
    public static final int LEVELS = 5;
    private static final float[] LIMIT = {150f, 300f, 600f, 1000f};
    private static final float HYST = 0.15f;

    /** Chunks per side. */
    public final int n;
    /** West / north edge of the grid. */
    public final float origin;
    private final boolean[] nearShore, inland, inPlay;
    private final float[] minH, maxH;
    private final boolean[] deep;
    private final byte[] level;
    private final byte[] baseLv;

    /**
     * Samples the world once for the shore flags and height ranges.
     * @param wd the world
     */
    public ChunkLod(WorldData wd) {
        n = (int) Math.ceil(2f * WorldData.PLAY_R / CHUNK);
        origin = -n * CHUNK / 2f;
        int total = n * n;
        nearShore = new boolean[total];
        inland = new boolean[total];
        inPlay = new boolean[total];
        deep = new boolean[total];
        minH = new float[total];
        maxH = new float[total];
        level = new byte[total];
        baseLv = new byte[total];
        java.util.Arrays.fill(baseLv, (byte) -1);
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                float x0 = chunkX(i), z0 = chunkZ(j);
                boolean near = false, all120 = true;
                float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
                for (int b = 0; b <= 8; b++) {
                    for (int a = 0; a <= 8; a++) {
                        float x = x0 + a * CHUNK / 8f, z = z0 + b * CHUNK / 8f;
                        float s = wd.shoreDist(x, z);
                        if (Math.abs(s) < 60f) near = true;
                        if (s <= 120f) all120 = false;
                        float h = wd.heightAt(x, z);
                        if (h < lo) lo = h;
                        if (h > hi) hi = h;
                    }
                }
                int k = j * n + i;
                nearShore[k] = near;
                inland[k] = all120;
                minH[k] = lo - ChunkBuilder.SKIRT;
                deep[k] = hi < -8f;      // the whole bed is more than 8 m down: the water (95% opaque from 6 m) hides it, so it is never drawn
                maxH[k] = hi + 2f;      // between the 8 m samples a peak can be slightly higher
                // the chunk is drawn when any part lies inside the play circle
                float dx = Math.max(Math.max(x0, -(x0 + CHUNK)), 0f), dz = Math.max(Math.max(z0, -(z0 + CHUNK)), 0f);
                inPlay[k] = dx * dx + dz * dz <= WorldData.PLAY_R * WorldData.PLAY_R;
                level[k] = 4;
            }
        }
    }

    /** @return the west edge of column ci */
    public float chunkX(int ci) {
        return origin + ci * CHUNK;
    }

    /** @return the north edge of row cj */
    public float chunkZ(int cj) {
        return origin + cj * CHUNK;
    }

    /** @return whether any part of the chunk is inside the play circle */
    public boolean inPlay(int ci, int cj) {
        return inPlay[cj * n + ci];
    }

    /** @return the lowest point of the chunk including the skirt */
    public float minY(int ci, int cj) {
        return minH[cj * n + ci];
    }

    /** @return the highest point of the chunk */
    public float maxY(int ci, int cj) {
        return maxH[cj * n + ci];
    }

    /** @return whether the chunk has shore (|distance| below 60 m) */
    public boolean nearShore(int ci, int cj) {
        return nearShore[cj * n + ci];
    }

    /** @return whether the whole chunk is more than 120 m inland */
    public boolean inland(int ci, int cj) {
        return inland[cj * n + ci];
    }

    /** @return the level chosen by the last {@link #update} */
    public int level(int ci, int cj) {
        return level[cj * n + ci];
    }

    /**
     * Distance from a point to the nearest point of a chunk (on the ground plane).
     * @return metres
     */
    public float distance(int ci, int cj, float camX, float camZ) {
        float x0 = chunkX(ci), z0 = chunkZ(cj);
        float dx = Math.max(Math.max(x0 - camX, camX - (x0 + CHUNK)), 0f), dz = Math.max(Math.max(z0 - camZ, camZ - (z0 + CHUNK)), 0f);
        return (float) Math.sqrt(dx * dx + dz * dz);
    }

    private int baseLevel(float d, float scale, int current) {
        int base;
        if (current < 0) {
            base = 0;
            while (base < 4 && d >= LIMIT[base] * scale) base++;
        } else {
            base = current;
            while (base > 0 && d < LIMIT[base - 1] * scale * (1f - HYST)) base--;
            while (base < 4 && d > LIMIT[base] * scale * (1f + HYST)) base++;
        }
        return base;
    }

    private int withBonuses(int k, float d, int base, float scale) {
        int lv = base;
        if (nearShore[k] && d < LIMIT[2] * scale) {      // the shore bonus is for the shores you can see detail on, not for the far lake
            lv = Math.max(0, lv - 1);
            if (d < 500f) lv = Math.min(lv, 2);
        }
        if (inland[k]) lv = Math.max(lv, 2);
        return lv;
    }

    /**
     * The level of one chunk before the neighbour correction, without hysteresis.
     * @param ci column
     * @param cj row
     * @param camX camera east
     * @param camZ camera south
     * @param scale how far each level reaches, 1 = the distances above, below 1 = coarser (the triangle budget)
     * @return 0..4
     */
    public int choose(int ci, int cj, float camX, float camZ, float scale) {
        float d = distance(ci, cj, camX, camZ);
        return withBonuses(cj * n + ci, d, baseLevel(d, scale, -1), scale);
    }

    /**
     * Chooses the level of every chunk (with hysteresis on the base level) and then repairs neighbours that differ by more than one.
     * @param camX camera east
     * @param camZ camera south
     * @param scale how far each level reaches (see {@link #choose})
     */
    public void update(float camX, float camZ, float scale) {
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                int k = j * n + i;
                float d = distance(i, j, camX, camZ);
                int b = baseLevel(d, scale, baseLv[k]);
                baseLv[k] = (byte) b;
                level[k] = (byte) withBonuses(k, d, b, scale);
            }
        }
        fixNeighbours();
    }

    /** The reach scales the budget feedback can use, from the full detail down. */
    public static final float[] SCALES = {1f, 0.8f, 0.65f, 0.5f, 0.4f, 0.32f, 0.25f, 0.2f, 0.15f, 0.1f, 0.07f};
    private int scaleIdx;
    private int lastVisibleTris;

    /**
     * Like {@link #update} but keeps the visible triangles within a budget: the reach of all levels shrinks (and grows back when
     * there is room) in steps. The estimate ignores the small refinement of the neighbour repair, so it keeps 8% in reserve.
     * @param camX camera east
     * @param camZ camera south
     * @param frustum the view; only chunks that may be visible count
     * @param maxTris the budget, for example 45000
     * @return the reach scale in use
     */
    public float updateBudgeted(float camX, float camZ, ViewFrustum frustum, int maxTris) {
        int limit = (int) (maxTris * 0.92f);
        int guard = 0;
        while (scaleIdx < SCALES.length - 1 && estimate(camX, camZ, frustum, SCALES[scaleIdx]) > limit && guard++ < 6) scaleIdx++;
        if (scaleIdx > 0 && estimate(camX, camZ, frustum, SCALES[scaleIdx - 1]) <= limit * 0.9f) scaleIdx--;
        update(camX, camZ, SCALES[scaleIdx]);
        lastVisibleTris = visibleTris(frustum);
        return SCALES[scaleIdx];
    }

    private int estimate(float camX, float camZ, ViewFrustum f, float scale) {
        int tris = 0;
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                int k = j * n + i;
                if (!inPlay[k] || deep[k] || !visible(f, i, j)) continue;
                float d = distance(i, j, camX, camZ);
                tris += triangles(withBonuses(k, d, baseLevel(d, scale, baseLv[k]), scale));
            }
        }
        return tris;
    }

    private boolean visible(ViewFrustum f, int i, int j) {
        int k = j * n + i;
        float y = (minH[k] + maxH[k]) * 0.5f, hh = (maxH[k] - minH[k]) * 0.5f;
        float r = (float) Math.sqrt(CHUNK * CHUNK * 0.5f + hh * hh);
        return f.sphere(chunkX(i) + CHUNK * 0.5f, y, chunkZ(j) + CHUNK * 0.5f, r);
    }

    /**
     * Triangles of the chunks that may be visible at the levels now chosen.
     * @param frustum the view
     * @return the count
     */
    public int visibleTris(ViewFrustum frustum) {
        int tris = 0;
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                int k = j * n + i;
                if (inPlay[k] && !deep[k] && visible(frustum, i, j)) tris += triangles(level[k]);
            }
        }
        return tris;
    }

    /** @return whether the whole bed of a chunk is deep under the lake, so it is not drawn */
    public boolean isDeep(int ci, int cj) {
        return deep[cj * n + ci];
    }

    /** @return the visible triangles counted by the last {@link #updateBudgeted} */
    public int lastVisibleTris() {
        return lastVisibleTris;
    }

    /** @return the current reach scale */
    public float scale() {
        return SCALES[scaleIdx];
    }

    /** @return whether a chunk may be visible (sphere test); public for the renderer */
    public boolean mayBeVisible(ViewFrustum f, int i, int j) {
        return visible(f, i, j);
    }

    /** Refines the coarser chunk of any neighbouring pair that differs by more than one level. */
    void fixNeighbours() {
        boolean changed = true;
        int guard = 0;
        while (changed && guard++ < 8) {
            changed = false;
            for (int j = 0; j < n; j++) {
                for (int i = 0; i < n; i++) {
                    int k = j * n + i;
                    if (i + 1 < n) changed |= pair(k, k + 1);
                    if (j + 1 < n) changed |= pair(k, k + n);
                }
            }
        }
    }

    private boolean pair(int a, int b) {
        int la = level[a], lb = level[b];
        if (la > lb + 1) {
            level[a] = (byte) (lb + 1);
            return true;
        }
        if (lb > la + 1) {
            level[b] = (byte) (la + 1);
            return true;
        }
        return false;
    }

    /**
     * Triangles of a chunk at a level (terrain plus skirts).
     * @param level 0..4
     * @return the count
     */
    public static int triangles(int level) {
        int c = Math.round(CHUNK / CELL[level]);
        return 2 * c * c + 8 * c;
    }
}
