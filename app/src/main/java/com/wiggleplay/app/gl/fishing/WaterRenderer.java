package com.wiggleplay.app.gl.fishing;

import android.opengl.GLES20;

import com.wiggleplay.app.games.fishing.world.WaterGrid;
import com.wiggleplay.app.games.fishing.world.WaveField;
import com.wiggleplay.app.games.fishing.world.WorldData;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.ShortBuffer;

/**
 * The water: three camera-following rings ({@link WaterGrid}) and a flat lake frame around them, one draw call each, plus the droplets of
 * the splashes. The waves are computed in the vertex shader from the same constants as {@link WaveField}. The flat lake beyond the rings
 * is a frame of four rectangles at lake level; where land is higher than the lake level the terrain hides it by the depth test, so no
 * outline polygon of the lake is needed. GL thread only.
 */
public final class WaterRenderer {
    private static final float FRAME_EXTENT = 3600f;
    private final WaterGrid grid;
    private final WaveField waves;
    private final WaterEffects fx;
    private final WaterQuality quality;

    private int prog, dropProg;
    private final int[] progs = new int[3];
    private int curMode = -1;
    private boolean initFailed;
    private final boolean[] badMode = new boolean[3];
    private int vbo, frameVbo;
    private final int[] ibo = new int[WaterGrid.RINGS];
    private int frameIbo;
    private FloatBuffer vertexStage, dropStage;
    private ShortBuffer indexStage;
    private int lastIndexStep = -1;
    private boolean coarseUploaded;

    // uniform locations
    private int uVp, uTime, uDir, uWave, uWind, uSines, uFrame, uCentre, uFade, uEye, uShallow, uDeep, uSkyTop, uHorizon, uToSun,
            uFogNear, uFogFar, uGlint, uWobble, uWake, uSplash, uNormal, uFx, uDropVp, uPointScale;
    private int normalTex;
    private int decalProg, uDecalVp;
    private FloatBuffer decalStage;
    private static final int DECAL_FLOATS = 9;
    /** Smoothed CPU milliseconds of the last water draws: update+stage, upload+uniforms, ring draws, droplets. */
    public final float[] timing = new float[4];
    /** With the speed-test flag 1024: smoothed milliseconds (glFinish after each) of update+upload, use program, uniforms, state, frame draw, rings, droplets. */
    public final float[] steps = new float[7];
    private long lastMark;

    private void step(int k, boolean fin) {
        if (!fin) return;
        GLES20.glFinish();
        long now = System.nanoTime();
        steps[k] += ((now - lastMark) / 1e6f - steps[k]) * 0.3f;
        lastMark = now;
    }
    private final float[] dir = new float[8], wave = new float[16];

    /**
     * Creates the renderer (no GL calls yet).
     * @param wd the world, for the depth of the vertices
     * @param fx effects shared with the scene
     * @param quality the fallback ladder
     */
    public WaterRenderer(WorldData wd, WaterEffects fx, WaterQuality quality) {
        this.grid = new WaterGrid(wd);
        this.waves = new WaveField(40f, 1f);
        this.fx = fx;
        this.quality = quality;
        for (int i = 0; i < 4; i++) {
            dir[i * 2] = waves.dirX[i];
            dir[i * 2 + 1] = waves.dirZ[i];
            wave[i * 4] = waves.k[i];
            wave[i * 4 + 1] = WaveField.AMP[i];
            wave[i * 4 + 2] = waves.speed[i];
            wave[i * 4 + 3] = WaveField.PHASE[i];
        }
    }

    /** @return the wave field the shader mirrors (the same constants as the boat uses) */
    public WaveField waves() {
        return waves;
    }

    /** Forgets all GPU objects of a lost context. */
    public void onContextLost() {
        prog = 0;
        initFailed = false;
        badMode[1] = badMode[2] = false;
        progs[0] = progs[1] = progs[2] = 0;
        curMode = -1;
        dropProg = 0;
        vbo = 0;
        frameVbo = 0;
        frameIbo = 0;
        lastIndexStep = -1;
        coarseUploaded = false;
        vertexStage = null;
    }

