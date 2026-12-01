package com.wiggleplay.app.gl.fishing;

import android.opengl.GLES20;

import com.wiggleplay.app.games.fishing.dress.BirdMesh;
import com.wiggleplay.app.games.fishing.dress.Birds;
import com.wiggleplay.app.games.fishing.dress.BuildingBuilder;
import com.wiggleplay.app.games.fishing.dress.HotelMesh;
import com.wiggleplay.app.games.fishing.dress.MeshBuilder;
import com.wiggleplay.app.games.fishing.dress.Pier;
import com.wiggleplay.app.games.fishing.dress.PierBuilder;
import com.wiggleplay.app.games.fishing.dress.TileBuilder;
import com.wiggleplay.app.games.fishing.dress.WorldGround;
import com.wiggleplay.app.games.fishing.world.MiniJson;
import com.wiggleplay.app.games.fishing.world.WorldData;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * The lake dressing on the GL thread: trees and shore props in 64 m tiles at three levels of detail plus far stands in 256 m cells
 * (built on a worker, kept in a byte-capped cache), the buildings in 128 m cells, the piers, the hotel, the birds, the school shadows and
 * the waterfalls. It has its own small shader (vertex colours with the light baked, fog, no texture) in two flavours: opaque, and
 * dithered. The dithered one lets two levels of detail trade places pixel by pixel, lets new meshes fade in and lets the far forest and
 * the buildings fade out, so nothing pops. All lookups are array indexes, so a frame allocates nothing.
 */
final class DressGl {
    /** Trees fade between levels in these distance bands (metres, tile centre): 0 to 1, 1 to 2, and 2 to the far stands (cell centre). */
    static final float B01_A = 55f, B01_B = 85f, B12_A = 200f, B12_B = 260f, B23_A = 700f, B23_B = 800f;
    /** The far stands fade out between these distances; buildings between theirs. */
    static final float FAR_OUT_A = 1500f, FAR_OUT_B = 1700f, BLD_A = 650f, BLD_B = 800f, PIER_RANGE = 1000f;
    private static final float FADE_IN_S = 0.6f;
    /** Triangles allowed per frame, nearest first: level 0, levels 0 and 1, level 2 (High / Low). */
    private static final int[] TRIS_HIGH = {6500, 14000, 5500}, TRIS_LOW = {4000, 8500, 3500};
    private static final long BYTES_HIGH = 36L << 20, BYTES_LOW = 20L << 20;
    private static final int MAX_PENDING = 6, REQUESTS_PER_FRAME = 2, UPLOAD_BYTES = 700 * 1024;
    private static final int GRID = 64, HALF = 32, CELLS = 16, CELL_HALF = 8, REACH_TILES = 15;
    private static final int FALL_SEGS = 24;
    private static final int KIND_BUILDINGS = 0, KIND_PIER = 1, KIND_HOTEL = 2;

    private static final class Batch {
        int vbo, n, bytes, kind;
        float cx, cy, cz, r;
        float born;
        long used;

        int tris() {
            return n / 3;
        }
    }

    private static final class Job {
        final int kind, a, b, lod;   // kind 0 tile (a, b = tile; lod 0..2), 1 far cell, 2 statics

        Job(int kind, int a, int b, int lod) {
            this.kind = kind;
            this.a = a;
            this.b = b;
            this.lod = lod;
        }
    }

    private static final class Result {
        int kind, a, b, lod, staticKind;
        float[] v;
    }

    private final WorldData world;
    private final WorldGround ground;
    private final List<Pier> piers;
    private final LinkedBlockingQueue<Job> jobs = new LinkedBlockingQueue<>();
    private final ConcurrentLinkedQueue<Result> done = new ConcurrentLinkedQueue<>();
    private final Batch[][] tiles = new Batch[3][GRID * GRID];
    private final boolean[][] pend = new boolean[3][GRID * GRID];
    private final Batch[] cells = new Batch[CELLS * CELLS];
    private final boolean[] cellPend = new boolean[CELLS * CELLS];
    private final List<Batch> statics = new ArrayList<>();
    private final ViewFrustum frustum = new ViewFrustum();
    private final int[] offI, offJ;
    private final Batch[] ob = new Batch[2048], db = new Batch[2048];
    private final float[] dLo = new float[2048], dHi = new float[2048];
    private int on, dn;
    private final MeshBuilder bm = new MeshBuilder();
    private final FloatBuffer birdBuf, fallBuf;
    private ByteBuffer staging = ByteBuffer.allocateDirect(1 << 20).order(ByteOrder.nativeOrder());
    private final float[] fallTop, fallBottom, fallX, fallZ;
    private final int falls;
    private Thread worker;
    private volatile boolean stop;
    private volatile boolean low;
    private boolean staticsRequested;
    private long frameNo, bytes;
    private int pending, tris, drawn;
    private float rumble, now;

