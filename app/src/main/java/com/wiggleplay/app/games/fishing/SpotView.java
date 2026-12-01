package com.wiggleplay.app.games.fishing;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import com.wiggleplay.app.core.Stage;
import com.wiggleplay.app.games.fishing.logic.Species;
import com.wiggleplay.app.gl.Mat4;
import com.wiggleplay.app.gl.fishing.FishFrame;
import com.wiggleplay.app.ui.Theme;

import java.util.List;

/**
 * The Canvas side of the spots: the floating labels, the green "Drop anchor" ring, the species card of the first-person view and the
 * water-coloured wipe, plus the school shadows put into the GL frame. Everything is projected with the camera of the frame.
 */
final class SpotView {
    private final float[] proj = new float[16], view = new float[16], vp = new float[16];
    private final float[] eye = new float[3], target = new float[3], up = {0f, 1f, 0f}, sw = new float[3], swim = new float[3];
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), stroke = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private final float[] scr = new float[2];

    SpotView() {
        text.setTypeface(Theme.FONT);
        text.setTextAlign(Paint.Align.LEFT);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setStrokeJoin(Paint.Join.ROUND);
    }

    /** Takes the camera of the frame; call after the eye, target and field of view are set. */
    void setCamera(FishFrame f) {
        eye[0] = f.eyeX;
        eye[1] = f.eyeY;
        eye[2] = f.eyeZ;
        target[0] = f.targetX;
        target[1] = f.targetY;
        target[2] = f.targetZ;
        Mat4.perspective(proj, f.fovY, Stage.W / Stage.H, 0.5f, 6000f);
        Mat4.lookAt(view, eye, target, up);
        Mat4.multiply(vp, proj, view);
    }

    /** @return true when the point is in front of the camera; the stage position is in {@link #scr} */
    private boolean project(float x, float y, float z) {
        float cx = vp[0] * x + vp[4] * y + vp[8] * z + vp[12];
        float cy = vp[1] * x + vp[5] * y + vp[9] * z + vp[13];
        float cw = vp[3] * x + vp[7] * y + vp[11] * z + vp[15];
        if (cw < 0.5f) return false;
        scr[0] = (cx / cw * 0.5f + 0.5f) * Stage.W;
        scr[1] = (1f - (cy / cw * 0.5f + 0.5f)) * Stage.H;
        return true;
    }

    /**
     * Puts the swimmers of every spot whose shadows show into the GL frame.
     * @param f the frame
     * @param spots planned spots
     * @param clues the clue state
     * @param time seconds
     */
    void fillShadows(FishFrame f, List<SpotPlanner.Spot> spots, ClueSystem clues, float time) {
        int n = 0;
        for (int i = 0; i < spots.size(); i++) {
            float a = clues.shadow(i);
            if (a <= 0.01f) continue;
            SpotPlanner.Spot s = spots.get(i);
            for (int k = 0; k < s.school && n < FishFrame.SHADOWS; k++) {
                ClueSystem.swimmer(s, k, time, swim);
                int o = n * FishFrame.SHADOW_F;
                f.shadow[o] = swim[0];
                f.shadow[o + 1] = swim[1];
                f.shadow[o + 2] = swim[2];
                f.shadow[o + 3] = a;
                f.shadow[o + 4] = (s.bigSpecies == k % 2 && k == 0) ? 1.9f : 1.2f;   // the big one is the first swimmer of the leading species
                n++;
            }
        }
        f.shadowN = n;
    }

    /** The fish colours of the icons. */
    static int colour(Species s) {
        switch (s) {
            case YELLOW_PERCH:
                return 0xFFC9B02E;
            case BROOK_TROUT:
                return 0xFF9A6B4F;
            case RAINBOW_TROUT:
                return 0xFFE5739C;
            case SMALLMOUTH_BASS:
                return 0xFF8E8A3C;
            case WALLEYE:
                return 0xFFD1A44A;
            case COMMON_CARP:
                return 0xFFD08A36;
            case LAKE_TROUT:
                return 0xFF6C8FAE;
            default:
                return 0xFF5E9A5A;
        }
    }

    /** A small side-view fish: body, tail and an eye. */
    void drawFish(Canvas c, float cx, float cy, float size, int colour, int alpha) {
        fill.setColor(colour);
        fill.setAlpha(alpha);
        rect.set(cx - size * 0.5f, cy - size * 0.28f, cx + size * 0.38f, cy + size * 0.28f);
        c.drawOval(rect, fill);
        path.reset();
        path.moveTo(cx + size * 0.30f, cy);
        path.lineTo(cx + size * 0.62f, cy - size * 0.28f);
        path.lineTo(cx + size * 0.62f, cy + size * 0.28f);
        path.close();
        c.drawPath(path, fill);
        fill.setColor(0xFFFFFFFF);
        fill.setAlpha(alpha);
        c.drawCircle(cx - size * 0.28f, cy - size * 0.07f, size * 0.07f, fill);
    }

    private void bubble(Canvas c, float cx, float top, SpotPlanner.Spot s, boolean names, int alpha, float scale) {
        float rowH = 58f * scale, w = (names ? 330f : 190f) * scale, h = rowH * 2 + 26f * scale;
        rect.set(cx - w / 2f, top, cx + w / 2f, top + h);
        fill.setColor(0xF2F3EBDD);
        fill.setAlpha(alpha);
        c.drawRoundRect(rect, 30f * scale, 30f * scale, fill);
        stroke.setStrokeWidth(5f * scale);
        stroke.setColor(Theme.INK);
        stroke.setAlpha(alpha);
        c.drawRoundRect(rect, 30f * scale, 30f * scale, stroke);
        text.setTextSize(34f * scale);
        for (int i = 0; i < 2; i++) {
            float cy = top + 13f * scale + rowH * (i + 0.5f);
            Species sp = s.species[i];
            drawFish(c, cx - w / 2f + 56f * scale, cy, 58f * scale, names ? colour(sp) : 0xFF2F3A45, alpha);
            if (names) {
                text.setColor(Theme.INK);
                text.setAlpha(alpha);
                c.drawText(sp.label, cx - w / 2f + 110f * scale, cy + 12f * scale, text);
            }
        }
    }

    /**
     * The labels floating above the spots.
     * @param names true to show the species names (Hard shows the silhouettes only)
     */
    void drawLabels(Canvas c, List<SpotPlanner.Spot> spots, ClueSystem clues, boolean names) {
        for (int i = 0; i < spots.size(); i++) {
            float a = clues.label(i);
            if (a <= 0.02f) continue;
            SpotPlanner.Spot s = spots.get(i);
            if (!project(s.x, 6f, s.z)) continue;
            float d = (float) Math.sqrt((s.x - eye[0]) * (s.x - eye[0]) + (s.z - eye[2]) * (s.z - eye[2]));
            float scale = Math.max(0.55f, Math.min(1.1f, 60f / Math.max(20f, d)));
            bubble(c, scr[0], scr[1] - 150f * scale, s, names, Math.round(255f * a), scale);
        }
    }

    /** The green ring on the water with its fill and the words "Drop anchor". */
    void drawRing(Canvas c, SpotPlanner.Spot s, float progress, float time) {
        path.reset();
        boolean started = false;
        for (int k = 0; k <= 24; k++) {
            float a = k * 0.2617994f;
            if (!project(s.x + (float) Math.cos(a) * s.radius, 0.15f, s.z + (float) Math.sin(a) * s.radius)) continue;
            if (!started) path.moveTo(scr[0], scr[1]);
            else path.lineTo(scr[0], scr[1]);
            started = true;
        }
        if (!started) return;
        float pulse = 0.65f + 0.35f * (float) Math.sin(time * 5f);
        stroke.setStrokeWidth(10f);
        stroke.setColor(0xFF4CD964);
        stroke.setAlpha(Math.round(255f * pulse));
        c.drawPath(path, stroke);
        fill.setColor(0xFF4CD964);
        fill.setAlpha(Math.round(70f * progress));
        c.drawPath(path, fill);
        if (project(s.x, 3f, s.z)) {
            Theme.drawBanner(c, progress > 0f ? "Hold still..." : "Drop anchor", scr[0], scr[1] - 40f, 50f, 0xE64CD964, 0xFFFFFFFF);
        }
    }

    /** The species card at the top of the first-person view. */
    void drawCard(Canvas c, SpotPlanner.Spot s, boolean names) {
        bubble(c, Stage.W / 2f, 24f, s, names, 255, 1.1f);
    }

    /** The water-coloured wipe of the cut. */
    void drawWipe(Canvas c, float wipe) {
        if (wipe <= 0.01f) return;
        fill.setColor(0xFF2E8CA8);
        fill.setAlpha(Math.round(255f * Math.min(1f, wipe)));
        c.drawRect(0f, 0f, Stage.W, Stage.H, fill);
    }
}
