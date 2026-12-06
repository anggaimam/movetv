package com.wiggleplay.app.games.fishing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.wiggleplay.app.games.fishing.logic.FishBook;
import com.wiggleplay.app.games.fishing.logic.Lure;
import com.wiggleplay.app.games.fishing.logic.Species;

import org.junit.Test;

/** The Fish Book: first catch, best weight, favourite lure, save and load. */
public class FishBookTest {
    @Test
    public void firstCatchAddsAnEntryAndHeavierUpdatesTheBest() {
        FishBook b = new FishBook();
        assertTrue(b.record(Species.WALLEYE, 1.5f, Lure.JIG));
        assertFalse(b.record(Species.WALLEYE, 3.0f, Lure.SPOON));
        assertFalse(b.record(Species.WALLEYE, 2.0f, Lure.SPOON));
        assertEquals(3.0f, b.bestKg(Species.WALLEYE), 1e-4f);
        assertEquals(Lure.SPOON, b.favourite(Species.WALLEYE));
        assertEquals(3, b.countOf(Species.WALLEYE));
        assertEquals(1, b.size());
        assertNull(b.favourite(Species.COMMON_CARP));
        assertFalse(b.complete());
    }

    @Test
    public void serialiseParseRoundTrip() {
        FishBook b = new FishBook();
        b.record(Species.BROOK_TROUT, 0.8f, Lure.WORM);
        b.record(Species.NORTHERN_PIKE, 7.25f, Lure.PLUG);
        FishBook c = FishBook.parse(b.serialise(), 0);
        assertEquals(b.serialise(), c.serialise());
        assertEquals(7.25f, c.bestKg(Species.NORTHERN_PIKE), 1e-3f);
        assertEquals(Lure.PLUG, c.favourite(Species.NORTHERN_PIKE));
        assertEquals(b.mask(), c.mask());
    }

    @Test
    public void unknownIdsAndGarbageAreIgnoredAndOldMaskIsKept() {
        FishBook b = FishBook.parse("99:1.0:1:0,0,0,0,0,0;x;3:abc:1;2:1.5:2:0,1,0,0,0,0;", 1);
        assertTrue(b.has(Species.YELLOW_PERCH));   // from the old mask
        assertTrue(b.has(Species.RAINBOW_TROUT));
        assertFalse(b.has(Species.SMALLMOUTH_BASS));
        assertEquals(2, b.size());
        assertEquals(0f, b.bestKg(Species.YELLOW_PERCH), 0f);
    }

    @Test
    public void everySpeciesHasAHabitat() {
        for (Species s : Species.values()) assertTrue(s + " " + FishBook.habitat(s), FishBook.habitat(s).startsWith("found "));
        assertTrue(FishBook.habitat(Species.BROOK_TROUT).contains("stream mouths"));
    }
}
