package com.wiggleplay.app.games.fishing.dress;

import static org.junit.Assert.*;

import java.io.IOException;
import java.util.List;
import org.junit.BeforeClass;
import org.junit.Test;

public class DressMeshTest {
    @BeforeClass
    public static void load() throws IOException {
        RealWorld.load();
    }

    @Test
    public void hotelIsUnderTheTriangleLimit() {
        MeshBuilder m = new MeshBuilder();
        HotelMesh.build(-348f, -1275f, 16.34f, m);
        System.out.println("[F-08] hotel triangles: " + m.triangles());
        assertTrue(m.triangles() > 200);
        assertTrue(m.triangles() <= HotelMesh.MAX_TRIS);
    }

    @Test
    public void treeAndPropTrianglesPerLevel() {
        System.out.println("[F-08] pine tris " + PropMeshes.PINE[0].triangles() + "/" + PropMeshes.PINE[1].triangles() + "/" + PropMeshes.PINE[2].triangles()
                + ", aspen " + PropMeshes.ASPEN[0].triangles() + "/" + PropMeshes.ASPEN[1].triangles() + "/" + PropMeshes.ASPEN[2].triangles()
                + ", rocks " + PropMeshes.ROCK[0].triangles() + "/" + PropMeshes.ROCK[1].triangles() + "/" + PropMeshes.ROCK[2].triangles()
                + ", reed " + PropMeshes.REED.triangles() + ", log " + PropMeshes.LOG.triangles() + ", tuft " + PropMeshes.TUFT.triangles());
        assertTrue(PropMeshes.PINE[0].triangles() <= 160 && PropMeshes.PINE[0].triangles() > PropMeshes.PINE[1].triangles());
        assertTrue(PropMeshes.PINE[1].triangles() <= 50 && PropMeshes.PINE[1].triangles() > PropMeshes.PINE[2].triangles());
        assertTrue(PropMeshes.PINE[2].triangles() <= 24);
        for (int l = 0; l < 3; l++) assertTrue(PropMeshes.ASPEN[l].triangles() <= 200 && PropMeshes.POPLAR[l].triangles() <= 140 && PropMeshes.POPLAR[l].triangles() > 0);
        assertTrue(PropMeshes.ROCK[0].triangles() <= 40);
        assertTrue(PropMeshes.ROCK[1].triangles() <= 120);
        assertTrue(PropMeshes.ROCK[2].triangles() <= 260);
        assertEquals(24, PropMeshes.REED.triangles());
    }

    @Test
    public void everyBuildingBuildsWithinLimits() {
        List<BuildingBuilder.Building> all = BuildingBuilder.parse(RealWorld.buildingsJson);
        assertTrue(all.size() > 250);
        int maxTris = 0;
        long sum = 0;
        for (BuildingBuilder.Building b : all) {
            MeshBuilder m = new MeshBuilder();
            BuildingBuilder.build(b, RealWorld.ground, true, m);
            maxTris = Math.max(maxTris, m.triangles());
            sum += m.triangles();
            float[] v = m.raw();
            for (int i = 0; i < m.vertexCount() * MeshBuilder.STRIDE; i++) assertFalse(Float.isNaN(v[i]));
            MeshBuilder plain = new MeshBuilder();
            BuildingBuilder.build(b, RealWorld.ground, false, plain);
            assertTrue(plain.triangles() <= m.triangles());
            assertTrue(m.triangles() - plain.triangles() <= BuildingBuilder.MAX_WINDOWS * 2);
        }
        System.out.println("[F-08] buildings " + all.size() + ", triangles total with windows " + sum + ", largest " + maxTris);
    }

    @Test
    public void piersBuild() {
        assertEquals(12, RealWorld.piers.size());
        long total = 0;
        for (Pier p : RealWorld.piers) {
            MeshBuilder m = new MeshBuilder();
            PierBuilder.build(p, m);
            assertTrue(m.triangles() > 50);
            total += m.triangles();
        }
        System.out.println("[F-08] 12 piers: " + total + " triangles");
    }

    @Test
    public void everyTileOfTheLakeBuilds() {
        TileBuilder tb = new TileBuilder(RealWorld.ground);
        MeshBuilder out = new MeshBuilder();
        int worst = 0, tiles = 0;
        int[] kinds = new int[6];
        for (int ti = -12; ti < 12; ti++) {
            for (int tj = -22; tj < -8; tj++) {
                TileBuilder.Tile t = tb.scan(ti, tj);
                tiles++;
                for (int k = 0; k < 6; k++) kinds[k] += t.propKinds[k];
                for (int lod = 0; lod < 3; lod++) {
                    tb.build(t, lod, lod < 2, false, out);
                    worst = Math.max(worst, out.triangles());
                    if (lod == 2) assertTrue(t.instances[2] <= t.instances[0]);
                }
            }
        }
        System.out.println("[F-08] tiles " + tiles + " near the start, worst tile " + worst + " triangles, props rock s/m/l " + kinds[0] + "/" + kinds[1] + "/" + kinds[2]
                + " reeds " + kinds[3] + " logs " + kinds[4] + " tufts " + kinds[5]);
        assertTrue(kinds[0] + kinds[1] + kinds[2] > 0);
    }

