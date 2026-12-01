package com.wiggleplay.app.games.fishing.logic;

import static org.junit.Assert.*;

import java.lang.management.ManagementFactory;
import java.util.Random;
import org.junit.Assume;
import org.junit.Test;

/** The per-frame methods must not allocate: measured with the JVM's per-thread allocation counter. */
public class NoAllocationTest {

    @Test
    public void updateAllocatesNothingWhileLuringAndFighting() {
        java.lang.management.ThreadMXBean bean = ManagementFactory.getThreadMXBean();
        Assume.assumeTrue(bean instanceof com.sun.management.ThreadMXBean);
        com.sun.management.ThreadMXBean mx = (com.sun.management.ThreadMXBean) bean;
        Assume.assumeTrue(mx.isThreadAllocatedMemorySupported());
        mx.setThreadAllocatedMemoryEnabled(true);
        long id = Thread.currentThread().getId();

        FishingLogic fl = new FishingLogic(new Random(3), FishingSim.OPEN);
        fl.setDifficulty(Difficulty.HARD);
        fl.setBoat(0f, 0f, 0f);
        fl.setSpot(0f, 15f, Species.NORTHERN_PIKE, Species.LAKE_TROUT);
        fl.setLure(Lure.PLUG);
        fl.onCast(0.62f, 0f, false);
        for (int i = 0; i < 400; i++) fl.update(1f / 60f, 0f, 0.9f, 0f);   // warm up (also reaches the bite)
        long before = mx.getThreadAllocatedBytes(id);
        int fightFrames = 0;
        for (int i = 0; i < 60 * 40; i++) {
            if (fl.state() == FishingState.BITE) fl.onPull();            // one Catch is made per hooked fish: outside the count
            long b = mx.getThreadAllocatedBytes(id);
            float fp = fl.state() == FishingState.FIGHT ? fl.fight().fishPos() : 0f;
            if (fl.state() == FishingState.FIGHT) fightFrames++;
            if (i % 40 == 0) fl.onCycle();
            fl.update(1f / 60f, 0.8f, 0.9f, fp);
            long a = mx.getThreadAllocatedBytes(id);
            if (a - b > 64) fail("update allocated " + (a - b) + " bytes in state " + fl.state() + " at frame " + i);
        }
        assertTrue(fightFrames > 100);
        assertTrue(before >= 0);
    }
}
