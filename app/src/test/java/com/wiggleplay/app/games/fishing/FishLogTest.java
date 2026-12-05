package com.wiggleplay.app.games.fishing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;

import org.junit.Test;

/** The play log: nothing while off, one line per event and a summary while on, appended to the file. */
public class FishLogTest {
    @Test
    public void offKeepsNothing() {
        FishLog l = new FishLog();
        l.beginRound("Easy", 1f, 2f);
        l.event("catch", "Perch 0.30kg");
        assertEquals("", l.text());
        assertEquals("", l.endRound(10, 1, null));
    }

    @Test
    public void onCountsAndWrites() throws Exception {
        FishLog l = new FishLog();
        l.setEnabled(true);
        l.beginRound("Medium", 10f, -20f);
        l.tick(12f);
        l.event("spot", "id 3");
        l.event("cast", "power 0.80");
        l.fightTick(2f, true);
        l.fightTick(2f, false);
        l.event("catch", "Perch 0.30kg");
        l.endFight("landed");
        l.event("snap", "");
        File dir = Files.createTempDirectory("fl").toFile();
        String sum = l.endRound(40, 2, dir);
        assertTrue(sum, sum.contains("catches 1 snaps 1") && sum.contains("firstSpot 12s") && sum.contains("stars 2"));
        assertTrue(l.text().contains("on-zone 50%"));
        String file = new String(Files.readAllBytes(new File(dir, "fishing_log.txt").toPath()));
        assertTrue(file.contains("ROUND Medium") && file.contains("SUMMARY Medium"));
    }
}
