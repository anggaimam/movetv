package com.wiggleplay.app.games.fishing.logic;

/** What the fishing rules need to know about the lake (kept tiny so tests need no world files). */
public interface WorldProbe {
    /**
     * Distance to the nearest land.
     * @param x east, metres
     * @param z south, metres
     * @return 0 on land, otherwise the distance to the shore in metres (large in open water)
     */
    float distToLand(float x, float z);
}
