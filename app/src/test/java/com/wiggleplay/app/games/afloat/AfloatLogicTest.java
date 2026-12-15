package com.wiggleplay.app.games.afloat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.wiggleplay.app.games.afloat.AfloatLogic.Item;
import com.wiggleplay.app.games.fruit.HandTrack;

import org.junit.Test;

public class AfloatLogicTest {

    private static final class Log implements AfloatLogic.Listener {
        int hits, splashes, tosses, floors, rescues, streaks, streakBonus, whirls, fades, lastCombo, lastPoints, lastLost;
        float lastSplashX;

        @Override public void onHit(int hand, int combo, int points, float x, float y) { hits++; lastCombo = combo; lastPoints = points; }
        @Override public void onSplash(float x) { splashes++; lastSplashX = x; }
        @Override public void onToss(float x) { tosses++; }
        @Override public void onFloor(Item it, int lost) { floors++; lastLost = lost; }
        @Override public void onRescue(Item it) { rescues++; }
        @Override public void onStreak(Item it, int seconds, int bonus) { streaks++; streakBonus += bonus; }
        @Override public void onWhirl(float x, float y, int bonus) { whirls++; }
        @Override public void onWhirlFade() { fades++; }
    }

    private static final float DT = 1f / 60f;

    private long now;
    private final HandTrack left = new HandTrack(0f), right = new HandTrack(0f);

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

    private void touch(AfloatLogic l, int hand, float hx, float hy) {
        now += 16;
        handsAway();
        (hand == 0 ? left : right).update(DT, true, hx, hy, now);
        l.update(DT, now, left, right, true);
    }

    private AfloatLogic make(int level, long seed, Log log) {
        AfloatLogic l = new AfloatLogic(level, seed, log);
        l.holdWhirl();
        return l;
    }

    /** Keeps every thing at a height (so only the time rules score). */
    private void hold(AfloatLogic l, float y) {
        for (int s = 0; s < l.slots(); s++) {
            Item it = l.item(s);
            if (it != null && it.state == AfloatLogic.WATER) {
                it.y = y + s * 5f;
                it.x = 500f + s * 450f;
                it.vx = 0f;
                it.vy = 0f;
            }
        }
    }

    /** Plays like a child who hits the lowest thing from below, hands in turn. */
    private void juggle(AfloatLogic l, int frames, float lowLine) {
        int hand = 0;
        for (int i = 0; i < frames; i++) {
            Item low = null;
            for (int s = 0; s < l.slots(); s++) {
                Item it = l.item(s);
                if (it != null && it.state == AfloatLogic.WATER && it.y > lowLine && (low == null || it.y > low.y)) low = it;
            }
            if (low != null) {
                touch(l, hand, low.x + (hand == 0 ? -20f : 20f), low.y + low.r + 10f);
                hand = 1 - hand;
            } else {
                step(l, 1);
            }
        }
    }

    @Test
    public void thingsThatReallySinkAtTheirOwnSpeed() {
        for (int k = 1; k < AfloatLogic.KINDS; k++) assertTrue(AfloatLogic.SINK[k] > AfloatLogic.SINK[k - 1]);
        float[] fall = new float[AfloatLogic.KINDS];
        for (int k = 0; k < AfloatLogic.KINDS; k++) {
            AfloatLogic l = make(1, 1, new Log());
            Item it = l.startItem(0, k, 900f, 300f, 0f, 0f);
            float y0 = it.y;
            step(l, 45);
            fall[k] = it.y - y0;
            assertTrue(fall[k] > 0f);
        }
        assertTrue(fall[AfloatLogic.SHELL] < fall[AfloatLogic.BOOT]);
        assertTrue(fall[AfloatLogic.BOOT] < fall[AfloatLogic.ANCHOR]);
    }

    @Test
    public void easyPicksLightThingsOnly() {
        for (long seed = 1; seed <= 10; seed++) {
            AfloatLogic l = make(1, seed, new Log());
            step(l, 60 * 4);
            Item it = l.item(0);
            assertNotNull(it);
            assertTrue(it.kind <= AfloatLogic.PEARL);
        }
    }

