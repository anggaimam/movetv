package com.wiggleplay.app.games.fishing;

import static org.junit.Assert.*;

import com.wiggleplay.app.games.fishing.logic.Difficulty;
import com.wiggleplay.app.games.fishing.world.LakeMap;
import com.wiggleplay.app.games.fishing.world.SpotCatalog;
import com.wiggleplay.app.games.fishing.world.WorldData;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import org.junit.BeforeClass;
import org.junit.Test;

public class SpotPlannerTest {
    private static SpotPlanner planner;
    private static LakeMap map;
    private static WorldData wd;

    @BeforeClass
    public static void load() throws IOException {
        RealWorld.load();
        wd = RealWorld.wd;
        map = new LakeMap(wd);
        planner = new SpotPlanner(map, new SpotCatalog(wd.spotsJson, wd), wd.startX, wd.startZ);
    }

    @Test
    public void hundredSeedsThreeDifficulties() {
        int[] stages = new int[5];
        int under90 = 0, total = 0, firstOk = 0, pierSeeds = 0;
        float worst = 0f, sum = 0f;
        Map<String, Integer> typeUse = new HashMap<>();
        for (Difficulty d : new Difficulty[] {Difficulty.EASY, Difficulty.MEDIUM, Difficulty.HARD}) {
            for (long seed = 0; seed < 100; seed++) {
                SpotPlanner.Plan p = planner.plan(seed, d, wd.startX, wd.startZ);
                assertEquals(4, p.spots.size());
                stages[p.relaxed]++;
                Map<String, Integer> kinds = new HashMap<>();
                boolean pier = false;
                for (int i = 0; i < 4; i++) {
                    SpotPlanner.Spot s = p.spots.get(i);
                    assertTrue("water", wd.isWater(s.x, s.z) || s.isPier() || wd.shoreDist(s.x, s.z) < 12f);
                    assertTrue(s.school >= 5 && s.school <= 9);
                    assertNotNull(s.species[0]);
                    assertNotNull(s.species[1]);
                    assertNotSame(s.species[0], s.species[1]);
                    for (int k = i + 1; k < 4; k++) {
                        SpotPlanner.Spot o = p.spots.get(k);
                        assertTrue(Math.hypot(s.x - o.x, s.z - o.z) >= SpotPlanner.MIN_APART);
                    }
                    kinds.merge(s.type, 1, Integer::sum);
                    typeUse.merge(s.type, 1, Integer::sum);
                    pier |= s.isPier();
                }
                if (p.relaxed < 2) for (int c : kinds.values()) assertTrue(c <= 2);
                SpotPlanner.Spot f = p.spots.get(0);
                double fd = Math.hypot(f.x - wd.startX, f.z - wd.startZ);
                if (fd >= SpotPlanner.FIRST_MIN && fd <= SpotPlanner.FIRST_MAX) firstOk++;
                if (pier) pierSeeds++;
                float cruise = d == Difficulty.EASY ? 9f : 10f;
                float t = p.routeMeters / cruise;
                if (t <= 90f) under90++;
                worst = Math.max(worst, t);
                sum += t;
                total++;
                SpotPlanner.Plan again = planner.plan(seed, d, wd.startX, wd.startZ);
                for (int i = 0; i < 4; i++) {
                    assertEquals(p.spots.get(i).id, again.spots.get(i).id);
                    assertSame(p.spots.get(i).species[0], again.spots.get(i).species[0]);
                    assertEquals(p.spots.get(i).school, again.spots.get(i).school);
                }
            }
        }
        System.out.println("[F-09] plans " + total + ": relaxed stage counts 0/1/2/3/4 = " + stages[0] + "/" + stages[1] + "/" + stages[2] + "/" + stages[3] + "/" + stages[4]
                + "; first spot in 60-300 m: " + firstOk + "; with a pier: " + pierSeeds + "; route <= 90 s: " + under90 + "/" + total
                + " (mean " + Math.round(sum / total) + " s, worst " + Math.round(worst) + " s); spot types used " + typeUse);
        assertEquals(total, firstOk);
        assertTrue(under90 >= total * 0.95);
        assertTrue(pierSeeds >= total * 0.9);
    }

    @Test
    public void differentSeedsGiveDifferentRoutes() {
        java.util.HashSet<String> routes = new java.util.HashSet<>();
        for (long s = 0; s < 40; s++) {
            SpotPlanner.Plan p = planner.plan(s, Difficulty.MEDIUM, wd.startX, wd.startZ);
            StringBuilder sb = new StringBuilder();
            for (SpotPlanner.Spot x : p.spots) sb.append(x.id).append(',');
            routes.add(sb.toString());
        }
        System.out.println("[F-09] distinct routes in 40 seeds: " + routes.size());
        assertTrue(routes.size() >= 8);
    }

    @Test
    public void speciesFitTheType() {
        for (String t : new String[] {"PIER", "BEACH", "DROPOFF", "BAY", "STREAM", "BASIN"}) assertTrue(SpotPlanner.speciesFor(t).length >= 2);
    }
}
