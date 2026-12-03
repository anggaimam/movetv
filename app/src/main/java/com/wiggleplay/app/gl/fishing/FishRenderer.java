package com.wiggleplay.app.gl.fishing;

import android.opengl.GLES20;
import android.opengl.GLSurfaceView;

import com.wiggleplay.app.games.fishing.world.WorldData;
import com.wiggleplay.app.gl.Mat4;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

/**
 * The GL thread of Gone Fishing: sky, chunked terrain, far ring, water, droplets. Everything the scene changes arrives through
 * {@link #submit} (a copy under a lock).
 */
final class FishRenderer implements GLSurfaceView.Renderer {
    static final float NEAR = 0.5f, FAR = 6000f;

    private final WorldData world;
    private final FishStats stats;
    private final ChunkTerrain terrain;
    private final FarTerrain far;
    private final DressGl dress;
    private final WaterRenderer water;
    private final WaterEffects fx;
    private final WaterQuality quality = new WaterQuality();
    private final SkyLook look = new SkyLook();
    private final Object lock = new Object();
    private final FishFrame wanted = new FishFrame(), frame = new FishFrame();
    private final Object fxLock;
    private volatile BoatGl boatGl;
    private volatile FishGl fishGl;

    private int terrainProg, skyProg;
    private int tVp, tEye, tFogNear, tFogFar, tFogColor, tTex, tTexOn, tGround, tNear, tNearOn, tNearG, tTint, sTop, sHorizon, sHorizonY;
    private FloatBuffer quad;
    private int surfaceW, surfaceH;
    private boolean lowQuality;
    private volatile float injectMs;
    private volatile boolean resetQuality = true;
    private final float[] proj = new float[16], view = new float[16], vp = new float[16];
    private final float[] eye = new float[3], target = new float[3], up = {0f, 1f, 0f}, tmp3 = new float[3];
    private final float[] markerData = new float[10 * 4];
    private float lastTime;
    private boolean haveFrame;

    FishRenderer(WorldData world, FishStats stats, WaterEffects fx, Object fxLock) {
        this.world = world;
        this.stats = stats;
        this.fx = fx;
        this.fxLock = fxLock;
        terrain = new ChunkTerrain(world, stats);
        far = new FarTerrain(world);
        dress = new DressGl(world);
        water = new WaterRenderer(world, fx, quality);
        wanted.eyeY = 30f;
        wanted.targetY = 30f;
        wanted.targetZ = 1f;
    }

    void submit(FishFrame f) {
        synchronized (lock) {
            wanted.set(f);
            haveFrame = true;
        }
    }

    void setBoatAssets(BoatAssets a) {
        if (a != null && boatGl == null) boatGl = new BoatGl(a);
        if (a != null && fishGl == null) fishGl = new FishGl(a);
    }

    void setLow(boolean low) {
        lowQuality = low;
        terrain.setBudget(low ? 14000 : 24000);
        dress.setLow(low);
        if (fishGl != null) fishGl.setLow(low);
        resetQuality = true;
    }

    void injectFrameTime(float ms) {
        injectMs = ms;
    }

    WaterQuality quality() {
        return quality;
    }

    ChunkTerrain terrain() {
        return terrain;
    }

    WaterRenderer water() {
        return water;
    }

    void unload() {
        terrain.unload();
        far.unload();
        dress.unload();
        if (fishGl != null) fishGl.release();
    }

    @Override
    public void onSurfaceCreated(GL10 unused, EGLConfig config) {
        terrainProg = 0;
        skyProg = 0;
        terrain.onContextLost();
        far.onContextLost();
        dress.onContextLost();
        water.onContextLost();
        if (boatGl != null) boatGl.onContextLost();
        if (fishGl != null) fishGl.onContextLost();
        stats.reset();
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glDepthFunc(GLES20.GL_LEQUAL);
        GLES20.glDisable(GLES20.GL_CULL_FACE);
        GLES20.glClearColor(look.horizon[0], look.horizon[1], look.horizon[2], 1f);
    }

    @Override
    public void onSurfaceChanged(GL10 unused, int width, int height) {
        surfaceW = width;
        surfaceH = height;
        stats.setSurface(width, height);
        GLES20.glViewport(0, 0, width, height);
    }