    @Test
    public void mediumHasTwoAndHardThreeThingsOfDifferentWeights() {
        for (long seed = 1; seed <= 8; seed++) {
            AfloatLogic m = make(2, seed, new Log());
            AfloatLogic h = make(3, seed, new Log());
            for (int i = 0; i < 60 * 12; i++) {
                step(m, 1);
                step(h, 1);
                hold(m, 450f);
                hold(h, 450f);
            }
            assertEquals(2, m.slots());
            assertEquals(3, h.slots());
            for (int s = 0; s < 2; s++) assertNotNull(m.item(s));
            for (int s = 0; s < 3; s++) assertNotNull(h.item(s));
            assertTrue(AfloatLogic.SINK[m.item(0).kind] < AfloatLogic.SINK[m.item(1).kind]);
            assertTrue(AfloatLogic.SINK[h.item(0).kind] < AfloatLogic.SINK[h.item(1).kind]);
            assertTrue(AfloatLogic.SINK[h.item(1).kind] < AfloatLogic.SINK[h.item(2).kind]);
        }
    }

    @Test
    public void thingsComeFromTheBoatAndSplashIn() {
        Log log = new Log();
        AfloatLogic l = make(1, 3, log);
        boolean sawMove = false, sawWindup = false, sawAir = false;
        for (int i = 0; i < 60 * 6; i++) {
            step(l, 1);
            if (l.boatPhase() == AfloatLogic.MOVE) sawMove = true;
            if (l.boatPhase() == AfloatLogic.WINDUP) sawWindup = true;
            Item it = l.item(0);
            if (it != null && it.state == AfloatLogic.AIR) {
                sawAir = true;
                assertTrue(it.y < AfloatLogic.WATER_Y + 1f);
            }
        }
        assertTrue(sawMove && sawWindup && sawAir);
        assertEquals(1, log.tosses);
        assertEquals(1, log.splashes);
        assertEquals(AfloatLogic.WATER, l.item(0).state);
    }

    @Test
    public void tossesLandInDifferentPlaces() {
        float min = 1e9f, max = -1e9f;
        for (long seed = 1; seed <= 12; seed++) {
            Log log = new Log();
            AfloatLogic l = make(1, seed, log);
            step(l, 60 * 5);
            min = Math.min(min, log.lastSplashX);
            max = Math.max(max, log.lastSplashX);
        }
        assertTrue("splash spread " + (max - min), max - min > 600f);
    }

    @Test
    public void aTouchOnlyScoresWhenTheThingHasSunkForAWhileSinceTheLastTouch() {
        Log log = new Log();
        AfloatLogic l = make(1, 1, log);
        Item it = l.startItem(0, AfloatLogic.SHELL, 900f, 500f, 0f, 0f);
        touch(l, 0, it.x, it.y + it.r);
        assertEquals(1, log.lastPoints);
        step(l, 25);
        it.x = 900f;
        it.y = 600f;
        touch(l, 1, it.x, it.y + it.r);
        assertEquals(0, log.lastPoints);
        assertEquals(0, log.lastCombo);
    }

    @Test
    public void holdingAHandStillEarnsNothing() {
        Log log = new Log();
        AfloatLogic l = make(1, 1, log);
        Item it = l.startItem(0, AfloatLogic.STARFISH, 900f, 500f, 0f, 0f);
        int before = l.score();
        for (int i = 0; i < 60 * 3; i++) {
            touch(l, 0, 900f, it.y + it.r);
            it.x = 900f;
        }
        assertTrue(l.hits() > 3);
        assertTrue("points from touching " + (l.score() - before), l.score() - before <= 3);
    }

    @Test
    public void aHandParkedWhereTheThingFirstAppearsCannotKeepItAfloatForever() {
        for (long seed = 1; seed <= 6; seed++) {
            Log log = new Log();
            AfloatLogic l = make(1, seed, log);
            while (log.splashes == 0) step(l, 1);
            float px = log.lastSplashX, py = AfloatLogic.WATER_Y + 360f;
            for (int i = 0; i < 60 * 40; i++) touch(l, 0, px, py);
            assertTrue("seed " + seed, l.floors() >= 1);
        }
    }

    @Test
    public void aTouchPushesAwayFromTheTouchPoint() {
        AfloatLogic l = make(2, 1, new Log());
        Item it = l.startItem(0, AfloatLogic.BOOT, 900f, 500f, 0f, 0f);
        touch(l, 0, it.x - it.r, it.y);
        assertTrue(it.vx > 100f && it.vy < -100f);
        step(l, 40);
        it.x = 900f;
        it.y = 500f;
        it.vx = 0f;
        touch(l, 1, it.x + it.r, it.y);
        assertTrue(it.vx < -100f && it.vy < -100f);
    }

