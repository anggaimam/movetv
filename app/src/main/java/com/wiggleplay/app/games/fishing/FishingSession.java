package com.wiggleplay.app.games.fishing;

import android.view.KeyEvent;

import com.wiggleplay.app.core.Scene;
import com.wiggleplay.app.core.Stage;
import com.wiggleplay.app.games.fishing.fish.FishAnimator;
import com.wiggleplay.app.games.fishing.logic.Catch;
import com.wiggleplay.app.games.fishing.logic.Difficulty;
import com.wiggleplay.app.games.fishing.logic.FightModel;
import com.wiggleplay.app.games.fishing.logic.FishingEvents;
import com.wiggleplay.app.games.fishing.logic.FishingLogic;
import com.wiggleplay.app.games.fishing.logic.FishingState;
import com.wiggleplay.app.games.fishing.logic.Lure;
import com.wiggleplay.app.games.fishing.logic.Rod;
import com.wiggleplay.app.games.fishing.logic.Species;
import com.wiggleplay.app.games.fishing.logic.WorldProbe;
import com.wiggleplay.app.gl.Mat4;
import com.wiggleplay.app.gl.fishing.FishFrame;
import com.wiggleplay.app.input.ActiveWrist;
import com.wiggleplay.app.input.AimFollow;
import com.wiggleplay.app.input.CastDetect;
import com.wiggleplay.app.input.CycleDetect;
import com.wiggleplay.app.input.PullDetect;
import com.wiggleplay.app.input.WiggleDetect;
import com.wiggleplay.app.pose.PlayerPose;

import java.util.Random;

/**
 * F-14 (a lean F-11): the first-person fishing at one spot. It owns the {@link FishingLogic}, the five hand detectors that feed it, the camera
 * matrices (so the line, the lure and the fish can be pinned to the picture) and the small facts the HUD needs (flashes, the last catch). The
 * scene tells it where the boat is and calls {@link #update}; {@link FishingHud} draws.
 * <p>
 * The remote always works: OK casts, Up pulls, Right held wiggles, Down held cranks; with no body seen the aim follows the fish by itself.
 */
final class FishingSession implements FishingEvents {
    /** What the scene hears about. */
    interface Listener {
        void onHooked();
        void onCaught(Catch c);
        void onLost(Miss why);
    }

    private final FishingLogic logic;
    private final ActiveWrist aw = new ActiveWrist();
    private final CastDetect cast = new CastDetect(aw);
    private final WiggleDetect wig = new WiggleDetect(aw);
    private final PullDetect pull = new PullDetect(aw);
    private final CycleDetect cyc = new CycleDetect(aw);
    private final AimFollow follow = new AimFollow(aw, cyc);
    private final Random rnd = new Random(5);
    private Listener listener;
    private Difficulty diff = Difficulty.MEDIUM;
    private final float[] proj = new float[16], view = new float[16], vp = new float[16];
    private final float[] eye = new float[3], target = new float[3], up = {0f, 1f, 0f}, tmp = new float[3];
    private float lookYaw, eyeX, eyeY, eyeZ, clock, lockUntil;
    private float biteFlash, hookFlash, catchShown, splashT, nibbleT, tooSoonT, lostT, snapT, keyCrankT, castT;
    private Catch lastCatch, shownCatch;
    private Miss lastMiss;
    private boolean snagged;
    private long nowMs;
    private float fishX, fishY, fishZ, fishYaw, leap;
    private Species school0, school1;
    private float schoolX, schoolZ;

    FishingSession(WorldProbe probe) {
        logic = new FishingLogic(new Random(17), probe);
        logic.setEvents(this);
    }

    void setListener(Listener l) { listener = l; }

