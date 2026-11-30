package com.wiggleplay.app.gl.fishing;

import com.wiggleplay.app.games.fishing.world.WorldData;

/**
 * The far terrain: the ring of the {@code height_far.bin} data outside the play area as one static mesh with vertex colours only
 * (the same 6 floats as {@link ChunkMesh}). Plain Java.
 */
public final class FarMeshBuilder {
    /** Inner radius of the ring, metres. */
    public static final float INNER_R = 1400f;
    /** Outer radius of the ring, metres (the data ends at 2318). */
    public static final float OUTER_R = 2300f;
    /** Cell size of the mesh, metres (twice the 16 m of the data, to halve the triangles; see the notes of F-04). */
    public static final float CELL = 32f;
    /** How far the ring is sunk so that it never fights with the chunk terrain where they overlap. */
    public static final float SINK = 2f;

    private FarMeshBuilder() { }

    /**
     * Builds the ring.
     * @param wd the world
     * @return the mesh (level -1, chunk indices 0)
     */
    public static ChunkMesh build(WorldData wd) {
        int n = (int) Math.ceil(2f * OUTER_R / CELL);
        float origin = -n * CELL / 2f;
        int side = n + 1;
        if (side * side > 65535) throw new IllegalStateException("far mesh too large for 16 bit indices");
        // which lattice points are used: those touched by a cell whose centre lies in the ring
        int[] map = new int[side * side];
        java.util.Arrays.fill(map, -1);
        int used = 0, cellsUsed = 0;
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                float cx = origin + (i + 0.5f) * CELL, cz = origin + (j + 0.5f) * CELL;
                float r = (float) Math.sqrt(cx * cx + cz * cz);
                if (r < INNER_R || r > OUTER_R) continue;
                cellsUsed++;
                int[] corners = {j * side + i, j * side + i + 1, (j + 1) * side + i, (j + 1) * side + i + 1};
                for (int c : corners) if (map[c] < 0) map[c] = used++;
            }
        }
        float[] v = new float[used * ChunkMesh.STRIDE];
        short[] idx = new short[cellsUsed * 6];
        TerrainPalette pal = new TerrainPalette();
        float[] nrm = new float[3], col = new float[3];
        float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int j = 0; j < side; j++) {
            for (int i = 0; i < side; i++) {
                int m = map[j * side + i];
                if (m < 0) continue;
                float x = origin + i * CELL, z = origin + j * CELL;
                float h = wd.heightAt(x, z);
                wd.normalAt(x, z, nrm);
                // normals of the 16 m data over a 32 m step: widen the difference by sampling at 16 m
                float dx = (wd.heightAt(x + 16f, z) - wd.heightAt(x - 16f, z)) / 32f, dz = (wd.heightAt(x, z + 16f) - wd.heightAt(x, z - 16f)) / 32f;
                float l = (float) Math.sqrt(dx * dx + 1f + dz * dz);
                pal.colour(wd, x, z, h, -dx / l, 1f / l, -dz / l, 1f, col);
                if (h < 0f) {
                    // under the lake: the bed is hidden by the water, but a 32 m triangle from a shore down to the deep reaches above the
                    // water line and showed its dark bed colour there (a black wedge). Flatten it and use a water-like colour.
                    h = Math.max(h, -1f);
                    col[0] = 0.30f;
                    col[1] = 0.52f;
                    col[2] = 0.68f;
                }
                int o = m * ChunkMesh.STRIDE;
                v[o] = x;
                v[o + 1] = h - SINK;
                v[o + 2] = z;
                v[o + 3] = col[0];
                v[o + 4] = col[1];
                v[o + 5] = col[2];
                minY = Math.min(minY, h - SINK);
                maxY = Math.max(maxY, h - SINK);
            }
        }
        int q = 0;
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                float cx = origin + (i + 0.5f) * CELL, cz = origin + (j + 0.5f) * CELL;
                float r = (float) Math.sqrt(cx * cx + cz * cz);
                if (r < INNER_R || r > OUTER_R) continue;
                int a = map[j * side + i], b = map[j * side + i + 1], d = map[(j + 1) * side + i], e = map[(j + 1) * side + i + 1];
                idx[q++] = (short) a;
                idx[q++] = (short) d;
                idx[q++] = (short) b;
                idx[q++] = (short) b;
                idx[q++] = (short) d;
                idx[q++] = (short) e;
            }
        }
        return new ChunkMesh(0, 0, -1, v, used, idx, minY, maxY);
    }
}
