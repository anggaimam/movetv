package com.wiggleplay.app.games.fishing;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Debug;
import android.util.Log;
import android.view.KeyEvent;

import com.wiggleplay.app.core.Scene;
import com.wiggleplay.app.games.fishing.world.WaveField;
import com.wiggleplay.app.games.fishing.world.WorldData;
import com.wiggleplay.app.gl.fishing.FishFrame;
import com.wiggleplay.app.gl.fishing.FishGlView;
import com.wiggleplay.app.gl.fishing.FishStats;
import com.wiggleplay.app.ui.TileMenu;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;

/**
 * F-06: the world speed test (temporary, removed in F-14). Flies a camera through 8 viewpoints, 20 s each, over the real terrain and water,
 * and measures each one: lowest and mean fps, terrain triangles, draw calls, chunk uploads per second, native heap, water ladder step and the
 * AI fps (the camera keeps running). The table is shown on the screen, logged ("FISHWORLD" in logcat) and written to
 * {@code fishing_world_speedtest.md} in the app's files folder when the last viewpoint is done.
 *
 * <p>Keys: OK switches High / Low, Left / Right change the viewpoint, Play/Pause shows 10 markers at the CPU wave height ahead of the camera
 * (they must sit on the water surface: the CPU/GPU check), Back leaves. The first run in a fresh start is the honest one for the first-image time.
 * An automated run can fix the camera with the intent extra {@code fishworld_cam} = "x,z,yawDeg,altitude,pitchDeg" (set {@link #scripted}).
 */
public final class WorldTestScene implements Scene {
    /** The scripted camera ("x,z,yawDeg,altitudeAboveGround,pitchDegDown") from the intent extra, or null. */
    public static volatile String scripted;

    private static final String TAG = "WigglePlayGL";
    private static final float DUR = 20f;
    private static final int N = 8;
    private static final String[] NAME = {"start", "along the shore", "over the townsite", "over the hotel", "high over the lake",
            "low over the water", "over the far ring", "back at the start"};
    // x, z (NaN = the start), yaw degrees, altitude above ground or water, pitch down degrees
    private static final float S = Float.NaN;
    private static final float[][] VIEW = {
            {S, S, 120f, 2.5f, 3f}, {-303f, -827f, 200f, 2.5f, 3f}, {-1100f, -60f, 90f, 40f, 12f}, {-348f, -1275f, 180f, 45f, 8f},
            {0f, 0f, 300f, 140f, 6f}, {0f, 0f, 150f, 2.5f, 1f}, {1000f, 800f, 45f, 90f, 6f}, {S, S, 300f, 2.5f, 3f}};

    private final TileMenu.Env env;
    private final FishGlView gl;
    private final Context ctx;
    private WorldData world;
    private volatile WorldData loaded;
    private volatile String error;
    private boolean attached;
    private long enterMs, firstImageMs = -1;
    private long loadMs;

    private int view;
    private float tView, clock, sampleClock;
    private static final String[] LAYER = {"everything", "no water", "water only", "terrain only (no far ring)", "sky only",
            "everything, LITE water", "water only, LITE", "water only, FLAT colour", "WATER BISECT (starts by itself)", "TIMING (glFinish after each part)"};
    private int layer;
    // water bisect (Menu key): water only, lite shader, each variant 4 s, average fps of the last 3 s
    private static final String[] BNAME = {"frame only, FLAT shader, no blend", "  + scissor to 1/16 of the screen", "  + draw 0 triangles",
            "  + draw 1 triangle", "frame only, LITE shader", "frame only, FULL shader", "rings only, FLAT, no blend", "frame, FLAT, cull face on",
            "frame, FLAT, depth off + no blend", "water off"};
    private static final int[] BDEBUG = {2 | 8, 2 | 8 | 2048, 2 | 8 | 4096, 2 | 8 | 8192, 2 | 8, 2 | 8, 1 | 8, 2 | 8 | 16384, 2 | 8 | 64, 0};
    private static final int[] BMODE = {2, 2, 2, 2, 1, 0, 2, 2, 2, 1};
    private boolean bisect, bDone;   // layer 8 starts the bisect
    private int bIdx;
    private float bT, bSum;
    private int bN;
    private final float[] bFps = new float[BNAME.length];
    // last finished run per quality: [0] High, [1] Low; per viewpoint min, avg, tris, draws, heap
    private final float[][][] done = new float[2][N][5];
    private final boolean[] hasRun = new boolean[2];
    // automatic diagnosis after the High run: 3 viewpoints x 4 layers, 5 s each (first 2 s skipped): average fps per layer
    private static final int[] DV = {0, 1, 5};
    private static final int[] DL = {0, 1, 3, 2};
    private static final String[] DLN = {"everything", "no water", "terrain only", "water only"};
    private static final boolean DIAG_ON = false;    // the automatic diagnosis run (kept for later)
    private boolean diag, diagDone;
    private int dIdx, dN;
    private float dT, dSum;
    private final float[][] dFps = new float[3][4];
    private boolean low, markers, saved;
    private String savedPath = "";
    private final FishFrame frame = new FishFrame();
    private final WaveField waves = new WaveField(40f, 1f);

