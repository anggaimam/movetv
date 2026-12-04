package com.wiggleplay.app.games.fishing.logic;

import java.util.Random;

/**
 * The rules of one fishing visit (plain Java, no android): READY, CHARGING, CAST, LURING, NIBBLE, BITE, FIGHT, LANDING,
 * plus MISSED and SNAGGED. Inputs come from the F-01 detectors ({@link #setCharge}, {@link #onCast}, {@link #onPull},
 * {@link #onCycle}, and the per-frame {@link #update}); results go out through {@link FishingEvents}.
 * <p>
 * Coordinates: metres, x east, z south, yaw 0 faces +Z. A negative {@code aimX} (screen left) turns the cast toward
 * +x when the boat faces +Z, so the cast direction angle is {@code yaw - aimX x 35 degrees}.
 * Deterministic for a given seeded {@link Random}; the per-frame path does not allocate (a {@link Catch} is made once
 * per hooked fish).
 */
public final class FishingLogic {

    /** Seconds from release to the splash. */
    public static final float CAST_S = 1.1f;
    /** Full aim in degrees. */
    public static final float AIM_DEG = 35f;
    /** Seconds the child may stop luring before the fish lose interest. */
    public static final float IDLE_GIVE_UP_S = 2.5f;
    /** Seconds before the "not interested" hint when nothing likes the lure. */
    public static final float NOT_INTERESTED_S = 8f;
    /** A landing closer than this to land snags the line. */
    public static final float SNAG_DIST = 4f;
    /** Seconds to free a snag. */
    public static final float SNAG_S = 2f;

    private static final float NIBBLE_AT = 0.35f, BITE_AT = 0.6f;
    private static final float NIBBLE_MIN_S = 1.2f, NIBBLE_MAX_S = 3.5f, BITE_MIN_S = 0.8f, BITE_MAX_S = 2.0f;
    private static final float NIBBLE_GIVE_UP_S = 6f, MISSED_S = 0.8f, LANDING_S = 3.2f;
    private static final float RATE_LOVED = 0.34f, RATE_OKAY = 0.15f, DECAY_IDLE = 0.05f, DECAY_SPOOK = 0.25f;
    private static final float CRANK_LO = 0.4f, CRANK_HI = 1.4f, SNAG_WIGGLE = 0.5f, SNAG_FREE_S = 0.4f;
    private static final float JERKY_RANGE = 0.85f, JERKY_ERR_DEG = 5f, MIN_RANGE_FRAC = 0.35f;
    private static final float BIG_CHANCE = 0.12f;

    private final Random rnd;
    private final WorldProbe world;
    private final FightModel fight;
    private final Scoring scoring = new Scoring();
    private FishingEvents ev = FishingEvents.NONE;
    private FightTuning tuning = FightTuning.LAB;

    private Difficulty diff = Difficulty.MEDIUM;
    private Rod rod = Rod.TRAIL;
    private Lure lure = Lure.WORM;
    private float boatX, boatZ, boatYaw;
    private float schoolX, schoolZ;
    private final Species[] spotSpecies = new Species[2];
    private int nSpecies;
    private Species last;

    private FishingState state = FishingState.READY;
    private float stateT;
    private float lureX, lureZ, castPower, distFactor, schoolDist;
    private Species target;
    private int targetMatch;
    private float attract, luringT, idleT, nibbleDelay, biteDelay, nibbleT;
    private boolean nibbled, notified;
    private float pendU;
    private boolean pendBig;
    private int pendPoints;
    private Catch current;
    private float snagFreeT;
    private float lastCharge;

    /**
     * @param rnd seeded random (the whole visit is deterministic for a seed)
     * @param world the lake probe for snags
     */
    public FishingLogic(Random rnd, WorldProbe world) {
        this.rnd = rnd;
        this.world = world;
        this.fight = new FightModel(rnd);
    }

    // ------------------------------------------------------------------ set-up

