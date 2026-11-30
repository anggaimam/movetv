package com.wiggleplay.app.gl.fishing;

/** What the GL thread needs to draw one frame; filled by the scene on the main thread. */
public final class FishFrame {
    /** Camera position and look-at point, metres (x east, y up, z south). */
    public float eyeX, eyeY, eyeZ, targetX, targetY, targetZ;
    /** Vertical field of view, degrees. */
    public float fovY = 60f;
    /** Water clock in seconds (the same clock the boat uses for the waves). */
    public float time;
    /** Boat position and speed for the wake. */
    public float boatX, boatZ, boatSpeed;
    /** Draw the terrain, the far ring and the water. */
    public boolean terrain = true, far = true, water = true;
    /** Draw 10 markers at the CPU wave height ahead of the camera (the CPU/GPU agreement check). */
    public boolean markers;
    /** Water fragment shader: 0 full, 1 lite, 2 flat colour (speed test). */
    public int waterMode;
    /** Water speed-test switches: 1 no frame, 2 no rings, 4 no vertex upload, 8 no blending, 16 no sines, 32 no CPU grid update, 64 depth test off, 128/256/512 only ring 0/1/2. */
    public int waterDebug;

    /**
     * Copies another frame.
     * @param o the source
     */
    public void set(FishFrame o) {
        eyeX = o.eyeX;
        eyeY = o.eyeY;
        eyeZ = o.eyeZ;
        targetX = o.targetX;
        targetY = o.targetY;
        targetZ = o.targetZ;
        fovY = o.fovY;
        time = o.time;
        boatX = o.boatX;
        boatZ = o.boatZ;
        boatSpeed = o.boatSpeed;
        terrain = o.terrain;
        far = o.far;
        water = o.water;
        markers = o.markers;
        waterMode = o.waterMode;
        waterDebug = o.waterDebug;
    }
}