    @Test
    public void aTouchFromBelowLiftsUpWithASidewaysKick() {
        for (long seed = 1; seed <= 10; seed++) {
            AfloatLogic l = make(2, seed, new Log());
            Item it = l.startItem(0, AfloatLogic.BOOT, 900f, 600f, 0f, 200f);
            touch(l, 0, it.x, it.y + it.r);
            assertTrue(it.vy < -300f);
            assertTrue("kick " + it.vx, Math.abs(it.vx) > 100f);
        }
    }

    @Test
    public void aTouchNeverPushesDown() {
        for (int level = 1; level <= 3; level++) {
            for (int a = 0; a < 360; a += 15) {
                AfloatLogic l = make(level, 1, new Log());
                Item it = l.startItem(0, AfloatLogic.COIN, 900f, 500f, 0f, 250f);
                float rad = (float) Math.toRadians(a);
                touch(l, 0, it.x + (float) Math.cos(rad) * it.r, it.y + (float) Math.sin(rad) * it.r);
                assertTrue("level " + level + " angle " + a, it.vy <= 0.01f);
            }
        }
    }

    @Test
    public void aHitCannotRepeatEveryFrame() {
        Log log = new Log();
        AfloatLogic l = make(2, 1, log);
        Item it = l.startItem(0, AfloatLogic.BOOT, 900f, 500f, 0f, 0f);
        for (int i = 0; i < 6; i++) {
            it.x = 900f;
            it.y = 500f;
            touch(l, 0, 900f, 520f);
        }
        assertEquals(1, log.hits);
    }

    @Test
    public void theComboNeverGoesAboveTheLevelsCap() {
        int[] cap = {0, 1, 3, 4};
        for (int level = 1; level <= 3; level++) {
            Log log = new Log();
            AfloatLogic l = make(level, 1, log);
            assertEquals(cap[level], l.comboCap());
            int top = 0;
            for (int i = 0; i < 10; i++) {
                Item it = l.startItem(0, AfloatLogic.BOOT, 900f, 500f, 0f, 0f);
                touch(l, i % 2, it.x, it.y + it.r);
                top = Math.max(top, log.lastCombo);
                step(l, 25);
            }
            assertEquals(cap[level], top);
        }
    }

    @Test
    public void theComboFadesWhenNobodyHitsAndDropsWhenAThingLands() {
        AfloatLogic l = make(3, 1, new Log());
        Item it = l.startItem(0, AfloatLogic.SHELL, 900f, 500f, 0f, 0f);
        touch(l, 0, it.x, it.y + it.r);
        assertEquals(1, l.combo());
        for (int i = 0; i < 60 * 4; i++) { it.y = 400f; it.vy = 0f; step(l, 1); }
        assertEquals(0, l.combo());
        it.since = 5f;
        touch(l, 0, it.x, it.y + it.r);
        assertEquals(1, l.combo());
        it.y = AfloatLogic.FLOOR_Y - it.r;
        it.vy = 0f;
        step(l, 2);
        assertEquals(0, l.combo());
    }

    @Test
    public void touchingTheFloorCostsPointsPerLevelAndNeverGoesBelowZero() {
        int[] lose = {0, 10, 15, 20};
        for (int level = 1; level <= 3; level++) {
            Log log = new Log();
            AfloatLogic l = make(level, 1, log);
            for (int s = 0; s < level; s++) l.startItem(s, AfloatLogic.SHELL + s, 500f + s * 400f, 400f, 0f, 0f);
            for (int i = 0; i < 60 * 80 && l.score() < 30; i++) { hold(l, 400f); step(l, 1); }
            int before = l.score();
            assertTrue(before >= 30);
            Item it = l.item(0);
            it.y = AfloatLogic.FLOOR_Y - it.r;
            step(l, 1);
            assertEquals(before - lose[level], l.score(), 1);
            assertEquals(lose[level], log.lastLost);
        }
        Log log = new Log();
        AfloatLogic l = make(3, 1, log);
        Item it = l.startItem(0, AfloatLogic.SHELL, 900f, 400f, 0f, 0f);
        step(l, 1);
        it.y = AfloatLogic.FLOOR_Y - it.r;
        step(l, 1);
        assertEquals(0, l.score());
        assertEquals(0, log.lastLost);
    }

