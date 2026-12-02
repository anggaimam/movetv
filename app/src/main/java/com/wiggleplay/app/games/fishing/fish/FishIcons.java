package com.wiggleplay.app.games.fishing.fish;

import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import com.wiggleplay.app.games.fishing.logic.Species;

import java.io.IOException;
import java.io.InputStream;

/** The painted side-view sprite of each species (256 x 128, transparent, nose to the right), rendered from the same models and textures as the 3D fish. */
public final class FishIcons {
    private static final Bitmap[] CACHE = new Bitmap[Species.values().length];
    private static AssetManager assets;

    private FishIcons() {
    }

    /**
     * Gives the sprites a place to read from; call once from any scene that shows fish icons.
     * @param am the asset manager
     */
    public static synchronized void init(AssetManager am) {
        assets = am;
    }

    /**
     * @param s species
     * @return the sprite (shared, do not recycle or draw into it), or null when the assets are not available (unit tests)
     */
    public static synchronized Bitmap get(Species s) {
        int i = s.ordinal();
        if (CACHE[i] == null && assets != null) {
            try (InputStream in = assets.open("fishing/icons/" + SpeciesVisuals.texture(s) + ".png")) {
                CACHE[i] = BitmapFactory.decodeStream(in);
            } catch (IOException | RuntimeException e) {
                android.util.Log.w("WigglePlay", "fish icon " + s + ": " + e);
            }
        }
        return CACHE[i];
    }
}
