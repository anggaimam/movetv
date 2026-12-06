package com.wiggleplay.app.games.fishing.logic;

import java.util.Random;

/**
 * F-17A: when the weather happens. A light morning mist that thins as the day goes on, and one passing rain shower per round that starts at a
 * random time between 60 and 140 s and lasts 8 s (it fades in and out). Free cruise (Explore) has no round, so a shower comes every 90 to
 * 200 s instead. Weather is only a picture: nothing here touches the fishing.
 */
public final class WeatherClock {
    /** Earliest start of the shower in a round, in seconds. */
    public static final float START_MIN_S = 60f;
    /** Latest start of the shower in a round, in seconds. */
    public static final float START_MAX_S = 140f;
    /** How long a shower lasts, in seconds. */
    public static final float RAIN_S = 8f;
    private static final float FADE_S = 1.5f;

    private final Random rnd;
    private boolean repeat;
    private float t, startAt;
    private boolean done;

    /** @param seed random seed (the showers are not the same every round) */
    public WeatherClock(long seed) {
        rnd = new Random(seed);
        reset(false);
    }

    /**
     * A new round.
     * @param repeating true for free cruise: showers keep coming
     */
    public void reset(boolean repeating) {
        repeat = repeating;
        t = 0f;
        done = false;
        startAt = repeating ? 90f + rnd.nextFloat() * 110f : START_MIN_S + rnd.nextFloat() * (START_MAX_S - START_MIN_S);
    }

    /** @param dt seconds of play (not while paused) */
    public void update(float dt) {
        t += dt;
        if (t >= startAt + RAIN_S) {
            if (repeat) {
                t = 0f;
                startAt = 90f + rnd.nextFloat() * 110f;
            } else {
                done = true;
            }
        }
    }

    /** @return the second the next (or current) shower starts, counted from the round start or the last shower */
    public float startsAt() { return startAt; }

    /** @return the rain strength from 0 (dry) to 1 (full shower) */
    public float rain() {
        if (done) return 0f;
        float k = t - startAt;
        if (k < 0f || k > RAIN_S) return 0f;
        return Math.min(1f, Math.min(k, RAIN_S - k) / FADE_S);
    }

    /**
     * @param dayU how far the day has gone (0 morning to 1 evening)
     * @return the mist strength 0 to 1: thick at dawn, gone by a third of the day
     */
    public static float mist(float dayU) {
        return Math.max(0f, 1f - dayU / 0.35f);
    }
}