    @Test
    public void aCrabComesInFromTheFarSideAndShovesTheThingOffTheScreenThenTheBoatBringsANewOne() {
        Log log = new Log();
        AfloatLogic l = make(1, 4, log);
        Item it = l.startItem(0, AfloatLogic.PEARL, 700f, 500f, 0f, 0f);
        it.y = AfloatLogic.FLOOR_Y - it.r;
        step(l, 1);
        assertEquals(1, l.debrisCount());
        assertEquals(1, l.crabCount());
        assertNull(l.item(0));
        AfloatLogic.Crab crab = l.crab(0);
        assertTrue(crab.dir < 0f);
        assertTrue(crab.x > AfloatLogic.STAGE_W);
        boolean shoved = false, gone = false;
        for (int i = 0; i < 60 * 14; i++) {
            step(l, 1);
            if (it.state == AfloatLogic.SHOVED) shoved = true;
            if (shoved && l.debrisCount() == 0) { gone = true; break; }
        }
        assertTrue(shoved && gone);
        assertTrue(it.x + it.r < 0f);
        step(l, 60 * 6);
        assertEquals(1, log.tosses);
        assertNotNull(l.item(0));
        assertEquals(0, l.crabCount());
    }

    @Test
    public void aChildCanSaveAThingBeforeTheCrabReachesIt() {
        Log log = new Log();
        AfloatLogic l = make(1, 4, log);
        Item it = l.startItem(0, AfloatLogic.PEARL, 900f, 500f, 0f, 0f);
        it.y = AfloatLogic.FLOOR_Y - it.r;
        step(l, 1);
        step(l, 10);
        touch(l, 0, it.x, it.y + it.r * 0.3f);
        assertEquals(1, log.rescues);
        assertTrue(l.item(0) == it);
        assertEquals(AfloatLogic.WATER, it.state);
        assertTrue(it.vy < -100f);
        assertEquals(0, l.debrisCount());
        step(l, 60);
        assertEquals(0, l.crabCount());
        assertEquals(1, log.floors);
    }

    @Test
    public void onceTheCrabIsPushingItIsTooLateToSave() {
        Log log = new Log();
        AfloatLogic l = make(1, 4, log);
        Item it = l.startItem(0, AfloatLogic.PEARL, 900f, 500f, 0f, 0f);
        it.y = AfloatLogic.FLOOR_Y - it.r;
        step(l, 1);
        for (int i = 0; i < 60 * 6 && it.state != AfloatLogic.SHOVED; i++) step(l, 1);
        assertEquals(AfloatLogic.SHOVED, it.state);
        touch(l, 0, it.x, it.y);
        assertEquals(0, log.rescues);
    }

    @Test
    public void aThingCannotLeaveTheWater() {
        AfloatLogic l = make(1, 1, new Log());
        Item it = l.startItem(0, AfloatLogic.SHELL, 900f, AfloatLogic.WATER_Y + 40f, 0f, -900f);
        step(l, 30);
        assertTrue(it.y >= AfloatLogic.WATER_Y);
        assertEquals(AfloatLogic.WATER, it.state);
    }

    @Test
    public void streakBonusesComePerThingAtTen_Twenty_ThirtySeconds() {
        Log log = new Log();
        AfloatLogic l = make(2, 1, log);
        l.startItem(0, AfloatLogic.SHELL, 500f, 400f, 0f, 0f);
        l.startItem(1, AfloatLogic.BOOT, 950f, 400f, 0f, 0f);
        for (int i = 0; i < 60 * 31; i++) { hold(l, 400f); step(l, 1); }
        assertEquals(6, log.streaks);
        assertEquals(2 * (5 + 10 + 20), log.streakBonus);
    }

    @Test
    public void aboutOnePointEveryTwoSecondsPerThingAfloat() {
        AfloatLogic one = make(1, 1, new Log());
        AfloatLogic two = make(2, 1, new Log());
        one.startItem(0, AfloatLogic.SHELL, 900f, 400f, 0f, 0f);
        two.startItem(0, AfloatLogic.SHELL, 600f, 400f, 0f, 0f);
        two.startItem(1, AfloatLogic.BOOT, 1200f, 400f, 0f, 0f);
        for (int i = 0; i < 60 * 8; i++) { hold(one, 400f); hold(two, 400f); step(one, 1); step(two, 1); }
        assertEquals(4, one.score(), 1);
        assertEquals(8, two.score(), 1);
    }

