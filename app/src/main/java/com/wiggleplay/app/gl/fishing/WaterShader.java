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
            + "varying vec4 vUv;\n"                 // two scrolling coordinates into the water normal map, from the vertex so the pixel does no maths
            + "void main() {\n"
            + "  vec2 xz = aXZ + uCentre * uFrame;\n"
            + "  vUv = vec4(xz * 0.017 + vec2(0.010, 0.006) * uTime, xz * 0.060 + vec2(-0.025, 0.018) * uTime);\n"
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


    private static final String PREC =
            // uniforms shared with the vertex shader (uTime) must have the same precision in both: the vertex shader is highp
            "#ifdef GL_FRAGMENT_PRECISION_HIGH\n"
            + "precision highp float;\n"
            + "#else\n"
            + "precision mediump float;\n"
            + "#endif\n";

    /** The part both fragment shaders share: the uniforms, and the surface normal from two taps of the (mipmapped) water normal map. */
    private static final String COMMON =
            "varying vec3 vWorld;\n"
            + "varying vec3 vN;\n"
            + "varying float vDepth;\n"
            + "varying vec4 vUv;\n"
            + "uniform sampler2D uNormal;\n"
            + "uniform vec3 uEye;\n"
            + "uniform float uTime;\n"
            + "uniform vec3 uShallow;\n"
            + "uniform vec3 uDeep;\n"
            + "uniform vec3 uSkyTop;\n"
            + "uniform vec3 uHorizon;\n"
            + "uniform vec3 uToSun;\n"
            + "uniform float uFogNear;\n"
            + "uniform float uFogFar;\n"
            + "uniform float uWobble;\n"            // 1 two taps, 2 one tap (the cheapest step)
            + "uniform vec4 uWake[6];\n"            // x, z, strength, radius
            + "uniform vec4 uSplash[8];\n"          // x, z, radius, alpha
            // The fine ripples fade with distance (the water far away is calmer and the pattern is bigger), and the second tap is not
            // even read beyond 260 m, which is most of the screen at a low camera.
            + "vec3 surfaceNormal(float dist) {\n"
            + "  vec2 s = (texture2D(uNormal, vUv.xy).rg - 0.5) * (0.6 - 0.3 * smoothstep(150.0, 900.0, dist));\n"
            + "  if (uWobble < 1.5 && dist < 260.0) s += (texture2D(uNormal, vUv.zw).rg - 0.5) * (0.36 * (1.0 - smoothstep(40.0, 260.0, dist)));\n"
            + "  return normalize(vec3(vN.x + s.x, vN.y, vN.z + s.y));\n"
            + "}\n";

    private static String fragment(boolean fx) {
        return PREC + COMMON
            + "void main() {\n"
            + "  vec3 toEye = uEye - vWorld;\n"
            + "  float dist = length(toEye);\n"
            + "  vec3 v = toEye / max(dist, 0.001);\n"
            + "  vec3 n = surfaceNormal(dist);\n"
            + "  float c1 = 1.0 - max(dot(n, v), 0.0);\n"
            + "  float fres = c1 * c1;\n"
            + "  vec3 col = mix(uShallow, uDeep, clamp(vDepth * 1.4, 0.0, 1.0));\n"
            + "  vec3 r = reflect(-v, n);\n"
            + "  vec3 sky = mix(uHorizon, uSkyTop, clamp(r.y, 0.0, 1.0));\n"
            + "  col = mix(col, sky, clamp(fres * 0.8, 0.0, 0.8));\n"
            + "  float g = max(dot(r, uToSun), 0.0);\n"
            + "  g *= g; g *= g; g *= g; g *= g; g *= g;\n"      // ^32
            + "  col += vec3(1.0, 0.96, 0.85) * g * 0.8;\n"
            + "  float alpha = clamp(mix(0.6, 0.95, clamp(vDepth, 0.0, 1.0)) + fres * 0.3, 0.0, 1.0);\n"
            + "  float foam = 0.0;\n"
            + "  vec2 p = vWorld.xz;\n"
            // foam only in a thin band at the water's edge (depth under 0.4 m), so a whole shallow pond is not white
            + "  if (vDepth < 0.067) foam = smoothstep(0.0, 1.0, 1.0 - vDepth * 15.0) * (0.45 + 0.2 * sin(p.x * 2.1 + p.y * 1.7 + uTime * 1.3));\n"
            + (fx ?
              "  for (int i = 0; i < 6; i++) {\n"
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
            + "  }\n" : "")
            + "  foam = clamp(foam, 0.0, 1.0);\n"
            + "  col = mix(col, vec3(0.96, 0.98, 1.0), foam);\n"
            + "  alpha = max(alpha, foam * 0.9);\n"
            + "  float f = clamp((dist - uFogNear) / (uFogFar - uFogNear), 0.0, 1.0);\n"
            + "  col = mix(col, uHorizon, f * f);\n"
            + "  gl_FragColor = vec4(col, alpha);\n"
            + "}\n";
    }

    /** The water with boat wake and splash foam; used near the boat only while a wake or splash is alive. */
    static final String FS = fragment(false);

    /** The same water without the effects loops: the normal-map surface, fresnel sky, glint, shore foam and fog. */
    static final String FS_LITE = fragment(false);

    /** Test shader: one flat colour (shows what the geometry and blending alone cost). */
    static final String FS_FLAT =
            "precision mediump float;\n"
            + "uniform vec3 uShallow;\n"
            + "void main() {\n"
            + "  gl_FragColor = vec4(uShallow, 0.8);\n"
            + "}\n";
}
