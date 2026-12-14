package com.wiggleplay.app.games.fishing;

import com.wiggleplay.app.games.fishing.logic.Difficulty;
import com.wiggleplay.app.games.fishing.logic.Species;
import com.wiggleplay.app.games.fishing.world.LakeMap;
import com.wiggleplay.app.games.fishing.world.SpotCatalog;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;

/**
 * Picks the four spots of a round from the candidates of the real lake (plain Java, deterministic per seed). The route is valid when the
 * first spot is near the start, each next spot is a hop from a previous one, no two spots are close, no type shows up more than twice, a
 * pier is used when one is near, and the water path along the route is short enough to sail in about 90 s. When the real data cannot
 * satisfy everything the planner relaxes the rules one step at a time and says how far it had to go in {@link Plan#relaxed}.
 */
public final class SpotPlanner {
    /** Candidates within this distance of the start are used. */
    public static final float RANGE = 700f;
    /** First spot band (the ticket says 150 to 250 m; the real data has nothing there, see the builder report). */
    public static final float FIRST_MIN = 60f, FIRST_MAX = 300f;
    /** Hop from a previous spot. */
    public static final float HOP_MIN = 150f, HOP_MAX = 350f;
    /** Closest two spots may be. */
    public static final float MIN_APART = 120f;
    /** Sailing time budget for the whole route, seconds. */
    public static final float ROUTE_S = 90f;
    /** Spots per round. */
    public static final int SPOTS = 4;

    /** One planned spot. */
    public static final class Spot {
        public int id;
        public String type;
        public float x, z, radius, depth;
        /** Two species that live here. */
        public Species[] species = new Species[2];
        /** Fish in the school, 5..9. */
        public int school;
        /** Index (0 or 1) of the species that has the big one. */
        public int bigSpecies;
        /** True once fished (its clues stop). */
        public boolean visited;
        /** True once fished at least once this round (stays; the chart shows it). */
        public boolean fished;
        /** Where the spot really is (the school is moved in front of the child while fishing; this is where the spot returns to). */
        public float homeX, homeZ;

        public boolean isPier() {
            return "PIER".equals(type);
        }
    }

    /** The result of {@link #plan}. */
    public static final class Plan {
        public final List<Spot> spots = new ArrayList<>();
        /** Water path length start to spot 1 to 2 to 3 to 4, metres. */
        public float routeMeters;
        /** 0 every rule held; 1 no route-time limit; 2 also no two-per-type limit; 3 also no hop rule. */
        public int relaxed;
    }

    private final LakeMap map;
    private final List<SpotCatalog.Spot> all;
    private final Map<Integer, float[]> fields = new HashMap<>();
    private final float[] startField;
    private final float sx, sz;

    /**
     * @param map the coarse lake
     * @param catalog the candidates
     * @param startX start east
     * @param startZ start south
     */
    public SpotPlanner(LakeMap map, SpotCatalog catalog, float startX, float startZ) {
        this.map = map;
        this.all = new ArrayList<>(catalog.spots());
        this.sx = startX;
        this.sz = startZ;
        this.startField = field(startX, startZ);
    }

    private int cell(float v) {
        return Math.round((v - map.cellX(0)) / LakeMap.CELL);
    }

