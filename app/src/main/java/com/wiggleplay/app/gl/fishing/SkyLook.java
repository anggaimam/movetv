package com.wiggleplay.app.gl.fishing;

/** The colours of the sky, the water and the fog; one place, shared by the sky, the terrain and the water. */
public final class SkyLook {
    /** Sky colours. */
    public final float[] top = {0.30f, 0.55f, 0.88f}, horizon = {0.78f, 0.88f, 0.96f};
    /** Water colours. */
    public final float[] shallow = {0.36f, 0.74f, 0.72f}, deep = {0.04f, 0.23f, 0.37f};
    /** Direction to the sun (unit vector); the light travels the other way. */
    public final float[] toSun = {0.4f / 1.0344f, 0.8f / 1.0344f, 0.45f / 1.0344f};
    /** Fog distances, metres. */
    public float fogNear = 500f, fogFar = 2600f;
}
