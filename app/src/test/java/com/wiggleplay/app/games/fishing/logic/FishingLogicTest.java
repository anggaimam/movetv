package com.wiggleplay.app.games.fishing.logic;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.Test;

public class FishingLogicTest {
    private static final float DT = 1f / 60f;

    /** Records events as strings. */
    private static final class Rec implements FishingEvents {
        final List<String> log = new ArrayList<>();
        float biteWindow, castX, castZ;
        Catch caught;
        @Override public void onState(FishingState f, FishingState t) { log.add(f + ">" + t); }
        @Override public void onCast(float x, float z, float p, float fl) { castX = x; castZ = z; log.add("cast"); }
        @Override public void onSplash(float x, float z) { log.add("splash"); }
        @Override public void onNibble() { log.add("nibble"); }
        @Override public void onBite(float w) { biteWindow = w; log.add("bite"); }
        @Override public void onTooSoon() { log.add("tooSoon"); }
        @Override public void onHooked(Catch c) { log.add("hooked"); }
        @Override public void onSnap() { log.add("snap"); }
        @Override public void onMissed(Miss why) { log.add("missed:" + why); }
        @Override public void onLanding(Catch c) { log.add("landing"); }
        @Override public void onCatch(Catch c) { caught = c; log.add("catch"); }
        @Override public void onSnagged() { log.add("snagged"); }
        @Override public void onSnagFreed() { log.add("freed"); }
        @Override public void onNotInterested() { log.add("notInterested"); }
        @Override public void onLureGaveUp() { log.add("gaveUp"); }
        int count(String s) { int n = 0; for (String l : log) if (l.equals(s)) n++; return n; }
    }

    private static FishingLogic make(Rec r, Difficulty d, Lure lure, Species a, Species b, WorldProbe w) {
        FishingLogic fl = new FishingLogic(new Random(11), w);
        fl.setEvents(r);
        fl.setDifficulty(d);
        fl.setLure(lure);
        fl.setBoat(0f, 0f, 0f);
        fl.setSpot(0f, 15f, a, b);
        return fl;
    }

    private static void run(FishingLogic fl, float seconds, float wiggle, float rate, float aim) {
        for (float t = 0; t < seconds; t += DT) fl.update(DT, wiggle, rate, aim);
    }

    private static boolean runUntil(FishingLogic fl, FishingState s, float max, float wiggle, float rate, float aim) {
        for (float t = 0; t < max; t += DT) {
            if (fl.state() == s) return true;
            fl.update(DT, wiggle, rate, aim);
        }
        return fl.state() == s;
    }

    /** Casts and lures until the bite opens. */
    private static void toBite(FishingLogic fl) {
        fl.onCast(0.62f, 0f, false);
        assertTrue(runUntil(fl, FishingState.BITE, 40f, 0.8f, 0.9f, 0f));
    }

    @Test
    public void chargingEntersAndLeavesReady() {
        Rec r = new Rec();
        FishingLogic fl = make(r, Difficulty.MEDIUM, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, FishingSim.OPEN);
        assertEquals(FishingState.READY, fl.state());
        fl.setCharge(0.3f);
        assertEquals(FishingState.CHARGING, fl.state());
        fl.setCharge(0f);
        assertEquals(FishingState.READY, fl.state());
    }

