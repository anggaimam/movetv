package com.wiggleplay.app.games.afloat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.wiggleplay.app.games.fruit.HandTrack;

import org.junit.Test;

public class AfloatLogicTest {

    private static final class Log implements AfloatLogic.Listener {
        int hits, surfaces, rings, fades, streaks, floors, bubbles, lastCombo, lastPoints, streakBonus;

        @Override public void onHit(int hand, int combo, int points, float x, float y) { hits++; lastCombo = combo; lastPoints = points; }
        @Override public void onSurface(float x, int bonus) { surfaces++; }
        @Override public void onRing(AfloatLogic.Ring r, int bonus) { rings++; }
        @Override public void onRingFade(AfloatLogic.Ring r) { fades++; }
        @Override public void onStreak(int seconds, int bonus) { streaks++; streakBonus += bonus; }
        @Override public void onFloor(float x) { floors++; }
        @Override public void onFloorBubble(float x) { bubbles++; }
    }

    private static final float DT = 1f / 60f;

    private long now;
    private HandTrack left = new HandTrack(0f), right = new HandTrack(0f);

    private void handsAway() {
        left.update(DT, true, 5f, 5f, now);
        right.update(DT, true, 5f, 5f, now);
    }

    private void step(AfloatLogic l, int frames) {
        for (int i = 0; i < frames; i++) {
            now += 16;
            handsAway();
            l.update(DT, now, left, right, true);
        }
    }

    /** One frame with one hand at a spot (the other far away). */
    private void touch(AfloatLogic l, int hand, float hx, float hy) {
        now += 16;
        handsAway();
        (hand == 0 ? left : right).update(DT, true, hx, hy, now);
        l.update(DT, now, left, right, true);
    }

    /** Plays like a child who keeps hitting from below with alternating hands whenever the object sinks low. */
    private void juggle(AfloatLogic l, int frames, float lowLine) {
        int hand = 0;
        for (int i = 0; i < frames; i++) {
            if (l.y() > lowLine) {
                touch(l, hand, l.x(), l.y() + l.r() + 10f);
                hand = 1 - hand;
            } else {
                step(l, 1);
            }
        }
    }

    @Test
    public void theObjectSinksSlowlyAndRestsOnTheFloor() {
        for (int level = 1; level <= 3; level++) {
            AfloatLogic l = new AfloatLogic(level, 1, new Log());
            float y0 = l.y();
            step(l, 30);
            assertTrue(l.y() > y0);
            step(l, 60 * 8);
            assertTrue(l.y() + l.r() > AfloatLogic.FLOOR_Y - 150f);   // lies (or hops a little) on the floor
        }
    }

    @Test
    public void harderLevelsSinkFasterAndAreSmaller() {
        float[] fall = new float[4];
        float[] radius = new float[4];
        for (int level = 1; level <= 3; level++) {
            AfloatLogic l = new AfloatLogic(level, 1, new Log());
            float y0 = l.y();
            step(l, 45);
            fall[level] = l.y() - y0;
            radius[level] = l.r();
        }
        assertTrue(fall[1] < fall[2] && fall[2] < fall[3]);
        assertTrue(radius[1] > radius[2] && radius[2] > radius[3]);
    }

    @Test
    public void aTouchPushesAwayFromTheTouchPoint() {
        AfloatLogic l = new AfloatLogic(2, 1, new Log());
        l.place(900f, 500f, 0f, 0f);
        touch(l, 0, l.x() - l.r(), l.y());          // touched on the left: goes right and up
        assertTrue(l.vx() > 100f);
        assertTrue(l.vy() < -100f);
        l.place(900f, 500f, 0f, 0f);
        step(l, 30);
        l.place(900f, 500f, 0f, 0f);
        touch(l, 1, l.x() + l.r(), l.y());          // touched on the right: goes left and up
        assertTrue(l.vx() < -100f);
        assertTrue(l.vy() < -100f);
    }

    @Test
    public void aTouchFromBelowLiftsStraightUp() {
        AfloatLogic l = new AfloatLogic(2, 1, new Log());
        l.place(900f, 600f, 0f, 200f);
        touch(l, 0, l.x(), l.y() + l.r());
        assertEquals(0f, l.vx(), 1f);
        assertTrue(l.vy() < -350f);
    }

