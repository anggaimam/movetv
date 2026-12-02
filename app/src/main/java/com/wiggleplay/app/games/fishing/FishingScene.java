package com.wiggleplay.app.games.fishing;

import android.content.Context;
import android.graphics.Canvas;

import com.wiggleplay.app.core.Scene;
import com.wiggleplay.app.gl.fishing.FishGlView;
import com.wiggleplay.app.games.fishing.ui.TackleScreen;
import com.wiggleplay.app.ui.TileMenu;

/**
 * F-14: the game tile "Gone Fishing" (one player, three levels). One round of 180 seconds: sail, find a spot, choose tackle, cast, lure, hook, fight and
 * land, sail on; then the results. The parts are {@link SailScene} (the lake, the boat, the arrival and the round's rules, in its game mode),
 * {@link FishingFlow} (the round as a state machine), {@link FishingSession} (the first-person fishing), {@link FishingHud} and the tackle screen.
 * This class is the scene the menus start; it only hands everything on.
 */
public final class FishingScene implements Scene {
    private final SailScene inner;

    /**
     * @param env what the menus share
     * @param gl the fishing GL view
     * @param ctx a context
     * @param tackle the tackle screen the game embeds
     */
    public FishingScene(TileMenu.Env env, FishGlView gl, Context ctx, TackleScreen tackle) {
        inner = new SailScene(env, gl, ctx, tackle);
    }

    @Override
    public void enter(SceneArgs args) {
        inner.enter(args);
    }

    @Override
    public void exit() {
        inner.exit();
    }

    @Override
    public void update(float dt, Frame f) {
        inner.update(dt, f);
    }

    @Override
    public void draw(Canvas c) {
        inner.draw(c);
    }
}
