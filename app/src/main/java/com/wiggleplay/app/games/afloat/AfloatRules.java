package com.wiggleplay.app.games.afloat;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import com.wiggleplay.app.core.Ease;
import com.wiggleplay.app.core.Stage;
import com.wiggleplay.app.games.bubbles.BubbleArt;
import com.wiggleplay.app.games.common.Hud;
import com.wiggleplay.app.ui.Theme;

/**
 * The "how to play" pictures of Keepy Uppy, readable without words: a fish pushes the sinking toy up, a toy that
 * reaches the light splashes and is worth 10, a toy floating through a glowing ring is worth 5, and (Medium and Hard)
 * the blue fish (left hand) and the red fish (right hand) take turns to build a combo. Three or four animated
 * panels. No allocation per frame.
 */
final class AfloatRules implements Hud.RulesPainter {

    private static final float PW = 400f, GAP = 30f, TOP = 470f, PH = 340f, LOOP = 3.2f, STEP = 0.8f;
    private static final String[] COMBO = {"x1", "x1", "x2", "x3", "x4"};
    private static final int GOLD = 0xFFE0A100;

    private final int level;
    private final int panels;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private float t;

    /**
     * Creates the rules pictures.
     * @param level 1..3
     */
    AfloatRules(int level) {
        this.level = level;
        this.panels = level == 1 ? 3 : 4;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
    }

    /**
     * Advances the animation.
     * @param dt seconds
     */
    void update(float dt) {
        t += dt;
    }

    @Override
    public String speech() {
        if (level == 1) return "Keep it afloat! Touch the toy with your hands to push it up. Float it to the light and through the glowing rings!";
        return "Keep it afloat! Touch the toy to push it up. Use your left hand, then your right hand, to build a combo. Float it to the light and through the rings!";
    }

    @Override
    public void draw(Canvas c) {
        float total = panels * PW + (panels - 1) * GAP;
        float x0 = (Stage.W - total) / 2f;
        for (int i = 0; i < panels; i++) {
            float px = x0 + i * (PW + GAP);
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(0x55124E6B);
            r.set(px + 6f, TOP + 8f, px + PW + 6f, TOP + PH + 8f);
            c.drawRoundRect(r, 36f, 36f, fill);
            fill.setColor(0xEAF4FFFF);
            r.set(px, TOP, px + PW, TOP + PH);
            c.drawRoundRect(r, 36f, 36f, fill);
            float cx = px + PW / 2f;
            switch (i) {
                case 0: push(c, cx); break;
                case 1: light(c, cx); break;
                case 2: ring(c, cx); break;
                default: combo(c, cx); break;
            }
        }
    }

    /** A fish swims under the sinking toy and pushes it up. */
    private void push(Canvas c, float cx) {
        float lt = t % LOOP;
        float base = TOP + 105f;
        float y = lt < 1.0f ? base + 75f * lt : base + 75f - 150f * Ease.outCubic(Math.min(1f, (lt - 1.0f) / 1.2f));
        AfloatArt.drawObject(c, AfloatLogic.DUCK, cx, y, 56f, 0.08f * (float) Math.sin(t * 3f), 1f);
        float k = Ease.outCubic(Math.max(0f, Math.min(1f, (lt - 0.1f) / 0.9f)));
        float fy = base + 75f + 100f - (lt > 1.0f ? 60f * Math.min(1f, (lt - 1.0f) / 0.4f) * (1f - Math.min(1f, (lt - 1.4f) / 0.8f)) : 0f);
        BubbleArt.drawFish(c, cx - 170f + 140f * k, fy, true, Theme.P1, BubbleArt.FIN_NEUTRAL, t, 0.8f);
        if (lt > 1.0f) {
            float a = Math.min(1f, (lt - 1.0f) / 0.3f) * (lt > 2.6f ? Math.max(0f, (3.2f - lt) / 0.6f) : 1f);
            line.setColor(0xFF2F8FA3);
            line.setAlpha((int) (255 * a));
            line.setStrokeWidth(10f);
            c.drawLine(cx + 120f, TOP + 250f, cx + 120f, TOP + 160f, line);
            c.drawLine(cx + 120f, TOP + 160f, cx + 98f, TOP + 186f, line);
            c.drawLine(cx + 120f, TOP + 160f, cx + 142f, TOP + 186f, line);
            line.setAlpha(255);
        }
    }