    /** Dijkstra over the water cells (8 neighbours); metres from the given point. */
    private float[] field(float x, float z) {
        int n = map.size();
        float[] d = new float[n * n];
        java.util.Arrays.fill(d, Float.MAX_VALUE);
        float[] near = new float[2];
        if (!map.nearestWaterCell(x, z, near)) return d;
        int i0 = Math.max(0, Math.min(n - 1, cell(near[0]))), j0 = Math.max(0, Math.min(n - 1, cell(near[1])));
        PriorityQueue<float[]> q = new PriorityQueue<>(256, new java.util.Comparator<float[]>() {
            @Override
            public int compare(float[] a, float[] b) {
                return Float.compare(a[0], b[0]);
            }
        });
        d[j0 * n + i0] = 0f;
        q.add(new float[] {0f, i0, j0});
        while (!q.isEmpty()) {
            float[] c = q.poll();
            int i = (int) c[1], j = (int) c[2];
            if (c[0] > d[j * n + i]) continue;
            for (int dj = -1; dj <= 1; dj++) {
                for (int di = -1; di <= 1; di++) {
                    if (di == 0 && dj == 0) continue;
                    int a = i + di, b = j + dj;
                    if (a < 0 || b < 0 || a >= n || b >= n || !map.waterCell(a, b)) continue;
                    if (di != 0 && dj != 0 && (!map.waterCell(i + di, j) || !map.waterCell(i, j + dj))) continue;   // no corner cutting
                    float nd = c[0] + (di != 0 && dj != 0 ? 1.4142f : 1f) * LakeMap.CELL;
                    if (nd < d[b * n + a]) {
                        d[b * n + a] = nd;
                        q.add(new float[] {nd, a, b});
                    }
                }
            }
        }
        return d;
    }

    private float pathTo(float[] f, float x, float z) {
        int n = map.size();
        float[] near = new float[2];
        if (!map.nearestWaterCell(x, z, near)) return Float.MAX_VALUE;
        int i = Math.max(0, Math.min(n - 1, cell(near[0]))), j = Math.max(0, Math.min(n - 1, cell(near[1])));
        float v = f[j * n + i];
        return v == Float.MAX_VALUE ? v : v + (float) Math.hypot(near[0] - x, near[1] - z);
    }

    private float[] fieldOf(SpotCatalog.Spot s) {
        float[] f = fields.get(s.id);
        if (f == null) {
            f = field(s.x, s.z);
            fields.put(s.id, f);
        }
        return f;
    }

    private static float dist(SpotCatalog.Spot a, SpotCatalog.Spot b) {
        return (float) Math.hypot(a.x - b.x, a.z - b.z);
    }

    /**
     * Plans a round.
     * @param seed the round seed (the same seed always gives the same plan)
     * @param difficulty sets the cruise speed for the route-time rule
     * @param startX start east (must be the start given to the constructor, or any water point near it)
     * @param startZ start south
     * @return the plan with four spots
     */
    public Plan plan(long seed, Difficulty difficulty, float startX, float startZ) {
        float cruise = difficulty == Difficulty.EASY ? 9f : 10f;
        List<SpotCatalog.Spot> near = new ArrayList<>();
        boolean pier = false;
        for (SpotCatalog.Spot s : all) {
            if (Math.hypot(s.x - sx, s.z - sz) <= RANGE && pathTo(startField, s.x, s.z) < Float.MAX_VALUE) {
                near.add(s);
                if ("PIER".equals(s.type)) pier = true;
            }
        }
        Plan best = null;
        for (int stage = 0; stage <= 3 && best == null; stage++) {
            Random r = new Random(seed * 7919L + 13L);
            for (int attempt = 0; attempt < 400 && best == null; attempt++) {
                best = tryPick(near, r, stage, pier, ROUTE_S * cruise);
            }
        }
        if (best == null) {   // not even stage 3: take the four nearest that are far enough apart (cannot happen on the real data)
            best = new Plan();
            best.relaxed = 4;
            for (SpotCatalog.Spot s : near) {
                boolean ok = true;
                for (Spot p : best.spots) ok &= Math.hypot(p.x - s.x, p.z - s.z) >= MIN_APART;
                if (ok && best.spots.size() < SPOTS) best.spots.add(make(s, new Random(seed + s.id)));
            }
        }
        return best;
    }

    /**
     * Every fishing spot of the lake, with its species and school made from the seed (the same seed gives the same lake). Used by the game so
     * that all spots can be found whatever the start is; {@link Plan#routeMeters} is 0.
     * @param seed the round seed
     * @return the plan with all the spots
     */
    public Plan planAll(long seed) {
        Plan p = new Plan();
        Random r = new Random(seed * 7919L + 13L);
        for (SpotCatalog.Spot s : all) p.spots.add(make(s, r));
        return p;
    }

