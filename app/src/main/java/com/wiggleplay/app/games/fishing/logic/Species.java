package com.wiggleplay.app.games.fishing.logic;

/** The eight fish: base points, size, fight style, weight range and how many cycles reel them in. */
public enum Species {
    YELLOW_PERCH("Yellow Perch", 1, Style.STEADY, false, false, 0.1f, 0.5f, 6, 8),
    BROOK_TROUT("Brook Trout", 2, Style.DARTY, false, false, 0.2f, 1.0f, 6, 8),
    RAINBOW_TROUT("Rainbow Trout", 2, Style.DARTY, false, true, 0.5f, 3.0f, 8, 11),
    SMALLMOUTH_BASS("Smallmouth Bass", 2, Style.DARTY, false, false, 0.5f, 3.0f, 8, 11),
    WALLEYE("Walleye", 3, Style.STEADY, false, false, 1.0f, 5.0f, 8, 11),
    COMMON_CARP("Common Carp", 3, Style.HEAVY, false, false, 3.0f, 12.0f, 11, 14),
    LAKE_TROUT("Lake Trout", 4, Style.HEAVY, false, false, 3.0f, 12.0f, 11, 14),
    NORTHERN_PIKE("Northern Pike", 4, Style.HEAVY, true, false, 2.0f, 10.0f, 11, 14);

    /** How the fish swims while hooked. */
    public enum Style { STEADY, DARTY, HEAVY }

    /** Cycles needed for the big one (top 20% of the weight range). */
    public static final int BIG_CYCLES = 16;

    /** Display name. */
    public final String label;
    /** Base points. */
    public final int basePoints;
    /** Fight style. */
    public final Style style;
    /** True when a heavy fish also makes sudden bursts (pike). */
    public final boolean bursts;
    /** True when the fish leaps (F-11 draws it). */
    public final boolean leaps;
    /** Weight range in kg. */
    public final float minKg, maxKg;
    /** Cycles to land at the lowest and highest weight. */
    public final int cyclesMin, cyclesMax;

    Species(String label, int basePoints, Style style, boolean bursts, boolean leaps, float minKg, float maxKg,
            int cyclesMin, int cyclesMax) {
        this.label = label;
        this.basePoints = basePoints;
        this.style = style;
        this.bursts = bursts;
        this.leaps = leaps;
        this.minKg = minKg;
        this.maxKg = maxKg;
        this.cyclesMin = cyclesMin;
        this.cyclesMax = cyclesMax;
    }

    /**
     * Weight for a weight fraction.
     * @param u 0 (smallest) to 1 (largest)
     * @return kilograms
     */
    public float weightKg(float u) {
        return minKg + (maxKg - minKg) * u;
    }

    /**
     * Cycles needed to land a fish of a given weight fraction.
     * @param u 0 to 1
     * @return 6 to 14, or {@link #BIG_CYCLES} for the big one (u at or above 0.8)
     */
    public int cyclesNeeded(float u) {
        if (u >= 0.8f) return BIG_CYCLES;
        return Math.round(cyclesMin + (cyclesMax - cyclesMin) * (u / 0.8f));
    }
}
