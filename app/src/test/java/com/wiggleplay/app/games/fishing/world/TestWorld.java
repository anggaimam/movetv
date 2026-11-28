package com.wiggleplay.app.games.fishing.world;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** An in-memory 200 m round lake (centre 0,0, radius 100 m) written in the real five file formats, for tests. */
final class TestWorld {
    static final float R = 100f;

    private TestWorld() { }

    interface F { float at(float x, float z); }

    static float shore(float x, float z) {
        return (float) Math.sqrt(x * x + z * z) - R;
    }

    static float depth(float x, float z) {
        float s = shore(x, z);
        return s < 0f ? Math.max(0.3f, Math.min(120f, -s * 0.3f)) : 0f;
    }

    static float height(float x, float z) {
        float s = shore(x, z);
        return s < 0f ? -depth(x, z) : s * 0.3f;
    }

    private static ByteBuffer buf(String magic, int n, float cell, float ox, int bytes, int extra) {
        ByteBuffer b = ByteBuffer.allocate(4 + 4 + 12 + extra + bytes).order(ByteOrder.LITTLE_ENDIAN);
        b.put(magic.getBytes());
        b.putShort((short) n).putShort((short) n).putFloat(cell).putFloat(ox).putFloat(ox);
        return b;
    }

    static byte[] heightFile(String magic, int n, float cell, float ox, F f) {
        float lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                float v = f.at(ox + (i + 0.5f) * cell, ox + (j + 0.5f) * cell);
                lo = Math.min(lo, v);
                hi = Math.max(hi, v);
            }
        }
        ByteBuffer b = buf(magic, n, cell, ox, n * n * 2, 8);
        b.putFloat(lo).putFloat(hi);
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) {
                float v = f.at(ox + (i + 0.5f) * cell, ox + (j + 0.5f) * cell);
                b.putShort((short) Math.round((v - lo) / (hi - lo) * 65535f));
            }
        }
        return b.array();
    }

    static byte[] masks() {
        int n = 256;
        ByteBuffer b = buf("FMK1", n, 2f, -256f, n * n, 0);
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) b.put((byte) (shore(-256f + (i + 0.5f) * 2f, -256f + (j + 0.5f) * 2f) < 0f ? 1 : 0));
        }
        return b.array();
    }

    static byte[] shoreFile() {
        int n = 128;
        ByteBuffer b = buf("FSD1", n, 4f, -256f, n * n * 2, 0);
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) b.putShort((short) Math.round(shore(-256f + (i + 0.5f) * 4f, -256f + (j + 0.5f) * 4f) * 10f));
        }
        return b.array();
    }

    static byte[] depthFile() {
        int n = 64;
        ByteBuffer b = buf("FDP1", n, 8f, -256f, n * n, 0);
        for (int j = 0; j < n; j++) {
            for (int i = 0; i < n; i++) b.put((byte) Math.round(depth(-256f + (i + 0.5f) * 8f, -256f + (j + 0.5f) * 8f) * 2f));
        }
        return b.array();
    }

    static final String META = "{\"start\":{\"x\":0,\"z\":-50,\"yawDeg\":90},\"hotel\":{\"x\":150,\"z\":0,\"groundY\":30}}";
    static final String SPOTS = "{\"landmarks\":[{\"type\":\"HOTEL\",\"x\":150,\"z\":0}],\"spots\":["
            + "{\"id\":0,\"type\":\"BAY\",\"x\":0,\"z\":0,\"depth\":9,\"radius\":14,\"score\":2,\"distFromStart\":50},"
            + "{\"id\":1,\"type\":\"PIER\",\"x\":98,\"z\":0,\"depth\":0,\"radius\":14,\"score\":3,\"distFromStart\":90},"
            + "{\"id\":2,\"type\":\"BAY\",\"x\":150,\"z\":0,\"depth\":0,\"radius\":14,\"score\":9,\"distFromStart\":90},"
            + "{\"id\":3,\"type\":\"BAY\",\"x\":3000,\"z\":0,\"depth\":9,\"radius\":14,\"score\":9,\"distFromStart\":90}]}";

    static WorldData build(byte[] heightBytes) throws IOException {
        return new WorldData(new ByteArrayInputStream(heightBytes),
                new ByteArrayInputStream(heightFile("FHM1", 50, 16f, -400f, TestWorld::height)),
                new ByteArrayInputStream(masks()), new ByteArrayInputStream(shoreFile()), new ByteArrayInputStream(depthFile()),
                new ByteArrayInputStream(META.getBytes()), new ByteArrayInputStream("[]".getBytes()),
                new ByteArrayInputStream("[]".getBytes()), new ByteArrayInputStream("[]".getBytes()),
                new ByteArrayInputStream(SPOTS.getBytes()));
    }

    static WorldData lake() {
        try {
            return build(heightFile("FHM1", 128, 4f, -256f, TestWorld::height));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}
