package com.wiggleplay.app.games.fishing;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.KeyEvent;

import com.wiggleplay.app.core.Scene;
import com.wiggleplay.app.core.SpriteCache;
import com.wiggleplay.app.core.Stage;
import com.wiggleplay.app.input.ActiveWrist;
import com.wiggleplay.app.input.AimFollow;
import com.wiggleplay.app.input.CastDetect;
import com.wiggleplay.app.input.CycleDetect;
import com.wiggleplay.app.input.PullDetect;
import com.wiggleplay.app.input.WiggleDetect;
import com.wiggleplay.app.pose.Keypoint;
import com.wiggleplay.app.pose.Kp;
import com.wiggleplay.app.pose.PlayerPose;
import com.wiggleplay.app.ui.Theme;
import com.wiggleplay.app.ui.TileMenu;

import java.util.Random;

/**
 * F-02: the gesture lab (temporary, removed in F-14). The owner and a child try every fishing gesture in front of the real TV and
 * camera with live numbers, before any 3D is built. The camera picture fills the screen with the skeleton over it (the active
 * wrist ringed in yellow); a panel on the right shows the detector values.
 *
 * <p>OK (a short press) goes to the next mode: 1 CAST, 2 WIGGLE, 3 PULL, 4 CRANK, 5 FOLLOW one hand, 6 FOLLOW two hands, 7 REST
 * (stand, jump and cheer: every event counts as a false trigger). Back leaves. Play/Pause shows or hides the lag line. In test
 * mode (no camera) a scripted body performs the gesture of the current mode, as pictures at 10 Hz that are 200 ms late.
 *
 * <p>Nothing is allocated per frame; the text lines are rebuilt four times a second.
 */
public final class FishLabScene implements Scene {

    private static final int CAST = 0, WIGGLE = 1, PULL = 2, CRANK = 3, FOLLOW = 4, FOLLOW2 = 5, REST = 6, MODES = 7;
    private static final String[] NAMES = {"1  CAST", "2  WIGGLE", "3  PULL", "4  CRANK", "5  FOLLOW (one hand)",
            "6  FOLLOW (two hands)", "7  REST: stand, jump, cheer"};
    private static final String[] HINTS = {
            "Raise a hand above the shoulder and hold: it charges. Then drop it.",
            "Pump one hand up and down, big or small, a few times.",
            "When the ! shows, pull the hand up fast (2 seconds).",
            "Turn a hand in circles like winding a reel: about 1 turn a second.",
            "Keep the green zone on the fish by moving one hand left and right. Winding circles also work.",
            "Wind with one hand, point at the fish with the other hand.",
            "Just stand, jump and cheer. Nothing should fire."};

    private static final int[][] BONES = {
            {Kp.L_SHOULDER, Kp.R_SHOULDER}, {Kp.L_SHOULDER, Kp.L_ELBOW}, {Kp.L_ELBOW, Kp.L_WRIST},
            {Kp.R_SHOULDER, Kp.R_ELBOW}, {Kp.R_ELBOW, Kp.R_WRIST},
            {Kp.L_SHOULDER, Kp.L_HIP}, {Kp.R_SHOULDER, Kp.R_HIP}, {Kp.L_HIP, Kp.R_HIP}};
    private static final float MIN_DRAW = 0.2f;
    private static final float WINDOW_S = 2.0f;
    private static final float TRACK_X0 = 90f, TRACK_X1 = 1230f, TRACK_Y = 930f;
    private static final float PANEL_X = 1340f;

    private final TileMenu.Env env;

    // detectors share one ActiveWrist
    private final ActiveWrist aw = new ActiveWrist();
    private float lockUntil;
    private boolean released;
    private float followX0;
    private final CastDetect cast = new CastDetect(aw);
    private final WiggleDetect wig = new WiggleDetect(aw);
    private final PullDetect pull = new PullDetect(aw);
    private final CycleDetect cyc = new CycleDetect(aw);
    private final AimFollow follow1 = new AimFollow(aw, cyc);
    private final AimFollow follow2 = new AimFollow(aw, cyc);

    private int mode;
    private float modeTime, time;
    private boolean showLag = true;

    // false triggers in the last 30 s
    private final float[] falseAt = new float[64];
    private int falseHead, falseN;
    private int lastEarly;

    // cast
    private float castPower, castAim;
    private boolean haveCast;
    private int castEvents, cycleEvents;

    // pull
    private float nextWindowIn, windowLeft;
    private boolean windowOpen, windowHit;
    private int hits, misses;
    private long winStartMs;

