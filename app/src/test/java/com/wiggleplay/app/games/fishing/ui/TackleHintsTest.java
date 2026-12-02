package com.wiggleplay.app.games.fishing.ui;

import static org.junit.Assert.*;

import com.wiggleplay.app.games.fishing.logic.Difficulty;
import com.wiggleplay.app.games.fishing.logic.Lure;
import com.wiggleplay.app.games.fishing.logic.Species;
import com.wiggleplay.app.games.fishing.logic.TackleTable;

import java.util.EnumSet;
import java.util.Set;
import org.junit.Test;

public class TackleHintsTest {
    private static Set<Lure> expect(Species[] spot, int need, Set<Species> only) {
        Set<Lure> e = EnumSet.noneOf(Lure.class);
        for (Lure l : Lure.values()) for (Species s : spot) if ((only == null || only.contains(s)) && TackleTable.match(s, l) >= need) e.add(l);
        return e;
    }

    @Test
    public void everySpeciesPairLevelAndBookState() {
        Species[] all = Species.values();
        for (Species a : all) {
            for (Species b : all) {
                if (a == b) continue;
                Species[] spot = {a, b};
                Set<Species> none = EnumSet.noneOf(Species.class), onlyA = EnumSet.of(a), both = EnumSet.of(a, b);
                for (Set<Species> book : java.util.Arrays.asList(none, onlyA, both)) {
                    assertEquals(expect(spot, 1, null), TackleHints.hinted(spot, Difficulty.EASY, book));
                    assertEquals(expect(spot, 2, null), TackleHints.hinted(spot, Difficulty.MEDIUM, book));
                    assertEquals(expect(spot, 2, book), TackleHints.hinted(spot, Difficulty.HARD, book));
                }
                assertTrue("Hard with an empty book gives nothing", TackleHints.hinted(spot, Difficulty.HARD, none).isEmpty());
            }
        }
    }

    @Test
    public void hardUsesOnlyTheCaughtSpeciesAndTheLineNamesThem() {
        Species[] spot = {Species.RAINBOW_TROUT, Species.NORTHERN_PIKE};
        Set<Species> book = EnumSet.of(Species.NORTHERN_PIKE);
        Set<Lure> h = TackleHints.hinted(spot, Difficulty.HARD, book);
        assertEquals(EnumSet.of(Lure.SPOON, Lure.POPPER), h);
        assertEquals("Good for: Northern Pike", TackleHints.goodForLine(Lure.POPPER, spot, Difficulty.HARD, book));
        assertNull(TackleHints.goodForLine(Lure.WORM, spot, Difficulty.HARD, book));
        assertEquals("Good for: Rainbow Trout, Northern Pike", TackleHints.goodForLine(Lure.SPOON, spot, Difficulty.MEDIUM, book));
    }

    @Test
    public void nothingIsHintedForALureNoFishLikes() {
        Species[] spot = {Species.COMMON_CARP, Species.YELLOW_PERCH};
        assertFalse(TackleHints.hinted(spot, Difficulty.EASY, EnumSet.noneOf(Species.class)).contains(Lure.POPPER));
        assertNull(TackleHints.goodForLine(Lure.POPPER, spot, Difficulty.EASY, EnumSet.noneOf(Species.class)));
    }
}
