package com.wiggleplay.app.games.fishing.fish;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.wiggleplay.app.AllocProbe;
import com.wiggleplay.app.games.fishing.logic.Species;

import java.io.File;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

public class FishTest {
    private static File meshDir() {
        for (String p : new String[] {"src/main/assets/fishing/meshes", "app/src/main/assets/fishing/meshes"}) {
            File d = new File(p);
            if (d.isDirectory()) return d;
        }
        throw new IllegalStateException("meshes not found from " + new File(".").getAbsolutePath());
    }

    @Test
    public void everyMeshExistsAndLengthTableMatchesTheIndex() throws Exception {
        String idx = new String(Files.readAllBytes(new File(meshDir(), "index.json").toPath()), "UTF-8");
        for (Species s : Species.values()) {
            for (int lod = 0; lod < 3; lod++) {
                String name = SpeciesVisuals.mesh(s, lod);
                assertTrue(name + " file", new File(meshDir(), name + ".mesh").isFile());
                Matcher m = Pattern.compile("\"" + name + "\": \\{[^}]*?\"sizeM\": \\[\\s*[-0-9.]+,\\s*[-0-9.]+,\\s*([-0-9.]+)").matcher(idx);
                assertTrue(name + " in index", m.find());
                float len = Float.parseFloat(m.group(1));
                assertEquals(name + " length", SpeciesVisuals.meshLength(s), len, 0.02f);
            }
        }
    }

    @Test
    public void singleLevelSpeciesShareOneMesh() {
        for (Species s : Species.values()) {
            if (SpeciesVisuals.hasLevels(s)) assertTrue(!SpeciesVisuals.mesh(s, 0).equals(SpeciesVisuals.mesh(s, 2)));
            else assertEquals(SpeciesVisuals.mesh(s, 0), SpeciesVisuals.mesh(s, 2));
        }
        assertEquals(3, countSingles());
    }

    private static int countSingles() {
        int n = 0;
        for (Species s : Species.values()) if (!SpeciesVisuals.hasLevels(s)) n++;
        return n;
    }

    @Test
    public void sizeAndColourVariationStayInTheirRanges() {
        float[] t = new float[3];
        float lo = 9f, hi = 0f;
        for (long seed = 0; seed < 5000; seed++) {
            float f = SpeciesVisuals.sizeFactor(seed);
            lo = Math.min(lo, f);
            hi = Math.max(hi, f);
            assertTrue(f >= 0.85f && f <= 1.2f);
            SpeciesVisuals.tint(seed, t);
            for (float c : t) assertTrue("tint " + c, c >= 0.94f && c <= 1.06f);
            assertEquals(f, SpeciesVisuals.sizeFactor(seed), 0f);
        }
        assertTrue("spread " + lo + " " + hi, lo < 0.88f && hi > 1.17f);
    }

    @Test
    public void bigShadowIsThirtyPercentLonger() {
        for (Species s : Species.values()) assertEquals(1.3f, SpeciesVisuals.shadowLength(s, true) / SpeciesVisuals.shadowLength(s, false), 1e-4f);
    }

    @Test
    public void wobbleIsStillAtTheNoseAndGrowsTowardsTheTail() {
        for (float t = 0f; t < 3f; t += 0.07f) assertEquals(0f, FishAnimator.bendAngle(0f, t, 35f, 3.2f), 1e-6f);
        float maxMid = 0f, maxTail = 0f;
        for (float t = 0f; t < 2f; t += 0.01f) {
            maxMid = Math.max(maxMid, Math.abs(FishAnimator.bendAngle(0.5f, t, 18f, 1.4f)));
            maxTail = Math.max(maxTail, Math.abs(FishAnimator.bendAngle(1f, t, 18f, 1.4f)));
        }
        assertEquals(Math.toRadians(18) * 0.5, maxMid, 0.01);
        assertEquals(Math.toRadians(18), maxTail, 0.01);
        // periodic in 1/f
        assertEquals(FishAnimator.bendAngle(0.7f, 0.3f, 18f, 1.4f), FishAnimator.bendAngle(0.7f, 0.3f + 1f / 1.4f, 18f, 1.4f), 1e-4f);
        // the shader sum agrees with the angle: offset is zero at the nose and bounded by the amplitude
        float amp = FishAnimator.lateralAmp(35f, 1f);
        for (float s = 0f; s <= 1f; s += 0.1f) assertTrue(Math.abs(FishAnimator.lateral(s, 1.234f, amp)) <= amp * s + 1e-6f);
        assertEquals(0f, FishAnimator.lateral(0f, 2f, amp), 1e-7f);
    }

