package com.wiggleplay.app.games.fishing.fish;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import com.wiggleplay.app.games.fishing.logic.Species;

/**
 * A side-on portrait of a species drawn with Canvas paths: for the chart bubbles, the catch card and the Fish Book. The body ratio differs
 * per species (carp deep, pike long) and each has its own mark (perch stripes, brook trout spots, rainbow pink band, pike long snout,
 * walleye big eye). Size 256 x 128 when made with {@link #render}.
 */
public final class FishCard {
    /** Bitmap size. */
    public static final int W = 256, H = 128;

    private static final int[] BACK = {0xFF6E8B3D, 0xFF4F6B3A, 0xFF7A8F6A, 0xFF6B6A3C, 0xFF8A7B3C, 0xFF8C6B2E, 0xFF55657A, 0xFF4E6B3A};
    private static final int[] BELLY = {0xFFE8DC8C, 0xFFE7A04A, 0xFFE9E4DA, 0xFFE4DFB5, 0xFFEAE0B0, 0xFFE9D79A, 0xFFD9DDE0, 0xFFEDE9D0};
    /** Body length as a share of the picture width, and body depth as a share of the length. */
    private static final float[] LEN = {0.62f, 0.68f, 0.72f, 0.66f, 0.74f, 0.70f, 0.80f, 0.84f};
    private static final float[] DEPTH = {0.34f, 0.26f, 0.26f, 0.32f, 0.24f, 0.38f, 0.28f, 0.17f};

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path body = new Path(), tail = new Path(), fin = new Path();
    private final RectF r = new RectF();

    public FishCard() {
        line.setStyle(Paint.Style.STROKE);
        line.setColor(0xFF3A2A1A);
        line.setStrokeJoin(Paint.Join.ROUND);
    }

    /**
     * Makes the portrait.
     * @param s species
     * @return a new 256 x 128 bitmap with a clear background
     */
    public Bitmap render(Species s) {
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        draw(new Canvas(b), s, 0f, 0f, W, H);
        return b;
    }

    /**
     * Draws the portrait into a rectangle (the fish faces right with the sprite, left with the drawn fallback).
     * @param c canvas
     * @param s species
     * @param x left
     * @param y top
     * @param w width
     * @param h height
     */
    public void draw(Canvas c, Species s, float x, float y, float w, float h) {
        Bitmap sprite = FishIcons.get(s);
        if (sprite != null) {
            float k = Math.min(w / sprite.getWidth(), h / sprite.getHeight());
            float dw = sprite.getWidth() * k, dh = sprite.getHeight() * k;
            r.set(x + (w - dw) / 2f, y + (h - dh) / 2f, x + (w + dw) / 2f, y + (h + dh) / 2f);
            fill.setAlpha(255);
            fill.setFilterBitmap(true);
            c.drawBitmap(sprite, null, r, fill);
            return;
        }
        int i = s.ordinal();
        float len = w * LEN[i], dep = len * DEPTH[i];
        float cx = x + w * 0.5f - len * 0.04f, cy = y + h * 0.5f;
        float nose = cx - len * 0.5f, tailX = cx + len * 0.5f, top = cy - dep * 0.5f, bot = cy + dep * 0.5f;
        line.setStrokeWidth(Math.max(2f, h * 0.025f));

        // tail
        tail.reset();
        tail.moveTo(tailX - len * 0.04f, cy);
        tail.lineTo(tailX + len * 0.16f, cy - dep * 0.55f);
        tail.lineTo(tailX + len * 0.11f, cy);
        tail.lineTo(tailX + len * 0.16f, cy + dep * 0.55f);
        tail.close();
        fill.setColor(shade(BACK[i], 0.9f));
        c.drawPath(tail, fill);
        c.drawPath(tail, line);

        // back fin(s)
        fin.reset();
        fin.moveTo(cx - len * 0.12f, top + dep * 0.06f);
        fin.lineTo(cx - len * 0.02f, top - dep * (i == 0 ? 0.40f : 0.28f));
        fin.lineTo(cx + len * 0.16f, top + dep * 0.1f);
        fin.close();
        fill.setColor(shade(BACK[i], 0.85f));
        c.drawPath(fin, fill);
        c.drawPath(fin, line);

        // body: the back colour with a lighter belly
        body.reset();
        float snout = i == 7 ? len * 0.06f : 0f;
        body.moveTo(nose - snout, cy + dep * (i == 7 ? 0.02f : 0.08f));
        body.cubicTo(nose + len * 0.08f, top - dep * 0.1f, cx + len * 0.2f, top, tailX - len * 0.04f, cy - dep * 0.1f);
        body.lineTo(tailX - len * 0.04f, cy + dep * 0.1f);
        body.cubicTo(cx + len * 0.2f, bot, nose + len * 0.1f, bot + dep * 0.05f, nose - snout, cy + dep * (i == 7 ? 0.12f : 0.08f));
        body.close();
        c.save();
        c.clipPath(body);
        fill.setColor(BACK[i]);
        c.drawRect(x, y, x + w, cy + dep * 0.08f, fill);
        fill.setColor(BELLY[i]);
        c.drawRect(x, cy + dep * 0.08f, x + w, y + h, fill);
        marks(c, s, nose, cx, tailX, cy, dep);
        c.restore();
        c.drawPath(body, line);

        // belly fin
        fin.reset();
        fin.moveTo(cx - len * 0.18f, bot - dep * 0.05f);
        fin.lineTo(cx - len * 0.24f, bot + dep * 0.28f);
        fin.lineTo(cx - len * 0.08f, bot - dep * 0.02f);
        fin.close();
        fill.setColor(i == 0 || i == 1 ? 0xFFE0703A : shade(BELLY[i], 0.85f));
        c.drawPath(fin, fill);
        c.drawPath(fin, line);

        // eye
        float er = (i == 4 ? 0.1f : 0.065f) * dep * 1.9f;
        float ex = nose + len * 0.09f, ey = cy - dep * 0.12f;
        fill.setColor(i == 4 ? 0xFFE8E4B0 : 0xFFFFFFFF);
        c.drawCircle(ex, ey, er, fill);
        c.drawCircle(ex, ey, er, line);
        fill.setColor(0xFF1A1A1A);
        c.drawCircle(ex, ey, er * 0.5f, fill);
    }

