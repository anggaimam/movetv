package com.wiggleplay.app.gl.fishing;

/** CPU arrays of one terrain chunk at one level, ready to upload. Vertices are 6 floats: x, y, z, r, g, b. */
public final class ChunkMesh {
    /** Floats per vertex. */
    public static final int STRIDE = 6;
    public final int ci, cj, level;
    public final float[] vertices;
    public final short[] indices;
    public final int vertexCount, indexCount;
    public final float minY, maxY;

    public ChunkMesh(int ci, int cj, int level, float[] vertices, int vertexCount, short[] indices, float minY, float maxY) {
        this.ci = ci;
        this.cj = cj;
        this.level = level;
        this.vertices = vertices;
        this.vertexCount = vertexCount;
        this.indices = indices;
        this.indexCount = indices.length;
        this.minY = minY;
        this.maxY = maxY;
    }

    /** @return the triangle count */
    public int triangles() {
        return indexCount / 3;
    }
}