    // follow target
    private float tx, tdir = 1f, dartLeft, dartIn, dartDir;
    private float medOn, medAll, hardOn, hardAll;
    private boolean hardPhase, wasOn;
    private final Random rnd = new Random(7);

    // lag and rate display
    private long lastPicMs;
    private int picCount, picsPerSec;
    private float picClock, lagMs;

    // scripted body (test mode)
    private final PlayerPose scripted = new PlayerPose(0);
    private float scriptClock, picAt;
    private long scriptStampMs;
    private final Random noise = new Random(3);

    // text, rebuilt at 4 Hz
    private float textClock;
    private final String[] panel = new String[10];
    private String summary = "", lagLine = "";
    private final StringBuilder sb = new StringBuilder(160);

    // paints
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path path = new Path();
    private Frame lastFrame;

    /**
     * Creates the lab.
     * @param env what the menu screens share
     */
    public FishLabScene(TileMenu.Env env) {
        this.env = env;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        text.setTypeface(Theme.FONT);
        cast.setListener((power, aim, jerky) -> {
            castPower = power;
            castAim = aim;
            haveCast = true;
            castEvents++;
            if (mode != CAST) falseTrigger();
        });
        pull.setListener(() -> {
            if (mode == PULL) {
                if (windowOpen && !windowHit) {
                    windowHit = true;
                    hits++;
                    env.sfx("select");
                }
            } else {
                falseTrigger();
            }
        });
        cyc.setListener(() -> {
            cycleEvents++;
            if (mode != CRANK && mode != FOLLOW && mode != FOLLOW2) falseTrigger();
        });
        for (int i = 0; i < panel.length; i++) panel[i] = "";
    }

    @Override
    public void enter(SceneArgs args) {
        env.leaveMenus();
        mode = 0;
        resetMode();
    }

    @Override
    public void exit() {
        SpriteCache.shared().removePrefix("fishlab_");
        SpriteCache.shared().removePrefix("tile_");
        SpriteCache.shared().removePrefix("tileicon_");
    }

    private void resetMode() {
        aw.forceSide(-1);
        released = false;
        followX0 = aw.relX();
        aw.reset();
        cast.reset();
        wig.reset();
        pull.reset();
        cyc.reset();
        follow1.reset();
        follow2.reset();
        follow2.setTwoHandMode(true);
        modeTime = 0f;
        scriptClock = 0f;
        picAt = 0f;
        falseN = 0;
        falseHead = 0;
        hits = 0;
        misses = 0;
        windowOpen = false;
        windowLeft = 0f;
        nextWindowIn = 2.5f;
        pull.disarm();
        lastEarly = pull.earlyPulls();
        haveCast = false;
        castEvents = 0;
        cycleEvents = 0;
        tx = 0f;
        tdir = 1f;
        dartLeft = 0f;
        dartIn = 2.5f;
        medOn = medAll = hardOn = hardAll = 0f;
        textClock = 1f;
    }

    private void falseTrigger() {
        falseAt[falseHead] = time;
        falseHead = (falseHead + 1) % falseAt.length;
        if (falseN < falseAt.length) falseN++;
    }

    private int falseRecent() {
        int n = 0;
        for (int i = 0; i < falseN; i++) if (time - falseAt[i] <= 30f) n++;
        return n;
    }

    // ------------------------------------------------------------------ update

