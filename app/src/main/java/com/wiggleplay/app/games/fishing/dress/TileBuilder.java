package com.wiggleplay.app.games.fishing.dress;

/**
 * Builds one square tile of trees and shore props (plain Java, run on a worker). A {@link Tile} is scanned once (the positions), and a
 * mesh is built per level of detail from it. Level 0 and 1 are the full and the cheap tree; level 2 is a thinned stand
 * (every second tree, 1.2 x bigger); level 3 is the far forest (three trees in ten, 1.35 x). Trees keep their real size on every level.
 */
public final class TileBuilder {
    /** Tile size in metres. */
    public static final float SIZE = 64f;
    /** Shore props are placed within this distance of the shoreline. */
    public static final float SHORE_BAND = 120f;
    /** Most floats a tile can hold. */
    private static final int MAX_TREES = (int) ((SIZE / TreeRules.GRID) * (SIZE / TreeRules.GRID));

    /** The scanned content of one tile. */
    public static final class Tile {
        /** Trees: {@link TreeRules#F} floats each. */
        public float[] trees;
        public int treeCount;
        /** Shore props: x, y, z, kind (0 small rock, 1 medium rock, 2 large rock, 3 reeds, 4 log, 5 tuft), scale, tint. */
        public float[] props;
        public int propCount;
        /** Instances per level of detail (level 2 is thinned). */
        public final int[] instances = new int[3];
        /** Counts of each prop kind. */
        public final int[] propKinds = new int[6];
    }

    private final Ground g;
    private final TreeRules rules;
    private final float[] scratch = new float[MAX_TREES * TreeRules.F];

    /** @param g the land */
    public TileBuilder(Ground g) {
        this.g = g;
        this.rules = new TreeRules(g);
    }

    /**
     * Finds what stands in a tile.
     * @param ti tile column (west to east)
     * @param tj tile row (north to south)
     * @return the scan
     */
    public Tile scan(int ti, int tj) {
        Tile t = new Tile();
        float ox = ti * SIZE, oz = tj * SIZE;
        int n = rules.cell(ox, oz, SIZE, scratch);
        t.treeCount = n;
        t.trees = java.util.Arrays.copyOf(scratch, n * TreeRules.F);
        int thinned = 0;
        for (int i = 0; i < n; i++) if (thin(t.trees, i)) thinned++;
        t.instances[0] = n;
        t.instances[1] = n;
        t.instances[2] = thinned;
        float cs = g.shore(ox + SIZE / 2f, oz + SIZE / 2f);
        if (Math.abs(cs) < SHORE_BAND + SIZE) scanProps(t, ox, oz);
        return t;
    }

    private static boolean thin(float[] trees, int i) {
        int o = i * TreeRules.F;
        return Hash.h((int) (trees[o] * 4f), (int) (trees[o + 2] * 4f), 9) < 0.5f;
    }

    /** Level 3 keeps about three trees in ten (a subset of the level 2 trees, so the forest does not shuffle between the levels). */
    private static boolean thin3(float[] trees, int i) {
        int o = i * TreeRules.F;
        return Hash.h((int) (trees[o] * 4f), (int) (trees[o + 2] * 4f), 9) < 0.3f;
    }

    private void scanProps(Tile t, float ox, float oz) {
        float[] tmp = new float[64 * 6];
        int n = 0;
        float step = 6f;
        int gi = (int) (SIZE / step);
        for (int j = 0; j < gi; j++) {
            for (int i = 0; i < gi; i++) {
                int gx = (int) Math.floor(ox / step) + i, gz = (int) Math.floor(oz / step) + j;
                float x = (gx + 0.5f + (Hash.h(gx, gz, 21) - 0.5f) * 0.8f) * step, z = (gz + 0.5f + (Hash.h(gx, gz, 22) - 0.5f) * 0.8f) * step;
                float sd = g.shore(x, z);
                if (Math.abs(sd) > SHORE_BAND) continue;
                float r = Hash.h(gx, gz, 23), size = Hash.h(gx, gz, 24);
                int kind = -1;
                float scale = 0.8f + 0.7f * size;
                int m = g.mask(x, z);
                if ((m & (Ground.BUILDING | Ground.ROAD | Ground.PIER)) != 0) continue;
                if (g.pierDist(x, z) < 5f) continue;
                if (sd > -2f && sd < 8f && r < 0.10f) {
                    kind = size < 0.55f ? 0 : (size < 0.88f ? 1 : 2);
                } else if (sd < -0.4f && sd > -3.2f && g.depth(x, z) < 1.3f && r > 0.55f && r < 0.80f) {
                    kind = 3;
                } else if (sd > 0.3f && sd < 4f && r > 0.93f) {
                    kind = 4;
                } else if (sd > 1f && sd < 45f && g.slope(x, z) < 0.5f && rules.density(x, z) < 0.15f && r > 0.20f && r < 0.40f) {
                    kind = 5;
                }
                if (kind < 0 || n >= 64) continue;
                float y = g.height(x, z);
                if (kind == 3) y = Math.min(y, 0f);
                tmp[n * 6] = x;
                tmp[n * 6 + 1] = y;
                tmp[n * 6 + 2] = z;
                tmp[n * 6 + 3] = kind;
                tmp[n * 6 + 4] = kind == 3 ? 0.9f + 0.5f * size : scale;
                tmp[n * 6 + 5] = 0.88f + 0.24f * Hash.h(gx, gz, 25);
                t.propKinds[kind]++;
                n++;
            }
        }
        t.props = java.util.Arrays.copyOf(tmp, n * 6);
        t.propCount = n;
    }

