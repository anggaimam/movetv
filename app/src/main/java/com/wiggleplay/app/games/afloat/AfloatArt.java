package com.wiggleplay.app.games.afloat;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;

import com.wiggleplay.app.core.SpriteCache;
import com.wiggleplay.app.core.Stage;
import com.wiggleplay.app.games.bubbles.BubbleArt;
import com.wiggleplay.app.games.bubbles.BubbleLogic;
import com.wiggleplay.app.ui.TileMenu;

/**
 * The pictures of Keepy Uppy ("Keep It Afloat"), drawn in code in the same flat underwater style as Bubble Burst
 * (the water, the sea floor and the little fish come from {@link BubbleArt}): five floating things (a pearl, a toy
 * boat, a starfish, a rubber duck and a treasure chest), the light at the surface, the height meter, glowing rings,
 * the splash and the tile picture. The five things are baked once into sprites; nothing is allocated per frame.
 */
public final class AfloatArt {

    private static final Paint FILL = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint LINE = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint SPRITE = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private static final Path P = new Path();
    private static final RectF R = new RectF();
    private static final float BODY = 110f;       // body radius inside a 256 x 256 sprite
    private static final float PI2 = (float) (Math.PI * 2.0);
    private static Paint lightPaint;

    static {
        LINE.setStyle(Paint.Style.STROKE);
        LINE.setStrokeCap(Paint.Cap.ROUND);
        LINE.setStrokeJoin(Paint.Join.ROUND);
    }

    private AfloatArt() { }

    /** Lets go of every baked picture (called when the game is left): this game's, the shared sea's, and the menu tiles'. */
    static void unload() {
        SpriteCache.shared().removePrefix("afloat_");
        BubbleArt.unload();   // "bubbles_" sprites of the shared sea, "tile_" and "tileicon_" menu pictures
        SpriteCache.shared().removePrefix("tile_");
        SpriteCache.shared().removePrefix("tileicon_");
        lightPaint = null;
    }

    // ---- the floating things ----

    private static Bitmap sprite(int kind) {
        return SpriteCache.shared().get("afloat_obj_" + kind, 256, 256, (c, w, h) -> paintObject(c, kind));
    }

    private static void paintObject(Canvas c, int kind) {
        FILL.setStyle(Paint.Style.FILL);
        switch (kind) {
            case AfloatLogic.PEARL:
                FILL.setColor(0xFFF7E9F3);
                c.drawCircle(128f, 128f, BODY, FILL);
                FILL.setColor(0xFFE3CDE6);
                R.set(24f, 120f, 232f, 238f);
                c.drawArc(R, 10f, 160f, true, FILL);
                FILL.setColor(0xFFFFFFFF);
                R.set(62f, 50f, 118f, 96f);
                c.drawOval(R, FILL);
                FILL.setColor(0x66FFFFFF);
                c.drawCircle(166f, 176f, 14f, FILL);
                break;
            case AfloatLogic.BOAT:
                FILL.setColor(0xFFE8594F);
                P.reset();
                P.moveTo(26f, 150f);
                P.lineTo(230f, 150f);
                P.quadTo(214f, 214f, 160f, 214f);
                P.lineTo(96f, 214f);
                P.quadTo(42f, 214f, 26f, 150f);
                P.close();
                c.drawPath(P, FILL);
                FILL.setColor(0xFFFFFFFF);
                R.set(40f, 152f, 216f, 168f);
                c.drawRect(R, FILL);
                FILL.setColor(0xFF9B6B43);
                R.set(122f, 38f, 134f, 152f);
                c.drawRect(R, FILL);
                FILL.setColor(0xFFFFD04D);
                P.reset();
                P.moveTo(138f, 46f);
                P.lineTo(214f, 138f);
                P.lineTo(138f, 138f);
                P.close();
                c.drawPath(P, FILL);
                FILL.setColor(0xFF4F8DF5);
                P.reset();
                P.moveTo(118f, 62f);
                P.lineTo(60f, 138f);
                P.lineTo(118f, 138f);
                P.close();
                c.drawPath(P, FILL);
                FILL.setColor(0xFFF26B6B);
                P.reset();
                P.moveTo(134f, 38f);
                P.lineTo(172f, 50f);
                P.lineTo(134f, 62f);
                P.close();
                c.drawPath(P, FILL);
                break;
            case AfloatLogic.STARFISH:
                star(c, 128f, 132f, 118f, 52f, 0xFFFF8E6B);
                FILL.setColor(0xFFFFB79C);
                for (int i = 0; i < 5; i++) {
                    double a = -Math.PI / 2 + i * PI2 / 5.0;
                    c.drawCircle(128f + (float) Math.cos(a) * 58f, 132f + (float) Math.sin(a) * 58f, 9f, FILL);
                }
                FILL.setColor(0xFFFFC9B6);
                c.drawCircle(128f, 132f, 14f, FILL);
                break;
            case AfloatLogic.DUCK:
                FILL.setColor(0xFFFFD84D);
                R.set(24f, 108f, 218f, 220f);
                c.drawOval(R, FILL);
                c.drawCircle(150f, 80f, 52f, FILL);
                FILL.setColor(0xFFF2B93A);
                R.set(50f, 128f, 150f, 196f);
                c.drawOval(R, FILL);
                FILL.setColor(0xFFFFD84D);
                P.reset();
                P.moveTo(26f, 124f);
                P.quadTo(14f, 96f, 40f, 84f);
                P.quadTo(36f, 114f, 62f, 128f);
                P.close();
                c.drawPath(P, FILL);
                FILL.setColor(0xFFFF9A3D);
                R.set(184f, 78f, 244f, 108f);
                c.drawOval(R, FILL);
                FILL.setColor(0xFF2F3A45);
                c.drawCircle(160f, 70f, 7f, FILL);
                FILL.setColor(0xFFFFFFFF);
                c.drawCircle(162f, 67f, 2.5f, FILL);
                break;
            default:   // the treasure chest
                FILL.setColor(0xFF8A5A33);
                R.set(28f, 100f, 228f, 208f);
                c.drawRoundRect(R, 14f, 14f, FILL);
                FILL.setColor(0xFFA8703F);
                P.reset();
                P.moveTo(28f, 106f);
                P.quadTo(128f, 20f, 228f, 106f);
                P.close();
                c.drawPath(P, FILL);
                FILL.setColor(0xFFFFC857);
                R.set(28f, 96f, 228f, 116f);
                c.drawRect(R, FILL);
                R.set(52f, 96f, 70f, 208f);
                c.drawRect(R, FILL);
                R.set(186f, 96f, 204f, 208f);
                c.drawRect(R, FILL);
                R.set(110f, 100f, 146f, 148f);
                c.drawRoundRect(R, 8f, 8f, FILL);
                FILL.setColor(0xFF8A5A33);
                c.drawCircle(128f, 122f, 8f, FILL);
                break;
        }
    }

