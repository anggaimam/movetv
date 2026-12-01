package com.wiggleplay.app.gl.fishing;

import android.opengl.GLES20;

import com.wiggleplay.app.gl.GlMesh;
import com.wiggleplay.app.gl.Mat4;
import com.wiggleplay.app.gl.MeshData;
import com.wiggleplay.app.gl.PaletteSwatches;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * F-07: draws the fishing ship (two levels of detail, palette texture, hemisphere light, fog) and the boat's spray and foam sprites.
 * GL thread only, except the constructor. The meshes and the palette pixels come ready from {@link BoatAssets}.
 */
final class BoatGl {
    private static final String VS =
            "uniform mat4 uMvp;\nuniform mat4 uModel;\nuniform vec3 uEye;\nuniform float uFogNear;\nuniform float uFogFar;\n"
            + "attribute vec3 aPos;\nattribute vec3 aNormal;\nattribute vec2 aUv;\n"
            + "varying vec2 vUv;\nvarying vec3 vLight;\nvarying float vFog;\n"
            + "void main() {\n"
            + "  vec4 w = uModel * vec4(aPos, 1.0);\n"
            + "  vec3 n = normalize((uModel * vec4(aNormal, 0.0)).xyz);\n"
            + "  vec3 sun = normalize(vec3(0.4, 0.8, 0.45));\n"
            + "  vLight = mix(vec3(0.42, 0.42, 0.40), vec3(0.62, 0.68, 0.76), 0.5 + 0.5 * n.y) + vec3(0.62, 0.58, 0.50) * max(dot(n, sun), 0.0);\n"
            + "  vFog = clamp((length(w.xyz - uEye) - uFogNear) / (uFogFar - uFogNear), 0.0, 1.0);\n"
            + "  vUv = aUv;\n  gl_Position = uMvp * vec4(aPos, 1.0);\n}\n";
    private static final String FS =
            "precision mediump float;\nuniform sampler2D uTex;\nuniform vec3 uFogColor;\nuniform float uGlow;\n"
            + "varying vec2 vUv;\nvarying vec3 vLight;\nvarying float vFog;\n"
            + "void main() {\n"
            + "  vec3 c = texture2D(uTex, vUv).rgb;\n"
            + "  vec3 lit = uGlow > 0.5 ? c * 1.6 + vec3(0.25, 0.2, 0.05) * uGlow : c * vLight;\n"
            + "  gl_FragColor = vec4(mix(lit, uFogColor, vFog), 1.0);\n}\n";
    private static final String PVS =
            "uniform mat4 uVp;\nuniform vec3 uRight;\nuniform vec3 uUp;\nattribute vec3 aPos;\nattribute vec3 aQ;\nattribute float aA;\n"
            + "varying vec3 vQ;\nvarying float vA;\n"
            + "void main() {\n  vQ = aQ;\n  vA = aA;\n"
            + "  vec3 p = aPos + (uRight * aQ.x + uUp * aQ.y) * aQ.z;\n  gl_Position = uVp * vec4(p, 1.0);\n}\n";
    private static final String PFS =
            "precision mediump float;\nvarying vec3 vQ;\nvarying float vA;\n"
            + "void main() {\n  float d = length(vQ.xy);\n"
            + "  float a = (1.0 - smoothstep(0.72, 0.97, d)) * vA;\n  vec3 col = mix(vec3(0.62, 0.82, 0.96), vec3(1.0), clamp(1.0 - d * 0.9 + vQ.y * 0.25, 0.0, 1.0));\n  gl_FragColor = vec4(col, a);\n}\n";