    /** @param e the listener (null for none) */
    public void setEvents(FishingEvents e) { ev = e == null ? FishingEvents.NONE : e; }
    /** @param d the level */
    public void setDifficulty(Difficulty d) { diff = d; }
    /** @param t the fight numbers (default {@link FightTuning#LAB}) */
    public void setTuning(FightTuning t) { tuning = t; }
    /** @param r the rod (changes only while READY) */
    public void setRod(Rod r) { if (state == FishingState.READY) rod = r; }
    /** @param l the lure (changes only while READY) */
    public void setLure(Lure l) { if (state == FishingState.READY) lure = l; }

    /**
     * Where the boat (or the player) stands and faces.
     * @param x east, metres
     * @param z south, metres
     * @param yaw radians, 0 faces +Z
     */
    public void setBoat(float x, float z, float yaw) {
        boatX = x;
        boatZ = z;
        boatYaw = yaw;
    }

    /**
     * The spot's school. Call before casting.
     * @param cx school centre, east
     * @param cz school centre, south
     * @param a first species at the spot
     * @param b second species (may be null)
     */
    public void setSpot(float cx, float cz, Species a, Species b) {
        schoolX = cx;
        schoolZ = cz;
        spotSpecies[0] = a;
        spotSpecies[1] = b;
        nSpecies = b == null ? 1 : 2;
    }

    /** Back to READY for a new spot; the score and the last species stay. */
    public void resetVisit() {
        enter(FishingState.READY);
        attract = 0f;
    }

    // ------------------------------------------------------------------ inputs

    /**
     * Rod-back charge from the cast detector (call every frame it changes).
     * @param charge 0 (idle) to 1
     */
    public void setCharge(float charge) {
        lastCharge = charge;
        if (state == FishingState.READY && charge > 0f) enter(FishingState.CHARGING);
        else if (state == FishingState.CHARGING && charge <= 0f) enter(FishingState.READY);
    }

    /**
     * A cast was released (from {@code CastDetect.Listener}).
     * @param power 0.05 to 1
     * @param aimX -1 (screen left) to +1
     * @param jerky true when the arm dropped faster than 4 sw/s
     */
    public void onCast(float power, float aimX, boolean jerky) {
        if (state != FishingState.READY && state != FishingState.CHARGING) return;
        if (nSpecies == 0) return;
        float p = Math.max(0.05f, Math.min(1f, power));
        float range = rod.range * (MIN_RANGE_FRAC + (1f - MIN_RANGE_FRAC) * p);
        float ang = boatYaw - Math.max(-1f, Math.min(1f, aimX)) * (float) Math.toRadians(AIM_DEG);
        if (jerky) {
            range *= JERKY_RANGE;
            ang += (rnd.nextBoolean() ? 1f : -1f) * (float) Math.toRadians(JERKY_ERR_DEG);
        }
        castPower = p;
        lureX = boatX + (float) Math.sin(ang) * range;
        lureZ = boatZ + (float) Math.cos(ang) * range;
        float dx = lureX - schoolX, dz = lureZ - schoolZ;
        schoolDist = (float) Math.sqrt(dx * dx + dz * dz);
        distFactor = schoolDist < 6f ? 1f : (schoolDist < 14f ? 0.6f : 0.15f);
        pickTarget();
        resetLuring();
        enter(FishingState.CAST);
        ev.onCast(lureX, lureZ, p, CAST_S);
    }

    /** A pull (from {@code PullDetect.Listener}). Hooks the fish inside the bite window, otherwise a quiet tick. */
    public void onPull() {
        if (state == FishingState.BITE) {
            hook();
        } else if (state == FishingState.LURING || state == FishingState.NIBBLE) {
            ev.onTooSoon();
        }
    }

    /** One reel cycle (from {@code CycleDetect.Listener}); counted by the fight. */
    public void onCycle() {
        if (state == FishingState.FIGHT) fight.onCycle();
    }

