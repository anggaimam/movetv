package com.wiggleplay.app.gl.fishing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.wiggleplay.app.games.fishing.world.WorldData;

import org.junit.Test;

import java.util.Arrays;

public class TerrainTest {
    private final WorldData wd = RealWorld.get();

    @Test
    public void gridCoversThePlayCircle() {
        ChunkLod lod = new ChunkLod(wd);
        assertEquals(47, lod.n);
        assertTrue(lod.chunkX(0) <= -1500f && lod.chunkX(lod.n) >= 1500f);
        assertFalse(lod.inPlay(0, 0));                       // a corner of the square is outside the circle
        assertTrue(lod.inPlay(lod.n / 2, lod.n / 2));
    }

    private int chunkAt(ChunkLod lod, float x) {
        return (int) Math.floor((x - lod.origin) / ChunkLod.CHUNK);
    }

    @Test
    public void shoreBonusInlandCapAndNeighbours() {
        ChunkLod lod = new ChunkLod(wd);
        // the start is on the lake: stand in the middle of the water, 100 m from the start
        float cx = wd.startX, cz = wd.startZ;
        lod.update(cx, cz, 1f);
        int si = chunkAt(lod, cx), sj = chunkAt(lod, cz);
        assertEquals(0, lod.level(si, sj));
        int shoreChunks = 0, inlandChunks = 0, bonusChecked = 0, capChecked = 0;
        for (int j = 0; j < lod.n; j++) {
            for (int i = 0; i < lod.n; i++) {
                int lv = lod.level(i, j);
                float d = lod.distance(i, j, cx, cz);
                if (lod.nearShore(i, j)) {
                    shoreChunks++;
                    if (d < 500f) assertTrue("shore chunk within 500 m at level " + lv, lv <= 2);
                    // never coarser than the plain choice would give (bonus only refines), neighbour repair only refines too
                    assertTrue(lv <= lod.choose(i, j, cx, cz, 1f));
                    bonusChecked++;
                }
                if (lod.inland(i, j)) {
                    inlandChunks++;
                    // inland chunks are never finer than level 2 by their own rule; only the neighbour repair may refine them
                    if (i > 0 && i < lod.n - 1 && j > 0 && j < lod.n - 1) {
                        int m = Math.min(Math.min(lod.level(i - 1, j), lod.level(i + 1, j)), Math.min(lod.level(i, j - 1), lod.level(i, j + 1)));
                        assertTrue(lv >= 2 || lv == m + 1);
                    }
                    capChecked++;
                }
                if (i + 1 < lod.n) assertTrue(Math.abs(lv - lod.level(i + 1, j)) <= 1);
                if (j + 1 < lod.n) assertTrue(Math.abs(lv - lod.level(i, j + 1)) <= 1);
            }
        }
        assertTrue(shoreChunks > 100 && inlandChunks > 100);
        assertTrue(bonusChecked > 0 && capChecked > 0);
    }

    @Test
    public void hysteresisAvoidsPopping() {
        ChunkLod lod = new ChunkLod(wd);
        lod.update(0f, 0f, 1f);
        int ci = lod.n / 2 + 4, cj = lod.n / 2;              // some chunk east of the origin
        int flips = 0, prev = lod.level(ci, cj);
        for (float x = -50f; x <= 50f; x += 0.5f) {
            lod.update(x, 0f, 1f);
            int cur = lod.level(ci, cj);
            if (cur != prev) flips++;
            prev = cur;
        }
        for (float x = 50f; x >= -50f; x -= 0.5f) {
            lod.update(x, 0f, 1f);
            int cur = lod.level(ci, cj);
            if (cur != prev) flips++;
            prev = cur;
        }
        assertTrue("flips " + flips, flips <= 8);
    }

    @Test
    public void budgetHoldsAtManyViews() {
        ChunkLod lod = new ChunkLod(wd);
        float[][] cams = {{wd.startX, wd.startZ}, {-348f, -1100f}, {0f, 0f}, {600f, 300f}, {-900f, -400f}};
        int worst = 0;
        for (float[] c : cams) {
            for (int yaw = 0; yaw < 360; yaw += 45) {
                float cy = Math.max(wd.heightAt(c[0], c[1]), 0f) + 2.5f;
                float[] proj = new float[16], view = new float[16], vp = new float[16];
                com.wiggleplay.app.gl.Mat4.perspective(proj, 60f, 16f / 9f, 0.5f, 6000f);
                double r = Math.toRadians(yaw);
                com.wiggleplay.app.gl.Mat4.lookAt(view, new float[] {c[0], cy, c[1]},
                        new float[] {c[0] + (float) Math.sin(r) * 100f, cy, c[1] + (float) Math.cos(r) * 100f}, new float[] {0f, 1f, 0f});
                com.wiggleplay.app.gl.Mat4.multiply(vp, proj, view);
                ViewFrustum f = new ViewFrustum();
                f.set(vp);
                for (int it = 0; it < 40; it++) lod.updateBudgeted(c[0], c[1], f, 45000);
                int tris = lod.visibleTris(f);
                worst = Math.max(worst, tris);
                assertTrue("tris " + tris + " at " + c[0] + "," + c[1] + " yaw " + yaw, tris <= 45000);
            }
        }
        System.out.println("TERRAIN worst visible tris over 40 views: " + worst);
    }