    private static final String RVS =
            "uniform mat4 uVp;\nattribute vec3 aPos;\nattribute vec3 aQ;\nattribute float aA;\nvarying vec3 vQ;\nvarying float vA;\n"
            + "void main() {\n  vQ = aQ;\n  vA = aA;\n  gl_Position = uVp * vec4(aPos, 1.0);\n}\n";
    // aQ = (across -1..1, metres along the ribbon, seed); lacy foam: two octaves of value noise cut by a threshold that closes up as it ages
    private static final String RFS =
            "#ifdef GL_FRAGMENT_PRECISION_HIGH\nprecision highp float;\n#else\nprecision mediump float;\n#endif\n"
            + "varying vec3 vQ;\nvarying float vA;\n"
            + "float h(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }\n"
            + "vec2 h2(vec2 p) { return vec2(h(p), h(p + 17.3)); }\n"
            + "float vn(vec2 p) { vec2 i = floor(p); vec2 f = fract(p); f = f * f * (3.0 - 2.0 * f);\n"
            + "  return mix(mix(h(i), h(i + vec2(1.0, 0.0)), f.x), mix(h(i + vec2(0.0, 1.0)), h(i + vec2(1.0, 1.0)), f.x), f.y); }\n"
            // cellular foam: F2 - F1 is small along the edges of the cells, which are drawn as white lines round dark holes
            + "float cells(vec2 p) { vec2 i = floor(p); vec2 f = fract(p); float d1 = 9.0; float d2 = 9.0;\n"
            + "  for (int y = -1; y <= 1; y++) { for (int x = -1; x <= 1; x++) { vec2 g = vec2(float(x), float(y));\n"
            + "    vec2 r = g + h2(i + g) - f; float d = dot(r, r); if (d < d1) { d2 = d1; d1 = d; } else if (d < d2) { d2 = d; } } }\n"
            + "  return sqrt(d2) - sqrt(d1); }\n"
            + "void main() {\n"
            + "  float wm = vQ.z;\n"                       // half width in metres
            + "  vec2 p = vec2(vQ.x * wm, vQ.y) * 0.75;\n"  // about 1.3 m cells, round
            + "  float edge = abs(vQ.x) + (vn(p * 1.3) - 0.5) * 0.45;\n"
            + "  float core = 1.0 - smoothstep(0.55, 1.0, edge);\n"
            + "  float young = smoothstep(0.55, 0.95, vA);\n"                        // fresh foam is solid near the boat
            + "  float lw = mix(0.30, 0.07, 1.0 - vA);\n"                            // cell walls thin out as it ages
            + "  float c = cells(p + vn(p * 2.1) * 0.5);\n"
            + "  float walls = 1.0 - smoothstep(lw * 0.5, lw, c);\n"
            + "  float fine = smoothstep(0.62, 0.8, vn(p * 5.0 + 7.0));\n"            // bubbles and flecks
            + "  float foam = max(max(young * 0.9, walls), fine * 0.8 * vA);\n"
            + "  float a = max(foam, 0.2) * core * clamp(vA * 1.7, 0.0, 1.0);\n"
            + "  a = max(a * 0.95, 0.0);\n"
            + "  vec3 col = mix(vec3(0.50, 0.74, 0.90), vec3(1.0), clamp(foam + 0.15, 0.0, 1.0));\n"
            + "  gl_FragColor = vec4(col, a);\n}\n";

