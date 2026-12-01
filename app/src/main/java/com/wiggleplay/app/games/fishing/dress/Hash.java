package com.wiggleplay.app.games.fishing.dress;

/** Small integer hash and value noise: identical on every run and every device. */
public final class Hash {
    private Hash() { }

    /**
     * @param x first integer
     * @param z second integer
     * @param salt a number that tells uses apart
     * @return a repeatable number in [0, 1)
     */
    public static float h(int x, int z, int salt) {
        int n = x * 374761393 + z * 668265263 + salt * 1442695041;
        n = (n ^ (n >>> 13)) * 1274126177;
        n ^= n >>> 16;
        return (n & 0xFFFFFF) / (float) 0x1000000;
    }

    /**
     * Smooth value noise.
     * @param x east, in noise cells
     * @param z south, in noise cells
     * @param salt a number that tells uses apart
     * @return 0 to 1
     */
    public static float noise(float x, float z, int salt) {
        int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
        float fx = x - ix, fz = z - iz;
        fx = fx * fx * (3f - 2f * fx);
        fz = fz * fz * (3f - 2f * fz);
        float a = h(ix, iz, salt), b = h(ix + 1, iz, salt), c = h(ix, iz + 1, salt), d = h(ix + 1, iz + 1, salt);
        return (a + (b - a) * fx) * (1f - fz) + (c + (d - c) * fx) * fz;
    }
}
