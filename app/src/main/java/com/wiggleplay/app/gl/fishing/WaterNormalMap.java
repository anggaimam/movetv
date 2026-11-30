package com.wiggleplay.app.gl.fishing;

import android.opengl.GLES20;

import java.nio.ByteBuffer;
import java.util.Random;

/**
 * The tileable water normal map, made in code (no asset, no licence): the slopes of a sum of 40 sines with random directions,
 * whole-number wave vectors (so it tiles) and slopes that fade slowly with frequency. Stored as the x and z slope in red and green
 * (0.5 = flat). With mipmaps the far water blends to a smooth surface instead of aliasing into a grid.
 */
final class WaterNormalMap {
    static final int SIZE = 256;

    private WaterNormalMap() { }

    /** @return the RGB bytes, SIZE x SIZE */
    static byte[] build() {
        Random rnd = new Random(20261130L);
        int n = 40;
        float[] kx = new float[n], ky = new float[n], amp = new float[n], ph = new float[n];
        for (int i = 0; i < n; i++) {
            double ang = rnd.nextDouble() * Math.PI * 2.0;
            double len = 3.0 + rnd.nextDouble() * rnd.nextDouble() * 45.0;     // more long waves than short ones
            kx[i] = Math.round((float) (Math.cos(ang) * len));
            ky[i] = Math.round((float) (Math.sin(ang) * len));
            if (kx[i] == 0f && ky[i] == 0f) kx[i] = 3f;
            ph[i] = (float) (rnd.nextDouble() * Math.PI * 2.0);
            amp[i] = (float) (1.0 / Math.pow(Math.hypot(kx[i], ky[i]), 0.35)) * (0.5f + rnd.nextFloat());   // slope amplitude
        }
        float[] sx = new float[SIZE * SIZE], sy = new float[SIZE * SIZE];
        float max = 1e-6f;
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                float u = x / (float) SIZE, v = y / (float) SIZE, gx = 0f, gy = 0f;
                for (int i = 0; i < n; i++) {
                    float c = amp[i] * (float) Math.cos(2.0 * Math.PI * (kx[i] * u + ky[i] * v) + ph[i]);
                    float len = (float) Math.hypot(kx[i], ky[i]);
                    gx += c * kx[i] / len;
                    gy += c * ky[i] / len;
                }
                sx[y * SIZE + x] = gx;
                sy[y * SIZE + x] = gy;
                max = Math.max(max, Math.max(Math.abs(gx), Math.abs(gy)));
            }
        }
        byte[] out = new byte[SIZE * SIZE * 3];
        float k = 0.5f / (max * 0.55f);      // the strongest 10% clip a little, which keeps the typical slope readable
        for (int i = 0; i < SIZE * SIZE; i++) {
            out[i * 3] = (byte) Math.round(Math.max(0f, Math.min(1f, 0.5f + sx[i] * k)) * 255f);
            out[i * 3 + 1] = (byte) Math.round(Math.max(0f, Math.min(1f, 0.5f + sy[i] * k)) * 255f);
            out[i * 3 + 2] = (byte) 255;
        }
        return out;
    }

    /** Creates the GL texture (GL thread). @return the texture id */
    static int create() {
        byte[] data = build();
        ByteBuffer bb = ByteBuffer.allocateDirect(data.length);
        bb.put(data).position(0);
        int[] id = new int[1];
        GLES20.glGenTextures(1, id, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id[0]);
        GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGB, SIZE, SIZE, 0, GLES20.GL_RGB, GLES20.GL_UNSIGNED_BYTE, bb);
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_REPEAT);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_REPEAT);
        return id[0];
    }
}