    /** A flat star with rounded look: points on the outer radius, inner radius between them. */
    private static void star(Canvas c, float cx, float cy, float outer, float inner, int colour) {
        P.reset();
        for (int i = 0; i < 10; i++) {
            double a = -Math.PI / 2 + i * Math.PI / 5.0;
            float rr = (i % 2 == 0) ? outer : inner;
            float x = cx + (float) Math.cos(a) * rr, y = cy + (float) Math.sin(a) * rr;
            if (i == 0) P.moveTo(x, y); else P.lineTo(x, y);
        }
        P.close();
        FILL.setColor(colour);
        LINE.setColor(colour);
        LINE.setStrokeWidth(26f);
        c.drawPath(P, LINE);
        c.drawPath(P, FILL);
    }

    /**
     * Draws one floating thing.
     * @param c canvas
     * @param kind {@link AfloatLogic#PEARL} .. {@link AfloatLogic#CHEST}
     * @param x centre x
     * @param y centre y
     * @param r the radius of its touch area (the picture is a little larger than that)
     * @param tilt rotation in radians
     * @param scale 1 = normal; below 1 while it pops in
     */
    static void drawObject(Canvas c, int kind, float x, float y, float r, float tilt, float scale) {
        Bitmap b = sprite(kind);
        float half = 128f * (r / BODY) * scale;
        c.save();
        c.translate(x, y);
        c.rotate((float) Math.toDegrees(tilt));
        R.set(-half, -half, half, half);
        c.drawBitmap(b, null, R, SPRITE);
        c.restore();
    }

    // ---- the water's top and the height meter ----

    /**
     * Draws the light at the surface: a bright band with a gentle wave line at {@link AfloatLogic#SURFACE_Y}.
     * @param c canvas
     * @param t time in seconds
     */
    static void light(Canvas c, float t) {
        if (lightPaint == null) {
            lightPaint = new Paint();
            lightPaint.setShader(new LinearGradient(0f, 0f, 0f, AfloatLogic.SURFACE_Y, 0x99FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP));
        }
        c.drawRect(0f, 0f, Stage.W, AfloatLogic.SURFACE_Y, lightPaint);
        LINE.setColor(0xCCFFFFFF);
        LINE.setStrokeWidth(7f);
        P.reset();
        float y0 = AfloatLogic.SURFACE_Y;
        P.moveTo(-20f, y0);
        for (float x = 0f; x <= Stage.W + 40f; x += 40f) {
            P.lineTo(x, y0 + (float) Math.sin(t * 1.6f + x * 0.025f) * 6f);
        }
        c.drawPath(P, LINE);
        LINE.setColor(0x66FFFFFF);
        LINE.setStrokeWidth(4f);
        P.reset();
        P.moveTo(-20f, y0 + 22f);
        for (float x = 0f; x <= Stage.W + 40f; x += 40f) {
            P.lineTo(x, y0 + 22f + (float) Math.sin(t * 1.2f + x * 0.02f + 2f) * 5f);
        }
        c.drawPath(P, LINE);
    }

