package com.wiggleplay.app.games.fishing;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import com.wiggleplay.app.ui.TileMenu;

/**
 * The Gone Fishing cover on the game menu, drawn straight on the tile (no inner picture or second square), like Sky Glider and
 * Turbo Trucks: the little ship rocking on the waves, the rod and line to a bobber, a fish leaping and ripples. It moves while the
 * tile is highlighted and rests in a still pose otherwise.
 */
public final class FishingCover {
    private static final Paint P = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path PATH = new Path();
    private static final RectF R = new RectF();

    private FishingCover() { }

    /** The moving picture used while the tile is highlighted. */
    public static final TileMenu.LiveIcon LIVE = (c, cx, cy, size, hover, time) -> draw(c, cx, cy, size, hover, time);

    /**
     * Paints the still cover (used when the tile is not highlighted).
     * @param c canvas
     * @param w width
     * @param h height
     */
    public static void paint(Canvas c, int w, int h) {
        draw(c, w / 2f, h / 2f, Math.min(w, h), 0f, 0.35f);
    }

    private static void draw(Canvas c, float cx, float cy, float s, float hover, float time) {
        float t = time * hover;                       // zero while resting
        float rock = (float) Math.sin(t * 2.0f) * 4f * hover;
        float bob = (float) Math.sin(t * 2.6f) * s * 0.012f * hover;
        float x0 = cx - s * 0.5f, y0 = cy - s * 0.5f;
        // two soft ripples around the bobber
        P.setStyle(Paint.Style.STROKE);
        P.setStrokeWidth(s * 0.010f);
        float bx = x0 + s * 0.74f, by = y0 + s * 0.70f;
        for (int i = 0; i < 2; i++) {
            float f = hover > 0f ? ((t * 0.55f + i * 0.5f) % 1f) : 0.3f + i * 0.35f;
            P.setColor(0xFFFFFFFF);
            P.setAlpha((int) (170 * (1f - f)));
            R.set(bx - s * (0.04f + 0.14f * f), by - s * (0.016f + 0.05f * f), bx + s * (0.04f + 0.14f * f), by + s * (0.016f + 0.05f * f));
            c.drawOval(R, P);
        }
        // waves
        P.setColor(0xFFFFFFFF);
        P.setAlpha(200);
        P.setStrokeCap(Paint.Cap.ROUND);
        for (int r = 0; r < 3; r++) {
            float y = y0 + s * (0.72f + r * 0.085f);
            PATH.reset();
            for (int k = 0; k <= 12; k++) {
                float x = x0 + s * (0.06f + k * 0.072f);
                float yy = y + (float) Math.sin(k * 0.95f + t * 2.2f + r) * s * 0.012f;
                if (k == 0) PATH.moveTo(x, yy); else PATH.lineTo(x, yy);
            }
            c.drawPath(PATH, P);
        }
        // the leaping fish
        float jf = hover > 0f ? ((t * 0.45f) % 1f) : 0.5f;
        float fx = x0 + s * (0.66f + 0.20f * jf), fy = y0 + s * 0.60f - (float) Math.sin(Math.PI * jf) * s * 0.26f;
        float ang = (float) (Math.toDegrees(Math.atan2(-(Math.cos(Math.PI * jf)) * 1.4f, 1f)) );
        c.save();
        c.rotate(-ang * 0.8f - 10f, fx, fy);
        P.setStyle(Paint.Style.FILL);
        P.setColor(0xFFFFB74D);
        R.set(fx - s * 0.07f, fy - s * 0.035f, fx + s * 0.07f, fy + s * 0.035f);
        c.drawOval(R, P);
        PATH.reset();
        PATH.moveTo(fx - s * 0.055f, fy);
        PATH.lineTo(fx - s * 0.11f, fy - s * 0.045f);
        PATH.lineTo(fx - s * 0.11f, fy + s * 0.045f);
        PATH.close();
        c.drawPath(PATH, P);
        P.setColor(0xFFFFFFFF);
        c.drawCircle(fx + s * 0.04f, fy - s * 0.008f, s * 0.011f, P);
        P.setColor(0xFF2A4A5A);
        c.drawCircle(fx + s * 0.043f, fy - s * 0.008f, s * 0.005f, P);
        c.restore();
        // the ship, rocking about its middle
        c.save();
        c.rotate(rock, x0 + s * 0.30f, y0 + s * 0.70f);
        float sy = bob * 2f;
        P.setColor(0xFFE0452F);
        PATH.reset();
        PATH.moveTo(x0 + s * 0.08f, y0 + s * 0.56f + sy);
        PATH.lineTo(x0 + s * 0.52f, y0 + s * 0.56f + sy);
        PATH.lineTo(x0 + s * 0.45f, y0 + s * 0.70f + sy);
        PATH.lineTo(x0 + s * 0.15f, y0 + s * 0.70f + sy);
        PATH.close();
        c.drawPath(PATH, P);
        P.setColor(0xFFF3EBDD);
        R.set(x0 + s * 0.19f, y0 + s * 0.41f + sy, x0 + s * 0.37f, y0 + s * 0.56f + sy);
        c.drawRect(R, P);
        P.setColor(0xFF4F9DDE);
        R.set(x0 + s * 0.23f, y0 + s * 0.45f + sy, x0 + s * 0.33f, y0 + s * 0.51f + sy);
        c.drawRect(R, P);
        // rod from the stern, line down to the bobber
        float rx = x0 + s * 0.47f, ry = y0 + s * 0.56f + sy, tx = x0 + s * 0.70f, ty = y0 + s * 0.26f + sy;
        P.setStyle(Paint.Style.STROKE);
        P.setStrokeCap(Paint.Cap.ROUND);
        P.setStrokeWidth(s * 0.016f);
        P.setColor(0xFF3A2A1A);
        P.setAlpha(255);
        c.drawLine(rx, ry, tx, ty, P);
        c.restore();
        // line and bobber (the line hangs from the rod tip, which rocks with the ship)
        double a = Math.toRadians(rock);
        float ox = x0 + s * 0.30f, oy = y0 + s * 0.70f;
        float ttx = ox + (float) ((tx - ox) * Math.cos(a) - (ty - oy) * Math.sin(a));
        float tty = oy + (float) ((tx - ox) * Math.sin(a) + (ty - oy) * Math.cos(a));
        P.setStrokeWidth(s * 0.006f);
        P.setColor(0xFFFFFFFF);
        c.drawLine(ttx, tty, bx, by + bob, P);
        P.setStyle(Paint.Style.FILL);
        c.drawCircle(bx, by + bob, s * 0.026f, P);
        P.setColor(0xFFE0452F);
        R.set(bx - s * 0.026f, by + bob - s * 0.026f, bx + s * 0.026f, by + bob + s * 0.026f);
        c.drawArc(R, 180f, 180f, true, P);
    }
}
