package com.wiggleplay.app.games.fishing.dress;

/**
 * Sky, light and fog over the 180 s round: a cool low morning sun in the east, bright midday, a warm late afternoon with the sun low in
 * the west. Input is the share of the round used up (0..1). Plain Java; the Hud sun marker and the GL view read the same value.
 */
public final class TimeOfDay {
    /** The lamp on the boat turns on after this share of the round. */
    public static final float LAMP_FROM = 0.85f;

    private static final float[][] TOP = {{0.36f, 0.54f, 0.80f}, {0.28f, 0.55f, 0.90f}, {0.36f, 0.42f, 0.70f}};
    private static final float[][] HORIZON = {{0.80f, 0.86f, 0.92f}, {0.78f, 0.88f, 0.96f}, {0.98f, 0.74f, 0.54f}};
    private static final float[][] TINT = {{0.90f, 0.95f, 1.06f}, {1.00f, 1.00f, 1.00f}, {1.14f, 0.96f, 0.78f}};

    /** Sky at the top of the dome. */
    public final float[] top = new float[3];
    /** Sky and fog colour at the horizon. */
    public final float[] horizon = new float[3];
    /** Unit direction to the sun (x east, y up, z south). */
    public final float[] toSun = new float[3];
    /** Colour multiplier for everything lit by the baked terrain light. */
    public final float[] tint = new float[3];
    /** Boat lamp 0..1. */
    public float lamp;
    /** Sun elevation in degrees. */
    public float sunElevation;

    /** Starts at the morning. */
    public TimeOfDay() {
        set(0f);
    }

    /**
     * Sets the time.
     * @param p share of the round used up, clamped to 0..1
     */
    public void set(float p) {
        p = Math.max(0f, Math.min(1f, p));
        float u = p < 0.5f ? p * 2f : (p - 0.5f) * 2f;
        int a = p < 0.5f ? 0 : 1, b = a + 1;
        for (int i = 0; i < 3; i++) {
            top[i] = TOP[a][i] + (TOP[b][i] - TOP[a][i]) * u;
            horizon[i] = HORIZON[a][i] + (HORIZON[b][i] - HORIZON[a][i]) * u;
            tint[i] = TINT[a][i] + (TINT[b][i] - TINT[a][i]) * u;
        }
        sunElevation = 14f + 52f * (float) Math.sin(Math.PI * p);
        float el = (float) Math.toRadians(sunElevation), az = (float) (Math.PI * p);   // east, over the south, to the west
        toSun[0] = (float) (Math.cos(el) * Math.cos(az));
        toSun[1] = (float) Math.sin(el);
        toSun[2] = (float) (Math.cos(el) * Math.sin(az));
        float t = (p - LAMP_FROM) / 0.07f;
        lamp = Math.max(0f, Math.min(1f, t));
    }
}
