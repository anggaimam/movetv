package com.wiggleplay.app.games.fishing.logic;

import java.util.Locale;

/**
 * F-16: the Fish Book (plain Java): for each of the eight species whether it has been caught, the best weight, how often each lure caught
 * it (the favourite lure is the one that caught it most) and how many were caught. Saved as text ({@link #serialise}) in the profile; an old
 * save that only has the species bit mask is read as "caught, no weight yet" ({@link #parse}).
 */
public final class FishBook {
    private static final int N = Species.values().length, L = Lure.values().length;
    private final boolean[] caught = new boolean[N];
    private final float[] best = new float[N];
    private final int[] count = new int[N];
    private final int[][] byLure = new int[N][L];

    /**
     * Records a catch.
     * @param s the species
     * @param kg its weight
     * @param lure the lure that caught it
     * @return true when it is the first of that species (the book gained a fish)
     */
    public boolean record(Species s, float kg, Lure lure) {
        int i = s.ordinal();
        boolean first = !caught[i];
        caught[i] = true;
        count[i]++;
        if (kg > best[i]) best[i] = kg;
        if (lure != null) byLure[i][lure.ordinal()]++;
        return first;
    }

    /** @return true when the species has been caught */
    public boolean has(Species s) { return caught[s.ordinal()]; }

    /** @return the best weight in kg (0 when unknown) */
    public float bestKg(Species s) { return best[s.ordinal()]; }

    /** @return how many of the species have been caught */
    public int countOf(Species s) { return count[s.ordinal()]; }

    /** @return the lure that caught the species most often, or null when not known */
    public Lure favourite(Species s) {
        int i = s.ordinal(), bi = -1;
        for (int l = 0; l < L; l++) if (byLure[i][l] > 0 && (bi < 0 || byLure[i][l] > byLure[i][bi])) bi = l;
        return bi < 0 ? null : Lure.values()[bi];
    }

    /** @return how many species are in the book */
    public int size() {
        int n = 0;
        for (boolean b : caught) if (b) n++;
        return n;
    }

    /** @return true when all eight are in */
    public boolean complete() { return size() == N; }

    /** @return the species caught as a bit mask by ordinal (what the tackle hints read) */
    public int mask() {
        int m = 0;
        for (int i = 0; i < N; i++) if (caught[i]) m |= 1 << i;
        return m;
    }

    /** @return the book as text: {@code ordinal:bestKg:count:l0,l1,..;} for every caught species */
    public String serialise() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < N; i++) {
            if (!caught[i]) continue;
            sb.append(i).append(':').append(String.format(Locale.US, "%.3f", best[i])).append(':').append(count[i]).append(':');
            for (int l = 0; l < L; l++) sb.append(l == 0 ? "" : ",").append(byLure[i][l]);
            sb.append(';');
        }
        return sb.toString();
    }

    /**
     * Reads a saved book; unknown or broken entries are ignored.
     * @param data the text from {@link #serialise} (may be null)
     * @param oldMask the older species bit mask (species in it but not in the text count as caught, with no weight)
     * @return the book
     */
    public static FishBook parse(String data, int oldMask) {
        FishBook b = new FishBook();
        if (data != null) {
            for (String e : data.split(";")) {
                String[] p = e.split(":");
                if (p.length < 3) continue;
                try {
                    int i = Integer.parseInt(p[0].trim());
                    if (i < 0 || i >= N) continue;
                    float bk = Math.max(0f, Float.parseFloat(p[1]));
                    int ct = Math.max(1, Integer.parseInt(p[2].trim()));
                    int[] lc = new int[L];
                    if (p.length > 3) {
                        String[] q = p[3].split(",");
                        for (int l = 0; l < L && l < q.length; l++) lc[l] = Math.max(0, Integer.parseInt(q[l].trim()));
                    }
                    b.caught[i] = true;
                    b.best[i] = bk;
                    b.count[i] = ct;
                    b.byLure[i] = lc;
                } catch (NumberFormatException ex) {
                    // a broken entry is skipped
                }
            }
        }
        for (int i = 0; i < N; i++) if ((oldMask & (1 << i)) != 0 && !b.caught[i]) {
            b.caught[i] = true;
            b.count[i] = 1;
        }
        return b;
    }

    /**
     * Where the species lives, from the spot table of the game (which kinds of spot hold it).
     * @param s the species
     * @return for example "found near stream mouths and at drop-offs"
     */
    public static String habitat(Species s) {
        String[] types = {"PIER", "BEACH", "DROPOFF", "BAY", "STREAM", "BASIN"};
        String[] words = {"by the piers", "off the beaches", "at drop-offs", "in the bays", "near stream mouths", "in the deep basin"};
        StringBuilder sb = new StringBuilder("found ");
        int n = 0;
        for (int t = 0; t < types.length; t++) {
            for (Species x : com.wiggleplay.app.games.fishing.SpotPlanner.speciesFor(types[t])) {
                if (x == s) {
                    sb.append(n++ == 0 ? "" : " and ").append(words[t]);
                    break;
                }
            }
        }
        return n == 0 ? "found in the lake" : sb.toString();
    }
}