    /**
     * A new spot.
     * @param d the level
     * @param spot the planned spot
     * @param pov where the child stands and looks
     * @param rod chosen rod
     * @param lure chosen lure
     */
    void begin(Difficulty d, SpotPlanner.Spot spot, Pov pov, Rod rod, Lure lure) {
        diff = d;
        logic.setDifficulty(d);
        logic.resetVisit();
        logic.setRod(rod);
        logic.setLure(lure);
        lookYaw = (float) Math.atan2(pov.targetX - pov.eyeX, pov.targetZ - pov.eyeZ);
        logic.setBoat(pov.eyeX, pov.eyeZ, lookYaw);
        logic.setSpot(spot.x, spot.z, spot.species[0], spot.species[1]);
        school0 = spot.species[0];
        school1 = spot.species[1];
        pull.setEasy(d.easyPull());
        pull.disarm();
        aw.reset();
        cast.reset();
        wig.reset();
        pull.reset();
        cyc.reset();
        follow.reset();
        cast.setListener((power, aim, jerky) -> logic.onCast(power, aim, jerky));
        pull.setListener(() -> logic.onPull());
        cyc.setListener(() -> logic.onCycle());
        biteFlash = hookFlash = catchShown = snapT = lostT = 0f;
        snagged = false;
        lastCatch = null;
        schoolX = spot.x;
        schoolZ = spot.z;
    }

    void update(float dt, Scene.Frame f, Pov pov) {
        clock += dt;
        nowMs = f.nowMs;
        eyeX = pov.eyeX;
        eyeY = pov.eyeY;
        eyeZ = pov.eyeZ;
        eye[0] = pov.eyeX;
        eye[1] = pov.eyeY;
        eye[2] = pov.eyeZ;
        target[0] = pov.targetX;
        target[1] = pov.targetY;
        target[2] = pov.targetZ;
        boolean test = "test".equals(f.pose.source);
        PlayerPose p = test ? null : f.pose.players[0];
        boolean noBody = test || p == null || !p.present;
        float wiggle, rate, aim;
        FightModel fm = logic.fight();
        if (!test) {
            long tMs = f.pose.timeMs;
            aw.update(p, tMs, dt);
            cast.update(p, tMs, dt);
            wig.update(p, tMs, dt);
            pull.update(p, tMs, dt);
            cyc.update(p, tMs, dt);
            if (cyc.rate() > 0.15f) lockUntil = clock + 6f;
            if (logic.state() == FishingState.FIGHT) aw.lock(clock < lockUntil);
            else aw.lock(false);
            follow.update(p, tMs, dt);
            if (logic.state() == FishingState.READY || logic.state() == FishingState.CHARGING) logic.setCharge(cast.charge());
            wiggle = wig.wiggle();
            rate = cyc.rate();
            aim = follow.aim();
        } else {
            wiggle = 0f;
            rate = 0f;
            aim = 0f;
        }
        // the remote always works too: OK casts, Up pulls, Right (held) wiggles, Down (held) cranks (Left is the app's fps view, so it is not used)
        if (f.input.pressed(KeyEvent.KEYCODE_DPAD_CENTER) || f.input.pressed(KeyEvent.KEYCODE_ENTER)) logic.onCast(0.7f, 0f, false);
        if (f.input.pressed(KeyEvent.KEYCODE_DPAD_UP)) logic.onPull();
        if (f.input.held(KeyEvent.KEYCODE_DPAD_RIGHT)) wiggle = 1f;
        if (f.input.held(KeyEvent.KEYCODE_DPAD_DOWN)) {
            rate = 1.6f;
            keyCrankT += dt;
            if (keyCrankT >= 0.45f) {
                keyCrankT = 0f;
                logic.onCycle();
            }
        } else {
            keyCrankT = 0f;
        }
        if (noBody) aim = fm.fishPos();
        logic.update(dt, wiggle, rate, aim);
        castT = logic.state() == FishingState.CAST ? logic.stateTime() : 0f;
        biteFlash = Math.max(0f, biteFlash - dt);
        hookFlash = Math.max(0f, hookFlash - dt);
        catchShown = Math.max(0f, catchShown - dt);
        splashT = Math.max(0f, splashT - dt);
        nibbleT = Math.max(0f, nibbleT - dt);
        tooSoonT = Math.max(0f, tooSoonT - dt);
        lostT = Math.max(0f, lostT - dt);
        snapT = Math.max(0f, snapT - dt);
        leap = Math.max(0f, leap - dt);
    }

