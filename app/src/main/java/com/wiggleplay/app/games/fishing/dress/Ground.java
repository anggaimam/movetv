package com.wiggleplay.app.games.fishing.dress;

/** What the dressing rules need to know about the land (kept small so tests need no world files). */
public interface Ground {
    /** Mask bits, the same as {@code WorldData.M_*}. */
    int WATER = 1, BUILDING = 2, ROAD = 4, TRAIL = 8, SAND = 16, PIER = 32, FALL = 64;

    /** @return metres above the lake (negative on the lake bed) */
    float height(float x, float z);
    /** @return slope, rise over run */
    float slope(float x, float z);
    /** @return the mask bits under the point */
    int mask(float x, float z);
    /** @return signed distance to the shore, water negative */
    float shore(float x, float z);
    /** @return water depth in metres, 0 on land */
    float depth(float x, float z);
    /** @return distance to the nearest pier, metres (large when none) */
    float pierDist(float x, float z);
}
