package com.wiggleplay.app.games.afloat;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import com.wiggleplay.app.core.Ease;
import com.wiggleplay.app.core.SpriteCache;
import com.wiggleplay.app.core.Stage;
import com.wiggleplay.app.games.bubbles.BubbleArt;
import com.wiggleplay.app.ui.TileMenu;

/**
 * The pictures of Keepy Uppy ("Keep It Afloat"), drawn in code in the same flat underwater style as Bubble Burst
 * (the water, the sea floor and the little fish come from {@link BubbleArt}): seven things that really sink (a
 * scallop shell, a starfish, a pearl, a gold coin, an old boot, a treasure chest, an anchor), the sky and the
 * waterline, the little boat with its tossing crew, the crab that cleans the sea floor, the whirlpool, the splash
 * and the tile picture. The seven things are baked once into sprites; the boat, the crab and the whirlpool are drawn
 * from shapes each frame (no allocation).
 */
public final class AfloatArt {

    private static final Paint FILL = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint LINE = new Paint(Paint.ANTI_ALIAS_FLAG);
    private static final Paint SPRITE = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private static final Path P = new Path();
    private static final RectF R = new RectF();
    private static final float BODY = 110f;       // body radius inside a 256 x 256 sprite
    private static final float PI2 = (float) (Math.PI * 2.0);
    private static final float BOAT_SCALE = 0.78f;
    private static Paint skyPaint, corePaint, glowPaint;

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
        skyPaint = null;
        corePaint = null;
        glowPaint = null;
    }

    // ---- the things that sink ----

    private static Bitmap sprite(int kind) {
        return SpriteCache.shared().get("afloat_obj_" + kind, 256, 256, (c, w, h) -> paintObject(c, kind));
    }

    private static void wedge(Canvas c, float cx, float cy, float rad, float from, float sweep, int colour) {
        FILL.setColor(colour);
        R.set(cx - rad, cy - rad, cx + rad, cy + rad);
        c.drawArc(R, from, sweep, true, FILL);
    }

    private static void paintObject(Canvas c, int kind) {
        FILL.setStyle(Paint.Style.FILL);
        switch (kind) {
            case AfloatLogic.SHELL: {   // a scallop: fan of ridges, a hinge, a pearly rim
                wedge(c, 128f, 164f, 120f, 180f, 180f, 0xFFE9A58C);
                for (int i = 0; i < 9; i++) {
                    wedge(c, 128f, 164f, 108f, 180f + i * 20f, 20f, (i % 2 == 0) ? 0xFFFFC7B0 : 0xFFF6A98E);
                }
                LINE.setColor(0xFFD9826B);
                LINE.setStrokeWidth(4f);
                for (int i = 0; i <= 9; i++) {
                    double a = Math.PI + i * Math.PI / 9.0;
                    c.drawLine(128f + (float) Math.cos(a) * 18f, 164f + (float) Math.sin(a) * 18f,
                            128f + (float) Math.cos(a) * 106f, 164f + (float) Math.sin(a) * 106f, LINE);
                }
                R.set(16f, 52f, 240f, 276f);
                LINE.setColor(0xFFFFF1E8);
                LINE.setStrokeWidth(9f);
                c.drawArc(R, 182f, 176f, false, LINE);
                FILL.setColor(0xFFD9826B);
                R.set(88f, 158f, 168f, 204f);
                c.drawRoundRect(R, 16f, 16f, FILL);
                FILL.setColor(0xFFF2C0AC);
                R.set(98f, 166f, 158f, 190f);
                c.drawRoundRect(R, 12f, 12f, FILL);
                FILL.setColor(0x55FFFFFF);
                R.set(70f, 74f, 112f, 96f);
                c.drawOval(R, FILL);
                break;
            }
            case AfloatLogic.STARFISH:
                star(c, 128f, 132f, 118f, 52f, 0xFFFF8E6B);
                FILL.setColor(0xFFFFB79C);
                for (int i = 0; i < 5; i++) {
                    double a = -Math.PI / 2 + i * PI2 / 5.0;
                    for (int j = 0; j < 3; j++) {
                        float d = 30f + j * 26f;
                        c.drawCircle(128f + (float) Math.cos(a) * d, 132f + (float) Math.sin(a) * d, 8f - j * 1.5f, FILL);
                    }
                }
                FILL.setColor(0xFFFFC9B6);
                c.drawCircle(128f, 132f, 16f, FILL);
                FILL.setColor(0xFFE0674A);
                c.drawCircle(128f, 132f, 6f, FILL);
                break;
            case AfloatLogic.PEARL:
                FILL.setColor(0x33FFFFFF);
                c.drawCircle(128f, 128f, BODY + 10f, FILL);
                FILL.setColor(0xFFCDB3D6);
                c.drawCircle(128f, 128f, BODY, FILL);
                FILL.setColor(0xFFF1E1F0);
                c.drawCircle(118f, 118f, BODY - 12f, FILL);
                FILL.setColor(0xFFFFFFFF);
                R.set(62f, 50f, 118f, 96f);
                c.drawOval(R, FILL);
                FILL.setColor(0x66FFFFFF);
                c.drawCircle(166f, 176f, 14f, FILL);
                FILL.setColor(0x55C7D8FF);
                c.drawCircle(150f, 150f, 30f, FILL);
                break;
            case AfloatLogic.COIN:
                FILL.setColor(0xFFC68A14);
                c.drawCircle(128f, 128f, BODY, FILL);
                FILL.setColor(0xFFFFD04D);
                c.drawCircle(128f, 128f, BODY - 9f, FILL);
                LINE.setColor(0xFFE0A21B);
                LINE.setStrokeWidth(8f);
                c.drawCircle(128f, 128f, 78f, LINE);
                for (int i = 0; i < 20; i++) {                       // the milled edge
                    double a = i * PI2 / 20.0;
                    LINE.setStrokeWidth(5f);
                    c.drawLine(128f + (float) Math.cos(a) * 99f, 128f + (float) Math.sin(a) * 99f,
                            128f + (float) Math.cos(a) * 107f, 128f + (float) Math.sin(a) * 107f, LINE);
                }
                star(c, 128f, 132f, 52f, 22f, 0xFFE0A21B);
                FILL.setColor(0x88FFFFFF);
                R.set(52f, 44f, 108f, 62f);
                c.drawOval(R, FILL);
                FILL.setColor(0x55FFFFFF);
                c.drawCircle(176f, 186f, 9f, FILL);
                break;
            case AfloatLogic.BOOT: {   // an old boot, patched, with a bit of weed
                FILL.setColor(0xFF7B5A3C);
                P.reset();
                P.moveTo(74f, 30f);
                P.lineTo(150f, 30f);
                P.lineTo(150f, 130f);
                P.quadTo(150f, 150f, 176f, 158f);
                P.quadTo(236f, 168f, 236f, 200f);
                P.lineTo(236f, 220f);
                P.lineTo(22f, 220f);
                P.lineTo(22f, 200f);
                P.quadTo(74f, 190f, 74f, 130f);
                P.close();
                c.drawPath(P, FILL);
                FILL.setColor(0xFF9A7650);
                P.reset();
                P.moveTo(86f, 38f);
                P.lineTo(138f, 38f);
                P.lineTo(138f, 134f);
                P.quadTo(138f, 162f, 164f, 172f);
                P.lineTo(100f, 178f);
                P.quadTo(86f, 160f, 86f, 130f);
                P.close();
                c.drawPath(P, FILL);
                FILL.setColor(0xFF3D2C20);                           // the sole
                R.set(14f, 206f, 244f, 238f);
                c.drawRoundRect(R, 14f, 14f, FILL);
                FILL.setColor(0xFF5A4332);
                R.set(14f, 206f, 244f, 216f);
                c.drawRect(R, FILL);
                FILL.setColor(0xFF58452F);                           // the cuff
                R.set(68f, 22f, 156f, 52f);
                c.drawRoundRect(R, 8f, 8f, FILL);
                LINE.setColor(0xFFF2E6D0);                           // laces
                LINE.setStrokeWidth(7f);
                for (int i = 0; i < 4; i++) {
                    float ly = 64f + i * 18f;
                    c.drawLine(94f, ly, 130f, ly + 8f, LINE);
                    c.drawLine(130f, ly, 94f, ly + 8f, LINE);
                }
                FILL.setColor(0xFFB9A07A);                           // a patch
                R.set(162f, 176f, 206f, 204f);
                c.drawRoundRect(R, 6f, 6f, FILL);
                LINE.setColor(0xFF5A4332);
                LINE.setStrokeWidth(3f);
                c.drawLine(168f, 182f, 200f, 182f, LINE);
                c.drawLine(168f, 198f, 200f, 198f, LINE);
                LINE.setColor(0xFF4FA35B);                           // weed
                LINE.setStrokeWidth(9f);
                P.reset();
                P.moveTo(46f, 214f);
                P.quadTo(26f, 180f, 50f, 156f);
                c.drawPath(P, LINE);
                P.reset();
                P.moveTo(60f, 214f);
                P.quadTo(56f, 186f, 76f, 170f);
                c.drawPath(P, LINE);
                break;
            }
            case AfloatLogic.CHEST:
                FILL.setColor(0xFF8A5A33);
                R.set(28f, 100f, 228f, 208f);
                c.drawRoundRect(R, 14f, 14f, FILL);
                FILL.setColor(0xFFA8703F);
                P.reset();
                P.moveTo(28f, 106f);
                P.quadTo(128f, 20f, 228f, 106f);
                P.close();
                c.drawPath(P, FILL);
                LINE.setColor(0xFF6E4524);                           // planks
                LINE.setStrokeWidth(4f);
                c.drawLine(32f, 136f, 224f, 136f, LINE);
                c.drawLine(32f, 170f, 224f, 170f, LINE);
                c.drawLine(40f, 84f, 216f, 84f, LINE);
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
                R.set(124f, 124f, 132f, 138f);
                c.drawRect(R, FILL);
                FILL.setColor(0xFFFFE9A0);                           // studs
                for (int i = 0; i < 3; i++) {
                    c.drawCircle(86f + i * 10f, 190f, 3.5f, FILL);
                    c.drawCircle(160f + i * 10f, 190f, 3.5f, FILL);
                }
                FILL.setColor(0xFF4FA35B);
                R.set(190f, 196f, 226f, 212f);
                c.drawOval(R, FILL);
                break;
            default: {   // the anchor
                LINE.setColor(0xFF2F3A45);
                LINE.setStrokeWidth(22f);
                c.drawLine(128f, 52f, 128f, 206f, LINE);               // shank
                c.drawLine(88f, 82f, 168f, 82f, LINE);                 // stock
                R.set(26f, 94f, 230f, 238f);
                c.drawArc(R, 20f, 140f, false, LINE);                  // the curved arms
                FILL.setColor(0xFF2F3A45);
                P.reset();                                             // flukes
                P.moveTo(26f, 170f);
                P.lineTo(66f, 168f);
                P.lineTo(42f, 206f);
                P.close();
                c.drawPath(P, FILL);
                P.reset();
                P.moveTo(230f, 170f);
                P.lineTo(190f, 168f);
                P.lineTo(214f, 206f);
                P.close();
                c.drawPath(P, FILL);
                LINE.setStrokeWidth(15f);
                R.set(104f, 6f, 152f, 54f);
                c.drawOval(R, LINE);                                   // the ring
                LINE.setColor(0xFF5B6B7A);
                LINE.setStrokeWidth(5f);
                c.drawLine(116f, 70f, 116f, 190f, LINE);               // a gleam
                FILL.setColor(0xFFB88B54);                             // rope
                R.set(112f, 54f, 144f, 66f);
                c.drawRoundRect(R, 5f, 5f, FILL);
                LINE.setColor(0xFF4FA35B);
                LINE.setStrokeWidth(8f);
                P.reset();
                P.moveTo(206f, 214f);
                P.quadTo(228f, 190f, 212f, 166f);
                c.drawPath(P, LINE);
                break;
            }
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
        FILL.setStyle(Paint.Style.FILL);
        FILL.setColor(colour);
        LINE.setColor(colour);
        LINE.setStrokeWidth(outer * 0.22f);
        c.drawPath(P, LINE);
        c.drawPath(P, FILL);
    }

    /**
     * Draws one thing.
     * @param c canvas
     * @param kind {@link AfloatLogic#SHELL} .. {@link AfloatLogic#ANCHOR}
     * @param x centre x
     * @param y centre y
     * @param r the radius of its touch area (the picture is a little larger than that)
     * @param tilt rotation in radians
     * @param scale 1 = normal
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

    // ---- sky, waterline ----

    /**
     * Draws the sky above the waterline: an opaque band (so nothing of the sea shows above the water), soft clouds
     * and a sun, and the wave that is the edge of the sea. Draw it before the boat.
     * @param c canvas
     * @param t time in seconds
     */
    static void sky(Canvas c, float t) {
        if (skyPaint == null) {
            skyPaint = new Paint();
            skyPaint.setShader(new LinearGradient(0f, 0f, 0f, AfloatLogic.WATER_Y, 0xFF5DB8E8, 0xFFCDEEFA, Shader.TileMode.CLAMP));
        }
        float y0 = AfloatLogic.WATER_Y;
        P.reset();
        P.moveTo(-10f, -10f);
        P.lineTo(Stage.W + 10f, -10f);
        for (float x = Stage.W + 10f; x >= -10f; x -= 30f) P.lineTo(x, y0 + wave(x, t));
        P.close();
        c.drawPath(P, skyPaint);
        FILL.setStyle(Paint.Style.FILL);
        FILL.setColor(0xFFFFE680);
        c.drawCircle(1720f, 70f, 40f, FILL);
        FILL.setColor(0x44FFE680);
        c.drawCircle(1720f, 70f, 62f, FILL);
        FILL.setColor(0xCCFFFFFF);
        float cx1 = ((t * 9f) % (Stage.W + 500f)) - 250f, cx2 = ((t * 6f + 900f) % (Stage.W + 500f)) - 250f;
        cloud(c, cx1, 52f, 1f);
        cloud(c, cx2, 118f, 0.8f);
    }

    private static void cloud(Canvas c, float x, float y, float s) {
        R.set(x - 70f * s, y - 12f * s, x + 70f * s, y + 18f * s);
        c.drawRoundRect(R, 15f * s, 15f * s, FILL);
        c.drawCircle(x - 18f * s, y - 14f * s, 24f * s, FILL);
        c.drawCircle(x + 20f * s, y - 20f * s, 30f * s, FILL);
    }

    private static float wave(float x, float t) {
        return (float) Math.sin(t * 1.6f + x * 0.012f) * 5f + (float) Math.sin(t * 2.3f + x * 0.03f) * 2.5f;
    }

    /**
     * Draws the front of the waves over the foot of the boat, so it sits in the water: a glassy band and white
     * foam. Draw it after the boat.
     * @param c canvas
     * @param t time in seconds
     */
    static void waterFront(Canvas c, float t) {
        float y0 = AfloatLogic.WATER_Y;
        P.reset();
        P.moveTo(-10f, y0 + 24f);
        for (float x = -10f; x <= Stage.W + 10f; x += 30f) P.lineTo(x, y0 + wave(x, t) + 2f);
        P.lineTo(Stage.W + 10f, y0 + 24f);
        P.close();
        FILL.setStyle(Paint.Style.FILL);
        FILL.setColor(0x992A93B8);
        c.drawPath(P, FILL);
        LINE.setColor(0xFFFFFFFF);
        LINE.setAlpha(230);
        LINE.setStrokeWidth(6f);
        P.reset();
        for (float x = -10f; x <= Stage.W + 10f; x += 30f) {
            float y = y0 + wave(x, t);
            if (x < 0f) P.moveTo(x, y); else P.lineTo(x, y);
        }
        c.drawPath(P, LINE);
        LINE.setAlpha(110);
        LINE.setStrokeWidth(4f);
        P.reset();
        for (float x = -10f; x <= Stage.W + 10f; x += 30f) {
            float y = y0 + 16f + wave(x + 60f, t * 1.2f);
            if (x < 0f) P.moveTo(x, y); else P.lineTo(x, y);
        }
        c.drawPath(P, LINE);
        LINE.setAlpha(255);
    }

    // ---- the boat and its crew ----

    /**
     * Draws the little boat and its crew member on the waterline.
     * @param c canvas
     * @param x boat middle
     * @param dir +1 faces right, -1 left
     * @param phase {@link AfloatLogic#IDLE} .. {@link AfloatLogic#RECOVER}
     * @param pt seconds in that phase
     * @param kind what the crew holds (shown in MOVE and WINDUP)
     * @param t time in seconds
     */
    static void boat(Canvas c, float x, int dir, int phase, float pt, int kind, float t) {
        float bob = (float) Math.sin(t * 2.1f) * (phase == AfloatLogic.MOVE ? 5f : 3f);
        float tilt = (float) Math.sin(t * 1.7f) * 1.8f;
        float k = Math.max(0f, Math.min(1f, pt / AfloatLogic.WINDUP_T));
        if (phase == AfloatLogic.MOVE) tilt -= 3f;                              // leans into the sail
        if (phase == AfloatLogic.WINDUP) tilt += k < 0.4f ? 3.5f * (k / 0.4f) : 3.5f - 8f * ((k - 0.4f) / 0.6f);
        if (phase == AfloatLogic.RECOVER) tilt += -4.5f * Math.max(0f, 1f - pt / AfloatLogic.RECOVER_T);
        c.save();
        c.translate(x, AfloatLogic.WATER_Y + bob);
        c.scale(dir * BOAT_SCALE, BOAT_SCALE);
        c.rotate(tilt);
        FILL.setStyle(Paint.Style.FILL);
        hull(c, t);
        crew(c, phase, pt, kind, t);
        c.restore();
        if (phase == AfloatLogic.MOVE) {                                       // a wake of foam behind the stern
            LINE.setColor(0xFFFFFFFF);
            LINE.setStrokeWidth(5f);
            for (int i = 0; i < 3; i++) {
                float a = 1f - i / 3f;
                LINE.setAlpha((int) (200 * a));
                float wx = x - dir * (100f + i * 38f), wy = AfloatLogic.WATER_Y + 6f + i * 3f;
                R.set(wx - 26f, wy - 5f, wx + 26f, wy + 5f);
                c.drawOval(R, LINE);
            }
            LINE.setAlpha(255);
        }
    }

    private static void hull(Canvas c, float t) {
        // rigging lines behind everything
        LINE.setColor(0xFF6B5B4B);
        LINE.setStrokeWidth(2.5f);
        c.drawLine(-25f, -142f, 132f, -52f, LINE);
        c.drawLine(-25f, -142f, -118f, -52f, LINE);
        // the mast
        FILL.setColor(0xFF9B6B43);
        R.set(-30f, -148f, -20f, -50f);
        c.drawRoundRect(R, 4f, 4f, FILL);
        FILL.setColor(0xFF7A5232);
        c.drawCircle(-25f, -148f, 7f, FILL);
        // the flag, waving
        FILL.setColor(0xFFF26B6B);
        P.reset();
        P.moveTo(-25f, -142f);
        float w1 = (float) Math.sin(t * 6f) * 5f, w2 = (float) Math.sin(t * 6f + 1.4f) * 5f;
        P.quadTo(-48f, -148f + w1, -72f, -142f + w2);
        P.lineTo(-66f, -132f + w2);
        P.quadTo(-48f, -136f + w1, -25f, -128f);
        P.close();
        c.drawPath(P, FILL);
        FILL.setColor(0xFFFFFFFF);
        c.drawCircle(-46f, -137f + w1 * 0.7f, 3f, FILL);
        // the cabin at the stern
        FILL.setColor(0xFFF5EBD8);
        R.set(-118f, -104f, -52f, -48f);
        c.drawRect(R, FILL);
        FILL.setColor(0xFFE0D2B6);
        R.set(-118f, -62f, -52f, -48f);
        c.drawRect(R, FILL);
        FILL.setColor(0xFF3C6E8F);                                              // roof
        R.set(-126f, -116f, -44f, -102f);
        c.drawRoundRect(R, 5f, 5f, FILL);
        for (int i = 0; i < 2; i++) {                                           // windows
            float wx = -100f + i * 30f;
            FILL.setColor(0xFFFFFFFF);
            c.drawCircle(wx, -84f, 13f, FILL);
            FILL.setColor(0xFF8FD3EA);
            c.drawCircle(wx, -84f, 9.5f, FILL);
            FILL.setColor(0x88FFFFFF);
            c.drawCircle(wx - 3f, -87f, 3.5f, FILL);
        }
        FILL.setColor(0xFF6B5B4B);                                              // chimney
        R.set(-96f, -130f, -82f, -116f);
        c.drawRect(R, FILL);
        FILL.setColor(0xFFE8594F);
        R.set(-96f, -134f, -82f, -128f);
        c.drawRect(R, FILL);
        float sm = (t * 0.8f) % 1f;                                             // a little puff of smoke
        FILL.setColor(0x66FFFFFF);
        c.drawCircle(-86f + sm * 14f, -142f - sm * 22f, 5f + sm * 6f, FILL);
        // the hull
        FILL.setColor(0xFFE8594F);
        P.reset();
        P.moveTo(-128f, -50f);
        P.lineTo(140f, -50f);
        P.quadTo(128f, 6f, 70f, 16f);
        P.lineTo(-84f, 16f);
        P.quadTo(-128f, 6f, -128f, -50f);
        P.close();
        c.drawPath(P, FILL);
        FILL.setColor(0xFFFFFFFF);                                              // the white stripe
        R.set(-126f, -40f, 136f, -28f);
        c.drawRect(R, FILL);
        LINE.setColor(0xFFC7433B);                                              // planks
        LINE.setStrokeWidth(3f);
        c.drawLine(-120f, -14f, 128f, -14f, LINE);
        c.drawLine(-110f, 0f, 108f, 0f, LINE);
        FILL.setColor(0xFFC7433B);                                              // rivets
        for (int i = 0; i < 12; i++) c.drawCircle(-100f + i * 20f, -21f, 2.6f, FILL);
        FILL.setColor(0xFF9B2F29);                                              // the rail
        R.set(-132f, -56f, 144f, -48f);
        c.drawRoundRect(R, 4f, 4f, FILL);
        FILL.setColor(0xFFFFD04D);                                              // a bow lantern
        c.drawCircle(136f, -62f, 7f, FILL);
        FILL.setColor(0x55FFD04D);
        c.drawCircle(136f, -62f, 12f, FILL);
        // lifebuoy on the cabin wall
        LINE.setColor(0xFFFFFFFF);
        LINE.setStrokeWidth(9f);
        c.drawCircle(-18f, -38f, 14f, LINE);
        LINE.setColor(0xFFE8594F);
        for (int i = 0; i < 4; i++) {
            R.set(-32f, -52f, -4f, -24f);
            c.drawArc(R, i * 90f + 10f, 40f, false, LINE);
        }
    }

    /** The sailor: legs, coat, head with a cap, a free arm for balance and the tossing arm. */
    private static void crew(Canvas c, int phase, float pt, int kind, float t) {
        float k = Math.max(0f, Math.min(1f, pt / AfloatLogic.WINDUP_T));
        float squat = 0f, arm = 28f + 12f * (float) Math.sin(t * 2f), arm2 = 14f - 10f * (float) Math.sin(t * 2f);
        boolean holds = false;
        boolean open = false;
        if (phase == AfloatLogic.MOVE) {
            arm = 62f;
            arm2 = 40f;
            holds = true;
        } else if (phase == AfloatLogic.WINDUP) {
            holds = true;
            if (k < 0.4f) {                                                    // crouch, the thing swings down and back
                float a = Ease.inOutCubic(k / 0.4f);
                squat = 9f * a;
                arm = 62f + (15f - 62f) * a;
                arm2 = 40f + (-10f - 40f) * a;
            } else {                                                           // heave it up and forward
                float a = Ease.outCubic((k - 0.4f) / 0.6f);
                squat = 9f * (1f - a) - 3f * a;
                arm = 15f + (150f - 15f) * a;
                arm2 = -10f + (95f + 10f) * a;
                open = true;
            }
        } else if (phase == AfloatLogic.RECOVER) {
            float a = Math.min(1f, pt / AfloatLogic.RECOVER_T);
            arm = a < 0.4f ? 150f + 25f * (a / 0.4f) : 175f - 150f * Ease.inOutCubic((a - 0.4f) / 0.6f);
            arm2 = 95f - 80f * a;
            squat = -3f * (1f - a);
            open = a < 0.6f;
        }
        float base = -50f;
        float sx = 62f, sy = base - 60f + squat;                               // the shoulder
        // legs and boots
        FILL.setColor(0xFF3B4A6B);
        R.set(sx - 16f, base - 28f + squat, sx - 4f, base);
        c.drawRect(R, FILL);
        R.set(sx + 4f, base - 28f + squat, sx + 16f, base);
        c.drawRect(R, FILL);
        FILL.setColor(0xFF2A2F3A);
        R.set(sx - 20f, base - 8f, sx - 2f, base);
        c.drawRoundRect(R, 4f, 4f, FILL);
        R.set(sx + 2f, base - 8f, sx + 24f, base);
        c.drawRoundRect(R, 4f, 4f, FILL);
        // the arm at the back (darker)
        armAt(c, sx - 6f, sy + 8f, arm2, 0xFFD9A400, false);
        // the coat
        FILL.setColor(0xFFFFC21A);
        R.set(sx - 20f, sy - 6f, sx + 20f, base - 24f + squat);
        c.drawRoundRect(R, 12f, 12f, FILL);
        FILL.setColor(0xFFE5A800);
        R.set(sx - 20f, sy + 20f, sx + 20f, sy + 25f);
        c.drawRect(R, FILL);
        FILL.setColor(0xFF3B4A6B);
        c.drawCircle(sx, sy + 8f, 3f, FILL);
        c.drawCircle(sx, sy + 20f, 3f, FILL);
        // the head
        float hy = sy - 28f;
        FILL.setColor(0xFFF2C29B);
        c.drawCircle(sx, hy, 21f, FILL);
        FILL.setColor(0xFFF5B08A);
        c.drawCircle(sx + 11f, hy + 6f, 5f, FILL);                             // a cheek
        FILL.setColor(0xFF2F3A45);
        c.drawCircle(sx + 8f, hy - 3f, 3f, FILL);
        c.drawCircle(sx - 5f, hy - 3f, 3f, FILL);
        LINE.setColor(0xFF2F3A45);
        LINE.setStrokeWidth(3f);
        if (phase == AfloatLogic.WINDUP && k >= 0.4f) {                        // "hup!"
            FILL.setColor(0xFF9B2F29);
            R.set(sx - 4f, hy + 6f, sx + 10f, hy + 16f);
            c.drawOval(R, FILL);
        } else {
            R.set(sx - 6f, hy + 3f, sx + 10f, hy + 15f);
            c.drawArc(R, 20f, 140f, false, LINE);
        }
        FILL.setColor(0xFFFFFFFF);                                             // the sailor cap
        R.set(sx - 24f, hy - 20f, sx + 24f, hy - 5f);
        c.drawRoundRect(R, 8f, 8f, FILL);
        R.set(sx - 18f, hy - 36f, sx + 18f, hy - 14f);
        c.drawRoundRect(R, 12f, 12f, FILL);
        FILL.setColor(0xFF3C6E8F);
        R.set(sx - 24f, hy - 9f, sx + 24f, hy - 5f);
        c.drawRect(R, FILL);
        // the tossing arm and what it holds
        float[] hand = armAt(c, sx + 4f, sy + 8f, arm, 0xFFFFC21A, open);
        if (holds) {
            float r = AfloatLogic.RADIUS[kind] * 0.55f;
            drawObject(c, kind, hand[0] + 8f, hand[1] - r * 0.55f, r, 0.2f * (float) Math.sin(t * 5f), 1f);
        }
        // the hand drawn over the held thing
        FILL.setColor(0xFFF2C29B);
        c.drawCircle(hand[0], hand[1], 8f, FILL);
    }

    private static final float[] HAND = new float[2];

    /** Draws an arm from a shoulder at an angle from straight down (positive swings forward and up); returns the hand. */
    private static float[] armAt(Canvas c, float sx, float sy, float deg, int colour, boolean open) {
        double a = Math.toRadians(deg);
        float ex = sx + (float) Math.sin(a) * 28f, ey = sy + (float) Math.cos(a) * 28f;
        float bend = open ? 0.9f : 0.75f;
        double a2 = Math.toRadians(deg * bend + 18f);
        float hx = ex + (float) Math.sin(a2) * 26f, hy = ey + (float) Math.cos(a2) * 26f;
        LINE.setColor(colour);
        LINE.setStrokeWidth(15f);
        c.drawLine(sx, sy, ex, ey, LINE);
        c.drawLine(ex, ey, hx, hy, LINE);
        HAND[0] = hx;
        HAND[1] = hy;
        return HAND;
    }

    // ---- the crab ----

    /**
     * Draws a crab on the sea floor.
     * @param c canvas
     * @param x middle
     * @param by y of the sand under its feet
     * @param dir +1 pushing right, -1 left
     * @param state {@link AfloatLogic#WAIT} .. {@link AfloatLogic#LEAVE}
     * @param t time in seconds
     */
    static void crab(Canvas c, float x, float by, float dir, int state, float t) {
        float walk = state == AfloatLogic.PUSH ? t * 9f : (state == AfloatLogic.WAIT ? t * 3f : t * 16f);
        c.save();
        c.translate(x, by);
        FILL.setStyle(Paint.Style.FILL);
        FILL.setColor(0x33000000);                                              // a shadow on the sand
        R.set(-70f, -6f, 70f, 8f);
        c.drawOval(R, FILL);
        // legs: three on each side, two parts each, scuttling
        LINE.setColor(0xFFC73F2B);
        LINE.setStrokeWidth(8f);
        for (int side = -1; side <= 1; side += 2) {
            for (int i = 0; i < 3; i++) {
                float ph = walk + i * 2.1f + (side > 0 ? 3.14f : 0f);
                float lift = (float) Math.max(0.0, Math.sin(ph)) * 9f;
                float kx = side * (62f + i * 6f), ky = -30f - i * 4f - lift * 0.6f;
                float fx = side * (78f + i * 10f + (float) Math.cos(ph) * 5f), fy = -lift;
                c.drawLine(side * 38f, -22f - i * 6f, kx, ky, LINE);
                c.drawLine(kx, ky, fx, fy, LINE);
            }
        }
        // claws: waving while it walks, forward and low when it pushes
        for (int side = -1; side <= 1; side += 2) {
            float ax, ay, cl;
            if (state == AfloatLogic.PUSH) {
                ax = dir * (50f + 22f) + side * 4f;
                ay = -34f - (side > 0 ? 0f : 10f);
                cl = dir;
            } else {
                float wv = (float) Math.sin(t * 5f + side) * 8f;
                ax = side * 66f;
                ay = -78f + wv;
                cl = side;
            }
            LINE.setColor(0xFFC73F2B);
            LINE.setStrokeWidth(10f);
            c.drawLine(side * 36f, -40f, (side * 36f + ax) / 2f + side * 8f, (-40f + ay) / 2f - 10f, LINE);
            c.drawLine((side * 36f + ax) / 2f + side * 8f, (-40f + ay) / 2f - 10f, ax, ay, LINE);
            FILL.setColor(0xFFE5533D);
            c.drawCircle(ax, ay, 15f, FILL);
            FILL.setColor(0xFF2B6E8A);                                          // the pincer gap
            P.reset();
            P.moveTo(ax + cl * 3f, ay - 3f);
            P.lineTo(ax + cl * 20f, ay - 11f);
            P.lineTo(ax + cl * 20f, ay + 1f);
            P.close();
            c.drawPath(P, FILL);
            FILL.setColor(0xFFE5533D);
            c.drawCircle(ax + cl * 14f, ay - 10f, 7f, FILL);
        }
        // the shell
        FILL.setColor(0xFFC73F2B);
        R.set(-56f, -66f, 56f, -4f);
        c.drawOval(R, FILL);
        FILL.setColor(0xFFE5533D);
        R.set(-50f, -66f, 50f, -16f);
        c.drawOval(R, FILL);
        FILL.setColor(0xFFF28A73);
        R.set(-30f, -62f, 8f, -50f);
        c.drawOval(R, FILL);
        FILL.setColor(0xFFC73F2B);
        c.drawCircle(-20f, -34f, 5f, FILL);
        c.drawCircle(18f, -30f, 6f, FILL);
        c.drawCircle(0f, -44f, 4f, FILL);
        // eyes on stalks
        for (int side = -1; side <= 1; side += 2) {
            LINE.setColor(0xFFC73F2B);
            LINE.setStrokeWidth(6f);
            float ey = -84f + (float) Math.sin(t * 3f + side) * 2f;
            c.drawLine(side * 14f, -60f, side * 16f, ey, LINE);
            FILL.setColor(0xFFFFFFFF);
            c.drawCircle(side * 16f, ey, 11f, FILL);
            FILL.setColor(0xFF2F3A45);
            c.drawCircle(side * 16f + (state == AfloatLogic.PUSH ? dir * 4f : 0f), ey + 1f, 5.5f, FILL);
        }
        // a determined little mouth
        LINE.setColor(0xFF8F2A1D);
        LINE.setStrokeWidth(3f);
        R.set(-12f, -42f, 12f, -26f);
        c.drawArc(R, state == AfloatLogic.PUSH ? 200f : 20f, 140f, false, LINE);
        c.restore();
    }

    // ---- the whirlpool ----

    /**
     * Draws the whirlpool: a dark sinkhole in the middle, turning spiral arms, and bubbles spiralling in.
     * @param c canvas
     * @param x centre x
     * @param y centre y
     * @param age seconds since it opened
     * @param life seconds it stays
     * @param closeT seconds it has been closing (0 when open)
     * @param state 1 open, 2 closing
     * @param t time in seconds
     */
    static void whirl(Canvas c, float x, float y, float age, float life, float closeT, int state, float t) {
        float open = Ease.outCubic(Math.min(1f, age / 0.5f));
        float a = 1f;
        float spin = t * 2.4f;
        if (state == 2) {
            float k = Math.min(1f, closeT / AfloatLogic.WHIRL_CLOSE);
            open = 1f - Ease.inOutCubic(k);
            spin += k * 10f;
            a = 1f - k * 0.6f;
        } else if (life - age < 1.5f) {
            a = (((int) ((life - age) * 8f)) % 2 == 0) ? 1f : 0.5f;              // blinks before it goes
        }
        if (open <= 0.01f) return;
        if (corePaint == null) {
            corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            corePaint.setShader(new RadialGradient(0f, 0f, 100f, new int[]{0xFF04202F, 0xEE0B3D5A, 0x000B3D5A},
                    new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            glowPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            glowPaint.setShader(new RadialGradient(0f, 0f, AfloatLogic.WHIRL_PULL_R, new int[]{0x00BDEBFF, 0x22BDEBFF, 0x55BDEBFF},
                    new float[]{0f, 0.7f, 1f}, Shader.TileMode.CLAMP));
        }
        c.save();
        c.translate(x, y);
        c.scale(open, open);
        // the faint field that shows how far it pulls
        glowPaint.setAlpha((int) (255 * a * 0.7f));
        c.drawCircle(0f, 0f, AfloatLogic.WHIRL_PULL_R * (0.97f + 0.03f * (float) Math.sin(t * 3f)), glowPaint);
        // the spiral arms
        for (int arm = 0; arm < 5; arm++) {
            P.reset();
            for (int i = 0; i <= 16; i++) {
                float f = i / 16f;
                float rad = 22f + 168f * f;
                float ang = spin - f * 2.6f + arm * PI2 / 5f;
                float px = (float) Math.cos(ang) * rad, py = (float) Math.sin(ang) * rad * 0.82f;
                if (i == 0) P.moveTo(px, py); else P.lineTo(px, py);
            }
            LINE.setColor(arm % 2 == 0 ? 0xFFFFFFFF : 0xFF9FE4FF);
            LINE.setAlpha((int) (150 * a));
            LINE.setStrokeWidth(20f);
            c.drawPath(P, LINE);
            LINE.setAlpha((int) (220 * a));
            LINE.setStrokeWidth(6f);
            c.drawPath(P, LINE);
        }
        // the dark sinkhole
        corePaint.setAlpha((int) (255 * a));
        c.save();
        c.scale(1f, 0.82f);
        c.drawCircle(0f, 0f, 100f, corePaint);
        c.restore();
        LINE.setColor(0xFF8FD3EA);
        LINE.setAlpha((int) (170 * a));
        LINE.setStrokeWidth(4f);
        for (int i = 0; i < 3; i++) {
            float rr = 34f + i * 22f;
            R.set(-rr, -rr * 0.82f, rr, rr * 0.82f);
            c.drawArc(R, (spin * 57.3f * (i % 2 == 0 ? 1.6f : -1.2f)) + i * 70f, 110f, false, LINE);
        }
        // bubbles spiralling in
        FILL.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 12; i++) {
            float f = ((t * 0.45f + i / 12f) % 1f);
            float rad = 175f - 150f * f;
            float ang = spin * 1.3f + i * 0.9f + f * 4f;
            FILL.setColor(0xFFFFFFFF);
            FILL.setAlpha((int) (200 * a * (1f - f * 0.5f)));
            c.drawCircle((float) Math.cos(ang) * rad, (float) Math.sin(ang) * rad * 0.82f, 8f - 4f * f, FILL);
        }
        FILL.setAlpha(255);
        LINE.setAlpha(255);
        c.restore();
    }

    // ---- splash ----

    /**
     * Draws a splash at the waterline: widening ripples and drops that fly up and fall back.
     * @param c canvas
     * @param x centre x
     * @param k 0 (start) .. 1 (gone)
     */
    static void splash(Canvas c, float x, float k) {
        float y = AfloatLogic.WATER_Y;
        float a = 1f - k;
        LINE.setColor(0xFFFFFFFF);
        LINE.setAlpha((int) (200 * a));
        LINE.setStrokeWidth(8f);
        for (int i = 0; i < 2; i++) {
            float w = 50f + 220f * (k * (1f - 0.3f * i));
            R.set(x - w, y - w * 0.16f + 14f, x + w, y + w * 0.16f + 14f);
            c.drawOval(R, LINE);
        }
        LINE.setAlpha(255);
        FILL.setStyle(Paint.Style.FILL);
        FILL.setColor(0xFFFFFFFF);
        FILL.setAlpha((int) (230 * a));
        for (int i = 0; i < 11; i++) {
            float dir = (i - 5f) / 5f;
            float dx = dir * 190f * k;
            float dy = -(1f - Math.abs(dir) * 0.45f) * 330f * k * (1f - k) * 2f + 40f * k * k;
            c.drawCircle(x + dx, y + dy, 14f - 7f * k, FILL);
        }
        // a column of water at the start
        if (k < 0.35f) {
            float h = 120f * (float) Math.sin(k / 0.35f * Math.PI);
            R.set(x - 24f, y - h, x + 24f, y + 10f);
            FILL.setAlpha((int) (200 * a));
            c.drawRoundRect(R, 22f, 22f, FILL);
        }
        FILL.setAlpha(255);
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

    /** The tile picture while the tile is highlighted: the anchor sinks, the whirlpool turns, the fish swims. */
    public static final TileMenu.LiveIcon LIVE = (c, cx, cy, size, hover, time) -> coverAt(c, cx, cy, size, time);

    private static void coverAt(Canvas c, float cx, float cy, float s, float t) {
        float x0 = cx - s / 2f, y0 = cy - s / 2f;
        FILL.setStyle(Paint.Style.FILL);
        FILL.setColor(0xFF2A93B8);
        R.set(x0 + s * 0.04f, y0 + s * 0.10f, x0 + s * 0.96f, y0 + s * 0.94f);
        c.drawRoundRect(R, s * 0.12f, s * 0.12f, FILL);
        // the sky and a little boat on the waterline
        FILL.setColor(0xFF9ADCF0);
        R.set(x0 + s * 0.04f, y0 + s * 0.10f, x0 + s * 0.96f, y0 + s * 0.30f);
        c.drawRoundRect(R, s * 0.07f, s * 0.07f, FILL);
        FILL.setColor(0xFF2A93B8);
        R.set(x0 + s * 0.04f, y0 + s * 0.27f, x0 + s * 0.96f, y0 + s * 0.40f);
        c.drawRect(R, FILL);
        float bx = x0 + s * 0.30f, by = y0 + s * 0.28f + 0.01f * s * (float) Math.sin(t * 2f);
        FILL.setColor(0xFFE8594F);
        P.reset();
        P.moveTo(bx - s * 0.12f, by - s * 0.05f);
        P.lineTo(bx + s * 0.13f, by - s * 0.05f);
        P.quadTo(bx + s * 0.11f, by + s * 0.02f, bx + s * 0.06f, by + s * 0.03f);
        P.lineTo(bx - s * 0.07f, by + s * 0.03f);
        P.quadTo(bx - s * 0.12f, by + s * 0.02f, bx - s * 0.12f, by - s * 0.05f);
        P.close();
        c.drawPath(P, FILL);
        FILL.setColor(0xFFF5EBD8);
        R.set(bx - s * 0.11f, by - s * 0.10f, bx - s * 0.04f, by - s * 0.05f);
        c.drawRect(R, FILL);
        FILL.setColor(0xFF9B6B43);
        R.set(bx + s * 0.0f, by - s * 0.15f, bx + s * 0.012f, by - s * 0.05f);
        c.drawRect(R, FILL);
        FILL.setColor(0xFFFFC21A);
        c.drawCircle(bx + s * 0.07f, by - s * 0.085f, s * 0.025f, FILL);
        // the sand
        FILL.setColor(0xFFE9D3A0);
        R.set(x0 + s * 0.04f, y0 + s * 0.82f, x0 + s * 0.96f, y0 + s * 0.94f);
        c.drawRoundRect(R, s * 0.07f, s * 0.07f, FILL);
        // a whirlpool on the right
        float wx = x0 + s * 0.72f, wy = y0 + s * 0.58f;
        FILL.setColor(0xFF0B3D5A);
        R.set(wx - s * 0.13f, wy - s * 0.10f, wx + s * 0.13f, wy + s * 0.10f);
        c.drawOval(R, FILL);
        LINE.setColor(0xFFFFFFFF);
        LINE.setStrokeWidth(Math.max(3f, s * 0.025f));
        for (int i = 0; i < 3; i++) {
            float rr = s * (0.08f + 0.04f * i);
            R.set(wx - rr, wy - rr * 0.78f, wx + rr, wy + rr * 0.78f);
            c.drawArc(R, t * 90f * (i % 2 == 0 ? 1f : -1f) + i * 120f, 120f, false, LINE);
        }
        // the anchor sinking, and the fish below
        float sink = 0.5f + 0.5f * (float) Math.sin(t * 1.3f);
        drawObject(c, AfloatLogic.ANCHOR, x0 + s * 0.30f, y0 + s * (0.46f + 0.18f * sink), s * 0.14f, 0.15f * (float) Math.sin(t * 1.6f), 1f);
        float fx = x0 + s * (0.28f + 0.34f * (0.5f + 0.5f * (float) Math.sin(t * 1.2f)));
        BubbleArt.drawFish(c, fx, y0 + s * 0.74f, Math.cos(t * 1.2f) >= 0, 0xFF29B6F6, BubbleArt.FIN_NEUTRAL, t, s / 330f);
    }
}