    private boolean init() {
        progs[0] = GlUtil.program(WaterShader.VS, WaterShader.FS, "aXZ", "aDepth");
        prog = progs[0];
        curMode = 0;
        dropProg = GlUtil.program(FishShaders.DROP_VS, FishShaders.DROP_FS, "aDrop");
        if (prog == 0 || dropProg == 0) return false;
        normalTex = WaterNormalMap.create();
        decalProg = GlUtil.program(DECAL_VS, DECAL_FS, "aPos", "aQ", "aP");
        uDecalVp = decalProg == 0 ? -1 : GlUtil.loc(decalProg, "uVp");
        decalStage = ByteBuffer.allocateDirect((WaterEffects.WAKE + 2 * WaterEffects.SIDE + WaterEffects.RINGS) * 6 * DECAL_FLOATS * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        selectMode(1);      // compile the other programs now, not in the middle of the first frames
        selectMode(2);
        selectMode(0);
        locate();
        uDropVp = GlUtil.loc(dropProg, "uVp");
        uPointScale = GlUtil.loc(dropProg, "uPointScale");

        int total = grid.vertexOffset(WaterGrid.RINGS - 1) + grid.vertexCount(WaterGrid.RINGS - 1);
        // the ring buffer size does not change; ring 0 may use fewer vertices when coarse
        int[] ids = new int[2 + WaterGrid.RINGS + 1];
        GLES20.glGenBuffers(ids.length, ids, 0);
        vbo = ids[0];
        frameVbo = ids[1];
        for (int r = 0; r < WaterGrid.RINGS; r++) ibo[r] = ids[2 + r];
        frameIbo = ids[2 + WaterGrid.RINGS];
        vertexStage = ByteBuffer.allocateDirect(total * WaterGrid.STRIDE * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        dropStage = ByteBuffer.allocateDirect(WaterEffects.DROPS * 4 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        indexStage = ByteBuffer.allocateDirect(40000 * 2).order(ByteOrder.nativeOrder()).asShortBuffer();
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, total * WaterGrid.STRIDE * 4, null, GLES20.GL_DYNAMIC_DRAW);

        // the flat frame around the outer ring, relative to the ring centre: four rectangles, depth 1 (deep)
        float h = WaterGrid.OUTER[WaterGrid.RINGS - 1] - 24f, e = FRAME_EXTENT;
        float[][] rects = {{-e, -e, e, -h}, {-e, h, e, e}, {-e, -h, -h, h}, {h, -h, e, h}};
        float[] fv = new float[16 * 3];
        short[] fi = new short[24];
        for (int i = 0; i < 4; i++) {
            float[] r = rects[i];
            int o = i * 12;
            fv[o] = r[0]; fv[o + 1] = r[1]; fv[o + 2] = 1f;
            fv[o + 3] = r[2]; fv[o + 4] = r[1]; fv[o + 5] = 1f;
            fv[o + 6] = r[0]; fv[o + 7] = r[3]; fv[o + 8] = 1f;
            fv[o + 9] = r[2]; fv[o + 10] = r[3]; fv[o + 11] = 1f;
            int b = i * 4;
            fi[i * 6] = (short) b;
            fi[i * 6 + 1] = (short) (b + 2);
            fi[i * 6 + 2] = (short) (b + 1);
            fi[i * 6 + 3] = (short) (b + 1);
            fi[i * 6 + 4] = (short) (b + 2);
            fi[i * 6 + 5] = (short) (b + 3);
        }
        FloatBuffer fb = ByteBuffer.allocateDirect(fv.length * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        fb.put(fv).position(0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, frameVbo);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, fv.length * 4, fb, GLES20.GL_STATIC_DRAW);
        ShortBuffer sb = ByteBuffer.allocateDirect(fi.length * 2).order(ByteOrder.nativeOrder()).asShortBuffer();
        sb.put(fi).position(0);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, frameIbo);
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, fi.length * 2, sb, GLES20.GL_STATIC_DRAW);
        uploadIndices(0);
        uploadIndices(1);
        uploadIndices(2);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0);
        return true;
    }

    private static final String[] UNIFORMS = {"uVp", "uTime", "uDir", "uWave", "uWind", "uSines", "uFrame", "uCentre", "uFade", "uEye",
            "uShallow", "uDeep", "uSkyTop", "uHorizon", "uToSun", "uFogNear", "uFogFar", "uGlint", "uWobble", "uWake", "uSplash", "uNormal", "uFx"};
    private final int[][] locCache = new int[3][];

    private void locate() {
        int m = Math.max(curMode, 0);
        if (locCache[m] == null) {
            int[] l = new int[UNIFORMS.length];
            for (int i = 0; i < l.length; i++) l[i] = GlUtil.loc(prog, UNIFORMS[i]);
            locCache[m] = l;
        }
        int[] l = locCache[m];
        uVp = l[0]; uTime = l[1]; uDir = l[2]; uWave = l[3]; uWind = l[4]; uSines = l[5]; uFrame = l[6]; uCentre = l[7]; uFade = l[8];
        uEye = l[9]; uShallow = l[10]; uDeep = l[11]; uSkyTop = l[12]; uHorizon = l[13]; uToSun = l[14]; uFogNear = l[15];
        uFogFar = l[16]; uGlint = l[17]; uWobble = l[18]; uWake = l[19]; uSplash = l[20]; uNormal = l[21]; uFx = l[22];
    }

    private void selectMode(int mode) {
        if (mode == curMode) return;
        if (progs[mode] == 0 && !badMode[mode]) {
            progs[mode] = GlUtil.program(WaterShader.VS, mode == 1 ? WaterShader.FS_LITE : WaterShader.FS_FLAT, "aXZ", "aDepth");
        }
        if (progs[mode] == 0) {
            badMode[mode] = true;
            return;
        }
        curMode = mode;
        prog = progs[mode];
        locate();
    }

    private void setUniforms(float[] vp, float time, float eyeX, float eyeY, float eyeZ, SkyLook sky, float cx, float cz) {
        GLES20.glUseProgram(prog);
        GLES20.glUniformMatrix4fv(uVp, 1, false, vp, 0);
        GLES20.glUniform1f(uTime, time);
        GLES20.glUniform2fv(uDir, 4, dir, 0);
        GLES20.glUniform4fv(uWave, 4, wave, 0);
        GLES20.glUniform1f(uWind, waves.windScale());
        GLES20.glUniform3f(uFade, cx, cz, WaterGrid.OUTER[2]);
        GLES20.glUniform3f(uEye, eyeX, eyeY, eyeZ);
        GLES20.glUniform3fv(uShallow, 1, sky.shallow, 0);
        GLES20.glUniform3fv(uDeep, 1, sky.deep, 0);
        GLES20.glUniform3fv(uSkyTop, 1, sky.top, 0);
        GLES20.glUniform3fv(uHorizon, 1, sky.horizon, 0);
        GLES20.glUniform3fv(uToSun, 1, sky.toSun, 0);
        GLES20.glUniform1f(uFogNear, sky.fogNear);
        GLES20.glUniform1f(uFogFar, sky.fogFar);
        GLES20.glUniform1f(uGlint, quality.glint() ? 1f : 0f);
        GLES20.glUniform1f(uWobble, quality.wobble());
        GLES20.glUniform4fv(uWake, WaterEffects.WAKE, fx.wakeUniform, 0);
        GLES20.glUniform4fv(uSplash, WaterEffects.RINGS, fx.ringUniform, 0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, normalTex);
        GLES20.glUniform1i(uNormal, 0);

    }

    private static final String DECAL_VS =
            "uniform mat4 uVp;\n"
            + "attribute vec3 aPos;\n"
            + "attribute vec2 aQ;\n"
            + "attribute vec4 aP;\n"
            + "varying vec2 vQ;\n"
            + "varying vec4 vP;\n"
            + "void main() {\n"
            + "  vQ = aQ;\n"
            + "  vP = aP;\n"
            + "  gl_Position = uVp * vec4(aPos, 1.0);\n"
            + "}\n";

    // aP = (half size m, ring radius m, strength, kind 0 disc / 1 ring): boat wake foam and splash rings as small quads, so the
    // pixels of the whole near water do not pay for them
    private static final String DECAL_FS =
            "precision mediump float;\n"
            + "varying vec2 vQ;\n"
            + "varying vec4 vP;\n"
            + "void main() {\n"
            + "  float d = length(vQ) * vP.x;\n"
            + "  float a;\n"
            + "  if (vP.w < 0.5) a = vP.z * (1.0 - smoothstep(vP.x * 0.62, vP.x, d));\n"
            + "  else a = vP.z * (1.0 - smoothstep(0.0, 0.16, abs(d - vP.y)));\n"
            + "  gl_FragColor = vec4(0.96, 0.98, 1.0, clamp(a * 1.25, 0.0, 1.0));\n"
            + "}\n";

    private void quad(float x, float z, float h, float ring, float strength, float kind) {
        float y = 0.2f;
        float[][] c = {{-1, -1}, {1, -1}, {1, 1}, {-1, -1}, {1, 1}, {-1, 1}};
        for (float[] k : c) {
            decalStage.put(x + k[0] * h).put(y).put(z + k[1] * h).put(k[0]).put(k[1]).put(h).put(ring).put(strength).put(kind);
        }
    }

    private int drawDecals(float[] vp) {
        if (decalProg == 0) return 0;
        decalStage.clear();
        int n = 0;
        for (int i = 0; i < WaterEffects.WAKE; i++) {
            float st = fx.wakeUniform[i * 4 + 2];
            if (st > 0.001f) {
                quad(fx.wakeUniform[i * 4], fx.wakeUniform[i * 4 + 1], fx.wakeUniform[i * 4 + 3], 0f, st, 0f);
                n++;
            }
        }
        for (int i = 0; i < 2 * WaterEffects.SIDE; i++) {
            float st = fx.sideUniform[i * 4 + 2];
            if (st > 0.001f) {
                quad(fx.sideUniform[i * 4], fx.sideUniform[i * 4 + 1], fx.sideUniform[i * 4 + 3], 0f, st, 0f);
                n++;
            }
        }
        for (int i = 0; i < WaterEffects.RINGS; i++) {
            float a = fx.ringUniform[i * 4 + 3];
            if (a > 0.001f) {
                float rr = fx.ringUniform[i * 4 + 2];
                quad(fx.ringUniform[i * 4], fx.ringUniform[i * 4 + 1], rr + 0.3f, rr, a, 1f);
                n++;
            }
        }
        if (n == 0) return 0;
        GLES20.glUseProgram(decalProg);
        GLES20.glUniformMatrix4fv(uDecalVp, 1, false, vp, 0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        int stride = DECAL_FLOATS * 4;
        GLES20.glEnableVertexAttribArray(0);
        GLES20.glEnableVertexAttribArray(1);
        GLES20.glEnableVertexAttribArray(2);
        decalStage.position(0);
        GLES20.glVertexAttribPointer(0, 3, GLES20.GL_FLOAT, false, stride, decalStage);
        decalStage.position(3);
        GLES20.glVertexAttribPointer(1, 2, GLES20.GL_FLOAT, false, stride, decalStage);
        decalStage.position(5);
        GLES20.glVertexAttribPointer(2, 4, GLES20.GL_FLOAT, false, stride, decalStage);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, n * 6);
        GLES20.glDisableVertexAttribArray(0);
        GLES20.glDisableVertexAttribArray(1);
        GLES20.glDisableVertexAttribArray(2);
        decalStage.position(0);
        return n * 2;
    }

    private void uploadIndices(int ring) {
        short[] idx = grid.indices(ring);
        int n = grid.indexCount(ring);
        indexStage.clear();
        indexStage.put(idx, 0, n).position(0);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, ibo[ring]);
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, n * 2, indexStage, GLES20.GL_STATIC_DRAW);
    }

    private void bindVertices(int buffer, int offsetBytes) {
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, buffer);
        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 12, offsetBytes);
        GLES20.glVertexAttribPointer(1, 1, GLES20.GL_FLOAT, false, 12, offsetBytes + 8);
    }

    /**
     * Draws the water and the droplets.
     * @param vp view-projection matrix
     * @param eyeX camera east
     * @param eyeY camera up
     * @param eyeZ camera south
     * @param time water clock, seconds
     * @param sky colours and fog (see {@link SkyLook})
     * @param mode fragment shader: 0 full, 1 lite, 2 flat colour
     * @param debug speed-test switches (see FishFrame.waterDebug)
     * @return triangles drawn
     */
    public int draw(float[] vp, float eyeX, float eyeY, float eyeZ, float time, SkyLook sky, int mode, int debug) {
        if (prog == 0) {
            if (initFailed) return 0;
            if (!init()) {
                initFailed = true;
                return 0;
            }
        }
        mode = Math.max(0, Math.min(2, mode));
        long n0 = System.nanoTime();
        final boolean fin = (debug & 1024) != 0;
        lastMark = n0;
        grid.setCoarseInner(quality.coarseInnerRing());
        if (quality.coarseInnerRing() != coarseUploaded) {
            coarseUploaded = quality.coarseInnerRing();
            GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0);
            uploadIndices(0);
        }
        if ((debug & 32) == 0) grid.update(eyeX, eyeZ);
        int total = grid.vertexOffset(WaterGrid.RINGS - 1) + grid.vertexCount(WaterGrid.RINGS - 1);
        vertexStage.clear();
        if ((debug & 32) == 0) vertexStage.put(grid.vertices(), 0, total * WaterGrid.STRIDE).position(0);
        if ((debug & 4) == 0) {
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo);
            GLES20.glBufferSubData(GLES20.GL_ARRAY_BUFFER, 0, total * WaterGrid.STRIDE * 4, vertexStage);
        }

        step(0, fin);
        long n1 = System.nanoTime();
        float c2 = WaterGrid.SPACING[2];
        float cx = Math.round(eyeX / c2) * c2, cz = Math.round(eyeZ / c2) * c2;
        // far rings and the frame use the cheap fragment shader; only the nearest ring gets the full one
        final int farMode = mode == 0 ? 1 : mode;
        selectMode(farMode);
        setUniforms(vp, time, eyeX, eyeY, eyeZ, sky, cx, cz);
        step(1, fin);
        step(2, fin);
        long n2 = System.nanoTime();
        if ((debug & 8) == 0) {
            GLES20.glEnable(GLES20.GL_BLEND);
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        }
        GLES20.glDepthMask(false);
        if ((debug & 2048) != 0) {
            GLES20.glEnable(GLES20.GL_SCISSOR_TEST);
            GLES20.glScissor(480, 100, 320, 180);
        }
        if ((debug & 16384) != 0) GLES20.glEnable(GLES20.GL_CULL_FACE);
        GLES20.glEnableVertexAttribArray(0);
        GLES20.glEnableVertexAttribArray(1);
        int tris = 0;

        step(3, fin);
        // the flat lake frame, then the rings from the outside in
        GLES20.glUniform1f(uSines, 0f);
        GLES20.glUniform1f(uFrame, 1f);
        GLES20.glUniform2f(uCentre, cx, cz);
        bindVertices(frameVbo, 0);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, frameIbo);
        if ((debug & 1) == 0) {
            GLES20.glDrawElements(GLES20.GL_TRIANGLES, (debug & 4096) != 0 ? 0 : (debug & 8192) != 0 ? 3 : 24, GLES20.GL_UNSIGNED_SHORT, 0);
            tris += 8;
        }
        step(4, fin);
        GLES20.glUniform1f(uFrame, 0f);
        GLES20.glUniform1f(uSines, (debug & 16) != 0 ? 0f : quality.sines());
        if ((debug & 64) != 0) GLES20.glDisable(GLES20.GL_DEPTH_TEST);
        int only = (debug >> 7) & 7;
        for (int r = WaterGrid.RINGS - 1; r >= 0 && (debug & 2) == 0; r--) {
            if (only != 0 && (only & (1 << r)) == 0) continue;
            // a ring's grid can only carry waves longer than about 4 grid cells (4 m cells: 17 m and up; 12 m cells: 38 m only); the
            // shorter ones come from the fragment shader, otherwise the mesh aliases into a grid pattern
            GLES20.glUniform1f(uSines, (debug & 16) != 0 ? 0f : Math.min(quality.sines(), r == 0 ? 4 : (r == 1 ? 2 : 1)));
            bindVertices(vbo, grid.vertexOffset(r) * WaterGrid.STRIDE * 4);
            GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, ibo[r]);
            GLES20.glDrawElements(GLES20.GL_TRIANGLES, grid.indexCount(r), GLES20.GL_UNSIGNED_SHORT, 0);
            tris += grid.indexCount(r) / 3;
        }
        step(5, fin);
        GLES20.glDisableVertexAttribArray(0);
        GLES20.glDisableVertexAttribArray(1);
        tris += drawDecals(vp);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0);

        long n3 = System.nanoTime();
        int drops = fx.dropCount();
        if (drops > 0) {
            GLES20.glUseProgram(dropProg);
            GLES20.glUniformMatrix4fv(uDropVp, 1, false, vp, 0);
            GLES20.glUniform1f(uPointScale, 90f);
            dropStage.clear();
            dropStage.put(fx.dropData, 0, drops * 4).position(0);
            GLES20.glEnableVertexAttribArray(0);
            GLES20.glVertexAttribPointer(0, 4, GLES20.GL_FLOAT, false, 16, dropStage);
            GLES20.glDrawArrays(GLES20.GL_POINTS, 0, drops);
            GLES20.glDisableVertexAttribArray(0);
        }
        step(6, fin);
        GLES20.glDisable(GLES20.GL_SCISSOR_TEST);
        GLES20.glDisable(GLES20.GL_CULL_FACE);
        long n4 = System.nanoTime();
        timing[0] += ((n1 - n0) / 1e6f - timing[0]) * 0.1f;
        timing[1] += ((n2 - n1) / 1e6f - timing[1]) * 0.1f;
        timing[2] += ((n3 - n2) / 1e6f - timing[2]) * 0.1f;
        timing[3] += ((n4 - n3) / 1e6f - timing[3]) * 0.1f;
        GLES20.glDepthMask(true);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glDisable(GLES20.GL_BLEND);
        return tris;
    }

    /**
     * Draws round markers (x, y, z, alpha each) as large points; used to compare the CPU wave height with the shader surface.
     * @param vp view-projection matrix
     * @param data the markers
     * @param count how many
     */
    public void drawMarkers(float[] vp, float[] data, int count) {
        if (dropProg == 0 || count <= 0) return;
        GLES20.glUseProgram(dropProg);
        GLES20.glUniformMatrix4fv(uDropVp, 1, false, vp, 0);
        GLES20.glUniform1f(uPointScale, 260f);
        dropStage.clear();
        int n = Math.min(count, WaterEffects.DROPS);
        dropStage.put(data, 0, n * 4).position(0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glEnableVertexAttribArray(0);
        GLES20.glVertexAttribPointer(0, 4, GLES20.GL_FLOAT, false, 16, dropStage);
        GLES20.glDrawArrays(GLES20.GL_POINTS, 0, n);
        GLES20.glDisableVertexAttribArray(0);
    }

    /** @return the grid (for tests and the CPU/GPU marker check) */
    public WaterGrid grid() {
        return grid;
    }
}
