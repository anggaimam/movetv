package com.wiggleplay.app.gl.fishing;

import com.wiggleplay.app.games.fishing.world.WorldData;

/**
 * Terrain colours of Gone Fishing: a pair of ramp colours (dark, light) per material, blended by height band and slope, one ramp
 * position {@code t} from smooth noise, then the light and the slope occlusion baked in. Plain Java, deterministic, no
 * allocation. The result is a final RGB per vertex, so the terrain shader needs neither a normal nor a palette texture.
 */
public final class TerrainPalette {
    // light: the way the sun travels (same as the race shader), normalised below
    private static final float SX = -0.4f, SY = -0.8f, SZ = -0.45f;
    private static final float SL = (float) Math.sqrt(SX * SX + SY * SY + SZ * SZ);
    /** Height (m above the lake) where the forest starts to replace the grass. */
    public static final float FOREST_H = 48f;
    /** Height where bare rock starts. */
    public static final float ROCK_H = 170f;
    /** Height where snow starts (the highest peak of the data is about 300 m above the lake). */
    public static final float SNOW_H = 235f;

    // ramps {dark r,g,b, light r,g,b}
    private static final float[] GRASS = rgb(0x4B8A3C, 0x86B65A);
    private static final float[] FOREST = rgb(0x1F4B2C, 0x3A7040);
    private static final float[] ROCK = rgb(0x5E5A55, 0x9A948A);
    private static final float[] SNOW = rgb(0xC9D6E2, 0xF6FAFF);
    private static final float[] SAND = rgb(0xC9B67F, 0xE3D3A1);
    private static final float[] SOIL = rgb(0x4E3A2B, 0x6B5340);
    private static final float[] ROAD = rgb(0x5E5C58, 0x7C7A75);
    private static final float[] WOOD = rgb(0x6F5233, 0x95714A);
    private static final float[] BUILD = rgb(0x7E7870, 0xA8A196);
    private static final float[] FALL = rgb(0x56707F, 0x8FA9B6);
    private static final float[] BED_SHALLOW = rgb(0x7B7456, 0x9C9470);
    private static final float[] BED_DEEP = rgb(0x12303B, 0x1E4552);

    private final float[] a = new float[6], b = new float[6];

    private static float[] rgb(int dark, int light) {
        return new float[] {((dark >> 16) & 255) / 255f, ((dark >> 8) & 255) / 255f, (dark & 255) / 255f,
                ((light >> 16) & 255) / 255f, ((light >> 8) & 255) / 255f, (light & 255) / 255f};
    }

    private static float edge(WorldData wd, float x, float z, int bit) {
        return smooth(wd.maskCover(x, z, bit), 0.4f, 0.6f);
    }

    private static float smooth(float v, float e0, float e1) {
        float t = Math.max(0f, Math.min(1f, (v - e0) / (e1 - e0)));
        return t * t * (3f - 2f * t);
    }

    private static void mix(float[] dst, float[] src, float f) {
        for (int i = 0; i < 6; i++) dst[i] += (src[i] - dst[i]) * f;
    }

    private static float hash(int x, int z) {
        int h = x * 374761393 + z * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= h >>> 16;
        return (h & 0xFFFF) / 65535f;
    }

    /** Smooth value noise in 0..1; one unit = one lattice step. */
    static float noise(float x, float z) {
        int xi = (int) Math.floor(x), zi = (int) Math.floor(z);
        float fx = x - xi, fz = z - zi;
        fx = fx * fx * (3f - 2f * fx);
        fz = fz * fz * (3f - 2f * fz);
        float a0 = hash(xi, zi), b0 = hash(xi + 1, zi), c0 = hash(xi, zi + 1), d0 = hash(xi + 1, zi + 1);
        return (a0 + (b0 - a0) * fx) * (1f - fz) + (c0 + (d0 - c0) * fx) * fz;
    }