    @Override
    public void update(float dt, Frame f) {
        lastFrame = f;
        time += dt;
        modeTime += dt;
        if (f.input.pressed(KeyEvent.KEYCODE_BACK)) {
            env.sfx("back");
            env.go("gameselect", SceneArgs.EMPTY);
            return;
        }
        if (f.input.pressed(KeyEvent.KEYCODE_DPAD_CENTER) || f.input.pressed(KeyEvent.KEYCODE_ENTER)) {
            mode = (mode + 1) % MODES;
            resetMode();
            env.sfx("select");
        }
        if (mode == FOLLOW || mode == FOLLOW2) {
            // choose the winding hand: Left / Right = that side of the screen, Up = automatic (the hand that winds)
            if (f.input.pressed(KeyEvent.KEYCODE_DPAD_LEFT)) aw.forceSide(ActiveWrist.LEFT);
            else if (f.input.pressed(KeyEvent.KEYCODE_DPAD_RIGHT)) aw.forceSide(ActiveWrist.RIGHT);
            else if (f.input.pressed(KeyEvent.KEYCODE_DPAD_UP)) {
                aw.forceSide(-1);
                released = true;
            }
        }
        if (f.input.pressed(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) || f.input.pressed(KeyEvent.KEYCODE_MEDIA_PLAY)
                || f.input.pressed(KeyEvent.KEYCODE_MEDIA_PAUSE)) {
            showLag = !showLag;
        }

        updateTarget(dt);

        // which body do the detectors see: the real picture, or the scripted body in test mode
        PlayerPose p;
        long tMs;
        boolean test = "test".equals(f.pose.source);
        if (test) {
            stepScript(dt, f.nowMs);
            p = scripted;
            tMs = scriptStampMs;
        } else {
            p = f.pose.players[0];
            tMs = f.pose.timeMs;
        }
        // picture rate and lag
        if (tMs != lastPicMs) {
            lastPicMs = tMs;
            picCount++;
        }
        picClock += dt;
        if (picClock >= 1f) {
            picsPerSec = picCount;
            picCount = 0;
            picClock -= 1f;
        }
        lagMs = f.nowMs - tMs;

        // pull window
        long nowForWindow = f.nowMs;
        if (mode == PULL) updateWindow(dt, nowForWindow);

        aw.update(p, tMs, dt);
        cast.update(p, tMs, dt);
        wig.update(p, tMs, dt);
        pull.update(p, tMs, dt);
        cyc.update(p, tMs, dt);
        // while the hand is winding, keep it as the active wrist: the other hand cannot steal the ring in the follow modes
        if (cyc.rate() > 0.15f) lockUntil = time + 6f;
        if (mode == FOLLOW || mode == FOLLOW2) aw.lock(time < lockUntil);
        // one-hand follow: the hand that starts winding is pinned (the other wrist cannot take over); Up releases it
        if (mode == FOLLOW && aw.forcedSide() < 0 && !released && aw.valid()
                && (cyc.rate() > 0.15f || Math.abs(aw.relX() - followX0) > 0.4f)) aw.forceSide(aw.side());
        if (mode != FOLLOW) released = false;
        follow1.update(p, tMs, dt);
        follow2.update(p, tMs, dt);
        int early = pull.earlyPulls();
        if (early != lastEarly) {
            if (mode != PULL) falseTrigger();
            lastEarly = early;
        }

        // follow scoring
        if (mode == FOLLOW || mode == FOLLOW2) {
            float aim = (mode == FOLLOW ? follow1 : follow2).aim();
            float zone = zone();
            // magnet: near the hand the fish eases toward it (stronger the closer), so a child who gets close stays on it
            float d = aim - tx;
            float near = 1f - Math.abs(d) / (zone * 2.2f);
            if (near > 0f) tx += d * Math.min(1f, 2.2f * near * dt);
            boolean on = Math.abs(aim - tx) < zone;
            wasOn = on;
            if (hardPhase) {
                hardAll += dt;
                if (on) hardOn += dt;
            } else {
                medAll += dt;
                if (on) medOn += dt;
            }
        }

        textClock += dt;
        if (textClock >= 0.25f) {
            textClock = 0f;
            buildText();
        }
    }

    private void updateWindow(float dt, long nowMs) {
        if (windowOpen) {
            windowLeft -= dt;
            if (windowLeft <= 0f) {
                windowOpen = false;
                if (!windowHit) misses++;
                pull.disarm();
                nextWindowIn = 4f + rnd.nextFloat() * 3f;
            }
        } else {
            nextWindowIn -= dt;
            if (nextWindowIn <= 0f) {
                windowOpen = true;
                windowHit = false;
                windowLeft = WINDOW_S;
                winStartMs = nowMs;
                pull.arm(nowMs, nowMs + (long) (WINDOW_S * 1000f));
                env.sfx("select");
            }
        }
    }

    /** Half width of the green zone: 0.30 Medium, 0.26 Hard, and 40% wider while the hand is on it (sticky). */
    private float zone() {
        return (hardPhase ? 0.26f : 0.30f) * (wasOn ? 1.4f : 1f);
    }

    private void updateTarget(float dt) {
        hardPhase = ((int) (modeTime / 20f)) % 2 == 1;
        float speed = hardPhase ? 0.32f : 0.30f;
        if (!hardPhase) {
            dartLeft = 0f;     // Medium moves smoothly: no sudden darts
            tx += tdir * speed * dt;
            if (tx > 0.8f) {
                tx = 0.8f;
                tdir = -1f;
            } else if (tx < -0.8f) {
                tx = -0.8f;
                tdir = 1f;
            }
            return;
        }
        if (dartLeft > 0f) {
            dartLeft -= dt;
            tx += dartDir * speed * 1.8f * dt;
        } else {
            tx += tdir * speed * dt;
            dartIn -= dt;
            if (dartIn <= 0f) {
                dartLeft = 0.2f;
                dartDir = rnd.nextBoolean() ? 1f : -1f;
                dartIn = 3.5f + rnd.nextFloat() * 2.5f;
            }
        }
        if (tx > 0.8f) {
            tx = 0.8f;
            tdir = -1f;
            dartDir = -1f;
        } else if (tx < -0.8f) {
            tx = -0.8f;
            tdir = 1f;
            dartDir = 1f;
        }
    }

