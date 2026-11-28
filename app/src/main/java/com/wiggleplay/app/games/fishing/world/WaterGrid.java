package com.wiggleplay.app.games.fishing.world;

/**
 * The camera-following water rings (data only, no GL). Three square rings with grid spacing 1.5, 4 and 12 m. The extents are
 * chosen so that the boundaries fall on both grids: ring 0 covers +/-36 m, ring 1 +/-96 m (hole 36 m), ring 2 +/-240 m (hole
 * 96 m); this replaces the rounder 33 / 90 m of the ticket (they would not line up with the 4 m and 12 m lattices).
 * Vertices sit on a global lattice (position = integer x spacing), so they do not swim when the camera moves; the camera only
 * decides which lattice points are used. A vertex has three floats: x, z and depthT = min(depth / 6 m, 1) (0 on land). The
 * depth is cached per lattice point in a toroidal table, so a moving camera only samples the new row and column.
 */
public final class WaterGrid {
    /** Number of rings. */
    public static final int RINGS = 3;
    /** Grid spacing per ring. */
    public static final float[] SPACING = {1.5f, 4f, 12f};
    /** Outer half extent per ring, metres. */
    public static final float[] OUTER = {36f, 96f, 240f};
    /** Inner (hole) half extent per ring, metres; 0 = none. */
    public static final float[] INNER = {0f, 36f, 96f};
    /** Floats per vertex. */
    public static final int STRIDE = 3;

    private final WorldData wd;
    /** Grid spacing of the inner ring when it is coarse (ladder step 2), metres. */
    public static final float COARSE_SPACING = 3f;
    private final float[] spacing = {SPACING[0], SPACING[1], SPACING[2]};
    private final int[] half = new int[RINGS];     // lattice points each side of the centre
    private final int[] dim = new int[RINGS];
    private final int[] vOffset = new int[RINGS + 1];
    private final float[] verts;
    private final short[][] idx = new short[RINGS][];
    private final int[] idxCount = new int[RINGS];
    private final float[][] cache = new float[RINGS][];
    private final int[][] keyI = new int[RINGS][];
    private final int[][] keyJ = new int[RINGS][];
    private int depthSamples;
    private boolean coarse;

    /**
     * Creates the grid and its constant index lists.
     * @param wd the world, for the depth of each vertex
     */
    public WaterGrid(WorldData wd) {
        this.wd = wd;
        int total = 0;
        for (int r = 0; r < RINGS; r++) {
            half[r] = Math.round(OUTER[r] / SPACING[r]);
            dim[r] = 2 * half[r] + 1;
            vOffset[r] = total;
            total += dim[r] * dim[r];
            cache[r] = new float[dim[r] * dim[r]];
            keyI[r] = new int[dim[r] * dim[r]];
            keyJ[r] = new int[dim[r] * dim[r]];
            java.util.Arrays.fill(keyI[r], Integer.MIN_VALUE);
        }
        vOffset[RINGS] = total;
        verts = new float[total * STRIDE];
        for (int r = 0; r < RINGS; r++) buildIndices(r);
    }

    private void buildIndices(int r) {
        int d = dim[r], n = half[r];
        int hole = Math.round(INNER[r] / spacing[r]);
        short[] tmp = new short[(d - 1) * (d - 1) * 6];
        int c = 0;
        for (int j = 0; j < d - 1; j++) {
            for (int i = 0; i < d - 1; i++) {
                // cell covers lattice (i-n .. i+1-n); skip cells inside the hole
                boolean inside = i - n >= -hole && i + 1 - n <= hole && j - n >= -hole && j + 1 - n <= hole;
                if (hole > 0 && inside) continue;
                short a = (short) (j * d + i), b = (short) (a + 1), e = (short) (a + d), f = (short) (e + 1);
                tmp[c++] = a;
                tmp[c++] = e;
                tmp[c++] = b;
                tmp[c++] = b;
                tmp[c++] = e;
                tmp[c++] = f;
            }
        }
        idx[r] = java.util.Arrays.copyOf(tmp, c);
        idxCount[r] = c;
    }

    /**
     * Rebuilds the vertex data for a camera position. No allocation.
     * @param camX camera east
     * @param camZ camera south
     */
    public void update(float camX, float camZ) {
        for (int r = 0; r < RINGS; r++) {
            float s = spacing[r];
            int ci = Math.round(camX / s), cj = Math.round(camZ / s), n = half[r], d = dim[r];
            int base = vOffset[r] * STRIDE;
            int o = base;
            for (int j = 0; j < d; j++) {
                int gj = cj + j - n;
                int sj = Math.floorMod(gj, d);
                for (int i = 0; i < d; i++) {
                    int gi = ci + i - n;
                    int si = Math.floorMod(gi, d);
                    int slot = sj * d + si;
                    float px = gi * s, pz = gj * s;
                    if (keyI[r][slot] != gi || keyJ[r][slot] != gj) {
                        float dep = wd.depthAt(px, pz) / 6f;
                        cache[r][slot] = dep > 1f ? 1f : dep;
                        keyI[r][slot] = gi;
                        keyJ[r][slot] = gj;
                        depthSamples++;
                    }
                    verts[o++] = px;
                    verts[o++] = pz;
                    verts[o++] = cache[r][slot];
                }
            }
        }
    }

    /** @return the shared vertex array (x, z, depthT per vertex) */
    public float[] vertices() {
        return verts;
    }

    /** @return the first vertex of a ring in the shared array */
    public int vertexOffset(int ring) {
        return vOffset[ring];
    }

    /** @return the vertex count of a ring */
    public int vertexCount(int ring) {
        return dim[ring] * dim[ring];
    }

    /** @return the grid spacing of a ring now in use */
    public float spacing(int ring) {
        return spacing[ring];
    }

    /**
     * Switches the inner ring between the 1.5 m and the coarse 3 m grid (ladder step 2). The vertex offsets of the rings do not move.
     * @param on true for the coarse grid
     */
    public void setCoarseInner(boolean on) {
        if (on == coarse) return;
        coarse = on;
        spacing[0] = on ? COARSE_SPACING : SPACING[0];
        half[0] = Math.round(OUTER[0] / spacing[0]);
        dim[0] = 2 * half[0] + 1;
        java.util.Arrays.fill(keyI[0], Integer.MIN_VALUE);
        buildIndices(0);
    }

    /** @return the triangle indices of a ring (relative to its first vertex; constant) */
    public short[] indices(int ring) {
        return idx[ring];
    }

    /** @return the number of valid indices of a ring */
    public int indexCount(int ring) {
        return idxCount[ring];
    }

    /** @return how many depth samples were taken since the start (a cache check) */
    public int depthSamples() {
        return depthSamples;
    }
}
