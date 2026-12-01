package com.wiggleplay.app.games.fishing.dress;

import com.wiggleplay.app.games.fishing.world.WorldData;

import java.util.List;

/** {@link Ground} over the real Waterton data. */
public final class WorldGround implements Ground {
    private final WorldData wd;
    private final List<Pier> piers;

    /**
     * @param wd the world
     * @param piers the piers (for the distance rule), may be empty
     */
    public WorldGround(WorldData wd, List<Pier> piers) {
        this.wd = wd;
        this.piers = piers;
    }

    @Override public float height(float x, float z) { return wd.heightAt(x, z); }
    @Override public float slope(float x, float z) { return wd.slopeAt(x, z); }
    @Override public int mask(float x, float z) {
        int m = wd.maskAt(x, z);
        float dx = x - wd.hotelX, dz = z - wd.hotelZ;
        if (wd.hotelPadY() > 0f && dx * dx + dz * dz < 36f * 36f) m |= Ground.BUILDING;   // no trees or props on the hotel's grounds
        return m;
    }
    @Override public float shore(float x, float z) { return wd.shoreDist(x, z); }
    @Override public float depth(float x, float z) { return wd.depthAt(x, z); }

    @Override
    public float pierDist(float x, float z) {
        float best = 1e9f;
        for (int i = 0; i < piers.size(); i++) best = Math.min(best, piers.get(i).distance(x, z));
        return best;
    }
}