    // ------------------------------------------------------------------ scripted body (test mode)

    private static final float SCX = 960f, SSY = 500f, SSW = 240f;

    private void stepScript(float dt, long nowMs) {
        scriptClock += dt;
        picAt -= dt;
        if (picAt > 0f) return;
        picAt = 0.1f;                                  // a picture every 100 ms (10 Hz) ...
        float t = scriptClock - 0.2f;                  // ... showing the body 200 ms ago
        scriptStampMs = nowMs - 200L;
        body(scripted, 0f);
        Keypoint lw = scripted.kps[Kp.L_WRIST], rw = scripted.kps[Kp.R_WRIST];
        switch (mode) {
            case CAST: {
                float u = t % 5f;                       // rest, rise 0.6 s, hold 1.2 s, drop 0.3 s, rest
                float aim = 0.6f * (float) Math.sin(0.9f * (int) (t / 5f));
                float up;
                if (u < 1f) up = 0f;
                else if (u < 1.6f) up = (u - 1f) / 0.6f;
                else if (u < 2.8f) up = 1f;
                else if (u < 3.1f) up = 1f - (u - 2.8f) / 0.3f;
                else up = 0f;
                rw.y = SSY + 1.2f * SSW - up * (1.2f + 0.6f) * SSW;
                rw.x = SCX + SSW * 0.9f + aim * 0.9f * SSW * (up > 0.5f ? 1f : 0.3f);
                break;
            }
            case WIGGLE: {
                float u = t % 5f;
                float amp = u < 3f ? 0.25f * SSW * 0.5f * (float) Math.sin(2f * Math.PI * 3f * u) : 0f;
                rw.y = SSY + 1.0f * SSW + amp;
                break;
            }
            case PULL: {
                // pull 0.4 s after a window opens, but not in every window (so that misses show too)
                float since = (nowMs - winStartMs) / 1000f - 0.2f;      // pictures show the body 200 ms ago
                boolean pullNow = windowOpen && (hits + misses) % 3 != 2 && since > 0.4f && since < 0.9f;
                float up = pullNow ? (since - 0.4f) / 0.5f : 0f;
                rw.y = SSY + 1.2f * SSW - up * 0.7f * SSW;
                break;
            }
            case CRANK:
            case FOLLOW: {
                float u = t % 8f;
                if (mode == CRANK && u > 6f) break;                      // rest at the end of every 8 s
                float ang = (float) (2.0 * Math.PI * 1.5 * t);
                float cx = SCX + SSW * 0.9f + (mode == FOLLOW ? tx * 0.9f * SSW : 0f);
                rw.x = cx + 0.4f * SSW * (float) Math.cos(ang);
                rw.y = SSY + 0.9f * SSW + 0.4f * SSW * (float) Math.sin(ang);
                break;
            }
            case FOLLOW2: {
                float ang = (float) (2.0 * Math.PI * 1.5 * t);
                rw.x = SCX + SSW * 1.4f + 0.4f * SSW * (float) Math.cos(ang);
                rw.y = SSY + 0.9f * SSW + 0.4f * SSW * (float) Math.sin(ang);
                lw.x = SCX + tx * 0.9f * SSW;
                lw.y = SSY + 0.5f * SSW;
                break;
            }
            default: {                                    // REST: stand, then a jump, then a cheer
                float u = t % 9f;
                if (u > 3f && u < 3.6f) {
                    float dy = -120f * (float) Math.sin((u - 3f) / 0.6f * Math.PI);
                    body(scripted, dy);
                } else if (u > 5f && u < 8f) {
                    lw.y = SSY - 1.0f * SSW + 25f * (float) Math.sin(6f * u);
                    rw.y = SSY - 1.0f * SSW + 25f * (float) Math.sin(6f * u + 1f);
                }
                break;
            }
        }
        // camera noise, +/- 6 px
        for (int i = 0; i < Kp.COUNT; i++) {
            scripted.kps[i].x += (noise.nextFloat() - 0.5f) * 12f;
            scripted.kps[i].y += (noise.nextFloat() - 0.5f) * 12f;
        }
    }