    private final float[] minFps = new float[N], sumFps = new float[N], sumAi = new float[N], sumBuilds = new float[N], heap = new float[N];
    private final int[] samples = new int[N], maxTris = new int[N], maxDraws = new int[N], step = new int[N];
    private final boolean[] visited = new boolean[N];
    private final float[] dirX = new float[1], mk = new float[10];
    private float eyeX, eyeZ, yawRad;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final StringBuilder sb = new StringBuilder(200);

    /**
     * Creates the scene.
     * @param env what the menus share
     * @param gl the fishing GL view
     * @param ctx a context, for the assets and the files folder
     */
    public WorldTestScene(TileMenu.Env env, FishGlView gl, Context ctx) {
        this.env = env;
        this.gl = gl;
        this.ctx = ctx.getApplicationContext();
        text.setTypeface(com.wiggleplay.app.ui.Theme.FONT);
        text.setTextSize(24f);
    }

    @Override
    public boolean world3d() {
        return true;
    }

    @Override
    public void enter(SceneArgs args) {
        env.leaveMenus();
        enterMs = android.os.SystemClock.uptimeMillis();
        firstImageMs = -1;
        view = 0;
        tView = 0f;
        clock = 0f;
        saved = false;
        for (int i = 0; i < N; i++) {
            visited[i] = false;
            minFps[i] = Float.MAX_VALUE;
            sumFps[i] = sumAi[i] = sumBuilds[i] = 0f;
            samples[i] = maxTris[i] = maxDraws[i] = 0;
        }
        low = com.wiggleplay.app.core.GameView.quality == com.wiggleplay.app.core.GameView.LOW;
        if (!attached && loaded == null) {
            Thread t = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        loaded = WorldData.load(ctx.getAssets());
                    } catch (IOException e) {
                        error = String.valueOf(e.getMessage());
                    }
                }
            }, "fish-world-load");
            t.start();
        }
    }

    @Override
    public void exit() {
        gl.hide();
        attached = false;
    }

    private void goView(int v) {
        view = (v + N) % N;
        tView = 0f;
    }

    @Override
    public void update(float dt, Frame f) {
        if (f.input.pressed(KeyEvent.KEYCODE_BACK)) {
            env.sfx("back");
            env.go("gameselect", SceneArgs.EMPTY);
            return;
        }
        if (world == null && loaded != null) {
            world = loaded;
            loadMs = world.loadMs;
        }
        if (world != null && !attached) {
            gl.setWorld(world);
            gl.setLow(low);
            gl.show();
            attached = true;
            gl.resetWaterLadder();
        }
        if (!attached) return;
        if (f.input.pressed(KeyEvent.KEYCODE_DPAD_CENTER) || f.input.pressed(KeyEvent.KEYCODE_ENTER)) {
            low = !low;
            gl.setLow(low);
            gl.resetWaterLadder();
            saved = false;
            for (int i = 0; i < N; i++) {
                visited[i] = false;
                minFps[i] = Float.MAX_VALUE;
                sumFps[i] = sumAi[i] = sumBuilds[i] = 0f;
                samples[i] = maxTris[i] = maxDraws[i] = 0;
            }
            goView(0);
        }
        if (f.input.pressed(KeyEvent.KEYCODE_DPAD_RIGHT) || f.input.pressed(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)) goView(view + 1);
        if (f.input.pressed(KeyEvent.KEYCODE_DPAD_LEFT) || f.input.pressed(KeyEvent.KEYCODE_MEDIA_REWIND)) goView(view - 1);
        if (f.input.pressed(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) || f.input.pressed(KeyEvent.KEYCODE_MEDIA_PLAY)
                || f.input.pressed(KeyEvent.KEYCODE_MEDIA_PAUSE)) markers = !markers;

        if (diag) {
            view = DV[dIdx / 4];
            layer = DL[dIdx % 4];
        } else if (f.input.pressed(KeyEvent.KEYCODE_DPAD_UP)) layer = (layer + 1) % LAYER.length;
        if (!diag && f.input.pressed(KeyEvent.KEYCODE_DPAD_DOWN)) layer = (layer + LAYER.length - 1) % LAYER.length;
        frame.terrain = layer == 0 || layer == 1 || layer == 3 || layer == 5;
        frame.far = layer == 0 || layer == 1 || layer == 5;
        frame.water = layer != 1 && layer != 3 && layer != 4;
        frame.waterMode = layer == 5 || layer == 6 ? 1 : layer == 7 ? 2 : 0;

        if (layer == 9) {
            frame.terrain = true;
            frame.far = true;
            frame.water = true;
            frame.waterMode = 1;
            frame.waterDebug = 1024;
        }
        if (layer == 8 && !bisect) {
            bisect = true;
            bDone = false;
            bIdx = 0;
            bT = 0f;
            bSum = 0f;
            bN = 0;
            goView(5);
        }
        if (bisect) {
            layer = 2;
            frame.terrain = false;
            frame.far = false;
            frame.water = bIdx != BNAME.length - 1;
            frame.waterMode = BMODE[bIdx];
            frame.waterDebug = BDEBUG[bIdx] | 1024;
            bT += dt;
            if (bT > 2f && gl.stats().fps() > 0f) {
                bSum += gl.stats().rawWater * dt;
                bN++;
                bFps[bIdx] += dt;   // time counted, converted below
            }
            if (bT >= 6f) {
                bFps[bIdx] = bN > 0 ? bSum / Math.max(0.001f, bFps[bIdx]) : 0f;
                Log.i(TAG, "FISHWORLD bisect " + BNAME[bIdx] + ": " + Math.round(bFps[bIdx] * 10f) / 10f + " ms");
                bIdx++;
                bT = 0f;
                bSum = 0f;
                bN = 0;
                if (bIdx >= BNAME.length) {
                    bisect = false;
                    bDone = true;
                    layer = 0;
                }
            }
        } else if (layer != 9) {
            frame.waterDebug = 0;
        }

        clock += dt;
        boolean ready = gl.terrainReady();
        if (ready && firstImageMs < 0) {
            firstImageMs = android.os.SystemClock.uptimeMillis() - enterMs;
            Log.i(TAG, "FISHWORLD first image after " + firstImageMs + " ms (world load " + loadMs + " ms)");
        }
        // the viewpoint clock only runs when the first image is complete
        if (ready) tView += dt;
        String cam = scripted;
        if (diag) {
            dT += dt;
            float fps = gl.stats().fps();
            if (dT > 2f && fps > 0f) {
                dSum += fps;
                dN++;
            }
            if (dT >= 5f) {
                dFps[dIdx / 4][dIdx % 4] = dN > 0 ? dSum / dN : 0f;
                Log.i(TAG, "FISHWORLD diag " + NAME[DV[dIdx / 4]] + " [" + DLN[dIdx % 4] + "]: avg fps " + Math.round(dFps[dIdx / 4][dIdx % 4]));
                dIdx++;
                dT = 0f;
                dSum = 0f;
                dN = 0;
                if (dIdx >= DV.length * 4) {
                    diag = false;
                    diagDone = true;
                    layer = 0;
                    goView(0);
                }
            }
        } else if (cam == null && tView >= DUR && !bisect) {
            record(view, true);
            if (view == N - 1) {
                boolean first = !saved;
                finish();
                if (DIAG_ON && first && !low && !diagDone) {
                    diag = true;
                    dIdx = 0;
                    dT = 0f;
                    dSum = 0f;
                    dN = 0;
                }
            }
            if (view < N - 1) goView(view + 1);
            else tView = DUR - 0.001f;
        }
        pose(cam);
        frame.time = clock;
        frame.markers = markers;
        gl.submit(frame);

        sampleClock += dt;
        if (sampleClock >= 1f && ready) {
            sampleClock -= 1f;
            sample(f.pose.aiFps);
        }
    }

    private void pose(String cam) {
        float[] v = VIEW[view];
        float x, z, yaw, alt, pitch;
        if (cam != null) {
            String[] p = cam.split(",");
            x = Float.parseFloat(p[0]);
            z = Float.parseFloat(p[1]);
            yaw = Float.parseFloat(p[2]);
            alt = p.length > 3 ? Float.parseFloat(p[3]) : 2.5f;
            pitch = p.length > 4 ? Float.parseFloat(p[4]) : 3f;
        } else {
            x = Float.isNaN(v[0]) ? world.startX : v[0];
            z = Float.isNaN(v[1]) ? world.startZ : v[1];
            yaw = v[2];
            alt = v[3];
            pitch = v[4];
        }
        float yr = (float) Math.toRadians(yaw), sy = (float) Math.sin(yr), cy = (float) Math.cos(yr);
        float travel = cam != null ? 0f : tView * 4f;          // glide forward at 4 m/s
        eyeX = x + sy * travel;
        eyeZ = z + cy * travel;
        yawRad = yr;
        float ground = Math.max(world.heightAt(eyeX, eyeZ), 0f);
        float eyeY = ground + alt;
        float pr = (float) Math.toRadians(pitch);
        frame.eyeX = eyeX;
        frame.eyeY = eyeY;
        frame.eyeZ = eyeZ;
        frame.targetX = eyeX + sy * 100f;
        frame.targetZ = eyeZ + cy * 100f;
        frame.targetY = eyeY - (float) Math.tan(pr) * 100f;
        frame.fovY = 60f;
        // a boat ahead so that the wake and foam are in the picture on the low views
        frame.boatX = eyeX + sy * 14f;
        frame.boatZ = eyeZ + cy * 14f;
        frame.boatSpeed = alt < 10f ? 8f : 0f;
    }

    private static float f1(float v) {
        return Math.round(v * 10f) / 10f;
    }

    private void sample(float aiFps) {
        FishStats s = gl.stats();
        float fps = s.fps();
        if (fps <= 0f || tView < 2f) return;      // the first 2 s of a viewpoint are the teleport warm-up (chunks streaming in), not play
        int i = view;
        visited[i] = true;
        samples[i]++;
        minFps[i] = Math.min(minFps[i], fps);
        sumFps[i] += fps;
        sumAi[i] += aiFps;
        sumBuilds[i] += s.buildsPerSec();
        maxTris[i] = Math.max(maxTris[i], s.terrainTris());
        maxDraws[i] = Math.max(maxDraws[i], s.draws());
        heap[i] = Debug.getNativeHeapAllocatedSize() / 1048576f;
        step[i] = s.waterStep();
    }

    private void record(int i, boolean logIt) {
        if (samples[i] == 0 || !logIt) return;
        Log.i(TAG, "FISHWORLD " + (low ? "LOW " : "HIGH ") + "[" + LAYER[layer] + "] " + NAME[i] + ": fps min " + (int) minFps[i] + " avg " + (int) (sumFps[i] / samples[i])
                + " tris " + maxTris[i] + " draws " + maxDraws[i] + " builds/s " + (int) (sumBuilds[i] / samples[i])
                + " heapMB " + (int) heap[i] + " step " + step[i] + " ai " + (int) (sumAi[i] / samples[i]));
    }

    private String row(int i) {
        if (samples[i] == 0) return "| " + (i + 1) + " " + NAME[i] + " | - | - | - | - | - | - | - | - |";
        sb.setLength(0);
        sb.append("| ").append(i + 1).append(' ').append(NAME[i]).append(" | ").append((int) minFps[i]).append(" | ")
                .append((int) (sumFps[i] / samples[i])).append(" | ").append(maxTris[i]).append(" | ").append(maxDraws[i]).append(" | ")
                .append((int) (sumBuilds[i] / samples[i])).append(" | ").append((int) heap[i]).append(" | ").append(step[i]).append(" | ")
                .append((int) (sumAi[i] / samples[i])).append(" |");
        return sb.toString();
    }

    private void finish() {
        if (saved) return;
        saved = true;
        int q = low ? 1 : 0;
        hasRun[q] = true;
        for (int i = 0; i < N; i++) {
            float n = Math.max(1, samples[i]);
            done[q][i][0] = samples[i] == 0 ? -1f : minFps[i];
            done[q][i][1] = sumFps[i] / n;
            done[q][i][2] = maxTris[i];
            done[q][i][3] = maxDraws[i];
            done[q][i][4] = heap[i];
        }
        StringBuilder t = new StringBuilder();
        t.append("# Fishing world speed test (F-06)\n\nQuality: ").append(low ? "Low" : "High").append("\n\n");
        t.append("World load ").append(loadMs).append(" ms; first image ").append(firstImageMs).append(" ms after the scene started.\n\n");
        t.append("| viewpoint | min fps | avg fps | terrain tris | draw calls | chunk builds/s | native heap MB | water step | AI fps |\n");
        t.append("|---|---|---|---|---|---|---|---|---|\n");
        for (int i = 0; i < N; i++) t.append(row(i)).append('\n');
        File dir = ctx.getExternalFilesDir(null);
        if (dir == null) dir = ctx.getFilesDir();
        File out = new File(dir, "fishing_world_speedtest.md");
        try (FileWriter w = new FileWriter(out)) {
            w.write(t.toString());
            savedPath = out.getAbsolutePath();
        } catch (IOException e) {
            savedPath = "could not write: " + e.getMessage();
        }
        Log.i(TAG, "FISHWORLD table\n" + t + "saved " + savedPath);
    }

    private void drawDiag(Canvas c) {
        float y = 900f;
        text.setTextSize(24f);
        text.setColor(0xFFFFD54F);
        c.drawText("DIAGNOSIS (High, average fps): which part costs the time", 44f, y, text);
        text.setColor(0xFFB0BEC5);
        for (int l = 0; l < 4; l++) c.drawText(DLN[l], 470f + l * 300f, y + 36f, text);
        for (int v = 0; v < 3; v++) {
            text.setColor(0xFFFFFFFF);
            c.drawText(NAME[DV[v]], 44f, y + 72f + v * 36f, text);
            for (int l = 0; l < 4; l++) c.drawText(String.valueOf((int) dFps[v][l]), 470f + l * 300f, y + 72f + v * 36f, text);
        }
    }

    private void drawSummary(Canvas c) {
        fill.setColor(0xF0080C12);
        r.set(20f, 340f, 1900f, 1060f);
        c.drawRoundRect(r, 24f, 24f, fill);
        text.setTextSize(28f);
        text.setColor(0xFFFFD54F);
        c.drawText("F-06 SUMMARY  (gate: High min/avg >= 55, Low >= 45)   world load " + loadMs + " ms   first image " + firstImageMs + " ms",
                44f, 384f, text);
        text.setTextSize(24f);
        text.setColor(0xFFB0BEC5);
        float[] cx = {44f, 470f, 760f, 1000f, 1240f, 1480f, 1620f, 1760f};
        c.drawText("viewpoint", cx[0], 424f, text);
        c.drawText("HIGH min/avg", cx[1], 424f, text);
        c.drawText("tris", cx[2], 424f, text);
        c.drawText("draws", cx[3], 424f, text);
        c.drawText("LOW min/avg", cx[4], 424f, text);
        c.drawText("tris", cx[5], 424f, text);
        c.drawText("draws", cx[6], 424f, text);
        c.drawText("heapMB", cx[7], 424f, text);
        for (int i = 0; i < N; i++) {
            float y = 464f + i * 44f;
            text.setColor(0xFFFFFFFF);
            c.drawText((i + 1) + " " + NAME[i], cx[0], y, text);
            for (int q = 0; q < 2; q++) {
                int o = q * 4;
                if (!hasRun[q] || done[q][i][0] < 0f) {
                    text.setColor(0xFF78909C);
                    c.drawText("-", cx[1 + o], y, text);
                    continue;
                }
                float mn = done[q][i][0], av = done[q][i][1];
                float gate = q == 0 ? 55f : 45f;
                text.setColor(mn >= gate ? 0xFF81C784 : (mn >= 45f ? 0xFFFFD54F : 0xFFE57373));
                c.drawText((int) mn + " / " + (int) av, cx[1 + o], y, text);
                text.setColor(0xFFFFFFFF);
                c.drawText(String.valueOf((int) done[q][i][2]), cx[2 + o], y, text);
                c.drawText(String.valueOf((int) done[q][i][3]), cx[3 + o], y, text);
                if (q == 1) c.drawText(String.valueOf((int) done[q][i][4]), cx[7], y, text);
            }
        }
        text.setColor(0xFFB0BEC5);
        c.drawText("green = meets gate, yellow = 45+ but under gate, red = under 45.  Run High then Low (OK switches quality); both show here.",
                44f, 464f + N * 44f + 20f, text);
        text.setTextSize(20f);
    }

    @Override
    public void draw(Canvas c) {
        if (!attached) {
            fill.setColor(0xFF000000);
            c.drawRect(0f, 0f, 1920f, 1080f, fill);
            text.setTextSize(44f);
            text.setColor(0xFFFFFFFF);
            c.drawText(error != null ? "World data failed: " + error : "Loading the world...", 120f, 520f, text);
            return;
        }
        fill.setColor(0xB0101820);
        r.set(20f, 20f, 1180f, 330f);
        c.drawRoundRect(r, 24f, 24f, fill);
        text.setTextSize(30f);
        text.setColor(0xFFFFD54F);
        FishStats s = gl.stats();
        sb.setLength(0);
        sb.append(view + 1).append("/8 ").append(NAME[view]).append("   ").append(low ? "LOW" : "HIGH")
                .append("   ").append((int) tView).append("/20 s   layers: ").append(LAYER[layer]);
        c.drawText(sb.toString(), 44f, 62f, text);
        text.setTextSize(24f);
        text.setColor(0xFFFFFFFF);
        sb.setLength(0);
        sb.append("fps ").append((int) s.fps()).append("  (").append((int) s.avgMs()).append(" ms, worst ").append((int) s.maxMs())
                .append(")   terrain tris ").append(s.terrainTris()).append("   draws ").append(s.draws()).append("   builds/s ")
                .append(s.buildsPerSec()).append("   lod ").append(s.lodScale).append("   water step ").append(s.waterStep()).append("   surface ").append(s.surface());
        c.drawText(sb.toString(), 44f, 100f, text);
        sb.setLength(0);
        sb.append("native heap ").append((int) (Debug.getNativeHeapAllocatedSize() / 1048576L)).append(" MB   world load ")
                .append(loadMs).append(" ms   first image ").append(firstImageMs < 0 ? "..." : firstImageMs + " ms")
                .append("   last chunk build ").append((int) s.lastBuildMs()).append(" ms");
        c.drawText(sb.toString(), 44f, 134f, text);
        if (markers) {
            sb.setLength(0);
            sb.append("markers (CPU wave height m): ");
            for (int i = 0; i < 10; i++) {
                float dist = 6f + i * 5f;
                float h = waves.height(eyeX + (float) Math.sin(yawRad) * dist, eyeZ + (float) Math.cos(yawRad) * dist, clock, 100f);
                sb.append(Math.round(h * 100f) / 100f).append(' ');
            }
            c.drawText(sb.toString(), 44f, 168f, text);
        }
        text.setTextSize(20f);
        text.setColor(0xFFB0BEC5);
        c.drawText("OK: High/Low  Left/Right: viewpoint  Up/Down: layers  Up past the last layer: water bisect  Play/Pause: markers  Back: leave", 44f, 204f, text);
        String err = gl.stats().error;
        if (err != null) {
            fill.setColor(0xF0600000);
            r.set(20f, 520f, 1900f, 700f);
            c.drawRoundRect(r, 20f, 20f, fill);
            text.setTextSize(22f);
            text.setColor(0xFFFFFFFF);
            c.drawText("SHADER FAILED:", 40f, 556f, text);
            String[] lines = err.split("\n");
            for (int i = 0; i < lines.length && i < 5; i++) c.drawText(lines[i], 40f, 586f + i * 26f, text);
        }
        if (layer == 9) {
            FishStats q = gl.stats();
            fill.setColor(0xD0101820);
            r.set(20f, 340f, 1100f, 500f);
            c.drawRoundRect(r, 20f, 20f, fill);
            text.setTextSize(24f);
            text.setColor(0xFFFFFFFF);
            c.drawText("ms (GPU forced to finish after each): sky " + Math.round(q.sec[0] * 10f) / 10f + "  terrain+far "
                    + Math.round(q.sec[1] * 10f) / 10f + "  water " + Math.round(q.sec[2] * 10f) / 10f, 40f, 376f, text);
            c.drawText("whole draw " + Math.round(q.sec[3] * 10f) / 10f + "   gap before the frame (swap/vsync) "
                    + Math.round(q.sec[4] * 10f) / 10f, 40f, 410f, text);
            c.drawText("water steps ms: update+upload " + f1(q.wsec[0]) + "  useProgram " + f1(q.wsec[1]) + "  uniforms " + f1(q.wsec[2])
                    + "  state " + f1(q.wsec[3]), 40f, 444f, text);
            c.drawText("frame draw " + f1(q.wsec[4]) + "  rings " + f1(q.wsec[5]) + "  droplets " + f1(q.wsec[6]), 40f, 478f, text);
        }
        if (bisect || bDone) {
            fill.setColor(0xD0101820);
            r.set(20f, 340f, 900f, 340f + 40f + BNAME.length * 30f);
            c.drawRoundRect(r, 20f, 20f, fill);
            text.setTextSize(24f);
            text.setColor(0xFFFFD54F);
            c.drawText(bisect ? "Water bisect running (6 s each)..." : "Water bisect done (GPU ms of the water part, lower is better)", 40f, 376f, text);
            text.setColor(0xFFFFFFFF);
            for (int i = 0; i < BNAME.length; i++) {
                String v = i < bIdx || bDone ? String.valueOf(Math.round(bFps[i] * 10f) / 10f) : i == bIdx ? "..." : "";
                c.drawText(BNAME[i] + ": " + v, 40f, 408f + i * 30f, text);
            }
        }
        if (saved) {
            text.setColor(0xFF81C784);
            c.drawText("Done. Table saved to " + savedPath, 44f, 240f, text);
            if (diag) {
                text.setTextSize(30f);
                text.setColor(0xFFFFD54F);
                fill.setColor(0xF0080C12);
                r.set(20f, 340f, 1900f, 460f);
                c.drawRoundRect(r, 24f, 24f, fill);
                c.drawText("Diagnosis running (" + (dIdx + 1) + "/12): " + NAME[DV[dIdx / 4]] + " - " + DLN[dIdx % 4] + ". Do not touch the remote.", 44f, 400f, text);
            } else {
                drawSummary(c);
                if (diagDone) drawDiag(c);
            }
        }
        text.setTextSize(20f);
        text.setColor(0xFFFFFFFF);
        float y = 270f;
        for (int i = 0; i < N && y < 320f; i++) {
            if (visited[i] && i != view) {
                c.drawText(NAME[i] + ": min " + (int) minFps[i] + " avg " + (int) (sumFps[i] / Math.max(1, samples[i])), 44f + (i % 4) * 280f,
                        y + (i / 4) * 24f, text);
            }
        }
    }
}
