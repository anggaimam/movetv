package com.wiggleplay.app.games.fishing.world;

import android.content.res.AssetManager;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * The real Waterton data of Gone Fishing (F-00b files), loaded once. Game coordinates: x east, z south, +Y up, metres, lake
 * level y = 0, origin = export centre. Plain Java; queries allocate nothing.
 *
 * <p>Grids: row 0 is the most negative z, column 0 the most negative x; a cell value belongs to the cell centre
 * ({@code ox + (j + 0.5) * cell}). Formats (little-endian): {@code FHM1} height (u16 between min and max, extra f32 min and
 * max in the header), {@code FMK1} masks (u8 bit set), {@code FSD1} shore distance (i16 decimetres, water negative),
 * {@code FDP1} depth (u8 half metres). Header after the magic: u16 width, u16 height, f32 cell, f32 originX, f32 originZ.
 */
public final class WorldData {
    /** Radius of the play circle, metres. */
    public static final float PLAY_R = 1500f;
    /** Mask bits. */
    public static final int M_WATER = 1, M_BUILDING = 2, M_ROAD = 4, M_TRAIL = 8, M_SAND = 16, M_PIER = 32, M_FALL = 64;

    /** One regular grid. */
    static final class Grid {
        int w, h;
        float cell, ox, oz;

        /** Fractional column of x with the cell centre convention. */
        float u(float x) { return (x - ox) / cell - 0.5f; }

        /** Fractional row of z with the cell centre convention. */
        float v(float z) { return (z - oz) / cell - 0.5f; }

        boolean inside(float x, float z) {
            return x >= ox && z >= oz && x < ox + w * cell && z < oz + h * cell;
        }
    }

    private final Grid gh = new Grid(), gf = new Grid(), gm = new Grid(), gs = new Grid(), gd = new Grid();
    private float hMin, hMax, fMin, fMax;
    private short[] hq, fq, sq;
    private byte[] mq, dq;

    /** Start of the boat (metres) and its yaw in degrees (0 = heading +z, 90 = heading +x). */
    public float startX, startZ, startYawDeg;
    /** Moves the hotel to the highest ground of its headland: the exported height smooths the real crest away from the given point. */
    private void snapHotelToSummit() {
        int n = SUMMIT_R / 8 * 2 + 1;
        float[] score = new float[n * n];
        float best = -1e9f;
        for (int a = 0; a < n; a++) {
            for (int c = 0; c < n; c++) {
                float x = hotelX + (a - n / 2) * 8f, z = hotelZ + (c - n / 2) * 8f;
                float sd = shoreDist(x, z), h = rawHeightAt(x, z);
                float sc = -1e9f;
                if (h > 1f && sd >= SUMMIT_MIN_SHORE && sd <= SUMMIT_MAX_SHORE && Math.hypot(x - hotelX, z - hotelZ) <= SUMMIT_R) {
                    float mean = 0f;
                    for (int k = 0; k < 8; k++) {
                        double an = k * Math.PI / 4.0;
                        mean += rawHeightAt(x + (float) Math.cos(an) * 20f, z + (float) Math.sin(an) * 20f);
                    }
                    sc = (h + mean / 8f) * 0.5f;   // a crest, not a lone spike
                }
                score[a * n + c] = sc;
                best = Math.max(best, sc);
            }
        }
        // the crest is a wide plateau in the export: take the spot on it closest to the position in meta.json
        float bx = hotelX, bz = hotelZ, bd = 1e9f;
        for (int a = 0; a < n; a++) {
            for (int c = 0; c < n; c++) {
                if (score[a * n + c] < best - SUMMIT_TOL) continue;
                float d = (a - n / 2) * (a - n / 2) + (c - n / 2) * (c - n / 2);
                if (d < bd) {
                    bd = d;
                    bx = hotelX + (a - n / 2) * 8f;
                    bz = hotelZ + (c - n / 2) * 8f;
                }
            }
        }
        hotelX = bx;
        hotelZ = bz;
        float top = -1e9f;
        for (int k = 0; k < 16; k++) {
            double a = k * Math.PI / 8.0;
            top = Math.max(top, rawHeightAt(bx + (float) Math.cos(a) * PATCH_FLAT * 0.8f, bz + (float) Math.sin(a) * PATCH_FLAT * 0.8f));
        }
        hotelGroundY = Math.max(top, rawHeightAt(bx, bz));
    }

