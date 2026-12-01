package com.wiggleplay.app.games.fishing.logic;

/** Which lure each species likes (v3 match table): 2 loves, 1 okay, 0 ignores. */
public final class TackleTable {

    private TackleTable() { }

    // rows follow Species order; columns follow Lure order: Worm, Jig, Paddle, Plug, Spoon, Popper
    private static final int[][] MATCH = {
            {2, 2, 1, 0, 0, 0},   // Yellow Perch
            {2, 2, 0, 0, 1, 0},   // Brook Trout
            {1, 1, 2, 1, 2, 0},   // Rainbow Trout
            {1, 2, 1, 1, 0, 2},   // Smallmouth Bass
            {1, 2, 2, 1, 1, 0},   // Walleye
            {2, 1, 0, 0, 0, 0},   // Common Carp
            {0, 1, 1, 2, 2, 0},   // Lake Trout
            {0, 0, 1, 1, 2, 2},   // Northern Pike
    };

    /**
     * How much a species likes a lure.
     * @param s the species
     * @param l the lure
     * @return 0 (ignores) to 2 (loves)
     */
    public static int match(Species s, Lure l) {
        return MATCH[s.ordinal()][l.ordinal()];
    }
}