    private static void body(PlayerPose p, float dy) {
        p.present = true;
        for (int i = 0; i < Kp.COUNT; i++) {
            p.kps[i].x = SCX;
            p.kps[i].y = SSY + dy;
            p.kps[i].s = 0.9f;
        }
        p.kps[Kp.NOSE].y = SSY - 0.8f * SSW + dy;
        p.kps[Kp.L_SHOULDER].x = SCX - SSW / 2f;
        p.kps[Kp.R_SHOULDER].x = SCX + SSW / 2f;
        p.kps[Kp.L_ELBOW].x = SCX - SSW * 0.7f;
        p.kps[Kp.R_ELBOW].x = SCX + SSW * 0.7f;
        p.kps[Kp.L_ELBOW].y = p.kps[Kp.R_ELBOW].y = SSY + 0.6f * SSW + dy;
        p.kps[Kp.L_HIP].x = SCX - SSW * 0.3f;
        p.kps[Kp.R_HIP].x = SCX + SSW * 0.3f;
        p.kps[Kp.L_HIP].y = p.kps[Kp.R_HIP].y = SSY + 1.6f * SSW + dy;
        p.kps[Kp.L_WRIST].x = SCX - 0.55f * SSW;
        p.kps[Kp.R_WRIST].x = SCX + 0.55f * SSW;
        p.kps[Kp.L_WRIST].y = p.kps[Kp.R_WRIST].y = SSY + 1.2f * SSW + dy;
    }

    // ------------------------------------------------------------------ text

    private void buildText() {
        panel[0] = NAMES[mode];
        panel[1] = HINTS[mode];
        sb.setLength(0);
        sb.append("casts ").append(castEvents);
        if (haveCast) sb.append("   last power ").append(round2(castPower)).append("  aim ").append(round2(castAim));
        panel[2] = sb.toString();
        sb.setLength(0);
        sb.append("wiggle ").append(round2(wig.wiggle()));
        panel[3] = sb.toString();
        sb.setLength(0);
        sb.append("pulls ").append(pull.pullCount()).append("   early ").append(pull.earlyPulls());
        if (mode == PULL) sb.append("   hit ").append(hits).append("  miss ").append(misses);
        panel[4] = sb.toString();
        sb.setLength(0);
        sb.append("cycles ").append(cyc.cycleCount()).append("   rate ").append(round2(cyc.rate())).append("/s");
        panel[5] = sb.toString();
        sb.setLength(0);
        float medP = medAll > 0.5f ? 100f * medOn / medAll : 0f, hardP = hardAll > 0.5f ? 100f * hardOn / hardAll : 0f;
        sb.append("on target  Medium ").append((int) medP).append("%   Hard ").append((int) hardP).append("%");
        panel[6] = sb.toString();
        sb.setLength(0);
        sb.append("false triggers, last 30 s: ").append(falseRecent());
        panel[7] = sb.toString();
        sb.setLength(0);
        sb.append("lag ").append((int) lagMs).append(" ms   pictures ").append(picsPerSec).append("/s   wrist ")
                .append(aw.side() == ActiveWrist.LEFT ? "left" : "right")
                .append(mode == FOLLOW || mode == FOLLOW2 ? (aw.forcedSide() < 0 ? " [auto: Left/Right picks]" : " [fixed: Up = auto]") : "")
                .append(" (switches ").append(aw.switchCount()).append(")");
        lagLine = sb.toString();
        sb.setLength(0);
        switch (mode) {
            case CAST:
                sb.append("cast recognised: ").append(castEvents);
                break;
            case WIGGLE:
                sb.append("wiggle now ").append(round2(wig.wiggle()));
                break;
            case PULL:
                sb.append("pulls: hit ").append(hits).append(" of ").append(hits + misses);
                break;
            case CRANK:
                sb.append("turns counted: ").append(cyc.cycleCount());
                break;
            case FOLLOW:
            case FOLLOW2:
                sb.append("Medium ").append((int) medP).append("%  Hard ").append((int) hardP).append("%");
                break;
            default:
                sb.append("events while resting: ").append(falseRecent());
        }
        summary = sb.toString();
    }

    private static String round2(float v) {
        int n = Math.round(v * 100f);
        int a = Math.abs(n);
        return (n < 0 ? "-" : "") + (a / 100) + "." + (a % 100 < 10 ? "0" : "") + (a % 100);
    }

    // ------------------------------------------------------------------ draw

    @Override
    public void draw(Canvas c) {
        Frame f = lastFrame;
        Theme.drawBackdrop(c, f != null ? f.camera : null, time);
        drawSkeleton(c, f);
        drawModeArea(c);
        drawPanel(c);
    }