    @Test
    public void shorePropsStayOnTheTerrain() {
        TileBuilder tb = new TileBuilder(RealWorld.ground);
        int checked = 0;
        float worst = 0f;
        for (int ti = -10; ti < 6 && checked < 400; ti++) {
            for (int tj = -20; tj < -8; tj++) {
                TileBuilder.Tile t = tb.scan(ti, tj);
                for (int i = 0; i < t.propCount && checked < 400; i++) {
                    int o = i * 6;
                    float h = RealWorld.wd.heightAt(t.props[o], t.props[o + 2]);
                    float expect = (int) t.props[o + 3] == 3 ? Math.min(h, 0f) : h;
                    worst = Math.max(worst, Math.abs(t.props[o + 1] - expect));
                    checked++;
                }
            }
        }
        System.out.println("[F-08] " + checked + " shore props checked, worst offset " + worst + " m");
        assertTrue(checked > 50);
        assertTrue(worst <= 0.3f);
    }

    @Test
    public void treesSitOnTheTerrainMeshAtEveryLevel() {
        TileBuilder tb = new TileBuilder(RealWorld.ground);
        java.util.Random r = new java.util.Random(5);
        int checked = 0;
        float worstBury = 0f;
        float[] byLod = new float[4];
        for (int k = 0; k < 400; k++) {
            int ti = -20 + r.nextInt(40), tj = -20 + r.nextInt(40);
            TileBuilder.Tile t = tb.scan(ti, tj);
            for (int i = 0; i < t.treeCount && i < 6; i++) {
                int o = i * TreeRules.F;
                float x = t.trees[o], z = t.trees[o + 2], y = t.trees[o + 1];
                for (int lod = 0; lod < 4; lod++) {
                    float seat = tb.seat(lod, x, z, y);
                    assertTrue("never above the exact ground", seat <= y);
                    for (float c : new float[] {2f, 4f, 8f, 16f, 32f}) {
                        boolean allowed = (lod <= 1 && c <= 8f) || (lod == 2 && c >= 4f && c <= 16f) || (lod == 3 && c >= 8f);
                        if (allowed && lod <= 1) assertTrue("seat " + seat + " above the " + c + " m mesh " + TileBuilder.meshHeight(RealWorld.ground, x, z, c), seat <= TileBuilder.meshHeight(RealWorld.ground, x, z, c) + 1e-3f);
                    }
                    worstBury = Math.max(worstBury, y - seat);
                    byLod[lod] = Math.max(byLod[lod], y - seat);
                }
                checked++;
            }
        }
        System.out.println("[F-08] " + checked + " trees seated on every level, deepest below the exact ground " + worstBury + " m (by level " + java.util.Arrays.toString(byLod) + ")");
        assertTrue(checked > 300);
        assertTrue("buried at most 4 m", worstBury < 4.1f);
        assertTrue("near trees buried at most 2 m", byLod[0] < 2.1f && byLod[1] < 2.1f);
    }

    @Test
    public void meshHeightIsExactOnTheGridAndOnAPlane() {
        Ground plane = new Ground() {
            public float height(float x, float z) { return 3f + 0.2f * x - 0.1f * z; }
            public float slope(float x, float z) { return 0f; }
            public int mask(float x, float z) { return 0; }
            public float shore(float x, float z) { return 50f; }
            public float depth(float x, float z) { return 0f; }
            public float pierDist(float x, float z) { return 99f; }
        };
        for (float c : new float[] {2f, 8f, 16f}) {
            assertEquals(plane.height(32f, 64f), TileBuilder.meshHeight(plane, 32f, 64f, c), 1e-4f);
            assertEquals(plane.height(35.3f, -41.7f), TileBuilder.meshHeight(plane, 35.3f, -41.7f, c), 1e-3f);
        }
    }

    @Test
    public void speciesFollowTheElevation() {
        TreeRules rules = new TreeRules(RealWorld.ground);
        float[] out = new float[TreeRules.F * 2500];
        int[] low = new int[3], high = new int[3];
        for (int ti = -22; ti < 22; ti++) {
            for (int tj = -22; tj < 22; tj++) {
                int n = rules.cell(ti * 64f, tj * 64f, 64f, out);
                for (int i = 0; i < n; i++) {
                    float y = out[i * TreeRules.F + 1];
                    int kind = (int) out[i * TreeRules.F + 4];
                    if (y < 60f) low[kind]++;
                    else if (y > 300f) high[kind]++;
                }
            }
        }
        System.out.println("[F-08] below 60 m: conifer/aspen/cottonwood " + low[0] + "/" + low[1] + "/" + low[2] + "; above 300 m: " + high[0] + "/" + high[1] + "/" + high[2]);
        assertTrue("valley trees are mostly deciduous", low[1] + low[2] > 3 * low[0]);
        assertTrue("aspen and cottonwood both occur", low[1] > 0 && low[2] > 0);
        assertEquals(0, high[1] + high[2]);
    }
}