    @Test
    public void castLandsByPowerAimRodAndJerk() {
        Rec r = new Rec();
        FishingLogic fl = make(r, Difficulty.MEDIUM, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, FishingSim.OPEN);
        fl.setRod(Rod.TRAIL);
        fl.onCast(1f, 0f, false);
        assertEquals(0f, r.castX, 1e-3f);
        assertEquals(20f, r.castZ, 1e-3f);        // Trail, full power: 20 m straight ahead (+Z)

        r = new Rec();
        fl = make(r, Difficulty.MEDIUM, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, FishingSim.OPEN);
        fl.setRod(Rod.MIGHTY);
        fl.onCast(0.05f, 0f, false);
        assertEquals(28f * (0.35f + 0.65f * 0.05f), r.castZ, 1e-3f);

        // aim left (-1) on the screen is +x when the boat faces +Z; 35 degrees off the bow axis
        r = new Rec();
        fl = make(r, Difficulty.MEDIUM, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, FishingSim.OPEN);
        fl.onCast(1f, -1f, false);
        assertEquals(20f * Math.sin(Math.toRadians(35)), r.castX, 1e-3f);
        assertEquals(20f * Math.cos(Math.toRadians(35)), r.castZ, 1e-3f);

        // boat yaw turns the cast
        r = new Rec();
        fl = make(r, Difficulty.MEDIUM, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, FishingSim.OPEN);
        fl.setBoat(10f, 20f, (float) Math.PI / 2f);
        fl.onCast(1f, 0f, false);
        assertEquals(30f, r.castX, 1e-3f);
        assertEquals(20f, r.castZ, 1e-3f);

        // jerky: 15% less range and a 5 degree error
        r = new Rec();
        fl = make(r, Difficulty.MEDIUM, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, FishingSim.OPEN);
        fl.onCast(1f, 0f, true);
        float d = (float) Math.hypot(r.castX, r.castZ);
        assertEquals(17f, d, 1e-3f);
        double deg = Math.toDegrees(Math.atan2(r.castX, r.castZ));
        assertEquals(5.0, Math.abs(deg), 1e-3);
    }

    @Test
    public void biteChanceFactorFollowsSchoolDistance() {
        float[] zs = {15f, 21f, 25f, 40f};
        float[] want = {1f, 0.6f, 0.6f, 0.15f};   // 0 m, 5.x m after cast... see below
        Rec r = new Rec();
        FishingLogic fl = make(r, Difficulty.MEDIUM, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, FishingSim.OPEN);
        fl.setSpot(0f, 20f, Species.YELLOW_PERCH, Species.BROOK_TROUT);
        fl.onCast(1f, 0f, false);                 // lands at z=20: 0 m from the centre
        assertEquals(0f, fl.schoolDistance(), 1e-3f);
        assertEquals(1f, fl.distFactor(), 0f);
        fl = make(r, Difficulty.MEDIUM, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, FishingSim.OPEN);
        fl.setSpot(0f, 30f, Species.YELLOW_PERCH, Species.BROOK_TROUT);
        fl.onCast(1f, 0f, false);                 // 10 m short
        assertEquals(10f, fl.schoolDistance(), 1e-3f);
        assertEquals(0.6f, fl.distFactor(), 0f);
        fl = make(r, Difficulty.MEDIUM, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, FishingSim.OPEN);
        fl.setSpot(0f, 60f, Species.YELLOW_PERCH, Species.BROOK_TROUT);
        fl.onCast(1f, 0f, false);                 // 40 m short
        assertEquals(0.15f, fl.distFactor(), 0f);
    }

    @Test
    public void fullVisitGoesThroughEveryState() {
        Rec r = new Rec();
        FishingLogic fl = make(r, Difficulty.MEDIUM, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, FishingSim.OPEN);
        fl.setCharge(0.5f);
        toBite(fl);
        assertEquals(2.0f, r.biteWindow, 0f);
        fl.onPull();
        assertEquals(FishingState.FIGHT, fl.state());
        FightModel f = fl.fight();
        for (int i = 0; i < 60 * 60 && fl.state() == FishingState.FIGHT; i++) {
            if (i % 50 == 0) fl.onCycle();
            fl.update(DT, 0f, 1.2f, f.fishPos());
        }
        assertEquals(FishingState.LANDING, fl.state());
        run(fl, 3.4f, 0f, 0f, 0f);
        assertEquals(FishingState.READY, fl.state());
        assertNotNull(r.caught);
        assertTrue(r.caught.points >= 1);
        assertEquals(r.caught.points, fl.scoring().score());
        assertTrue(fl.scoring().offered() >= r.caught.points);
        String[] order = {"READY>CHARGING", "CHARGING>CAST", "CAST>LURING", "LURING>NIBBLE", "NIBBLE>BITE", "BITE>FIGHT",
                "FIGHT>LANDING", "LANDING>READY"};
        int at = 0;
        for (String s : r.log) if (at < order.length && s.equals(order[at])) at++;
        assertEquals(r.log.toString(), order.length, at);
    }