    private final BoatAssets assets;
    private GlMesh hi, lo;
    private int tex, prog, pprog, rprog, rVp;
    private int uMvp, uModel, uEye, uFogNear, uFogFar, uTex, uFogColor, uGlow;
    private int pVp, pRight, pUp;
    private final float[][] localHi, localLo, worldHi, worldLo;
    private final float[] boatM = new float[16], t1 = new float[16], t2 = new float[16], partM = new float[16], mvp = new float[16];
    private final FloatBuffer pbuf = ByteBuffer.allocateDirect(Math.max(FishFrame.PARTICLES, FishFrame.RIBBONS * FishFrame.RIB_PTS * 2) * 6 * 7 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    private final float[] pdata = new float[Math.max(FishFrame.PARTICLES, FishFrame.RIBBONS * FishFrame.RIB_PTS * 2) * 6 * 7];
    private int tris;

    BoatGl(BoatAssets assets) {
        this.assets = assets;
        localHi = locals(assets.ship);
        localLo = locals(assets.lod1);
        worldHi = new float[assets.ship.parts.length][16];
        worldLo = new float[assets.lod1.parts.length][16];
        compose(assets.ship, localHi, worldHi);
        compose(assets.lod1, localLo, worldLo);
    }

    private static float[][] locals(MeshData m) {
        float[][] out = new float[m.parts.length][16];
        float[] r = new float[16];
        for (int i = 0; i < m.parts.length; i++) {
            MeshData.Part p = m.parts[i];
            Mat4.fromQuat(r, p.rotation[0], p.rotation[1], p.rotation[2], p.rotation[3]);
            for (int c = 0; c < 3; c++) {
                float s = p.scale[c];
                for (int k = 0; k < 3; k++) r[c * 4 + k] *= s;
            }
            r[12] = p.translation[0];
            r[13] = p.translation[1];
            r[14] = p.translation[2];
            System.arraycopy(r, 0, out[i], 0, 16);
        }
        return out;
    }

    private static void compose(MeshData m, float[][] local, float[][] world) {
        for (int i = 0; i < m.parts.length; i++) {
            int par = m.parts[i].parent;
            if (par < 0 || par >= i) System.arraycopy(local[i], 0, world[i], 0, 16);
            else Mat4.multiply(world[i], world[par], local[i]);
        }
    }

    void onContextLost() {
        if (hi != null) hi.invalidate();
        if (lo != null) lo.invalidate();
        tex = 0;
        prog = 0;
        pprog = 0;
        rprog = 0;
    }

    private boolean init() {
        prog = GlUtil.program(VS, FS, "aPos", "aNormal", "aUv");
        pprog = GlUtil.program(PVS, PFS, "aPos", "aQ", "aA");
        rprog = GlUtil.program(RVS, RFS, "aPos", "aQ", "aA");
        if (prog == 0 || pprog == 0 || rprog == 0) return false;
        rVp = GlUtil.loc(rprog, "uVp");
        uMvp = GlUtil.loc(prog, "uMvp");
        uModel = GlUtil.loc(prog, "uModel");
        uEye = GlUtil.loc(prog, "uEye");
        uFogNear = GlUtil.loc(prog, "uFogNear");
        uFogFar = GlUtil.loc(prog, "uFogFar");
        uTex = GlUtil.loc(prog, "uTex");
        uFogColor = GlUtil.loc(prog, "uFogColor");
        uGlow = GlUtil.loc(prog, "uGlow");
        pVp = GlUtil.loc(pprog, "uVp");
        pRight = GlUtil.loc(pprog, "uRight");
        pUp = GlUtil.loc(pprog, "uUp");
        if (hi == null) {
            hi = GlMesh.of(assets.ship);
            lo = GlMesh.of(assets.lod1);
        }
        hi.upload();
        lo.upload();
        int[] t = new int[1];
        GLES20.glGenTextures(1, t, 0);
        tex = t[0];
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
        int n = PaletteSwatches.SIZE;
        ByteBuffer bb = ByteBuffer.allocateDirect(n * n * 4).order(ByteOrder.nativeOrder());
        for (int i = 0; i < n * n; i++) {
            int c = assets.pixels[i];
            bb.put((byte) (c >> 16)).put((byte) (c >> 8)).put((byte) c).put((byte) (c >>> 24));
        }
        bb.position(0);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, n, n, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, bb);
        return true;
    }

    /** @return triangles drawn by the last {@link #drawShip} */
    int tris() {
        return tris;
    }

