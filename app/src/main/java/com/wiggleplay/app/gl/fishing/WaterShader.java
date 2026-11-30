package com.wiggleplay.app.gl.fishing;

/**
 * GLSL of the water. The vertex shader sums the same four sines as {@code WaveField} (the CPU reference), fed by uniforms; the
 * amplitude shrinks to 25% in water shallower than 1 m (the depth arrives as an attribute, depth / 6 m) and fades to zero at the outer
 * edge of the outermost ring so that the flat lake beyond meets it without a crack. The fragment shader colours by depth, adds a
 * fresnel-like sky tint, a sun glint, foam in the shallows, around the boat wake and splash rings, and fog.
 */
final class WaterShader {
    private WaterShader() { }

    static final String VS =
            "uniform mat4 uVp;\n"
            + "uniform float uTime;\n"
            + "uniform vec2 uDir[4];\n"
            + "uniform vec4 uWave[4];\n"          // wave number, amplitude, angular speed, phase
            + "uniform float uWind;\n"
            + "uniform float uSines;\n"
            + "uniform float uFrame;\n"
            + "uniform vec2 uCentre;\n"
            + "uniform vec3 uFade;\n"            // centre x, centre z, outer half extent
            + "attribute vec2 aXZ;\n"
            + "attribute float aDepth;\n"
            + "varying vec3 vWorld;\n"
            + "varying vec3 vN;\n"
            + "varying float vDepth;\n"
            + "void main() {\n"
            + "  vec2 xz = aXZ + uCentre * uFrame;\n"
            + "  float depthM = aDepth * 6.0;\n"
            + "  float edge = max(abs(xz.x - uFade.x), abs(xz.y - uFade.y));\n"
            + "  float fade = 1.0 - smoothstep(uFade.z * 0.85, uFade.z, edge);\n"
            + "  float amp = mix(0.25, 1.0, clamp(depthM, 0.0, 1.0)) * uWind * fade;\n"
            + "  float h = 0.0;\n"
            + "  vec2 g = vec2(0.0);\n"
            + "  for (int i = 0; i < 4; i++) {\n"
            + "    if (float(i) < uSines) {\n"
            + "      float ph = dot(uDir[i], xz) * uWave[i].x + uTime * uWave[i].z + uWave[i].w;\n"
            + "      h += uWave[i].y * sin(ph);\n"
            + "      g += uWave[i].y * uWave[i].x * cos(ph) * uDir[i];\n"
            + "    }\n"
            + "  }\n"
            + "  h *= amp;\n"
            + "  g *= amp;\n"
            + "  vWorld = vec3(xz.x, h, xz.y);\n"
            + "  vN = normalize(vec3(-g.x, 1.0, -g.y));\n"
            + "  vDepth = aDepth;\n"
            + "  gl_Position = uVp * vec4(vWorld, 1.0);\n"
            + "}\n";

    static final String FS =
            // uniforms shared with the vertex shader (uTime) must have the same precision in both: the vertex shader is highp
            "#ifdef GL_FRAGMENT_PRECISION_HIGH\n"
            + "precision highp float;\n"
            + "#else\n"
            + "precision mediump float;\n"
            + "#endif\n"
            + "#ifdef GL_FRAGMENT_PRECISION_HIGH\n"
            + "varying highp vec3 vWorld;\n"
            + "#else\n"
            + "varying mediump vec3 vWorld;\n"
            + "#endif\n"
            + "varying vec3 vN;\n"
            + "varying float vDepth;\n"
            + "uniform vec3 uEye;\n"
            + "uniform float uTime;\n"
            + "uniform vec3 uShallow;\n"
            + "uniform vec3 uDeep;\n"
            + "uniform vec3 uSkyTop;\n"
            + "uniform vec3 uHorizon;\n"
            + "uniform vec3 uToSun;\n"
            + "uniform float uFogNear;\n"
            + "uniform float uFogFar;\n"
            + "uniform float uGlint;\n"
            + "uniform float uWobble;\n"            // 0 none, 1 two scrolling patterns, 2 one scrolling normal
            + "uniform vec4 uWake[6];\n"            // x, z, strength, radius
            + "uniform vec4 uSplash[8];\n"          // x, z, radius, alpha
            + "void main() {\n"
            + "  vec3 n = normalize(vN);\n"
            + "  vec2 p = vWorld.xz;\n"
            + "  if (uWobble > 1.5) {\n"
            + "    n.xz += 0.05 * vec2(sin(p.x * 0.7 + uTime * 0.6), sin(p.y * 0.9 - uTime * 0.5));\n"
            + "    n = normalize(n);\n"
            + "  } else if (uWobble > 0.5) {\n"
            + "    n.xz += 0.035 * vec2(sin(p.x * 0.9 + uTime * 0.7) + sin(p.y * 1.7 - uTime * 0.5),\n"
            + "                         sin(p.y * 0.8 + uTime * 0.6) + sin(p.x * 1.3 + uTime * 0.4));\n"
            + "    n = normalize(n);\n"
            + "  }\n"
            + "  vec3 toEye = uEye - vWorld;\n"
            + "  float dist = length(toEye);\n"
            + "  vec3 v = toEye / max(dist, 0.001);\n"
            + "  float depthM = vDepth * 6.0;\n"
            + "  vec3 col = mix(uShallow, uDeep, clamp(vDepth * 1.4, 0.0, 1.0));\n"
            + "  float alpha = mix(0.55, 0.95, clamp(vDepth, 0.0, 1.0));\n"
            + "  float fres = pow(1.0 - max(dot(n, v), 0.0), 3.0);\n"
            + "  vec3 r = reflect(-v, n);\n"
            + "  vec3 sky = mix(uHorizon, uSkyTop, clamp(r.y, 0.0, 1.0));\n"
            + "  col = mix(col, sky, clamp(fres * 0.75, 0.0, 0.85));\n"
            + "  alpha = clamp(alpha + fres * 0.4, 0.0, 1.0);\n"
            + "  if (uGlint > 0.5) {\n"
            + "    float gl = pow(max(dot(r, uToSun), 0.0), 48.0);\n"
            + "    col += vec3(1.0, 0.96, 0.85) * gl * 0.9;\n"
            + "  }\n"
            + "  float foam = smoothstep(0.0, 1.0, 1.0 - depthM / 1.2) * (0.55 + 0.25 * sin(p.x * 2.1 + p.y * 1.7 + uTime * 1.3));\n"
            + "  for (int i = 0; i < 6; i++) {\n"
            + "    if (uWake[i].z > 0.001) {\n"
            + "      float d = distance(p, uWake[i].xy);\n"
            + "      foam += uWake[i].z * smoothstep(uWake[i].w, uWake[i].w * 0.35, d) * 0.7;\n"
            + "    }\n"
            + "  }\n"
            + "  for (int i = 0; i < 8; i++) {\n"
            + "    if (uSplash[i].w > 0.001) {\n"
            + "      float d = abs(distance(p, uSplash[i].xy) - uSplash[i].z);\n"
            + "      foam += uSplash[i].w * smoothstep(0.16, 0.0, d);\n"
            + "    }\n"
            + "  }\n"
            + "  foam = clamp(foam, 0.0, 1.0);\n"
            + "  col = mix(col, vec3(0.96, 0.98, 1.0), foam);\n"
            + "  alpha = max(alpha, foam * 0.9);\n"
            + "  float f = clamp((dist - uFogNear) / (uFogFar - uFogNear), 0.0, 1.0);\n"
            + "  col = mix(col, uHorizon, f * f);\n"
            + "  gl_FragColor = vec4(col, alpha);\n"
            + "}\n";