    /**
     * The final colour of a terrain point.
     * @param wd the world (masks, shore distance and depth)
     * @param x east
     * @param z south
     * @param h height above the lake level
     * @param nx surface normal x
     * @param ny surface normal y (up)
     * @param nz surface normal z
     * @param ao occlusion factor, about 0.65 .. 1.08
     * @param out receives r, g, b in 0..1 (length at least 3)
     */
    public void colour(WorldData wd, float x, float z, float h, float nx, float ny, float nz, float ao, float[] out) {
        float bake = albedo(wd, x, z, h, ny, out);
        float shade = shadeOf(bake, nx, ny, nz, ao);
        for (int i = 0; i < 3; i++) {
            float c = out[i] * shade;
            out[i] = c > 1f ? 1f : (c < 0f ? 0f : c);
        }
    }

    /**
     * The light and occlusion factor of a point (the part of {@link #colour} that is smooth over the mesh).
     * @param wd the world
     * @param x east
     * @param z south
     * @param nx surface normal x
     * @param ny surface normal y
     * @param nz surface normal z
     * @param ao occlusion factor
     * @return the factor, 0 .. about 1.3 (not clamped)
     */
    public float shade(WorldData wd, float x, float z, float nx, float ny, float nz, float ao) {
        return shadeOf(wd.shoreDist(x, z) < 0f ? 0.75f : 1f, nx, ny, nz, ao);
    }

    private static float shadeOf(float bake, float nx, float ny, float nz, float ao) {
        float ndl = Math.max(0f, -(nx * SX + ny * SY + nz * SZ) / SL);
        return bake * (0.55f + 0.55f * ndl) * ao;
    }

    /**
     * The colour of a terrain point without light (what the colour texture holds).
     * @param wd the world
     * @param x east
     * @param z south
     * @param h height above the lake
     * @param ny surface normal y
     * @param out receives r, g, b in 0..1
     * @return the bake factor the shade uses (0.75 on the lake bed, else 1)
     */
    public float albedo(WorldData wd, float x, float z, float h, float ny, float[] out) {
        float shore = wd.shoreDist(x, z);
        float slope = ny > 0.05f ? (float) Math.sqrt(Math.max(0f, 1f - ny * ny)) / ny : 20f;
        float t = 0.25f + 0.5f * noise(x * 0.06f, z * 0.06f) + 0.25f * noise(x * 0.31f + 17f, z * 0.31f - 9f);
        float bake = 1f;
        if (shore < 0f) {
            // the lake bed: shallow sand to dark deep water, flat light
            float depth = Math.min(1f, wd.depthAt(x, z) / 8f);
            System.arraycopy(BED_SHALLOW, 0, a, 0, 6);
            mix(a, BED_DEEP, smooth(depth, 0.05f, 0.8f));
            bake = 0.75f;
        } else {
            System.arraycopy(GRASS, 0, a, 0, 6);
            mix(a, FOREST, smooth(h, FOREST_H - 12f, FOREST_H + 12f));
            mix(a, ROCK, smooth(h, ROCK_H - 20f, ROCK_H + 20f));
            mix(a, SNOW, smooth(h, SNOW_H - 10f, SNOW_H + 10f) * (1f - smooth(slope, 0.8f, 1.2f)));
            mix(a, ROCK, smooth(slope, 0.75f, 1.15f) * (1f - smooth(h, SNOW_H + 40f, SNOW_H + 80f) * 0.0f));
            // the mask is 2 m cells; its bilinear cover with a soft threshold gives smooth edges instead of stair steps
            float shoreSand = shore < 3f ? 0.65f * (1f - smooth(shore, 0.5f, 3f)) : 0f;
            mix(a, SAND, Math.max(edge(wd, x, z, WorldData.M_SAND), shoreSand));
            mix(a, SOIL, 0.9f * edge(wd, x, z, WorldData.M_TRAIL));
            mix(a, ROAD, edge(wd, x, z, WorldData.M_ROAD));
            mix(a, BUILD, edge(wd, x, z, WorldData.M_BUILDING));
            mix(a, WOOD, edge(wd, x, z, WorldData.M_PIER));
            mix(a, FALL, edge(wd, x, z, WorldData.M_FALL));
        }
        for (int i = 0; i < 3; i++) out[i] = a[i] + (a[i + 3] - a[i]) * t;
        return bake;
    }
}