    private void drawSkeleton(Canvas c, Frame f) {
        PlayerPose p = (f != null && "test".equals(f.pose.source)) || f == null ? scripted : f.pose.players[0];
        if (!p.present) return;
        line.setStrokeWidth(10f);
        line.setColor(0xFF29B6F6);
        for (int[] bone : BONES) {
            Keypoint a = p.kps[bone[0]], b = p.kps[bone[1]];
            if (a.s >= MIN_DRAW && b.s >= MIN_DRAW) c.drawLine(a.x, a.y, b.x, b.y, line);
        }
        fill.setColor(0xFF29B6F6);
        Keypoint nose = p.kps[Kp.NOSE];
        if (nose.s >= MIN_DRAW) c.drawCircle(nose.x, nose.y, 40f, fill);
        fill.setColor(0xFFFFFFFF);
        Keypoint wl = p.kps[Kp.L_WRIST], wr = p.kps[Kp.R_WRIST];
        if (wl.s >= MIN_DRAW) c.drawCircle(wl.x, wl.y, 14f, fill);
        if (wr.s >= MIN_DRAW) c.drawCircle(wr.x, wr.y, 14f, fill);
        if (aw.valid()) {
            line.setColor(0xFFFFD54F);
            line.setStrokeWidth(8f);
            c.drawCircle(aw.x(), aw.y(), 34f, line);
            if (mode == FOLLOW2) {
                // which hand does what: the winding hand (yellow ring) and the pointing hand (orange ring)
                Keypoint o = Math.hypot(wl.x - aw.rawX(), wl.y - aw.rawY()) > Math.hypot(wr.x - aw.rawX(), wr.y - aw.rawY()) ? wl : wr;
                fill.setColor(0xFFFFFFFF);
                fill.setTextSize(30f);
                c.drawText("WIND", aw.x() - 40f, aw.y() - 46f, fill);
                if (o.s >= MIN_DRAW) {
                    line.setColor(0xFFFF7043);
                    c.drawCircle(o.x, o.y, 34f, line);
                    c.drawText("POINT", o.x - 45f, o.y - 46f, fill);
                }
            }
        }
    }

    private void bar(Canvas c, float x, float y, float w, float h, float v, int col) {
        fill.setColor(0xAA000000);
        r.set(x, y, x + w, y + h);
        c.drawRoundRect(r, h / 2f, h / 2f, fill);
        fill.setColor(col);
        r.set(x, y, x + w * Math.max(0f, Math.min(1f, v)), y + h);
        c.drawRoundRect(r, h / 2f, h / 2f, fill);
    }

    private void label(Canvas c, String s, float x, float y, float size, int col) {
        text.setTextSize(size);
        text.setColor(0xCC000000);
        c.drawText(s, x + 2f, y + 2f, text);
        text.setColor(col);
        c.drawText(s, x, y, text);
    }

    private void drawPanel(Canvas c) {
        fill.setColor(0xCC15202B);
        r.set(PANEL_X, 20f, Stage.W - 20f, Stage.H - 20f);
        c.drawRoundRect(r, 28f, 28f, fill);
        float x = PANEL_X + 28f, y = 80f;
        label(c, panel[0], x, y, 40f, 0xFFFFD54F);
        text.setTextSize(26f);
        text.setColor(0xFFDDE6EE);
        drawWrapped(c, panel[1], x, y + 40f, 500f, 30f);
        y = 240f;
        // charge
        label(c, "charge", x, y, 28f, 0xFFFFFFFF);
        bar(c, x + 130f, y - 28f, 380f, 34f, cast.charge(), cast.state() == CastDetect.State.CHARGING ? 0xFF4FC3F7 : 0xFF607D8B);
        label(c, panel[2], x, y + 44f, 24f, 0xFFDDE6EE);
        y += 110f;
        label(c, "wiggle", x, y, 28f, 0xFFFFFFFF);
        bar(c, x + 130f, y - 28f, 380f, 34f, wig.wiggle(), wig.wiggle() >= 0.6f ? 0xFF66BB6A : 0xFF607D8B);
        r.set(x + 130f + 380f * 0.6f - 2f, y - 34f, x + 130f + 380f * 0.6f + 2f, y + 12f);
        fill.setColor(0xFFFFFFFF);
        c.drawRect(r, fill);
        label(c, panel[3], x, y + 44f, 24f, 0xFFDDE6EE);
        y += 100f;
        label(c, panel[4], x, y, 28f, 0xFFFFFFFF);
        y += 50f;
        label(c, panel[5], x, y, 28f, 0xFFFFFFFF);
        drawWheel(c, PANEL_X + 440f, y + 80f, 70f);
        y += 56f;
        label(c, "reel", x, y + 40f, 24f, 0xFFDDE6EE);
        y += 150f;
        label(c, panel[6], x, y, 26f, 0xFFFFFFFF);
        y += 50f;
        int fr = falseRecent();
        label(c, panel[7], x, y, 28f, fr == 0 ? 0xFF81C784 : 0xFFFF8A65);
        y += 70f;
        label(c, summary, x, y, 34f, 0xFFFFD54F);
        if (showLag) label(c, lagLine, x, Stage.H - 52f, 22f, 0xFFB0BEC5);
        label(c, "OK: next mode    Back: leave    Play/Pause: lag line", x, Stage.H - 84f, 22f, 0xFFB0BEC5);
    }

