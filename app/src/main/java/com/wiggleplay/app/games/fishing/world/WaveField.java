package com.wiggleplay.app.games.fishing.world;

/**
 * The four waves of the lake, the CPU reference of the water shader (F-05): {@code A_i * sin(dot(dir_i, (x, z)) * k_i + t * s_i +
 * phase_i)}. All constants live in {@link #PARAMS}-style arrays here. Deterministic, no allocation.
 */
public final class WaveField {
    /** Wavelengths in metres. */
    public static final float[] LENGTH = {38f, 17f, 9f, 4.5f};
    /** Amplitudes in metres on calm water (wind scale 1). */
    public static final float[] AMP = {0.22f, 0.10f, 0.05f, 0.02f};
    /** Offsets of the wave directions from the wind direction, degrees (spread +/-35). */
    public static final float[] DIR_OFFSET_DEG = {0f, -35f, 20f, 35f};
    /** Phases, radians. */
    public static final float[] PHASE = {0.0f, 1.7f, 3.1f, 4.6f};
    /** Deep water speed factor: angular speed = sqrt(G * k) times this. */
    public static final float SPEED_SCALE = 1f;
    private static final float G = 9.81f;

    /** Wave numbers (2 pi / wavelength). */
    public final float[] k = new float[4];
    /** Angular speeds. */
    public final float[] speed = new float[4];
    /** Direction x components (unit vectors in x, z). */
    public final float[] dirX = new float[4];
    /** Direction z components. */
    public final float[] dirZ = new float[4];

    private float windScale = 1f;

    /**
     * Creates the field.
     * @param windDeg direction the wind blows towards, degrees (0 = +z, 90 = +x)
     * @param windScale 0.6 to 1.4, multiplies every amplitude
     */
    public WaveField(float windDeg, float windScale) {
        setWind(windDeg, windScale);
    }

    /**
     * Changes the wind.
     * @param windDeg direction, degrees
     * @param ws amplitude scale, limited to 0.6 .. 1.4
     */
    public void setWind(float windDeg, float ws) {
        windScale = Math.max(0.6f, Math.min(1.4f, ws));
        for (int i = 0; i < 4; i++) {
            k[i] = (float) (2.0 * Math.PI / LENGTH[i]);
            speed[i] = (float) Math.sqrt(G * k[i]) * SPEED_SCALE;
            double a = Math.toRadians(windDeg + DIR_OFFSET_DEG[i]);
            dirX[i] = (float) Math.sin(a);
            dirZ[i] = (float) Math.cos(a);
        }
    }

    /** @return the amplitude scale in use */
    public float windScale() {
        return windScale;
    }

    /**
     * How much of the wave height remains at a depth.
     * @param depth water depth, metres
     * @return 1 from 1 m depth, falling to 0.25 at no depth
     */
    public static float amplitudeAt(float depth) {
        if (depth >= 1f) return 1f;
        if (depth <= 0f) return 0.25f;
        return 0.25f + 0.75f * depth;
    }

    /**
     * Wave height in deep water.
     * @param x east
     * @param z south
     * @param t seconds
     * @return metres around the lake level
     */
    public float height(float x, float z, float t) {
        return height(x, z, t, 100f);
    }

    /**
     * Wave height with the shallow water reduction.
     * @param depth water depth at the point, metres
     * @return metres
     */
    public float height(float x, float z, float t, float depth) {
        float h = 0f;
        for (int i = 0; i < 4; i++) h += AMP[i] * (float) Math.sin((dirX[i] * x + dirZ[i] * z) * k[i] + t * speed[i] + PHASE[i]);
        return h * windScale * amplitudeAt(depth);
    }

    /**
     * Surface normal in deep water.
     * @param out receives unit x, y, z (length at least 3)
     */
    public void normal(float x, float z, float t, float[] out) {
        normal(x, z, t, 100f, out);
    }

    /**
     * Surface normal with the shallow reduction.
     * @param depth water depth, metres
     * @param out receives unit x, y, z
     */
    public void normal(float x, float z, float t, float depth, float[] out) {
        float dx = 0f, dz = 0f;
        for (int i = 0; i < 4; i++) {
            float c = AMP[i] * k[i] * (float) Math.cos((dirX[i] * x + dirZ[i] * z) * k[i] + t * speed[i] + PHASE[i]);
            dx += c * dirX[i];
            dz += c * dirZ[i];
        }
        float s = windScale * amplitudeAt(depth);
        dx *= s;
        dz *= s;
        float l = (float) Math.sqrt(dx * dx + 1f + dz * dz);
        out[0] = -dx / l;
        out[1] = 1f / l;
        out[2] = -dz / l;
    }
}