    /** Fills the camera and the fish of the first-person picture. */
    void fill(FishFrame frame) {
        Mat4.perspective(proj, 60f, Stage.W / Stage.H, 0.2f, 400f);
        Mat4.lookAt(view, eye, target, up);
        Mat4.multiply(vp, proj, view);
        FishingState s = logic.state();
        if (s == FishingState.FIGHT || s == FishingState.LANDING) fillFish(frame, s);
    }

    private void fillFish(FishFrame frame, FishingState s) {
        Catch c = logic.current();
        if (c == null) return;
        FightModel fm = logic.fight();
        float prog = s == FishingState.LANDING ? 1f : fm.progress();
        float hx = logic.lureX(), hz = logic.lureZ();
        float dx = hx - eyeX, dz = hz - eyeZ;
        float dist = (float) Math.sqrt(dx * dx + dz * dz);
        float ux = dx / Math.max(0.01f, dist), uz = dz / Math.max(0.01f, dist);
        float d = Math.max(2.2f, dist * (1f - prog));
        float side = fm.fishPos() * Math.min(5f, 0.35f * d + 1f) * (s == FishingState.LANDING ? 0f : 1f);
        fishX = eyeX + ux * d - uz * side;
        fishZ = eyeZ + uz * d + ux * side;
        float swing = (float) Math.sin(clock * 3f);
        boolean leaps = c.species.leaps && s == FishingState.FIGHT && (int) (clock * 0.7f) % 3 == 0 && (clock * 0.7f) % 1f < 0.35f;
        fishY = leaps ? 0.5f + 0.7f * (float) Math.sin(((clock * 0.7f) % 1f) / 0.35f * Math.PI) : (s == FishingState.LANDING ? 0.35f : -0.45f);
        fishYaw = (float) Math.atan2(fishX - eyeX, fishZ - eyeZ) + (float) Math.PI + 0.5f * swing * (s == FishingState.FIGHT ? 1f : 0f);
        float len = Math.max(0.2f, Math.min(1.2f, 0.33f * (float) Math.cbrt(c.weightKg)));
        if (frame.fishN >= FishFrame.FISH) return;
        int o = frame.fishN * FishFrame.FISH_F;
        frame.fish[o] = c.species.ordinal();
        frame.fish[o + 1] = d < 6f ? 0 : -1;
        frame.fish[o + 2] = fishX;
        frame.fish[o + 3] = fishY;
        frame.fish[o + 4] = fishZ;
        frame.fish[o + 5] = fishYaw;
        frame.fish[o + 6] = leaps ? 0.5f : 0f;
        frame.fish[o + 7] = len;
        frame.fish[o + 8] = FishAnimator.FIGHT_DEG;
        frame.fish[o + 9] = FishAnimator.phase(clock, FishAnimator.FIGHT_HZ);
        frame.fish[o + 10] = 0f;
        frame.fish[o + 11] = c.species.ordinal() * 5 + 1;
        frame.fishN++;
    }

    /**
     * Projects a world point to the screen.
     * @param x east
     * @param y up
     * @param z south
     * @param out receives x, y in stage pixels and w (depth, negative when behind the eye)
     */
    void project(float x, float y, float z, float[] out) {
        float cx = vp[0] * x + vp[4] * y + vp[8] * z + vp[12];
        float cy = vp[1] * x + vp[5] * y + vp[9] * z + vp[13];
        float cw = vp[3] * x + vp[7] * y + vp[11] * z + vp[15];
        if (cw < 0.05f) {
            out[0] = Stage.W / 2f;
            out[1] = Stage.H / 2f;
            out[2] = -1f;
            return;
        }
        out[0] = (cx / cw * 0.5f + 0.5f) * Stage.W;
        out[1] = (0.5f - cy / cw * 0.5f) * Stage.H;
        out[2] = cw;
    }

