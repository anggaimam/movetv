package com.wiggleplay.app.games.fishing.logic;

import java.util.Random;

/**
 * The aim-zone fight (plain Java). The fish swims left and right ({@link FishAI}); every reel cycle counts only while
 * the aim is inside the green zone; off target the line tightens and snaps after a few seconds at full tension.
 * Easy has no zone, never snaps, and ignores the aim.
 */
public final class FightModel {

    /** How the fight stands. */
    public enum Result { RUNNING, LANDED, SNAPPED, ESCAPED }

    private static final float START_TENSION = 0.3f, FALL = 0.5f, STALL_RISE = 0.2f, STALL_AFTER_S = 2.0f;
    private static final float RED_DECAY = 0.5f, FULL = 0.999f;
    /** F-15: after the hook the child needs a moment to raise the pointing hand; until the aim has met the fish once, the line stays calm for this long. */
    public static final float START_GRACE_S = 2.5f;
    private static final float TIMEOUT_S = 25f, TIMEOUT_QUIET_S = 4f, QUIET_ESCAPE_S = 10f, QUIET_ESCAPE_EASY_S = 15f;

    private final FishAI ai;
    private Difficulty diff = Difficulty.MEDIUM;
    private FightTuning tune = FightTuning.LAB;
    private float zoneBase, snapS;
    private int cyclesNeeded = 8, cycles;
    private float progress, tension, redTime, fishPos, lastAim, noCycleT, sinceProgress, fightT;
    private boolean on, engaged;
    private Result result = Result.RUNNING;

    /** @param rnd the seeded random */
    public FightModel(Random rnd) {
        this.ai = new FishAI(rnd);
    }

    /**
     * Starts a fight.
     * @param d the level
     * @param rod the rod
     * @param sp the hooked species
     * @param cyclesNeeded cycles that land the fish (6 to 14, 16 for the big one)
     * @param t the numbers
     */
    public void start(Difficulty d, Rod rod, Species sp, int cyclesNeeded, FightTuning t) {
        this.diff = d;
        this.tune = t;
        this.cyclesNeeded = Math.max(1, cyclesNeeded);
        this.zoneBase = (d == Difficulty.HARD ? t.zoneHard : t.zoneMedium) * rod.zoneFactor;
        this.snapS = d.snapS * rod.line;
        ai.start(sp, d, t);
        fishPos = d.zone ? ai.pos() : 0f;
        cycles = 0;
        progress = 0f;
        tension = START_TENSION;
        redTime = 0f;
        lastAim = 0f;
        noCycleT = 0f;
        sinceProgress = 0f;
        fightT = 0f;
        on = false;
        engaged = false;
        result = Result.RUNNING;
    }

    /**
     * One reel cycle was counted (call from the cycle detector). Counts when the aim is on the fish (always on Easy).
     */
    public void onCycle() {
        if (result != Result.RUNNING) return;
        noCycleT = 0f;
        if (diff.zone && Math.abs(lastAim - fishPos) > zone()) return;
        cycles++;
        progress = Math.min(1f, cycles / (float) cyclesNeeded);
        sinceProgress = 0f;
        if (progress >= 1f) result = Result.LANDED;
    }

    /**
     * Advances the fight.
     * @param dt seconds
     * @param aim the child's aim, -1 to +1 (ignored on Easy)
     * @return the result so far
     */
    public Result update(float dt, float aim) {
        if (result != Result.RUNNING) return result;
        fightT += dt;
        noCycleT += dt;
        sinceProgress += dt;
        if (!diff.zone) {
            fishPos = 0f;
            if (sinceProgress > QUIET_ESCAPE_EASY_S) result = Result.ESCAPED;
            return result;
        }
        lastAim = aim;
        fishPos = ai.update(dt);
        float z = zone();
        if (tune.magnet > 0f) {
            float d = aim - fishPos;
            float near = 1f - Math.abs(d) / (z * 2.2f);
            if (near > 0f) {
                ai.setPos(fishPos + d * Math.min(1f, tune.magnet * near * dt));
                fishPos = ai.pos();
            }
        }
        on = Math.abs(aim - fishPos) <= zone();
        if (on) {
            engaged = true;
            tension -= FALL * dt;
        } else if (engaged || fightT > START_GRACE_S) {
            tension += diff.tensionRise * dt;
        }
        if (noCycleT > STALL_AFTER_S && (engaged || fightT > START_GRACE_S)) tension += STALL_RISE * dt;
        if (tension < 0f) tension = 0f;
        if (tension > 1f) tension = 1f;
        if (tension >= FULL) {
            redTime += dt;
            if (redTime >= snapS) {
                result = Result.SNAPPED;
                return result;
            }
        } else {
            redTime = Math.max(0f, redTime - RED_DECAY * dt);
        }
        if (sinceProgress > QUIET_ESCAPE_S || (fightT > TIMEOUT_S && sinceProgress > TIMEOUT_QUIET_S)) {
            result = Result.ESCAPED;
        }
        return result;
    }

    /** @return the current zone half-width (rod factor and stickiness included) */
    public float zone() {
        return diff.zone ? zoneBase * (on ? tune.widenOnTarget : 1f) : 0f;
    }

    /** @return the fish position -1 to +1 (0 on Easy) */
    public float fishPos() { return fishPos; }
    /** @return progress 0 to 1 */
    public float progress() { return progress; }
    /** @return line tension 0 to 1 */
    public float tension() { return tension; }
    /** @return 0 to 1: how close the line is to snapping (for the red flash) */
    public float redFrac() { return snapS > 0f ? Math.min(1f, redTime / snapS) : 0f; }
    /** @return true while the aim is inside the zone */
    public boolean onTarget() { return !diff.zone || on; }
    /** @return cycles counted */
    public int cycles() { return cycles; }
    /** @return cycles needed */
    public int cyclesNeeded() { return cyclesNeeded; }
    /** @return seconds since the fight began */
    public float time() { return fightT; }
    /** @return the result */
    public Result result() { return result; }
}
