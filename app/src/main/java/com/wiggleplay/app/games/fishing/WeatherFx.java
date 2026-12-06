package com.wiggleplay.app.games.fishing;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;

import com.wiggleplay.app.core.Stage;
import com.wiggleplay.app.games.fishing.logic.WeatherClock;

import java.util.Random;

/**
 * F-17A: the weather as a light picture laid over the lake view (no particles, no 3D): drifting soft mist banks at the horizon in the morning,
 * and one passing rain shower (200 slanted streaks drawn in one call, rings spreading on the water, a duller veil over the sky). It never
 * touches the fishing; the low quality setting skips the rain and thins the mist.
 */
public final class WeatherFx {
    private static final int DROPS = 200, RINGS = 14;
    private static final float HORIZON = 0.46f;

    private final WeatherClock clock = new WeatherClock(System.nanoTime());
    private final Random rnd = new Random(System.nanoTime() ^ 0x5DEECE66DL);
    private final float[] dx = new float[DROPS], dy = new float[DROPS], dv = new float[DROPS];
    private final float[] streak = new float[DROPS * 4];
    private final float[] rx = new float[RINGS], ry = new float[RINGS], rt = new float[RINGS];
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint mistPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float t;

    /** Creates the weather. */
    public WeatherFx() {
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        mistPaint.setShader(new RadialGradient(0f, 0f, 1f, new int[] {0xFFFFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP));
        for (int i = 0; i < DROPS; i++) {
            dx[i] = rnd.nextFloat() * (Stage.W + 300f);
            dy[i] = rnd.nextFloat() * Stage.H;
            dv[i] = 1500f + rnd.nextFloat() * 700f;
        }
        for (int i = 0; i < RINGS; i++) {
            placeRing(i);
            rt[i] = rnd.nextFloat();
        }
    }

    /** @param explore true for free cruise (showers keep coming); a new round also starts the shower timer again */
    public void reset(boolean explore) {
        clock.reset(explore);
        t = 0f;
    }

    /** @param dt seconds of play (not while the game is paused or counting down) */
    public void update(float dt) {
        t += dt;
        clock.update(dt);
        if (clock.rain() > 0f) {
            for (int i = 0; i < RINGS; i++) {
                rt[i] += dt * 1.25f;
                if (rt[i] >= 1f) {
                    rt[i] -= 1f;
                    placeRing(i);
                }
            }
        }
    }

    /** @return the rain strength 0 to 1 (for tests and the sky) */
    public float rain() { return clock.rain(); }

    private void placeRing(int i) {
        rx[i] = 120f + rnd.nextFloat() * (Stage.W - 240f);
        ry[i] = Stage.H * (HORIZON + 0.14f) + rnd.nextFloat() * Stage.H * 0.36f;
    }

    /**
     * Draws the weather over the lake view.
     * @param c the stage canvas
     * @param dayU how far the day has gone, 0 to 1 (the mist is a morning thing)
     * @param low true on the low quality setting
     */
    public void draw(Canvas c, float dayU, boolean low) {
        float mist = WeatherClock.mist(dayU);
        if (mist > 0.02f) drawMist(c, mist, low ? 2 : 5);
        float rain = low ? 0f : clock.rain();
        if (rain <= 0f) return;
        fill.setColor(0xFF5F6B78);
        fill.setAlpha((int) (70f * rain));
        c.drawRect(0f, 0f, Stage.W, Stage.H, fill);
        line.setStrokeWidth(3f);
        line.setColor(0xFFDCE8F4);
        line.setAlpha((int) (150f * rain));
        for (int i = 0; i < DROPS; i++) {
            float y = (dy[i] + t * dv[i]) % (Stage.H + 60f) - 30f;
            float x = dx[i] - y * 0.18f - 100f;
            streak[i * 4] = x;
            streak[i * 4 + 1] = y;
            streak[i * 4 + 2] = x - 7f;
            streak[i * 4 + 3] = y + 38f;
        }
        c.drawLines(streak, line);
        for (int i = 0; i < RINGS; i++) {
            float k = rt[i];
            float r = 10f + 70f * k;
            fill.setStyle(Paint.Style.STROKE);
            fill.setStrokeWidth(3f);
            fill.setColor(0xFFFFFFFF);
            fill.setAlpha((int) (150f * rain * (1f - k)));
            c.drawOval(rx[i] - r, ry[i] - r * 0.28f, rx[i] + r, ry[i] + r * 0.28f, fill);
            fill.setStyle(Paint.Style.FILL);
        }
    }

    private void drawMist(Canvas c, float mist, int banks) {
        float span = Stage.W + 900f;
        for (int i = 0; i < banks; i++) {
            float x = (i * 0.31f * Stage.W + t * (14f + 5f * i)) % span - 450f;
            float y = Stage.H * HORIZON + ((i % 3) - 1) * 34f + (float) Math.sin(t * 0.25f + i) * 10f;
            float w = 560f + 90f * (i % 3), h = 74f + 16f * (i % 2);
            mistPaint.setAlpha((int) (150f * mist));
            c.save();
            c.translate(x, y);
            c.scale(w, h);
            c.drawCircle(0f, 0f, 1f, mistPaint);
            c.restore();
        }
    }
}
