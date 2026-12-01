package com.wiggleplay.app.games.fishing.logic;

/** One landed fish. */
public final class Catch {
    /** The species. */
    public Species species;
    /** Weight in kilograms. */
    public float weightKg;
    /** Weight fraction in its range (0 to 1). */
    public float weightU;
    /** True for the big one (top 20% of the range). */
    public boolean big;
    /** Lure match 0 to 2. */
    public int match;
    /** Points scored (at least 1). */
    public int points;
}
