package com.wiggleplay.app.gl.fishing;

import com.wiggleplay.app.games.fishing.world.WorldData;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;

/** Loads the real world files from the asset folder for JVM tests (cached). */
final class RealWorld {
    private static WorldData cached;

    private RealWorld() { }

    static synchronized WorldData get() {
        if (cached != null) return cached;
        File dir = new File("src/main/assets/fishing/world");
        if (!dir.isDirectory()) dir = new File("app/src/main/assets/fishing/world");
        String[] n = {"height.bin", "height_far.bin", "masks.bin", "shore.bin", "depth.bin", "meta.json", "buildings.json",
                "piers.json", "waterfalls.json", "spots_candidates.json"};
        FileInputStream[] in = new FileInputStream[n.length];
        try {
            for (int i = 0; i < n.length; i++) in[i] = new FileInputStream(new File(dir, n[i]));
            cached = new WorldData(in[0], in[1], in[2], in[3], in[4], in[5], in[6], in[7], in[8], in[9]);
            return cached;
        } catch (IOException e) {
            throw new RuntimeException(e);
        } finally {
            for (FileInputStream s : in) if (s != null) try { s.close(); } catch (IOException ignored) { }
        }
    }
}
