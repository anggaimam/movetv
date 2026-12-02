package com.wiggleplay.app.games.fishing.fish;

/**
 * The swim wobble (plain Java; the vertex shader of {@code FishGl} does the same sum). A sine travels from the nose to the tail and grows
 * towards the tail, so the head stays steady: {@code bendAngle(s, t) = A * sin(2 pi (f t - s)) * s}, s = 0 at the nose to 1 at the tail.
 * The shader turns the angle into a sideways offset of {@code sin(A) * L * 0.45 * s * sin(2 pi f t - 2 pi s)} for a body of length L.
 */
public final class FishAnimator {
    /** Bend amplitude in degrees when swimming and when fighting. */
    public static final float SWIM_DEG = 18f, FIGHT_DEG = 35f;
    /** Beat frequency in hertz when swimming and when fighting. */
    public static final float SWIM_HZ = 1.4f, FIGHT_HZ = 3.2f;

    private FishAnimator() {
    }

    /**
     * The bend angle at a point of the body.
     * @param s 0 nose to 1 tail
     * @param t seconds
     * @param ampDeg amplitude, degrees
     * @param hz beats per second
     * @return radians
     */
    public static float bendAngle(float s, float t, float ampDeg, float hz) {
        return (float) (Math.toRadians(ampDeg) * Math.sin(2.0 * Math.PI * (hz * t - s)) * s);
    }

    /**
     * The phase the shader needs.
     * @param t seconds
     * @param hz beats per second
     * @return radians
     */
    public static float phase(float t, float hz) {
        return (float) (2.0 * Math.PI * (((double) hz * t) % 1.0));
    }

    /**
     * The amplitude of the sideways offset, in the units of the mesh.
     * @param ampDeg bend amplitude, degrees
     * @param meshLen length of the mesh
     * @return the offset amplitude
     */
    public static float lateralAmp(float ampDeg, float meshLen) {
        return (float) Math.sin(Math.toRadians(ampDeg)) * meshLen * 0.45f;
    }

    /**
     * The sideways offset of a point of the body (what the shader adds to x).
     * @param s 0 nose to 1 tail
     * @param phase the phase from {@link #phase}
     * @param lateralAmp from {@link #lateralAmp}
     * @return offset in mesh units
     */
    public static float lateral(float s, float phase, float lateralAmp) {
        return lateralAmp * s * (float) Math.sin(phase - 2.0 * Math.PI * s);
    }
}
