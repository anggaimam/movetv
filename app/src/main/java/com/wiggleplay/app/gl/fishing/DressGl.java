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
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * The lake dressing on the GL thread: trees and shore props in 64 m tiles (built on a worker, three levels of detail, a byte-capped
 * cache), the buildings in 128 m cells, the piers, the hotel, the birds and the waterfalls. Everything is drawn with the terrain
 * program (vertex colours with the light baked in), so there is no extra shader. Call {@link #draw} with that program bound.
 */
final class DressGl {
    /** Distances of the three tree levels, metres (tile centre). */
    static final float LOD0 = 70f, LOD1 = 250f, LOD2 = 720f;
    /** Instance caps per level (trees and props). */
    private static final int[] CAP_HIGH = {24, 220, 700}, CAP_LOW = {12, 110, 350};
    private static final long BYTES_HIGH = 28L << 20, BYTES_LOW = 14L << 20;
    private static final int MAX_PENDING = 5, UPLOADS_PER_FRAME = 2;
    private static final float TILE_R = 70f, CELL = 128f, STATIC_RANGE = 1700f;
    private static final int FALL_SEGS = 24;

    private static final class Batch {
        int vbo, n, lod, instances, bytes;
        float cx, cy, cz, r;
        long used;
    }

    private static final class Job {
        final int ti, tj, lod;
        final boolean statics;

        Job(int ti, int tj, int lod, boolean statics) {
            this.ti = ti;
            this.tj = tj;
            this.lod = lod;
            this.statics = statics;
        }
    }

    private static final class Result {
        long key;
        float[] v;
        int instances, lod;
        boolean statics;
    }

    private final WorldData world;
    private final WorldGround ground;
    private final List<Pier> piers;
    private final LinkedBlockingQueue<Job> jobs = new LinkedBlockingQueue<>();
    private final ConcurrentLinkedQueue<Result> done = new ConcurrentLinkedQueue<>();
    private final Map<Long, Batch> tiles = new HashMap<>();
    private final HashSet<Long> pending = new HashSet<>();
    private final List<Batch> statics = new ArrayList<>();
    private final ViewFrustum frustum = new ViewFrustum();
    private final int[] used = new int[3];
    private int[] order = new int[1400];
    private int[] cand = new int[1400];
    private float[] dist = new float[1400];
    private final MeshBuilder bm = new MeshBuilder();
    private FloatBuffer birdBuf, fallBuf;
    private final float[] fallTop, fallBottom, fallX, fallZ;
    private final int falls;
    private Thread worker;
    private volatile boolean stop;
    private volatile boolean low;
    private boolean staticsRequested;
    private long frameNo, bytes;
    private int tris, drawn;
    private float rumble;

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
        tiles.clear();
        statics.clear();
        pending.clear();
        bytes = 0;
        staticsRequested = false;
    }

    void unload() {
        for (Batch b : tiles.values()) free(b);
        for (Batch b : statics) free(b);
        tiles.clear();
        statics.clear();
        pending.clear();
        bytes = 0;
        stop = true;
        jobs.offer(new Job(0, 0, 0, false));
        worker = null;
        staticsRequested = false;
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
                if (j.statics) {
                    buildStatics();
                } else {
                    TileBuilder.Tile t = tb.scan(j.ti, j.tj);
                    tb.build(t, j.lod, j.lod < 2, low, mb);
                    Result r = new Result();
                    r.key = key(j.ti, j.tj, j.lod);
                    r.lod = j.lod;
                    r.instances = t.instances[j.lod] + (j.lod < 2 ? t.propCount : 0);
                    r.v = mb.triangles() == 0 ? null : mb.toArray();
                    done.add(r);
                }
            } catch (RuntimeException e) {
                android.util.Log.w("FishDress", "job failed: " + e);
            }
        }
    }

    private void buildStatics() {
        Map<Long, MeshBuilder> cells = new HashMap<>();
        for (BuildingBuilder.Building b : BuildingBuilder.parse(world.buildingsJson)) {
            long k = key((int) Math.floor(b.cx / CELL), (int) Math.floor(b.cz / CELL), 0);
            MeshBuilder m = cells.get(k);
            if (m == null) {
                m = new MeshBuilder();
                cells.put(k, m);
            }
            BuildingBuilder.build(b, ground, true, m);
        }
        for (MeshBuilder m : cells.values()) emitStatic(m);
        MeshBuilder p = new MeshBuilder();
        for (Pier pier : piers) PierBuilder.build(pier, p);
        emitStatic(p);
        if (world.hotelGroundY > 1f) {
            MeshBuilder h = new MeshBuilder();
            HotelMesh.build(world.hotelX, world.hotelZ, world.hotelGroundY, h);
            emitStatic(h);
        }
    }

    private void emitStatic(MeshBuilder m) {
        if (m.triangles() == 0) return;
        Result r = new Result();
        r.statics = true;
        r.v = m.toArray();
        done.add(r);
    }

    private static long key(int ti, int tj, int lod) {
        return (((long) (ti + 2048)) * 4096L + (tj + 2048)) * 4L + lod;
    }

    private void upload(Result r) {
        Batch b = new Batch();
        b.lod = r.lod;
        b.instances = r.instances;
        if (r.v != null) {
            b.n = r.v.length / MeshBuilder.STRIDE;
            b.bytes = r.v.length * 4;
            int[] id = new int[1];
            GLES20.glGenBuffers(1, id, 0);
            b.vbo = id[0];
            FloatBuffer fb = ByteBuffer.allocateDirect(b.bytes).order(ByteOrder.nativeOrder()).asFloatBuffer();
            fb.put(r.v).position(0);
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
        b.used = frameNo;
        if (r.statics) {
            statics.add(b);
        } else {
            Batch old = tiles.put(r.key, b);
            if (old != null) {
                bytes -= old.bytes;
                free(old);
            }
            pending.remove(r.key);
        }
    }

    private void evict() {
        long cap = low ? BYTES_LOW : BYTES_HIGH;
        int guard = 0;
        while (bytes > cap && guard++ < 6) {
            Long worst = null;
            long oldest = frameNo - 2;
            for (Map.Entry<Long, Batch> e : tiles.entrySet()) {
                if (e.getValue().used < oldest) {
                    oldest = e.getValue().used;
                    worst = e.getKey();
                }
            }
            if (worst == null) return;
            Batch b = tiles.remove(worst);
            bytes -= b.bytes;
            free(b);
        }
    }

    private void setPointers(int offset) {
        GLES20.glVertexAttribPointer(0, 3, GLES20.GL_FLOAT, false, 24, offset);
        GLES20.glVertexAttribPointer(1, 3, GLES20.GL_FLOAT, false, 24, offset + 12);
    }

    private void drawBatch(Batch b) {
        if (b.vbo == 0 || b.n == 0) return;
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, b.vbo);
        setPointers(0);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, b.n);
        tris += b.n / 3;
    }

    /**
     * Draws the dressing. The terrain program must be bound with its uniforms set.
     * @param f the frame (birds, time)
     * @param vp view-projection
     * @param ex eye x
     * @param ey eye y
     * @param ez eye z
     * @return the number of draw calls
     */
    int draw(FishFrame f, float[] vp, float ex, float ey, float ez) {
        frameNo++;
        tris = 0;
        drawn = 0;
        int calls = 0;
        startWorker();
        if (!staticsRequested) {
            staticsRequested = true;
            jobs.offer(new Job(0, 0, 0, true));
        }
        int up = 0;
        Result r;
        while (up < UPLOADS_PER_FRAME && (r = done.poll()) != null) {
            upload(r);
            up++;
        }
        frustum.set(vp);
        GLES20.glEnableVertexAttribArray(0);
        GLES20.glEnableVertexAttribArray(1);

        // buildings, piers, hotel
        for (int i = 0; i < statics.size(); i++) {
            Batch b = statics.get(i);
            float dx = b.cx - ex, dz = b.cz - ez;
            if (dx * dx + dz * dz > (STATIC_RANGE + b.r) * (STATIC_RANGE + b.r)) continue;
            if (!frustum.sphere(b.cx, b.cy, b.cz, b.r)) continue;
            drawBatch(b);
            calls++;
        }

        // trees and shore props, nearest tile first
        int[] caps = low ? CAP_LOW : CAP_HIGH;
        used[0] = used[1] = used[2] = 0;
        int ci = (int) Math.floor(ex / TileBuilder.SIZE), cj = (int) Math.floor(ez / TileBuilder.SIZE);
        int rad = (int) Math.ceil(LOD2 / TileBuilder.SIZE) + 1;
        int n = 0;
        for (int a = -rad; a <= rad; a++) {
            for (int c = -rad; c <= rad; c++) {
                int ti = ci + a, tj = cj + c;
                float cx = (ti + 0.5f) * TileBuilder.SIZE, cz = (tj + 0.5f) * TileBuilder.SIZE;
                float dx = cx - ex, dz = cz - ez, d = (float) Math.sqrt(dx * dx + dz * dz);
                if (d > LOD2 + 20f || n >= cand.length) continue;
                if (cx * cx + cz * cz > 1700f * 1700f) continue;   // the far ring has no trees beyond the play circle
                if (d > 90f && !frustum.sphere(cx, 40f, cz, 130f)) continue;
                cand[n] = ((ti + 2048) << 12) | (tj + 2048);
                dist[n] = d;
                n++;
            }
        }
        for (int i = 0; i < n; i++) order[i] = i;
        for (int gap = n / 2; gap > 0; gap /= 2) {      // shell sort by distance, no allocation
            for (int i = gap; i < n; i++) {
                int t = order[i];
                float dv = dist[t];
                int j = i;
                while (j >= gap && dist[order[j - gap]] > dv) {
                    order[j] = order[j - gap];
                    j -= gap;
                }
                order[j] = t;
            }
        }
        int requests = 0;
        for (int q = 0; q < n; q++) {
            int idx = order[q];
            int ti = (cand[idx] >> 12) - 2048, tj = (cand[idx] & 4095) - 2048;
            float d = dist[idx];
            int want = d < LOD0 ? 0 : (d < LOD1 ? 1 : 2);
            Batch b = tiles.get(key(ti, tj, want));
            if (b == null) {
                long k = key(ti, tj, want);
                if (requests < 2 && pending.size() < MAX_PENDING && !pending.contains(k)) {
                    pending.add(k);
                    jobs.offer(new Job(ti, tj, want, false));
                    requests++;
                }
                for (int alt = 1; alt < 3 && b == null; alt++) {
                    b = tiles.get(key(ti, tj, (want + alt) % 3));
                    if (b != null && Math.abs(b.lod - want) > 1) b = null;
                }
                if (b == null) continue;
            }
            b.used = frameNo;
            if (b.n == 0) continue;
            if (used[b.lod] + b.instances > caps[b.lod]) continue;
            if (d > 90f && !frustum.sphere(b.cx, b.cy, b.cz, b.r)) continue;
            used[b.lod] += b.instances;
            drawBatch(b);
            drawn++;
            calls++;
        }
        evict();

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
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glDisableVertexAttribArray(1);
        GLES20.glDisableVertexAttribArray(0);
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
