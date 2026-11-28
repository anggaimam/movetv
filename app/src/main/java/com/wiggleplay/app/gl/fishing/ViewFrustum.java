package com.wiggleplay.app.gl.fishing;

/** Six view frustum planes from a view-projection matrix (column-major, as {@code Mat4}); sphere test. Plain Java. */
public final class ViewFrustum {
    private final float[] p = new float[24];

    /**
     * Extracts the planes (Gribb/Hartmann).
     * @param m view-projection matrix, column-major, 16 floats
     */
    public void set(float[] m) {
        for (int r = 0; r < 3; r++) {
            for (int s = 0; s < 2; s++) {
                float sign = s == 0 ? 1f : -1f;
                int o = (r * 2 + s) * 4;
                p[o] = m[3] + sign * m[r];
                p[o + 1] = m[7] + sign * m[4 + r];
                p[o + 2] = m[11] + sign * m[8 + r];
                p[o + 3] = m[15] + sign * m[12 + r];
            }
        }
        for (int i = 0; i < 6; i++) {
            int o = i * 4;
            float l = (float) Math.sqrt(p[o] * p[o] + p[o + 1] * p[o + 1] + p[o + 2] * p[o + 2]);
            if (l > 0f) {
                p[o] /= l;
                p[o + 1] /= l;
                p[o + 2] /= l;
                p[o + 3] /= l;
            }
        }
    }

    /**
     * Whether a sphere may be visible.
     * @return false when it is entirely outside one plane
     */
    public boolean sphere(float x, float y, float z, float r) {
        for (int i = 0; i < 6; i++) {
            int o = i * 4;
            if (p[o] * x + p[o + 1] * y + p[o + 2] * z + p[o + 3] < -r) return false;
        }
        return true;
    }
}
