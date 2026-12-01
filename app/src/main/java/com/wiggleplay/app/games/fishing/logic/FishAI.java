package com.wiggleplay.app.games.fishing.logic;

import java.util.Random;

/**
 * Where the hooked fish swims: a bouncing sweep across -1..+1 with optional darts. Seeded, allocation-free per frame.
 * The sweep speed depends on the species style (steady x0.8, darty x1, heavy x0.6 but wider).
 */
public final class FishAI {
    private final Random rnd;
    private float pos, dir = 1f, dartLeft, dartIn, dartDir;
    private float sweep, dartSpeed, bound, dartMin, dartMax, dartLenS;
    private boolean darts;

    /** @param rnd the seeded random */
    public FishAI(Random rnd) {
        this.rnd = rnd;
    }

    /**
     * Starts a new fish.
     * @param sp the species
     * @param d the level
     * @param t the tuning
     */
    public void start(Species sp, Difficulty d, FightTuning t) {
        float max = d == Difficulty.HARD ? t.speedHard : t.speedMedium;
        float mul = sp.style == Species.Style.STEADY ? 0.8f : (sp.style == Species.Style.HEAVY ? 0.6f : 1f);
        sweep = max * t.sweepFrac * mul;
        dartSpeed = Math.min(max * 1.6f, sweep * t.dartMul);
        bound = sp.style == Species.Style.HEAVY ? 0.9f : 0.8f;
        boolean dartStyle = sp.style == Species.Style.DARTY || (sp.style == Species.Style.HEAVY && sp.bursts);
        darts = dartStyle && (d == Difficulty.HARD || t.dartsOnMedium);
        float gap = sp.style == Species.Style.HEAVY ? 1.5f : 1f;
        dartMin = t.dartMinS * gap;
        dartMax = t.dartMaxS * gap;
        dartLeft = 0f;
        dartIn = dartMin + rnd.nextFloat() * (dartMax - dartMin);
        dartLenS = t.dartLenS;
        pos = (rnd.nextFloat() - 0.5f) * 0.6f;
        dir = rnd.nextBoolean() ? 1f : -1f;
    }

    /**
     * Moves the fish.
     * @param dt seconds
     * @return the new position, -1 (screen left) to +1
     */
    public float update(float dt) {
        if (dartLeft > 0f) {
            dartLeft -= dt;
            pos += dartDir * dartSpeed * dt;
        } else {
            pos += dir * sweep * dt;
            if (darts) {
                dartIn -= dt;
                if (dartIn <= 0f) {
                    dartLeft = dartLenS;
                    dartDir = rnd.nextBoolean() ? 1f : -1f;
                    dartIn = dartMin + rnd.nextFloat() * (dartMax - dartMin);
                }
            }
        }
        if (pos > bound) {
            pos = bound;
            dir = -1f;
            dartDir = -1f;
        } else if (pos < -bound) {
            pos = -bound;
            dir = 1f;
            dartDir = 1f;
        }
        return pos;
    }

    /** @return the fish position now */
    public float pos() {
        return pos;
    }

    /**
     * Nudges the fish (the magnet), kept inside the bounds.
     * @param p the new position
     */
    public void setPos(float p) {
        pos = Math.max(-bound, Math.min(bound, p));
    }
}
