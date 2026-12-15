package com.wiggleplay.app.games.afloat;

import static org.junit.Assert.assertTrue;

import android.graphics.Canvas;

import com.wiggleplay.app.core.Scene;
import com.wiggleplay.app.games.bubbles.BubbleArt;
import com.wiggleplay.app.shots.ShotRig;
import com.wiggleplay.app.ui.Theme;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.File;

/**
 * A preview sheet of Keepy Uppy's pictures (the five toys, the glowing ring, the splash, the lifting bubble, the height
 * meter and the tile cover), so they can be looked at before the game is wired into the menu. Runs only with
 * {@code gradle testReleaseUnitTest -Pshots} (the name ends in ScreenshotTest).
 */
@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34)
public class AfloatArtScreenshotTest {

    private static final String[] NAMES = {"Shell", "Starfish", "Pearl", "Coin", "Boot", "Chest", "Anchor"};

    /** A scene that only draws the sheet. */
    private static final class Sheet implements Scene {
        private final BubbleArt.Scenery scenery = new BubbleArt.Scenery(3L);
        private float t;

        @Override public void enter(SceneArgs args) { }

        @Override public void exit() { }

        @Override
        public void update(float dt, Frame f) {
            t += dt;
            scenery.update(dt);
        }

        @Override
        public void draw(Canvas c) {
            BubbleArt.water(c, null);
            scenery.draw(c, false);
            AfloatArt.sky(c, t);
            // the boat in its four phases (the crew's toss)
            AfloatArt.boat(c, 170f, 1, AfloatLogic.IDLE, 0f, AfloatLogic.COIN, t);
            AfloatArt.boat(c, 560f, 1, AfloatLogic.MOVE, 0.3f, AfloatLogic.BOOT, t);
            AfloatArt.boat(c, 950f, 1, AfloatLogic.WINDUP, 0.12f, AfloatLogic.CHEST, t);
            AfloatArt.boat(c, 1340f, 1, AfloatLogic.WINDUP, 0.40f, AfloatLogic.CHEST, t);
            AfloatArt.boat(c, 1730f, -1, AfloatLogic.RECOVER, 0.10f, AfloatLogic.CHEST, t);
            AfloatArt.waterFront(c, t);
            // the seven things that sink, at their real sizes
            for (int i = 0; i < 7; i++) {
                float x = 140f + i * 260f;
                AfloatArt.drawObject(c, i, x, 380f, AfloatLogic.RADIUS[i], i == 4 ? 0.1f : 0f, 1f);
                Theme.drawCentered(c, NAMES[i], x, 500f, 40f, 0xFFFFFFFF);
            }
            AfloatArt.whirl(c, 330f, 740f, 5f, 10f, 0f, 1, t);
            AfloatArt.whirl(c, 780f, 740f, 5f, 10f, 0.3f, 2, t);
            AfloatArt.splash(c, 1150f, 0.3f);
            // a crab walking and a crab pushing a boot
            AfloatArt.crab(c, 1050f, 985f + 22f, -1f, AfloatLogic.WALK, t);
            AfloatArt.drawObject(c, AfloatLogic.BOOT, 1330f, 985f - 76f, 76f, 0.1f, 1f);
            AfloatArt.crab(c, 1470f, 985f + 22f, -1f, AfloatLogic.PUSH, t);
            c.save();
            c.translate(1560f, 620f);
            AfloatArt.cover(c, 330, 330);
            c.restore();
            c.save();
            c.translate(1760f, 380f);
            AfloatArt.cover(c, 150, 150);
            c.restore();
        }
    }

    @Test
    public void toysAndEffects() throws Exception {
        Theme.init(org.robolectric.RuntimeEnvironment.getApplication());
        File f = ShotRig.shoot("afloat_assets_sheet", new Sheet(), Scene.SceneArgs.EMPTY, 1, 30, null);
        assertTrue(f + " should be a real picture", f.length() > 5000);
    }
}
