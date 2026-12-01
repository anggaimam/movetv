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
        assertTrue(PropMeshes.PINE[0].triangles() <= 360);
        assertTrue(PropMeshes.PINE[1].triangles() <= 60);
        assertEquals(8, PropMeshes.PINE[2].triangles());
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
}