    @Test
    public void aTouchNeverPushesDown() {
        for (int level = 1; level <= 3; level++) {
            for (int a = 0; a < 360; a += 15) {
                AfloatLogic l = new AfloatLogic(level, 1, new Log());
                l.place(900f, 500f, 0f, 250f);
                float rad = (float) Math.toRadians(a);
                touch(l, 0, l.x() + (float) Math.cos(rad) * l.r(), l.y() + (float) Math.sin(rad) * l.r());
                assertTrue("level " + level + " angle " + a, l.vy() <= 0.01f);
            }
        }
    }

    @Test
    public void aTouchFromAboveStillOnlyPushesSidewaysOrUp() {
        AfloatLogic l = new AfloatLogic(3, 1, new Log());
        l.place(900f, 500f, 0f, 250f);
        touch(l, 0, l.x() + 10f, l.y() - l.r());
        assertTrue(l.vy() <= 0f);
    }

    @Test
    public void aFishThatSweptThroughJustBeforeStillCounts() {
        AfloatLogic l = new AfloatLogic(2, 1, new Log());
        l.place(900f, 500f, 0f, 0f);
        now += 16;
        left.update(DT, true, 900f, 500f + l.r() + 5f, now);   // inside
        now += 16;
        left.update(DT, true, 900f, 1000f, now);               // gone again, but the path was inside a moment ago
        l.update(DT, now, left, right, true);
        assertTrue(l.vy() < -100f);
    }

    @Test
    public void aFishFarAwayDoesNothing() {
        Log log = new Log();
        AfloatLogic l = new AfloatLogic(2, 1, log);
        step(l, 120);
        assertEquals(0, log.hits);
    }

    @Test
    public void aHitCannotRepeatEveryFrame() {
        Log log = new Log();
        AfloatLogic l = new AfloatLogic(2, 1, log);
        l.place(900f, 500f, 0f, 0f);
        for (int i = 0; i < 6; i++) touch(l, 0, l.x(), l.y() + 20f);   // hand held inside for 6 frames (0.1 s)
        assertEquals(1, log.hits);
    }

    @Test
    public void alternatingHandsBuildTheComboAndTheSameHandTwiceStartsAgain() {
        Log log = new Log();
        AfloatLogic l = new AfloatLogic(3, 1, log);          // Hard: up to x4
        int[] expect = {1, 2, 3, 4, 4};
        for (int i = 0; i < expect.length; i++) {
            l.place(900f, 500f, 0f, 0f);
            touch(l, i % 2, l.x(), l.y() + l.r());
            assertEquals(expect[i], log.lastCombo);
            assertEquals(expect[i], l.combo());
            step(l, 25);                                       // let the hit cooldown pass
        }
        l.place(900f, 500f, 0f, 0f);
        touch(l, 0, l.x(), l.y() + l.r());                     // hand 0 again after hand 0 (i = 4 was hand 0)
        assertEquals(1, log.lastCombo);
    }

    @Test
    public void theComboNeverGoesAboveTheLevelsCap() {
        int[] cap = {0, 1, 3, 4};
        for (int level = 1; level <= 3; level++) {
            Log log = new Log();
            AfloatLogic l = new AfloatLogic(level, 1, log);
            assertEquals(cap[level], l.comboCap());
            int top = 0;
            for (int i = 0; i < 10; i++) {
                l.place(900f, 500f, 0f, 0f);
                touch(l, i % 2, l.x(), l.y() + l.r());
                top = Math.max(top, log.lastCombo);
                step(l, 25);
            }
            assertEquals(cap[level], top);
        }
    }

    @Test
    public void theComboMultipliesThePointsOfAHit() {
        Log log = new Log();
        AfloatLogic l = new AfloatLogic(3, 1, log);
        for (int i = 0; i < 3; i++) {
            l.place(900f, 500f, 0f, 0f);
            touch(l, i % 2, l.x(), l.y() + l.r());
            assertEquals(i + 1, log.lastPoints);
            step(l, 25);
        }
    }

    @Test
    public void theComboFadesWhenNobodyHits() {
        AfloatLogic l = new AfloatLogic(3, 1, new Log());
        l.place(900f, 500f, 0f, 0f);
        touch(l, 0, l.x(), l.y() + l.r());
        assertEquals(1, l.combo());
        l.place(900f, 300f, 0f, 0f);
        step(l, 60 * 4);
        assertEquals(0, l.combo());
    }

    @Test
    public void onTheFloorNothingIsScoredAndAFriendlyBubbleLiftsItAfterOneSecond() {
        Log log = new Log();
        AfloatLogic l = new AfloatLogic(2, 1, log);
        l.place(900f, AfloatLogic.FLOOR_Y - l.r(), 0f, 0f);
        step(l, 2);
        assertTrue(l.onFloor());
        assertEquals(1, log.floors);
        int score = l.score();
        step(l, 50);                                            // 0.83 s
        assertEquals(0, log.bubbles);
        assertTrue(l.onFloor());
        step(l, 15);                                            // past 1 s
        assertEquals(1, log.bubbles);
        assertEquals(score, l.score());
        assertTrue(l.vy() < 0f);
    }

