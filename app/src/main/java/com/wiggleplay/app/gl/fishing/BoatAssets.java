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
    /** F-17D: the painted skin of the ship (512 near, 256 far) as ARGB pixels; both null when the skin files are missing (the palette colours are used). */
    int[] skinHi, skinLo;
    /** The fish meshes by file stem (for example {@code fish_pike_mid}). */
    final java.util.Map<String, MeshData> fish = new java.util.HashMap<>();
    /** The lure meshes by file stem (for example {@code lure_spoon}), drawn with the palette texture. */
    final java.util.Map<String, MeshData> props = new java.util.HashMap<>();
    /** The JPEG bytes of the painted fish textures by species base name (for example {@code fish_pike}); decoded on the GL thread. */
    final java.util.Map<String, byte[]> fishTex = new java.util.HashMap<>();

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
            try {   // F-17D: the painted skin, with its own unwrapped meshes; any problem leaves the palette ship as it was
                MeshData skinA, skinB;
                try (InputStream in = ctx.getAssets().open("fishing/meshes/ship_skin.mesh")) { skinA = MeshData.read(in); }
                try (InputStream in = ctx.getAssets().open("fishing/meshes/ship_skin_lod1.mesh")) { skinB = MeshData.read(in); }
                int[] hiPx = skinPixels(ctx, "fishing/skin/ship_skin.png", 512), loPx = skinPixels(ctx, "fishing/skin/ship_skin_lod1.png", 256);
                if (hiPx != null && loPx != null) {
                    out = new BoatAssets(skinA, skinB, px);
                    out.skinHi = hiPx;
                    out.skinLo = loPx;
                }
            } catch (IOException | RuntimeException e) {
                android.util.Log.w("WigglePlayGL", "ship skin not used: " + e);
            }
            for (com.wiggleplay.app.games.fishing.logic.Species sp : com.wiggleplay.app.games.fishing.logic.Species.values()) {
                String tb = com.wiggleplay.app.games.fishing.fish.SpeciesVisuals.texture(sp);
                if (!out.fishTex.containsKey(tb)) {
                    try (InputStream in = ctx.getAssets().open("fishing/fishtex/" + tb + ".jpg")) {
                        java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
                        byte[] buf = new byte[16384];
                        int k;
                        while ((k = in.read(buf)) > 0) bo.write(buf, 0, k);
                        out.fishTex.put(tb, bo.toByteArray());
                    } catch (IOException e) {
                        android.util.Log.w("WigglePlayGL", "fish texture " + tb + ": " + e);
                    }
                }
                for (int lod = 0; lod < 3; lod++) {
                    String name = com.wiggleplay.app.games.fishing.fish.SpeciesVisuals.mesh(sp, lod);
                    if (out.fish.containsKey(name)) continue;
                    try (InputStream in = ctx.getAssets().open("fishing/meshes/" + name + ".mesh")) {
                        out.fish.put(name, MeshData.read(in));
                    } catch (IOException e) {
                        android.util.Log.w("WigglePlayGL", "fish mesh " + name + ": " + e);
                    }
                }
            }
            for (String pn : new String[] {"lure_worm", "lure_grub", "lure_paddletail", "lure_hardbait", "lure_spoon", "lure_popper", "lure_bobber", "rod", "rod_crank", "rod_ergin", "rod_ergin_crank", "rod_head", "rod_head_crank", "hand_r", "hand_l", "line_seg", "line_red"}) {
                try (InputStream in = ctx.getAssets().open("fishing/meshes/" + pn + ".mesh")) {
                    out.props.put(pn, MeshData.read(in));
                } catch (IOException e) {
                    android.util.Log.w("WigglePlayGL", "prop mesh " + pn + ": " + e);
                }
            }
            return out;
        } catch (IOException | RuntimeException e) {
            android.util.Log.e("WigglePlayGL", "boat assets: " + e);
            return null;
        }
    }

    private static int[] skinPixels(Context ctx, String path, int n) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        try (InputStream in = ctx.getAssets().open(path)) {
            Bitmap bm = BitmapFactory.decodeStream(in, null, o);
            if (bm == null) return null;
            int[] px = null;
            if (bm.getWidth() == n && bm.getHeight() == n) {
                px = new int[n * n];
                bm.getPixels(px, 0, n, 0, 0, n, n);
            }
            bm.recycle();
            return px;
        }
    }

    private static int hex(String s) {
        return (int) Long.parseLong(s.startsWith("#") ? s.substring(1) : s, 16);
    }
}
