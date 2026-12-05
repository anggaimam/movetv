package com.wiggleplay.app.games.fishing;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

import com.wiggleplay.app.core.Stage;
import com.wiggleplay.app.games.fishing.fish.FishAnimator;
import com.wiggleplay.app.games.fishing.fish.SchoolShadows;
import com.wiggleplay.app.games.fishing.fish.SpeciesVisuals;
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
    private SchoolShadows[] schools = new SchoolShadows[SpotPlanner.SPOTS];
    private boolean low;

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
     * Makes a school for every planned spot (call when a round is planned).
     * @param spots the planned spots
     * @param seed the round seed
     */
    void resetSchools(List<SpotPlanner.Spot> spots, long seed) {
        if (schools.length != spots.size()) schools = new SchoolShadows[spots.size()];
        for (int i = 0; i < schools.length; i++) schools[i] = new SchoolShadows(seed * 31L + spots.get(i).id, spots.get(i).school);
    }

    /**
     * Moves the schools and puts the swimmers of every spot whose shadows show into the GL frame (far meshes, dark silhouettes; the mid
     * mesh with a wobble when the camera is close, on High).
     * @param f the frame
     * @param spots planned spots
     * @param clues the clue state
     * @param time seconds
     * @param dt seconds since the last frame
     */
    void fillShadows(FishFrame f, List<SpotPlanner.Spot> spots, ClueSystem clues, float time, float dt) {
        int n = 0;
        for (int i = 0; i < spots.size() && i < schools.length; i++) {
            SchoolShadows sc = schools[i];
            SpotPlanner.Spot s = spots.get(i);
            if (sc == null) continue;
            sc.step(s.x, s.z, dt);
            float a = clues.shadow(i);
            if (a <= 0.01f) continue;
            for (int k = 0; k < sc.count() && n < FishFrame.FISH; k++) {
                Species sp = k == 0 ? s.species[s.bigSpecies] : s.species[k % 2];
                int o = n * FishFrame.FISH_F;
                float len = SpeciesVisuals.shadowLength(sp, sc.big(k));
                float dx = sc.x(k) - f.eyeX, dz = sc.z(k) - f.eyeZ;
                boolean near = !low && dx * dx + dz * dz < 12f * 12f;
                f.fish[o] = sp.ordinal();
                f.fish[o + 1] = near ? SpeciesVisuals.MID : SpeciesVisuals.FAR;
                f.fish[o + 2] = sc.x(k);
                f.fish[o + 3] = sc.y(k);
                f.fish[o + 4] = sc.z(k);
                f.fish[o + 5] = sc.yaw(k);
                f.fish[o + 6] = 0f;
                f.fish[o + 7] = len;
                f.fish[o + 8] = near ? FishAnimator.SWIM_DEG : 0f;
                f.fish[o + 9] = FishAnimator.phase(time + k * 0.37f, FishAnimator.SWIM_HZ);
                f.fish[o + 10] = a;
                f.fish[o + 11] = s.id * 16 + k;
                n++;
            }
        }
        f.fishN = n;
    }

    /** @param l true on Low quality (no wobble for shadows) */
    void setLow(boolean l) {
        low = l;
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
    void drawFish(Canvas c, Species sp, float cx, float cy, float size, int colour, boolean names, int alpha) {
        android.graphics.Bitmap sprite = com.wiggleplay.app.games.fishing.fish.FishIcons.get(sp);
        if (sprite != null) {
            float w = size * 1.7f, h = w * sprite.getHeight() / sprite.getWidth();
            rect.set(cx - w * 0.5f, cy - h * 0.5f, cx + w * 0.5f, cy + h * 0.5f);
            fill.setColor(0xFFFFFFFF);
            fill.setAlpha(alpha);
            fill.setFilterBitmap(true);
            // Hard: the silhouette only, in one dark colour
            fill.setColorFilter(names ? null : new android.graphics.PorterDuffColorFilter(0xFF2F3A45, android.graphics.PorterDuff.Mode.SRC_IN));
            c.drawBitmap(sprite, null, rect, fill);
            fill.setColorFilter(null);
            return;
        }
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
        text.setTextSize(34f * scale);
        float rowH = 66f * scale, w = 190f * scale, h = rowH * 2 + 28f * scale;
        if (names) {
            // wide enough for the longest name: sprite, gap, text and padding
            float tw = Math.max(text.measureText(s.species[0].label), text.measureText(s.species[1].label));
            w = Math.max(w, 124f * scale + tw + 30f * scale);
        }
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
            drawFish(c, sp, cx - w / 2f + 64f * scale, cy, 62f * scale, names ? colour(sp) : 0xFF2F3A45, names, alpha);
            if (names) {
                text.setColor(Theme.INK);
                text.setAlpha(alpha);
                c.drawText(sp.label, cx - w / 2f + 124f * scale, cy + 12f * scale, text);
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
            float scale = Math.max(0.85f, Math.min(1.25f, 80f / Math.max(20f, d)));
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