    /** @return where the lure is right now: on the arc while it flies, then on the water, or the hooked fish */
    void lurePoint(float[] out3) {
        FishingState s = logic.state();
        if (s == FishingState.CAST) {
            float u = Math.min(1f, castT / FishingLogic.CAST_S);
            float x = eyeX + (logic.lureX() - eyeX) * u, z = eyeZ + (logic.lureZ() - eyeZ) * u;
            out3[0] = x;
            out3[1] = eyeY - 0.5f + (float) Math.sin(u * Math.PI) * 4f - (eyeY - 0.5f) * u;
            out3[2] = z;
        } else if (s == FishingState.FIGHT || s == FishingState.LANDING) {
            out3[0] = fishX;
            out3[1] = Math.max(0f, fishY);
            out3[2] = fishZ;
        } else if (s == FishingState.READY || s == FishingState.CHARGING) {
            out3[0] = eyeX;
            out3[1] = eyeY - 0.8f;
            out3[2] = eyeZ;
        } else {
            out3[0] = logic.lureX();
            out3[1] = 0.04f * (float) Math.sin(clock * 2.2f + (s == FishingState.NIBBLE || s == FishingState.BITE ? clock * 9f : 0f));
            out3[2] = logic.lureZ();
        }
    }

    // ------------------------------------------------------------------ events

    @Override
    public void onSplash(float x, float z) {
        splashT = 0.8f;
        splashX = x;
        splashZ = z;
    }

    float splashX, splashZ;

    @Override
    public void onNibble() { nibbleT = 0.6f; }

    @Override
    public void onBite(float windowS) {
        biteFlash = windowS;
        pull.arm(nowMs, nowMs + (long) (windowS * 1000f) + 150L);
    }

    @Override
    public void onTooSoon() { tooSoonT = 0.5f; }

    @Override
    public void onHooked(Catch c) {
        hookFlash = 1.2f;
        biteFlash = 0f;
        pull.disarm();
        if (listener != null) listener.onHooked();
    }

    @Override
    public void onMissed(Miss why) {
        lastMiss = why;
        lostT = 2.4f;
        pull.disarm();
        if (listener != null) listener.onLost(why);
    }

    @Override
    public void onSnap() { snapT = 1f; }

    @Override
    public void onCatch(Catch c) {
        lastCatch = c;
        shownCatch = c;
        catchShown = 3f;
        if (listener != null) listener.onCaught(c);
    }

    @Override
    public void onSnagged() { snagged = true; }

    @Override
    public void onSnagFreed() { snagged = false; }

    @Override
    public void onLureGaveUp() { snagged = false; }

    // ------------------------------------------------------------------ read-outs

    FishingLogic logic() { return logic; }
    float castCharge() { return cast.charge(); }
    float biteFlash() { return biteFlash; }
    float hookFlash() { return hookFlash; }
    float catchShown() { return catchShown; }
    Catch shownCatch() { return shownCatch; }
    float splashT() { return splashT; }
    float nibbleT() { return nibbleT; }
    float tooSoonT() { return tooSoonT; }
    float lostT() { return lostT; }
    Miss lastMiss() { return lastMiss; }
    float snapT() { return snapT; }
    boolean snagged() { return snagged; }
    float crankAngle() { return cyc.crankAngle(); }
    float time() { return clock; }
    Difficulty difficulty() { return diff; }
    Species school0() { return school0; }
    Species school1() { return school1; }
    float eyeX() { return eyeX; }
    float eyeZ() { return eyeZ; }
    float eyeY() { return eyeY; }
    float schoolX() { return schoolX; }
    float schoolZ() { return schoolZ; }
}