    @Test
    public void noPullInTheWindowMissesWithNoPenalty() {
        Rec r = new Rec();
        FishingLogic fl = make(r, Difficulty.MEDIUM, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, FishingSim.OPEN);
        toBite(fl);
        int before = fl.scoring().score();
        run(fl, 2.05f, 0.8f, 0f, 0f);
        assertEquals(FishingState.MISSED, fl.state());
        assertEquals(1, r.count("missed:NO_PULL"));
        run(fl, 0.9f, 0f, 0f, 0f);
        assertEquals(FishingState.READY, fl.state());
        assertEquals(before, fl.scoring().score());
    }

    @Test
    public void earlyPullIsAQuietTickAndDoesNotHook() {
        Rec r = new Rec();
        FishingLogic fl = make(r, Difficulty.MEDIUM, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, FishingSim.OPEN);
        fl.onCast(0.62f, 0f, false);
        runUntil(fl, FishingState.LURING, 3f, 0.8f, 0f, 0f);
        fl.onPull();
        assertEquals(1, r.count("tooSoon"));
        assertEquals(FishingState.LURING, fl.state());
        assertEquals(0, r.count("hooked"));
        fl.onPull();   // in READY: ignored silently
    }

    @Test
    public void matchZeroNeverBitesAndHintsAfterEightSeconds() {
        Rec r = new Rec();
        // Pike and Lake Trout both ignore the Worm
        FishingLogic fl = make(r, Difficulty.MEDIUM, Lure.WORM, Species.NORTHERN_PIKE, Species.LAKE_TROUT, FishingSim.OPEN);
        fl.onCast(0.62f, 0f, false);
        assertNull(fl.target());
        run(fl, 7f, 0.9f, 0f, 0f);
        assertEquals(0, r.count("notInterested"));
        run(fl, 3f, 0.9f, 0f, 0f);
        assertEquals(1, r.count("notInterested"));
        run(fl, 30f, 0.9f, 0f, 0f);
        assertEquals(0, r.count("nibble"));
        assertEquals(0, r.count("bite"));
        assertEquals(0f, fl.attract(), 0f);
    }

    @Test
    public void stoppingForTwoAndAHalfSecondsGivesUpAndKeepsTheSchool() {
        Rec r = new Rec();
        FishingLogic fl = make(r, Difficulty.MEDIUM, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, FishingSim.OPEN);
        fl.onCast(0.62f, 0f, false);
        run(fl, 1.2f, 0f, 0f, 0f);            // cast flight
        run(fl, 2.3f, 0f, 0f, 0f);
        assertEquals(FishingState.LURING, fl.state());
        run(fl, 0.3f, 0f, 0f, 0f);
        assertEquals(FishingState.READY, fl.state());
        assertEquals(1, r.count("gaveUp"));
        fl.onCast(0.62f, 0f, false);          // the school is still there: the same spot casts again
        assertEquals(FishingState.CAST, fl.state());
    }

    @Test
    public void tooFastCrankSpooksAndSlowCrankAttracts() {
        Rec r = new Rec();
        FishingLogic fl = make(r, Difficulty.MEDIUM, Lure.PLUG, Species.LAKE_TROUT, Species.NORTHERN_PIKE, FishingSim.OPEN);
        fl.onCast(0.62f, 0f, false);
        run(fl, 1.2f, 0f, 0f, 0f);
        run(fl, 1.5f, 0f, 0.9f, 0f);
        float good = fl.attract();
        assertTrue(good > 0.2f);
        run(fl, 1.0f, 0f, 2.0f, 0f);          // faster than 1.4 cycles/s spooks
        assertTrue(fl.attract() < good);
    }

