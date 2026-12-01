package com.wiggleplay.app.games.fishing.logic;

/** The three levels and every number that differs between them (one table, so F-15 tunes in one place). */
public enum Difficulty {
    /** No aim zone, the line never snaps, easy pull. */
    EASY(false, 0f, 0f, 1f, 2.0f, 12),
    /** Aim zone, snap after 2.5 s of full tension. */
    MEDIUM(true, 0.35f, 2.5f, 1f, 2.0f, 14),
    /** Narrower zone, snap after 1.6 s of full tension, points x1.25. */
    HARD(true, 0.5f, 1.6f, 1.25f, 2.0f, 16);

    /** True when the fight has an aim zone (Medium, Hard). */
    public final boolean zone;
    /** Tension rise per second while off target. */
    public final float tensionRise;
    /** Seconds at full tension before the line snaps (0 = never). */
    public final float snapS;
    /** Points multiplier. */
    public final float pointMul;
    /** Length of the bite window in seconds. */
    public final float biteWindowS;
    /** Pace floor for the star rule (points; a placeholder until F-15). */
    public final int paceFloor;

    Difficulty(boolean zone, float tensionRise, float snapS, float pointMul, float biteWindowS, int paceFloor) {
        this.zone = zone;
        this.tensionRise = tensionRise;
        this.snapS = snapS;
        this.pointMul = pointMul;
        this.biteWindowS = biteWindowS;
        this.paceFloor = paceFloor;
    }

    /** @return true on Easy (the pull detector uses its 0.35 sw rule) */
    public boolean easyPull() {
        return this == EASY;
    }
}