    @Test
    public void theWhirlpoolPullsThingsInPaysFiveAndSpitsThemOut() {
        Log log = new Log();
        AfloatLogic l = make(1, 1, log);
        l.openWhirlAt(900f, 600f);
        Item it = l.startItem(0, AfloatLogic.PEARL, 900f, 400f, 0f, 0f);
        float d0 = (float) Math.hypot(it.x - 900f, it.y - 600f);
        step(l, 6);
        assertTrue((float) Math.hypot(it.x - 900f, it.y - 600f) < d0);
        for (int i = 0; i < 60 * 6 && log.whirls == 0; i++) step(l, 1);
        assertEquals(1, log.whirls);
        assertEquals(1, l.whirls());
        assertEquals(2, l.whirl().state);
        assertTrue(l.score() >= 5);
        assertEquals(AfloatLogic.WATER, it.state);
        step(l, 60);
        assertEquals(0, l.whirl().state);
    }

    @Test
    public void theWhirlpoolOnlyPullsThingsNearIt() {
        AfloatLogic l = make(1, 1, new Log());
        l.openWhirlAt(300f, 600f);
        Item it = l.startItem(0, AfloatLogic.SHELL, 1500f, 500f, 0f, 0f);
        step(l, 30);
        assertTrue(it.x > 1400f);
    }

    @Test
    public void anUnusedWhirlpoolFadesAndCostsNothing() {
        Log log = new Log();
        AfloatLogic l = make(1, 1, log);
        l.openWhirlAt(300f, 700f);
        for (int i = 0; i < 60 * 11; i++) {
            Item it = l.item(0);
            if (it == null) it = l.startItem(0, AfloatLogic.SHELL, 1600f, 400f, 0f, 0f);
            it.x = 1600f;
            it.y = 400f;
            it.vx = 0f;
            it.vy = 0f;
            step(l, 1);
        }
        assertEquals(1, log.fades);
        assertEquals(0, log.whirls);
    }

    @Test
    public void whirlpoolsAppearByThemselvesAwayFromTheThings() {
        Log log = new Log();
        AfloatLogic l = new AfloatLogic(1, 7, log);
        boolean seen = false;
        for (int i = 0; i < 60 * 10 && !seen; i++) {
            step(l, 1);
            if (l.whirl().state == 1) {
                seen = true;
                Item it = l.item(0);
                if (it != null) assertTrue(Math.hypot(l.whirl().x - it.x, l.whirl().y - it.y) >= 200f);
                assertTrue(l.whirl().x > 200f && l.whirl().x < 1720f && l.whirl().y > 380f && l.whirl().y < 820f);
            }
        }
        assertTrue(seen);
    }

    @Test
    public void thingsStayInsideTheWalls() {
        AfloatLogic l = make(1, 1, new Log());
        Item it = l.startItem(0, AfloatLogic.SHELL, 1800f, 500f, 900f, 0f);
        step(l, 120);
        assertTrue(it.x <= AfloatLogic.STAGE_W - it.r + 0.01f);
        it.x = 100f;
        it.vx = -900f;
        step(l, 120);
        assertTrue(it.x >= it.r - 0.01f);
    }

    @Test
    public void aChildWhoKeepsHittingGetsThreeStarsOnEasyAndMedium() {
        for (int level = 1; level <= 2; level++) {
            Log log = new Log();
            AfloatLogic l = make(level, 5, log);
            juggle(l, 60 * 60, 520f);
            assertTrue("level " + level + " share " + l.afloatShare(), l.afloatShare() >= 0.70f);
            assertEquals(3, l.stars());
            assertTrue(l.score() > 20);
        }
    }

    @Test
    public void aChildWhoDoesNothingGetsOneStarLosesPointsButNeverGoesBelowZero() {
        for (int level = 1; level <= 3; level++) {
            Log log = new Log();
            AfloatLogic l = make(level, 5, log);
            for (int i = 0; i < 60 * 60; i++) {
                step(l, 1);
                assertTrue(l.score() >= 0);
            }
            assertTrue("level " + level + " share " + l.afloatShare(), l.afloatShare() < 0.40f);
            assertEquals(1, l.stars());
            assertTrue(log.floors >= 3);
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
    public void nothingIsScoredOrTossedOnceTheRoundIsEnding() {
        Log log = new Log();
        AfloatLogic l = make(1, 1, log);
        Item it = l.startItem(0, AfloatLogic.SHELL, 900f, 400f, 0f, 0f);
        for (int i = 0; i < 60 * 5; i++) {
            now += 16;
            handsAway();
            it.y = 400f;
            it.vy = 0f;
            l.update(DT, now, left, right, false);
        }
        assertEquals(0, l.score());
        assertEquals(0f, l.roundSeconds(), 0.001f);
        assertFalse(l.afloatItemSeconds() > 0f);
        assertEquals(0, log.tosses);
    }
}
