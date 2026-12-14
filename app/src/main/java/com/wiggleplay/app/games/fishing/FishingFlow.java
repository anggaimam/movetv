package com.wiggleplay.app.games.fishing;

/**
 * F-14: the round of Gone Fishing as a plain state machine (no Android, so it is tested on the desk). The scene tells it what happens (arrived at a
 * spot, tackle chosen, fish hooked, caught, missed) and asks it what comes next (leave the spot, end the round). The round clock waits while the child chooses tackle
 * (the tackle time runs on its own) and runs while sailing and fishing; a pause stops everything.
 * <p>
 * A visit ends after a catch, after {@link #MISS_LIMIT} misses in a row, when the school is emptied, or after {@link #SPOT_MAX_S} at the spot;
 * never in the middle of a fight. The round ends when the clock runs out; a fight that is going on may finish for up to {@link #OVERTIME_S} more.
 */
public final class FishingFlow {
    /** The parts of a round. */
    public enum Phase { SAILING, TACKLE, FISHING, RESULTS }

    /** Seconds allowed on the tackle screen before the last tackle is taken. */
    public static final float TACKLE_S = 120f;
    /** Seconds at one spot at most. */
    public static final float SPOT_MAX_S = 60f;
    /** Misses in a row that end a visit. */
    public static final int MISS_LIMIT = 3;
    /** Extra seconds a running fight may take after the clock ran out. */
    public static final float OVERTIME_S = 15f;

    private final float roundS;
    private Phase phase = Phase.SAILING;
    private float clock, tackleT, visitT;
    private int misses, catches, visits;
    private boolean paused, fighting, caughtHere, emptied, unlimited;

    /** @param roundS length of the round in seconds (180) */
    public FishingFlow(float roundS) {
        this.roundS = roundS;
    }

    /** A new round: back to sailing, clock at zero. */
    public void start() {
        phase = Phase.SAILING;
        clock = tackleT = visitT = 0f;
        misses = catches = visits = 0;
        paused = fighting = caughtHere = emptied = false;
    }

    /** @param on true for free play (Explore): the round never ends on the clock */
    public void setUnlimited(boolean on) { unlimited = on; }

    /** @param p true to freeze the clock (the pause menu) */
    public void setPaused(boolean p) { paused = p; }

    /** @param dt seconds; moves the clock and the timers of the current part unless paused or finished */
    public void tick(float dt) {
        if (paused || phase == Phase.RESULTS) return;
        if (phase == Phase.TACKLE) {
            tackleT += dt;   // choosing tackle does not use up the round
            return;
        }
        clock += dt;
        if (phase == Phase.FISHING) visitT += dt;
    }

    /** The boat is anchored at a spot and the first-person view is up: the tackle screen opens. */
    public void arrive() {
        if (phase != Phase.SAILING) return;
        phase = Phase.TACKLE;
        tackleT = 0f;
        visitT = 0f;
        misses = 0;
        caughtHere = false;
        emptied = false;
        fighting = false;
        visits++;
    }

    /** @return true when the tackle time (2 minutes) is used up and the scene should take the last tackle for the child */
    public boolean tackleTimeUp() {
        return phase == Phase.TACKLE && tackleT >= TACKLE_S;
    }

    /** The tackle is chosen (by the child or automatically): fishing begins. */
    public void tackleDone() {
        if (phase != Phase.TACKLE) return;
        phase = Phase.FISHING;
        visitT = 0f;
    }

    /** @param on true while a fish is on the line (hooked until landed, snapped or escaped) */
    public void setFighting(boolean on) { fighting = on; }

    /** A fish was landed and counted. */
    public void recordCatch() {
        catches++;
        misses = 0;
        caughtHere = true;
        fighting = false;
    }

    /** A bite or a fight was lost (no pull, snap, stall or a snag cut). */
    public void recordMiss() {
        misses++;
        fighting = false;
    }

    /** The school at the spot has nothing left to bite. */
    public void schoolEmptied() { emptied = true; }

    /** @return true when the visit at this spot should end now (never during a fight) */
    public boolean visitOver() {
        if (phase != Phase.FISHING || fighting) return false;
        return caughtHere || misses >= MISS_LIMIT || emptied || visitT >= SPOT_MAX_S;
    }

    /** @return why the visit is over, for the banner shown while the anchor is about to lift (empty when it is not over) */
    public String overReason() {
        if (!visitOver()) return "";
        if (caughtHere) return "Keep fishing, or put both hands up to sail on";
        if (emptied) return "The fish have gone. Put both hands up to sail on";
        return "Quiet here. Put both hands up to sail on";
    }

    /** The anchor lifts: back to sailing. */
    public void leave() {
        if (phase == Phase.FISHING || phase == Phase.TACKLE) phase = Phase.SAILING;
        fighting = false;
    }

    /** @return true when the round is over: the clock ran out and no fight is still allowed to run */
    public boolean roundOver() {
        if (phase == Phase.RESULTS) return true;
        if (unlimited) return false;
        return clock >= roundS && (!fighting || clock >= roundS + OVERTIME_S);
    }

    /** The results screen starts. */
    public void finish() { phase = Phase.RESULTS; }

    /** @return the part of the round */
    public Phase phase() { return phase; }
    /** @return seconds of the round used */
    public float clock() { return clock; }
    /** @return seconds left on the round clock (never below 0) */
    public float left() { return Math.max(0f, roundS - clock); }
    /** @return seconds left for tackle */
    public float tackleLeft() { return Math.max(0f, TACKLE_S - tackleT); }
    /** @return seconds spent fishing at this spot */
    public float visitTime() { return visitT; }
    /** @return fish landed this round */
    public int catches() { return catches; }
    /** @return spots visited this round */
    public int visits() { return visits; }
    /** @return misses in a row at this spot */
    public int misses() { return misses; }
    /** @return true while a fish is on the line */
    public boolean fighting() { return fighting; }
}