    /**
     * Advances the visit.
     * @param dt seconds
     * @param wiggle {@code WiggleDetect.wiggle()} 0 to 1
     * @param crankRate {@code CycleDetect.rate()} in cycles per second
     * @param aim {@code AimFollow.aim()} -1 to +1
     */
    public void update(float dt, float wiggle, float crankRate, float aim) {
        stateT += dt;
        switch (state) {
            case CAST:
                if (stateT >= CAST_S) {
                    ev.onSplash(lureX, lureZ);
                    if (world.distToLand(lureX, lureZ) < SNAG_DIST) {
                        snagFreeT = 0f;
                        enter(FishingState.SNAGGED);
                        ev.onSnagged();
                    } else {
                        enter(FishingState.LURING);
                    }
                }
                break;
            case LURING:
            case NIBBLE:
                lure(dt, wiggle, crankRate);
                break;
            case BITE:
                if (stateT >= diff.biteWindowS) {
                    ev.onMissed(FishingEvents.Miss.NO_PULL);
                    enter(FishingState.MISSED);
                }
                break;
            case FIGHT:
                fightStep(dt, aim);
                break;
            case LANDING:
                if (stateT >= LANDING_S) {
                    scoring.add(current.points);
                    last = current.species;
                    ev.onCatch(current);
                    enter(FishingState.READY);
                }
                break;
            case MISSED:
                if (stateT >= MISSED_S) enter(FishingState.READY);
                break;
            case SNAGGED:
                snagStep(dt, wiggle);
                break;
            default:
                break;
        }
    }

    // ------------------------------------------------------------------ internals

    private void enter(FishingState s) {
        FishingState old = state;
        state = s;
        stateT = 0f;
        if (old != s) ev.onState(old, s);
    }

    /** The species that bites is the one at the spot that loves this lure most (ties avoid the last fish). */
    private void pickTarget() {
        target = null;
        targetMatch = 0;
        int best = 0;
        for (int i = 0; i < nSpecies; i++) {
            int m = TackleTable.match(spotSpecies[i], lure);
            if (m > best) best = m;
        }
        if (best == 0) return;
        int n = 0;
        Species a = null, b = null;
        for (int i = 0; i < nSpecies; i++) {
            Species s = spotSpecies[i];
            if (TackleTable.match(s, lure) != best) continue;
            if (n == 0) a = s;
            else b = s;
            n++;
        }
        if (n == 1 || b == null) target = a;
        else if (a == last) target = b;
        else if (b == last) target = a;
        else target = rnd.nextBoolean() ? a : b;
        targetMatch = best;
    }

    private void resetLuring() {
        attract = 0f;
        luringT = 0f;
        idleT = 0f;
        nibbleT = 0f;
        nibbled = false;
        notified = false;
        nibbleDelay = NIBBLE_MIN_S + rnd.nextFloat() * (NIBBLE_MAX_S - NIBBLE_MIN_S);
    }

    private void lure(float dt, float wiggle, float rate) {
        luringT += dt;
        float q;
        boolean spook = false;
        if (lure.action == Lure.Action.WIGGLE) {
            q = wiggle < 0.2f ? 0f : Math.min(1f, wiggle);
        } else if (rate > CRANK_HI) {
            q = 0f;
            spook = true;
        } else if (rate >= CRANK_LO) {
            q = 1f;
        } else {
            q = rate > 0.15f ? (rate - 0.15f) / (CRANK_LO - 0.15f) * 0.6f : 0f;
        }
        float up = target == null ? 0f : (targetMatch >= 2 ? RATE_LOVED : RATE_OKAY);
        if (spook) attract -= DECAY_SPOOK * dt;
        else if (q > 0f) attract += up * q * distFactor * dt;
        else attract -= DECAY_IDLE * dt;
        if (attract < 0f) attract = 0f;
        if (attract > 1f) attract = 1f;

        if (q < 0.15f && !spook) idleT += dt;
        else idleT = 0f;

        if (target == null && !notified && luringT >= NOT_INTERESTED_S) {
            notified = true;
            ev.onNotInterested();
        }
        if (idleT > IDLE_GIVE_UP_S) {
            ev.onLureGaveUp();
            enter(FishingState.READY);
            return;
        }
        if (target == null) return;
        if (state == FishingState.LURING) {
            if (attract > NIBBLE_AT && luringT >= nibbleDelay) {
                nibbled = true;
                nibbleT = 0f;
                biteDelay = BITE_MIN_S + rnd.nextFloat() * (BITE_MAX_S - BITE_MIN_S);
                enter(FishingState.NIBBLE);
                ev.onNibble();
            }
        } else {
            nibbleT += dt;
            if (attract > BITE_AT && nibbleT >= biteDelay) {
                rollFish();
                scoring.offer(pendPoints);
                enter(FishingState.BITE);
                ev.onBite(diff.biteWindowS);
            } else if (nibbleT > NIBBLE_GIVE_UP_S) {
                resetLuringKeepAttract();
                enter(FishingState.LURING);
            }
        }
    }

