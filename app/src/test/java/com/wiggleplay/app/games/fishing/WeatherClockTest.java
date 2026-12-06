package com.wiggleplay.app.games.fishing;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import com.wiggleplay.app.games.fishing.logic.WeatherClock;

import org.junit.Test;

/** The weather timing: one shower per round between 60 and 140 s, 8 s long. */
public class WeatherClockTest {
    @Test
    public void oneShowerPerRoundInTheWindow() {
        for (long seed = 0; seed < 50; seed++) {
            WeatherClock w = new WeatherClock(seed);
            float first = -1f, last = -1f;
            int onsets = 0;
            boolean wasWet = false;
            for (float t = 0f; t < 480f; t += 0.1f) {
                w.update(0.1f);
                boolean wet = w.rain() > 0f;
                if (wet && !wasWet) onsets++;
                if (wet) {
                    if (first < 0f) first = t;
                    last = t;
                }
                wasWet = wet;
            }
            assertEquals(1, onsets);
            assertTrue("start " + first, first >= WeatherClock.START_MIN_S - 0.2f && first <= WeatherClock.START_MAX_S + 2f);
            assertTrue("length " + (last - first), last - first <= WeatherClock.RAIN_S + 0.2f);
        }
    }

    @Test
    public void rainFadesInAndOutAndNeverExceedsOne() {
        WeatherClock w = new WeatherClock(7);
        float peak = 0f;
        for (float t = 0f; t < 200f; t += 0.05f) {
            w.update(0.05f);
            float r = w.rain();
            assertTrue(r >= 0f && r <= 1f);
            peak = Math.max(peak, r);
        }
        assertEquals(1f, peak, 1e-4f);
    }

    @Test
    public void exploreKeepsShowering() {
        WeatherClock w = new WeatherClock(3);
        w.reset(true);
        int onsets = 0;
        boolean wasWet = false;
        for (float t = 0f; t < 1200f; t += 0.1f) {
            w.update(0.1f);
            boolean wet = w.rain() > 0f;
            if (wet && !wasWet) onsets++;
            wasWet = wet;
        }
        assertTrue("showers " + onsets, onsets >= 4);
    }

    @Test
    public void mistIsThickAtDawnAndGoneByMidMorning() {
        assertEquals(1f, WeatherClock.mist(0f), 1e-4f);
        assertEquals(0f, WeatherClock.mist(0.4f), 0f);
        assertTrue(WeatherClock.mist(0.1f) > WeatherClock.mist(0.2f));
    }
}
