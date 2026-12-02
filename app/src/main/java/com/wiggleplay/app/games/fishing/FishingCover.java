package com.wiggleplay.app.games.fishing;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** The tile picture of Gone Fishing, code-drawn: the little ship on the water with a ring of fish around the spot and a bobber. */
public final class FishingCover {
    private FishingCover() { }

    /**
     * @param c canvas
     * @param w width
     * @param h height
     */
    public static void paint(Canvas c, int w, int h) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xFF9ED8F0);
        c.drawRect(0f, 0f, w, h, p);
        p.setColor(0xFFFFE08A);
        c.drawCircle(w * 0.82f, h * 0.20f, w * 0.09f, p);
        p.setColor(0xFF6FA06B);
        Path hills = new Path();
        hills.moveTo(0f, h * 0.50f);
        hills.lineTo(w * 0.22f, h * 0.30f);
        hills.lineTo(w * 0.45f, h * 0.48f);
        hills.lineTo(w * 0.70f, h * 0.34f);
        hills.lineTo(w, h * 0.50f);
        hills.lineTo(w, h * 0.56f);
        hills.lineTo(0f, h * 0.56f);
        hills.close();
        c.drawPath(hills, p);
        p.setColor(0xFF2A93B8);
        c.drawRect(0f, h * 0.54f, w, h, p);
        p.setColor(0xFF1F7A9C);
        c.drawRect(0f, h * 0.80f, w, h, p);
        // the ring of fish around a spot
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(w * 0.008f);
        p.setColor(0x99FFFFFF);
        RectF ring = new RectF(w * 0.48f, h * 0.66f, w * 0.92f, h * 0.92f);
        c.drawOval(ring, p);
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 5; i++) {
            double a = i * 1.2566 + 0.4;
            float fx = w * 0.70f + (float) Math.cos(a) * w * 0.17f, fy = h * 0.79f + (float) Math.sin(a) * h * 0.10f;
            p.setColor(i % 2 == 0 ? 0xFFFFB74D : 0xFF7FB069);
            c.drawOval(new RectF(fx - w * 0.04f, fy - h * 0.02f, fx + w * 0.04f, fy + h * 0.02f), p);
            Path tail = new Path();
            tail.moveTo(fx + w * 0.035f, fy);
            tail.lineTo(fx + w * 0.065f, fy - h * 0.025f);
            tail.lineTo(fx + w * 0.065f, fy + h * 0.025f);
            tail.close();
            c.drawPath(tail, p);
        }
        // the ship
        p.setColor(0xFFE0452F);
        Path hull = new Path();
        hull.moveTo(w * 0.10f, h * 0.60f);
        hull.lineTo(w * 0.46f, h * 0.60f);
        hull.lineTo(w * 0.40f, h * 0.72f);
        hull.lineTo(w * 0.16f, h * 0.72f);
        hull.close();
        c.drawPath(hull, p);
        p.setColor(0xFFF3EBDD);
        c.drawRect(w * 0.20f, h * 0.48f, w * 0.34f, h * 0.60f, p);
        p.setColor(0xFF4F9DDE);
        c.drawRect(w * 0.23f, h * 0.51f, w * 0.31f, h * 0.56f, p);
        // rod and line to the bobber
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(w * 0.012f);
        p.setColor(0xFF3A2A1A);
        c.drawLine(w * 0.40f, h * 0.60f, w * 0.60f, h * 0.36f, p);
        p.setStrokeWidth(w * 0.004f);
        p.setColor(0xFFFFFFFF);
        c.drawLine(w * 0.60f, h * 0.36f, w * 0.70f, h * 0.76f, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFFFFF);
        c.drawCircle(w * 0.70f, h * 0.76f, w * 0.022f, p);
        p.setColor(0xFFE0452F);
        c.drawArc(new RectF(w * 0.678f, h * 0.742f, w * 0.722f, h * 0.778f), 180f, 180f, true, p);
    }
}
