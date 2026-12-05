package com.wiggleplay.app.gl.fishing;

import android.opengl.GLES20;

import com.wiggleplay.app.games.fishing.fish.FishAnimator;
import com.wiggleplay.app.games.fishing.fish.SpeciesVisuals;
import com.wiggleplay.app.games.fishing.logic.Species;
import com.wiggleplay.app.gl.GlMesh;
import com.wiggleplay.app.gl.Mat4;
import com.wiggleplay.app.gl.MeshData;

import java.util.HashMap;
import java.util.Map;

/**
 * F-12: draws the fish of a frame (catches and school shadows) before the water, so the water tints what is under it. One palette texture,
 * one shader with the swim wobble in the vertex shader (a sideways offset that grows from the nose to the tail), three levels of detail.
 * Far meshes are never animated. GL thread only, except the constructor. All meshes are freed by {@link #release}.
 */
final class FishGl {
    private static final String VS =
            "uniform mat4 uMvp;\nuniform mat4 uModel;\nuniform vec3 uEye;\nuniform float uFogNear;\nuniform float uFogFar;\n"
            + "uniform float uZMax;\nuniform float uInvLen;\nuniform float uAmp;\nuniform float uPhase;\nuniform float uBend;\nuniform vec3 uSun;\n"
            + "attribute vec3 aPos;\nattribute vec3 aNormal;\nattribute vec2 aUv;\n"
            + "varying vec2 vUv;\nvarying vec3 vLight;\nvarying float vFog;\n"
            + "void main() {\n"
            + "  float s = clamp((uZMax - aPos.z) * uInvLen, 0.0, 1.0);\n"
            + "  vec3 p = aPos;\n"
            + "  p.x += uAmp * s * sin(uPhase - 6.2831853 * s);\n"
            + "  float bz = max(aPos.z - 0.15, 0.0);\n  p.y -= uBend * bz * bz;\n"
            + "  vec4 w = uModel * vec4(p, 1.0);\n"
            + "  vec3 n = normalize((uModel * vec4(aNormal, 0.0)).xyz);\n"
            + "  vec3 sun = normalize(uSun);\n"
            + "  vLight = mix(vec3(0.46, 0.46, 0.44), vec3(0.66, 0.72, 0.80), 0.5 + 0.5 * n.y) + vec3(0.55, 0.52, 0.46) * max(dot(n, sun), 0.0);\n"
            + "  vFog = clamp((length(w.xyz - uEye) - uFogNear) / (uFogFar - uFogNear), 0.0, 1.0);\n"
            + "  vUv = aUv;\n  gl_Position = uMvp * vec4(p, 1.0);\n}\n";
    private static final String FS =
            "precision mediump float;\nuniform sampler2D uTex;\nuniform vec3 uFogColor;\nuniform vec3 uTint;\nuniform float uShadow;\nuniform vec3 uShadowCol;\n"
            + "varying vec2 vUv;\nvarying vec3 vLight;\nvarying float vFog;\n"
            + "void main() {\n"
            + "  vec3 lit = texture2D(uTex, vUv).rgb * vLight * uTint;\n"
            + "  lit = mix(lit, uShadowCol, uShadow);\n"
            + "  gl_FragColor = vec4(mix(lit, uFogColor, vFog), 1.0);\n}\n";

    /** The soft glow of the tackle screen: a flat disc (the prop {@value #GLOW}, a unit square scaled by its matrix) with a radial alpha, blended, behind the rod. */
    static final String GLOW = "glow_halo";
    private static final String GVS = "uniform mat4 uMvp;\nattribute vec2 aQ;\nvarying vec2 vQ;\nvoid main() {\n  vQ = aQ;\n  gl_Position = uMvp * vec4(aQ, 0.0, 1.0);\n}\n";
    private static final String GFS = "precision mediump float;\nvarying vec2 vQ;\nvoid main() {\n  float a = clamp(1.0 - length(vQ), 0.0, 1.0);\n"
            + "  a = a * a * (3.0 - 2.0 * a);\n  gl_FragColor = vec4(1.0, 0.84, 0.29, a * 0.42);\n}\n";
    private int gprog, guMvp;
    private final java.nio.FloatBuffer gquad = java.nio.ByteBuffer.allocateDirect(12 * 4).order(java.nio.ByteOrder.nativeOrder()).asFloatBuffer();

