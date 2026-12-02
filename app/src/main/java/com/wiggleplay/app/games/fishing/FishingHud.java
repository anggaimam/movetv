package com.wiggleplay.app.games.fishing;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import com.wiggleplay.app.core.Stage;
import com.wiggleplay.app.games.fishing.fish.FishCard;
import com.wiggleplay.app.games.fishing.logic.Catch;
import com.wiggleplay.app.games.fishing.logic.Difficulty;
import com.wiggleplay.app.games.fishing.logic.FightModel;
import com.wiggleplay.app.games.fishing.logic.FishingEvents;
import com.wiggleplay.app.games.fishing.logic.FishingLogic;
import com.wiggleplay.app.games.fishing.logic.FishingState;
import com.wiggleplay.app.games.fishing.logic.Lure;
import com.wiggleplay.app.ui.HowToFigure;
import com.wiggleplay.app.ui.HowToPose;
import com.wiggleplay.app.ui.Theme;

/**
 * F-14: everything drawn on top of the first-person picture: the rod, the line and the lure, the cast ring, the "!" of a bite, the hint of what to do,
 * the tension and progress bars, the aim strip with its green zone, and the card of the fish just landed. The round's time bar and score are the shared Hud's.
 */
final class FishingHud {
    private static final float BASE_X = 1560f, BASE_Y = 1120f;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Path path = new Path();
    private final HowToFigure figure = new HowToFigure();
    private final HowToPose pose = new HowToPose();
    private final FishCard card = new FishCard();
    private final float[] p = new float[3], q = new float[3];
    private final StringBuilder sb = new StringBuilder(48);
    private float hintClock;
    private FishingState lastState;

    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);

    private void left(Canvas c, String s, float x, float y, float size, int colour) {
        text.setTextSize(size);
        text.setColor(colour);
        c.drawText(s, x, y, text);
    }

    FishingHud() {
        text.setTypeface(Theme.FONT);
        text.setTextAlign(Paint.Align.LEFT);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
    }

    /**
     * @param c canvas
     * @param s the session
     * @param hints whether the "what to do" pictures stay up for the lure
     * @param brief whether they show for the first two seconds of the lure
     * @param showTarget whether the ring on the water shows where the fish are
     * @param dt seconds since the last frame
     */
    void draw(Canvas c, FishingSession s, boolean hints, boolean brief, boolean showTarget, float dt) {
        FishingLogic lg = s.logic();
        FishingState st = lg.state();
        if (st != lastState) {
            hintClock = 0f;
            lastState = st;
        }
        hintClock += dt;
        FightModel fm = lg.fight();
        boolean fighting = st == FishingState.FIGHT;
        float tension = fighting ? fm.tension() : 0f;

        // rod and line
        float charge = (st == FishingState.READY || st == FishingState.CHARGING) ? s.castCharge() : 0f;
        float cast = st == FishingState.CAST ? Math.min(1f, lg.stateTime() / FishingLogic.CAST_S) : 0f;
        float tipX = 1230f + 170f * charge - 220f * (float) Math.sin(cast * Math.PI) * (cast < 0.5f ? 0f : 1f);
        float tipY = 560f + 60f * charge + 80f * (float) Math.sin(cast * Math.PI);
        float bend = 70f * tension + 120f * charge + (st == FishingState.BITE || st == FishingState.NIBBLE ? 18f * (float) Math.sin(s.time() * 30f) : 0f);
        path.reset();
        path.moveTo(BASE_X, BASE_Y);
        path.quadTo((BASE_X + tipX) / 2f + bend * 0.6f, (BASE_Y + tipY) / 2f + bend, tipX, tipY);
        line.setStrokeWidth(22f);
        line.setColor(0xFF3A2A1A);
        c.drawPath(path, line);
        line.setStrokeWidth(13f);
        line.setColor(0xFFC8873A);
        c.drawPath(path, line);
        fill.setColor(0xFF3A2A1A);
        c.drawCircle(BASE_X, BASE_Y, 38f, fill);
        fill.setColor(0xFF9AA5AE);
        c.drawCircle(BASE_X - 20f, BASE_Y - 40f, 30f, fill);
        float a = s.crankAngle();
        line.setStrokeWidth(6f);
        line.setColor(0xFF3A2A1A);
        c.drawLine(BASE_X - 20f, BASE_Y - 40f, BASE_X - 20f + 26f * (float) Math.cos(a), BASE_Y - 40f + 26f * (float) Math.sin(a), line);

        boolean hasLine = st != FishingState.READY && st != FishingState.CHARGING;
        s.lurePoint(q);
        s.project(q[0], q[1], q[2], p);
        float lx = p[0], ly = p[1], depth = p[2];
        if (!hasLine) {
            lx = tipX - 20f;
            ly = tipY + 330f;
        }
        float sag = fighting ? 12f : 70f;
        float midX = (tipX + lx) / 2f, midY = Math.max(tipY, (tipY + ly) / 2f) + sag;
        path.reset();
        path.moveTo(tipX, tipY);
        path.quadTo(midX, midY, lx, ly);
        line.setStrokeWidth(fighting && fm.redFrac() > 0f ? 5f : 3f);
        line.setColor(fighting && fm.redFrac() > 0f ? 0xFFFF5A4A : 0xFFF3EBDD);
        c.drawPath(path, line);
        if (hasLine && st != FishingState.FIGHT && st != FishingState.LANDING && depth > 0f) {
            float r = Math.max(8f, Math.min(34f, 260f / depth));
            fill.setColor(0xFFFFFFFF);
            c.drawCircle(lx, ly - r * 0.4f, r, fill);
            fill.setColor(0xFFE0452F);
            rect.set(lx - r, ly - r * 1.4f, lx + r, ly - r * 0.4f);
            c.drawArc(rect, 180f, 180f, true, fill);
            if (s.splashT() > 0f) {
                line.setStrokeWidth(5f);
                line.setColor(0xCCFFFFFF);
                float k = 1f - s.splashT() / 0.8f;
                c.drawCircle(lx, ly, r * (1.5f + 3f * k), line);
            }
            if (s.nibbleT() > 0f || st == FishingState.NIBBLE) {
                line.setStrokeWidth(4f);
                line.setColor(0x99FFFFFF);
                c.drawCircle(lx, ly, r * (1.4f + 0.4f * (float) Math.sin(s.time() * 14f)), line);
            }
        }

        // where the fish are: a pulsing ring on the water (Easy and Medium, until the lure is in)
        if (showTarget && (st == FishingState.READY || st == FishingState.CHARGING || st == FishingState.CAST)) {
            s.project(s.schoolX(), 0f, s.schoolZ(), p);
            if (p[2] > 0f) {
                float rr = Math.max(50f, Math.min(520f, 7f * 935f / p[2]));
                float pulse = 0.5f + 0.5f * (float) Math.sin(s.time() * 4f);
                line.setStrokeWidth(8f);
                line.setColor(((int) (110 + 100 * pulse) << 24) | 0xFFFFFF);
                rect.set(p[0] - rr, p[1] - rr * 0.32f, p[0] + rr, p[1] + rr * 0.32f);
                c.drawOval(rect, line);
                line.setStrokeWidth(4f);
                rect.set(p[0] - rr * 0.6f, p[1] - rr * 0.19f, p[0] + rr * 0.6f, p[1] + rr * 0.19f);
                c.drawOval(rect, line);
                Theme.drawCentered(c, "Fish are here! Cast to the ring", p[0], p[1] - rr * 0.32f - 24f, 40f, 0xFFFFFFFF);
            }
        }
        // cast ring
        if ((st == FishingState.READY || st == FishingState.CHARGING)) {
            float cx = Stage.W / 2f, cy = 830f, r = 110f;
            line.setStrokeWidth(26f);
            line.setColor(0x55FFFFFF);
            c.drawCircle(cx, cy, r, line);
            if (charge > 0f) {
                line.setColor(charge > 0.85f ? 0xFFFFD54F : 0xFFFF8F3A);
                rect.set(cx - r, cy - r, cx + r, cy + r);
                c.drawArc(rect, -90f, 360f * charge, false, line);
            }
            Theme.drawBanner(c, charge > 0f ? "Now swing down!" : "Raise your hand, then swing down to cast", cx, 960f, 54f, 0xE6F3EBDD, Theme.INK);
            if (charge <= 0f && hintClock < 9f) {
                pose.lerp(HowToPose.STAND, HowToPose.ARMS_UP, 0.5f + 0.5f * (float) Math.sin(hintClock * 2.4f));
                figure.draw(c, pose, 330f, 1040f, 250f, HowToFigure.BLUE);
            }
        }
        if (st == FishingState.CAST) Theme.drawBanner(c, "Splash!", Stage.W / 2f, 900f, 56f, 0xE6F3EBDD, Theme.INK);

        // what to do with the lure
        if (st == FishingState.LURING || st == FishingState.NIBBLE) {
            Lure lure = lg.lure();
            boolean wiggle = lure.action == Lure.Action.WIGGLE;
            if (hints || (brief && hintClock < 2f)) {
                Theme.drawBanner(c, wiggle ? "Wiggle your hand!" : "Crank in circles!", Stage.W / 2f, 900f, 56f, 0xE6F3EBDD, Theme.INK);
                if (wiggle) {
                    pose.lerp(HowToPose.STAND, HowToPose.T_POSE, 0.5f + 0.5f * (float) Math.sin(s.time() * 9f));
                    figure.draw(c, pose, 330f, 1040f, 250f, HowToFigure.BLUE);
                } else {
                    line.setStrokeWidth(10f);
                    line.setColor(HowToFigure.BLUE);
                    float ang = s.time() * 5f;
                    rect.set(270f, 800f, 390f, 920f);
                    c.drawArc(rect, (float) Math.toDegrees(ang), 270f, false, line);
                }
            }
            // attraction meter: a small bar that fills while the fish gets interested
            float at = lg.attract();
            fill.setColor(0x66000000);
            rect.set(Stage.W / 2f - 220f, 990f, Stage.W / 2f + 220f, 1020f);
            c.drawRoundRect(rect, 15f, 15f, fill);
            fill.setColor(0xFF6CC24A);
            rect.set(Stage.W / 2f - 220f, 990f, Stage.W / 2f - 220f + 440f * at, 1020f);
            c.drawRoundRect(rect, 15f, 15f, fill);
        }
        if (s.tooSoonT() > 0f) Theme.drawBanner(c, "Wait for the bite", Stage.W / 2f, 800f, 50f, 0xE6F3EBDD, Theme.INK);
        if (s.snagged()) Theme.drawBanner(c, "Snagged! Wiggle it free!", Stage.W / 2f, 800f, 56f, 0xE6F3EBDD, Theme.INK);

        // the bite
        if (st == FishingState.BITE) {
            float k = 1f + 0.12f * (float) Math.sin(s.time() * 24f);
            Theme.drawCentered(c, "!", lx, ly - 70f * k, 220f * k, 0xFFFFD54F);
            Theme.drawBanner(c, "Pull up fast!", Stage.W / 2f, 900f, 66f, 0xF0FFD54F, Theme.INK);
            pose.lerp(HowToPose.STAND, HowToPose.ARMS_UP, 0.5f + 0.5f * (float) Math.sin(s.time() * 10f));
            figure.draw(c, pose, 330f, 1040f, 250f, HowToFigure.BLUE);
        }

        // the fight
        if (fighting || st == FishingState.LANDING) drawFight(c, s, lg, fm, st);

        // news
        if (s.lostT() > 0f && st != FishingState.FIGHT) {
            FishingEvents.Miss why = s.lastMiss();
            String msg = why == FishingEvents.Miss.SNAP ? "The line snapped!" : why == FishingEvents.Miss.NO_PULL ? "Too slow, it got away!" : why == FishingEvents.Miss.SNAG_CUT ? "The line got cut" : "It got away!";
            Theme.drawBanner(c, msg, Stage.W / 2f, 560f, 66f, 0xF0F3C9C0, Theme.INK);
        }
        if (s.catchShown() > 0f && s.shownCatch() != null) drawCard(c, s.shownCatch(), Math.min(1f, s.catchShown() * 3f));
    }

    private void drawFight(Canvas c, FishingSession s, FishingLogic lg, FightModel fm, FishingState st) {
        Difficulty d = lg.difficulty();
        // tension (left): green, then amber, then red
        float t = fm.tension();
        float bx = 70f, by = 330f, bw = 56f, bh = 600f;
        fill.setColor(0x88000000);
        rect.set(bx, by, bx + bw, by + bh);
        c.drawRoundRect(rect, 26f, 26f, fill);
        fill.setColor(t < 0.55f ? 0xFF6CC24A : (t < 0.8f ? 0xFFFFB02E : 0xFFE0452F));
        rect.set(bx + 6f, by + bh - 6f - (bh - 12f) * t, bx + bw - 6f, by + bh - 6f);
        c.drawRoundRect(rect, 22f, 22f, fill);
        Theme.drawCentered(c, "Line", bx + bw / 2f, by + bh + 50f, 34f, 0xFFFFFFFF);
        // progress (right of it)
        float px = 160f;
        fill.setColor(0x88000000);
        rect.set(px, by, px + bw, by + bh);
        c.drawRoundRect(rect, 26f, 26f, fill);
        float pr = st == FishingState.LANDING ? 1f : fm.progress();
        fill.setColor(0xFF39A9E6);
        rect.set(px + 6f, by + bh - 6f - (bh - 12f) * pr, px + bw - 6f, by + bh - 6f);
        c.drawRoundRect(rect, 22f, 22f, fill);
        Theme.drawCentered(c, "Reel", px + bw / 2f, by + bh + 50f, 34f, 0xFFFFFFFF);
        // aim strip (Medium and Hard): the fish and its green zone
        if (d.zone) {
            float x0 = Stage.W / 2f - 500f, x1 = Stage.W / 2f + 500f, y = 260f;
            fill.setColor(0x88000000);
            rect.set(x0, y - 26f, x1, y + 26f);
            c.drawRoundRect(rect, 26f, 26f, fill);
            float fx = Stage.W / 2f + fm.fishPos() * 500f;
            float zw = fm.zone() * 500f;
            fill.setColor(fm.onTarget() ? 0xFF6CC24A : 0xFF3F7F3A);
            rect.set(Math.max(x0, fx - zw), y - 20f, Math.min(x1, fx + zw), y + 20f);
            c.drawRoundRect(rect, 20f, 20f, fill);
            fill.setColor(0xFFFFFFFF);
            c.drawCircle(fx, y, 12f, fill);
            Theme.drawCentered(c, "Follow the fish with your hand", Stage.W / 2f, y + 80f, 36f, 0xFFFFFFFF);
        }
        if (st == FishingState.FIGHT) {
            Theme.drawBanner(c, "Crank in circles to reel it in!", Stage.W / 2f, 900f, 56f, 0xE6F3EBDD, Theme.INK);
            if (fm.redFrac() > 0.05f) {
                fill.setColor(((int) (Math.min(1f, fm.redFrac()) * 90f + 20f) << 24) | 0xE0452F);
                c.drawRect(0f, 0f, Stage.W, Stage.H, fill);
            }
        } else {
            Theme.drawBanner(c, "Got it!", Stage.W / 2f, 900f, 72f, 0xF0FFD54F, Theme.INK);
        }
    }

    private void drawCard(Canvas c, Catch k, float a) {
        float x = Stage.W / 2f - 380f, y = 560f, w = 760f, h = 230f;
        fill.setColor(0xF0F3EBDD);
        rect.set(x, y, x + w, y + h);
        c.drawRoundRect(rect, 40f, 40f, fill);
        card.draw(c, k.species, x + 20f, y + 20f, 300f, 190f);
        sb.setLength(0);
        sb.append(k.species.label);
        left(c, sb.toString(), x + 340f, y + 90f, 56f, Theme.INK);
        sb.setLength(0);
        sb.append(Math.round(k.weightKg * 10f) / 10f).append(" kg");
        if (k.big) sb.append("  BIG!");
        left(c, sb.toString(), x + 340f, y + 150f, 42f, Theme.INK);
        sb.setLength(0);
        sb.append('+').append(k.points).append(" points");
        left(c, sb.toString(), x + 340f, y + 205f, 46f, 0xFF2E7D32);
    }
}
