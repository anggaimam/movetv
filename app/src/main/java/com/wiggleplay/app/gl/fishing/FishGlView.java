package com.wiggleplay.app.gl.fishing;

import android.content.Context;
import android.opengl.GLSurfaceView;
import android.view.View;

import com.wiggleplay.app.core.GameView;
import com.wiggleplay.app.games.fishing.world.WorldData;

/**
 * The OpenGL ES 2.0 surface of Gone Fishing. It sits above the race surface and under the Canvas {@link GameView}, hidden until a fishing
 * scene shows it. It renders at 1280x720 (960x540 in LOW quality), letterboxed to 16:9 like the race view. The scene fills a
 * {@link FishFrame} every frame and calls {@link #submit}. Main thread only, except the getters.
 */
public final class FishGlView extends GLSurfaceView {
    private final FishStats stats = new FishStats();
    private final WaterEffects effects = new WaterEffects();
    private final Object fxLock = new Object();
    private FishRenderer renderer;
    private WorldData world;
    private int renderW = 1280, renderH = 720;
    private boolean activityPaused;

    /**
     * Creates the view (hidden).
     * @param context any context
     */
    public FishGlView(Context context) {
        super(context);
        setZOrderMediaOverlay(true);
        setEGLContextClientVersion(2);
        setEGLConfigChooser(8, 8, 8, 0, 24, 0);
        setPreserveEGLContextOnPause(true);
        getHolder().setFixedSize(renderW, renderH);
        setFocusable(false);
        setVisibility(View.GONE);
    }

    /**
     * Gives the view its world; call once, before {@link #show}. Starts the renderer thread.
     * @param wd the loaded world
     */
    public void setWorld(WorldData wd) {
        if (renderer != null) return;
        world = wd;
        TerrainTexture.setCacheDir(getContext().getFilesDir());
        renderer = new FishRenderer(wd, stats, effects, fxLock);
        renderer.setBoatAssets(BoatAssets.load(getContext()));
        setRenderer(renderer);
        setRenderMode(RENDERMODE_CONTINUOUSLY);
        if (activityPaused) super.onPause();
    }

    @Override
    public void onResume() {
        activityPaused = false;
        if (renderer != null) super.onResume();
    }

    @Override
    public void onPause() {
        activityPaused = true;
        if (renderer != null) super.onPause();
    }

    /**
     * Switches between High and Low render size and budgets (the speed test uses it).
     * @param low true for Low
     */
    public void setLow(boolean low) {
        setRenderSize(low ? 960 : 1280, low ? 540 : 720);
        if (renderer != null) renderer.setLow(low);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int w = View.MeasureSpec.getSize(widthSpec), h = View.MeasureSpec.getSize(heightSpec);
        int mw = w, mh = w * 9 / 16;
        if (mh > h) {
            mh = h;
            mw = h * 16 / 9;
        }
        setMeasuredDimension(mw, mh);
    }

    /** Shows the view at the render size of the current quality level. */
    public void show() {
        boolean low = GameView.quality == GameView.LOW;
        setRenderSize(low ? 960 : 1280, low ? 540 : 720);
        if (renderer != null) renderer.setLow(low);
        setVisibility(View.VISIBLE);
    }

    /** Hides the view (the renderer stops with the surface). */
    public void hide() {
        setVisibility(View.GONE);
    }

    private void setRenderSize(int w, int h) {
        if (w == renderW && h == renderH) return;
        renderW = w;
        renderH = h;
        getHolder().setFixedSize(w, h);
    }

    /**
     * Hands the next frame to the GL thread.
     * @param f the frame (copied)
     */
    public void submit(FishFrame f) {
        if (renderer != null) renderer.submit(f);
    }

    /**
     * A splash on the water.
     * @param x east
     * @param z south
     * @param strength 0..1
     */
    public void splash(float x, float z, float strength) {
        synchronized (fxLock) {
            effects.splash(x, z, strength);
        }
    }

    /**
     * A slow ripple (a fish ring).
     * @param x east
     * @param z south
     */
    public void ripple(float x, float z) {
        synchronized (fxLock) {
            effects.ripple(x, z);
        }
    }

    /** @return the speed numbers */
    public FishStats stats() {
        return stats;
    }

    /** @return true once everything within 250 m of the camera has a mesh (the first image is complete) */
    public boolean terrainReady() {
        return renderer != null && renderer.terrain().isReady();
    }

    /** @return the budget feedback reach scale of the terrain (1 = full detail) */
    public float terrainScale() {
        return renderer == null ? 1f : renderer.terrain().lodScale();
    }

    /** @return the ladder step of the water, 0..3 */
    public int waterStep() {
        return renderer == null ? 0 : renderer.quality().step();
    }

    /**
     * Test aid for the ladder: pretends every frame took this long (0 = real times again).
     * @param ms frame time in milliseconds
     */
    public void injectFrameTime(float ms) {
        if (renderer != null) renderer.injectFrameTime(ms);
    }

    /** Restarts the water ladder (a new round). */
    public void resetWaterLadder() {
        if (renderer != null) renderer.setLow(GameView.quality == GameView.LOW);
    }

    /** Frees the terrain GPU memory and stops the chunk worker. Call when leaving the game for good. */
    public void release() {
        if (renderer == null) return;
        final FishRenderer r = renderer;
        queueEvent(new Runnable() {
            @Override
            public void run() {
                r.unload();
            }
        });
    }
}
