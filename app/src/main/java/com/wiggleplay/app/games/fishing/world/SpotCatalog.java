package com.wiggleplay.app.games.fishing.world;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** The fishing spot candidates of {@code spots_candidates.json}, filtered to usable ones (the final choice is F-09). */
public final class SpotCatalog {
    /** One candidate. */
    public static final class Spot {
        public int id;
        public String type;
        public float x, z, depth, radius, score, distFromStart;
    }

    private final List<Spot> spots = new ArrayList<>();
    private final List<float[]> landmarks = new ArrayList<>();

    /**
     * Parses and filters the candidates: kept are spots inside the play circle with a radius, on water or a pier.
     * @param json the file text
     * @param wd the world, for the water and play circle checks
     */
    @SuppressWarnings("unchecked")
    public SpotCatalog(String json, WorldData wd) {
        Object root = MiniJson.parse(json);
        for (Object o : (List<Object>) MiniJson.get(root, "spots")) {
            Spot s = new Spot();
            s.id = (int) MiniJson.num(o, "id", -1);
            s.type = MiniJson.str(o, "type", "?");
            s.x = (float) MiniJson.num(o, "x", 0);
            s.z = (float) MiniJson.num(o, "z", 0);
            s.depth = (float) MiniJson.num(o, "depth", 0);
            s.radius = (float) MiniJson.num(o, "radius", 0);
            s.score = (float) MiniJson.num(o, "score", 0);
            s.distFromStart = (float) MiniJson.num(o, "distFromStart", 0);
            boolean wet = wd.isWater(s.x, s.z) || "PIER".equals(s.type);
            if (s.radius > 0f && wd.isInsidePlay(s.x, s.z) && wet) spots.add(s);
        }
        Collections.sort(spots, new Comparator<Spot>() {
            @Override
            public int compare(Spot a, Spot b) {
                return Float.compare(b.score, a.score);
            }
        });
        Object lm = MiniJson.get(root, "landmarks");
        if (lm != null) {
            for (Object o : (List<Object>) lm) {
                landmarks.add(new float[] {(float) MiniJson.num(o, "x", 0), (float) MiniJson.num(o, "z", 0)});
            }
        }
    }

    /** @return the usable spots, best score first */
    public List<Spot> spots() {
        return spots;
    }

    /** @return the landmark positions as {x, z} pairs */
    public List<float[]> landmarks() {
        return landmarks;
    }

    /**
     * Spots of one type.
     * @param type for example "PIER"
     * @return a new list
     */
    public List<Spot> ofType(String type) {
        List<Spot> r = new ArrayList<>();
        for (Spot s : spots) if (s.type.equals(type)) r.add(s);
        return r;
    }
}