    private void drawWrapped(Canvas c, String s, float x, float y, float width, float lineH) {
        int start = 0;
        while (start < s.length()) {
            int end = text.breakText(s, start, s.length(), true, width, null) + start;
            if (end < s.length()) {
                int sp = s.lastIndexOf(' ', end);
                if (sp > start) end = sp;
            }
            c.drawText(s, start, end, x, y, text);
            y += lineH;
            start = end < s.length() && s.charAt(end) == ' ' ? end + 1 : end;
        }
    }

    private void drawWheel(Canvas c, float cx, float cy, float rad) {
        fill.setColor(0xFF263845);
        c.drawCircle(cx, cy, rad, fill);
        line.setColor(0xFF90CAF9);
        line.setStrokeWidth(6f);
        c.drawCircle(cx, cy, rad, line);
        float a = cyc.crankAngle();
        line.setColor(0xFFFFD54F);
        line.setStrokeWidth(12f);
        float ex = cx + (float) Math.cos(a) * rad * 0.85f, ey = cy + (float) Math.sin(a) * rad * 0.85f;
        c.drawLine(cx, cy, ex, ey, line);
        fill.setColor(0xFFFFD54F);
        c.drawCircle(ex, ey, 11f, fill);
    }

    private void drawModeArea(Canvas c) {
        switch (mode) {
            case CAST:
                drawLake(c);
                break;
            case WIGGLE:
                label(c, "WIGGLE", 90f, 1000f, 60f, wig.wiggle() >= 0.6f ? 0xFF66BB6A : 0xFFFFFFFF);
                bar(c, 90f, 1020f, 1140f, 34f, wig.wiggle(), wig.wiggle() >= 0.6f ? 0xFF66BB6A : 0xFF607D8B);
                break;
            case PULL:
                drawPullBanner(c);
                break;
            case CRANK:
                drawRate(c);
                break;
            case FOLLOW:
            case FOLLOW2:
                drawFollow(c);
                break;
            default:
                label(c, "stand, jump, cheer: nothing should happen", 90f, 1000f, 44f, 0xFFFFFFFF);
        }
    }

    private void drawLake(Canvas c) {
        float cx = 400f, base = 1040f, rmax = 470f;
        fill.setColor(0x99224B6B);
        path.reset();
        path.moveTo(cx, base);
        for (int i = -35; i <= 35; i += 5) {
            float a = (float) Math.toRadians(i);
            path.lineTo(cx + (float) Math.sin(a) * rmax, base - (float) Math.cos(a) * rmax);
        }
        path.close();
        c.drawPath(path, fill);
        line.setStrokeWidth(2f);
        line.setColor(0x88FFFFFF);
        for (int m = 10; m <= 50; m += 10) {
            float rr = rmax * m / 50f;
            r.set(cx - rr, base - rr, cx + rr, base + rr);
            c.drawArc(r, -90f - 35f, 70f, false, line);
        }
        fill.setColor(0xFFFFFFFF);
        c.drawCircle(cx, base - 8f, 14f, fill);              // the boat
        if (cast.state() == CastDetect.State.CHARGING) {
            float a = (float) Math.toRadians(cast.aimNow() * 35f);
            line.setColor(0xFF4FC3F7);
            line.setStrokeWidth(5f);
            float d = rmax * (0.12f + 0.88f * cast.charge());
            c.drawLine(cx, base - 8f, cx + (float) Math.sin(a) * d, base - 8f - (float) Math.cos(a) * d, line);
        }
        if (haveCast) {
            float a = (float) Math.toRadians(castAim * 35f);
            float meters = 6f + 44f * castPower;
            float d = rmax * meters / 50f;
            float lx = cx + (float) Math.sin(a) * d, ly = base - 8f - (float) Math.cos(a) * d;
            line.setColor(0xFFFFD54F);
            line.setStrokeWidth(6f);
            c.drawCircle(lx, ly, 26f, line);
            label(c, panel[2], 90f, 560f, 26f, 0xFFFFFFFF);
        }
    }

