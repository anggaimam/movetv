package com.wiggleplay.app.gl.fishing;

/** The speed numbers of the fishing GL view (written on the GL thread, read anywhere). */
public final class FishStats {
    private volatile float fps, avgMs, minMs, maxMs;
    private volatile int terrainTris, draws, builds, buildsPerSec;
    private volatile int waterStep;
    private volatile float lastBuildMs;
    private long windowStart, last;
    private int frames;
    private float sum, mn = Float.MAX_VALUE, mx;
    private int buildsAtWindow;

    /** @return frames per second over the last second */
    public float fps() { return fps; }

    /** @return the size of the GL surface, "WxH" */
    public String surface() { return surfaceW + "x" + surfaceH; }

    void setSurface(int w, int h) {
        surfaceW = w;
        surfaceH = h;
    }

    private volatile int surfaceW, surfaceH;
    /** Terrain detail reach scale of the budget feedback (1 = full detail); set by the renderer. */
    public volatile float lodScale = 1f;

    /** @return mean frame time in ms over the last second */
    public float avgMs() { return avgMs; }

    /** @return shortest frame time in ms over the last second */
    public float minMs() { return minMs; }

    /** @return longest frame time in ms over the last second */
    public float maxMs() { return maxMs; }

    /** @return terrain triangles drawn in the last frame (chunks and far ring) */
    public int terrainTris() { return terrainTris; }

    /** @return draw calls of the last frame */
    public int draws() { return draws; }

    /** @return chunk meshes uploaded since the start */
    public int builds() { return builds; }

    /** @return chunk meshes uploaded in the last second */
    public int buildsPerSec() { return buildsPerSec; }

    /** @return the ladder step of the water */
    public int waterStep() { return waterStep; }

    /** @return the build time of the last chunk, ms (worker thread) */
    public float lastBuildMs() { return lastBuildMs; }

    void setLastBuildMs(float ms) { lastBuildMs = ms; }

    /** Smoothed milliseconds of the parts of a frame (speed test): sky, terrain, water (each after a glFinish), whole draw, gap before it. */
    public final float[] sec = new float[5];
    /** The last raw water milliseconds (speed test). */
    public volatile float rawWater;
    /** The last shader failure (type and log), or null. */
    public volatile String error;
    /** The lake dressing of the last frame: triangles, draw calls, and the CPU milliseconds the GL thread spent submitting it. */
    public volatile int dressTris, dressCalls;
    public volatile float dressMs;
    /** Smoothed CPU milliseconds inside the water draw: update+stage, upload+uniforms, ring draws, droplets. */
    public final float[] wsec = new float[7];

    /**
     * Records one frame.
     * @param nowNanos the frame start
     * @param tris terrain triangles drawn
     * @param drawCalls draw calls issued
     * @param totalBuilds uploads since the start
     * @param step the water step
     * @return the frame time in ms (0 for the first frame)
     */
    float onFrame(long nowNanos, int tris, int drawCalls, int totalBuilds, int step) {
        float ms = last == 0 ? 0f : (nowNanos - last) / 1e6f;
        last = nowNanos;
        terrainTris = tris;
        draws = drawCalls;
        builds = totalBuilds;
        waterStep = step;
        if (windowStart == 0) {
            windowStart = nowNanos;
            buildsAtWindow = totalBuilds;
        }
        if (ms > 0f) {
            frames++;
            sum += ms;
            mn = Math.min(mn, ms);
            mx = Math.max(mx, ms);
        }
        if (nowNanos - windowStart >= 1000000000L && frames > 0) {
            fps = frames * 1e9f / (nowNanos - windowStart);
            avgMs = sum / frames;
            minMs = mn;
            maxMs = mx;
            buildsPerSec = totalBuilds - buildsAtWindow;
            buildsAtWindow = totalBuilds;
            windowStart = nowNanos;
            frames = 0;
            sum = 0f;
            mn = Float.MAX_VALUE;
            mx = 0f;
        }
        return ms;
    }

    /** Forgets the running window (after a pause). */
    void reset() {
        windowStart = 0;
        last = 0;
        frames = 0;
        sum = 0f;
        mn = Float.MAX_VALUE;
        mx = 0f;
    }
}
