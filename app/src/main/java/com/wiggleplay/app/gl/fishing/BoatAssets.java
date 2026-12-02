package com.wiggleplay.app.gl.fishing;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import com.wiggleplay.app.games.fishing.world.MiniJson;
import com.wiggleplay.app.gl.MeshData;
import com.wiggleplay.app.gl.PaletteSwatches;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/** F-07: the ship meshes and the 512x512 palette pixels (the colour ramps of {@code index.json} painted on the colormap), read once on the main thread. */
final class BoatAssets {
    final MeshData ship, lod1;
    final int[] pixels;
    /** The fish meshes by file stem (for example {@code fish_pike_mid}). */
    final java.util.Map<String, MeshData> fish = new java.util.HashMap<>();

    private BoatAssets(MeshData ship, MeshData lod1, int[] pixels) {
        this.ship = ship;
        this.lod1 = lod1;
        this.pixels = pixels;
    }

    /**
     * Reads everything.
     * @param ctx any context
     * @return the assets, or null if something is missing
     */
    static BoatAssets load(Context ctx) {
        try {
            MeshData a, b;
            try (InputStream in = ctx.getAssets().open("fishing/meshes/ship.mesh")) {
                a = MeshData.read(in);
            }
            try (InputStream in = ctx.getAssets().open("fishing/meshes/ship_lod1.mesh")) {
                b = MeshData.read(in);
            }
            PaletteSwatches pal = new PaletteSwatches();
            StringBuilder sb = new StringBuilder();
            try (InputStream in = ctx.getAssets().open("fishing/meshes/index.json")) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) sb.append(new String(buf, 0, n, "UTF-8"));
            }
            Object root = MiniJson.parse(sb.toString());
            Object ramps = MiniJson.get(root, "ramps");
            if (ramps instanceof List) {
                for (Object r : (List<?>) ramps) {
                    int sw = (int) MiniJson.num(r, "swatch", -1);
                    if (sw < 0 || sw >= PaletteSwatches.MAX) continue;
                    int dk = hex(MiniJson.str(r, "dark", "#000000")), lt = hex(MiniJson.str(r, "light", "#FFFFFF"));
                    if (FISH_RAMPS.contains(MiniJson.str(r, "name", ""))) lt = richer(dk, lt);
                    pal.setRamp(sw, dk, lt);
                }
            }
            int n = PaletteSwatches.SIZE;
            int[] px = new int[n * n];
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inScaled = false;
            o.inPreferredConfig = Bitmap.Config.ARGB_8888;
            try (InputStream in = ctx.getAssets().open("art/race/colormap.png")) {
                Bitmap bm = BitmapFactory.decodeStream(in, null, o);
                if (bm != null && bm.getWidth() == n && bm.getHeight() == n) bm.getPixels(px, 0, n, 0, 0, n, n);
                if (bm != null) bm.recycle();
            }
            pal.paintInto(px);
            BoatAssets out = new BoatAssets(a, b, px);
            for (com.wiggleplay.app.games.fishing.logic.Species sp : com.wiggleplay.app.games.fishing.logic.Species.values()) {
                for (int lod = 0; lod < 3; lod++) {
                    String name = com.wiggleplay.app.games.fishing.fish.SpeciesVisuals.mesh(sp, lod);
                    if (out.fish.containsKey(name)) continue;
                    try (InputStream in = ctx.getAssets().open("fishing/meshes/" + name + ".mesh")) {
                        out.fish.put(name, FishEyes.add(MeshData.read(in), pal, name.contains("walleye") ? 1.35f : 1f));
                    } catch (IOException e) {
                        android.util.Log.w("WigglePlayGL", "fish mesh " + name + ": " + e);
                    }
                }
            }
            return out;
        } catch (IOException | RuntimeException e) {
            android.util.Log.e("WigglePlayGL", "boat assets: " + e);
            return null;
        }
    }

    private static final java.util.Set<String> FISH_RAMPS = new java.util.HashSet<>(java.util.Arrays.asList(
            "brook", "brook_belly", "rainbow", "rainbow_stripe", "lake_trout", "perch", "perch_belly", "pike", "smallmouth", "walleye", "carp"));

    /** The light end of the ramps of the fish is nearly white, so lit fish looked grey and washed out: pull it back towards the dark end and saturate it. */
    private static int richer(int dark, int light) {
        float[] c = new float[3];
        for (int i = 0; i < 3; i++) {
            int sh = 16 - 8 * i;
            float dk = ((dark >> sh) & 255) / 255f, lt = ((light >> sh) & 255) / 255f;
            c[i] = dk + (lt - dk) * 0.62f;
        }
        float grey = (c[0] + c[1] + c[2]) / 3f;
        int out = 0;
        for (int i = 0; i < 3; i++) {
            float v = grey + (c[i] - grey) * 1.45f;
            out = (out << 8) | Math.round(Math.max(0f, Math.min(1f, v)) * 255f);
        }
        return out;
    }

    private static int hex(String s) {
        return (int) Long.parseLong(s.startsWith("#") ? s.substring(1) : s, 16);
    }
}