    /**
     * Builds the mesh of a tile at one level of detail.
     * @param t the scan
     * @param lod 0 full, 1 cheap, 2 thinned stands (one in two), 3 far stands (three in ten)
     * @param props true to add the shore props (levels 0 and 1 near the camera)
     * @param low true for Low quality (no changes yet except cheaper aspen)
     * @param out receives the triangles (cleared first)
     */
    public void build(Tile t, int lod, boolean props, boolean low, MeshBuilder out) {
        out.clear();
        add(t, lod, props, low, out);
    }

    /** Cell sizes of the terrain meshes a tree of a level can stand on (metres), see {@code ChunkLod}. */
    private static final float[] MAX_BURY = {4f, 4f, 5f, 6f};
    private static final float[][] CELLS = {{8f, 16f, 32f}, {8f, 16f, 32f}, {8f, 16f, 32f}, {8f, 16f, 32f}};

    /**
     * The height of the terrain mesh at a point for a cell size: the triangle the {@code ChunkBuilder} builds there (diagonal from the
     * north-east to the south-west corner), from the same samples of the ground.
     * @param g the ground
     * @param x east
     * @param z south
     * @param cell grid cell, metres (the grid is aligned to multiples of 32 m)
     * @return the mesh height
     */
    static float meshHeight(Ground g, float x, float z, float cell) {
        float gx = (float) Math.floor(x / cell), gz = (float) Math.floor(z / cell);
        float fx = x / cell - gx, fz = z / cell - gz;
        float x0 = gx * cell, z0 = gz * cell;
        float a = g.height(x0, z0), b = g.height(x0 + cell, z0), d = g.height(x0, z0 + cell), e = g.height(x0 + cell, z0 + cell);
        // triangles (a, d, b) and (b, d, e): the diagonal runs b to d
        return fx + fz <= 1f ? a + (b - a) * fx + (d - a) * fz : e + (d - e) * (1f - fx) + (b - e) * (1f - fz);
    }

    /**
     * Where a thing standing at a point of the ground should sit so it never floats: the lowest of the exact ground and the terrain meshes
     * it can be drawn over at this level of detail.
     * @param lod 0..3
     * @param x east
     * @param z south
     * @param y the exact ground height
     * @return the base height
     */
    float seat(int lod, float x, float z, float y) {
        float[] cs = CELLS[Math.max(0, Math.min(3, lod))];
        float low = y;
        for (float c : cs) low = Math.min(low, meshHeight(g, x, z, c));
        // far levels see coarse meshes; do not bury a tree more than a few metres for them
        return Math.max(low, y - MAX_BURY[Math.max(0, Math.min(3, lod))]) - 0.05f;
    }

    /** Like {@link #build} but appends to {@code out} (several tiles into one mesh). */
    public void add(Tile t, int lod, boolean props, boolean low, MeshBuilder out) {
        for (int i = 0; i < t.treeCount; i++) {
            int o = i * TreeRules.F;
            float scale = t.trees[o + 3];
            if (lod == 2) {
                if (!thin(t.trees, i)) continue;
                scale *= 1.2f;
            } else if (lod == 3) {
                if (!thin3(t.trees, i)) continue;
                scale *= 1.35f;
            }
            int kind = (int) (t.trees[o + 4] + 0.5f);
            if (kind == 3 && lod >= 2) continue;   // shrubs are too small to see from far
            int mi = Math.min(lod, 2);
            MeshBuilder m = PropMeshes.variant(kind == 3 ? PropMeshes.SHRUB_V : kind == 1 ? PropMeshes.ASPEN_V : (kind == 2 ? PropMeshes.POPLAR_V : PropMeshes.PINE_V), mi, t.trees[o + 5]);
            out.instance(m, t.trees[o], seat(lod, t.trees[o], t.trees[o + 2], t.trees[o + 1]), t.trees[o + 2], scale, scale, t.trees[o + 5]);
        }
        if (props && t.props != null) {
            for (int i = 0; i < t.propCount; i++) {
                int o = i * 6;
                int k = (int) t.props[o + 3];
                MeshBuilder m = k <= 2 ? PropMeshes.ROCK[k] : (k == 3 ? PropMeshes.REED : (k == 4 ? PropMeshes.LOG : PropMeshes.TUFT));
                float s = t.props[o + 4];
                float sy = k <= 2 ? s : s;
                out.instance(m, t.props[o], seat(lod, t.props[o], t.props[o + 2], t.props[o + 1]) - (k <= 2 ? 0.05f : 0f), t.props[o + 2], s, sy, t.props[o + 5]);
            }
        }
    }
}