    private final BoatAssets assets;
    private final Map<String, GlMesh> meshes = new HashMap<>();
    /** Per mesh: z of the nose and the length along z. */
    private final Map<String, float[]> extent = new HashMap<>();
    /** Per mesh: the middle of its bounding box (props are centred on it). */
    private final Map<String, float[]> centre = new HashMap<>();
    private int prog, palTex;
    private final Map<String, Integer> texs = new HashMap<>();
    private int uMvp, uModel, uEye, uFogNear, uFogFar, uTex, uFogColor, uZMax, uInvLen, uAmp, uPhase, uBend, uTint, uShadow, uShadowCol, uSun;
    private final float[] m1 = new float[16], m2 = new float[16], model = new float[16], mvp = new float[16], tint = new float[3], col = new float[3];
    private int tris;
    private boolean low;

    FishGl(BoatAssets assets) {
        this.assets = assets;
    }

    void setLow(boolean l) {
        low = l;
    }

    /** @return triangles drawn by the last {@link #draw} */
    int tris() {
        return tris;
    }

    void onContextLost() {
        for (GlMesh m : meshes.values()) m.invalidate();
        prog = 0;
        gprog = 0;
        palTex = 0;
        texs.clear();
    }

    /** Frees every fish mesh and the texture (GL thread, context alive). */
    void release() {
        for (GlMesh m : meshes.values()) m.release();
        meshes.clear();
        for (int t : texs.values()) GLES20.glDeleteTextures(1, new int[] {t}, 0);
        texs.clear();
        if (palTex != 0) GLES20.glDeleteTextures(1, new int[] {palTex}, 0);
        palTex = 0;
        prog = 0;
    }

    private boolean init() {
        prog = GlUtil.program(VS, FS, "aPos", "aNormal", "aUv");
        if (prog == 0) return false;
        uMvp = GlUtil.loc(prog, "uMvp");
        uModel = GlUtil.loc(prog, "uModel");
        uEye = GlUtil.loc(prog, "uEye");
        uFogNear = GlUtil.loc(prog, "uFogNear");
        uFogFar = GlUtil.loc(prog, "uFogFar");
        uTex = GlUtil.loc(prog, "uTex");
        uFogColor = GlUtil.loc(prog, "uFogColor");
        uZMax = GlUtil.loc(prog, "uZMax");
        uInvLen = GlUtil.loc(prog, "uInvLen");
        uAmp = GlUtil.loc(prog, "uAmp");
        uBend = GlUtil.loc(prog, "uBend");
        uPhase = GlUtil.loc(prog, "uPhase");
        uTint = GlUtil.loc(prog, "uTint");
        uShadow = GlUtil.loc(prog, "uShadow");
        uShadowCol = GlUtil.loc(prog, "uShadowCol");
        uSun = GlUtil.loc(prog, "uSun");
        return true;
    }