    private int progO, progD;
    private final int[] uO = new int[6], uD = new int[7];

    DressGl(WorldData wd) {
        world = wd;
        piers = Pier.parse(wd.piersJson);
        ground = new WorldGround(wd, piers);
        List<float[]> f = new ArrayList<>();
        Object root = wd.waterfallsJson == null || wd.waterfallsJson.length() < 2 ? null : MiniJson.parse(wd.waterfallsJson);
        if (root instanceof List) {
            for (Object o : (List<?>) root) f.add(new float[] {(float) MiniJson.num(o, "x", 0), (float) MiniJson.num(o, "z", 0), (float) MiniJson.num(o, "drop", 25)});
        }
        falls = f.size();
        fallTop = new float[falls];
        fallBottom = new float[falls];
        fallX = new float[falls];
        fallZ = new float[falls];
        for (int i = 0; i < falls; i++) {
            float x = f.get(i)[0], z = f.get(i)[1], drop = f.get(i)[2];
            float hi = -1e9f, lo = 1e9f;
            for (int k = 0; k < 8; k++) {
                float a = k * 0.7853982f, h = wd.heightAt(x + 12f * (float) Math.cos(a), z + 12f * (float) Math.sin(a));
                hi = Math.max(hi, h);
                lo = Math.min(lo, h);
            }
            float h0 = wd.heightAt(x, z);
            if (hi - lo > drop * 0.5f) {
                fallTop[i] = hi;
                fallBottom[i] = lo;
            } else {
                fallTop[i] = h0 + 0.5f;
                fallBottom[i] = h0 + 0.5f - drop;
            }
            fallX[i] = x;
            fallZ[i] = z;
        }
        fallBuf = ByteBuffer.allocateDirect(Math.max(1, falls) * FALL_SEGS * 6 * 6 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        birdBuf = ByteBuffer.allocateDirect((Birds.MAX_GULLS + Birds.LOONS) * 48 * 3 * 6 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        // tile offsets round the camera tile, nearest first, so the loop in draw() is nearest-first without sorting
        int m = 0;
        int[] ti = new int[(2 * REACH_TILES + 1) * (2 * REACH_TILES + 1)], tj = new int[ti.length];
        for (int a = -REACH_TILES; a <= REACH_TILES; a++) {
            for (int c = -REACH_TILES; c <= REACH_TILES; c++) {
                if (a * a + c * c > REACH_TILES * REACH_TILES) continue;
                ti[m] = a;
                tj[m] = c;
                m++;
            }
        }
        Integer[] ord = new Integer[m];
        for (int i = 0; i < m; i++) ord[i] = i;
        final int[] fi = ti, fj = tj;
        Arrays.sort(ord, new Comparator<Integer>() {
            @Override
            public int compare(Integer x, Integer y) {
                return Integer.compare(fi[x] * fi[x] + fj[x] * fj[x], fi[y] * fi[y] + fj[y] * fj[y]);
            }
        });
        offI = new int[m];
        offJ = new int[m];
        for (int i = 0; i < m; i++) {
            offI[i] = ti[ord[i]];
            offJ[i] = tj[ord[i]];
        }
    }

    void setLow(boolean l) {
        low = l;
    }

    /** @return 0..1 how loud a waterfall should be at the camera (not wired to a sound yet) */
    float rumble() {
        return rumble;
    }

    int triangles() {
        return tris;
    }

    int tilesDrawn() {
        return drawn;
    }

    /** The context is gone: forget every buffer (their names are invalid) and build the static meshes again. */
    void onContextLost() {
        forgetAll();
        progO = 0;
        progD = 0;
    }

    private void forgetAll() {
        for (Batch[] a : tiles) Arrays.fill(a, null);
        for (boolean[] a : pend) Arrays.fill(a, false);
        Arrays.fill(cells, null);
        Arrays.fill(cellPend, false);
        statics.clear();
        pending = 0;
        bytes = 0;
        staticsRequested = false;
        done.clear();
    }

    void unload() {
        for (Batch[] a : tiles) for (Batch b : a) if (b != null) free(b);
        for (Batch b : cells) if (b != null) free(b);
        for (Batch b : statics) free(b);
        forgetAll();
        stop = true;
        jobs.offer(new Job(2, 0, 0, 0));
        worker = null;
    }

    private static void free(Batch b) {
        if (b.vbo != 0) GLES20.glDeleteBuffers(1, new int[] {b.vbo}, 0);
        b.vbo = 0;
    }

    private void startWorker() {
        if (worker != null) return;
        stop = false;
        worker = new Thread(new Runnable() {
            @Override
            public void run() {
                work();
            }
        }, "fish-dress");
        worker.setDaemon(true);
        worker.setPriority(Thread.NORM_PRIORITY - 1);
        worker.start();
    }

    private void work() {
        TileBuilder tb = new TileBuilder(ground);
        MeshBuilder mb = new MeshBuilder();
        while (!stop) {
            Job j;
            try {
                j = jobs.take();
            } catch (InterruptedException e) {
                return;
            }
            if (stop) return;
            try {
                if (j.kind == 2) {
                    buildStatics();
                    continue;
                }
                Result r = new Result();
                r.kind = j.kind;
                r.a = j.a;
                r.b = j.b;
                r.lod = j.lod;
                if (j.kind == 1) {
                    mb.clear();
                    for (int a = 0; a < 4; a++) {
                        for (int c = 0; c < 4; c++) tb.add(tb.scan(j.a * 4 + a, j.b * 4 + c), 3, false, low, mb);
                    }
                } else {
                    tb.build(tb.scan(j.a, j.b), j.lod, j.lod < 2, low, mb);
                }
                r.v = mb.triangles() == 0 ? null : mb.toArray();
                done.add(r);
            } catch (RuntimeException e) {
                android.util.Log.w("FishDress", "job failed: " + e);
            }
        }
    }

    private void buildStatics() {
        Map<Long, MeshBuilder> cellMeshes = new HashMap<>();
        for (BuildingBuilder.Building b : BuildingBuilder.parse(world.buildingsJson)) {
            long k = ((long) Math.floor(b.cx / 128f)) * 100000L + (long) Math.floor(b.cz / 128f);
            MeshBuilder m = cellMeshes.get(k);
            if (m == null) {
                m = new MeshBuilder();
                cellMeshes.put(k, m);
            }
            BuildingBuilder.build(b, ground, true, m);
        }
        for (MeshBuilder m : cellMeshes.values()) emitStatic(m, KIND_BUILDINGS);
        MeshBuilder p = new MeshBuilder();
        for (Pier pier : piers) PierBuilder.build(pier, p);
        emitStatic(p, KIND_PIER);
        if (world.hotelGroundY > 1f) {
            MeshBuilder h = new MeshBuilder();
            HotelMesh.build(world.hotelX, world.hotelZ, world.hotelPadY(), h);
            emitStatic(h, KIND_HOTEL);
        }
    }

    private void emitStatic(MeshBuilder m, int kind) {
        if (m.triangles() == 0) return;
        Result r = new Result();
        r.kind = 2;
        r.staticKind = kind;
        r.v = m.toArray();
        done.add(r);
    }

    private static int tileIdx(int ti, int tj) {
        int a = ti + HALF, b = tj + HALF;
        return a < 0 || b < 0 || a >= GRID || b >= GRID ? -1 : a * GRID + b;
    }

    private static int cellIdx(int ci, int cj) {
        int a = ci + CELL_HALF, b = cj + CELL_HALF;
        return a < 0 || b < 0 || a >= CELLS || b >= CELLS ? -1 : a * CELLS + b;
    }

    private Batch upload(Result r) {
        Batch b = new Batch();
        b.born = r.kind == 2 ? -100f : now;
        b.used = frameNo;
        b.kind = r.staticKind;
        if (r.v != null) {
            b.n = r.v.length / MeshBuilder.STRIDE;
            b.bytes = r.v.length * 4;
            if (staging.capacity() < b.bytes) staging = ByteBuffer.allocateDirect(b.bytes + (1 << 18)).order(ByteOrder.nativeOrder());
            staging.clear();
            FloatBuffer fb = staging.asFloatBuffer();
            fb.put(r.v).position(0);
            int[] id = new int[1];
            GLES20.glGenBuffers(1, id, 0);
            b.vbo = id[0];
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, b.vbo);
            GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, b.bytes, fb, GLES20.GL_STATIC_DRAW);
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
            float x0 = 1e9f, y0 = 1e9f, z0 = 1e9f, x1 = -1e9f, y1 = -1e9f, z1 = -1e9f;
            for (int i = 0; i < r.v.length; i += MeshBuilder.STRIDE) {
                x0 = Math.min(x0, r.v[i]);
                x1 = Math.max(x1, r.v[i]);
                y0 = Math.min(y0, r.v[i + 1]);
                y1 = Math.max(y1, r.v[i + 1]);
                z0 = Math.min(z0, r.v[i + 2]);
                z1 = Math.max(z1, r.v[i + 2]);
            }
            b.cx = (x0 + x1) * 0.5f;
            b.cy = (y0 + y1) * 0.5f;
            b.cz = (z0 + z1) * 0.5f;
            float dx = x1 - x0, dy = y1 - y0, dz = z1 - z0;
            b.r = 0.5f * (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            bytes += b.bytes;
        }
        return b;
    }

    private void takeResult(Result r) {
        Batch b = upload(r);
        if (r.kind == 2) {
            statics.add(b);
        } else if (r.kind == 1) {
            int i = cellIdx(r.a, r.b);
            if (i >= 0) {
                if (cells[i] != null) {
                    bytes -= cells[i].bytes;
                    free(cells[i]);
                }
                cells[i] = b;
                cellPend[i] = false;
            }
            pending--;
        } else {
            int i = tileIdx(r.a, r.b);
            if (i >= 0) {
                if (tiles[r.lod][i] != null) {
                    bytes -= tiles[r.lod][i].bytes;
                    free(tiles[r.lod][i]);
                }
                tiles[r.lod][i] = b;
                pend[r.lod][i] = false;
            }
            pending--;
        }
    }

    /** Frees the tiles nobody has asked for lately when the cache is over its byte cap. */
    private void evict() {
        long cap = low ? BYTES_LOW : BYTES_HIGH;
        int guard = 0;
        while (bytes > cap && guard++ < 6) {
            int bl = -1, bi = -1;
            long oldest = frameNo - 60;
            for (int l = 0; l < 3; l++) {
                for (int i = 0; i < GRID * GRID; i++) {
                    Batch b = tiles[l][i];
                    if (b != null && b.used < oldest) {
                        oldest = b.used;
                        bl = l;
                        bi = i;
                    }
                }
            }
            if (bl < 0) return;
            bytes -= tiles[bl][bi].bytes;
            free(tiles[bl][bi]);
            tiles[bl][bi] = null;
        }
    }

    private boolean request(int kind, int a, int b, int lod) {
        if (pending >= MAX_PENDING) return false;
        pending++;
        jobs.offer(new Job(kind, a, b, lod));
        return true;
    }

    private static float sm(float a, float b, float x) {
        float t = Math.max(0f, Math.min(1f, (x - a) / (b - a)));
        return t * t * (3f - 2f * t);
    }

    private static final String VS =
            "uniform mat4 uVp;\n"
            + "uniform vec3 uEye;\n"
            + "uniform float uFogNear;\n"
            + "uniform float uFogFar;\n"
            + "attribute vec3 aPos;\n"
            + "attribute vec3 aCol;\n"
            + "varying vec3 vCol;\n"
            + "varying float vFog;\n"
            + "void main() {\n"
            + "  vCol = aCol;\n"
            + "  float d = length(aPos - uEye);\n"
            + "  float f = clamp((d - uFogNear) / (uFogFar - uFogNear), 0.0, 1.0);\n"
            + "  vFog = f * f;\n"
            + "  gl_Position = uVp * vec4(aPos, 1.0);\n"
            + "}\n";

    private static final String FS =
            "precision mediump float;\n"
            + "uniform vec3 uFogColor;\n"
            + "uniform vec3 uTint;\n"
            + "#ifdef DITHER\n"
            + "uniform vec2 uBand;\n"
            + "#endif\n"
            + "varying vec3 vCol;\n"
            + "varying float vFog;\n"
            + "void main() {\n"
            + "#ifdef DITHER\n"
            + "  float n = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715))));\n"
            + "  if (n < uBand.x || n >= uBand.y) discard;\n"
            + "#endif\n"
            + "  gl_FragColor = vec4(mix(vCol * uTint, uFogColor, vFog), 1.0);\n"
            + "}\n";

    private boolean init() {
        progO = GlUtil.program(VS, FS, "aPos", "aCol");
        progD = GlUtil.program(VS, "#define DITHER\n" + FS, "aPos", "aCol");
        if (progO == 0 || progD == 0) return false;
        String[] names = {"uVp", "uEye", "uFogNear", "uFogFar", "uFogColor", "uTint"};
        for (int i = 0; i < names.length; i++) {
            uO[i] = GlUtil.loc(progO, names[i]);
            uD[i] = GlUtil.loc(progD, names[i]);
        }
        uD[6] = GlUtil.loc(progD, "uBand");
        return true;
    }

    private void setUniforms(int[] u, float[] vp, float ex, float ey, float ez, SkyLook look, float[] tint) {
        GLES20.glUniformMatrix4fv(u[0], 1, false, vp, 0);
        GLES20.glUniform3f(u[1], ex, ey, ez);
        GLES20.glUniform1f(u[2], look.fogNear);
        GLES20.glUniform1f(u[3], look.fogFar);
        GLES20.glUniform3fv(u[4], 1, look.horizon, 0);
        GLES20.glUniform3f(u[5], tint[0], tint[1], tint[2]);
    }

    private void drawBatch(Batch b) {
        if (b.vbo == 0 || b.n == 0) return;
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, b.vbo);
        GLES20.glVertexAttribPointer(0, 3, GLES20.GL_FLOAT, false, 24, 0);
        GLES20.glVertexAttribPointer(1, 3, GLES20.GL_FLOAT, false, 24, 12);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, b.n);
        tris += b.n / 3;
    }

    /** Queues a batch for drawing in the interval [lo, hi) of the dither (the opaque list when it covers everything). */
    private void queue(Batch b, float lo, float hi) {
        if (b == null || b.n == 0 || hi - lo < 0.003f) return;
        if (lo <= 0.001f && hi >= 0.995f) {
            if (on < ob.length) ob[on++] = b;
        } else if (dn < db.length) {
            db[dn] = b;
            dLo[dn] = lo;
            dHi[dn] = hi;
            dn++;
        }
    }

    private float fade(Batch b) {
        return Math.max(0f, Math.min(1f, (now - b.born) / FADE_IN_S));
    }

    /**
     * Draws the dressing with its own shader.
     * @param f the frame (birds, shadows, time, tint)
     * @param vp view-projection
     * @param ex eye x
     * @param ey eye y
     * @param ez eye z
     * @param look fog and sky colours
     * @return the number of draw calls
     */
    int draw(FishFrame f, float[] vp, float ex, float ey, float ez, SkyLook look) {
        if (progO == 0 && !init()) return 0;
        frameNo++;
        now = f.time;
        tris = 0;
        drawn = 0;
        on = 0;
        dn = 0;
        int calls = 0;
        startWorker();
        if (!staticsRequested) {
            staticsRequested = true;
            jobs.offer(new Job(2, 0, 0, 0));
        }
        int upBytes = 0;
        Result r;
        while (upBytes < UPLOAD_BYTES && (r = done.poll()) != null) {
            takeResult(r);
            upBytes += r.v == null ? 0 : r.v.length * 4;
        }
        frustum.set(vp);

        // look a little ahead of the camera, so the tiles it is going to need are built first
        float fx = f.targetX - ex, fz = f.targetZ - ez, fl = (float) Math.sqrt(fx * fx + fz * fz);
        float px = fl > 1e-3f ? ex + fx / fl * 90f : ex, pz = fl > 1e-3f ? ez + fz / fl * 90f : ez;
        int ci = (int) Math.floor(px / TileBuilder.SIZE), cj = (int) Math.floor(pz / TileBuilder.SIZE);
        int[] budget = low ? TRIS_LOW : TRIS_HIGH;
        int used0 = 0, used01 = 0, used2 = 0, requests = 0;

        for (int q = 0; q < offI.length; q++) {
            int ti = ci + offI[q], tj = cj + offJ[q];
            int idx = tileIdx(ti, tj);
            if (idx < 0) continue;
            float tcx = (ti + 0.5f) * TileBuilder.SIZE, tcz = (tj + 0.5f) * TileBuilder.SIZE;
            if (tcx * tcx + tcz * tcz > 1800f * 1800f) continue;
            float dx = tcx - ex, dz = tcz - ez, d = (float) Math.sqrt(dx * dx + dz * dz);
            if (d > B23_B + 60f) continue;
            // the far stands decide for a whole 256 m cell, so the tiles of a cell fade out together
            int cI = Math.floorDiv(ti, 4), cJ = Math.floorDiv(tj, 4);
            float ccx = (cI * 4 + 2) * TileBuilder.SIZE, ccz = (cJ * 4 + 2) * TileBuilder.SIZE;
            float dc = (float) Math.sqrt((ccx - ex) * (ccx - ex) + (ccz - ez) * (ccz - ez));
            float c23 = sm(B23_A, B23_B, dc);
            if (c23 >= 0.999f) continue;
            if (d > 110f && !frustum.sphere(tcx, 45f, tcz, 110f)) continue;
            float c01 = sm(B01_A, B01_B, d), c12 = sm(B12_A, B12_B, d);
            float w0 = 1f - c01, w1 = c01 * (1f - c12), w2 = c12 * (1f - c23);
            Batch b0 = tiles[0][idx], b1 = tiles[1][idx], b2 = tiles[2][idx];
            if (requests < REQUESTS_PER_FRAME) {
                if (w0 > 0.01f && b0 == null && !pend[0][idx] && request(0, ti, tj, 0)) {
                    pend[0][idx] = true;
                    requests++;
                } else if (w1 > 0.01f && b1 == null && !pend[1][idx] && request(0, ti, tj, 1)) {
                    pend[1][idx] = true;
                    requests++;
                } else if (w2 > 0.01f && b2 == null && !pend[2][idx] && request(0, ti, tj, 2)) {
                    pend[2][idx] = true;
                    requests++;
                }
            }
            if (b0 != null) b0.used = frameNo;
            if (b1 != null) b1.used = frameNo;
            if (b2 != null) b2.used = frameNo;
            // how much of each level can be drawn: it must exist, have faded in and fit the triangle budget; what a level cannot take falls to the next
            float a0 = b0 == null ? 0f : fade(b0), a1 = b1 == null ? 0f : fade(b1), a2 = b2 == null ? 0f : fade(b2);
            if (b0 != null && (used0 + b0.tris() > budget[0] || used01 + b0.tris() > budget[1])) a0 = 0f;
            if (b1 != null && used01 + b1.tris() > budget[1]) a1 = 0f;
            if (b2 != null && used2 + b2.tris() > budget[2]) a2 = 0f;
            float e0 = w0 * a0;
            float e1 = (w1 + (w0 - e0)) * a1;
            float e2 = (w2 + (w1 + w0 - e0 - e1)) * a2;
            e2 = Math.min(e2, 1f - c23);
            float lo = 0f;
            if (e0 > 0.003f && b0 != null) {
                queue(b0, lo, lo + e0);
                lo += e0;
                used0 += b0.tris();
                used01 += b0.tris();
            }
            if (e1 > 0.003f && b1 != null) {
                queue(b1, lo, lo + e1);
                lo += e1;
                used01 += b1.tris();
            }
            if (e2 > 0.003f && b2 != null) {
                queue(b2, lo, lo + e2);
                used2 += b2.tris();
            }
            drawn++;
        }

        // the far stands, in 256 m cells
        for (int cI = -CELL_HALF; cI < CELL_HALF; cI++) {
            for (int cJ = -CELL_HALF; cJ < CELL_HALF; cJ++) {
                float ccx = (cI * 4 + 2) * TileBuilder.SIZE, ccz = (cJ * 4 + 2) * TileBuilder.SIZE;
                if (ccx * ccx + ccz * ccz > 1900f * 1900f) continue;
                float dc = (float) Math.sqrt((ccx - ex) * (ccx - ex) + (ccz - ez) * (ccz - ez));
                if (dc < 600f || dc > FAR_OUT_B + 200f) continue;
                int ci2 = cellIdx(cI, cJ);
                if (ci2 < 0) continue;
                Batch b = cells[ci2];
                if (b == null && !cellPend[ci2] && requests < REQUESTS_PER_FRAME + 1 && request(1, cI, cJ, 3)) {
                    cellPend[ci2] = true;
                    requests++;
                }
                float wt = sm(B23_A, B23_B, dc) * (1f - sm(FAR_OUT_A, FAR_OUT_B, dc));
                if (b == null || wt < 0.003f) continue;
                if (!frustum.sphere(b.cx, b.cy, b.cz, b.r)) continue;
                queue(b, 0f, wt * fade(b));
            }
        }

        // buildings, piers, hotel
        for (int i = 0; i < statics.size(); i++) {
            Batch b = statics.get(i);
            float dx = b.cx - ex, dz = b.cz - ez, d = (float) Math.sqrt(dx * dx + dz * dz);
            float range = b.kind == KIND_HOTEL ? 3000f : (b.kind == KIND_PIER ? PIER_RANGE : BLD_B);
            if (d - b.r > range) continue;
            if (!frustum.sphere(b.cx, b.cy, b.cz, b.r)) continue;
            if (b.kind == KIND_BUILDINGS) queue(b, 0f, 1f - sm(BLD_A, BLD_B, d - b.r * 0.5f));
            else queue(b, 0f, 1f);
        }

        // opaque pass
        GLES20.glUseProgram(progO);
        setUniforms(uO, vp, ex, ey, ez, look, f.tint);
        GLES20.glEnableVertexAttribArray(0);
        GLES20.glEnableVertexAttribArray(1);
        for (int i = 0; i < on; i++) {
            drawBatch(ob[i]);
            calls++;
        }

        // birds
        if (f.birdN > 0) {
            bm.clear();
            for (int i = 0; i < f.birdN; i++) {
                int o = i * Birds.F;
                if (f.bird[o + 5] > 0.5f) BirdMesh.loon(f.bird[o], f.bird[o + 1], f.bird[o + 2], f.bird[o + 3], bm);
                else BirdMesh.gull(f.bird[o], f.bird[o + 1], f.bird[o + 2], f.bird[o + 3], low ? 0f : (float) Math.sin(f.bird[o + 4]), bm);
            }
            int floats = Math.min(bm.vertexCount() * MeshBuilder.STRIDE, birdBuf.capacity());
            birdBuf.clear();
            birdBuf.put(bm.raw(), 0, floats);
            drawClient(birdBuf, floats / MeshBuilder.STRIDE);
            calls++;
        }

        // school shadows: flat dark fish a little under the surface (the water is translucent over them)
        if (f.shadowN > 0) {
            fallBuf.clear();
            int sv = 0;
            for (int i = 0; i < f.shadowN && sv < 12 * 9; i++) {
                int o = i * FishFrame.SHADOW_F;
                float a = f.shadow[o + 3], len = f.shadow[o + 4];
                float cr = 0.30f + (0.05f - 0.30f) * a, cg = 0.46f + (0.10f - 0.46f) * a, cb = 0.50f + (0.14f - 0.50f) * a;
                float sn = (float) Math.sin(f.shadow[o + 2]), cs = (float) Math.cos(f.shadow[o + 2]);
                sv += fishTri(f.shadow[o], f.shadow[o + 1], sn, cs, len, 0f, 0.5f, -0.2f, 0.12f, 0.2f, 0.12f, cr, cg, cb)
                        + fishTri(f.shadow[o], f.shadow[o + 1], sn, cs, len, -0.2f, 0.12f, 0.2f, 0.12f, 0f, -0.3f, cr, cg, cb)
                        + fishTri(f.shadow[o], f.shadow[o + 1], sn, cs, len, 0f, -0.26f, -0.26f, -0.5f, 0.26f, -0.5f, cr, cg, cb);
            }
            drawClient(fallBuf, sv);
            calls++;
        }

        // waterfalls: a camera-facing strip with bands that run down
        rumble = 0f;
        int fv = 0;
        fallBuf.clear();
        for (int i = 0; i < falls; i++) {
            float dx = fallX[i] - ex, dz = fallZ[i] - ez, d = (float) Math.sqrt(dx * dx + dz * dz);
            float v = 1f - d / 450f;
            if (v > 0f) rumble = Math.max(rumble, v * v);
            if (d > 2200f || !frustum.sphere(fallX[i], (fallTop[i] + fallBottom[i]) * 0.5f, fallZ[i], 30f)) continue;
            float nx = d > 1e-3f ? -dz / d : 1f, nz = d > 1e-3f ? dx / d : 0f;   // across the view direction
            float hw = 3.6f, top = fallTop[i], bot = fallBottom[i], seg = (top - bot) / FALL_SEGS;
            for (int s = 0; s < FALL_SEGS; s++) {
                float y0 = top - s * seg, y1 = y0 - seg;
                float k = 0.5f + 0.5f * (float) Math.sin((y0 * 0.9f) + f.time * 7f + i * 2f);
                float r0 = 0.74f + 0.2f * k, g0 = 0.84f + 0.13f * k, b0 = 0.92f + 0.07f * k;
                float x0 = fallX[i] - nx * hw, z0 = fallZ[i] - nz * hw, x1 = fallX[i] + nx * hw, z1 = fallZ[i] + nz * hw;
                fv += putVert(x0, y0, z0, r0, g0, b0) + putVert(x1, y0, z1, r0, g0, b0) + putVert(x0, y1, z0, r0, g0, b0)
                        + putVert(x1, y0, z1, r0, g0, b0) + putVert(x1, y1, z1, r0, g0, b0) + putVert(x0, y1, z0, r0, g0, b0);
            }
        }
        if (fv > 0) {
            drawClient(fallBuf, fv);
            calls++;
        }

        // dithered pass: levels trading places, meshes fading in, the far forest and the buildings fading out
        if (dn > 0) {
            GLES20.glUseProgram(progD);
            setUniforms(uD, vp, ex, ey, ez, look, f.tint);
            GLES20.glEnableVertexAttribArray(0);
            GLES20.glEnableVertexAttribArray(1);
            for (int i = 0; i < dn; i++) {
                GLES20.glUniform2f(uD[6], dLo[i], dHi[i]);
                drawBatch(db[i]);
                calls++;
            }
        }
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glDisableVertexAttribArray(1);
        GLES20.glDisableVertexAttribArray(0);
        evict();
        return calls;
    }

    /** One triangle of a fish shadow (local x across, y forward in units of the length), 0.3 m under the surface. */
    private int fishTri(float cx, float cz, float sn, float cs, float len, float x0, float y0, float x1, float y1, float x2, float y2, float r, float g, float b) {
        putVert(cx + (x0 * cs + y0 * sn) * len, -0.3f, cz + (-x0 * sn + y0 * cs) * len, r, g, b);
        putVert(cx + (x1 * cs + y1 * sn) * len, -0.3f, cz + (-x1 * sn + y1 * cs) * len, r, g, b);
        putVert(cx + (x2 * cs + y2 * sn) * len, -0.3f, cz + (-x2 * sn + y2 * cs) * len, r, g, b);
        return 3;
    }

    private int putVert(float x, float y, float z, float r, float g, float b) {
        fallBuf.put(x).put(y).put(z).put(r).put(g).put(b);
        return 1;
    }

    private void drawClient(FloatBuffer fb, int verts) {
        if (verts <= 0) return;
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        fb.position(0);
        GLES20.glVertexAttribPointer(0, 3, GLES20.GL_FLOAT, false, 24, fb);
        fb.position(3);
        GLES20.glVertexAttribPointer(1, 3, GLES20.GL_FLOAT, false, 24, fb);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, verts);
        fb.position(0);
        tris += verts / 3;
    }
}
