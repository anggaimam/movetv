package com.wiggleplay.app.games.fishing.ui;

import com.wiggleplay.app.games.fishing.logic.Difficulty;
import com.wiggleplay.app.games.fishing.logic.Lure;
import com.wiggleplay.app.games.fishing.logic.Species;
import com.wiggleplay.app.games.fishing.logic.TackleTable;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Which lures get a green hint ring on the tackle screen (plain Java). Easy: every lure a fish of the spot likes at all (match 1 or 2).
 * Medium: only the best lures (match 2). Hard: only the best lures of species already in the Fish Book, so nothing at all until a species
 * has been caught once. A lure that no species of the spot likes is never marked, and nothing says "no bites" on any level.
 */
public final class TackleHints {
    private TackleHints() { }

    /** @return the least match that earns a hint on this level */
    private static int need(Difficulty d) {
        return d == Difficulty.EASY ? 1 : 2;
    }

    private static boolean counts(Species s, Lure l, Difficulty d, Set<Species> book) {
        if (d == Difficulty.HARD && (book == null || !book.contains(s))) return false;
        return TackleTable.match(s, l) >= need(d);
    }

    /**
     * @param spot the species of the spot (two)
     * @param d the level
     * @param book the species already caught (the Fish Book)
     * @return the lures to ring
     */
    public static Set<Lure> hinted(Species[] spot, Difficulty d, Set<Species> book) {
        Set<Lure> out = EnumSet.noneOf(Lure.class);
        if (spot == null) return out;
        for (Lure l : Lure.values()) {
            for (Species s : spot) {
                if (counts(s, l, d, book)) out.add(l);
            }
        }
        return out;
    }

    /**
     * @param l the lure
     * @param spot the species of the spot
     * @param d the level
     * @param book the Fish Book
     * @return the species this lure is hinted for, in spot order (empty when none)
     */
    public static List<Species> goodFor(Lure l, Species[] spot, Difficulty d, Set<Species> book) {
        List<Species> out = new ArrayList<>();
        if (spot == null) return out;
        for (Species s : spot) if (counts(s, l, d, book)) out.add(s);
        return out;
    }

    /**
     * @param l the lure
     * @param spot the species of the spot
     * @param d the level
     * @param book the Fish Book
     * @return for example "Good for: Rainbow Trout", or null when there is no hint
     */
    public static String goodForLine(Lure l, Species[] spot, Difficulty d, Set<Species> book) {
        List<Species> g = goodFor(l, spot, d, book);
        if (g.isEmpty()) return null;
        StringBuilder sb = new StringBuilder("Good for: ");
        for (int i = 0; i < g.size(); i++) sb.append(i > 0 ? ", " : "").append(g.get(i).label);
        return sb.toString();
    }
}