    @Test
    public void triangleBudgetAtTheStart() {
        ChunkLod lod = new ChunkLod(wd);
        lod.update(wd.startX, wd.startZ, 1f);
        long tris = 0;
        int chunks = 0;
        for (int j = 0; j < lod.n; j++) {
            for (int i = 0; i < lod.n; i++) {
                if (!lod.inPlay(i, j)) continue;
                tris += ChunkLod.triangles(lod.level(i, j));
                chunks++;
            }
        }
        // all chunks, no culling: an upper bound of what any view can see
        System.out.println("TERRAIN all-chunk tris at start: " + tris + " in " + chunks + " chunks");
        assertTrue(tris < 400000);
    }

    @Test
    public void builderOutputIsValidAndDeterministic() {
        ChunkLod lod = new ChunkLod(wd);
        ChunkBuilder b = new ChunkBuilder(wd);
        int ci = (int) Math.floor((wd.startX - lod.origin) / ChunkLod.CHUNK), cj = (int) Math.floor((wd.startZ - lod.origin) / ChunkLod.CHUNK);
        for (int level = 0; level < ChunkLod.LEVELS; level++) {
            ChunkMesh m = b.build(lod, ci, cj, level);
            ChunkMesh m2 = new ChunkBuilder(wd).build(lod, ci, cj, level);
            assertEquals(ChunkLod.triangles(level), m.triangles());
            assertTrue(Arrays.equals(m.vertices, m2.vertices) && Arrays.equals(m.indices, m2.indices));
            for (float f : m.vertices) assertFalse(Float.isNaN(f) || Float.isInfinite(f));
            for (short s : m.indices) assertTrue((s & 0xFFFF) < m.vertexCount);
            for (int k = 0; k < m.vertexCount; k++) {
                for (int c = 3; c < 6; c++) {
                    float v = m.vertices[k * 6 + c];
                    assertTrue(v >= 0f && v <= 1f);
                }
            }
            // skirt vertices (the last 4 * side) sit 3 m under a terrain vertex
            int side = Math.round(ChunkLod.CHUNK / ChunkLod.CELL[level]) + 1;
            int skirt0 = side * side;
            assertEquals(m.vertices[1] - ChunkBuilder.SKIRT, m.vertices[skirt0 * 6 + 1], 1e-4);
        }
    }

    @Test
    public void builderTimeOfALevel0Chunk() {
        ChunkLod lod = new ChunkLod(wd);
        ChunkBuilder b = new ChunkBuilder(wd);
        int ci = lod.n / 2, cj = lod.n / 2;
        b.build(lod, ci, cj, 0);
        long t = System.nanoTime();
        for (int i = 0; i < 20; i++) b.build(lod, ci, cj, 0);
        System.out.println("TERRAIN LOD0 chunk build ms (JVM): " + (System.nanoTime() - t) / 20e6);
    }

    @Test
    public void edgesAgreeBetweenNeighboursAtTheSameLevel() {
        ChunkLod lod = new ChunkLod(wd);
        ChunkBuilder b = new ChunkBuilder(wd);
        int ci = 20, cj = 20;
        ChunkMesh a = b.build(lod, ci, cj, 1), e = b.build(lod, ci + 1, cj, 1);
        int side = 17;
        for (int j = 0; j < side; j++) {
            int ia = (j * side + side - 1) * 6, ie = (j * side) * 6;
            assertEquals(a.vertices[ia + 1], e.vertices[ie + 1], 1e-3);
            assertEquals(a.vertices[ia + 3], e.vertices[ie + 3], 1e-3);
        }
    }

    @Test
    public void farMeshRing() {
        ChunkMesh m = FarMeshBuilder.build(wd);
        System.out.println("TERRAIN far ring: " + m.triangles() + " tris, " + m.vertexCount + " vertices");
        assertTrue(m.triangles() > 10000 && m.triangles() < 60000);
        for (short s : m.indices) assertTrue((s & 0xFFFF) < m.vertexCount);
        for (float f : m.vertices) assertFalse(Float.isNaN(f));
    }

    @Test
    public void frustum() {
        float[] proj = new float[16], view = new float[16], vp = new float[16];
        com.wiggleplay.app.gl.Mat4.perspective(proj, 60f, 16f / 9f, 0.5f, 5000f);
        com.wiggleplay.app.gl.Mat4.lookAt(view, new float[] {0f, 2f, 0f}, new float[] {0f, 2f, 100f}, new float[] {0f, 1f, 0f});
        com.wiggleplay.app.gl.Mat4.multiply(vp, proj, view);
        ViewFrustum f = new ViewFrustum();
        f.set(vp);
        assertTrue(f.sphere(0f, 2f, 50f, 1f));
        assertFalse(f.sphere(0f, 2f, -50f, 1f));
        assertFalse(f.sphere(500f, 2f, 50f, 1f));
        assertTrue(f.sphere(500f, 2f, 50f, 600f));
    }
}
