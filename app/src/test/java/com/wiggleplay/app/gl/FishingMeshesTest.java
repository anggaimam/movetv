package com.wiggleplay.app.gl;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Loads every Gone Fishing .mesh (made by tools/fishing_assets.py) with the app's own reader and checks limits. Plain Java. */
public class FishingMeshesTest {

    private static File dir() {
        File d = new File("src/main/assets/fishing/meshes");
        if (!d.isDirectory()) d = new File("app/src/main/assets/fishing/meshes");
        assertTrue("fishing meshes folder is missing", d.isDirectory());
        return d;
    }

    private static MeshData load(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            return MeshData.read(in);
        }
    }

    private static int limit(String name) {
        if (name.equals("ship")) return 8000;
        if (name.equals("ship_lod1")) return 2500;
        if (name.equals("ship_skin")) return 8000;
        if (name.equals("ship_skin_lod1")) return 2500;
        if (name.equals("rod")) return 2250;
        if (name.equals("rod_crank")) return 250;
        if (name.equals("rod_ergin")) return 8000;
        if (name.equals("rod_ergin_crank")) return 450;
        if (name.equals("rod_head")) return 8600;
        if (name.equals("rod_head_crank")) return 1300;
        if (name.startsWith("hand_")) return 4000;
        if (name.equals("lure_hardbait")) return 900;
        if (name.equals("lure_paddletail")) return 700;
        if (name.equals("lure_grub")) return 400;
        if (name.equals("lure_zighead")) return 500;
        if (name.equals("lure_hook")) return 250;
        if (name.equals("lure_sinker")) return 200;
        if (name.equals("lure_spoon")) return 350;
        if (name.startsWith("lure_")) return 300;
        if (name.equals("fish_walleye_near")) return 4300;
        if (name.endsWith("_near")) return 3300;
        if (name.endsWith("_mid")) return 1050;
        if (name.endsWith("_far")) return 340;
        return 2500;     // perch, smallmouth, carp (single level)
    }

    @Test
    public void everyMeshLoadsAndStaysInItsTriangleLimit() throws IOException {
        File[] files = dir().listFiles((d, n) -> n.endsWith(".mesh"));
        assertTrue("no .mesh files", files != null && files.length >= 30);
        long bytes = 0;
        for (File f : files) {
            MeshData m = load(f);
            String name = f.getName().replace(".mesh", "");
            assertTrue(name + " has no parts", m.parts.length > 0);
            assertTrue(name + " has " + m.triangleCount() + " triangles (limit " + limit(name) + ")", m.triangleCount() <= limit(name));
            assertTrue(name + " is empty", m.triangleCount() > 0);
            bytes += f.length();
        }
        assertTrue("fishing meshes use " + bytes + " bytes (limit 3.3 MB, the painted ship skin meshes included)", bytes <= 3_300_000L);
    }

    @Test
    public void shipFacesForwardAndIsAboutEightAndAHalfMetresLong() throws IOException {
        MeshData m = load(new File(dir(), "ship.mesh"));
        float minZ = 1e9f, maxZ = -1e9f, minY = 1e9f, maxX = -1e9f, minX = 1e9f;
        for (MeshData.Part p : m.parts) {
            for (int i = 0; i < p.vertexCount; i++) {
                float x = p.vertices[i * 8], y = p.vertices[i * 8 + 1], z = p.vertices[i * 8 + 2];
                minZ = Math.min(minZ, z);
                maxZ = Math.max(maxZ, z);
                minY = Math.min(minY, y);
                minX = Math.min(minX, x);
                maxX = Math.max(maxX, x);
            }
        }
        assertEquals("ship length", 8.5f, maxZ - minZ, 0.3f);
        assertEquals("keel", -0.6f, minY, 0.1f);
        assertEquals("centred in x", 0f, (minX + maxX) / 2f, 0.1f);
        assertEquals("centred in z", 0f, (minZ + maxZ) / 2f, 0.1f);
        assertTrue("ship has a light part", m.partIndex("light") >= 0);
    }

    @Test
    public void indexListsRampsAndEveryMeshFile() throws IOException {
        String json = new String(Files.readAllBytes(new File(dir(), "index.json").toPath()), "UTF-8");
        Matcher r = Pattern.compile("\"swatch\":\\s*(\\d+)").matcher(json);
        List<Integer> swatches = new ArrayList<>();
        while (r.find()) swatches.add(Integer.parseInt(r.group(1)));
        assertTrue("ramps listed", swatches.size() >= 20);
        for (int s : swatches) assertTrue("swatch " + s + " must stay inside the 224 palette blocks", s >= 0 && s < PaletteSwatches.MAX);
        Matcher f = Pattern.compile("\"file\":\\s*\"([^\"]+\\.mesh)\"").matcher(json);
        int n = 0;
        while (f.find()) {
            assertTrue(f.group(1) + " is listed in index.json but missing", new File(dir(), f.group(1)).exists());
            n++;
        }
        assertTrue("index lists the meshes", n >= 30);
    }

    @Test
    public void markersFileHasTheContractMarkers() throws IOException {
        String json = new String(Files.readAllBytes(new File(dir(), "markers.json").toPath()), "UTF-8");
        for (String k : new String[] {"pov", "anchorPoint", "lamp", "wakeLeft", "wakeRight", "sternChurn", "bowSpray", "grip", "tip",
                "reelPivot", "crankArmEnd", "eyeletA", "hookPoint"}) {
            assertTrue("marker " + k + " missing", json.contains("\"" + k + "\""));
        }
    }

    @Test
    public void everyVertexUsesAFishingRampBlock() throws IOException {
        // uv v must be the centre of a swatch block (rows 1..7 of 16 px: v = (16 (1 + i/32) + 8) / 512)
        File[] files = dir().listFiles((d, n) -> n.endsWith(".mesh"));
        for (File f : files) {
            if (f.getName().startsWith("fish_") || f.getName().startsWith("ship_skin")) continue;   // the fish and the painted ship carry textures with their own UVs
            MeshData m = load(f);
            for (MeshData.Part p : m.parts) {
                for (int i = 0; i < p.vertexCount; i++) {
                    float v = p.vertices[i * 8 + 7] * 512f;
                    float row = (v - 8f) / 16f - 1f;
                    assertEquals(f.getName() + " vertex v is not at a swatch block centre", Math.round(row), row, 0.01f);
                    assertTrue(f.getName() + " swatch row out of range", row > -0.01f && row < 7.01f);
                }
            }
        }
    }
}
