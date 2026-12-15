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
 * The "how to play" pictures of Keepy Uppy, readable without words: a fish pushes the sinking thing up and it earns
 * a point every little while it stays afloat; a thing that touches the sea floor costs points and a crab shoves it
 * away; the whirlpool pulls things in for a bonus; (Medium and Hard) the blue fish (left hand) and the red fish
 * (right hand) take turns to build a combo. Three or four animated panels. No allocation per frame.
 */
final class AfloatRules implements Hud.RulesPainter {

    private static final float PW = 400f, GAP = 30f, TOP = 470f, PH = 340f, LOOP = 3.6f, STEP = 0.8f;
    private static final String[] COMBO = {"x1", "x1", "x2", "x3", "x4"};
    private static final int GOLD = 0xFFE0A100, RED = 0xFFD8403A;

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
        if (level == 1) return "Keep it afloat! The boat throws a treasure in the sea. Touch it with your hands so it does not sink. The longer it floats, the more points. Do not let it reach the sand!";
        return "Keep it afloat! The boat throws treasures in the sea. Touch them so they do not sink. The longer they float, the more points. Use your left hand, then your right hand, to build a combo. Do not let them reach the sand!";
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
            c.save();
            c.clipRect(px + 8f, TOP + 8f, px + PW - 8f, TOP + PH - 8f);
            switch (i) {
                case 0: afloat(c, cx); break;
                case 1: floor(c, cx); break;
                case 2: whirl(c, cx); break;
                default: combo(c, cx); break;
            }
            c.restore();
        }
    }

    /** A fish pushes the sinking thing up, and each little while afloat is a point. */
    private void afloat(Canvas c, float cx) {
        float lt = t % LOOP;
        float base = TOP + 110f;
        float y = lt < 1.2f ? base + 70f * (lt / 1.2f) : base + 70f - 120f * Ease.outCubic(Math.min(1f, (lt - 1.2f) / 1.0f));
        AfloatArt.drawObject(c, AfloatLogic.STARFISH, cx, y, 54f, 0.08f * (float) Math.sin(t * 3f), 1f);
        float k = Ease.outCubic(Math.max(0f, Math.min(1f, (lt - 0.1f) / 1.0f)));
        float fy = base + 70f + 110f - (lt > 1.2f ? 60f * Math.min(1f, (lt - 1.2f) / 0.4f) * (1f - Math.min(1f, (lt - 1.6f) / 0.8f)) : 0f);
        BubbleArt.drawFish(c, cx - 170f + 140f * k, fy, true, Theme.P1, BubbleArt.FIN_NEUTRAL, t, 0.8f);
        // a clock, with +1 each time it ticks round
        float ccx = cx + 125f, ccy = TOP + 68f;
        line.setColor(0xFF2F8FA3);
        line.setStrokeWidth(7f);
        c.drawCircle(ccx, ccy, 30f, line);
        double a = -Math.PI / 2 + (t % 2f) / 2f * Math.PI * 2.0;
        c.drawLine(ccx, ccy, ccx + (float) Math.cos(a) * 22f, ccy + (float) Math.sin(a) * 22f, line);
        float tick = t % 2f;
        if (tick < 0.8f) Theme.drawCentered(c, "+1", ccx, ccy + 90f - 30f * (tick / 0.8f), 58f, GOLD);
    }

    /** A thing that touches the sand costs points; a crab shoves it away. */
    private void floor(Canvas c, float cx) {
        float lt = t % LOOP;
        float sandY = TOP + PH - 56f;
        fill.setColor(0xFFE9D3A0);
        r.set(cx - PW / 2f + 14f, sandY, cx + PW / 2f - 14f, TOP + PH - 14f);
        c.drawRoundRect(r, 20f, 20f, fill);
        float ox = cx - 6f;
        float oy, ox2 = ox;
        if (lt < 1.0f) {
            oy = TOP + 80f + (sandY - 50f - TOP - 80f) * Ease.inOutCubic(lt / 1.0f);
        } else {
            oy = sandY - 50f;
        }
        float crabX = cx + 190f - 115f * Ease.inOutCubic(Math.max(0f, Math.min(1f, (lt - 1.2f) / 0.8f)));
        if (lt > 2.0f) {
            float push = (lt - 2.0f) / 1.4f;
            crabX = cx + 75f - 230f * push;
            ox2 = crabX - 81f;
        }
        AfloatArt.drawObject(c, AfloatLogic.BOOT, ox2, oy, 48f, 0f, 1f);
        c.save();
        c.translate(crabX, sandY + 18f);
        c.scale(0.6f, 0.6f);
        AfloatArt.crab(c, 0f, 0f, -1f, lt > 2.0f ? AfloatLogic.PUSH : AfloatLogic.WALK, t);
        c.restore();
        if (lt > 0.9f && lt < 2.6f) {
            float a = Math.min(1f, (lt - 0.9f) / 0.2f);
            Theme.drawCentered(c, "-10", cx - 20f, TOP + 120f - 20f * a, 76f, RED);
        }
    }

    /** The whirlpool pulls a thing in: +5. */
    private void whirl(Canvas c, float cx) {
        float lt = t % LOOP;
        float wx = cx + 20f, wy = TOP + 180f;
        c.save();
        c.translate(wx, wy);
        c.scale(0.55f, 0.55f);
        AfloatArt.whirl(c, 0f, 0f, 5f, 99f, 0f, 1, t);
        c.restore();
        float k = Ease.inOutCubic(Math.max(0f, Math.min(1f, lt / 2.0f)));
        float ang = -0.6f + k * 5f;
        float rad = 100f * (1f - k);
        float ox = wx + (float) Math.cos(ang) * rad - (1f - k) * 30f, oy = wy + (float) Math.sin(ang) * rad * 0.7f;
        if (lt < 2.2f) {
            AfloatArt.drawObject(c, AfloatLogic.COIN, ox, oy, 40f * (1f - 0.3f * k), ang, 1f);
        } else {
            float s = Math.min(1f, (lt - 2.2f) / 0.5f);
            AfloatArt.drawObject(c, AfloatLogic.COIN, wx + 50f * s, wy - 90f * s, 34f, 0.5f * s, 1f);
            Theme.drawCentered(c, "+5", wx, TOP + 300f - 14f * s, 70f, GOLD);
        }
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
