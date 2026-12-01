package com.wiggleplay.app.gl.fishing;

import android.opengl.GLES20;

import com.wiggleplay.app.games.fishing.world.WorldData;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The colour of the whole play area baked into one texture (RGB565, {@link #N} x {@link #N}, 1.5 m per texel, mipmapped, cached on the device after the first bake), so the
 * ground colour is sharp at every mesh detail level: the terrain vertices then carry only the light. Baked on three background
 * threads from the same {@link TerrainPalette} the mesh colour used; the pixels stay in memory for a lost GL context.
 */
public final class TerrainTexture {
    /** Texels per side. */
    public static final int N = 2048;
    /** Half the covered square, metres (the play circle radius plus a margin). */
    public static final float HALF = 1536f;

    private final WorldData wd;
    private final ByteBuffer bytes = ByteBuffer.allocateDirect(N * N * 2).order(ByteOrder.nativeOrder());
    private final ShortBuffer px = bytes.asShortBuffer();
    private static volatile java.io.File cacheDir;
    private static final int VERSION = 3;

    /**
     * Where the baked texture is kept between runs (set once before the first world).
     * @param dir an app-private directory, or null for no cache
     */
    public static void setCacheDir(java.io.File dir) {
        cacheDir = dir;
    }

    private int signature() {
        return (int) (wd.bytesRead * 31L) ^ Float.floatToIntBits(wd.startX) ^ (Float.floatToIntBits(wd.hotelZ) * 17) ^ (VERSION * 7919);
    }

    private java.io.File cacheFile() {
        java.io.File d = cacheDir;
        return d == null ? null : new java.io.File(d, "ground_" + N + ".tex");
    }

    private boolean loadCache() {
        java.io.File f = cacheFile();
        if (f == null || !f.exists() || f.length() != 16L + N * N * 2L) return false;
        try (java.io.RandomAccessFile raf = new java.io.RandomAccessFile(f, "r")) {
            java.nio.channels.FileChannel ch = raf.getChannel();
            ByteBuffer head = ByteBuffer.allocate(16);
            ch.read(head);
            head.flip();
            if (head.getInt() != 0x47524E44 || head.getInt() != VERSION || head.getInt() != N || head.getInt() != signature()) return false;
            bytes.clear();
            while (bytes.hasRemaining()) {
                if (ch.read(bytes) < 0) return false;
            }
            bytes.clear();
            return true;
        } catch (java.io.IOException | RuntimeException e) {
            return false;
        }
    }

    private void saveCache() {
        java.io.File f = cacheFile();
        if (f == null) return;
        java.io.File tmp = new java.io.File(f.getPath() + ".tmp");
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(tmp)) {
            java.nio.channels.FileChannel ch = out.getChannel();
            ByteBuffer head = ByteBuffer.allocate(16);
            head.putInt(0x47524E44).putInt(VERSION).putInt(N).putInt(signature()).flip();
            ch.write(head);
            ByteBuffer d = bytes.duplicate();
            d.clear();
            while (d.hasRemaining()) ch.write(d);
            ch.force(false);
        } catch (java.io.IOException | RuntimeException e) {
            tmp.delete();
            return;
        }
        if (!tmp.renameTo(f)) tmp.delete();
    }
    private final AtomicInteger nextRow = new AtomicInteger(), rowsDone = new AtomicInteger();
    private volatile boolean done;
    private volatile long bakeMs;
    private int id;

    /**
     * Creates the texture (no work yet).
     * @param wd the world
     */
    public TerrainTexture(WorldData wd) {
        this.wd = wd;
    }

    /** Starts the bake on three daemon threads. */
    public void start() {
        final long t0 = System.nanoTime();
        Thread loader = new Thread(new Runnable() {
            @Override
            public void run() {
                if (loadCache()) {
                    bakeMs = (System.nanoTime() - t0) / 1000000L;
                    cached = true;
                    done = true;
                } else {
                    bake(t0);
                }
            }
        }, "fish-texload");
        loader.setDaemon(true);
        loader.start();
    }

    private volatile boolean cached;

    /** @return whether the texture came from the cache file */
    public boolean wasCached() {
        return cached;
    }

    private void bake(final long t0) {
        for (int k = 0; k < 3; k++) {
            Thread t = new Thread(new Runnable() {
                @Override
                public void run() {
                    TerrainPalette pal = new TerrainPalette();
                    float[] n = new float[3], c = new float[3];
                    int row;
                    while ((row = nextRow.getAndIncrement()) < N) {
                        try {
                            bakeRow(pal, n, c, row);
                        } catch (RuntimeException e) {
                            // leave the row black rather than never finishing
                        }
                        if (rowsDone.incrementAndGet() == N) {
                            bakeMs = (System.nanoTime() - t0) / 1000000L;
                            done = true;
                            saveCache();
                        }
                    }
                }
            }, "fish-texbake");
            t.setDaemon(true);
            t.setPriority(Thread.NORM_PRIORITY - 1);
            t.start();
        }
    }

    private void bakeRow(TerrainPalette pal, float[] n, float[] c, int row) {
        float z = -HALF + (row + 0.5f) * (2f * HALF / N);
        for (int i = 0; i < N; i++) {
            float x = -HALF + (i + 0.5f) * (2f * HALF / N);
            if (x * x + z * z > (WorldData.PLAY_R + 160f) * (WorldData.PLAY_R + 160f)) continue;   // never drawn
            float h = wd.heightAt(x, z);
            wd.normalAt(x, z, n);
            pal.albedo(wd, x, z, h, n[1], c);
            int r = Math.min(31, (int) (Math.max(0f, c[0]) * 31f + 0.5f));
            int g = Math.min(63, (int) (Math.max(0f, c[1]) * 63f + 0.5f));
            int b = Math.min(31, (int) (Math.max(0f, c[2]) * 31f + 0.5f));
            px.put(row * N + i, (short) ((r << 11) | (g << 5) | b));
        }
    }

    /** @return whether every texel is baked */
    public boolean isDone() {
        return done;
    }

    /** @return the bake time in ms (0 until done) */
    public long bakeMs() {
        return bakeMs;
    }

    /** @return world x of texel column 0's left edge */
    public float originX() {
        return -HALF;
    }

    /** @return texels per metre of world position, as 1 / covered width */
    public float invSize() {
        return 1f / (2f * HALF);
    }

    /** Texels per side of the near texture. */
    public static final int NN = 512;
    /** Metres covered by the near texture (0.5 m per texel). */
    public static final float NEAR_SIZE = 256f;
    private final short[] nearPx = new short[NN * NN];
    private final ShortBuffer nearBuf = ByteBuffer.allocateDirect(NN * NN * 2).order(ByteOrder.nativeOrder()).asShortBuffer();
    private final AtomicInteger nearRow = new AtomicInteger(), nearRowsDone = new AtomicInteger();
    private volatile boolean nearBusy, nearFinished;
    private float bakeOx, bakeOz, nearOx, nearOz;
    private boolean nearHas;
    private int nearId;

    /**
     * Keeps a fine (0.5 m) colour texture centred near the camera: re-baked in the background when the camera has moved more than
     * 56 m from the centre of the current one. GL thread, once per frame.
     * @param camX camera x
     * @param camZ camera z
     */
    public void update(float camX, float camZ) {
        if (!done || nearBusy) return;
        float cx = Math.round(camX / 16f) * 16f, cz = Math.round(camZ / 16f) * 16f;
        float curX = nearOx + NEAR_SIZE * 0.5f, curZ = nearOz + NEAR_SIZE * 0.5f;
        if (nearHas && Math.abs(camX - curX) < 56f && Math.abs(camZ - curZ) < 56f) return;
        bakeOx = cx - NEAR_SIZE * 0.5f;
        bakeOz = cz - NEAR_SIZE * 0.5f;
        nearBusy = true;
        nearFinished = false;
        nearRow.set(0);
        nearRowsDone.set(0);
        for (int k = 0; k < 1; k++) {
            Thread t = new Thread(new Runnable() {
                @Override
                public void run() {
                    TerrainPalette pal = new TerrainPalette();
                    float[] n = new float[3], c = new float[3];
                    int row;
                    float step = NEAR_SIZE / NN;
                    while ((row = nearRow.getAndIncrement()) < NN) {
                        try {
                            float z = bakeOz + (row + 0.5f) * step;
                            for (int i = 0; i < NN; i++) {
                                float x = bakeOx + (i + 0.5f) * step;
                                float h = wd.heightAt(x, z);
                                wd.normalAt(x, z, n);
                                pal.albedo(wd, x, z, h, n[1], c);
                                nearPx[row * NN + i] = pack(c);
                            }
                        } catch (RuntimeException e) {
                            // keep the row as it was
                        }
                        if (nearRowsDone.incrementAndGet() == NN) nearFinished = true;
                    }
                }
            }, "fish-texnear");
            t.setDaemon(true);
            t.setPriority(Thread.MIN_PRIORITY);
            t.start();
        }
    }

    private static short pack(float[] c) {
        int r = Math.min(31, (int) (Math.max(0f, c[0]) * 31f + 0.5f));
        int g = Math.min(63, (int) (Math.max(0f, c[1]) * 63f + 0.5f));
        int b = Math.min(31, (int) (Math.max(0f, c[2]) * 31f + 0.5f));
        return (short) ((r << 11) | (g << 5) | b);
    }

    /** @return world x of the near texture's left edge */
    public float nearOriginX() {
        return nearOx;
    }

    /** @return world z of the near texture's top edge */
    public float nearOriginZ() {
        return nearOz;
    }

    /** @return 1 / covered width of the near texture */
    public float nearInvSize() {
        return 1f / NEAR_SIZE;
    }

    /**
     * Uploads a finished near bake and binds the near texture to unit 1. GL thread.
     * @return true when there is a near texture to use
     */
    public boolean bindNear() {
        if (nearBusy && nearFinished) {
            if (nearId == 0) {
                int[] t = new int[1];
                GLES20.glGenTextures(1, t, 0);
                nearId = t[0];
            }
            GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, nearId);
            ShortBuffer sb = nearBuf;
            sb.clear();
            sb.put(nearPx).position(0);
            GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 2);
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGB, NN, NN, 0, GLES20.GL_RGB, GLES20.GL_UNSIGNED_SHORT_5_6_5, sb);
            GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            nearOx = bakeOx;
            nearOz = bakeOz;
            nearHas = true;
            nearFinished = false;
            nearBusy = false;
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        }
        if (!nearHas) return false;
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, nearId);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        return true;
    }

    /** Forgets the GL textures of a lost context. */
    public void onContextLost() {
        id = 0;
        nearId = 0;
        nearHas = false;
    }

    /**
     * Uploads on first use and binds to texture unit 0. GL thread.
     * @return true when the texture is bound and usable
     */
    public boolean bind() {
        if (!done) return false;
        if (id == 0) {
            int[] t = new int[1];
            GLES20.glGenTextures(1, t, 0);
            id = t[0];
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id);
            bytes.clear();
            GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 2);
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGB, N, N, 0, GLES20.GL_RGB, GLES20.GL_UNSIGNED_SHORT_5_6_5, bytes);
            GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        }
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id);
        return true;
    }
}