    /** The palette texture (the colour ramps of the lures), made on first use. */
    private int palette() {
        if (palTex != 0) return palTex;
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        palTex = t[0];
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, palTex);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        int n = com.wiggleplay.app.gl.PaletteSwatches.SIZE;
        java.nio.ByteBuffer bb = java.nio.ByteBuffer.allocateDirect(n * n * 4).order(java.nio.ByteOrder.nativeOrder());
        for (int i = 0; i < n * n; i++) {
            int c = assets.pixels[i];
            bb.put((byte) (c >> 16)).put((byte) (c >> 8)).put((byte) c).put((byte) (c >>> 24));
        }
        bb.position(0);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, n, n, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, bb);
        return palTex;
    }

    /** The painted texture of a mesh (by species base name), decoded and uploaded on first use; mipmapped, repeat off. */
    private int texture(String meshName) {
        String base = meshName.replaceAll("_(near|mid|far)$", "");
        Integer have = texs.get(base);
        if (have != null) return have;
        int id = 0;
        byte[] jpg = assets.fishTex.get(base);
        if (jpg != null) {
            android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options();
            o.inScaled = false;
            android.graphics.Bitmap bm = android.graphics.BitmapFactory.decodeByteArray(jpg, 0, jpg.length, o);
            if (bm != null) {
                int[] t = new int[1];
                GLES20.glGenTextures(1, t, 0);
                id = t[0];
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
                GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
                android.opengl.GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bm, 0);
                GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D);
                bm.recycle();
            }
        }
        texs.put(base, id);
        return id;
    }

    private GlMesh mesh(String name) {
        GlMesh m = meshes.get(name);
        if (m == null) {
            MeshData d = assets.fish.get(name);
            if (d == null) d = assets.props.get(name);
            if (d == null) return null;
            m = GlMesh.of(d);
            meshes.put(name, m);
            float lo = 1e9f, hi = -1e9f;
            float[] mn = {1e9f, 1e9f, 1e9f}, mx = {-1e9f, -1e9f, -1e9f};
            for (MeshData.Part part : d.parts) {
                for (int i = 0; i < part.vertexCount; i++) {
                    for (int k = 0; k < 3; k++) {
                        float v = part.vertices[i * MeshData.FLOATS_PER_VERTEX + k];
                        mn[k] = Math.min(mn[k], v);
                        mx[k] = Math.max(mx[k], v);
                    }
                    float z = part.vertices[i * MeshData.FLOATS_PER_VERTEX + 2];
                    lo = Math.min(lo, z);
                    hi = Math.max(hi, z);
                }
            }
            centre.put(name, new float[] {(mn[0] + mx[0]) / 2f, (mn[1] + mx[1]) / 2f, (mn[2] + mx[2]) / 2f});
            extent.put(name, new float[] {hi, Math.max(0.01f, hi - lo)});
        }
        if (!m.isUploaded()) m.upload();
        return m;
    }

    /**
     * Draws the fish of the frame.
     * @param f the frame
     * @param vp view-projection
     * @param eye camera position
     * @param look fog colours
     * @return the number of draw calls
     */
    int draw(FishFrame f, float[] vp, float[] eye, SkyLook look) {
        tris = 0;
        if (f.fishN <= 0 && f.propName == null && f.pN <= 0) return 0;
        if (prog == 0 && !init()) return 0;
        GLES20.glUseProgram(prog);
        GLES20.glUniform3f(uSun, f.screenLight ? 0.25f : 0.4f, f.screenLight ? 0.65f : 0.8f, f.screenLight ? -0.7f : 0.45f);
        GLES20.glUniform1f(uBend, 0f);
        GLES20.glUniform3f(uEye, eye[0], eye[1], eye[2]);
        GLES20.glUniform1f(uFogNear, look.fogNear);
        GLES20.glUniform1f(uFogFar, look.fogFar);
        GLES20.glUniform3fv(uFogColor, 1, look.horizon, 0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glUniform1i(uTex, 0);
        GLES20.glDisable(GLES20.GL_CULL_FACE);
        GLES20.glEnableVertexAttribArray(0);
        GLES20.glEnableVertexAttribArray(1);
        GLES20.glEnableVertexAttribArray(2);
        Species[] all = Species.values();
        int calls = 0;
        for (int i = 0; i < f.fishN && i < FishFrame.FISH; i++) {
            int o = i * FishFrame.FISH_F;
            int si = (int) f.fish[o];
            if (si < 0 || si >= all.length) continue;
            Species sp = all[si];
            float x = f.fish[o + 2], y = f.fish[o + 3], z = f.fish[o + 4];
            float dx = x - eye[0], dy = y - eye[1], dz = z - eye[2];
            int lod = (int) f.fish[o + 1];
            if (lod < 0) {
                float d2 = dx * dx + dy * dy + dz * dz;
                lod = d2 < 5f * 5f ? SpeciesVisuals.NEAR : (d2 < 16f * 16f ? SpeciesVisuals.MID : SpeciesVisuals.FAR);
            }
            if (low && lod == SpeciesVisuals.NEAR) lod = SpeciesVisuals.MID;   // Low: the mid mesh in the fight
            String name = SpeciesVisuals.mesh(sp, lod);
            GlMesh m = mesh(name);
            if (m == null) continue;
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texture(name));
            float[] ex = extent.get(name);
            float meshLen = SpeciesVisuals.meshLength(sp);
            float scale = f.fish[o + 7] / meshLen;
            // model: T * RotY(yaw) * RotX(-pitch) * S
            Mat4.translate(m1, x, y, z);
            Mat4.rotY(m2, f.fish[o + 5]);
            Mat4.multiply(model, m1, m2);
            Mat4.rotX(m2, -f.fish[o + 6]);
            Mat4.multiply(m1, model, m2);
            Mat4.scale(m2, scale, scale, scale);
            Mat4.multiply(model, m1, m2);
            Mat4.multiply(mvp, vp, model);
            GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0);
            GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0);
            boolean far = lod >= SpeciesVisuals.FAR && SpeciesVisuals.hasLevels(sp);
            float amp = far ? 0f : FishAnimator.lateralAmp(f.fish[o + 8], meshLen);
            GLES20.glUniform1f(uZMax, ex[0]);
            GLES20.glUniform1f(uInvLen, 1f / ex[1]);
            GLES20.glUniform1f(uAmp, amp);
            GLES20.glUniform1f(uPhase, f.fish[o + 9]);
            SpeciesVisuals.tint((long) f.fish[o + 11], tint);
            float sh = f.fish[o + 10];
            if (sh > 0f) {
                // a silhouette: pale water colour fading to dark
                col[0] = 0.30f + (0.05f - 0.30f) * sh;
                col[1] = 0.46f + (0.10f - 0.46f) * sh;
                col[2] = 0.50f + (0.14f - 0.50f) * sh;
                GLES20.glUniform3f(uTint, 1f, 1f, 1f);
            } else {
                GLES20.glUniform3f(uTint, tint[0], tint[1], tint[2]);
            }
            GLES20.glUniform1f(uShadow, sh > 0f ? 1f : 0f);
            GLES20.glUniform3f(uShadowCol, col[0], col[1], col[2]);
            tris += m.draw(0, 0, 1, 2);
            calls++;
        }
        if (f.propName != null) {
            GlMesh m = mesh(f.propName);
            if (m != null) {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, palette());
                Mat4.translate(m1, f.propX, f.propY, f.propZ);
                Mat4.rotY(m2, f.propYaw);
                Mat4.multiply(model, m1, m2);
                Mat4.rotX(m2, -f.propPitch);
                Mat4.multiply(m1, model, m2);
                Mat4.scale(m2, f.propScale, f.propScale, f.propScale);
                Mat4.multiply(model, m1, m2);
                float[] cc = centre.get(f.propName);
                Mat4.translate(m2, -cc[0], -cc[1], -cc[2]);
                Mat4.multiply(m1, model, m2);
                System.arraycopy(m1, 0, model, 0, 16);
                Mat4.multiply(mvp, vp, model);
                GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0);
                GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0);
                GLES20.glUniform1f(uZMax, 1f);
                GLES20.glUniform1f(uInvLen, 1f);
                GLES20.glUniform1f(uAmp, 0f);
                GLES20.glUniform1f(uPhase, 0f);
                GLES20.glUniform3f(uTint, 1f, 1f, 1f);
                GLES20.glUniform1f(uShadow, 0f);
                tris += m.draw(0, 0, 1, 2);
                calls++;
            }
        }
        for (int i = 0; i < f.pN; i++) {
            calls += drawListed(f.pName[i], f.pMat, i * 16, f.pBend[i], vp);
        }
        GLES20.glDisableVertexAttribArray(0);
        GLES20.glDisableVertexAttribArray(1);
        GLES20.glDisableVertexAttribArray(2);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0);
        return calls;
    }

    /** Draws the glow disc (see {@link #GLOW}) blended and without writing depth, so what is drawn after it covers it. */
    private int drawGlow(float[] mats, int off, float[] viewProj) {
        if (gprog == 0) {
            gprog = GlUtil.program(GVS, GFS, "aQ");
            if (gprog == 0) return 0;
            guMvp = GlUtil.loc(gprog, "uMvp");
            gquad.put(new float[] {-1f, -1f, 1f, -1f, 1f, 1f, -1f, -1f, 1f, 1f, -1f, 1f});
        }
        System.arraycopy(mats, off, model, 0, 16);
        Mat4.multiply(mvp, viewProj, model);
        GLES20.glUseProgram(gprog);
        GLES20.glUniformMatrix4fv(guMvp, 1, false, mvp, 0);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glDepthMask(false);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        gquad.position(0);
        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 8, gquad);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, 6);
        GLES20.glDepthMask(true);
        GLES20.glDisable(GLES20.GL_BLEND);
        GLES20.glUseProgram(prog);   // the rest of the props use the mesh program again (its attributes 0..2 stay enabled)
        return 1;
    }

    private int drawListed(String name, float[] mats, int off, float bend, float[] viewProj) {
        if (GLOW.equals(name)) return drawGlow(mats, off, viewProj);
        GlMesh m = mesh(name);
        if (m == null) return 0;
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, palette());
        System.arraycopy(mats, off, model, 0, 16);
        Mat4.multiply(mvp, viewProj, model);
        GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0);
        GLES20.glUniformMatrix4fv(uModel, 1, false, model, 0);
        GLES20.glUniform1f(uZMax, 1f);
        GLES20.glUniform1f(uInvLen, 1f);
        GLES20.glUniform1f(uAmp, 0f);
        GLES20.glUniform1f(uPhase, 0f);
        GLES20.glUniform1f(uBend, bend);
        GLES20.glUniform3f(uTint, 1f, 1f, 1f);
        GLES20.glUniform1f(uShadow, 0f);
        tris += m.draw(0, 0, 1, 2);
        GLES20.glUniform1f(uBend, 0f);
        return 1;
    }

    /**
     * Draws the rig (rod, crank, hands) in view space on cleared depth.
     * @param f the frame
     * @param aspect surface width / height
     * @param look fog colours (unused: the rig is never fogged)
     * @return the number of draw calls
     */
    int drawRig(FishFrame f, float aspect, SkyLook look) {
        if (f.rN <= 0) return 0;
        tris = 0;
        if (prog == 0 && !init()) return 0;
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glDepthMask(true);
        GLES20.glUseProgram(prog);
        GLES20.glUniform3f(uSun, 0.4f, 0.8f, 0.45f);
        GLES20.glUniform3f(uEye, 0f, 0f, 0f);
        GLES20.glUniform1f(uFogNear, 1e6f);
        GLES20.glUniform1f(uFogFar, 2e6f);
        GLES20.glUniform3fv(uFogColor, 1, look.horizon, 0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glUniform1i(uTex, 0);
        GLES20.glDisable(GLES20.GL_CULL_FACE);
        GLES20.glEnableVertexAttribArray(0);
        GLES20.glEnableVertexAttribArray(1);
        GLES20.glEnableVertexAttribArray(2);
        Mat4.perspective(rigProj, f.fovY, aspect, 0.04f, 160f);
        int calls = 0;
        for (int i = 0; i < f.rN; i++) calls += drawListed(f.rName[i], f.rMat, i * 16, f.rBend[i], rigProj);
        GLES20.glDisableVertexAttribArray(0);
        GLES20.glDisableVertexAttribArray(1);
        GLES20.glDisableVertexAttribArray(2);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0);
        return calls;
    }

    private final float[] rigProj = new float[16];
}