    /** Draws the ship. */
    void drawShip(FishFrame f, float[] vp, float[] eye, SkyLook look) {
        tris = 0;
        if (prog == 0 && !init()) return;
        if (!hi.isUploaded()) {
            hi.upload();
            lo.upload();
        }
        float dx = f.shipX - eye[0], dy = f.shipY - eye[1], dz = f.shipZ - eye[2];
        boolean far = dx * dx + dy * dy + dz * dz > 25f * 25f;
        GlMesh m = far ? lo : hi;
        MeshData md = far ? assets.lod1 : assets.ship;
        float[][] w = far ? worldLo : worldHi;
        // model: T * RotY(yaw) * RotX(-pitch) * RotZ(-roll)
        Mat4.translate(boatM, f.shipX, f.shipY, f.shipZ);
        Mat4.rotY(t1, f.shipYaw);
        Mat4.multiply(t2, boatM, t1);
        Mat4.rotX(t1, -f.shipPitch);
        Mat4.multiply(boatM, t2, t1);
        Mat4.rotZ(t1, -f.shipRoll);
        Mat4.multiply(t2, boatM, t1);
        GLES20.glUseProgram(prog);
        GLES20.glUniform3f(uEye, eye[0], eye[1], eye[2]);
        GLES20.glUniform1f(uFogNear, look.fogNear);
        GLES20.glUniform1f(uFogFar, look.fogFar);
        GLES20.glUniform3fv(uFogColor, 1, look.horizon, 0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, tex);
        GLES20.glUniform1i(uTex, 0);
        GLES20.glEnable(GLES20.GL_CULL_FACE);
        GLES20.glCullFace(GLES20.GL_BACK);
        if (m.doubleSided()) GLES20.glDisable(GLES20.GL_CULL_FACE);
        GLES20.glEnableVertexAttribArray(0);
        GLES20.glEnableVertexAttribArray(1);
        GLES20.glEnableVertexAttribArray(2);
        for (int i = 0; i < md.parts.length; i++) {
            Mat4.multiply(partM, t2, w[i]);
            Mat4.multiply(mvp, vp, partM);
            GLES20.glUniformMatrix4fv(uMvp, 1, false, mvp, 0);
            GLES20.glUniformMatrix4fv(uModel, 1, false, partM, 0);
            boolean glow = "light".equals(md.parts[i].name);
            GLES20.glUniform1f(uGlow, glow ? 0.2f + 0.8f * f.lamp : 0f);
            tris += m.draw(i, 0, 1, 2);
        }
        GLES20.glDisableVertexAttribArray(0);
        GLES20.glDisableVertexAttribArray(1);
        GLES20.glDisableVertexAttribArray(2);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0);
        GLES20.glDisable(GLES20.GL_CULL_FACE);
    }

    /** Draws the foam ribbons (wake arms and stern churn) flat on the water, after the water. */
    void drawRibbons(FishFrame f, float[] vp) {
        if (rprog == 0 && !init()) return;
        int o = 0, segs = 0;
        for (int r = 0; r < FishFrame.RIBBONS; r++) {
            int n = f.ribN[r];
            for (int i = 0; i + 1 < n; i++) {
                int a = (r * FishFrame.RIB_PTS + i) * FishFrame.RIB_F, b = a + FishFrame.RIB_F;
                // across direction: perpendicular to the ribbon, in the water plane
                float dx = f.rib[b] - f.rib[a], dz = f.rib[b + 2] - f.rib[a + 2];
                float l = (float) Math.sqrt(dx * dx + dz * dz);
                if (l < 1e-4f) continue;
                float nx = -dz / l, nz = dx / l;
                for (int e = 0; e < 6; e++) {
                    boolean newer = e == 0 || e == 3 || e == 5;     // vertices of the two triangles: (a-),(b-),(b+),(a-),(b+),(a+)
                    float side = (e == 0 || e == 1 || e == 3) ? -1f : 1f;
                    int pt = newer ? a : b;
                    float w = f.rib[pt + 3];
                    pdata[o++] = f.rib[pt] + nx * w * side;
                    pdata[o++] = f.rib[pt + 1];
                    pdata[o++] = f.rib[pt + 2] + nz * w * side;
                    pdata[o++] = side;
                    pdata[o++] = f.rib[pt + 5] + r * 37f;
                    pdata[o++] = f.rib[pt + 3];
                    pdata[o++] = f.rib[pt + 4];
                }
                segs++;
            }
        }
        if (segs == 0) return;
        pbuf.position(0);
        pbuf.put(pdata, 0, o);
        GLES20.glUseProgram(rprog);
        GLES20.glUniformMatrix4fv(rVp, 1, false, vp, 0);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glDepthMask(false);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glEnableVertexAttribArray(0);
        GLES20.glEnableVertexAttribArray(1);
        GLES20.glEnableVertexAttribArray(2);
        pbuf.position(0);
        GLES20.glVertexAttribPointer(0, 3, GLES20.GL_FLOAT, false, 28, pbuf);
        pbuf.position(3);
        GLES20.glVertexAttribPointer(1, 3, GLES20.GL_FLOAT, false, 28, pbuf);
        pbuf.position(6);
        GLES20.glVertexAttribPointer(2, 1, GLES20.GL_FLOAT, false, 28, pbuf);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, segs * 6);
        GLES20.glDisableVertexAttribArray(0);
        GLES20.glDisableVertexAttribArray(1);
        GLES20.glDisableVertexAttribArray(2);
        GLES20.glDepthMask(true);
        GLES20.glDisable(GLES20.GL_BLEND);
        tris += segs * 2;
    }

    /** Draws the particles as soft white sprites facing the camera (after the water). */
    void drawParticles(FishFrame f, float[] vp, float[] view) {
        if (f.partN <= 0) return;
        if (pprog == 0 && !init()) return;
        final float[] qx = {-1f, 1f, 1f, -1f, 1f, -1f}, qy = {-1f, -1f, 1f, -1f, 1f, 1f};
        int n = Math.min(f.partN, FishFrame.PARTICLES);
        int o = 0;
        for (int i = 0; i < n; i++) {
            for (int v = 0; v < 6; v++) {
                pdata[o++] = f.part[i * 5];
                pdata[o++] = f.part[i * 5 + 1];
                pdata[o++] = f.part[i * 5 + 2];
                pdata[o++] = qx[v];
                pdata[o++] = qy[v];
                pdata[o++] = f.part[i * 5 + 3];
                pdata[o++] = f.part[i * 5 + 4];
            }
        }
        pbuf.position(0);
        pbuf.put(pdata, 0, o);
        GLES20.glUseProgram(pprog);
        GLES20.glUniformMatrix4fv(pVp, 1, false, vp, 0);
        GLES20.glUniform3f(pRight, view[0], view[4], view[8]);
        GLES20.glUniform3f(pUp, view[1], view[5], view[9]);
        GLES20.glEnable(GLES20.GL_BLEND);
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA);
        GLES20.glDepthMask(false);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glEnableVertexAttribArray(0);
        GLES20.glEnableVertexAttribArray(1);
        GLES20.glEnableVertexAttribArray(2);
        pbuf.position(0);
        GLES20.glVertexAttribPointer(0, 3, GLES20.GL_FLOAT, false, 28, pbuf);
        pbuf.position(3);
        GLES20.glVertexAttribPointer(1, 3, GLES20.GL_FLOAT, false, 28, pbuf);
        pbuf.position(6);
        GLES20.glVertexAttribPointer(2, 1, GLES20.GL_FLOAT, false, 28, pbuf);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, n * 6);
        GLES20.glDisableVertexAttribArray(0);
        GLES20.glDisableVertexAttribArray(1);
        GLES20.glDisableVertexAttribArray(2);
        GLES20.glDepthMask(true);
        GLES20.glDisable(GLES20.GL_BLEND);
        tris += n * 2;
    }
}