    /**
     * Draws the height meter on the right edge: a sun at the top, a marker that rises with the object.
     * @param c canvas
     * @param height 0 (floor) .. 1 (light)
     * @param kind the object's kind (its colour marks the height)
     * @param t time in seconds
     */
    static void meter(Canvas c, float height, int kind, float t) {
        float x = 1862f, top = AfloatLogic.SURFACE_Y + 70f, bottom = AfloatLogic.FLOOR_Y - 60f;
        FILL.setStyle(Paint.Style.FILL);
        FILL.setColor(0x44FFFFFF);
        R.set(x - 9f, top, x + 9f, bottom);
        c.drawRoundRect(R, 9f, 9f, FILL);
        FILL.setColor(0xCCFFE066);
        float my = bottom - (bottom - top) * height;
        R.set(x - 9f, my, x + 9f, bottom);
        c.drawRoundRect(R, 9f, 9f, FILL);
        // the sun at the top, its rays turning slowly
        float sy = top - 34f;
        LINE.setColor(0xFFFFE066);
        LINE.setStrokeWidth(5f);
        for (int i = 0; i < 8; i++) {
            float a = t * 0.5f + i * PI2 / 8f;
            c.drawLine(x + (float) Math.cos(a) * 26f, sy + (float) Math.sin(a) * 26f,
                    x + (float) Math.cos(a) * 38f, sy + (float) Math.sin(a) * 38f, LINE);
        }
        FILL.setColor(0xFFFFD04D);
        c.drawCircle(x, sy, 20f, FILL);
        // the marker
        FILL.setColor(0xFFFFFFFF);
        c.drawCircle(x, my, 22f, FILL);
        FILL.setColor(MARK[kind]);
        c.drawCircle(x, my, 15f, FILL);
    }

    private static final int[] MARK = {0xFFE3CDE6, 0xFFE8594F, 0xFFFF8E6B, 0xFFFFD84D, 0xFFA8703F};

    // ---- rings, splashes, the lifting bubble ----

    /**
     * Draws a glowing ring to float through.
     * @param c canvas
     * @param x centre x
     * @param y centre y
     * @param r radius
     * @param age seconds since it appeared
     * @param life seconds it stays
     * @param t time in seconds (pulse, sparkles)
     */
    static void ring(Canvas c, float x, float y, float r, float age, float life, float t) {
        float fadeIn = Math.min(1f, age / 0.4f);
        float left = life - age;
        float fadeOut = left < 1.5f ? (((int) (left * 8f)) % 2 == 0 ? 1f : 0.45f) : 1f;   // blinks before it goes
        float a = fadeIn * fadeOut;
        float pulse = 1f + 0.05f * (float) Math.sin(t * 4f);
        LINE.setColor(0xFFFFE066);
        LINE.setAlpha((int) (50 * a));
        LINE.setStrokeWidth(46f);
        c.drawCircle(x, y, r * pulse, LINE);
        LINE.setColor(0xFFFFE066);
        LINE.setAlpha((int) (110 * a));
        LINE.setStrokeWidth(28f);
        c.drawCircle(x, y, r * pulse, LINE);
        LINE.setColor(0xFFFFFFFF);
        LINE.setAlpha((int) (255 * a));
        LINE.setStrokeWidth(11f);
        c.drawCircle(x, y, r * pulse, LINE);
        LINE.setStrokeWidth(5f);
        LINE.setAlpha((int) (230 * a));
        for (int i = 0; i < 4; i++) {
            float ang = t * 0.9f + i * PI2 / 4f;
            float sx = x + (float) Math.cos(ang) * r * pulse, sy = y + (float) Math.sin(ang) * r * pulse;
            float s = 9f + 4f * (float) Math.sin(t * 5f + i);
            c.drawLine(sx - s, sy, sx + s, sy, LINE);
            c.drawLine(sx, sy - s, sx, sy + s, LINE);
        }
        LINE.setAlpha(255);
    }