    private Plan tryPick(List<SpotCatalog.Spot> near, Random r, int stage, boolean needPier, float maxRoute) {
        List<SpotCatalog.Spot> pick = new ArrayList<>();
        List<SpotCatalog.Spot> firsts = new ArrayList<>();
        for (SpotCatalog.Spot s : near) {
            float d = (float) Math.hypot(s.x - sx, s.z - sz);
            if (d >= FIRST_MIN && d <= FIRST_MAX) firsts.add(s);
        }
        if (firsts.isEmpty()) {
            SpotCatalog.Spot nearest = null;
            for (SpotCatalog.Spot s : near) if (nearest == null || Math.hypot(s.x - sx, s.z - sz) < Math.hypot(nearest.x - sx, nearest.z - sz)) nearest = s;
            if (nearest != null) firsts.add(nearest);
        }
        if (firsts.isEmpty()) return null;
        pick.add(firsts.get(r.nextInt(firsts.size())));
        while (pick.size() < SPOTS) {
            List<SpotCatalog.Spot> opts = new ArrayList<>();
            for (SpotCatalog.Spot s : near) {
                if (pick.contains(s)) continue;
                boolean apart = true, hop = false;
                int same = 0;
                for (SpotCatalog.Spot p : pick) {
                    float d = dist(s, p);
                    apart &= d >= MIN_APART;
                    if (d >= HOP_MIN && d <= HOP_MAX) hop = true;
                    if (p.type.equals(s.type)) same++;
                }
                if (!apart) continue;
                if (stage < 3 && !hop) continue;
                if (stage < 2 && same >= 2) continue;
                opts.add(s);
            }
            if (opts.isEmpty()) return null;
            pick.add(opts.get(r.nextInt(opts.size())));
        }
        if (needPier) {
            boolean has = false;
            for (SpotCatalog.Spot s : pick) has |= "PIER".equals(s.type);
            if (!has) return null;
        }
        float route = pathTo(startField, pick.get(0).x, pick.get(0).z);
        for (int i = 1; i < pick.size(); i++) {
            float[] f = fieldOf(pick.get(i - 1));
            route += pathTo(f, pick.get(i).x, pick.get(i).z);
        }
        if (route >= Float.MAX_VALUE / 2f) return null;
        if (stage == 0 && route > maxRoute) return null;
        Plan p = new Plan();
        p.relaxed = stage;
        p.routeMeters = route;
        for (SpotCatalog.Spot s : pick) p.spots.add(make(s, r));
        return p;
    }

    private static Spot make(SpotCatalog.Spot c, Random r) {
        Spot s = new Spot();
        s.id = c.id;
        s.type = c.type;
        s.x = c.x;
        s.z = c.z;
        s.homeX = c.x;
        s.homeZ = c.z;
        s.radius = c.radius;
        s.depth = c.depth;
        Species[] pool = speciesFor(c.type);
        int a = r.nextInt(pool.length), b = (a + 1 + r.nextInt(pool.length - 1)) % pool.length;
        s.species[0] = pool[a];
        s.species[1] = pool[b];
        s.school = 5 + r.nextInt(5);
        s.bigSpecies = r.nextInt(2);
        return s;
    }

    /**
     * @param type PIER, BEACH, DROPOFF, BAY, STREAM or BASIN
     * @return the species that live at that kind of spot (v3 table)
     */
    public static Species[] speciesFor(String type) {
        switch (type) {
            case "PIER":
                return new Species[] {Species.YELLOW_PERCH, Species.SMALLMOUTH_BASS};
            case "BEACH":
                return new Species[] {Species.COMMON_CARP, Species.YELLOW_PERCH};
            case "DROPOFF":
                return new Species[] {Species.SMALLMOUTH_BASS, Species.RAINBOW_TROUT, Species.WALLEYE};
            case "BAY":
                return new Species[] {Species.YELLOW_PERCH, Species.NORTHERN_PIKE};
            case "STREAM":
                return new Species[] {Species.BROOK_TROUT, Species.RAINBOW_TROUT};
            default:
                return new Species[] {Species.LAKE_TROUT, Species.WALLEYE};
        }
    }
}