    private boolean init() {
        terrainProg = GlUtil.program(FishShaders.TERRAIN_VS, FishShaders.TERRAIN_FS, "aPos", "aCol");
        skyProg = GlUtil.program(FishShaders.SKY_VS, FishShaders.SKY_FS, "aPos");
        if (terrainProg == 0 || skyProg == 0) return false;
        tVp = GlUtil.loc(terrainProg, "uVp");
        tEye = GlUtil.loc(terrainProg, "uEye");
        tFogNear = GlUtil.loc(terrainProg, "uFogNear");
        tFogFar = GlUtil.loc(terrainProg, "uFogFar");
        tFogColor = GlUtil.loc(terrainProg, "uFogColor");
        tTex = GlUtil.loc(terrainProg, "uTex");
        tTexOn = GlUtil.loc(terrainProg, "uTexOn");
        tGround = GlUtil.loc(terrainProg, "uGround");
        tNear = GlUtil.loc(terrainProg, "uNear");
        tNearOn = GlUtil.loc(terrainProg, "uNearOn");
        tNearG = GlUtil.loc(terrainProg, "uNearG");
        tTint = GlUtil.loc(terrainProg, "uTint");
        sTop = GlUtil.loc(skyProg, "uTop");
        sHorizon = GlUtil.loc(skyProg, "uHorizon");
        sHorizonY = GlUtil.loc(skyProg, "uHorizonY");
        quad = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        quad.put(new float[] {-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f}).position(0);
        return true;
    }