    @Test
    public void lyingOnTheFloorEarnsNothingAndTakesNothing() {
        AfloatLogic l = new AfloatLogic(2, 1, new Log());
        l.place(900f, AfloatLogic.FLOOR_Y - l.r(), 0f, 0f);
        step(l, 2);
        int before = l.score();
        for (int i = 0; i < 20; i++) {
            l.place(900f, AfloatLogic.FLOOR_Y - l.r(), 0f, 0f);
            step(l, 3);
        }
        assertEquals(before, l.score());
        assertEquals(0f, l.afloatSeconds(), 0.001f);
    }

    @Test
    public void aHitFromTheFloorLiftsItOffWithoutPoints() {
        Log log = new Log();
        AfloatLogic l = new AfloatLogic(2, 1, log);
        l.place(900f, AfloatLogic.FLOOR_Y - l.r(), 0f, 0f);
        step(l, 2);
        touch(l, 0, l.x(), l.y() + l.r() * 0.2f);
        assertEquals(1, log.hits);
        assertEquals(0, log.lastPoints);
        assertTrue(l.vy() < -100f);
    }

    @Test
    public void aboutOnePointEveryTwoSecondsAfloat() {
        AfloatLogic l = new AfloatLogic(1, 1, new Log());
        l.place(900f, 400f, 0f, 0f);
        // keep it afloat high up without any hit: put it back each frame, so only the time rule scores
        for (int i = 0; i < 60 * 8; i++) {
            l.place(900f, 400f, 0f, 0f);
            step(l, 1);
        }
        // 8 s afloat: 4 points from time, plus the 5-point bonus for 10 s is not reached yet
        assertEquals(4, l.score(), 1);
    }

    @Test
    public void streakBonusesComeAt10_20_30SecondsAndStartAgainOnTheFloor() {
        Log log = new Log();
        AfloatLogic l = new AfloatLogic(1, 1, log);
        for (int i = 0; i < 60 * 31; i++) {
            l.place(900f, 400f, 0f, 0f);
            step(l, 1);
        }
        assertEquals(3, log.streaks);
        assertEquals(5 + 10 + 20, log.streakBonus);
        assertTrue(l.streakSeconds() >= 30f);
        // the object reaches the floor: the streak starts again
        l.place(900f, AfloatLogic.FLOOR_Y - l.r(), 0f, 0f);
        step(l, 2);
        assertEquals(0f, l.streakSeconds(), 0.001f);
        // and the bonuses can be earned again
        for (int i = 0; i < 60 * 11; i++) {
            l.place(900f, 400f, 0f, 0f);
            step(l, 1);
        }
        assertEquals(4, log.streaks);
    }

    @Test
    public void reachingTheLightIsASplashWorthTenAndANewObjectAppears() {
        Log log = new Log();
        AfloatLogic l = new AfloatLogic(1, 1, log);
        int kind0 = l.kind();
        l.place(900f, AfloatLogic.SURFACE_Y + l.r() + 5f, 0f, -300f);
        int before = l.score();
        step(l, 3);
        assertEquals(1, log.surfaces);
        assertEquals(1, l.surfaces());
        assertTrue(l.score() >= before + 10);
        assertTrue(l.kind() != kind0);
        assertTrue(l.y() > AfloatLogic.SURFACE_Y + l.r() + 50f);
        assertEquals(0f, l.vy(), 60f);
    }

    @Test
    public void everyObjectKindShowsUpInTurn() {
        AfloatLogic l = new AfloatLogic(1, 1, new Log());
        boolean[] seen = new boolean[AfloatLogic.KINDS];
        seen[l.kind()] = true;
        for (int i = 0; i < AfloatLogic.KINDS - 1; i++) {
            l.place(900f, AfloatLogic.SURFACE_Y + l.r() + 2f, 0f, -300f);
            step(l, 3);
            seen[l.kind()] = true;
        }
        for (boolean s : seen) assertTrue(s);
    }

    @Test
    public void floatingThroughARingScoresFive() {
        Log log = new Log();
        AfloatLogic l = new AfloatLogic(2, 1, log);
        l.spawnRingAt(900f, 450f);
        assertNotNull(l.ring());
        l.place(900f, 450f, 0f, 0f);
        int before = l.score();
        step(l, 1);
        assertEquals(1, log.rings);
        assertEquals(before + 5, l.score(), 1);
        assertNull(l.ring());
    }

