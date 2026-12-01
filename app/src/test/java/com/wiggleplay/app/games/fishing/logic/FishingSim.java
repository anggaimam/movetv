package com.wiggleplay.app.games.fishing.logic;

import java.util.Random;

/** Test helper: plays whole visits and single fights with scripted children. Not shipped. */
final class FishingSim {

    /** How the child aims while reeling. */
    enum Aim { PERFECT, OFF, RANDOM70 }

    /** A scripted child. */
    static final class Kid {
        float chargeS = 1.2f, power = 0.62f, wiggle = 0.8f, lureCrank = 0.9f, reelRate = 0.8f, pullDelayS = 0.5f;
        Aim aim = Aim.PERFECT;
        float offBy = 0.5f, onFraction = 0.7f;
    }

    /** What a visit gave. */
    static final class Outcome {
        FishingEvents.Miss miss;
        boolean landed, hooked;
        float seconds, fightSeconds;
        int points;
        Species species;
    }

    /** The school sits 15 m ahead of the boat (a 0.62 power Trail cast lands on it). */
    static final float SCHOOL_Z = 15f;

    private FishingSim() { }

    /** A lake with no land anywhere near. */
    static final WorldProbe OPEN = (x, z) -> 1000f;

    /**
     * One fight from the first cycle to the result.
     * @return seconds, or -1 when it snapped, -2 when the fish escaped
     */
    static float fight(long seed, Difficulty d, Rod rod, Species sp, int need, FightTuning t, Kid k, float[] resultOut) {
        Random rnd = new Random(seed);
        FightModel f = new FightModel(rnd);
        f.start(d, rod, sp, need, t);
        float dt = 1f / 60f, phase = 0f, flip = 0f;
        boolean on = true;
        for (int i = 0; i < 60 * 120; i++) {
            if (k.aim == Aim.RANDOM70 && (flip -= dt) <= 0f) {
                flip = 0.5f;
                on = rnd.nextFloat() < k.onFraction;
            }
            float fp = f.fishPos();
            float aim;
            if (k.aim == Aim.PERFECT || (k.aim == Aim.RANDOM70 && on)) aim = fp;
            else aim = fp > 0f ? fp - k.offBy : fp + k.offBy;
            aim = Math.max(-1f, Math.min(1f, aim));
            phase += k.reelRate * dt;
            if (phase >= 1f) {
                phase -= 1f;
                f.onCycle();
            }
            FightModel.Result r = f.update(dt, aim);
            if (r == FightModel.Result.LANDED) return f.time();
            if (r == FightModel.Result.SNAPPED) return -1f;
            if (r == FightModel.Result.ESCAPED) return -2f;
        }
        return -3f;
    }

    /** One whole visit: charge, cast, lure, pull, fight, landing. */
    static Outcome visit(long seed, Difficulty d, Rod rod, Lure lure, Species a, Species b, FightTuning t, Kid k) {
        Random rnd = new Random(seed);
        FishingLogic fl = new FishingLogic(rnd, OPEN);
        final Outcome o = new Outcome();
        fl.setEvents(new FishingEvents() {
            @Override public void onHooked(Catch c) { o.hooked = true; o.species = c.species; }
            @Override public void onCatch(Catch c) { o.landed = true; o.points = c.points; }
            @Override public void onMissed(Miss why) { o.miss = why; }
        });
        fl.setDifficulty(d);
        fl.setTuning(t);
        fl.setRod(rod);
        fl.setLure(lure);
        fl.setBoat(0f, 0f, 0f);
        fl.setSpot(0f, SCHOOL_Z, a, b);
        float dt = 1f / 60f, pull = -1f, phase = 0f, charge = 0f, fightStart = -1f;
        float t0 = 0f;
        boolean cast = false;
        for (int i = 0; i < 60 * 150; i++) {
            t0 += dt;
            FishingState s = fl.state();
            if (!cast) {
                charge += dt;
                fl.setCharge(Math.min(1f, charge / 1.5f));
                if (charge >= k.chargeS) {
                    fl.onCast(k.power, 0f, false);
                    cast = true;
                }
            }
            float wig = 0f, rate = 0f, aim = 0f;
            if (s == FishingState.LURING || s == FishingState.NIBBLE) {
                if (lure.action == Lure.Action.WIGGLE) wig = k.wiggle;
                else rate = k.lureCrank;
            }
            if (s == FishingState.BITE) {
                if (pull < 0f) pull = 0f;
                pull += dt;
                if (pull >= k.pullDelayS) {
                    fl.onPull();
                    pull = -1f;
                }
            }
            if (s == FishingState.FIGHT) {
                if (fightStart < 0f) fightStart = t0;
                FightModel f = fl.fight();
                float fp = f.fishPos();
                if (k.aim == Aim.PERFECT) aim = fp;
                else aim = fp > 0f ? fp - k.offBy : fp + k.offBy;
                phase += k.reelRate * dt;
                if (phase >= 1f) {
                    phase -= 1f;
                    fl.onCycle();
                }
            }
            fl.update(dt, wig, rate, aim);
            if (o.landed && fl.state() == FishingState.READY) break;
            if (o.miss != null && fl.state() == FishingState.READY) break;
            if (fl.state() == FishingState.READY && cast) break;   // gave up
        }
        o.seconds = t0;
        o.fightSeconds = fightStart < 0f ? 0f : t0 - fightStart;
        return o;
    }
}