    /**
     * The hotel stands on the top of its headland: the ground is levelled to the top of the crest (the hotel is moved there, see
     * {@link #SUMMIT_R}) inside {@link #PATCH_FLAT} metres and blended out to the terrain at {@link #PATCH_OUTER}.
     */
    public static final float PATCH_FLAT = 24f, PATCH_OUTER = 75f;
    /** The hotel looks for the highest ground within this distance (metres) of the position in meta.json. */
    public static final int SUMMIT_R = 160;
    /** ... and only on ground this far from the water (metres): the front of the headland. */
    public static final float SUMMIT_MIN_SHORE = 25f, SUMMIT_MAX_SHORE = 120f, SUMMIT_TOL = 3.5f;
    private boolean patchOn;
    /** The hotel marker. */
    public float hotelX, hotelZ, hotelGroundY;
    /** The raw text of the JSON files (parsed later by the code that needs them). */
    public String buildingsJson, piersJson, waterfallsJson, spotsJson;
    /** Milliseconds the loading took. */
    public long loadMs;
    /** Total bytes read. */
    public long bytesRead;

    private static final String[] NAMES = {"meta.json", "height.bin", "height_far.bin", "masks.bin", "shore.bin", "depth.bin",
            "buildings.json", "piers.json", "waterfalls.json", "spots_candidates.json"};

    /**
     * Loads every file of {@code assets/fishing/world}.
     * @param am the asset manager
     * @return the data
     * @throws IOException if a file is missing or broken
     */
    public static WorldData load(AssetManager am) throws IOException {
        InputStream[] in = new InputStream[NAMES.length];
        try {
            for (int i = 0; i < NAMES.length; i++) in[i] = am.open("fishing/world/" + NAMES[i]);
            WorldData wd = new WorldData(in[1], in[2], in[3], in[4], in[5], in[0], in[6], in[7], in[8], in[9]);
            wd.snapHotelToSummit(150f);
            return wd;
        } finally {
            for (InputStream s : in) if (s != null) try { s.close(); } catch (IOException ignored) { }
        }
    }

    /**
     * Reads the data from streams (JVM tests). The streams are read fully but not closed.
     * @param height FHM1 play-area height
     * @param far FHM1 far ring height
     * @param masks FMK1 masks
     * @param shore FSD1 shore distance
     * @param depth FDP1 depth
     * @param meta meta.json
     * @param buildings buildings.json
     * @param piers piers.json
     * @param falls waterfalls.json
     * @param spots spots_candidates.json
     * @throws IOException on a bad file
     */
    public WorldData(InputStream height, InputStream far, InputStream masks, InputStream shore, InputStream depth,
                     InputStream meta, InputStream buildings, InputStream piers, InputStream falls, InputStream spots)
            throws IOException {
        long t0 = System.nanoTime();
        byte[] b = readAll(height);
        ByteBuffer bb = header(b, "FHM1", gh);
        hMin = bb.getFloat();
        hMax = bb.getFloat();
        hq = shorts(bb, gh.w * gh.h);
        b = readAll(far);
        bb = header(b, "FHM1", gf);
        fMin = bb.getFloat();
        fMax = bb.getFloat();
        fq = shorts(bb, gf.w * gf.h);
        b = readAll(masks);
        bb = header(b, "FMK1", gm);
        mq = new byte[gm.w * gm.h];
        bb.get(mq);
        b = readAll(shore);
        bb = header(b, "FSD1", gs);
        sq = shorts(bb, gs.w * gs.h);
        b = readAll(depth);
        bb = header(b, "FDP1", gd);
        dq = new byte[gd.w * gd.h];
        bb.get(dq);
        Object m = MiniJson.parse(text(meta));
        Object st = MiniJson.get(m, "start"), ho = MiniJson.get(m, "hotel");
        startX = (float) MiniJson.num(st, "x", 0);
        startZ = (float) MiniJson.num(st, "z", 0);
        startYawDeg = (float) MiniJson.num(st, "yawDeg", 0);
        hotelX = (float) MiniJson.num(ho, "x", 0);
        hotelZ = (float) MiniJson.num(ho, "z", 0);
        hotelGroundY = (float) MiniJson.num(ho, "groundY", 0);
        patchOn = false;
        if (hotelGroundY > 1f) snapHotelToSummit();
        patchOn = hotelGroundY > 1f;
        buildingsJson = text(buildings);
        piersJson = text(piers);
        waterfallsJson = text(falls);
        spotsJson = text(spots);
        loadMs = (System.nanoTime() - t0) / 1000000L;
    }

