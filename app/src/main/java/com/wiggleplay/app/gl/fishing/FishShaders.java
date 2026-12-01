package com.wiggleplay.app.gl.fishing;

/** GLSL of the terrain, the sky and the droplets of Gone Fishing (the water has its own, {@link WaterShader}). */
final class FishShaders {
    private FishShaders() { }

    /** Terrain: vertex colours with the light baked in, fog towards the horizon colour. */
    static final String TERRAIN_VS =
            "uniform mat4 uVp;\n"
            + "uniform vec3 uEye;\n"
            + "uniform float uFogNear;\n"
            + "uniform float uFogFar;\n"
            + "uniform vec3 uTex;\n"      // texture origin x, origin z, 1 / covered width; the w switch is uTexOn
            + "uniform float uTexOn;\n"
            + "uniform vec3 uNear;\n"
            + "uniform float uNearOn;\n"
            + "attribute vec3 aPos;\n"
            + "attribute vec3 aCol;\n"
            + "varying vec3 vCol;\n"
            + "varying float vFog;\n"
            + "varying float vOn;\n"
            + "varying highp vec2 vUv;\n"
            + "varying highp vec2 vNuv;\n"
            + "varying float vNearOn;\n"
            + "void main() {\n"
            + "  vCol = aCol;\n"
            + "  vOn = uTexOn;\n"
            + "  vNearOn = uNearOn;\n"
            + "  vNuv = (aPos.xz - uNear.xy) * uNear.z;\n"
            + "  vUv = (aPos.xz - uTex.xy) * uTex.z;\n"
            + "  float d = length(aPos - uEye);\n"
            + "  float f = clamp((d - uFogNear) / (uFogFar - uFogNear), 0.0, 1.0);\n"
            + "  vFog = f * f;\n"
            + "  gl_Position = uVp * vec4(aPos, 1.0);\n"
            + "}\n";

    static final String TERRAIN_FS =
            "precision mediump float;\n"
            + "uniform vec3 uFogColor;\n"
            + "uniform vec3 uTint;\n"
            + "uniform sampler2D uGround;\n"
            + "uniform sampler2D uNearG;\n"
            + "varying vec3 vCol;\n"
            + "varying float vFog;\n"
            + "varying float vOn;\n"
            + "varying highp vec2 vUv;\n"
            + "varying highp vec2 vNuv;\n"
            + "varying float vNearOn;\n"
            + "void main() {\n"
            + "  vec3 g = texture2D(uGround, vUv).rgb;\n"
            + "  vec2 e = abs(vNuv - 0.5);\n"
            + "  float w = vNearOn * (1.0 - smoothstep(0.36, 0.48, max(e.x, e.y)));\n"
            + "  if (w > 0.0) g = mix(g, texture2D(uNearG, vNuv).rgb, w);\n"
            + "  vec3 c = vCol * uTint * mix(vec3(1.0), g, vOn);\n"
            + "  gl_FragColor = vec4(mix(c, uFogColor, vFog), 1.0);\n"
            + "}\n";

    /** Sky: a full-screen gradient from the horizon colour up to the top colour; no depth. */
    static final String SKY_VS =
            "attribute vec2 aPos;\n"
            + "varying float vY;\n"
            + "void main() {\n"
            + "  vY = aPos.y;\n"
            + "  gl_Position = vec4(aPos, 0.999, 1.0);\n"
            + "}\n";

    static final String SKY_FS =
            "precision mediump float;\n"
            + "uniform vec3 uTop;\n"
            + "uniform vec3 uHorizon;\n"
            + "uniform float uHorizonY;\n"
            + "varying float vY;\n"
            + "void main() {\n"
            + "  float t = clamp((vY - uHorizonY) / max(1.0 - uHorizonY, 0.2), 0.0, 1.0);\n"
            + "  gl_FragColor = vec4(mix(uHorizon, uTop, pow(t, 0.55)), 1.0);\n"
            + "}\n";

    /** Droplets of a splash: round points that shrink with distance. */
    static final String DROP_VS =
            "uniform mat4 uVp;\n"
            + "uniform float uPointScale;\n"
            + "attribute vec4 aDrop;\n"
            + "varying float vAlpha;\n"
            + "void main() {\n"
            + "  vAlpha = aDrop.w;\n"
            + "  gl_Position = uVp * vec4(aDrop.xyz, 1.0);\n"
            + "  gl_PointSize = clamp(uPointScale / max(gl_Position.w, 0.5), 2.0, 16.0);\n"
            + "}\n";

    static final String DROP_FS =
            "precision mediump float;\n"
            + "varying float vAlpha;\n"
            + "void main() {\n"
            + "  vec2 c = gl_PointCoord - vec2(0.5);\n"
            + "  float d = dot(c, c);\n"
            + "  if (d > 0.25) discard;\n"
            + "  gl_FragColor = vec4(0.92, 0.97, 1.0, vAlpha * (1.0 - d * 3.0));\n"
            + "}\n";
}