    /** The toy rises to the light, splashes, and is worth 10. */
    private void light(Canvas c, float cx) {
        float lt = t % LOOP;
        float left = cx - PW / 2f + 30f, right = cx + PW / 2f - 30f;
        fill.setColor(0x55FFE066);
        r.set(left - 10f, TOP + 14f, right + 10f, TOP + 70f);
        c.drawRoundRect(r, 24f, 24f, fill);
        fill.setColor(0xFFFFD04D);
        c.drawCircle(cx + 130f, TOP + 56f, 26f, fill);
        line.setColor(0xFF4FB8D4);
        line.setStrokeWidth(7f);
        c.drawLine(left, TOP + 78f, right, TOP + 78f, line);
        float from = TOP + PH - 80f, to = TOP + 128f;
        float k = Ease.outCubic(Math.min(1f, lt / 1.8f));
        if (lt < 1.8f) {
            AfloatArt.drawObject(c, AfloatLogic.STARFISH, cx - 30f, from + (to - from) * k, 50f, 0.2f * (float) Math.sin(t * 2f), 1f);
        } else {
            float s = Math.min(1f, (lt - 1.8f) / 0.5f);
            AfloatArt.splash(c, cx - 30f, Math.min(1f, (lt - 1.8f) / 1.2f) * 0.8f);
            Theme.drawCentered(c, "+10", cx - 30f, TOP + 200f + 20f * (1f - s), 76f, GOLD);
            if (lt > 2.6f) {
                float g = (lt - 2.6f) / 0.6f;
                AfloatArt.drawObject(c, AfloatLogic.PEARL, cx + 100f, TOP + PH - 70f, 40f, 0f, Math.min(1f, g));
            }
        }
    }

    /** The toy floats through a glowing ring: +5. */
    private void ring(Canvas c, float cx) {
        float lt = t % LOOP;
        float rx = cx + 70f, ry = TOP + 170f;
        AfloatArt.ring(c, rx, ry, 62f, 1f, 99f, t);
        float k = Ease.inOutCubic(Math.max(0f, Math.min(1f, (lt - 0.2f) / 1.4f)));
        float ox = cx - 130f + (rx - (cx - 130f)) * k + (lt > 1.6f ? 50f * Math.min(1f, (lt - 1.6f) / 0.8f) : 0f);
        float oy = ry + 40f * (1f - k) - 12f * (float) Math.sin(k * Math.PI);
        if (lt < 2.6f) AfloatArt.drawObject(c, AfloatLogic.BOAT, ox, oy, 48f, 0.1f * (float) Math.sin(t * 3f), 1f);
        if (lt > 1.5f) Theme.drawCentered(c, "+5", rx, TOP + 285f, 70f, GOLD);
    }

    /** Blue fish (left hand) and red fish (right hand) take turns: x1, x2, x3 (and x4 on Hard). */
    private void combo(Canvas c, float cx) {
        float lt = t % LOOP;
        int cap = level >= 3 ? 4 : 3;
        int step = Math.min(cap - 1, (int) (lt / STEP));
        float into = Math.min(1f, (lt - step * STEP) / STEP);
        float lift = 70f * (float) Math.sin(Math.min(1f, into * 1.6f) * Math.PI);
        float oy = TOP + 120f - 12f * (float) Math.sin(t * 4f) - 14f * (float) Math.sin(into * Math.PI);
        AfloatArt.drawObject(c, AfloatLogic.CHEST, cx, oy, 52f, 0f, 1f);
        boolean leftTurn = step % 2 == 0;
        BubbleArt.drawFish(c, cx - 105f, TOP + 235f - (leftTurn ? lift : 0f), true, Theme.P1, BubbleArt.FIN_BLUE, t, 0.75f);
        BubbleArt.drawFish(c, cx + 105f, TOP + 235f - (leftTurn ? 0f : lift), false, Theme.P1, BubbleArt.FIN_RED, t, 0.75f);
        Theme.drawCentered(c, COMBO[step + 1], cx, TOP + PH - 28f, 66f, GOLD);
    }
}