    @Test
    public void schoolStaysInsideItsCircleAndMovesAtTheRightSpeed() {
        for (int count = 5; count <= 9; count++) {
            SchoolShadows sc = new SchoolShadows(count * 17L, count);
            float cx = 100f, cz = -50f, dt = 1f / 30f;
            float[] px = new float[count], pz = new float[count], pyaw = new float[count];
            sc.step(cx, cz, dt);
            for (int k = 0; k < count; k++) {
                px[k] = sc.x(k);
                pz[k] = sc.z(k);
                pyaw[k] = sc.yaw(k);
            }
            float maxTurn = 0f;
            for (int i = 0; i < 3000; i++) {
                sc.step(cx, cz, dt);
                for (int k = 0; k < count; k++) {
                    float dx = sc.x(k) - cx, dz = sc.z(k) - cz, r = (float) Math.sqrt(dx * dx + dz * dz);
                    assertTrue("radius " + r, r <= SchoolShadows.MAX_RADIUS && r >= 1.1f);
                    float depth = -sc.y(k);
                    assertTrue("depth " + depth, depth >= 0.29f && depth <= 0.61f);
                    float sp = (float) Math.hypot(sc.x(k) - px[k], sc.z(k) - pz[k]) / dt;
                    assertTrue("speed " + sp, sp >= 0.3f && sp <= 1.15f);
                    float d = sc.yaw(k) - pyaw[k];
                    while (d > Math.PI) d -= 6.2831853f;
                    while (d < -Math.PI) d += 6.2831853f;
                    maxTurn = Math.max(maxTurn, Math.abs(d));
                    px[k] = sc.x(k);
                    pz[k] = sc.z(k);
                    pyaw[k] = sc.yaw(k);
                }
            }
            assertTrue("smooth turning " + maxTurn, maxTurn <= 3f * dt + 1e-4f);
            assertTrue(sc.big(0) && !sc.big(1));
        }
    }

    @Test
    public void headingFollowsTheMovement() {
        SchoolShadows sc = new SchoolShadows(5L, 7);
        float dt = 1f / 30f;
        for (int i = 0; i < 200; i++) sc.step(0f, 0f, dt);
        float[] px = new float[7], pz = new float[7];
        for (int k = 0; k < 7; k++) {
            px[k] = sc.x(k);
            pz[k] = sc.z(k);
        }
        sc.step(0f, 0f, dt);
        for (int k = 0; k < 7; k++) {
            float vx = sc.x(k) - px[k], vz = sc.z(k) - pz[k];
            float dot = ((float) Math.sin(sc.yaw(k)) * vx + (float) Math.cos(sc.yaw(k)) * vz) / (float) Math.hypot(vx, vz);
            assertTrue("fish " + k + " dot " + dot, dot > 0.9f);
        }
    }

    @Test
    public void stepAllocatesNothing() {
        SchoolShadows sc = new SchoolShadows(3L, 9);
        for (int i = 0; i < 20000; i++) sc.step(1f, 2f, 0.033f);
        AllocProbe.bytes();
        long a = AllocProbe.bytes();
        if (a < 0) return;
        long probe = AllocProbe.bytes() - a;   // what the measuring itself costs
        a = AllocProbe.bytes();
        for (int i = 0; i < 2000; i++) sc.step(1f, 2f, 0.033f);
        long used = AllocProbe.bytes() - a - probe;
        assertTrue("allocated " + used, used <= 512L);   // 2000 steps; any per-step allocation would be 16 KB or more
    }
}
