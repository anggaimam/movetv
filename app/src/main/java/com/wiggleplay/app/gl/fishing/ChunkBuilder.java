package com.wiggleplay.app.gl.fishing;

import com.wiggleplay.app.games.fishing.world.WorldData;

/**
 * Builds the vertices and indices of one terrain chunk at one level, without any GL (so it runs on the worker thread and in JVM
 * tests). Colours, normals and occlusion are sampled from {@link WorldData} at fixed offsets, so the look of a point does not change
 * with the level. Each chunk edge gets a vertical skirt strip {@link #SKIRT} m deep in the edge colour.
 */
public final class ChunkBuilder {
    /** Skirt depth, metres. */
    public static final float SKIRT = 3f;
    private static final float AO_STEP = 8f;

    private final WorldData wd;
    private final TerrainPalette palette = new TerrainPalette();
    private final float[] n = new float[3], c = new float[3];
    private boolean shadeOnly;

    /**
     * Makes the vertex colour only the light (grey, may exceed 1); the colour then comes from the {@link TerrainTexture}.
     * @param on true to store the shade only
     * @return this
     */
    public ChunkBuilder setShadeOnly(boolean on) {
        shadeOnly = on;
        return this;
    }

    /**
     * Creates a builder (not thread safe: one per thread).
     * @param wd the world
     */
    public ChunkBuilder(WorldData wd) {
        this.wd = wd;
    }

    /**
     * Builds a chunk.
     * @param lod the chunk grid
     * @param ci chunk column
     * @param cj chunk row
     * @param level 0..4
     * @return the mesh
     */
    public ChunkMesh build(ChunkLod lod, int ci, int cj, int level) {
        return build(lod, ci, cj, level, 15);
    }

    /**
     * Builds a chunk with only some skirts (an edge shared with a neighbour of the same level in the same merged block needs none).
     * @param lod the chunk grid
     * @param ci chunk column
     * @param cj chunk row
     * @param level 0..4
     * @param skirtMask bit 0 north, 1 south, 2 west, 3 east: which edges get a skirt
     * @return the mesh
     */
    public ChunkMesh build(ChunkLod lod, int ci, int cj, int level, int skirtMask) {
        float cell = ChunkLod.CELL[level];
        int cells = Math.round(ChunkLod.CHUNK / cell), side = cells + 1;
        float x0 = lod.chunkX(ci), z0 = lod.chunkZ(cj);
        int terrainVerts = side * side, skirtVerts = 4 * side;
        float[] v = new float[(terrainVerts + skirtVerts) * ChunkMesh.STRIDE];
        float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        int o = 0;
        for (int j = 0; j < side; j++) {
            for (int i = 0; i < side; i++) {
                float x = x0 + i * cell, z = z0 + j * cell;
                float h = wd.heightAt(x, z);
                wd.normalAt(x, z, n);
                float avg = 0f;
                avg += wd.heightAt(x + AO_STEP, z) + wd.heightAt(x - AO_STEP, z) + wd.heightAt(x, z + AO_STEP) + wd.heightAt(x, z - AO_STEP);
                avg += wd.heightAt(x + AO_STEP, z + AO_STEP) + wd.heightAt(x - AO_STEP, z - AO_STEP)
                        + wd.heightAt(x + AO_STEP, z - AO_STEP) + wd.heightAt(x - AO_STEP, z + AO_STEP);
                avg /= 8f;
                float ao = Math.max(0.65f, Math.min(1.08f, 1f + 0.06f * (h - avg)));
                if (shadeOnly) {
                    float sh = palette.shade(wd, x, z, n[0], n[1], n[2], ao);
                    c[0] = sh;
                    c[1] = sh;
                    c[2] = sh;
                } else {
                    palette.colour(wd, x, z, h, n[0], n[1], n[2], ao, c);
                }
                v[o++] = x;
                v[o++] = h;
                v[o++] = z;
                v[o++] = c[0];
                v[o++] = c[1];
                v[o++] = c[2];
                if (h < minY) minY = h;
                if (h > maxY) maxY = h;
            }
        }
        // skirts: copies of the edge vertices, 3 m lower; order: north (j=0), south, west (i=0), east
        int skirtBase = terrainVerts;
        for (int e = 0; e < 4; e++) {
            for (int k = 0; k < side; k++) {
                int i = e < 2 ? k : (e == 2 ? 0 : cells);
                int j = e < 2 ? (e == 0 ? 0 : cells) : k;
                int s = (j * side + i) * ChunkMesh.STRIDE;
                v[o++] = v[s];
                v[o++] = v[s + 1] - SKIRT;
                v[o++] = v[s + 2];
                v[o++] = v[s + 3];
                v[o++] = v[s + 4];
                v[o++] = v[s + 5];
            }
        }
        minY -= SKIRT;
        int nSkirts = Integer.bitCount(skirtMask & 15);
        short[] idx = new short[(cells * cells * 2 + nSkirts * cells * 2) * 3];
        int q = 0;
        for (int j = 0; j < cells; j++) {
            for (int i = 0; i < cells; i++) {
                int a = j * side + i, b = a + 1, d = a + side, e2 = d + 1;
                idx[q++] = (short) a;
                idx[q++] = (short) d;
                idx[q++] = (short) b;
                idx[q++] = (short) b;
                idx[q++] = (short) d;
                idx[q++] = (short) e2;
            }
        }
        for (int e = 0; e < 4; e++) {
            if ((skirtMask & (1 << e)) == 0) continue;
            for (int k = 0; k < cells; k++) {
                int top0, top1;
                if (e < 2) {
                    int j = e == 0 ? 0 : cells;
                    top0 = j * side + k;
                    top1 = top0 + 1;
                } else {
                    int i = e == 2 ? 0 : cells;
                    top0 = k * side + i;
                    top1 = top0 + side;
                }
                int s0 = skirtBase + e * side + k, s1 = s0 + 1;
                idx[q++] = (short) top0;
                idx[q++] = (short) s0;
                idx[q++] = (short) top1;
                idx[q++] = (short) top1;
                idx[q++] = (short) s0;
                idx[q++] = (short) s1;
            }
        }
        return new ChunkMesh(ci, cj, level, v, terrainVerts + skirtVerts, idx, minY, maxY);
    }
}