    /**
     * Draws the splash at the surface: widening ripples and drops that fly up and fall back.
     * @param c canvas
     * @param x centre x
     * @param k 0 (start) .. 1 (gone)
     */
    static void splash(Canvas c, float x, float k) {
        float y = AfloatLogic.SURFACE_Y;
        float a = 1f - k;
        LINE.setColor(0xFFFFFFFF);
        LINE.setAlpha((int) (200 * a));
        LINE.setStrokeWidth(8f);
        for (int i = 0; i < 2; i++) {
            float w = 60f + 260f * (k * (1f - 0.3f * i));
            R.set(x - w, y - w * 0.16f, x + w, y + w * 0.16f);
            c.drawOval(R, LINE);
        }
        LINE.setAlpha(255);
        FILL.setStyle(Paint.Style.FILL);
        FILL.setColor(0xFFFFFFFF);
        FILL.setAlpha((int) (230 * a));
        for (int i = 0; i < 9; i++) {
            float dir = (i - 4f) / 4f;
            float dx = dir * 230f * k;
            float dy = -(1f - Math.abs(dir) * 0.4f) * 360f * k * (1f - k) * 2f + 70f * k * k;
            c.drawCircle(x + dx, y + 40f + dy, 14f - 6f * k, FILL);
        }
        FILL.setAlpha(255);
    }

    /**
     * Draws the friendly bubble that swells round an object lying on the floor and lifts it.
     * @param c canvas
     * @param x object x
     * @param y object y
     * @param r object radius
     * @param seconds seconds on the floor (the bubble lifts at 1)
     * @param t time in seconds
     */
    static void liftBubble(Canvas c, float x, float y, float r, float seconds, float t) {
        float k = Math.max(0f, Math.min(1f, seconds / AfloatLogic.FLOOR_WAIT));
        BubbleArt.drawBubble(c, BubbleLogic.ANY, x, y - 6f * k, r * (1.05f + 0.35f * k), 0.25f + 0.6f * k, t);
    }

    // ---- tile picture ----

    /**
     * The picture on the game's menu tile.
     * @param c canvas
     * @param w width
     * @param h height
     */
    public static void cover(Canvas c, int w, int h) {
        coverAt(c, w / 2f, h / 2f, Math.min(w, h), 0f);
    }

    /** The tile picture while the tile is highlighted: the duck bobs up towards the light and the fish swims below. */
    public static final TileMenu.LiveIcon LIVE = (c, cx, cy, size, hover, time) -> coverAt(c, cx, cy, size, time);

    private static void coverAt(Canvas c, float cx, float cy, float s, float t) {
        float x0 = cx - s / 2f, y0 = cy - s / 2f;
        FILL.setStyle(Paint.Style.FILL);
        FILL.setColor(0xFF2A93B8);
        R.set(x0 + s * 0.04f, y0 + s * 0.10f, x0 + s * 0.96f, y0 + s * 0.94f);
        c.drawRoundRect(R, s * 0.12f, s * 0.12f, FILL);
        // the light at the top, with a small sun
        FILL.setColor(0xFF8FE0EE);
        R.set(x0 + s * 0.04f, y0 + s * 0.10f, x0 + s * 0.96f, y0 + s * 0.26f);
        c.drawRoundRect(R, s * 0.07f, s * 0.07f, FILL);
        FILL.setColor(0xFFFFD04D);
        c.drawCircle(x0 + s * 0.84f, y0 + s * 0.20f, s * 0.06f, FILL);
        // the sand
        FILL.setColor(0xFFE9D3A0);
        R.set(x0 + s * 0.04f, y0 + s * 0.82f, x0 + s * 0.96f, y0 + s * 0.94f);
        c.drawRoundRect(R, s * 0.07f, s * 0.07f, FILL);
        // a glowing ring and the duck rising through the middle of the picture
        LINE.setColor(0xFFFFE066);
        LINE.setStrokeWidth(Math.max(4f, s * 0.035f));
        c.drawCircle(x0 + s * 0.72f, y0 + s * 0.42f, s * 0.11f, LINE);
        float bob = (float) Math.sin(t * 2.2f);
        drawObject(c, AfloatLogic.DUCK, x0 + s * 0.42f, y0 + s * (0.47f - 0.05f * bob), s * 0.17f, 0.12f * bob, 1f);
        float fx = x0 + s * (0.28f + 0.34f * (0.5f + 0.5f * (float) Math.sin(t * 1.2f)));
        BubbleArt.drawFish(c, fx, y0 + s * 0.72f, Math.cos(t * 1.2f) >= 0, 0xFF29B6F6, BubbleArt.FIN_NEUTRAL, t, s / 330f);
    }
}
