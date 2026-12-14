package com.wiggleplay.app.games.fishing;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;

import com.wiggleplay.app.core.Stage;
import com.wiggleplay.app.games.fishing.world.WorldData;
import com.wiggleplay.app.ui.Theme;

import java.util.List;

/**
 * The small round chart in the corner: the coarse lake from above (north up), the boat as an arrow, a flag at the start, a tick on every
 * spot already fished and a compass letter. Spots that are not yet found are never shown (finding them is the game).
 */
final class ChartOverlay {
    /** Radius on the screen and the metres it covers. */
    static final float R = 92f, METRES = 480f;

    /** The chart bitmap: 512 x 512 samples of the real ground, 6 m each, so it stays smooth when it is scaled to the screen. */
    static final int N = 512;
    static final float STEP = 6f;

    private final WorldData world;
    private Bitmap bmp;
    private final Matrix m = new Matrix();
    private final Paint paint = new Paint(), line = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path(), arrow = new Path();

    ChartOverlay(WorldData world) {
        this.world = world;
        paint.setFilterBitmap(true);
        paint.setDither(true);
        line.setStyle(Paint.Style.STROKE);
        text.setTypeface(Theme.FONT);
        text.setTextAlign(Paint.Align.CENTER);
    }

    private void build() {
        int[] px = new int[N * N];
        float o = -N * STEP / 2f;
        for (int j = 0; j < N; j++) {
            for (int i = 0; i < N; i++) {
                float x = o + (i + 0.5f) * STEP, z = o + (j + 0.5f) * STEP;
                float sd = world.shoreDist(x, z);
                int col;
                if (sd < 0f) {
                    float d = Math.min(1f, -sd / 140f);   // lighter near the shore, darker out in the deep
                    col = mix(0xFF7CC6D4, 0xFF2E7DA6, d);
                } else {
                    float h = Math.max(0f, Math.min(1f, world.heightAt(x, z) / 160f));
                    col = mix(0xFFD9DFB5, 0xFF8FA66E, h);
                    if (sd < 6f) col = mix(0xFFEFE6C4, col, sd / 6f);   // a pale beach line
                }
                px[j * N + i] = col;
            }
        }
        bmp = Bitmap.createBitmap(px, N, N, Bitmap.Config.ARGB_8888);
    }

    private static int mix(int a, int b, float t) {
        int r = (int) (((a >> 16) & 255) * (1f - t) + ((b >> 16) & 255) * t);
        int g = (int) (((a >> 8) & 255) * (1f - t) + ((b >> 8) & 255) * t);
        int bl = (int) ((a & 255) * (1f - t) + (b & 255) * t);
        return 0xFF000000 | (r << 16) | (g << 8) | bl;
    }

    /**
     * Draws the chart.
     * @param c canvas
     * @param cx centre x on the stage
     * @param cy centre y on the stage
     * @param boatX boat east
     * @param boatZ boat south
     * @param boatYaw boat heading (radians, 0 looks south)
     * @param startX start east
     * @param startZ start south
     * @param spots the planned spots (only visited ones are marked)
     */
    void draw(Canvas c, float cx, float cy, float boatX, float boatZ, float boatYaw, float startX, float startZ, List<SpotPlanner.Spot> spots) {
        if (bmp == null) build();
        float s = R / METRES;   // pixels per metre
        c.save();
        clip.reset();
        clip.addCircle(cx, cy, R, Path.Direction.CW);
        c.clipPath(clip);
        fill.setColor(0xFF2F3A45);
        c.drawCircle(cx, cy, R, fill);
        m.reset();
        m.postScale(STEP * s, STEP * s);
        m.postTranslate(cx + (-N * STEP / 2f - boatX) * s, cy + (-N * STEP / 2f - boatZ) * s);
        c.drawBitmap(bmp, m, paint);
        // start flag
        float fx = cx + (startX - boatX) * s, fy = cy + (startZ - boatZ) * s;
        fill.setColor(0xFFE89A4C);
        c.drawCircle(fx, fy, 6f, fill);
        // fished spots
        for (SpotPlanner.Spot sp : spots) {
            if (!sp.fished) continue;
            float x = cx + (sp.homeX - boatX) * s, y = cy + (sp.homeZ - boatZ) * s;
            fill.setColor(0xFF4CD964);
            c.drawCircle(x, y, 8f, fill);
            line.setColor(0xFFFFFFFF);
            line.setStrokeWidth(3f);
            c.drawLine(x - 4f, y, x - 1f, y + 3f, line);
            c.drawLine(x - 1f, y + 3f, x + 4f, y - 3f, line);
        }
        // the boat: an arrow that points the way it heads (north up: +z is down the chart)
        float dx = (float) Math.sin(boatYaw), dz = (float) Math.cos(boatYaw);
        arrow.reset();
        arrow.moveTo(cx + dx * 13f, cy + dz * 13f);
        arrow.lineTo(cx - dx * 8f - dz * 8f, cy - dz * 8f + dx * 8f);
        arrow.lineTo(cx - dx * 3f, cy - dz * 3f);
        arrow.lineTo(cx - dx * 8f + dz * 8f, cy - dz * 8f - dx * 8f);
        arrow.close();
        fill.setColor(0xFFFFFFFF);
        c.drawPath(arrow, fill);
        line.setColor(Theme.INK);
        line.setStrokeWidth(2.5f);
        c.drawPath(arrow, line);
        c.restore();
        line.setColor(0xFFF3EBDD);
        line.setStrokeWidth(7f);
        c.drawCircle(cx, cy, R, line);
        text.setTextSize(30f);
        text.setColor(0xFFFFFFFF);
        c.drawText("N", cx, cy - R - 10f, text);
    }
}