    private void drawPullBanner(Canvas c) {
        if (windowOpen) {
            fill.setColor(windowHit ? 0xCC2E7D32 : 0xCCC62828);
            r.set(320f, 330f, 1000f, 600f);
            c.drawRoundRect(r, 40f, 40f, fill);
            text.setTextSize(200f);
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(0xFFFFFFFF);
            c.drawText(windowHit ? "OK" : "!", 660f, 540f, text);
            text.setTextAlign(Paint.Align.LEFT);
            bar(c, 320f, 620f, 680f, 28f, windowLeft / WINDOW_S, 0xFFFFD54F);
        } else {
            label(c, "wait for the !", 90f, 1000f, 50f, 0xFFFFFFFF);
        }
        label(c, panel[4], 90f, 1050f, 30f, 0xFFFFFFFF);
    }

    private void drawRate(Canvas c) {
        float x0 = 90f, w = 1140f, y = 960f, max = 3f;
        bar(c, x0, y, w, 40f, 0f, 0);
        fill.setColor(0x6666BB6A);
        r.set(x0 + w * 0.4f / max, y, x0 + w * 1.4f / max, y + 40f);
        c.drawRect(r, fill);
        float v = Math.min(max, cyc.rate());
        fill.setColor(0xFFFFD54F);
        c.drawCircle(x0 + w * v / max, y + 20f, 26f, fill);
        label(c, "turns per second   slow band 0.4 to 1.4", x0, y - 16f, 28f, 0xFFFFFFFF);
    }

    private void drawFollow(Canvas c) {
        float mid = (TRACK_X0 + TRACK_X1) / 2f, half = (TRACK_X1 - TRACK_X0) / 2f;
        float zone = zone();
        fill.setColor(0xAA000000);
        r.set(TRACK_X0 - 20f, TRACK_Y - 60f, TRACK_X1 + 20f, TRACK_Y + 60f);
        c.drawRoundRect(r, 30f, 30f, fill);
        fill.setColor(0xAA43A047);
        r.set(mid + (tx - zone) * half, TRACK_Y - 44f, mid + (tx + zone) * half, TRACK_Y + 44f);
        c.drawRoundRect(r, 22f, 22f, fill);
        fill.setColor(0xFFFFB74D);
        c.drawCircle(mid + tx * half, TRACK_Y, 22f, fill);              // the fish
        float aim = (mode == FOLLOW ? follow1 : follow2).aim();
        fill.setColor(0xFF4FC3F7);
        path.reset();
        float ax = mid + Math.max(-1f, Math.min(1f, aim)) * half;
        path.moveTo(ax, TRACK_Y - 48f);
        path.lineTo(ax - 20f, TRACK_Y - 84f);
        path.lineTo(ax + 20f, TRACK_Y - 84f);
        path.close();
        c.drawPath(path, fill);
        label(c, hardPhase ? "HARD  (0.32 per second, small darts, sticky)" : "MEDIUM  (0.30 per second, sticky)", TRACK_X0, TRACK_Y - 90f, 30f, 0xFFFFFFFF);
        label(c, panel[6], TRACK_X0, TRACK_Y + 100f, 30f, 0xFFFFD54F);
    }

    // ------------------------------------------------------------------ tile picture

    /**
     * The tile picture: a plain code-drawn pond, a rod and a fish.
     * @param c canvas
     * @param w width
     * @param h height
     */
    public static void cover(Canvas c, int w, int h) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF2A7FA6);
        c.drawRect(0f, 0f, w, h, p);
        p.setColor(0xFF1C5E80);
        c.drawRect(0f, h * 0.62f, w, h, p);
        p.setColor(0xFFF3EBDD);
        c.drawCircle(w * 0.80f, h * 0.22f, w * 0.09f, p);
        p.setColor(0xFFFFB74D);
        RectF o = new RectF(w * 0.30f, h * 0.60f, w * 0.68f, h * 0.84f);
        c.drawOval(o, p);
        Path tail = new Path();
        tail.moveTo(w * 0.66f, h * 0.72f);
        tail.lineTo(w * 0.80f, h * 0.60f);
        tail.lineTo(w * 0.80f, h * 0.84f);
        tail.close();
        c.drawPath(tail, p);
        p.setColor(0xFF2F3A45);
        c.drawCircle(w * 0.38f, h * 0.69f, w * 0.018f, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(w * 0.012f);
        p.setColor(0xFF2F3A45);
        c.drawLine(w * 0.12f, h * 0.52f, w * 0.44f, h * 0.10f, p);
        p.setStrokeWidth(w * 0.004f);
        p.setColor(0xFFF3EBDD);
        c.drawLine(w * 0.44f, h * 0.10f, w * 0.46f, h * 0.60f, p);
    }
}
