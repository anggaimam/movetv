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
    private float biteFlash, hookFlash, catchShown, splashT, nibbleT, tooSoonT, noLureT, lostT, snapT, keyCrankT, castT;
    private Catch lastCatch, shownCatch;
    private Miss lastMiss;
    private boolean snagged;
    private long nowMs;
    private float fishX, fishY, fishZ, fishYaw, leap;
    private Species school0, school1;
    private float schoolX, schoolZ;
    private final FishingRig rig = new FishingRig();
    private Rod rodC = Rod.TRAIL;
    private Lure lureC = Lure.WORM;
    private float camYaw, camPitch, dtLast = 1f / 60f;
    private float keyWiggleT, keyRateT, keyTurns, keyAngle;
    private boolean remote;
    private float aimNow, wiggleNow, rateNow;

    /** @return how much wiggle the camera sees now, 0..1 (for the little meter) */
    float wiggleNow() { return wiggleNow; }

    /** @return the crank rate in turns per second seen now */
    float rateNow() { return rateNow; }

    FishingSession(WorldProbe probe) {
        logic = new FishingLogic(new Random(17), probe);
        logic.setEvents(this);
    }

    void setListener(Listener l) { listener = l; }

    private FishLog log = new FishLog();

    /** @param l the play log (F-15) the events are written to; it records only while switched on */
    void setLog(FishLog l) { log = l; }

    /**
     * A new spot.
     * @param d the level
     * @param spot the planned spot
     * @param pov where the child stands and looks
     * @param rod chosen rod
     * @param lure chosen lure
     */
    void begin(Difficulty d, SpotPlanner.Spot spot, Pov pov, Rod rod, Lure lure) {
        noLureT = 0f;
        diff = d;
        rodC = rod;
        lureC = lure;
        camYaw = 0f;
        camPitch = 0f;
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
        follow.setTwoHandMode(true);   // one hand holds the rod and points at the fish, the other cranks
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
        dtLast = dt;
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
            // the left wrist points at the fish, so the crank detector must read the other one: without this the sweeping pointing hand
            // (movement now counts in any direction) wins the "active wrist" and the turns of the real crank hand are never seen
            if (logic.state() == FishingState.FIGHT) {
                if (p != null && p.present) {
                    com.wiggleplay.app.pose.Keypoint pl = p.kps[com.wiggleplay.app.pose.Kp.L_WRIST], cr = p.kps[com.wiggleplay.app.pose.Kp.R_WRIST];
                    if (com.wiggleplay.app.pose.PoseFrame.ok(pl, 0.3f) && com.wiggleplay.app.pose.PoseFrame.ok(cr, 0.3f)) {
                        aw.forceSide(cr.x <= pl.x ? ActiveWrist.LEFT : ActiveWrist.RIGHT);
                    }
                }
            } else {
                aw.forceSide(-1);
            }
            aw.update(p, tMs, dt);
            cast.update(p, tMs, dt);
            wig.update(p, tMs, dt);
            pull.update(p, tMs, dt);
            cyc.update(p, tMs, dt);
            if (cyc.rate() > 0.15f) lockUntil = clock + 6f;
            if (logic.state() == FishingState.FIGHT) log.fightTick(dt, fm.onTarget());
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
        // the Fire TV remote's rewind and fast-forward: rewind = a burst of wiggle, fast-forward = one press, one turn of the reel
        if (f.input.pressed(KeyEvent.KEYCODE_MEDIA_REWIND)) keyWiggleT = 0.7f;
        if (f.input.pressed(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)) {
            logic.onCycle();
            keyTurns += 1f;
            keyRateT = 0.45f;
        }
        keyWiggleT = Math.max(0f, keyWiggleT - dt);
        keyRateT = Math.max(0f, keyRateT - dt);
        keyAngle += (keyTurns * 6.2831855f - keyAngle) * Math.min(1f, dt * 12f);
        if (keyWiggleT > 0f) wiggle = 1f;
        if (keyRateT > 0f) rate = Math.max(rate, 1.6f);
        remote = noBody;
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
        aimNow = aim;
        float wantYaw = logic.state() == FishingState.FIGHT ? -aim * 0.42f : 0f;
        rig.rodYaw += (wantYaw - rig.rodYaw) * Math.min(1f, dt * 8f);
        wiggleNow = wiggle;
        rateNow = rate;
        logic.update(dt, wiggle, rate, aim);
        castT = logic.state() == FishingState.CAST ? logic.stateTime() : 0f;
        biteFlash = Math.max(0f, biteFlash - dt);
        hookFlash = Math.max(0f, hookFlash - dt);
        catchShown = Math.max(0f, catchShown - dt);
        splashT = Math.max(0f, splashT - dt);
        nibbleT = Math.max(0f, nibbleT - dt);
        tooSoonT = Math.max(0f, tooSoonT - dt);
        noLureT = Math.max(0f, noLureT - dt);
        lostT = Math.max(0f, lostT - dt);
        snapT = Math.max(0f, snapT - dt);
        leap = Math.max(0f, leap - dt);
    }

    /** @return where the child points, -1 (screen left) .. +1, for the pointer in the fight view */
    float aimNow() {
        return aimNow;
    }

    /** @return true while the pointing wrist is seen (the HUD rings it) */
    boolean pointKnown() {
        return follow.hasPoint();
    }

    /** @return stage x of the pointing wrist */
    float pointX() {
        return follow.pointX();
    }

    /** @return stage y of the pointing wrist */
    float pointY() {
        return follow.pointY();
    }

    /** @return true when no body is seen: the remote plays (the aim follows the fish by itself) */
    boolean remotePlay() {
        return remote;
    }

    /** Fills the camera and the fish of the first-person picture. */
    void fill(FishFrame frame) {
        FishingState s = logic.state();
        boolean fishOn = s == FishingState.FIGHT || s == FishingState.LANDING;
        if (fishOn) fillFish(frame, s);
        followFish(fishOn);
        frame.targetX = target[0];
        frame.targetY = target[1];
        frame.targetZ = target[2];
        frame.fovY = 60f;
        Mat4.perspective(proj, 60f, Stage.W / Stage.H, 0.5f, 400f);
        Mat4.lookAt(view, eye, target, up);
        Mat4.multiply(vp, proj, view);
        lurePoint(tmp);
        float shake = s == FishingState.BITE ? 1f : (s == FishingState.NIBBLE ? 0.5f : 0f);
        FightModel fm = logic.fight();
        rig.fill(frame, rodC, lureC, s, logic.stateTime(), cast.charge(), s == FishingState.FIGHT ? fm.tension() : 0f, cyc.crankAngle() + keyAngle, shake, clock,
                eye, target, tmp[0], tmp[1], tmp[2], fishOn);
    }

    /** During the fight the camera turns toward the fish: sideways as it runs left and right, down as it comes closer. */
    private void followFish(boolean fishOn) {
        float dx0 = target[0] - eye[0], dy0 = target[1] - eye[1], dz0 = target[2] - eye[2];
        float h0 = (float) Math.sqrt(dx0 * dx0 + dz0 * dz0);
        float yaw0 = (float) Math.atan2(dx0, dz0), pitch0 = (float) Math.atan2(dy0, h0);
        float wantYaw = 0f, wantPitch = 0f;
        if (fishOn) {
            float fx = fishX - eye[0], fy = Math.max(fishY, -0.3f) + 0.2f - eye[1], fz = fishZ - eye[2];
            float yawF = (float) Math.atan2(fx, fz);
            float d = yawF - yaw0;
            while (d > Math.PI) d -= 2f * (float) Math.PI;
            while (d < -Math.PI) d += 2f * (float) Math.PI;
            wantYaw = Math.max(-0.7f, Math.min(0.7f, d * 0.85f));
            float pitchF = (float) Math.atan2(fy, (float) Math.sqrt(fx * fx + fz * fz));
            wantPitch = Math.max(-0.55f, Math.min(0.25f, (pitchF - pitch0) * 0.85f));
        }
        float k = Math.min(1f, dtLast * (fishOn ? 3.5f : 2f));
        camYaw += (wantYaw - camYaw) * k;
        camPitch += (wantPitch - camPitch) * k;
        if (Math.abs(camYaw) < 1e-4f && Math.abs(camPitch) < 1e-4f) return;
        float yaw = yaw0 + camYaw, pitch = pitch0 + camPitch;
        float cp = (float) Math.cos(pitch);
        target[0] = eye[0] + (float) Math.sin(yaw) * cp * 60f;
        target[1] = eye[1] + (float) Math.sin(pitch) * 60f;
        target[2] = eye[2] + (float) Math.cos(yaw) * cp * 60f;
    }

    private float mouthX, mouthY, mouthZ;

    private void fillFish(FishFrame frame, FishingState s) {
        Catch c = logic.current();
        if (c == null) return;
        FightModel fm = logic.fight();
        float prog = s == FishingState.LANDING ? 1f : fm.progress();
        float hx = logic.lureX(), hz = logic.lureZ();
        float dx = hx - eyeX, dz = hz - eyeZ;
        float dist = (float) Math.sqrt(dx * dx + dz * dz);
        float ux = dx / Math.max(0.01f, dist), uz = dz / Math.max(0.01f, dist);
        float d = Math.max(3.0f, dist * (1f - prog));
        float land = s == FishingState.LANDING ? Math.min(1f, logic.stateTime() / 2.0f) : 0f;
        float side = fm.fishPos() * Math.min(5f, 0.35f * d + 1f) * (s == FishingState.LANDING ? 0f : 1f);
        fishX = eyeX + ux * d - uz * side;
        fishZ = eyeZ + uz * d + ux * side;
        float swing = (float) Math.sin(clock * 3f);
        boolean leaps = c.species.leaps && s == FishingState.FIGHT && (int) (clock * 0.7f) % 3 == 0 && (clock * 0.7f) % 1f < 0.35f;
        float tired = Math.max(0f, Math.min(1f, (prog - 0.45f) / 0.45f));
        float thrash = s == FishingState.FIGHT ? (float) Math.sin(clock * 9f) : 0f;
        if (leaps) fishY = 0.5f + 0.7f * (float) Math.sin(((clock * 0.7f) % 1f) / 0.35f * Math.PI);
        else if (s == FishingState.LANDING) fishY = 1.25f * (1f - (1f - land) * (1f - land)) + 0.04f * (float) Math.sin(clock * 11f);
        else fishY = -0.45f + 0.5f * tired + 0.14f * tired * Math.abs(thrash);
        float toCam = (float) Math.atan2(fishX - eyeX, fishZ - eyeZ) + (float) Math.PI;
        fishYaw = s == FishingState.LANDING ? toCam + 1.5708f + 0.3f * (float) Math.sin(clock * 6f) : toCam + (0.5f + 0.5f * tired) * swing;
        float pitchF = leaps ? 0.5f : (s == FishingState.LANDING ? 0.45f + 0.35f * (float) Math.sin(clock * 9f) : 0.25f * tired * thrash);
        float len = Math.max(0.2f, Math.min(1.2f, 0.33f * (float) Math.cbrt(c.weightKg)));
        if (s == FishingState.LANDING) {
            // the catch comes up out of the water and is held right in front of the child: big, side on, nose to the right
            float u = Math.min(1f, logic.stateTime() / 1.1f);
            u = u * u * (3f - 2f * u);
            float yw = (float) Math.atan2(target[0] - eyeX, target[2] - eyeZ);
            float sy = (float) Math.sin(yw), cy = (float) Math.cos(yw);
            float held = Math.min(1.1f, Math.max(0.8f, len * 2.4f));
            float[] tp = rig.tipWorld;
            float lineLen = 0.30f;
            len += (held - len) * u;
            float headYaw = (float) Math.atan2(-cy, sy);   // side on: nose to the child's right
            fishYaw += (float) Math.atan2(Math.sin(headYaw - fishYaw), Math.cos(headYaw - fishYaw)) * u;
            // hooked by the mouth: the line drops straight down from the rod tip and the fish hangs from it, head up, swinging a little like a pendulum
            float pend = 1.5708f - 0.20f * (float) Math.sin(clock * 6.5f);
            pitchF = pitchF * (1f - u) + pend * u;
            float cpp = (float) Math.cos(pend);
            float mx = tp[0], my = tp[1] - lineLen, mz = tp[2];                      // the hook point: straight below the rod tip
            float cx2 = mx - (float) Math.sin(headYaw) * cpp * len * 0.5f, cy2 = my - (float) Math.sin(pend) * len * 0.5f, cz2 = mz - (float) Math.cos(headYaw) * cpp * len * 0.5f;
            fishX += (cx2 - fishX) * u;
            fishZ += (cz2 - fishZ) * u;
            fishY += (cy2 - fishY) * u;
        }
        float cp = (float) Math.cos(pitchF);
        mouthX = fishX + (float) Math.sin(fishYaw) * cp * len * 0.5f;
        mouthY = fishY + (float) Math.sin(pitchF) * len * 0.5f;
        mouthZ = fishZ + (float) Math.cos(fishYaw) * cp * len * 0.5f;
        if (frame.fishN >= FishFrame.FISH) return;
        int o = frame.fishN * FishFrame.FISH_F;
        frame.fish[o] = c.species.ordinal();
        frame.fish[o + 1] = d < 6f ? 0 : -1;
        frame.fish[o + 2] = fishX;
        frame.fish[o + 3] = fishY;
        frame.fish[o + 4] = fishZ;
        frame.fish[o + 5] = fishYaw;
        frame.fish[o + 6] = pitchF;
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
        float[] t = rig.tipWorld;
        if (s == FishingState.CAST) {
            float u = Math.min(1f, castT / FishingLogic.CAST_S);
            float x = t[0] + (logic.lureX() - t[0]) * u, z = t[2] + (logic.lureZ() - t[2]) * u;
            out3[0] = x;
            out3[1] = t[1] + (float) Math.sin(u * Math.PI) * 4f - t[1] * u;
            out3[2] = z;
        } else if (s == FishingState.FIGHT || s == FishingState.LANDING) {
            out3[0] = mouthX;
            out3[1] = mouthY;
            out3[2] = mouthZ;
        } else if (s == FishingState.READY || s == FishingState.CHARGING) {
            out3[0] = t[0];
            out3[1] = t[1] - 0.3f;
            out3[2] = t[2];
        } else {
            out3[0] = logic.lureX();
            out3[1] = 0.04f * (float) Math.sin(clock * 2.2f + (s == FishingState.NIBBLE || s == FishingState.BITE ? clock * 9f : 0f));
            out3[2] = logic.lureZ();
        }
    }

    /** @return the rod tip on the screen (stage pixels) */
    float tipX() { return rig.tipX; }

    float tipY() { return rig.tipY; }

    // ------------------------------------------------------------------ events

    @Override
    public void onCast(float x, float z, float power, float flightS) {
        log.event("cast", String.format(java.util.Locale.US, "power %.2f lands %.0f,%.0f", power, x, z));
    }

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
        log.event("bite", String.format(java.util.Locale.US, "window %.1fs", windowS));
        biteFlash = windowS;
        pull.arm(nowMs, nowMs + (long) (windowS * 1000f) + 150L);
    }

    @Override
    public void onNotInterested() {
        noLureT = 10f;
        log.event("nolure", "no fish at this spot like this lure");
    }

    @Override
    public void onTooSoon() {
        tooSoonT = 0.5f;
        log.event("toosoon", "");
    }

    @Override
    public void onHooked(Catch c) {
        log.event("hooked", c.species + String.format(java.util.Locale.US, " %.2fkg", c.weightKg));
        hookFlash = 1.2f;
        biteFlash = 0f;
        pull.disarm();
        if (listener != null) listener.onHooked();
    }

    @Override
    public void onMissed(Miss why) {
        lastMiss = why;
        if (why == Miss.NO_PULL) log.event("nopull", "");
        else if (why == Miss.STALL) {
            log.event("escape", "stall");
            log.endFight("escaped", logic.fight().cycles(), logic.fight().cyclesNeeded());
        } else if (why == Miss.SNAG_CUT) log.event("snagcut", "");
        lostT = 2.4f;
        pull.disarm();
        if (listener != null) listener.onLost(why);
    }

    @Override
    public void onSnap() {
        snapT = 1f;
        log.event("snap", "");
        log.endFight("snapped", logic.fight().cycles(), logic.fight().cyclesNeeded());
    }

    @Override
    public void onCatch(Catch c) {
        log.event("catch", c.species + String.format(java.util.Locale.US, " %.2fkg", c.weightKg));
        log.endFight("landed", logic.fight().cycles(), logic.fight().cyclesNeeded());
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
    /** @return seconds left to show "no fish here like this lure" */
    float noLureT() { return noLureT; }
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
