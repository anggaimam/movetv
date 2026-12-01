package com.wiggleplay.app.games.fishing;

import com.wiggleplay.app.games.fishing.dress.Pier;
import com.wiggleplay.app.games.fishing.dress.WorldGround;

import com.wiggleplay.app.games.fishing.world.WorldData;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.List;

/** Test helper: the committed Waterton files. */
public final class RealWorld {
    public static WorldData wd;
    public static String buildingsJson, piersJson;
    public static List<Pier> piers;
    public static WorldGround ground;

    public static synchronized void load() throws IOException {
        if (wd != null) return;
        String[] n = {"meta.json", "height.bin", "height_far.bin", "masks.bin", "shore.bin", "depth.bin", "buildings.json", "piers.json", "waterfalls.json", "spots_candidates.json"};
        InputStream[] in = new InputStream[n.length];
        for (int i = 0; i < n.length; i++) {
            File f = new File("src/main/assets/fishing/world/" + n[i]);
            if (!f.exists()) f = new File("app/src/main/assets/fishing/world/" + n[i]);
            in[i] = new FileInputStream(f);
        }
        wd = new WorldData(in[1], in[2], in[3], in[4], in[5], in[0], in[6], in[7], in[8], in[9]);
        wd.snapHotelToSummit(150f);
        for (InputStream s : in) s.close();
        buildingsJson = wd.buildingsJson;
        piersJson = wd.piersJson;
        piers = Pier.parse(piersJson);
        ground = new WorldGround(wd, piers);
    }

    private RealWorld() { }
}
