package com.wiggleplay.app.gl.fishing;

import android.opengl.GLES20;

import com.wiggleplay.app.games.fishing.world.WorldData;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The chunked terrain: picks the level of every chunk ({@link ChunkLod}, with the triangle budget), builds missing chunk meshes on
 * one worker thread ({@link ChunkBuilder}, nearest first, at most {@link #MAX_IN_FLIGHT} at a time), uploads at most one finished mesh per
 * frame, keeps the 160 most recently used meshes of levels 0..2 (the cheap levels 3 and 4 all stay), culls chunks by a sphere test and draws.
 * While the wanted level of a chunk is still being built, a mesh of another level of the same chunk is drawn if there is one.
 * All methods except the worker are for the GL thread.
 */
public final class ChunkTerrain {
    /** Meshes of levels 0..2 kept on the GPU. */
    public static final int CACHE = 160;
    /** Builds running at once. */
    public static final int MAX_IN_FLIGHT = 4;
    private static final float PREFETCH_M = 300f;
    private static final float READY_M = 250f;

    private static final class Gpu {
        int vbo, ibo, indexCount;
        long used;
    }

    private final WorldData wd;
    private final ChunkLod lod;
    private final FishStats stats;
    private final ViewFrustum frustum = new ViewFrustum();
    private final int slots;
    private final Gpu[] gpu;
    private final boolean[] requested;
    private final ArrayList<Integer> resident = new ArrayList<>();   // keys of levels 0..2 on the GPU
    private final ConcurrentLinkedQueue<ChunkMesh> done = new ConcurrentLinkedQueue<>();
    private final AtomicInteger inFlight = new AtomicInteger();
    private volatile ExecutorService worker;
    private final int[] reqKey = new int[MAX_IN_FLIGHT];
    private final float[] reqDist = new float[MAX_IN_FLIGHT];
    private final int[] one = new int[1];
    private ByteBuffer vstage, istage;
    /** Chunks per side of a merged far block: 4x4 chunks at the coarsest level are drawn as one mesh (one draw call). */
    private static final int B = 4;
    private final int nb;
    private final Gpu[] blockGpu;
    private final boolean[] blockReq;
    private final boolean[] covered;
    private final int[][] blockOff;
    private final java.util.concurrent.ConcurrentHashMap<Integer, int[]> offsetsIn = new java.util.concurrent.ConcurrentHashMap<>();
    private int blocksLoaded, blocksWanted;
    private final ConcurrentLinkedQueue<ChunkMesh> doneBlocks = new ConcurrentLinkedQueue<>();
    private long frameNo;
    private int builds, visibleTris, draws, pendingNear;
    private int budget = 24000;
    private volatile boolean stopped;
    private final TerrainTexture texture;

    /** @return the baked colour texture of the ground */
    public TerrainTexture texture() {
        return texture;
    }

    /**
     * Creates the terrain (no GL calls yet).
     * @param wd the world
     * @param stats where the build time goes
     */
    public ChunkTerrain(final WorldData wd, final FishStats stats) {
        this.wd = wd;
        this.stats = stats;
        lod = new ChunkLod(wd);
        texture = new TerrainTexture(wd);
        texture.start();
        slots = lod.n * lod.n * ChunkLod.LEVELS;
        nb = lod.n / B;
        blockGpu = new Gpu[nb * nb];
        blockReq = new boolean[nb * nb];
        covered = new boolean[lod.n * lod.n];
        blockOff = new int[nb * nb][];
        for (int bj = 0; bj < nb; bj++) {
            for (int bi = 0; bi < nb; bi++) {
                boolean any = false;
                for (int q = 0; q < B * B; q++) any |= lod.inPlay(bi * B + q % B, bj * B + q / B);
                if (any) blocksWanted++;
            }
        }
        gpu = new Gpu[slots];
        requested = new boolean[slots];
        worker = newPool();
    }

    private static ExecutorService newPool() {
        return Executors.newFixedThreadPool(3, new ThreadFactory() {
            @Override
            public Thread newThread(Runnable r) {
                Thread t = new Thread(r, "fish-chunks");
                t.setDaemon(true);
                t.setPriority(Thread.NORM_PRIORITY - 1);
                return t;
            }
        });
    }

    /** The worker pool; after {@link #unload} the terrain can be drawn again (the lake is entered again), so a stopped pool is replaced. */
    private ExecutorService pool() {
        ExecutorService w = worker;
        if (w.isShutdown()) {
            synchronized (this) {
                if (worker.isShutdown()) {
                    worker = newPool();
                    stopped = false;
                }
                w = worker;
            }
        }
        return w;
    }

    /**
     * Sets the triangle budget.
     * @param tris 45000 in High, 30000 in Low
     */
    public void setBudget(int tris) {
        budget = tris;
    }

    private int key(int ci, int cj, int level) {
        return (cj * lod.n + ci) * ChunkLod.LEVELS + level;
    }

    /** Frees the GPU objects of a lost context (the CPU side stays). */
    public void onContextLost() {
        texture.onContextLost();
        for (int i = 0; i < slots; i++) {
            gpu[i] = null;
            requested[i] = false;
        }
        for (int i = 0; i < blockGpu.length; i++) {
            blockGpu[i] = null;
            blockOff[i] = null;
            blockReq[i] = false;
        }
        blocksLoaded = 0;
        resident.clear();
        vstage = null;
        istage = null;
    }

    /** Deletes every GPU buffer and stops the worker. */
    public void unload() {
        stopped = true;
        worker.shutdownNow();
        for (int i = 0; i < slots; i++) {
            if (gpu[i] != null) delete(gpu[i]);
            gpu[i] = null;
            requested[i] = false;
        }
        for (int i = 0; i < blockGpu.length; i++) {
            if (blockGpu[i] != null) delete(blockGpu[i]);
            blockGpu[i] = null;
            blockReq[i] = false;
        }
        resident.clear();
        done.clear();
        doneBlocks.clear();
    }

    private void delete(Gpu g) {
        one[0] = g.vbo;
        GLES20.glDeleteBuffers(1, one, 0);
        one[0] = g.ibo;
        GLES20.glDeleteBuffers(1, one, 0);
    }

    private void uploadOne() {
        ChunkMesh m = done.poll();
        if (m == null) return;
        int k = key(m.ci, m.cj, m.level);
        requested[k] = false;
        if (stopped || gpu[k] != null) return;
        if (vstage == null) {
            vstage = ByteBuffer.allocateDirect(1300 * ChunkMesh.STRIDE * 4).order(ByteOrder.nativeOrder());
            istage = ByteBuffer.allocateDirect(7000 * 2).order(ByteOrder.nativeOrder());
        }
        Gpu g = new Gpu();
        int[] ids = new int[2];
        GLES20.glGenBuffers(2, ids, 0);
        g.vbo = ids[0];
        g.ibo = ids[1];
        int vb = m.vertexCount * ChunkMesh.STRIDE * 4, ib = m.indexCount * 2;
        vstage.clear();
        vstage.asFloatBuffer().put(m.vertices, 0, m.vertexCount * ChunkMesh.STRIDE);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, g.vbo);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, vb, vstage, GLES20.GL_STATIC_DRAW);
        istage.clear();
        istage.asShortBuffer().put(m.indices);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, g.ibo);
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, ib, istage, GLES20.GL_STATIC_DRAW);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0);
        g.indexCount = m.indexCount;
        g.used = frameNo;
        gpu[k] = g;
        builds++;
        if (m.level <= 2) {
            resident.add(k);
            if (resident.size() > CACHE) evict();
        }
    }

    private void uploadBlock() {
        ChunkMesh m = doneBlocks.poll();
        if (m == null) return;
        int k = m.cj * nb + m.ci;
        blockReq[k] = false;
        if (stopped || blockGpu[k] != null) return;
        if (vstage == null) {
            vstage = ByteBuffer.allocateDirect(1300 * ChunkMesh.STRIDE * 4).order(ByteOrder.nativeOrder());
            istage = ByteBuffer.allocateDirect(7000 * 2).order(ByteOrder.nativeOrder());
        }
        Gpu g = new Gpu();
        int[] ids = new int[2];
        GLES20.glGenBuffers(2, ids, 0);
        g.vbo = ids[0];
        g.ibo = ids[1];
        vstage.clear();
        vstage.asFloatBuffer().put(m.vertices, 0, m.vertexCount * ChunkMesh.STRIDE);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, g.vbo);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, m.vertexCount * ChunkMesh.STRIDE * 4, vstage, GLES20.GL_STATIC_DRAW);
        istage.clear();
        istage.asShortBuffer().put(m.indices);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, g.ibo);
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, m.indexCount * 2, istage, GLES20.GL_STATIC_DRAW);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0);
        g.indexCount = m.indexCount;
        blockGpu[k] = g;
        blockOff[k] = offsetsIn.remove(k);
        blocksLoaded++;
        builds++;
    }

    private void requestBlock(final int bi, final int bj) {
        blockReq[bj * nb + bi] = true;
        inFlight.incrementAndGet();
        pool().execute(new Runnable() {
            @Override
            public void run() {
                try {
                    if (stopped) return;
                    ChunkBuilder builder = new ChunkBuilder(wd).setShadeOnly(true);
                    ChunkMesh[] parts = new ChunkMesh[B * B];
                    int tv = 0, ti = 0;
                    float minY = Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
                    for (int q = 0; q < B * B; q++) {
                        ChunkMesh m = builder.build(lod, bi * B + q % B, bj * B + q / B, ChunkLod.LEVELS - 1,
                                (q / B == 0 ? 1 : 0) | (q / B == B - 1 ? 2 : 0) | (q % B == 0 ? 4 : 0) | (q % B == B - 1 ? 8 : 0));
                        parts[q] = m;
                        tv += m.vertexCount;
                        ti += m.indexCount;
                        minY = Math.min(minY, m.minY);
                        maxY = Math.max(maxY, m.maxY);
                    }
                    float[] v = new float[tv * ChunkMesh.STRIDE];
                    short[] idx = new short[ti];
                    int vo = 0, io = 0, pq = 0;
                    int[] offs = new int[B * B + 1];
                    for (ChunkMesh m : parts) {
                        offs[pq++] = io;
                        System.arraycopy(m.vertices, 0, v, vo * ChunkMesh.STRIDE, m.vertexCount * ChunkMesh.STRIDE);
                        for (int i = 0; i < m.indexCount; i++) idx[io++] = (short) (m.indices[i] + vo);
                        vo += m.vertexCount;
                    }
                    offs[B * B] = io;
                    offsetsIn.put(bj * nb + bi, offs);
                    doneBlocks.add(new ChunkMesh(bi, bj, ChunkLod.LEVELS - 1, v, tv, idx, minY, maxY));
                } finally {
                    inFlight.decrementAndGet();
                }
            }
        });
    }

    private void evict() {
        int worst = -1;
        long oldest = Long.MAX_VALUE;
        for (int i = 0; i < resident.size(); i++) {
            Gpu g = gpu[resident.get(i)];
            if (g.used < oldest) {
                oldest = g.used;
                worst = i;
            }
        }
        if (worst >= 0 && oldest < frameNo) {
            int k = resident.remove(worst);
            delete(gpu[k]);
            gpu[k] = null;
        }
    }

    private void request(int ci, int cj, int level) {
        final int k = key(ci, cj, level);
        requested[k] = true;
        inFlight.incrementAndGet();
        final int fi = ci, fj = cj, fl = level;
        pool().execute(new Runnable() {
            private ChunkBuilder builder;

            @Override
            public void run() {
                try {
                    if (stopped) return;
                    if (builder == null) builder = new ChunkBuilder(wd).setShadeOnly(true);
                    long t = System.nanoTime();
                    ChunkMesh m = builder.build(lod, fi, fj, fl);
                    stats.setLastBuildMs((System.nanoTime() - t) / 1e6f);
                    done.add(m);
                } finally {
                    inFlight.decrementAndGet();
                }
            }
        });
    }

    private Gpu best(int ci, int cj, int wanted) {
        for (int d = 0; d < ChunkLod.LEVELS; d++) {
            int a = wanted - d, b = wanted + d;
            if (a >= 0 && gpu[key(ci, cj, a)] != null) return gpu[key(ci, cj, a)];
            if (d > 0 && b < ChunkLod.LEVELS && gpu[key(ci, cj, b)] != null) return gpu[key(ci, cj, b)];
        }
        return null;
    }

    /**
     * Updates the levels, requests and uploads, then draws the chunks. The terrain program must be current with its uniforms set.
     * @param vp view-projection matrix
     * @param eyeX camera east
     * @param eyeZ camera south
     * @param aPos attribute location of the position
     * @param aCol attribute location of the colour
     */
    public void draw(float[] vp, float eyeX, float eyeZ, int aPos, int aCol) {
        frameNo++;
        uploadOne();
        frustum.set(vp);
        lod.updateBudgeted(eyeX, eyeZ, frustum, budget);
        int free = MAX_IN_FLIGHT - inFlight.get();
        for (int i = 0; i < MAX_IN_FLIGHT; i++) reqDist[i] = i < free ? Float.MAX_VALUE : -1f;
        int tris = 0, calls = 0, near = 0;
        GLES20.glEnableVertexAttribArray(aPos);
        GLES20.glEnableVertexAttribArray(aCol);
        int stride = ChunkMesh.STRIDE * 4;
        // far blocks: 4x4 chunks that are all at the coarsest level are one mesh and one draw call
        for (int u = 0; u < 4; u++) uploadBlock();
        while (free > 0) {
            int best = -1;
            float bd = Float.MAX_VALUE;
            for (int bj = 0; bj < nb; bj++) {
                for (int bi = 0; bi < nb; bi++) {
                    int bk = bj * nb + bi;
                    if (blockGpu[bk] != null || blockReq[bk]) continue;
                    boolean any = false;
                    for (int q = 0; q < B * B && !any; q++) any = lod.inPlay(bi * B + q % B, bj * B + q / B);
                    if (!any) continue;
                    float dx = lod.chunkX(bi * B) + B * ChunkLod.CHUNK * 0.5f - eyeX, dz = lod.chunkZ(bj * B) + B * ChunkLod.CHUNK * 0.5f - eyeZ;
                    float dd = dx * dx + dz * dz;
                    if (dd < bd) {
                        bd = dd;
                        best = bk;
                    }
                }
            }
            if (best < 0) break;
            requestBlock(best % nb, best / nb);
            free--;
        }
        java.util.Arrays.fill(covered, false);
        for (int bj = 0; bj < nb; bj++) {
            for (int bi = 0; bi < nb; bi++) {
                boolean all = true, anyVis = false;
                for (int q = 0; q < B * B && all; q++) {
                    int ci = bi * B + q % B, cj = bj * B + q / B;
                    if (!lod.inPlay(ci, cj) || (!lod.isDeep(ci, cj) && lod.level(ci, cj) != ChunkLod.LEVELS - 1)) all = false;
                    else if (!anyVis && !lod.isDeep(ci, cj) && lod.mayBeVisible(frustum, ci, cj)) anyVis = true;
                }
                if (!all) continue;
                int bk = bj * nb + bi;
                Gpu g = blockGpu[bk];
                if (g == null) continue;
                for (int q = 0; q < B * B; q++) covered[(bj * B + q / B) * lod.n + bi * B + q % B] = true;
                if (!anyVis) continue;
                GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, g.vbo);
                GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, stride, 0);
                GLES20.glVertexAttribPointer(aCol, 3, GLES20.GL_FLOAT, false, stride, 12);
                GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, g.ibo);
                GLES20.glDrawElements(GLES20.GL_TRIANGLES, g.indexCount, GLES20.GL_UNSIGNED_SHORT, 0);
                tris += g.indexCount / 3;
                calls++;
            }
        }
        for (int cj = 0; cj < lod.n; cj++) {
            for (int ci = 0; ci < lod.n; ci++) {
                if (!lod.inPlay(ci, cj) || covered[cj * lod.n + ci] || lod.isDeep(ci, cj)) continue;
                float d = lod.distance(ci, cj, eyeX, eyeZ);
                boolean vis = lod.mayBeVisible(frustum, ci, cj);
                if (!vis && d > PREFETCH_M) continue;
                int level = lod.level(ci, cj);
                int k = key(ci, cj, level);
                Gpu g = gpu[k];
                if (g == null) {
                    if (!requested[k] && free > 0) {
                        // keep the nearest few candidates of this frame
                        int w = -1;
                        float far = d;
                        for (int i = 0; i < MAX_IN_FLIGHT; i++) {
                            if (reqDist[i] > far) {
                                far = reqDist[i];
                                w = i;
                            }
                        }
                        if (w >= 0) {
                            reqDist[w] = d;
                            reqKey[w] = k;
                        }
                    }
                    g = best(ci, cj, level);
                    if (g == null) {
                        // no mesh of this chunk yet: draw its part of the coarse block mesh so there is no hole
                        int bi = ci / B, bj = cj / B;
                        boolean have = false;
                        if (bi < nb && bj < nb) {
                            int bk = bj * nb + bi;
                            Gpu bg = blockGpu[bk];
                            int[] off = blockOff[bk];
                            if (bg != null && off != null) {
                                have = true;
                                if (vis) {
                                    int q = (cj % B) * B + ci % B;
                                    GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, bg.vbo);
                                    GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, stride, 0);
                                    GLES20.glVertexAttribPointer(aCol, 3, GLES20.GL_FLOAT, false, stride, 12);
                                    GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, bg.ibo);
                                    GLES20.glDrawElements(GLES20.GL_TRIANGLES, off[q + 1] - off[q], GLES20.GL_UNSIGNED_SHORT, off[q] * 2);
                                    tris += (off[q + 1] - off[q]) / 3;
                                    calls++;
                                }
                            }
                        }
                        if (!have && d < READY_M) near++;
                    }
                }
                if (g == null || !vis) continue;
                g.used = frameNo;
                GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, g.vbo);
                GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, stride, 0);
                GLES20.glVertexAttribPointer(aCol, 3, GLES20.GL_FLOAT, false, stride, 12);
                GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, g.ibo);
                GLES20.glDrawElements(GLES20.GL_TRIANGLES, g.indexCount, GLES20.GL_UNSIGNED_SHORT, 0);
                tris += g.indexCount / 3;
                calls++;
            }
        }
        for (int i = 0; i < MAX_IN_FLIGHT; i++) {
            if (reqDist[i] == Float.MAX_VALUE) continue;
            int k = reqKey[i];
            if (!requested[k]) {
                int level = k % ChunkLod.LEVELS, cell = k / ChunkLod.LEVELS;
                request(cell % lod.n, cell / lod.n, level);
            }
        }
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0);
        GLES20.glDisableVertexAttribArray(aPos);
        GLES20.glDisableVertexAttribArray(aCol);
        visibleTris = tris;
        draws = calls;
        pendingNear = near;
    }

    /** @return terrain triangles drawn by the chunks in the last frame */
    public int terrainTris() {
        return visibleTris;
    }

    /** @return draw calls of the chunks in the last frame */
    public int draws() {
        return draws;
    }

    /** @return meshes uploaded since the start */
    public int builds() {
        return builds;
    }

    /** @return true when everything within 250 m has some mesh (the first image can be shown) */
    public boolean isReady() {
        return frameNo > 0 && texture.isDone() && pendingNear == 0 && (blocksLoaded >= blocksWanted || frameNo > 300);
    }

    /** @return the reach scale of the budget feedback */
    public float lodScale() {
        return lod.scale();
    }
}