    private String text(InputStream in) throws IOException {
        byte[] b = readAll(in);
        return new String(b, "UTF-8");
    }

    private byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream(1 << 16);
        byte[] buf = new byte[1 << 16];
        int n;
        while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
        bytesRead += o.size();
        return o.toByteArray();
    }

    private static ByteBuffer header(byte[] b, String magic, Grid g) throws IOException {
        if (b.length < 20 || !magic.equals(new String(b, 0, 4, "US-ASCII"))) throw new IOException("bad magic, wanted " + magic);
        ByteBuffer bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
        bb.position(4);
        g.w = bb.getShort() & 0xFFFF;
        g.h = bb.getShort() & 0xFFFF;
        g.cell = bb.getFloat();
        g.ox = bb.getFloat();
        g.oz = bb.getFloat();
        return bb;
    }

    private static short[] shorts(ByteBuffer bb, int n) throws IOException {
        short[] s = new short[n];
        try {
            bb.asShortBuffer().get(s);
        } catch (java.nio.BufferUnderflowException e) {
            throw new IOException("file too short");
        }
        return s;
    }

    // ------------------------------------------------------------------ bilinear helpers

    private static float bilinearH(Grid g, short[] q, float lo, float hi, float x, float z) {
        float u = g.u(x), v = g.v(z);
        int i0 = (int) Math.floor(u), j0 = (int) Math.floor(v);
        float fu = u - i0, fv = v - j0;
        int i1 = i0 + 1, j1 = j0 + 1;
        i0 = clamp(i0, g.w - 1);
        i1 = clamp(i1, g.w - 1);
        j0 = clamp(j0, g.h - 1);
        j1 = clamp(j1, g.h - 1);
        float a = q[j0 * g.w + i0] & 0xFFFF, b = q[j0 * g.w + i1] & 0xFFFF, c = q[j1 * g.w + i0] & 0xFFFF,
                d = q[j1 * g.w + i1] & 0xFFFF;
        float t = (a + (b - a) * fu) * (1f - fv) + (c + (d - c) * fu) * fv;
        return lo + t * (hi - lo) / 65535f;
    }

    private static int clamp(int i, int max) {
        return i < 0 ? 0 : (i > max ? max : i);
    }

    /**
     * Height above the lake level (negative on the lake bed).
     * @param x east, metres
     * @param z south, metres
     * @return metres; the far ring outside the play grid; 0 outside both
     */
    /**
     * Moves the hotel up the exported ground to the top of its headland (hill climb, at most {@code maxMove} metres). The export is smooth
     * (30 m cells), so the real position of the hotel lies on the shoulder; the game wants it on the summit. Call once after loading.
     * @param maxMove furthest the hotel may move, metres
     */
    public void snapHotelToSummit(float maxMove) {
        if (!patchOn) return;
        patchOn = false;   // climb the exported ground, not the levelled pad
        float x0 = hotelX, z0 = hotelZ, x = x0, z = z0;
        for (int it = 0; it < 600; it++) {
            float best = heightAt(x, z), nx = x, nz = z;
            for (int k = 0; k < 16; k++) {
                double a = k * Math.PI / 8.0;
                float tx = x + 6f * (float) Math.cos(a), tz = z + 6f * (float) Math.sin(a);
                if ((tx - x0) * (tx - x0) + (tz - z0) * (tz - z0) > maxMove * maxMove || isWater(tx, tz)) continue;
                float h = heightAt(tx, tz);
                if (h > best + 0.01f) {
                    best = h;
                    nx = tx;
                    nz = tz;
                }
            }
            if (nx == x && nz == z) break;
            x = nx;
            z = nz;
        }
        hotelX = x;
        hotelZ = z;
        hotelGroundY = heightAt(x, z);
        patchOn = hotelGroundY > 1f;
    }

    /** @return the height of the hotel's levelled pad (the top of the headland), or 0 when there is no hotel */
    public float hotelPadY() {
        return patchOn ? hotelGroundY : 0f;
    }

    public float rawHeightAt(float x, float z) {
        if (gh.inside(x, z)) return bilinearH(gh, hq, hMin, hMax, x, z);
        if (gf.inside(x, z)) return bilinearH(gf, fq, fMin, fMax, x, z);
        return 0f;
    }

    public float heightAt(float x, float z) {
        float h;
        if (gh.inside(x, z)) h = bilinearH(gh, hq, hMin, hMax, x, z);
        else if (gf.inside(x, z)) h = bilinearH(gf, fq, fMin, fMax, x, z);
        else return 0f;
        if (patchOn) {
            float dx = x - hotelX, dz = z - hotelZ;
            float d2 = dx * dx + dz * dz;
            if (d2 < PATCH_OUTER * PATCH_OUTER) {
                float d = (float) Math.sqrt(d2);
                float pad = hotelGroundY;
                if (d <= PATCH_FLAT) return pad;
                float t = (d - PATCH_FLAT) / (PATCH_OUTER - PATCH_FLAT);
                t = t * t * (3f - 2f * t);
                h = pad + (h - pad) * t;
            }
        }
        return h;
    }

    /**
     * Slope (rise over run) from a 4 m central difference.
     * @return the slope, 0 = flat
     */
    public float slopeAt(float x, float z) {
        float dx = (heightAt(x + 2f, z) - heightAt(x - 2f, z)) / 4f, dz = (heightAt(x, z + 2f) - heightAt(x, z - 2f)) / 4f;
        return (float) Math.sqrt(dx * dx + dz * dz);
    }

    /**
     * Surface normal of the terrain.
     * @param out receives x, y, z (unit length), length at least 3
     */
    public void normalAt(float x, float z, float[] out) {
        float dx = (heightAt(x + 2f, z) - heightAt(x - 2f, z)) / 4f, dz = (heightAt(x, z + 2f) - heightAt(x, z - 2f)) / 4f;
        float l = (float) Math.sqrt(dx * dx + 1f + dz * dz);
        out[0] = -dx / l;
        out[1] = 1f / l;
        out[2] = -dz / l;
    }

    /**
     * The mask bits of the 2 m cell under the point.
     * @return a bit set of {@code M_*}; 0 outside the grid
     */
    public int maskAt(float x, float z) {
        if (!gm.inside(x, z)) return 0;
        int i = (int) ((x - gm.ox) / gm.cell), j = (int) ((z - gm.oz) / gm.cell);
        return mq[j * gm.w + i] & 0xFF;
    }

    /**
     * How much of a mask bit is around the point, smooth between the 2 m cells (bilinear over the cell centres), so edges drawn from
     * it are not stair steps.
     * @param bit one {@code M_*} bit
     * @return 0 (none) .. 1 (all)
     */
    public float maskCover(float x, float z, int bit) {
        float u = gm.u(x), v = gm.v(z);
        int i0 = (int) Math.floor(u), j0 = (int) Math.floor(v);
        float fu = u - i0, fv = v - j0;
        float a = bitAt(i0, j0, bit), b = bitAt(i0 + 1, j0, bit), c = bitAt(i0, j0 + 1, bit), d = bitAt(i0 + 1, j0 + 1, bit);
        return (a + (b - a) * fu) * (1f - fv) + (c + (d - c) * fu) * fv;
    }

    /**
     * Like {@link #maskCover} for all seven bits in one pass over the four cells.
     * @param out receives the cover of bit k (value 1 << k) at index k, length at least 7
     */
    public void maskCovers(float x, float z, float[] out) {
        float u = gm.u(x), v = gm.v(z);
        int i0 = (int) Math.floor(u), j0 = (int) Math.floor(v);
        float fu = u - i0, fv = v - j0;
        float w00 = (1f - fu) * (1f - fv), w10 = fu * (1f - fv), w01 = (1f - fu) * fv, w11 = fu * fv;
        int m00 = cellAt(i0, j0), m10 = cellAt(i0 + 1, j0), m01 = cellAt(i0, j0 + 1), m11 = cellAt(i0 + 1, j0 + 1);
        for (int k = 0; k < 7; k++) {
            out[k] = (((m00 >> k) & 1) * w00) + (((m10 >> k) & 1) * w10) + (((m01 >> k) & 1) * w01) + (((m11 >> k) & 1) * w11);
        }
    }

    private int cellAt(int i, int j) {
        if (i < 0 || j < 0 || i >= gm.w || j >= gm.h) return 0;
        return mq[j * gm.w + i] & 0xFF;
    }

    private float bitAt(int i, int j, int bit) {
        if (i < 0 || j < 0 || i >= gm.w || j >= gm.h) return 0f;
        return (mq[j * gm.w + i] & bit) != 0 ? 1f : 0f;
    }

    /**
     * Signed distance to the shore.
     * @return metres, water negative, land positive; the nearest edge value outside the grid
     */
    public float shoreDist(float x, float z) {
        float u = gs.u(x), v = gs.v(z);
        int i0 = (int) Math.floor(u), j0 = (int) Math.floor(v);
        float fu = u - i0, fv = v - j0;
        int i1 = clamp(i0 + 1, gs.w - 1), j1 = clamp(j0 + 1, gs.h - 1);
        i0 = clamp(i0, gs.w - 1);
        j0 = clamp(j0, gs.h - 1);
        float a = sq[j0 * gs.w + i0], b = sq[j0 * gs.w + i1], c = sq[j1 * gs.w + i0], d = sq[j1 * gs.w + i1];
        return ((a + (b - a) * fu) * (1f - fv) + (c + (d - c) * fu) * fv) * 0.1f;
    }

    /**
     * Water depth.
     * @return metres, 0 on land, bilinear
     */
    public float depthAt(float x, float z) {
        float u = gd.u(x), v = gd.v(z);
        int i0 = (int) Math.floor(u), j0 = (int) Math.floor(v);
        float fu = u - i0, fv = v - j0;
        int i1 = clamp(i0 + 1, gd.w - 1), j1 = clamp(j0 + 1, gd.h - 1);
        i0 = clamp(i0, gd.w - 1);
        j0 = clamp(j0, gd.h - 1);
        float a = dq[j0 * gd.w + i0] & 0xFF, b = dq[j0 * gd.w + i1] & 0xFF, c = dq[j1 * gd.w + i0] & 0xFF,
                d = dq[j1 * gd.w + i1] & 0xFF;
        return ((a + (b - a) * fu) * (1f - fv) + (c + (d - c) * fu) * fv) * 0.5f;
    }

    private java.util.List<com.wiggleplay.app.games.fishing.dress.Pier> pierList;

    /**
     * Whether a boat would be inside a pier deck (the boat keeps its half width and a margin from the deck's centre line).
     * @return true when the point is too close to a pier
     */
    public boolean pierBlocked(float x, float z) {
        if (pierList == null) pierList = com.wiggleplay.app.games.fishing.dress.Pier.parse(piersJson);
        for (int i = 0; i < pierList.size(); i++) {
            com.wiggleplay.app.games.fishing.dress.Pier p = pierList.get(i);
            if (p.distance(x, z) < p.width / 2f + 3.2f) return true;
        }
        return false;
    }

    /**
     * Whether the point is water (negative shore distance).
     * @return true on the lake
     */
    public boolean isWater(float x, float z) {
        return shoreDist(x, z) < 0f;
    }

    /**
     * Whether the point is inside the play circle.
     * @return true when within {@link #PLAY_R} of the origin
     */
    public boolean isInsidePlay(float x, float z) {
        return x * x + z * z <= PLAY_R * PLAY_R;
    }

    /** @return the half width of the play grid in metres (the grid is centred on the origin) */
    public float gridHalf() {
        return gh.w * gh.cell * 0.5f;
    }
}
