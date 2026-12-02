package com.wiggleplay.app.games.fishing.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import com.wiggleplay.app.games.fishing.logic.Lure;

/** Simple code-drawn pictures of the six lures and the three rods for the small tiles (the big preview is the 3D model). */
final class LureArt {
    private static final Paint P = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Path PATH = new Path();
    private static final RectF R = new RectF();

    private LureArt() { }

    private static void fill(Canvas c, int col) {
        P.setStyle(Paint.Style.FILL);
        P.setColor(col);
    }

    private static void oval(Canvas c, float l, float t, float r, float b, int col) {
        fill(c, col);
        R.set(l, t, r, b);
        c.drawOval(R, P);
    }

    private static void eye(Canvas c, float x, float y, float r) {
        fill(c, 0xFFFFFFFF);
        c.drawCircle(x, y, r, P);
        fill(c, 0xFF1B2A3A);
        c.drawCircle(x + r * 0.2f, y, r * 0.5f, P);
    }

    /**
     * Paints a lure on a transparent square.
     * @param c canvas
     * @param l the lure
     * @param w width
     * @param h height
     */
    static void lure(Canvas c, Lure l, int w, int h) {
        float u = Math.min(w, h) / 100f;
        c.save();
        c.translate(w / 2f, h / 2f);
        c.scale(u, u);
        switch (l) {
            case WORM:
                // a bobber above a wavy worm
                oval(c, -14, -40, 14, -8, 0xFFFFFFFF);
                P.setStyle(Paint.Style.FILL);
                PATH.reset();
                PATH.addArc(new RectF(-14, -40, 14, -8), 180f, 180f);
                P.setColor(0xFFE84545);
                c.drawPath(PATH, P);
                P.setColor(0xFF2F3A45);
                c.drawRect(-1.5f, -8, 1.5f, 6, P);
                P.setStyle(Paint.Style.STROKE);
                P.setStrokeWidth(9f);
                P.setStrokeCap(Paint.Cap.ROUND);
                P.setColor(0xFFE88A9A);
                PATH.reset();
                PATH.moveTo(-34, 30);
                PATH.cubicTo(-22, 8, -10, 50, 2, 28);
                PATH.cubicTo(14, 8, 24, 48, 36, 26);
                c.drawPath(PATH, P);
                break;
            case JIG:
                oval(c, -30, -16, -4, 10, 0xFF6BA84A);
                PATH.reset();
                PATH.moveTo(-6, -2);
                PATH.lineTo(40, -22);
                PATH.lineTo(30, -2);
                PATH.lineTo(42, 18);
                PATH.close();
                fill(c, 0xFF9AD068);
                c.drawPath(PATH, P);
                eye(c, -20, -6, 4f);
                break;
            case PADDLE:
                oval(c, -38, -12, -12, 12, 0xFFF2B33D);
                PATH.reset();
                PATH.moveTo(-14, 0);
                PATH.lineTo(14, -4);
                PATH.cubicTo(30, -26, 44, -26, 42, 0);
                PATH.cubicTo(44, 26, 30, 26, 14, 4);
                PATH.close();
                fill(c, 0xFF7FC8A9);
                c.drawPath(PATH, P);
                eye(c, -28, -4, 4f);
                break;
            case PLUG:
                oval(c, -40, -18, 36, 18, 0xFF4F9DDE);
                oval(c, -32, 0, 28, 16, 0xFFEAF4FB);
                fill(c, 0xFFB0B7BF);
                c.drawRect(-48, -2, -36, 6, P);
                eye(c, -24, -6, 6f);
                break;
            case SPOON:
                oval(c, -22, -40, 22, 40, 0xFFD9DDE2);
                oval(c, -12, -30, 12, 30, 0xFFF4F6F8);
                fill(c, 0xFFE84545);
                c.drawCircle(0, -26, 5, P);
                break;
            default:
                // popper: a cup-faced body with a feathery tail
                PATH.reset();
                PATH.moveTo(-34, -10);
                PATH.lineTo(14, -18);
                PATH.lineTo(30, 0);
                PATH.lineTo(14, 18);
                PATH.lineTo(-34, 10);
                PATH.close();
                fill(c, 0xFFE8603C);
                c.drawPath(PATH, P);
                oval(c, -44, -14, -28, 14, 0xFFFFE08A);
                fill(c, 0xFFE84545);
                PATH.reset();
                PATH.moveTo(28, 0);
                PATH.lineTo(46, -14);
                PATH.lineTo(44, 0);
                PATH.lineTo(46, 14);
                PATH.close();
                c.drawPath(PATH, P);
                eye(c, -14, -6, 5f);
                break;
        }
        c.restore();
    }

    /**
     * Paints a rod, bent by how soft its tip is.
     * @param c canvas
     * @param stiffness the tip stiffness of the rod (0.7 soft to 1.4 stiff)
     * @param colour the rod colour
     * @param w width
     * @param h height
     */
    static void rod(Canvas c, float stiffness, int colour, int w, int h) {
        P.setStyle(Paint.Style.STROKE);
        P.setStrokeCap(Paint.Cap.ROUND);
        P.setStrokeWidth(Math.max(6f, h * 0.06f));
        P.setColor(colour);
        float bend = (1.5f - stiffness) * h * 0.30f;
        PATH.reset();
        PATH.moveTo(w * 0.10f, h * 0.80f);
        PATH.quadTo(w * 0.55f, h * 0.55f, w * 0.92f, h * 0.45f + bend);
        c.drawPath(PATH, P);
        P.setColor(0xFF2F3A45);
        P.setStrokeWidth(Math.max(10f, h * 0.10f));
        c.drawLine(w * 0.10f, h * 0.80f, w * 0.26f, h * 0.74f, P);
        P.setStyle(Paint.Style.FILL);
    }
}
