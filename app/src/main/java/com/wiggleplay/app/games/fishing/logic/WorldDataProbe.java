package com.wiggleplay.app.games.fishing.logic;

import com.wiggleplay.app.games.fishing.world.WorldData;

/** {@link WorldProbe} over the real Waterton data. */
public final class WorldDataProbe implements WorldProbe {
    private final WorldData wd;

    /** @param wd the loaded world */
    public WorldDataProbe(WorldData wd) {
        this.wd = wd;
    }

    @Override
    public float distToLand(float x, float z) {
        if (!wd.isWater(x, z)) return 0f;
        return Math.max(0f, -wd.shoreDist(x, z));
    }
}
