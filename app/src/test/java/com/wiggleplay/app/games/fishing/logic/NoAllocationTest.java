package com.wiggleplay.app.games.fishing.logic;

import static org.junit.Assert.*;

import java.lang.reflect.Method;
import java.util.Random;
import org.junit.Assume;
import org.junit.Test;

/** The per-frame methods must not allocate: measured with the JVM's per-thread allocation counter. */
public class NoAllocationTest {

    private interface Counter { long bytes(); }

    @Test
    public void updateAllocatesNothingWhileLuringAndFighting() {
        // reflection: the Android unit-test classpath has no java.lang.management at compile time
        final Object mx;
        final Method alloc;
        long idv;
        try {
            Object bean = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null);
            Class<?> sun = Class.forName("com.sun.management.ThreadMXBean");
            Assume.assumeTrue(sun.isInstance(bean));
            sun.getMethod("setThreadAllocatedMemoryEnabled", boolean.class).invoke(bean, true);
            mx = bean;
            alloc = sun.getMethod("getThreadAllocatedBytes", long.class);
            idv = Thread.currentThread().getId();
            alloc.invoke(mx, idv);
        } catch (Exception | LinkageError e) {
            Assume.assumeNoException(e);
            return;
        }
        final long id = idv;
        Counter c = new Counter() {
            @Override public long bytes() {
                try {
                    return (Long) alloc.invoke(mx, id);
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }
        };

        FishingLogic fl = new FishingLogic(new Random(3), FishingSim.OPEN);
        fl.setDifficulty(Difficulty.HARD);
        fl.setBoat(0f, 0f, 0f);
        fl.setSpot(0f, 15f, Species.NORTHERN_PIKE, Species.LAKE_TROUT);
        fl.setLure(Lure.PLUG);
        fl.onCast(0.62f, 0f, false);
        for (int i = 0; i < 400; i++) fl.update(1f / 60f, 0f, 0.9f, 0f);   // warm up (also reaches the bite)
        int fightFrames = 0, hooks = 0;
        long after = 0, before = 0;
        for (int pass = 0; pass < 2; pass++) {           // pass 0 warms the classes up; pass 1 is measured
            fightFrames = 0;
            hooks = 0;
            c.bytes();
            before = c.bytes();
            for (int i = 0; i < 60 * 40; i++) {
                if (fl.state() == FishingState.BITE) {
                    fl.onPull();                       // one Catch is made per hooked fish
                    hooks++;
                }
                float fp = fl.state() == FishingState.FIGHT ? fl.fight().fishPos() : 0f;
                if (fl.state() == FishingState.FIGHT) fightFrames++;
                if (i % 40 == 0) fl.onCycle();
                if (fl.state() == FishingState.READY) {
                    fl.setSpot(0f, 15f, Species.NORTHERN_PIKE, Species.LAKE_TROUT);
                    fl.onCast(0.62f, 0f, false);
                }
                fl.update(1f / 60f, 0.8f, 0.9f, fp);
            }
            after = c.bytes();
        }
        long over = after - before - hooks * 64L - 2 * 64L;   // 64 bytes per Catch, 64 for the counter's own calls
        assertTrue("allocated " + (after - before) + " bytes over " + fightFrames + " fight frames, " + hooks + " hooks", over <= 0);
        assertTrue(fightFrames > 100);
    }
}
