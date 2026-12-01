package com.wiggleplay.app.games.fishing.dress;

/**
 * The hotel landmark: an original, simplified lakeside chalet. A tall central block under a steep gable with a projecting gable bay, three
 * tiers of dormers, a long wing at each side, balconies, chimneys, dark olive roofs and warm wall panels, on a stone terrace. It faces +Z
 * (south, to the lake). Plain Java, at most {@link #MAX_TRIS} triangles.
 */
public final class HotelMesh {
    /** The triangle limit of the ticket. */
    public static final int MAX_TRIS = 2500;

    private static final float[] WALL = {0.90f, 0.78f, 0.60f}, TRIM = {0.52f, 0.36f, 0.26f}, ROOF = {0.24f, 0.32f, 0.20f}, STONE = {0.58f, 0.56f, 0.52f};
    private static final float[] GLASS = {0.14f, 0.17f, 0.22f};

    private HotelMesh() { }

    /**
     * Builds the hotel.
     * @param cx centre east
     * @param cz centre south
     * @param groundY terrain height at the pad
     * @param out receives the triangles (appended)
     */
    public static void build(float cx, float cz, float groundY, MeshBuilder out) {
        float y0 = groundY;
        out.box(cx - 36f, y0 - 3f, cz - 12f, cx + 36f, y0 + 0.3f, cz + 14f, STONE[0], STONE[1], STONE[2]);        // terrace
        // central block: 22 x 12, three floors
        float h1 = 9.6f;
        out.box(cx - 11f, y0 + 0.3f, cz - 6f, cx + 11f, y0 + h1, cz + 6f, WALL[0], WALL[1], WALL[2]);
        out.box(cx - 11f, y0 + 0.3f, cz + 5.9f, cx + 11f, y0 + 1.4f, cz + 6.1f, TRIM[0], TRIM[1], TRIM[2]);       // timber base band
        out.gable(cx, y0 + h1, cz, 11f, 6f, 8f, 0.9f, 0f, ROOF[0], ROOF[1], ROOF[2], WALL[0], WALL[1], WALL[2]);
        // projecting gable bay (front, centre): ridge across the depth
        out.box(cx - 4f, y0 + 0.3f, cz + 6f, cx + 4f, y0 + h1 + 1.2f, cz + 9.5f, WALL[0] * 0.97f, WALL[1] * 0.97f, WALL[2] * 0.97f);
        out.gable(cx, y0 + h1 + 1.2f, cz + 7.75f, 1.75f, 4.3f, 5.5f, 0.7f, (float) (Math.PI / 2.0), ROOF[0], ROOF[1], ROOF[2], WALL[0], WALL[1], WALL[2]);
        // wings: 20 x 9, two floors, lower gable
        for (int s = -1; s <= 1; s += 2) {
            float wx = cx + s * 21f;
            out.box(wx - 10f, y0 + 0.3f, cz - 4.5f, wx + 10f, y0 + 7f, cz + 4.5f, WALL[0] * 0.95f, WALL[1] * 0.95f, WALL[2] * 0.95f);
            out.gable(wx, y0 + 7f, cz, 10f, 4.5f, 4.2f, 0.8f, 0f, ROOF[0], ROOF[1], ROOF[2], WALL[0], WALL[1], WALL[2]);
            out.box(wx - 10f, y0 + 3.6f, cz + 4.5f, wx + 10f, y0 + 3.85f, cz + 6.0f, TRIM[0], TRIM[1], TRIM[2]);   // balcony slab
            out.box(wx - 10f, y0 + 3.85f, cz + 5.9f, wx + 10f, y0 + 4.8f, cz + 6.0f, TRIM[0] * 1.1f, TRIM[1] * 1.1f, TRIM[2] * 1.1f);
            // two chimneys per wing roof
            out.box(wx - 5f, y0 + 7f, cz - 1f, wx - 4f, y0 + 11.5f, cz, STONE[0], STONE[1], STONE[2]);
        }
        out.box(cx - 3f, y0 + h1, cz - 1f, cx - 1.8f, y0 + h1 + 11f, cz + 0.2f, STONE[0], STONE[1], STONE[2]);
        out.box(cx + 4f, y0 + h1, cz - 1f, cx + 5.2f, y0 + h1 + 10f, cz + 0.2f, STONE[0], STONE[1], STONE[2]);
        // central balconies on the bay, two floors
        for (int f = 0; f < 2; f++) {
            float by = y0 + 3.4f + f * 3.2f;
            out.box(cx - 4.6f, by, cz + 9.5f, cx + 4.6f, by + 0.25f, cz + 10.8f, TRIM[0], TRIM[1], TRIM[2]);
            out.box(cx - 4.6f, by + 0.25f, cz + 10.6f, cx + 4.6f, by + 1.1f, cz + 10.8f, TRIM[0] * 1.1f, TRIM[1] * 1.1f, TRIM[2] * 1.1f);
        }
        // three tiers of dormers on the front roof slope (z about +3 .. +5)
        for (int tier = 0; tier < 3; tier++) {
            int count = tier == 2 ? 2 : 3;
            float y = y0 + h1 + 1.6f + tier * 2.0f, zz = cz + 4.0f - tier * 1.4f;
            for (int i = 0; i < count; i++) {
                float x = cx + (count == 3 ? (i - 1) * 6.5f : (i - 0.5f) * 5.5f);
                out.box(x - 1.1f, y, zz - 0.2f, x + 1.1f, y + 1.7f, zz + 1.1f, WALL[0], WALL[1], WALL[2]);
                out.gable(x, y + 1.7f, zz + 0.45f, 1.2f, 0.9f, 1.1f, 0.2f, (float) (Math.PI / 2.0), ROOF[0], ROOF[1], ROOF[2], WALL[0], WALL[1], WALL[2]);
                glass(out, x, y + 0.35f, zz + 1.12f, 0.45f, 0.9f);
            }
        }
        // windows: central front face and the wings
        for (int f = 0; f < 3; f++) {
            for (int i = 0; i < 4; i++) {
                float x = cx + (i - 1.5f) * 2.6f + (i < 2 ? -1.9f : 1.9f);
                glass(out, x, y0 + 1.7f + f * 3.0f, cz + 6.12f, 0.55f, 1.2f);
            }
            for (int i = 0; i < 2; i++) glass(out, cx + (i == 0 ? -2.6f : 2.6f), y0 + 1.7f + f * 3.0f, cz + 9.52f, 0.55f, 1.2f);
        }
        for (int s = -1; s <= 1; s += 2) {
            for (int f = 0; f < 2; f++) {
                for (int i = 0; i < 5; i++) glass(out, cx + s * 21f + (i - 2) * 3.6f, y0 + 1.7f + f * 3.2f, cz + 4.52f, 0.55f, 1.2f);
            }
        }
        // entrance porch
        out.box(cx - 1.6f, y0 + 0.3f, cz + 9.5f, cx + 1.6f, y0 + 2.8f, cz + 9.9f, TRIM[0], TRIM[1], TRIM[2]);
    }

    private static void glass(MeshBuilder out, float x, float y, float z, float hw, float h) {
        out.flat(x - hw, y, z, x + hw, y, z, x + hw, y + h, z, GLASS[0], GLASS[1], GLASS[2]);
        out.flat(x - hw, y, z, x + hw, y + h, z, x - hw, y + h, z, GLASS[0], GLASS[1], GLASS[2]);
    }
}