    @Test
    public void aRingThatIsNotUsedFadesAndCostsNothing() {
        Log log = new Log();
        AfloatLogic l = new AfloatLogic(2, 1, log);
        l.spawnRingAt(300f, 300f);
        for (int i = 0; i < 60 * 10; i++) {
            l.place(1500f, 700f, 0f, 0f);
            step(l, 1);
        }
        assertEquals(1, log.fades);
        assertEquals(0, log.rings);
    }

    @Test
    public void ringsAppearByThemselvesAwayFromTheObject() {
        Log log = new Log();
        AfloatLogic l = new AfloatLogic(1, 7, log);
        boolean seen = false;
        for (int i = 0; i < 60 * 8 && !seen; i++) {
            l.place(900f, 450f, 0f, 0f);
            step(l, 1);
            AfloatLogic.Ring r = l.ring();
            if (r != null) {
                seen = true;
                assertTrue(Math.hypot(r.x - 900f, r.y - 450f) > l.r() + r.r);
                assertTrue(r.x > 100f && r.x < 1820f && r.y > 250f && r.y < 800f);
            }
        }
        assertTrue(seen);
    }

    @Test
    public void theObjectStaysInsideTheWalls() {
        AfloatLogic l = new AfloatLogic(2, 1, new Log());
        l.place(1800f, 500f, 900f, 0f);
        step(l, 120);
        assertTrue(l.x() <= AfloatLogic.STAGE_W - l.r() + 0.01f);
        l.place(100f, 500f, -900f, 0f);
        step(l, 120);
        assertTrue(l.x() >= l.r() - 0.01f);
    }

    @Test
    public void aChildWhoKeepsHittingGetsThreeStars() {
        for (int level = 1; level <= 3; level++) {
            Log log = new Log();
            AfloatLogic l = new AfloatLogic(level, 5, log);
            juggle(l, 60 * 60, level == 1 ? 560f : 520f);
            assertTrue("level " + level + " share " + l.afloatShare(), l.afloatShare() >= 0.70f);
            assertEquals(3, l.stars());
            assertEquals(60f, l.roundSeconds(), 0.5f);
            assertTrue(l.score() > 25);
        }
    }

    @Test
    public void aChildWhoDoesNothingStillGetsOneStarAndTheRoundNeverEnds() {
        for (int level = 1; level <= 3; level++) {
            Log log = new Log();
            AfloatLogic l = new AfloatLogic(level, 5, log);
            for (int i = 0; i < 60 * 60; i++) step(l, 1);
            assertTrue("level " + level + " share " + l.afloatShare(), l.afloatShare() < 0.40f);
            assertEquals(1, l.stars());
            assertTrue(log.bubbles > 5);                        // the friendly bubble keeps lifting it
        }
    }

    @Test
    public void starThresholds() {
        assertEquals(1, AfloatLogic.stars(0f, 60f));
        assertEquals(1, AfloatLogic.stars(23.9f, 60f));
        assertEquals(2, AfloatLogic.stars(24f, 60f));
        assertEquals(2, AfloatLogic.stars(41.9f, 60f));
        assertEquals(3, AfloatLogic.stars(42f, 60f));
        assertEquals(3, AfloatLogic.stars(60f, 60f));
        assertEquals(1, AfloatLogic.stars(5f, 0f));
    }

    @Test
    public void nothingIsScoredOnceTheRoundIsEnding() {
        AfloatLogic l = new AfloatLogic(1, 1, new Log());
        l.place(900f, 400f, 0f, 0f);
        for (int i = 0; i < 60 * 5; i++) {
            now += 16;
            handsAway();
            l.place(900f, 400f, 0f, 0f);
            l.update(DT, now, left, right, false);
        }
        assertEquals(0, l.score());
        assertEquals(0f, l.roundSeconds(), 0.001f);
        assertFalse(l.afloatSeconds() > 0f);
    }

    @Test
    public void heightMeterRunsFromFloorToLight() {
        AfloatLogic l = new AfloatLogic(2, 1, new Log());
        l.place(900f, AfloatLogic.FLOOR_Y - l.r(), 0f, 0f);
        assertEquals(0f, l.height(), 0.01f);
        l.place(900f, AfloatLogic.SURFACE_Y + l.r(), 0f, 0f);
        assertEquals(1f, l.height(), 0.01f);
    }
}
