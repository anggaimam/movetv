package com.wiggleplay.app.games.fishing;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;

import com.wiggleplay.app.core.Stage;
import com.wiggleplay.app.games.fishing.world.LakeMap;
import com.wiggleplay.app.ui.Theme;

import java.util.List;

/**
 * The small round chart in the corner: the coarse lake from above (north up), the boat as an arrow, a flag at the start, a tick on every
 * spot already fished and a compass letter. Spots that are not yet found are never shown (finding them is the game).
 */
final class ChartOverlay {
    /** Radius on the screen and the metres it covers. */
    static final float R = 92f, METRES = 480f;

    private final LakeMap map;
    private Bitmap bmp;
    private final Matrix m = new Matrix();
    private final Paint paint = new Paint(), line = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path(), arrow = new Path();

    ChartOverlay(LakeMap map) {
        this.map = map;
        paint.setFilterBitmap(false);
        line.setStyle(Paint.Style.STROKE);
        text.setTypeface(Theme.FONT);
        text.setTextAlign(Paint.Align.CENTER);
    }

    private void build() {
        int n = map.size();
        int[] px = new int[n * n];
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) px[j * n + i] = map.waterCell(i, j) ? 0xFF4C9FBF : 0xFFC8D4A8;
        bmp = Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888);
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
        m.postScale(LakeMap.CELL * s, LakeMap.CELL * s);
        m.postTranslate(cx + (map.cellX(0) - LakeMap.CELL / 2f - boatX) * s, cy + (map.cellZ(0) - LakeMap.CELL / 2f - boatZ) * s);
        c.drawBitmap(bmp, m, paint);
        // start flag
        float fx = cx + (startX - boatX) * s, fy = cy + (startZ - boatZ) * s;
        fill.setColor(0xFFE89A4C);
        c.drawCircle(fx, fy, 6f, fill);
        // fished spots
        for (SpotPlanner.Spot sp : spots) {
            if (!sp.visited) continue;
            float x = cx + (sp.x - boatX) * s, y = cy + (sp.z - boatZ) * s;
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