    @Test
    public void castOnLandSnagsThenFreesWithAWiggle() {
        WorldProbe land = (x, z) -> z > 12f ? 0f : 100f;      // shore at z = 12
        Rec r = new Rec();
        FishingLogic fl = make(r, Difficulty.MEDIUM, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, land);
        fl.onCast(0.62f, 0f, false);                          // lands at z 15: on land
        run(fl, 1.2f, 0f, 0f, 0f);
        assertEquals(FishingState.SNAGGED, fl.state());
        run(fl, 1.0f, 0.9f, 0f, 0f);
        assertEquals(FishingState.LURING, fl.state());
        assertEquals(1, r.count("freed"));
    }

    @Test
    public void unfreedSnagCutsTheLineWithNoPenalty() {
        WorldProbe land = (x, z) -> z > 12f ? 0f : 100f;
        Rec r = new Rec();
        FishingLogic fl = make(r, Difficulty.MEDIUM, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, land);
        fl.onCast(0.62f, 0f, false);
        run(fl, 1.2f, 0f, 0f, 0f);
        run(fl, 2.1f, 0.2f, 0f, 0f);
        assertEquals(FishingState.READY, fl.state());
        assertEquals(1, r.count("missed:SNAG_CUT"));
        assertEquals(0, fl.scoring().score());
    }

    @Test
    public void withinFourMetresOfLandAlsoSnags() {
        WorldProbe near = (x, z) -> 3.9f;
        Rec r = new Rec();
        FishingLogic fl = make(r, Difficulty.MEDIUM, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, near);
        fl.onCast(0.62f, 0f, false);
        run(fl, 1.2f, 0f, 0f, 0f);
        assertEquals(FishingState.SNAGGED, fl.state());
        WorldProbe ok = (x, z) -> 4.1f;
        fl = make(r, Difficulty.MEDIUM, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, ok);
        fl.onCast(0.62f, 0f, false);
        run(fl, 1.2f, 0f, 0f, 0f);
        assertEquals(FishingState.LURING, fl.state());
    }

    @Test
    public void snappedLineEndsTheFightWithTheFishGone() {
        Rec r = new Rec();
        FishingLogic fl = make(r, Difficulty.HARD, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, FishingSim.OPEN);
        fl.setTuning(FightTuning.TICKET);
        toBite(fl);
        fl.onPull();
        for (int i = 0; i < 60 * 20 && fl.state() == FishingState.FIGHT; i++) {
            float fp = fl.fight().fishPos();
            fl.update(DT, 0f, 1f, fp > 0f ? fp - 0.6f : fp + 0.6f);
        }
        assertEquals(FishingState.MISSED, fl.state());
        assertEquals(1, r.count("snap"));
        assertEquals(1, r.count("missed:SNAP"));
        assertEquals(0, fl.scoring().score());
    }

    @Test
    public void quietFightEscapesByStall() {
        Rec r = new Rec();
        FishingLogic fl = make(r, Difficulty.MEDIUM, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, FishingSim.OPEN);
        toBite(fl);
        fl.onPull();
        for (int i = 0; i < 60 * 30 && fl.state() == FishingState.FIGHT; i++) fl.update(DT, 0f, 0f, fl.fight().fishPos());
        assertEquals(FishingState.MISSED, fl.state());
        assertEquals(1, r.count("missed:STALL"));
    }

    @Test
    public void easyHooksWithNoZoneAndNeverSnaps() {
        Rec r = new Rec();
        FishingLogic fl = make(r, Difficulty.EASY, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, FishingSim.OPEN);
        toBite(fl);
        fl.onPull();
        for (int i = 0; i < 60 * 40 && fl.state() == FishingState.FIGHT; i++) {
            if (i % 45 == 0) fl.onCycle();
            fl.update(DT, 0f, 1f, 0.9f);   // aim is nonsense; Easy ignores it
        }
        assertEquals(0, r.count("snap"));
        assertEquals(FishingState.LANDING, fl.state());
    }

