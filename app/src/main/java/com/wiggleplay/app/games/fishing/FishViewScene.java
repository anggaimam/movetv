package com.wiggleplay.app.games.fishing;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.KeyEvent;

import com.wiggleplay.app.core.Scene;
import com.wiggleplay.app.core.Stage;
import com.wiggleplay.app.games.fishing.fish.FishAnimator;
import com.wiggleplay.app.games.fishing.fish.FishCard;
import com.wiggleplay.app.games.fishing.logic.Species;
import com.wiggleplay.app.games.fishing.world.WorldData;
import com.wiggleplay.app.gl.Mat4;
import com.wiggleplay.app.gl.fishing.FishFrame;
import com.wiggleplay.app.gl.fishing.FishGlView;
import com.wiggleplay.app.ui.Theme;
import com.wiggleplay.app.ui.TileMenu;

import java.io.IOException;

/**
 * F-12 contact sheet (debug tile {@code fishview}): the eight species side by side, each normalised to 1.2 m so the detail can be judged,
 * with names, the 256 x 128 {@link FishCard} icons underneath and a mode per OK press: swimming near, fighting near, mid mesh, far mesh,
 * school silhouettes. Up toggles the slow turn, Down toggles the wobble phase freeze, Back leaves.
 */
public final class FishViewScene implements Scene {
    private static final String[] MODES = {"near mesh, swimming (18 deg, 1.4 Hz)", "near mesh, fighting (35 deg, 3.2 Hz)", "mid mesh, swimming", "far mesh (never animated)", "school silhouettes (far mesh)"};

