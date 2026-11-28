package com.wiggleplay.app.gl.fishing;

import java.util.Arrays;

/**
 * The fallback ladder of the water. The frame time is measured over 120 frames; when its 95th percentile is above 20 ms the water
 * steps down: 1 = no glint and no normal wobble, 2 = two sines and a coarser inner ring (3 m grid), 3 = flat shaded water with one
 * scrolling normal. A step never goes back up inside one round ({@link #reset} starts a round). Plain Java, no allocation.
 */
public final class WaterQuality {
    /** Frames per measurement window. */
    public static final int WINDOW = 120;
    /** 95th percentile limit, milliseconds. */
    public static final float LIMIT_MS = 20f;
    /** The last step. */
    public static final int MAX_STEP = 3;

    private final float[] times = new float[WINDOW], sorted = new float[WINDOW];
    private int count, step;

    /**
     * Starts a round.
     * @param low true for LOW quality, which starts at step 1
     */
    public void reset(boolean low) {
        count = 0;
        step = low ? 1 : 0;
    }

    /**
     * Reports a frame time.
     * @param ms the frame time in milliseconds
     * @return true when the step changed
     */
    public boolean onFrame(float ms) {
        times[count++] = ms;
        if (count < WINDOW) return false;
        count = 0;
        System.arraycopy(times, 0, sorted, 0, WINDOW);
        Arrays.sort(sorted);
        float p95 = sorted[(int) (WINDOW * 0.95f)];
        if (p95 > LIMIT_MS && step < MAX_STEP) {
            step++;
            return true;
        }
        return false;
    }

    /** @return the step, 0..3 */
    public int step() {
        return step;
    }

    /** @return the number of sines in the wave sum */
    public int sines() {
        return step >= 3 ? 0 : (step >= 2 ? 2 : 4);
    }

    /** @return whether the sun glint is drawn */
    public boolean glint() {
        return step < 1;
    }

    /** @return the normal wobble: 0 none, 1 two scrolling patterns, 2 one scrolling normal (step 3) */
    public int wobble() {
        return step >= 3 ? 2 : (step >= 1 ? 0 : 1);
    }

    /** @return whether the inner ring uses the coarse 3 m grid */
    public boolean coarseInnerRing() {
        return step >= 2;
    }
}
