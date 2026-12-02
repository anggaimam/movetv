package com.wiggleplay.app.games.fishing.fish;

import com.wiggleplay.app.games.fishing.logic.Species;

/** Which mesh, how long and what colour each species is (plain Java). Mesh forward is +Z, lengths are the mesh lengths in metres. */
public final class SpeciesVisuals {
    /** Mesh levels: near about 3,200 triangles, mid about 1,000, far about 320. Perch, smallmouth and carp have a single level. */
    public static final int NEAR = 0, MID = 1, FAR = 2;

    private static final String[] BASE = {"fish_perch", "fish_brook_trout", "fish_rainbow_trout", "fish_smallmouth", "fish_walleye", "fish_carp", "fish_lake_trout", "fish_pike"};
    private static final boolean[] LEVELS = {false, true, true, false, true, false, true, true};
    /** Length of the mesh along Z, metres (from {@code index.json}; a test keeps this table honest). */
    private static final float[] LEN = {0.27f, 0.45f, 0.60f, 0.30f, 0.65f, 0.60f, 0.879f, 1.07f};

    private SpeciesVisuals() {
    }

    /**
     * The file name stem of a mesh.
     * @param s species
     * @param lod {@link #NEAR}, {@link #MID} or {@link #FAR} (ignored for species with a single level)
     * @return for example {@code fish_pike_mid}
     */
    public static String mesh(Species s, int lod) {
        int i = s.ordinal();
        if (!LEVELS[i]) return BASE[i];
        return BASE[i] + (lod <= NEAR ? "_near" : (lod == MID ? "_mid" : "_far"));
    }

    /**
     * @param s species
     * @return the stem of the painted texture of the species (for example {@code fish_pike})
     */
    public static String texture(Species s) {
        return BASE[s.ordinal()];
    }

    /**
     * @param s species
     * @return true when the species has near, mid and far meshes
     */
    public static boolean hasLevels(Species s) {
        return LEVELS[s.ordinal()];
    }

    /**
     * @param s species
     * @return the length of the mesh, metres
     */
    public static float meshLength(Species s) {
        return LEN[s.ordinal()];
    }

    /**
     * A size factor for one fish.
     * @param seed any number that stays with the fish
     * @return 0.85 to 1.2
     */
    public static float sizeFactor(long seed) {
        return 0.85f + 0.35f * unit(seed, 1);
    }

    /**
     * A colour jitter for one fish: the three channel multipliers, each within 6% of 1.
     * @param seed the fish
     * @param out receives r, g, b multipliers
     */
    public static void tint(long seed, float[] out) {
        float base = (unit(seed, 2) - 0.5f) * 0.10f;
        out[0] = 1f + base + (unit(seed, 3) - 0.5f) * 0.02f;
        out[1] = 1f + base + (unit(seed, 4) - 0.5f) * 0.02f;
        out[2] = 1f + base + (unit(seed, 5) - 0.5f) * 0.02f;
    }

    /**
     * The length of a school shadow. Real fish are small seen from a boat, so the shadow is the mesh length stretched to read as a dark shape.
     * @param s species
     * @param big true for the big one of the school
     * @return metres
     */
    public static float shadowLength(Species s, boolean big) {
        float l = 0.6f + 0.8f * meshLength(s);
        return big ? l * 1.3f : l;
    }

    /**
     * Length of one caught fish, metres: the mesh length times its size factor (weight and size agree because both come from the same seed).
     * @param s species
     * @param seed the fish
     * @return metres
     */
    public static float length(Species s, long seed) {
        return meshLength(s) * sizeFactor(seed);
    }

    /** A hash of (seed, k) in 0..1. */
    static float unit(long seed, int k) {
        long h = seed * 0x9E3779B97F4A7C15L + k * 0xBF58476D1CE4E5B9L;
        h ^= h >>> 31;
        h *= 0x94D049BB133111EBL;
        h ^= h >>> 29;
        return (h & 0xFFFFFF) / (float) 0x1000000;
    }
}