    private final TileMenu.Env env;
    private final FishGlView gl;
    private final Context ctx;
    private final FishFrame frame = new FishFrame();
    private final FishCard card = new FishCard();
    private final Bitmap[] icons = new Bitmap[Species.values().length];
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] proj = new float[16], view = new float[16], vp = new float[16], eye = {0f, 0f, -6.4f}, target = {0f, 0f, 0f}, up = {0f, 1f, 0f};
    private final StringBuilder sb = new StringBuilder(96);
    private WorldData world;
    private volatile WorldData loaded;
    private volatile String error;
    private boolean attached, turn = true, freeze;
    private int mode;
    private float clock, fps;

    /**
     * Creates the scene.
     * @param env what the menus share
     * @param gl the fishing GL view
     * @param ctx a context, for the assets
     */
    public FishViewScene(TileMenu.Env env, FishGlView gl, Context ctx) {
        this.env = env;
        this.gl = gl;
        this.ctx = ctx.getApplicationContext();
        com.wiggleplay.app.games.fishing.fish.FishIcons.init(this.ctx.getAssets());
        text.setTypeface(Theme.FONT);
        text.setTextAlign(Paint.Align.CENTER);
    }

    @Override
    public void enter(SceneArgs args) {
        env.leaveMenus();
        attached = false;
        if (loaded == null) {
            new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        loaded = WorldData.load(ctx.getAssets());
                    } catch (IOException e) {
                        error = String.valueOf(e.getMessage());
                    }
                }
            }, "fish-view-load").start();
        }
    }

    @Override
    public void exit() {
        gl.hide();
        attached = false;
        for (int i = 0; i < icons.length; i++) {
            if (icons[i] != null) icons[i].recycle();
            icons[i] = null;
        }
    }

    @Override
    public void update(float dt, Frame f) {
        if (f.input.pressed(KeyEvent.KEYCODE_BACK)) {
            env.sfx("back");
            env.go("gameselect", SceneArgs.EMPTY);
            return;
        }
        if (world == null && loaded != null) world = loaded;
        if (world != null && !attached) {
            gl.setWorld(world);
            gl.setLow(false);
            gl.show();
            attached = true;
            Species[] all = Species.values();
            for (int i = 0; i < all.length; i++) icons[i] = card.render(all[i]);
        }
        if (!attached) return;
        if (f.input.pressed(KeyEvent.KEYCODE_DPAD_CENTER) || f.input.pressed(KeyEvent.KEYCODE_ENTER)) mode = (mode + 1) % MODES.length;
        if (f.input.pressed(KeyEvent.KEYCODE_DPAD_UP)) turn = !turn;
        if (f.input.pressed(KeyEvent.KEYCODE_DPAD_DOWN)) freeze = !freeze;
        if (!freeze) clock += dt;

        frame.terrain = false;
        frame.far = false;
        frame.water = false;
        frame.dress = false;
        frame.boat = false;
        frame.foamN = 0;
        frame.partN = 0;
        frame.birdN = 0;
        frame.eyeX = eye[0];
        frame.eyeY = eye[1];
        frame.eyeZ = eye[2];
        frame.targetX = target[0];
        frame.targetY = target[1];
        frame.targetZ = target[2];
        frame.fovY = 50f;
        frame.time = clock;
        float hz = mode == 1 ? FishAnimator.FIGHT_HZ : FishAnimator.SWIM_HZ;
        float amp = mode == 1 ? FishAnimator.FIGHT_DEG : (mode == 0 || mode == 2 ? FishAnimator.SWIM_DEG : 0f);
        int lod = mode <= 1 ? 0 : (mode == 2 ? 1 : 2);
        Species[] all = Species.values();
        int n = 0;
        for (int i = 0; i < all.length; i++) {
            int col = i % 4, row = i / 4;
            int o = n * FishFrame.FISH_F;
            frame.fish[o] = i;
            frame.fish[o + 1] = lod;
            frame.fish[o + 2] = 3f - col * 2f;
            frame.fish[o + 3] = row == 0 ? 0.55f : -0.85f;
            frame.fish[o + 4] = 0f;
            frame.fish[o + 5] = 1.5707964f + (turn ? 0.55f * (float) Math.sin(clock * 0.6f + i) : 0f);
            frame.fish[o + 6] = 0f;
            frame.fish[o + 7] = 1.2f;
            frame.fish[o + 8] = amp;
            frame.fish[o + 9] = FishAnimator.phase(clock + i * 0.3f, hz);
            frame.fish[o + 10] = mode == 4 ? 1f : 0f;
            frame.fish[o + 11] = i * 7 + 3;
            n++;
        }
        frame.fishN = n;
        Mat4.perspective(proj, frame.fovY, Stage.W / Stage.H, 0.3f, 100f);
        Mat4.lookAt(view, eye, target, up);
        Mat4.multiply(vp, proj, view);
        gl.submit(frame);
        fps = gl.stats().fps();
    }

    @Override
    public void draw(Canvas c) {
        if (!attached) {
            Theme.drawCentered(c, error != null ? "World load failed: " + error : "Loading...", Stage.W / 2f, Stage.H / 2f, 56f, 0xFFFFFFFF);
            return;
        }
        Species[] all = Species.values();
        text.setTextSize(34f);
        for (int i = 0; i < all.length; i++) {
            float x = 3f - (i % 4) * 2f, y = (i / 4 == 0 ? 0.55f : -0.85f) - 0.62f;
            float cx = vp[0] * x + vp[4] * y + vp[12], cy = vp[1] * x + vp[5] * y + vp[13], cw = vp[3] * x + vp[7] * y + vp[15];
            if (cw < 0.1f) continue;
            float sx = (cx / cw * 0.5f + 0.5f) * Stage.W, sy = (1f - (cy / cw * 0.5f + 0.5f)) * Stage.H;
            text.setColor(0xFF1B2A3A);
            c.drawText(all[i].label, sx, sy, text);
        }
        float w = 220f, h = 110f, x0 = (Stage.W - 8f * w) / 2f;
        for (int i = 0; i < icons.length; i++) {
            if (icons[i] != null) c.drawBitmap(icons[i], null, new android.graphics.RectF(x0 + i * w, Stage.H - 230f, x0 + i * w + w, Stage.H - 230f + h), null);
        }
        fill.setColor(0x99000000);
        c.drawRect(20f, 20f, 1500f, 120f, fill);
        text.setTextAlign(Paint.Align.LEFT);
        text.setTextSize(30f);
        text.setColor(0xFFFFFFFF);
        sb.setLength(0);
        sb.append("mode ").append(mode + 1).append("/5: ").append(MODES[mode]).append("   fps ").append(Math.round(fps));
        c.drawText(sb.toString(), 36f, 62f, text);
        c.drawText("OK next mode   Up turn " + (turn ? "on" : "off") + "   Down freeze " + (freeze ? "on" : "off") + "   Back leave", 36f, 104f, text);
        text.setTextAlign(Paint.Align.CENTER);
    }
}