    /**
     * Cheap fragment shader for the far rings: depth colour, a scrolling normal (two sines, so the water visibly moves), the sky
     * reflected by that normal, a sun glint (squares, no pow) and fog; no loops, no foam.
     */
    static final String FS_LITE =
            "#ifdef GL_FRAGMENT_PRECISION_HIGH\n"
            + "precision highp float;\n"
            + "#else\n"
            + "precision mediump float;\n"
            + "#endif\n"
            + "varying vec3 vWorld;\n"
            + "varying vec3 vN;\n"
            + "varying float vDepth;\n"
            + "uniform vec3 uEye;\n"
            + "uniform float uTime;\n"
            + "uniform vec3 uShallow;\n"
            + "uniform vec3 uDeep;\n"
            + "uniform vec3 uSkyTop;\n"
            + "uniform vec3 uHorizon;\n"
            + "uniform vec3 uToSun;\n"
            + "uniform float uFogNear;\n"
            + "uniform float uFogFar;\n"
            + "void main() {\n"
            + "  vec2 p = vWorld.xz;\n"
            + "  vec3 n = vN;\n"
            + "  n.xz += 0.06 * vec2(sin(p.x * 0.45 + p.y * 0.2 + uTime * 0.7), sin(p.y * 0.55 - p.x * 0.15 - uTime * 0.6));\n"
            + "  n = normalize(n);\n"
            + "  vec3 toEye = uEye - vWorld;\n"
            + "  float dist = length(toEye);\n"
            + "  vec3 v = toEye / max(dist, 0.001);\n"
            + "  float c = max(dot(n, v), 0.0);\n"
            + "  float fres = (1.0 - c) * (1.0 - c);\n"
            + "  vec3 col = mix(uShallow, uDeep, clamp(vDepth * 1.4, 0.0, 1.0));\n"
            + "  vec3 r = reflect(-v, n);\n"
            + "  vec3 sky = mix(uHorizon, uSkyTop, clamp(r.y, 0.0, 1.0));\n"
            + "  col = mix(col, sky, clamp(fres * 0.8, 0.0, 0.8));\n"
            + "  float g = max(dot(r, uToSun), 0.0);\n"
            + "  g *= g; g *= g; g *= g; g *= g; g *= g;\n"      // ^32
            + "  col += vec3(1.0, 0.96, 0.85) * g * 0.8;\n"
            + "  float f = clamp((dist - uFogNear) / (uFogFar - uFogNear), 0.0, 1.0);\n"
            + "  col = mix(col, uHorizon, f * f);\n"
            + "  gl_FragColor = vec4(col, clamp(mix(0.6, 0.95, clamp(vDepth, 0.0, 1.0)) + fres * 0.3, 0.0, 1.0));\n"
            + "}\n";

    /** Test shader: one flat colour (shows what the geometry and blending alone cost). */
    static final String FS_FLAT =
            "precision mediump float;\n"
            + "uniform vec3 uShallow;\n"
            + "void main() {\n"
            + "  gl_FragColor = vec4(uShallow, 0.8);\n"
            + "}\n";
}
