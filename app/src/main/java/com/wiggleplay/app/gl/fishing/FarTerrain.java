package com.wiggleplay.app.gl.fishing;

import android.opengl.GLES20;

import com.wiggleplay.app.games.fishing.world.WorldData;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** The far ring of the terrain as one static mesh of vertex colours; built on a thread at the start, uploaded on the first frame. */
public final class FarTerrain {
    private volatile ChunkMesh mesh;
    private int vbo, ibo, indexCount;
    private boolean uploaded;

    /**
     * Starts building the mesh on a background thread.
     * @param wd the world
     */
    public FarTerrain(final WorldData wd) {
        Thread t = new Thread(new Runnable() {
            @Override
            public void run() {
                mesh = FarMeshBuilder.build(wd);
            }
        }, "fish-far");
        t.setDaemon(true);
        t.start();
    }

    /** Forgets the GPU objects of a lost context. */
    public void onContextLost() {
        uploaded = false;
    }

    /** Deletes the GPU buffers. */
    public void unload() {
        if (uploaded) {
            GLES20.glDeleteBuffers(1, new int[] {vbo}, 0);
            GLES20.glDeleteBuffers(1, new int[] {ibo}, 0);
        }
        uploaded = false;
    }

    private void upload(ChunkMesh m) {
        int[] ids = new int[2];
        GLES20.glGenBuffers(2, ids, 0);
        vbo = ids[0];
        ibo = ids[1];
        ByteBuffer vb = ByteBuffer.allocateDirect(m.vertexCount * ChunkMesh.STRIDE * 4).order(ByteOrder.nativeOrder());
        vb.asFloatBuffer().put(m.vertices, 0, m.vertexCount * ChunkMesh.STRIDE);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo);
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, vb.capacity(), vb, GLES20.GL_STATIC_DRAW);
        ByteBuffer ib = ByteBuffer.allocateDirect(m.indexCount * 2).order(ByteOrder.nativeOrder());
        ib.asShortBuffer().put(m.indices);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, ibo);
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, ib.capacity(), ib, GLES20.GL_STATIC_DRAW);
        indexCount = m.indexCount;
        uploaded = true;
    }

    /**
     * Draws the ring (terrain program current).
     * @param aPos position attribute location
     * @param aCol colour attribute location
     * @return triangles drawn
     */
    public int draw(int aPos, int aCol) {
        ChunkMesh m = mesh;
        if (!uploaded) {
            if (m == null) return 0;
            upload(m);
        }
        int stride = ChunkMesh.STRIDE * 4;
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vbo);
        GLES20.glEnableVertexAttribArray(aPos);
        GLES20.glEnableVertexAttribArray(aCol);
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, stride, 0);
        GLES20.glVertexAttribPointer(aCol, 3, GLES20.GL_FLOAT, false, stride, 12);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, ibo);
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, indexCount, GLES20.GL_UNSIGNED_SHORT, 0);
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0);
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, 0);
        GLES20.glDisableVertexAttribArray(aPos);
        GLES20.glDisableVertexAttribArray(aCol);
        return indexCount / 3;
    }
}