    private void marks(Canvas c, Species s, float nose, float cx, float tailX, float cy, float dep) {
        float len = tailX - nose;
        switch (s) {
            case YELLOW_PERCH:
                fill.setColor(0xFF3C4A22);
                for (int k = 0; k < 6; k++) {
                    float bx = nose + len * (0.28f + 0.1f * k);
                    r.set(bx, cy - dep * 0.7f, bx + len * 0.045f, cy + dep * 0.3f);
                    c.drawRect(r, fill);
                }
                break;
            case BROOK_TROUT:
                fill.setColor(0xFFF2E27A);
                for (int k = 0; k < 9; k++) c.drawCircle(nose + len * (0.25f + 0.07f * k), cy - dep * (0.28f - 0.12f * (k % 3)), dep * 0.05f, fill);
                fill.setColor(0xFFD84A3A);
                for (int k = 0; k < 4; k++) c.drawCircle(nose + len * (0.35f + 0.12f * k), cy + dep * 0.0f, dep * 0.05f, fill);
                break;
            case RAINBOW_TROUT:
                fill.setColor(0xFFE07A9A);
                r.set(nose + len * 0.2f, cy - dep * 0.06f, tailX - len * 0.04f, cy + dep * 0.12f);
                c.drawRect(r, fill);
                fill.setColor(0xFF2F3A2A);
                for (int k = 0; k < 8; k++) c.drawCircle(nose + len * (0.3f + 0.07f * k), cy - dep * (0.3f - 0.1f * (k % 3)), dep * 0.03f, fill);
                break;
            case SMALLMOUTH_BASS:
                fill.setColor(0xFF4A4A22);
                for (int k = 0; k < 5; k++) {
                    float by = cy - dep * 0.3f + dep * 0.16f * k;
                    r.set(nose + len * 0.25f, by, tailX - len * 0.06f, by + dep * 0.045f);
                    c.drawRect(r, fill);
                }
                break;
            case WALLEYE:
                fill.setColor(0xFF6A5A22);
                for (int k = 0; k < 5; k++) c.drawCircle(nose + len * (0.3f + 0.12f * k), cy - dep * 0.3f, dep * 0.14f, fill);
                break;
            case COMMON_CARP:
                fill.setColor(0x55A06A20);
                for (int k = 0; k < 6; k++) for (int j = 0; j < 3; j++) c.drawCircle(nose + len * (0.2f + 0.1f * k), cy - dep * (0.3f - 0.22f * j), dep * 0.08f, fill);
                break;
            case LAKE_TROUT:
                fill.setColor(0xFFC8D0D2);
                for (int k = 0; k < 14; k++) c.drawCircle(nose + len * (0.2f + 0.05f * k), cy - dep * (0.32f - 0.14f * (k % 4)), dep * 0.04f, fill);
                break;
            default:
                fill.setColor(0xFFE4E0A0);
                for (int k = 0; k < 10; k++) c.drawRect(nose + len * (0.2f + 0.06f * k), cy - dep * 0.3f, nose + len * (0.2f + 0.06f * k) + dep * 0.12f, cy - dep * 0.18f, fill);
                break;
        }
    }

    private static int shade(int c, float k) {
        int r = (int) (((c >> 16) & 255) * k), g = (int) (((c >> 8) & 255) * k), b = (int) ((c & 255) * k);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
