package com.wiggleplay.app.games.fishing.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

/** Small icons for the fishing screens' buttons (the word stays on the tile; the icon goes above it). */
public final class ArrowIcon {
    private static final Paint FILL = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint LINE = new Paint(Paint.ANTI_ALIAS_FLAG);

    private ArrowIcon() {
    }

    /** A round plate with a white arrow pointing right (the Next button). */
    public static void next(Canvas c, int w, int h) {
        FILL.setColor(0xFF6FA06B);
        c.drawCircle(w * 0.5f, h * 0.5f, w * 0.40f, FILL);
        LINE.setStyle(Paint.Style.STROKE);
        LINE.setStrokeCap(Paint.Cap.ROUND);
        LINE.setStrokeJoin(Paint.Join.ROUND);
        LINE.setColor(0xFFFFFFFF);
        LINE.setStrokeWidth(w * 0.09f);
        Path p = new Path();
        p.moveTo(w * 0.28f, h * 0.5f);
        p.lineTo(w * 0.70f, h * 0.5f);
        p.moveTo(w * 0.54f, h * 0.32f);
        p.lineTo(w * 0.72f, h * 0.5f);
        p.lineTo(w * 0.54f, h * 0.68f);
        c.drawPath(p, LINE);
    }
}