    @Override
    public void onDrawFrame(GL10 unused) {
        long now = System.nanoTime();
        if (surfaceW <= 0) return;
        if (terrainProg == 0 && !init()) {
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
            return;
        }
        synchronized (lock) {
            frame.set(wanted);
        }
        if (frame.dress) {
            System.arraycopy(frame.skyTop, 0, look.top, 0, 3);
            System.arraycopy(frame.skyHorizon, 0, look.horizon, 0, 3);
            System.arraycopy(frame.sunDir, 0, look.toSun, 0, 3);
        }
        if (resetQuality) {
            resetQuality = false;
            quality.reset(lowQuality);
        }
        float dt = frame.time - lastTime;
        lastTime = frame.time;
        if (dt < 0f || dt > 0.5f) dt = 0.016f;
        synchronized (fxLock) {
            fx.setBoat(frame.boatX, frame.boatZ, frame.boatSpeed, dt);
            fx.update(dt);
        }

        eye[0] = frame.eyeX;
        eye[1] = frame.eyeY;
        eye[2] = frame.eyeZ;
        target[0] = frame.targetX;
        target[1] = frame.targetY;
        target[2] = frame.targetZ;
        Mat4.perspective(proj, frame.fovY, (float) surfaceW / surfaceH, NEAR, FAR);
        up[0] = 0f;
        up[1] = 1f;
        up[2] = 0f;
        if (frame.camRoll != 0f) {
            // bank: tilt the up vector towards the camera's left (up x forward) by camRoll
            float fx = target[0] - eye[0], fy = target[1] - eye[1], fz = target[2] - eye[2];
            float fl = (float) Math.sqrt(fx * fx + fy * fy + fz * fz);
            if (fl > 1e-3f) {
                fx /= fl;
                fy /= fl;
                fz /= fl;
                float lx = fz, ly = 0f, lz = -fx;   // left = up x forward, with up = (0,1,0)
                float ll = (float) Math.sqrt(lx * lx + ly * ly + lz * lz);
                if (ll > 1e-3f) {
                    float c = (float) Math.cos(frame.camRoll), sn = (float) Math.sin(frame.camRoll);
                    up[0] = lx / ll * sn;
                    up[1] = c;
                    up[2] = lz / ll * sn;
                }
            }
        }
        Mat4.lookAt(view, eye, target, up);
        Mat4.multiply(vp, proj, view);

        boolean fin = (frame.waterDebug & 1024) != 0;
        float gap = lastEnd == 0L ? 0f : (now - lastEnd) / 1e6f;
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        drawSky();
        long s1 = System.nanoTime();
        if (fin) {
            GLES20.glFinish();
            s1 = System.nanoTime();
        }
        int tris = 0, calls = 0;
        GLES20.glUseProgram(terrainProg);
        GLES20.glUniformMatrix4fv(tVp, 1, false, vp, 0);
        GLES20.glUniform3f(tEye, eye[0], eye[1], eye[2]);
        GLES20.glUniform1f(tFogNear, look.fogNear);
        GLES20.glUniform1f(tFogFar, look.fogFar);
        GLES20.glUniform3fv(tFogColor, 1, look.horizon, 0);
        GLES20.glUniform3f(tTint, frame.dress ? frame.tint[0] : 1f, frame.dress ? frame.tint[1] : 1f, frame.dress ? frame.tint[2] : 1f);
        TerrainTexture gt = terrain.texture();
        gt.update(eye[0], eye[2]);
        boolean texOn = gt.bind();
        boolean nearOn = texOn && gt.bindNear();
        GLES20.glUniform1i(tNearG, 1);
        GLES20.glUniform3f(tNear, gt.nearOriginX(), gt.nearOriginZ(), gt.nearInvSize());
        GLES20.glUniform1f(tNearOn, nearOn ? 1f : 0f);
        GLES20.glUniform1i(tGround, 0);
        GLES20.glUniform3f(tTex, gt.originX(), gt.originX(), gt.invSize());
        GLES20.glUniform1f(tTexOn, texOn ? 1f : 0f);
        if (frame.terrain) {
            terrain.draw(vp, eye[0], eye[2], 0, 1);
            tris += terrain.terrainTris();
            stats.lodScale = terrain.lodScale();
            calls += terrain.draws();
        }
        long s2 = System.nanoTime();
        if (frame.far && !(lowQuality && quality.step() >= 2)) {
            GLES20.glUniform1f(tNearOn, 0f);
            GLES20.glUniform1f(tTexOn, 0f);   // the far ring keeps its own vertex colours
            tris += far.draw(0, 1);
            calls++;
        }
        if (frame.dress && frame.terrain) {
            GLES20.glUniform1f(tNearOn, 0f);
            GLES20.glUniform1f(tTexOn, 0f);
            long d0 = System.nanoTime();
            int dc = dress.draw(frame, vp, eye[0], eye[1], eye[2], look);
            calls += dc;
            tris += dress.triangles();
            stats.dressTris = dress.triangles();
            stats.dressCalls = dc;
            stats.dressMs = (System.nanoTime() - d0) / 1e6f;
        }
        FishGl fg = fishGl;
        if (fg != null && (frame.fishN > 0 || frame.propName != null || frame.pN > 0)) {
            fg.setLow(lowQuality);
            calls += fg.draw(frame, vp, eye, look);
            tris += fg.tris();
        }
        if (fin) {
            GLES20.glFinish();
        }
        long s3 = System.nanoTime();
        BoatGl bg = boatGl;
        if (frame.boat && bg != null) {
            bg.drawShip(frame, vp, eye, look);
            tris += bg.tris();
            calls += 8;
        }
        if (frame.water) {
            water.draw(vp, eye[0], eye[1], eye[2], frame.time, look, frame.waterMode, frame.waterDebug);
            calls += 5;
            if (frame.markers) {
                float mdx = target[0] - eye[0], mdz = target[2] - eye[2];
                float ml = (float) Math.sqrt(mdx * mdx + mdz * mdz);
                if (ml > 1e-3f) {
                    for (int i = 0; i < 10; i++) {
                        float dist = 6f + i * 5f, mx = eye[0] + mdx / ml * dist, mz = eye[2] + mdz / ml * dist;
                        markerData[i * 4] = mx;
                        markerData[i * 4 + 1] = water.waves().height(mx, mz, frame.time, world.depthAt(mx, mz));
                        markerData[i * 4 + 2] = mz;
                        markerData[i * 4 + 3] = 1f;
                    }
                    water.drawMarkers(vp, markerData, 10);
                    calls++;
                }
            }
        }
        if (frame.boat && bg != null) {
            bg.drawRibbons(frame, vp);
            bg.drawParticles(frame, vp, view);
            calls++;
        }
        if (fg != null && frame.rN > 0) {
            fg.setLow(lowQuality);
            calls += fg.drawRig(frame, (float) surfaceW / surfaceH, look);
            tris += fg.tris();
        }
        if (fin) GLES20.glFinish();
        long s4 = System.nanoTime();
        if (fin) {
            float[] sec = stats.sec;
            stats.rawWater = (s4 - s3) / 1e6f;
            sec[0] += (((s1 - now) / 1e6f) - sec[0]) * 0.1f;
            sec[1] += (((s3 - s1) / 1e6f) - sec[1]) * 0.1f;
            sec[2] += (((s4 - s3) / 1e6f) - sec[2]) * 0.1f;
            sec[3] += (((s4 - now) / 1e6f) - sec[3]) * 0.1f;
            sec[4] += (gap - sec[4]) * 0.1f;
            for (int i = 0; i < 7; i++) stats.wsec[i] = water.steps[i];
        }
        lastEnd = s4;
        stats.error = GlUtil.lastError;
        float ms = stats.onFrame(now, tris, calls, terrain.builds(), quality.step());
        float inj = injectMs;
        if (ms > 0f) quality.onFrame(inj > 0f ? inj : ms);
    }

    private long lastEnd;

    private void drawSky() {
        GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        GLES20.glUseProgram(skyProg);
        GLES20.glUniform3fv(sTop, 1, look.top, 0);
        GLES20.glUniform3fv(sHorizon, 1, look.horizon, 0);
        // where the horizon is on the screen: a point far ahead at lake level
        float dx = target[0] - eye[0], dz = target[2] - eye[2];
        float l = (float) Math.sqrt(dx * dx + dz * dz);
        float hy = 0f;
        if (l > 1e-3f) {
            float px = eye[0] + dx / l * 20000f, pz = eye[2] + dz / l * 20000f;
            float cy = vp[1] * px + vp[9] * pz + vp[13], cw = vp[3] * px + vp[11] * pz + vp[15];
            hy = cw > 1e-3f ? cy / cw : (cy > 0f ? 1f : -1f);
        }
        GLES20.glUniform1f(sHorizonY, Math.max(-1f, Math.min(0.9f, hy)));
        GLES20.glEnableVertexAttribArray(0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 8, quad);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        GLES20.glDisableVertexAttribArray(0);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
    }
}
