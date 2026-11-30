package com.wiggleplay.app.gl.fishing;

import android.opengl.GLES20;
import android.util.Log;

/** Small helpers to build GL programs. GL thread only. */
final class GlUtil {
    private static final String TAG = "WigglePlayGL";

    private GlUtil() { }

    /** The last shader or program failure (type and info log), or null; the speed test shows it on the screen. */
    static volatile String lastError;

    static int compile(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) {
            String log = GLES20.glGetShaderInfoLog(s);
            lastError = (type == GLES20.GL_VERTEX_SHADER ? "vertex" : "fragment") + " shader: " + log;
            Log.e(TAG, "shader failed: " + log);
            GLES20.glDeleteShader(s);
            return 0;
        }
        return s;
    }

    /**
     * Builds a program.
     * @param vs vertex shader source
     * @param fs fragment shader source
     * @param attribs attribute names, bound to locations 0, 1, 2...
     * @return the program, or 0 when it failed
     */
    static int program(String vs, String fs, String... attribs) {
        int v = compile(GLES20.GL_VERTEX_SHADER, vs), f = compile(GLES20.GL_FRAGMENT_SHADER, fs);
        if (v == 0 || f == 0) return 0;
        int p = GLES20.glCreateProgram();
        GLES20.glAttachShader(p, v);
        GLES20.glAttachShader(p, f);
        for (int i = 0; i < attribs.length; i++) GLES20.glBindAttribLocation(p, i, attribs[i]);
        GLES20.glLinkProgram(p);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        GLES20.glDeleteShader(v);
        GLES20.glDeleteShader(f);
        if (ok[0] == 0) {
            String log = GLES20.glGetProgramInfoLog(p);
            lastError = "link: " + log;
            Log.e(TAG, "program failed: " + log);
            GLES20.glDeleteProgram(p);
            return 0;
        }
        return p;
    }

    static int loc(int program, String name) {
        return GLES20.glGetUniformLocation(program, name);
    }
}