    @Test
    public void lureChoicePicksTheSpeciesThatLovesIt() {
        // Spoon: Rainbow 2 vs Smallmouth 0; Popper: Smallmouth 2 vs Rainbow 0
        for (int s = 0; s < 20; s++) {
            FishingLogic fl = new FishingLogic(new Random(s), FishingSim.OPEN);
            fl.setBoat(0f, 0f, 0f);
            fl.setSpot(0f, 15f, Species.RAINBOW_TROUT, Species.SMALLMOUTH_BASS);
            fl.setLure(Lure.SPOON);
            fl.onCast(0.62f, 0f, false);
            assertEquals(Species.RAINBOW_TROUT, fl.target());
            assertEquals(2, fl.targetMatch());
            fl = new FishingLogic(new Random(s), FishingSim.OPEN);
            fl.setBoat(0f, 0f, 0f);
            fl.setSpot(0f, 15f, Species.RAINBOW_TROUT, Species.SMALLMOUTH_BASS);
            fl.setLure(Lure.POPPER);
            fl.onCast(0.62f, 0f, false);
            assertEquals(Species.SMALLMOUTH_BASS, fl.target());
        }
    }

    @Test
    public void tiesAvoidTheLastFishAndSameSeedGivesTheSameVisit() {
        // Worm: Perch 2 and Brook 2 tie, so back-to-back catches alternate
        FishingLogic fl = new FishingLogic(new Random(4), FishingSim.OPEN);
        fl.setBoat(0f, 0f, 0f);
        fl.setSpot(0f, 15f, Species.YELLOW_PERCH, Species.BROOK_TROUT);
        fl.setLure(Lure.WORM);
        Species prev = null;
        for (int visit = 0; visit < 4; visit++) {
            fl.onCast(0.62f, 0f, false);
            Species t = fl.target();
            if (prev != null) assertNotEquals(prev, t);
            assertTrue(runUntil(fl, FishingState.BITE, 40f, 0.8f, 0f, 0f));
            fl.onPull();
            for (int i = 0; i < 60 * 60 && fl.state() == FishingState.FIGHT; i++) {
                if (i % 40 == 0) fl.onCycle();
                fl.update(DT, 0f, 1.2f, fl.fight().fishPos());
            }
            run(fl, 3.4f, 0f, 0f, 0f);
            prev = t;
        }
        FishingSim.Kid k = new FishingSim.Kid();
        FishingSim.Outcome a = FishingSim.visit(5, Difficulty.MEDIUM, Rod.TRAIL, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, FightTuning.LAB, k);
        FishingSim.Outcome b = FishingSim.visit(5, Difficulty.MEDIUM, Rod.TRAIL, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, FightTuning.LAB, k);
        assertEquals(a.seconds, b.seconds, 0f);
        assertEquals(a.points, b.points);
    }

    @Test
    public void lureAndRodChangeOnlyWhileReady() {
        Rec r = new Rec();
        FishingLogic fl = make(r, Difficulty.MEDIUM, Lure.WORM, Species.YELLOW_PERCH, Species.BROOK_TROUT, FishingSim.OPEN);
        fl.onCast(0.62f, 0f, false);
        fl.setLure(Lure.SPOON);
        fl.setRod(Rod.MIGHTY);
        assertEquals(Lure.WORM, fl.lure());
        assertEquals(Rod.TRAIL, fl.rod());
    }

    @Test
    public void castWithoutASpotIsIgnored() {
        FishingLogic fl = new FishingLogic(new Random(1), FishingSim.OPEN);
        fl.onCast(1f, 0f, false);
        assertEquals(FishingState.READY, fl.state());
    }
}