    private void resetLuringKeepAttract() {
        nibbled = false;
        nibbleDelay = luringT + NIBBLE_MIN_S + rnd.nextFloat() * (NIBBLE_MAX_S - NIBBLE_MIN_S);
    }

    private void rollFish() {
        boolean big = rnd.nextFloat() < BIG_CHANCE;
        pendBig = big;
        pendU = big ? 0.8f + rnd.nextFloat() * 0.2f : rnd.nextFloat() * 0.8f;
        pendPoints = Scoring.points(target, pendU, targetMatch, diff);
    }

    private void hook() {
        Catch c = new Catch();
        c.species = target;
        c.weightU = pendU;
        c.weightKg = target.weightKg(pendU);
        c.big = pendBig;
        c.match = targetMatch;
        c.points = pendPoints;
        current = c;
        fight.start(diff, rod, target, target.cyclesNeeded(pendU), tuning);
        enter(FishingState.FIGHT);
        ev.onHooked(c);
    }

    private void fightStep(float dt, float aim) {
        FightModel.Result r = fight.update(dt, aim);
        if (r == FightModel.Result.LANDED) {
            enter(FishingState.LANDING);
            ev.onLanding(current);
        } else if (r == FightModel.Result.SNAPPED) {
            ev.onSnap();
            ev.onMissed(FishingEvents.Miss.SNAP);
            enter(FishingState.MISSED);
        } else if (r == FightModel.Result.ESCAPED) {
            ev.onMissed(FishingEvents.Miss.STALL);
            enter(FishingState.MISSED);
        }
    }

    private void snagStep(float dt, float wiggle) {
        if (wiggle >= SNAG_WIGGLE) snagFreeT += dt;
        if (snagFreeT >= SNAG_FREE_S) {
            ev.onSnagFreed();
            resetLuring();
            enter(FishingState.LURING);
        } else if (stateT >= SNAG_S) {
            ev.onMissed(FishingEvents.Miss.SNAG_CUT);
            enter(FishingState.READY);
        }
    }

    // ------------------------------------------------------------------ read-outs

    /** @return the state */
    public FishingState state() { return state; }
    /** @return seconds in the state */
    public float stateTime() { return stateT; }
    /** @return the lure landing point, east */
    public float lureX() { return lureX; }
    /** @return the lure landing point, south */
    public float lureZ() { return lureZ; }
    /** @return metres from the lure to the school centre */
    public float schoolDistance() { return schoolDist; }
    /** @return the bite chance factor of the cast (1, 0.6 or 0.15) */
    public float distFactor() { return distFactor; }
    /** @return attraction 0 to 1 */
    public float attract() { return attract; }
    /** @return the species that would bite, or null when nothing likes the lure */
    public Species target() { return target; }
    /** @return the match of the target (0 when none) */
    public int targetMatch() { return targetMatch; }
    /** @return the hooked or landing fish, or null */
    public Catch current() { return current; }
    /** @return the fight (for the Hud and the view) */
    public FightModel fight() { return fight; }
    /** @return the round score */
    public Scoring scoring() { return scoring; }
    /** @return the cast power of the last cast */
    public float castPower() { return castPower; }
    /** @return the last charge given to {@link #setCharge} */
    public float charge() { return lastCharge; }
    /** @return the rod */
    public Rod rod() { return rod; }
    /** @return the lure */
    public Lure lure() { return lure; }
    /** @return the level */
    public Difficulty difficulty() { return diff; }
}
