package com.wiggleplay.app.games.fishing.ui;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;

import com.wiggleplay.app.core.Scene;
import com.wiggleplay.app.core.Stage;
import com.wiggleplay.app.games.fishing.fish.FishAnimator;
import com.wiggleplay.app.games.fishing.logic.Species;
import com.wiggleplay.app.gl.Mat4;
import com.wiggleplay.app.gl.fishing.FishFrame;
import com.wiggleplay.app.gl.fishing.FishGlView;
import com.wiggleplay.app.ui.Theme;
import com.wiggleplay.app.ui.TileMenu;

import java.util.ArrayList;
import java.util.List;

/**
 * The "Today's catch" screen between the end of a round and the stars: every species caught swims in 3D (the same animated fish as the
 * fish view), with how many were caught and the biggest one. The Next button (or OK) goes on. Embedded in the fishing game, which owns
 * the GL view.
 */
public final class CatchScreen {
    private final TileMenu menu;
    private final FishGlView gl;
    private final FishFrame frame = new FishFrame();
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private int score = -1;

    /**
     * @param points the round score, shown under the title
     */
    public void setScore(int points) {
        score = points;
    }

    private final float[] eye = {0f, 0f, -6.0f}, target = {0f, 0f, 0f}, up = {0f, 1f, 0f};
    private final float[] proj = new float[16], view = new float[16], vp = new float[16];
    private final int[] species = new int[Species.values().length];
    private final float[] fx = new float[species.length], fy = new float[species.length];
    private int[] counts = new int[species.length];
    private float[] bestKg = new float[species.length];
    private int newMask, n;
    private float clock;

    /**
     * Creates the screen.
     * @param env what the menus share
     * @param gl the fishing GL view
     */
    public CatchScreen(TileMenu.Env env, FishGlView gl) {
        this.gl = gl;
        this.menu = new TileMenu(env);
        text.setTypeface(Theme.FONT);
        text.setTextAlign(Paint.Align.CENTER);
    }

    /**
     * Shows the catch of the round.
     * @param c catches per species ordinal
     * @param kg the biggest weight per species ordinal
     * @param fresh bit mask of the species caught for the first time
     */
    public void show(int[] c, float[] kg, int fresh) {
        score = -1;
        counts = c;
        bestKg = kg;
        newMask = fresh;
        clock = 0f;
        n = 0;
        for (int i = 0; i < c.length; i++) if (c[i] > 0) species[n++] = i;
        int rows = n > 4 ? 2 : 1;
        for (int k = 0; k < n; k++) {
            int row = rows == 1 ? 0 : k / 4;
            int inRow = rows == 1 ? n : (row == 0 ? Math.min(4, n) : n - 4);
            int col = rows == 1 ? k : k % 4;
            fx[k] = ((inRow - 1) / 2f - col) * 2.6f;
            fy[k] = rows == 1 ? 0.15f : (row == 0 ? 0.85f : -0.85f);
        }
        List<TileMenu.Tile> t = new ArrayList<>();
        TileMenu.Tile next = new TileMenu.Tile("next", "Next", null, 0xFF3FA34D, ArrowIcon::next, 1520f, 600f, 340f, 200f);
        next.holdMs = 1200;
        t.add(next);
        menu.setTiles(t, "next");
    }

    /**
     * Runs one frame.
     * @param dt seconds
     * @param f the frame input
     * @return true when the child pressed Next
     */
    public boolean update(float dt, Scene.Frame f) {
        clock += dt;
        String sel = menu.update(dt, f);
        frame.terrain = false;
        frame.far = false;
        frame.water = false;
        frame.dress = false;
        frame.boat = false;
        frame.foamN = 0;
        frame.partN = 0;
        frame.birdN = 0;
        frame.propName = null;
        frame.eyeX = eye[0];
        frame.eyeY = eye[1];
        frame.eyeZ = eye[2];
        frame.targetX = target[0];
        frame.targetY = target[1];
        frame.targetZ = target[2];
        frame.fovY = 50f;
        frame.screenLight = true;
        frame.time = clock;
        for (int k = 0; k < n; k++) {
            int o = k * FishFrame.FISH_F;
            frame.fish[o] = species[k];
            frame.fish[o + 1] = 0;
            frame.fish[o + 2] = fx[k];
            frame.fish[o + 3] = fy[k] + 0.06f * (float) Math.sin(clock * 1.3f + k);
            frame.fish[o + 4] = 0f;
            frame.fish[o + 5] = 1.5707964f + 0.35f * (float) Math.sin(clock * 0.6f + k);
            frame.fish[o + 6] = 0f;
            frame.fish[o + 7] = 1.9f;
            frame.fish[o + 8] = FishAnimator.SWIM_DEG;
            frame.fish[o + 9] = FishAnimator.phase(clock + k * 0.3f, FishAnimator.SWIM_HZ);
            frame.fish[o + 10] = 0f;
            frame.fish[o + 11] = species[k] * 7 + 3;
        }
        frame.fishN = n;
        Mat4.perspective(proj, frame.fovY, Stage.W / Stage.H, 0.3f, 100f);
        Mat4.lookAt(view, eye, target, up);
        Mat4.multiply(vp, proj, view);
        gl.submit(frame);
        return "next".equals(sel);
    }

    /**
     * Draws the labels and the button over the 3D fish.
     * @param c canvas
     */
    public void draw(Canvas c) {
        Theme.drawBanner(c, "Today's catch", Stage.W / 2f, 100f, 76f, 0xE6F3EBDD, Theme.INK);
        if (score >= 0) Theme.drawCentered(c, "Score " + score, Stage.W / 2f, 262f, 52f, 0xFF16283A);
        if (n == 0) {
            Theme.drawCentered(c, "No fish this time. Try again!", Stage.W / 2f, Stage.H / 2f, 64f, 0xFFFFFFFF);
        }
        for (int k = 0; k < n; k++) {
            int sp = species[k];
            float y = fy[k] - 0.78f;
            float cx = vp[0] * fx[k] + vp[4] * y + vp[12], cy = vp[1] * fx[k] + vp[5] * y + vp[13], cw = vp[3] * fx[k] + vp[7] * y + vp[15];
            if (cw < 0.1f) continue;
            float sx = (cx / cw * 0.5f + 0.5f) * Stage.W, sy = (1f - (cy / cw * 0.5f + 0.5f)) * Stage.H;
            Species s = Species.values()[sp];
            // dark on a light pill: the picture behind is a pale sky
            fill.setColor(0xE6F3EBDD);
            rect.set(sx - 200f, sy - 52f, sx + 200f, sy + 66f);
            c.drawRoundRect(rect, 36f, 36f, fill);
            Theme.drawCentered(c, s.label, sx, sy - 8f, 42f, 0xFF16283A);
            String line2 = "x" + counts[sp] + "   biggest " + (Math.round(bestKg[sp] * 10f) / 10f) + " kg";
            Theme.drawCentered(c, line2, sx, sy + 40f, 32f, 0xFF3A5068);
            if ((newMask & (1 << sp)) != 0) {
                // under the name pill, never over the fish
                fill.setColor(0xFFE0452F);
                rect.set(sx - 190f, sy + 74f, sx + 190f, sy + 128f);
                c.drawRoundRect(rect, 26f, 26f, fill);
                Theme.drawCentered(c, "New in your book!", sx, sy + 114f, 36f, 0xFFFFFFFF);
            }
        }
        menu.draw(c);
        menu.drawCursors(c);
    }
}
